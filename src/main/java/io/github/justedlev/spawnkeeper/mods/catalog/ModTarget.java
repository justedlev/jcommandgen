package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.mods.local.GameSetup;
import io.github.justedlev.spawnkeeper.mods.local.Loader;
import io.github.justedlev.spawnkeeper.mods.local.ServerSetup;

import java.nio.file.Files;
import java.util.regex.Pattern;

/** The Fabric server that mods must fit. */
public record ModTarget(String gameVersion) {

    static final String LOADER = "fabric";

    private static final Pattern VERSION = Pattern.compile("[\\w.+-][\\w.+ -]{0,63}");

    /** Fails instead of guessing when the loader or the Minecraft version is not certain. */
    static ModTarget detect(ServerProfile profile) throws UserException {
        if (!Files.isRegularFile(profile.jarPath())) {
            throw new UserException("error.jar.missing", profile.jarPath());
        }
        GameSetup setup = ServerSetup.detect(profile);
        if (setup.loader() != Loader.FABRIC) {
            throw new UserException("error.catalog.not-fabric");
        }
        if (!VERSION.matcher(setup.minecraftVersion()).matches()) {
            throw new UserException("error.catalog.unknown-version");
        }
        return new ModTarget(setup.minecraftVersion());
    }

}
