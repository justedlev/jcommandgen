package io.github.justedlev.spawnkeeper.mods.local;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The mod loader and Minecraft version of a client or server.
 *
 * @param minecraftVersion an empty string if it is not known
 */
public record GameSetup(Loader loader, String minecraftVersion) {

    static final GameSetup UNKNOWN = new GameSetup(Loader.UNKNOWN, "");

    /**
     * A problem to show to the user. The key refers to a text in the {@code i18n} resource bundle.
     */
    public record Warning(String key, List<Object> arguments) {

        private static Warning of(String key, Object... arguments) {
            return new Warning(key, List.of(arguments));
        }
    }

    /**
     * Fills in what is not known here.
     */
    GameSetup or(GameSetup other) {
        return new GameSetup(
                loader.isKnown() ? loader : other.loader,
                minecraftVersion.isEmpty() ? other.minecraftVersion : minecraftVersion
        );
    }

    /**
     * Reasons why mods of the client may not work on the server.
     */
    static List<Warning> compare(GameSetup client, GameSetup server) {
        return Stream.of(
                compareLoaders(client.loader, server.loader),
                compareVersions(client.minecraftVersion, server.minecraftVersion)
        ).flatMap(Optional::stream).toList();
    }

    private static Optional<Warning> compareLoaders(Loader client, Loader server) {
        if (server == Loader.NONE) {
            return Optional.of(Warning.of("mods.warning.loader.none"));
        }
        if (!server.isKnown()) {
            return Optional.of(Warning.of("mods.warning.loader.server"));
        }
        if (!client.isKnown()) {
            return Optional.of(Warning.of("mods.warning.loader.client", server.title()));
        }
        return Optional.of(client)
                .filter(loader -> !server.loads(loader))
                .map(loader -> Warning.of("mods.warning.loader.different", loader.title(), server.title()));
    }

    private static Optional<Warning> compareVersions(String client, String server) {
        if (server.isEmpty()) {
            return Optional.of(Warning.of("mods.warning.version.server"));
        }
        if (client.isEmpty()) {
            return Optional.of(Warning.of("mods.warning.version.client", server));
        }
        return Optional.of(client)
                .filter(version -> !version.equals(server))
                .map(version -> Warning.of("mods.warning.version.different", version, server));
    }
}
