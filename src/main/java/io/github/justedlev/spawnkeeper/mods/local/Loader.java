package io.github.justedlev.spawnkeeper.mods.local;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The program that loads mods into the game.
 */
@Getter
@RequiredArgsConstructor
public enum Loader {

    FABRIC("Fabric"),
    /**
     * Also loads mods for Fabric.
     */
    QUILT("Quilt"),
    FORGE("Forge"),
    NEOFORGE("NeoForge"),
    /**
     * An official server, which ignores mods.
     */
    NONE(""),
    UNKNOWN("");

    private final String title;

    boolean isKnown() {
        return this != UNKNOWN;
    }

    /**
     * Whether this loader can load mods made for the given one.
     */
    boolean loads(Loader mods) {
        return this == mods || this == QUILT && mods == FABRIC;
    }
}
