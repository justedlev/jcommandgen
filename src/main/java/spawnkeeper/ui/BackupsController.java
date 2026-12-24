package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import spawnkeeper.files.Backups.Backup;
import spawnkeeper.files.Backups;
import spawnkeeper.server.Server;
import spawnkeeper.server.WorldBackup;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.function.Function;

public class BackupsController {

    private final UiContext context;
    private final Texts texts;
    private Server server;

    @FXML private MFXButton createButton;
    @FXML private MFXButton restoreButton;
    @FXML private Label status;
    @FXML private ListView<Backup> backups;

    public BackupsController(UiContext context) {
        this.context = context;
        this.texts = context.texts();
    }

    @FXML
    void initialize() {
        backups.setPlaceholder(new Label(texts.get("backups.none")));
        backups.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Backup backup, boolean empty) {
                super.updateItem(backup, empty);
                setText(empty ? null : backup.file().getFileName() + "   "
                        + texts.get("unit.mb", String.format("%.1f", backup.size() / (1024.0 * 1024.0))));
                setGraphicTextGap(10);
                setGraphic(empty ? null : new MFXFontIcon("fas-box-archive", 14));
            }
        });
    }

    void show(Server newServer) {
        server = newServer;
        status.setText("");
        refresh();
        refreshState();
    }

    void refresh() {
        if (server == null) {
            return;
        }
        try {
            backups.getItems().setAll(Backups.list(server.profile().directoryPath()));
        } catch (IOException e) {
            backups.getItems().clear();
            status.setText(texts.describe(e));
        }
    }

    void refreshState() {
        boolean working = server.isBusy();
        createButton.setDisable(working);
        restoreButton.setDisable(working || server.process().state().isActive()
                || backups.getSelectionModel().getSelectedItem() == null);
    }

    @FXML
    void create() {
        Server target = server;
        run(target, "backups.running", () -> WorldBackup.create(target),
                file -> texts.get("backups.done", file.getFileName()));
    }

    @FXML
    void restore() {
        Server target = server;
        Backup backup = backups.getSelectionModel().getSelectedItem();
        if (context.dialogs().confirm(texts.get("backups.restore.confirm", backup.file().getFileName()),
                texts.get("backups.restore"))) {
            run(target, "backups.restoring", () -> {
                WorldBackup.restore(target, backup.file());
                return null;
            }, result -> texts.get("backups.restored"));
        }
    }

    private <T> void run(Server target, String progressKey, Callable<T> work, Function<T, String> message) {
        status.setText(texts.get(progressKey));
        refreshState();
        context.background().run(work,
                result -> finish(target, message.apply(result)),
                error -> {
                    finish(target, "");
                    context.dialogs().error(error);
                });
    }

    private void finish(Server target, String message) {
        if (server == target) {
            status.setText(message);
            refresh();
            refreshState();
        }
    }

}
