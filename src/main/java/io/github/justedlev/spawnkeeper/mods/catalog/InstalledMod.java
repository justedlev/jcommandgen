package io.github.justedlev.spawnkeeper.mods.catalog;

/**
 * A mod file in a {@code mods} folder.
 *
 * @param version what the catalog knows about the file, or null if it does not know it
 * @param title   the name of the mod, or the file name if the mod is not known
 */
public record InstalledMod(ModFolder.Entry entry, ModVersion version, String title) {

    public boolean isKnown() {
        return version != null;
    }

    boolean isProject(String projectId) {
        return isKnown() && version.projectId().equals(projectId);
    }

}
