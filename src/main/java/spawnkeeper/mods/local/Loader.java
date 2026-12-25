package spawnkeeper.mods.local;

/** The program that loads mods into the game. */
public enum Loader {

    FABRIC("Fabric"),
    FORGE("Forge"),
    NEOFORGE("NeoForge"),
    /** An official server, which ignores mods. */
    NONE(""),
    UNKNOWN("");

    private final String title;

    Loader(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }

    boolean isKnown() {
        return this != UNKNOWN;
    }

}
