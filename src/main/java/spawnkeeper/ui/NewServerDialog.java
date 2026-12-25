package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXProgressBar;
import io.github.palexdev.materialfx.controls.MFXTextField;
import io.github.palexdev.materialfx.controls.MFXToggleButton;
import io.github.palexdev.materialfx.enums.FloatMode;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.stage.DirectoryChooser;
import javafx.util.StringConverter;
import spawnkeeper.UserException;
import spawnkeeper.download.VersionCatalog.Download;
import spawnkeeper.download.VersionCatalog.Version;
import spawnkeeper.model.ServerProfile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Future;
import java.util.stream.Stream;

/** Downloads an official server into a new directory. */
final class NewServerDialog extends Dialog<ServerProfile> {

    private final UiContext context;
    private final Texts texts;
    private final MFXTextField name = new MFXTextField("Survival");
    private final ComboBox<Version> version = new ComboBox<>();
    private final MFXToggleButton snapshots = new MFXToggleButton();
    private final MFXTextField location = new MFXTextField();
    private final MFXButton browse = new MFXButton();
    private final MFXProgressBar progress = new MFXProgressBar();
    private final Label status = new Label();
    private final ButtonType createType;
    private final Button createButton;
    private List<Version> versions = List.of();
    private Future<?> work;

    NewServerDialog(UiContext context) {
        this.context = context;
        this.texts = context.texts();
        location.setText(context.serversDirectory().toString());
        createType = new ButtonType(texts.get("create.button"), ButtonBar.ButtonData.OK_DONE);
        setTitle(texts.get("create.title"));
        setHeaderText(null);
        getDialogPane().setContent(content());
        getDialogPane().getButtonTypes().setAll(createType,
                new ButtonType(texts.get("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE));
        context.dialogs().style(this);
        createButton = (Button) getDialogPane().lookupButton(createType);
        createButton.getStyleClass().add("primary");
        createButton.addEventFilter(ActionEvent.ACTION, event -> {
            // The dialog stays open until the download finishes.
            event.consume();
            create();
        });
        setOnHidden(event -> work.cancel(true));
        loadVersions();
    }

    private Node content() {
        for (MFXTextField field : List.of(name, location)) {
            field.setFloatMode(FloatMode.DISABLED);
            field.setMaxWidth(Double.MAX_VALUE);
        }
        version.setConverter(new StringConverter<>() {
            @Override
            public String toString(Version item) {
                return item == null ? "" : item.id();
            }

            @Override
            public Version fromString(String id) {
                throw new UnsupportedOperationException();
            }
        });
        version.setMaxWidth(Double.MAX_VALUE);
        snapshots.setText(texts.get("create.snapshots"));
        snapshots.setOnAction(event -> showVersions());
        browse.setText(texts.get("action.browse"));
        browse.setOnAction(event -> chooseLocation());
        progress.setMaxWidth(Double.MAX_VALUE);
        status.setWrapText(true);
        status.setMaxWidth(430);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPrefWidth(520);
        HBox.setHgrow(location, Priority.ALWAYS);
        grid.addRow(0, new Label(texts.get("create.name")), name);
        grid.addRow(1, new Label(texts.get("create.version")), version);
        grid.add(snapshots, 1, 2);
        grid.addRow(3, new Label(texts.get("create.location")), new HBox(8, location, browse));
        grid.add(progress, 0, 4, 2, 1);
        grid.add(status, 0, 5, 2, 1);
        GridPane.setHgrow(name, Priority.ALWAYS);
        return grid;
    }

    private void loadVersions() {
        setBusy(true, texts.get("create.loading"));
        work = context.background().run(context.catalog()::versions, loaded -> {
            versions = loaded;
            showVersions();
            setBusy(false, "");
        }, this::fail);
    }

    private void showVersions() {
        version.getItems().setAll(versions.stream()
                .filter(item -> snapshots.isSelected() || item.release()).toList());
        version.getSelectionModel().selectFirst();
    }

    private void chooseLocation() {
        DirectoryChooser chooser = new DirectoryChooser();
        File directory = chooser.showDialog(getDialogPane().getScene().getWindow());
        if (directory != null) {
            location.setText(directory.getPath());
        }
    }

    private void create() {
        if (versions.isEmpty()) {
            loadVersions();
            return;
        }
        String serverName = name.getText().trim();
        Version selected = version.getValue();
        Path directory;
        try {
            directory = directory(serverName, selected);
        } catch (UserException | IOException e) {
            status.setText(texts.describe(e));
            return;
        }
        setBusy(true, texts.get("create.downloading"));
        progress.setProgress(0);
        work = context.background().run(
                () -> context.catalog().download(selected, directory,
                        value -> Platform.runLater(() -> progress.setProgress(value))),
                download -> finish(serverName, download),
                this::fail);
    }

    private Path directory(String serverName, Version selected) throws UserException, IOException {
        if (serverName.isEmpty()) {
            throw new UserException("error.name.empty");
        }
        if (selected == null) {
            throw new UserException("error.version.empty");
        }
        String folder = serverName.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        if (folder.isEmpty()) {
            throw new UserException("error.name.invalid");
        }
        Path parent;
        try {
            parent = Path.of(location.getText().trim());
        } catch (InvalidPathException e) {
            throw new UserException("error.location.invalid");
        }
        if (!parent.isAbsolute()) {
            throw new UserException("error.location.invalid");
        }
        Path directory = parent.resolve(folder);
        if (Files.isDirectory(directory)) {
            try (Stream<Path> files = Files.list(directory)) {
                if (files.findAny().isPresent()) {
                    throw new UserException("error.folder.exists", directory);
                }
            }
        }
        return directory;
    }

    private void finish(String serverName, Download download) {
        if (!isShowing()) {
            return;
        }
        setResult(ServerProfile.create(serverName, download.jar()));
        close();
        int current = Runtime.version().feature();
        if (download.javaVersion() > current) {
            context.dialogs().info(texts.get("create.java", download.javaVersion(), current, download.javaVersion()));
        }
    }

    private void fail(Exception error) {
        setBusy(false, texts.describe(error));
        // The button repeats the step that failed: loading the versions or downloading the server.
        createButton.setText(texts.get("create.retry"));
        if (isShowing()) {
            // Make room for a message with several lines.
            getDialogPane().getScene().getWindow().sizeToScene();
        }
    }

    private void setBusy(boolean busy, String message) {
        progress.setProgress(MFXProgressBar.INDETERMINATE_PROGRESS);
        progress.setVisible(busy);
        status.setText(message);
        for (Node node : List.of(name, version, snapshots, location, browse)) {
            node.setDisable(busy);
        }
        createButton.setDisable(busy);
        createButton.setText(createType.getText());
    }

}
