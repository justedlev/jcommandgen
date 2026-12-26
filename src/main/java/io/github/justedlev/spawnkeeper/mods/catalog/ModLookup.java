package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.mods.catalog.InstallPlan.Notice;
import io.github.justedlev.spawnkeeper.mods.catalog.ModVersion.Dependency;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Finds the mods that other mods need, and collects what the user should know about them.
 */
@RequiredArgsConstructor
final class ModLookup {

    private final ModCatalog catalog;
    private final ModTarget target;
    private final Map<String, String> titles = new HashMap<>();
    private final Map<String, ModVersion> pinned = new HashMap<>();
    private final List<Notice> notices = new ArrayList<>();

    /**
     * Returns the project a dependency belongs to, or nothing if it is not in the catalog.
     */
    Optional<String> project(Dependency dependency) throws IOException, InterruptedException, UserException {
        if (dependency.projectId() != null || dependency.versionId() == null) {
            return Optional.ofNullable(dependency.projectId());
        }
        return pinned(dependency).map(ModVersion::projectId);
    }

    /**
     * Returns the versions of the dependency that fit: the one its author chose, or else all, best first.
     */
    List<ModVersion> candidates(String project, Dependency dependency)
            throws IOException, InterruptedException, UserException {
        Optional<ModVersion> chosen = pinned(dependency)
                .filter(version -> version.projectId().equals(project) && version.file() != null
                        && version.fits(target));
        return chosen.isPresent() ? List.of(chosen.get()) : catalog.versions(project, target);
    }

    /**
     * Returns the version that the author of the mod chose, or nothing if there is none or it is not in the catalog.
     */
    private Optional<ModVersion> pinned(Dependency dependency)
            throws IOException, InterruptedException, UserException {
        String id = dependency.versionId();
        if (id == null) {
            return Optional.empty();
        }
        if (!pinned.containsKey(id)) {
            pinned.put(id, catalog.versions(List.of(id)).get(id));
        }
        return Optional.ofNullable(pinned.get(id));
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
