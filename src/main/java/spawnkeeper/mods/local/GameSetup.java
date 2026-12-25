package spawnkeeper.mods.local;

import java.util.ArrayList;
import java.util.List;

/**
 * The mod loader and Minecraft version of a client or server.
 *
 * @param minecraftVersion an empty string if it is not known
 */
public record GameSetup(Loader loader, String minecraftVersion) {

    static final GameSetup UNKNOWN = new GameSetup(Loader.UNKNOWN, "");

    /** A problem to show to the user. The key refers to a text in the {@code i18n} resource bundle. */
    public record Warning(String key, List<Object> arguments) {

        private static Warning of(String key, Object... arguments) {
            return new Warning(key, List.of(arguments));
        }

    }

    /** Fills in what is not known here. */
    GameSetup or(GameSetup other) {
        return new GameSetup(loader.isKnown() ? loader : other.loader,
                minecraftVersion.isEmpty() ? other.minecraftVersion : minecraftVersion);
    }

    /** Reasons why mods of the client may not work on the server. */
    static List<Warning> compare(GameSetup client, GameSetup server) {
        List<Warning> warnings = new ArrayList<>();
        if (server.loader == Loader.NONE) {
            warnings.add(Warning.of("mods.warning.loader.none"));
        } else if (!server.loader.isKnown()) {
            warnings.add(Warning.of("mods.warning.loader.server"));
        } else if (!client.loader.isKnown()) {
            warnings.add(Warning.of("mods.warning.loader.client", server.loader.title()));
        } else if (client.loader != server.loader) {
            warnings.add(Warning.of("mods.warning.loader.different", client.loader.title(), server.loader.title()));
        }
        if (server.minecraftVersion.isEmpty()) {
            warnings.add(Warning.of("mods.warning.version.server"));
        } else if (client.minecraftVersion.isEmpty()) {
            warnings.add(Warning.of("mods.warning.version.client", server.minecraftVersion));
        } else if (!client.minecraftVersion.equals(server.minecraftVersion)) {
            warnings.add(Warning.of("mods.warning.version.different",
                    client.minecraftVersion, server.minecraftVersion));
        }
        return warnings;
    }

}
