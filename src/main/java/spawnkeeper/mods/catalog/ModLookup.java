package spawnkeeper.mods.catalog;

import spawnkeeper.UserException;
import spawnkeeper.mods.catalog.InstallPlan.Notice;
import spawnkeeper.mods.catalog.ModVersion.Dependency;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Finds the mods that other mods need, and collects what the user should know about them. */
final class ModLookup {

    private final ModCatalog catalog;
    private final ModTarget target;
    private final Map<String, String> titles = new HashMap<>();
    private final Map<String, ModVersion> pinned = new HashMap<>();
    private final List<Notice> notices = new ArrayList<>();

    ModLookup(ModCatalog catalog, ModTarget target) {
        this.catalog = catalog;
        this.target = target;
    }

    /** Returns the project a dependency belongs to, or null if it is not in the catalog. */
    String project(Dependency dependency) throws IOException, InterruptedException, UserException {
        if (dependency.projectId() != null || dependency.versionId() == null) {
            return dependency.projectId();
        }
        ModVersion version = pinned(dependency);
        return version == null ? null : version.projectId();
    }

    /** Returns the versions of the dependency that fit: the one its author chose, or else all, best first. */
    List<ModVersion> candidates(String project, Dependency dependency)
            throws IOException, InterruptedException, UserException {
        ModVersion version = dependency.versionId() == null ? null : pinned(dependency);
        return version != null && version.projectId().equals(project) && version.file() != null && version.fits(target)
                ? List.of(version) : catalog.versions(project, target);
    }

    private ModVersion pinned(Dependency dependency) throws IOException, InterruptedException, UserException {
        String id = dependency.versionId();
        if (!pinned.containsKey(id)) {
            pinned.put(id, catalog.versions(List.of(id)).get(id));
        }
        return pinned.get(id);
    }

    void know(Collection<InstalledMod> mods) {
        mods.stream().filter(InstalledMod::isKnown).forEach(mod -> know(mod.version().projectId(), mod.title()));
    }

    void know(String project, String title) {
        titles.put(project, title);
    }

    String title(String project) throws IOException, InterruptedException, UserException {
        loadTitles(Set.of(project));
        return titles.get(project);
    }

    void loadTitles(Set<String> projects) throws IOException, InterruptedException, UserException {
        Set<String> missing = projects.stream().filter(id -> !titles.containsKey(id)).collect(Collectors.toSet());
        Map<String, ModProject> loaded = catalog.projects(missing);
        missing.forEach(id -> titles.put(id, loaded.containsKey(id) ? loaded.get(id).title() : id));
    }

    void notice(String key, String... arguments) {
        Notice notice = new Notice(key, List.of(arguments));
        if (!notices.contains(notice)) {
            notices.add(notice);
        }
    }

    List<Notice> notices() {
        return List.copyOf(notices);
    }

}
