package io.github.justedlev.spawnkeeper.mods.catalog;

/**
 * A mod in the catalog, with all its versions.
 */
public record ModProject(String id, String title, String description, String author, long downloads) {

    public String page() {
        return "https://modrinth.com/mod/" + id;
    }
}
