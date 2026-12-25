package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.util.StringConverter;
import spawnkeeper.files.Backups.Backup;
import spawnkeeper.files.Backups.Kind;
import spawnkeeper.files.Backups;
import spawnkeeper.model.BackupSchedule;
import spawnkeeper.server.AutomaticBackups;
import spawnkeeper.server.Server;
import spawnkeeper.server.WorldBackup;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.stream.Stream;

public class BackupsController {

    private static final List<Integer> INTERVALS = List.of(0, 1, 2, 3, 6, 12, 24);
    private static final List<Integer> KEEP = List.of(3, 5, 10, 20, 50, 100);

    private final UiContext context;
    private final Texts texts;
    private Server server;
    private int refreshes;
    private boolean loading;
    private AutomaticBackups.Result shownResult;

    @FXML private MFXButton createButton;
    @FXML private MFXButton restoreButton;
    @FXML private MFXButton deleteButton;
    @FXML private Label status;
    @FXML private ComboBox<Integer> interval;
    @FXML private ComboBox<Integer> keep;
    @FXML private Label progress;
    @FXML private Label problem;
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
                        backup.kind() == Kind.REPLACED_WORLD ? "fas-folder" : "fas-box-archive", 14));
            }
        });
        // The buttons must never act on a selection that has just changed or disappeared.
        backups.getSelectionModel().selectedItemProperty().addListener(selection -> refreshState());
        interval.setConverter(converter(hours ->
                hours == 0 ? texts.get("backups.auto.off") : texts.get("unit.hours", hours)));
        keep.setConverter(converter(Object::toString));
        Stream.of(interval, keep).forEach(box -> box.valueProperty().addListener((observable, old, value) -> {
            if (!loading) {
                saveSchedule();
            }
        }));
        problem.managedProperty().bind(problem.visibleProperty());
    }

    private static StringConverter<Integer> converter(Function<Integer, String> toText) {
        return new StringConverter<>() {
            @Override
            public String toString(Integer value) {
                return value == null ? "" : toText.apply(value);
            }

            @Override
            public Integer fromString(String text) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private void showSchedule() {
        BackupSchedule schedule = server.automaticBackups().schedule();
        loading = true;
        select(interval, INTERVALS, schedule.intervalHours());
        select(keep, KEEP, schedule.keep());
        loading = false;
        keep.setDisable(!schedule.enabled());
    }

    /** Also offers a value that is not in the list, because the file with the settings can contain any number. */
    private static void select(ComboBox<Integer> box, List<Integer> values, int value) {
        box.getItems().setAll(Stream.concat(values.stream(), Stream.of(value)).distinct().sorted().toList());
        box.setValue(value);
    }

    private void saveSchedule() {
        try {
            context.manager().updateBackups(server, new BackupSchedule(interval.getValue(), keep.getValue()));
            keep.setDisable(!server.automaticBackups().schedule().enabled());
        } catch (IOException e) {
            showSchedule();
            context.dialogs().error(e);
        }
        refreshState();
    }

    void show(Server newServer) {
        server = newServer;
        status.setText("");
        showSchedule();
        showResult(server.automaticBackups().result());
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
        String label = switch (backup.kind()) {
            case ARCHIVE -> name;
            case AUTOMATIC -> texts.get("backups.automatic", name);
            case REPLACED_WORLD -> texts.get("backups.replaced", name);
        };
        return label + "   " + megabytes(backup.size());
    }

    private String megabytes(long bytes) {
        return texts.get("unit.mb", String.format("%.1f", bytes / (1024.0 * 1024.0)));
    }

    private void showResult(AutomaticBackups.Result result) {
        shownResult = result;
        boolean failed = result != null && result.error() != null;
        problem.setVisible(failed);
        problem.setText(failed ? texts.get(
                result.created() == null ? "backups.auto.failed" : "backups.auto.cleanup-failed",
                DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                        .withLocale(Locale.forLanguageTag(texts.language()))
                        .format(result.time().atZone(ZoneId.systemDefault())),
                texts.describe(result.error())) : "");
    }

    void refreshState() {
        AutomaticBackups automatic = server.automaticBackups();
        AutomaticBackups.Result result = automatic.result();
        if (result != shownResult) {
            showResult(result);
            refresh();
        }
        progress.setText(automatic.isWorking() ? texts.get("backups.auto.running") : "");
        boolean working = server.isBusy();
        createButton.setDisable(working);
        Backup selected = backups.getSelectionModel().getSelectedItem();
        restoreButton.setDisable(working || server.process().state().isActive()
                || selected == null || selected.kind() == Kind.REPLACED_WORLD);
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
        String question = backup.kind() == Kind.REPLACED_WORLD
                ? "backups.delete.confirm.replaced" : "backups.delete.confirm";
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
