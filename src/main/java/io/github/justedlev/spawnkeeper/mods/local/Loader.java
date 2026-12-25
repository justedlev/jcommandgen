package io.github.justedlev.spawnkeeper.mods.local;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The program that loads mods into the game. */
@Getter
@RequiredArgsConstructor
public enum Loader {

    FABRIC("Fabric"),
    FORGE("Forge"),
    NEOFORGE("NeoForge"),
    /** An official server, which ignores mods. */
    NONE(""),
    UNKNOWN("");

    private final String title;

    boolean isKnown() {
        return this != UNKNOWN;
    }

}
