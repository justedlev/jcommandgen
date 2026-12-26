package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.ForgeFiles;
import javafx.stage.FileChooser;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Asks for the file that a server starts with.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ServerFileChooser {

    /**
     * Returns the file, or nothing if the user has chosen none or one that cannot start a server.
     */
    static Optional<File> choose(UiContext context, FileChooser chooser) {
        List<String> patterns = new ArrayList<>(ForgeFiles.RUN_SCRIPTS);
        patterns.add(0, "*.jar");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(context.texts().get("filter.jar"), patterns));
        File chosen = chooser.showOpenDialog(context.dialogs().owner());
        if (chosen == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(ForgeFiles.serverFile(chosen.toPath()).toFile());
        } catch (UserException | IOException e) {
            context.dialogs().error(e);
            return Optional.empty();
        }
    }
}
