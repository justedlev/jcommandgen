package spawnkeeper.mods.catalog;

import spawnkeeper.UserException;
import spawnkeeper.mods.catalog.InstallPlan.Change;
import spawnkeeper.mods.catalog.InstallPlan.Notice;
import spawnkeeper.mods.catalog.ModVersion.Dependency;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Adds the required dependencies to the chosen mods, and refuses combinations that cannot work. */
final class InstallPlanner {

    private final ModCatalog catalog;
    private final ModTarget target;
    private final List<InstalledMod> installed;
    private final Map<String, ModVersion> planned = new LinkedHashMap<>();
    private final List<Notice> notices = new ArrayList<>();
    private final Map<String, String> titles = new HashMap<>();

    InstallPlanner(ModCatalog catalog, ModTarget target, List<InstalledMod> installed) {
        this.catalog = catalog;
        this.target = target;
        this.installed = installed;
        installed.stream().filter(InstalledMod::isKnown)
                .forEach(mod -> titles.put(mod.version().projectId(), mod.title()));
    }

    /** Plans the best version of each mod. */
    InstallPlan install(List<ModProject> projects) throws IOException, InterruptedException, UserException {
        List<ModVersion> versions = new ArrayList<>();
        for (ModProject project : projects) {
            titles.put(project.id(), project.title());
            if (installed.stream().anyMatch(mod -> mod.isProject(project.id()))) {
                throw new UserException("error.mods.installed", project.title());
            }
            versions.add(catalog.versions(project.id(), target).stream()
                    .filter(version -> version.side().worksOnServer()).findFirst()
                    .orElseThrow(() -> new UserException("error.mods.no-version", project.title(),
                            target.gameVersion())));
        }
        return plan(versions);
    }

    InstallPlan plan(Collection<ModVersion> chosen) throws IOException, InterruptedException, UserException {
        chosen.forEach(version -> planned.put(version.projectId(), version));
        Set<String> requested = Set.copyOf(planned.keySet());
        Deque<ModVersion> open = new ArrayDeque<>(chosen);
        while (!open.isEmpty()) {
            ModVersion version = open.remove();
            for (Dependency dependency : version.dependencies(Dependency.Type.REQUIRED)) {
                ModVersion added = resolve(version, dependency);
                if (added != null) {
                    planned.put(added.projectId(), added);
                    open.add(added);
                }
            }
        }
        checkIncompatible();
        loadTitles(planned.keySet());
        List<Change> changes = planned.values().stream().map(version -> new Change(version,
                titles.get(version.projectId()), replaced(version), !requested.contains(version.projectId()))).toList();
        return new InstallPlan(target, changes, List.copyOf(notices));
    }

    /** Returns the version to add for a dependency, or null if nothing has to be added. */
    private ModVersion resolve(ModVersion parent, Dependency dependency)
            throws IOException, InterruptedException, UserException {
        String project = dependency.projectId();
        ModVersion pinned = null;
        // Authors often name just the version that was current then, so an installed newer one is kept.
        if (dependency.versionId() != null && (project == null || !isPresent(project))) {
            pinned = catalog.versions(List.of(dependency.versionId())).get(dependency.versionId());
            project = project == null && pinned != null ? pinned.projectId() : project;
        }
        if (project == null) {
            notice("mods.notice.external", title(parent.projectId()));
            return null;
        }
        if (isPresent(project)) {
            return null;
        }
        List<ModVersion> candidates = pinned != null && pinned.projectId().equals(project) && pinned.file() != null
                && pinned.fits(target) ? List.of(pinned) : catalog.versions(project, target);
        if (candidates.isEmpty()) {
            throw new UserException("error.mods.dependency", title(parent.projectId()), title(project),
                    target.gameVersion());
        }
        for (ModVersion candidate : candidates) {
            if (candidate.side().worksOnServer()) {
                return candidate;
            }
        }
        notice("mods.notice.client-only", title(parent.projectId()), title(project));
        return null;
    }

    private boolean isPresent(String project) {
        // An installed version for another Minecraft version does not help, so it is replaced.
        return planned.containsKey(project)
                || installed.stream().anyMatch(mod -> mod.isProject(project) && mod.version().fits(target));
    }

    private void checkIncompatible() throws IOException, InterruptedException, UserException {
        List<ModVersion> all = new ArrayList<>(planned.values());
        installed.stream().filter(InstalledMod::isKnown).map(InstalledMod::version)
                .filter(version -> !planned.containsKey(version.projectId())).forEach(all::add);
        for (ModVersion version : all) {
            for (Dependency excluded : version.dependencies(Dependency.Type.INCOMPATIBLE)) {
                for (ModVersion other : all) {
                    boolean isNew = planned.containsValue(version) || planned.containsValue(other);
                    if (isNew && other != version && excluded.matches(other)) {
                        throw new UserException("error.mods.incompatible", title(version.projectId()),
                                title(other.projectId()));
                    }
                }
            }
        }
    }

    private List<InstalledMod> replaced(ModVersion version) {
        return installed.stream().filter(mod -> mod.isProject(version.projectId())).toList();
    }

    private void notice(String key, String... arguments) {
        Notice notice = new Notice(key, List.of(arguments));
        if (!notices.contains(notice)) {
            notices.add(notice);
        }
    }

    private String title(String project) throws IOException, InterruptedException, UserException {
        loadTitles(Set.of(project));
        return titles.get(project);
    }

    private void loadTitles(Set<String> projects) throws IOException, InterruptedException, UserException {
        Set<String> missing = projects.stream().filter(id -> !titles.containsKey(id)).collect(Collectors.toSet());
        Map<String, ModProject> loaded = catalog.projects(missing);
        missing.forEach(id -> titles.put(id, loaded.containsKey(id) ? loaded.get(id).title() : id));
    }

}
