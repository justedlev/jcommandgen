package spawnkeeper.ui;

import spawnkeeper.Configuration;
import spawnkeeper.download.VersionCatalog;
import spawnkeeper.mods.catalog.ServerMods;
import spawnkeeper.server.ServerManager;

import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Services shared by the controllers.
 *
 * @param configuration    technical settings
 * @param serversDirectory where new servers are created by default
 * @param shortcuts        changed keyboard shortcuts by menu item
 * @param releaseNotice    tells about a newer version of the application
 */
public record UiContext(Configuration configuration, ServerManager manager, Path serversDirectory,
                        VersionCatalog catalog, ServerMods mods, Background background, Texts texts,
                        Dialogs dialogs, Consumer<String> openDocument, Consumer<String> changeLanguage,
                        Map<String, String> shortcuts, Consumer<Map<String, String>> saveShortcuts,
                        ReleaseNotice releaseNotice) {
}
