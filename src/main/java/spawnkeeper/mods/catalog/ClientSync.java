package spawnkeeper.mods.catalog;

import spawnkeeper.UserException;
import spawnkeeper.mods.catalog.InstallPlan.Notice;
import spawnkeeper.mods.catalog.ModSide.ClientNeed;
import spawnkeeper.mods.catalog.ModVersion.Dependency;
import spawnkeeper.server.Server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleConsumer;
import java.util.stream.Collectors;

/** Copies the mods that players need from a server to a Minecraft client folder. */
public final class ClientSync {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    public enum State {
        /** The client does not have the mod. */
        NEW,
        /** The client has another version of the mod, or another file with the same name. */
        CONFLICT,
        /** The client already has the same file. */
        PRESENT
    }

    /**
     * A mod for the client.
     *
     * @param key      identifies the mod in {@link #requires()} of other mods
     * @param source   the file on the server, or null if it has to be downloaded
     * @param version  what the catalog knows about the mod, or null
     * @param replaced the files of the client that this one would replace
     * @param requires the keys of the mods that this one needs
     */
    public record Item(String key, String title, ModFolder.Entry source, ModVersion version, ClientNeed need,
                       State state, List<InstalledMod> replaced, Set<String> requires) {

        public String fileName() {
            return source != null ? source.fileName() : version.file().name();
        }

    }

    /**
     * What a synchronization can change. Nothing happens until the user has chosen the items.
     *
     * @param folder     the {@code mods} folder of the client
     * @param serverOnly the names of the mods that are left out because players do not need them
     */
    public record Plan(Path folder, ModTarget target, List<Item> items, List<String> serverOnly,
                       List<Notice> notices) {
    }

    /** The parts of an item that are still changing while dependencies are followed. */
    private static final class Draft {

        private final String title;
        private final ModFolder.Entry source;
        private final ModVersion version;
        private final Set<String> requires = new LinkedHashSet<>();
        private ClientNeed need;

        private Draft(String title, ModFolder.Entry source, ModVersion version, ClientNeed need) {
            this.title = title;
            this.source = source;
            this.version = version;
            this.need = need;
        }

    }

    private final ModCatalog catalog;

    public ClientSync(ModCatalog catalog) {
        this.catalog = catalog;
    }

    /** Compares the server with the client folder, without changing either of them. */
    public Plan plan(Server server, Path clientFolder) throws IOException, InterruptedException, UserException {
        Path folder = modsFolder(server, clientFolder);
        ModTarget target = ModTarget.detect(server.profile().jarPath());
        List<InstalledMod> serverMods = ServerMods.identify(catalog, ServerMods.folder(server).list());
        List<InstalledMod> clientMods = ServerMods.identify(catalog, new ModFolder(folder).list());
        ModLookup lookup = new ModLookup(catalog, target);
        lookup.know(serverMods);
        lookup.know(clientMods);

        Map<String, Draft> drafts = new LinkedHashMap<>();
        List<String> serverOnly = new ArrayList<>();
        Set<String> settled = new HashSet<>();
        for (InstalledMod mod : serverMods) {
            ClientNeed need = mod.isKnown() ? mod.version().side().clientNeed() : ClientNeed.UNKNOWN;
            if (need == ClientNeed.NONE) {
                serverOnly.add(mod.title());
                settled.add(mod.version().projectId());
            } else {
                String checksum = mod.entry().sha512();
                String key = mod.isKnown() && !drafts.containsKey(mod.version().projectId())
                        ? mod.version().projectId() : checksum;
                drafts.put(key, new Draft(mod.title(), mod.entry(), mod.version(), need));
            }
        }
        clientMods.stream().filter(mod -> mod.isKnown() && mod.version().fits(target))
                .forEach(mod -> settled.add(mod.version().projectId()));
        addDependencies(drafts, settled, lookup);
        requireDependencies(drafts);

        List<Item> items = new ArrayList<>();
        drafts.forEach((key, draft) -> items.add(item(key, draft, clientMods)));
        addWarnings(items, clientMods, target, lookup);
        if (!Files.isDirectory(folder)) {
            lookup.notice("mods.sync.no-folder");
        }
        return new Plan(folder, target, List.copyOf(items), List.copyOf(serverOnly), lookup.notices());
    }

    private static Path modsFolder(Server server, Path chosen) throws IOException, UserException {
        if (!Files.isDirectory(chosen)) {
            throw new UserException("error.sync.folder", chosen);
        }
        Path real = chosen.toRealPath();
        if (real.startsWith(server.profile().directoryPath().toRealPath())) {
            throw new UserException("error.sync.server-folder");
        }
        if (real.getFileName() != null && real.getFileName().toString().equalsIgnoreCase("mods")) {
            return real;
        }
        // Some launchers keep the game in a folder inside the one of the instance.
        for (String game : List.of(".minecraft", "minecraft")) {
            if (!Files.isDirectory(real.resolve("mods")) && Files.isDirectory(real.resolve(game))) {
                return real.resolve(game).resolve("mods");
            }
        }
        return real.resolve("mods");
    }

