package spawnkeeper.ui;

import spawnkeeper.download.VersionCatalog;
import spawnkeeper.server.ServerManager;

import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Services shared by the controllers.
 *
 * @param serversDirectory where new servers are created by default
 */
public record UiContext(ServerManager manager, Path serversDirectory, VersionCatalog catalog, Background background,
                        Texts texts, Dialogs dialogs, Consumer<String> openDocument,
                        Consumer<String> changeLanguage) {
}
