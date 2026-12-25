package io.github.justedlev.spawnkeeper.mods.catalog;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.mods.local.GameSetup;
import io.github.justedlev.spawnkeeper.mods.local.Loader;
import io.github.justedlev.spawnkeeper.mods.local.ServerSetup;

import java.nio.file.Files;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** The server that mods must fit. */
public record ModTarget(Loader loader, String gameVersion) {

    private static final Set<Loader> SUPPORTED = Set.of(Loader.FABRIC, Loader.FORGE, Loader.NEOFORGE);

    private static final Pattern VERSION = Pattern.compile("[\\w.+-][\\w.+ -]{0,63}");

    /** Fails instead of guessing when the loader or the Minecraft version is not certain. */
    static ModTarget detect(ServerProfile profile) throws UserException {
        if (!Files.isRegularFile(profile.jarPath())) {
            throw new UserException("error.jar.missing", profile.jarPath());
        }
        GameSetup setup = ServerSetup.detectCertain(profile);
        if (!SUPPORTED.contains(setup.loader())) {
            throw new UserException("error.catalog.loader");
        }
        if (!VERSION.matcher(setup.minecraftVersion()).matches()) {
            throw new UserException("error.catalog.unknown-version", setup.loader().title());
        }
        return new ModTarget(setup.loader(), setup.minecraftVersion());
    }

    /** The name of the loader on Modrinth. */
    String loaderId() {
        return loader.name().toLowerCase(Locale.ROOT);
    }

}