    /** Adds mods that are needed only in the game, so the server does not have them. */
    private void addDependencies(Map<String, Draft> drafts, Set<String> settled, ModLookup lookup)
            throws IOException, InterruptedException, UserException {
        Deque<Draft> open = new ArrayDeque<>(drafts.values());
        while (!open.isEmpty()) {
            Draft draft = open.remove();
            if (draft.version == null) {
                continue;
            }
            for (Dependency dependency : draft.version.dependencies(Dependency.Type.REQUIRED)) {
                String project = lookup.project(dependency);
                if (project == null) {
                    lookup.notice("mods.notice.external", draft.title);
                } else if (drafts.containsKey(project)) {
                    draft.requires.add(project);
                } else if (!settled.contains(project)) {
                    ModVersion added = lookup.candidates(project, dependency).stream()
                            .filter(version -> version.side().clientNeed() != ClientNeed.NONE).findFirst().orElse(null);
                    if (added == null) {
                        lookup.notice("mods.sync.dependency", draft.title, lookup.title(project));
                    } else {
                        Draft needed = new Draft(lookup.title(project), null, added, ClientNeed.OPTIONAL);
                        drafts.put(project, needed);
                        draft.requires.add(project);
                        open.add(needed);
                    }
                }
            }
        }
    }

    /** What a needed mod requires is needed too, even if it is optional by itself. */
    private static void requireDependencies(Map<String, Draft> drafts) {
        Deque<Draft> open = new ArrayDeque<>(drafts.values().stream()
                .filter(draft -> draft.need == ClientNeed.REQUIRED).toList());
        while (!open.isEmpty()) {
            for (String key : open.remove().requires) {
                Draft needed = drafts.get(key);
                if (needed.need != ClientNeed.REQUIRED) {
                    needed.need = ClientNeed.REQUIRED;
                    open.add(needed);
                }
            }
        }
    }

    private static Item item(String key, Draft draft, List<InstalledMod> clientMods) {
        String checksum = draft.source != null ? draft.source.sha512() : draft.version.file().sha512();
        String name = draft.source != null ? draft.source.fileName() : draft.version.file().name();
        boolean present = clientMods.stream().anyMatch(mod -> mod.entry().sha512().equals(checksum));
        List<InstalledMod> replaced = present ? List.of() : clientMods.stream()
                .filter(mod -> draft.version != null && mod.isProject(draft.version.projectId())
                        || mod.entry().fileName().equalsIgnoreCase(name)).toList();
        State state = present ? State.PRESENT : replaced.isEmpty() ? State.NEW : State.CONFLICT;
        return new Item(key, draft.title, draft.source, draft.version, draft.need, state, replaced,
                Set.copyOf(draft.requires));
    }

    private static void addWarnings(List<Item> items, List<InstalledMod> clientMods, ModTarget target,
                                    ModLookup lookup) {
        Set<InstalledMod> replaced = items.stream().flatMap(item -> item.replaced().stream())
                .collect(Collectors.toSet());
        List<InstalledMod> kept = clientMods.stream()
                .filter(mod -> mod.isKnown() && !replaced.contains(mod)).toList();
        String others = kept.stream().filter(mod -> !mod.version().fits(target)).map(InstalledMod::title)
                .distinct().collect(Collectors.joining(", "));
        if (!others.isEmpty()) {
            lookup.notice("mods.sync.other-version", target.gameVersion(), others);
        }
        for (Item item : items) {
            for (InstalledMod mod : kept) {
                if (item.version() != null && (excludes(item.version(), mod.version())
                        || excludes(mod.version(), item.version()))) {
                    lookup.notice("mods.sync.incompatible", item.title(), mod.title());
                }
            }
        }
    }

    private static boolean excludes(ModVersion version, ModVersion other) {
        return version.dependencies(Dependency.Type.INCOMPATIBLE).stream()
                .anyMatch(dependency -> dependency.matches(other));
    }

    /**
     * Adds the chosen mods to the client. Replaced files are moved next to the {@code mods} folder.
     *
     * @return the folder with the replaced files, or null if nothing was replaced
     */
    public Path apply(Server server, Plan plan, Collection<Item> chosen, DoubleConsumer progress)
            throws IOException, InterruptedException, UserException {
        List<Item> changes = chosen.stream().filter(item -> item.state() != State.PRESENT).toList();
        long size = 0;
        for (Item item : changes) {
            ModFolder.checkName(item.fileName());
            size += item.source() == null ? item.version().file().size() : 0;
        }
        Set<ModFolder.Entry> removals = new LinkedHashSet<>();
        List<ModFolder.Addition> additions = new ArrayList<>();
        Path kept = plan.folder().resolveSibling("mods-replaced-" + LocalDateTime.now().format(TIME));
        try (ServerMods.Downloads files = new ServerMods.Downloads(catalog, size, progress)) {
            for (Item item : changes) {
                additions.add(item.source() == null ? files.add(item.version().file())
                        : copy(ServerMods.folder(server), item.source(), files.next()));
                item.replaced().forEach(mod -> removals.add(mod.entry()));
            }
            new ModFolder(plan.folder()).change(List.copyOf(removals), additions, kept);
        }
        return removals.isEmpty() ? null : kept;
    }

    private static ModFolder.Addition copy(ModFolder folder, ModFolder.Entry entry, Path target)
            throws IOException, UserException {
        Path source = folder.directory().resolve(entry.fileName());
        if (!Files.isRegularFile(source)) {
            throw new UserException("error.mods.changed", entry.fileName());
        }
        Files.copy(source, target);
        if (!ModFolder.checksum(target).equals(entry.sha512())) {
            throw new UserException("error.mods.changed", entry.fileName());
        }
        return new ModFolder.Addition(target, entry.fileName());
    }

}
