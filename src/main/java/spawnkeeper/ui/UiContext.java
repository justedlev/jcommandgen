package spawnkeeper.ui;

import spawnkeeper.download.VersionCatalog;
import spawnkeeper.server.ServerManager;

import java.util.function.Consumer;

/** Services shared by the controllers. */
public record UiContext(ServerManager manager, VersionCatalog catalog, Background background, Texts texts,
                        Dialogs dialogs, Consumer<String> openDocument, Consumer<String> changeLanguage) {
}
