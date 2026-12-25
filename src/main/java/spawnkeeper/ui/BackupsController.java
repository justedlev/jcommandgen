package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import spawnkeeper.files.Backups.Backup;
import spawnkeeper.files.Backups.Kind;
import spawnkeeper.files.Backups;
import spawnkeeper.server.Server;
import spawnkeeper.server.WorldBackup;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;

public class BackupsController {

    private final UiContext context;
    private final Texts texts;
    private Server server;
    private int refreshes;

    @FXML private MFXButton createButton;
    @FXML private MFXButton restoreButton;
    @FXML private MFXButton deleteButton;
    @FXML private Label status;
    @FXML private Label total;
    @FXML private ListView<Backup> backups;

    public BackupsController(UiContext context) {
        this.context = context;
        this.texts = context.texts();
    }

    @FXML
    void initialize() {
        backups.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Backup backup, boolean empty) {
                super.updateItem(backup, empty);
                setText(empty ? null : describe(backup));
                setGraphicTextGap(10);
                setGraphic(empty ? null : new MFXFontIcon(
                        backup.kind() == Kind.ARCHIVE ? "fas-box-archive" : "fas-folder", 14));
            }
        });
        // The buttons must never act on a selection that has just changed or disappeared.
        backups.getSelectionModel().selectedItemProperty().addListener(selection -> refreshState());
    }

    void show(Server newServer) {
        server = newServer;
        status.setText("");
        // Measuring can take a while, and the backups of another server must not stay in the list meanwhile.
        showBackups(List.of(), "backups.loading");
        refresh();
        refreshState();
    }

    void refresh() {
        if (server == null) {
            return;
        }
        // An older refresh can finish later, and would bring back what has been deleted since.
        int current = ++refreshes;
        Path directory = server.profile().directoryPath();
        context.background().run(() -> Backups.list(directory), found -> {
            if (current == refreshes) {
                showBackups(found, "backups.none");
            }
        }, error -> {
            if (current == refreshes) {
                showBackups(List.of(), "backups.none");
                status.setText(texts.describe(error));
            }
        });
    }

    private void showBackups(List<Backup> found, String placeholder) {
        Backup selected = backups.getSelectionModel().getSelectedItem();
        backups.setPlaceholder(new Label(texts.get(placeholder)));
        backups.getItems().setAll(found);
        backups.getSelectionModel().clearSelection();
        if (selected != null) {
            found.stream().filter(backup -> backup.file().equals(selected.file())).findFirst()
                    .ifPresent(backups.getSelectionModel()::select);
        }
        total.setText(found.isEmpty() ? "" : texts.get("backups.total",
                megabytes(found.stream().mapToLong(Backup::size).sum())));
    }

    private String describe(Backup backup) {
        String name = backup.file().getFileName().toString();
        return (backup.kind() == Kind.ARCHIVE ? name : texts.get("backups.replaced", name))
                + "   " + megabytes(backup.size());
    }

    private String megabytes(long bytes) {
        return texts.get("unit.mb", String.format("%.1f", bytes / (1024.0 * 1024.0)));
    }

    void refreshState() {
        boolean working = server.isBusy();
        createButton.setDisable(working);
        Backup selected = backups.getSelectionModel().getSelectedItem();
        restoreButton.setDisable(working || server.process().state().isActive()
                || selected == null || selected.kind() != Kind.ARCHIVE);
        deleteButton.setDisable(working || selected == null);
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

    @FXML
    void delete() {
        Server target = server;
        Backup backup = backups.getSelectionModel().getSelectedItem();
        String question = backup.kind() == Kind.ARCHIVE
                ? "backups.delete.confirm" : "backups.delete.confirm.replaced";
        Path name = backup.file().getFileName();
        if (context.dialogs().confirmIrreversible(texts.get(question, name, megabytes(backup.size())),
                texts.get("backups.delete"))) {
            run(target, "backups.deleting", () -> {
                WorldBackup.delete(target, backup.file());
                return null;
            }, result -> texts.get("backups.deleted", name));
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
