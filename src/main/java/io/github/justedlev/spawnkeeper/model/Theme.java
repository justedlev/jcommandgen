package io.github.justedlev.spawnkeeper.model;

/**
 * The look of the application, as the user chose it. The names are saved, so do not change them.
 */
public enum Theme {

    /**
     * Follows the operating system.
     */
    SYSTEM,
    LIGHT,
    /**
     * Also used if nothing was chosen, because older versions only had this look.
     */
    DARK
}
