package spawnkeeper.ui;

import javafx.stage.FileChooser;
import spawnkeeper.UserException;
import spawnkeeper.files.ForgeFiles;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Asks for the file that a server starts with. */
final class ServerFileChooser {

    private ServerFileChooser() {
    }

    /** Returns the file, or null if the user has chosen none or one that cannot start a server. */
    static File choose(UiContext context, FileChooser chooser) {
        List<String> patterns = new ArrayList<>(ForgeFiles.RUN_SCRIPTS);
        patterns.add(0, "*.jar");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(context.texts().get("filter.jar"), patterns));
        File chosen = chooser.showOpenDialog(context.dialogs().owner());
        try {
            return chosen == null ? null : ForgeFiles.serverFile(chosen.toPath()).toFile();
        } catch (UserException | IOException e) {
            context.dialogs().error(e);
            return null;
        }
    }

}
