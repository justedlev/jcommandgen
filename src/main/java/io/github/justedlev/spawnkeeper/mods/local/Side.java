package io.github.justedlev.spawnkeeper.mods.local;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * Where a mod is needed, as far as its own files say so.
 */
public enum Side {

    BOTH, SERVER, CLIENT, UNKNOWN;

    /**
     * The side of a file with several mods.
     */
    static Side of(Collection<Side> sides) {
        Set<Side> different = EnumSet.noneOf(Side.class);
        different.addAll(sides);
        if (different.contains(BOTH)) {
            return BOTH;
        }
        return different.size() == 1 ? different.iterator().next() : UNKNOWN;
    }
}
