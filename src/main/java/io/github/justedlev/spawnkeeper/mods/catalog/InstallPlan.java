package io.github.justedlev.spawnkeeper.mods.catalog;

import java.util.List;

/**
 * Changes to the mods of a server, to be shown before they are made.
 */
public record InstallPlan(ModTarget target, List<Change> changes, List<Notice> notices) {

    /**
     * @param replaced   the installed files that this version replaces
     * @param dependency whether another mod needs this one, and the user did not choose it
     */
    public record Change(ModVersion version, String title, List<InstalledMod> replaced, boolean dependency) {
    }

    /**
     * Something the user should know. The key refers to a text in the {@code i18n} resource bundle.
     */
    public record Notice(String key, List<String> arguments) {
    }

    public long size() {
        return changes.stream().mapToLong(change -> change.version().file().size()).sum();
    }
}
