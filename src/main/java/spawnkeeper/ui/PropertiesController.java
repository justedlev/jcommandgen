package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXPasswordField;
import io.github.palexdev.materialfx.controls.MFXTextField;
import io.github.palexdev.materialfx.controls.MFXToggleButton;
import io.github.palexdev.materialfx.enums.FloatMode;
import javafx.beans.property.Property;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import spawnkeeper.files.PropertiesFile;
import spawnkeeper.server.Server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Edits {@code server.properties}. */
public class PropertiesController {

    /** Main settings with the defaults the server uses when they are missing. */
    private static final Map<String, String> COMMON = new LinkedHashMap<>();

    static {
        COMMON.put("motd", "A Minecraft Server");
        COMMON.put("gamemode", "survival");
        COMMON.put("difficulty", "easy");
        COMMON.put("max-players", "20");
        COMMON.put("server-port", "25565");
        COMMON.put("view-distance", "10");
        COMMON.put("level-name", "world");
        COMMON.put("level-seed", "");
        COMMON.put("online-mode", "true");
        COMMON.put("white-list", "false");
    }

    private static final Map<String, List<String>> CHOICES = Map.of(
            "gamemode", List.of("survival", "creative", "adventure", "spectator"),
            "difficulty", List.of("peaceful", "easy", "normal", "hard"));

    private final UiContext context;
    private final Texts texts;
    private final Map<String, String> changes = new LinkedHashMap<>();
    private Server server;
    private Consumer<Map<String, String>> onLoaded = values -> { };

    @FXML private MFXTextField filter;
    @FXML private Label status;
    @FXML private MFXButton saveButton;
    @FXML private Label newFileHint;
    @FXML private VBox rows;

    public PropertiesController(UiContext context) {
        this.context = context;
        this.texts = context.texts();
    }

    @FXML
    void initialize() {
        newFileHint.managedProperty().bind(newFileHint.visibleProperty());
        filter.textProperty().addListener((property, old, text) -> applyFilter());
    }

    /** Sets the action that receives the values every time the file is read. */
    void onLoaded(Consumer<Map<String, String>> action) {
        onLoaded = action;
    }

    void show(Server newServer) {
        server = newServer;
        filter.clear();
        reload();
    }

    /** Reads the file again unless that would discard edits. */
    void refresh() {
        if (server != null && changes.isEmpty()) {
            reload();
        }
    }

    @FXML
    void reload() {
        changes.clear();
        rows.getChildren().clear();
        Map<String, String> values;
        try {
            values = PropertiesFile.read(file());
        } catch (IOException e) {
            newFileHint.setVisible(false);
            saveButton.setDisable(true);
            status.setText(texts.describe(e));
            return;
        }
        newFileHint.setVisible(!Files.exists(file()));
        onLoaded.accept(values);
        VBox common = section("properties.common");
        COMMON.forEach((key, fallback) -> common.getChildren().add(
                row(key, texts.get("property." + key), values.getOrDefault(key, fallback))));
        Map<String, String> other = new TreeMap<>(values);
        other.keySet().removeAll(COMMON.keySet());
        if (!other.isEmpty()) {
            VBox section = section("properties.other");
            other.forEach((key, value) -> section.getChildren().add(row(key, null, value)));
        }
        updateStatus("");
        applyFilter();
    }

    boolean canSave() {
        return !saveButton.isDisabled();
    }

    @FXML
    void save() {
        try {
            PropertiesFile.update(file(), changes);
            boolean active = server.process().state().isActive();
            reload();
            status.setText(texts.get(active ? "properties.saved.restart" : "properties.saved"));
        } catch (IOException e) {
            context.dialogs().error(e);
        }
    }

    private Path file() {
        return server.profile().directoryPath().resolve("server.properties");
    }

    private VBox section(String key) {
        Label label = new Label(texts.get(key));
        label.getStyleClass().add("section");
        VBox section = new VBox(10, label);
        section.getStyleClass().add("card");
        section.managedProperty().bind(section.visibleProperty());
        rows.getChildren().add(section);
        return section;
    }

    private Node row(String key, String title, String value) {
        Label keyLabel = new Label(key);
        keyLabel.getStyleClass().add("property-key");
        VBox labels = title == null ? new VBox(keyLabel) : new VBox(new Label(title), keyLabel);
        labels.setPrefWidth(330);
        labels.setMinWidth(330);
        labels.setAlignment(Pos.CENTER_LEFT);
        Control editor = editor(key, value);
        HBox.setHgrow(editor, Priority.ALWAYS);
        HBox row = new HBox(12, labels, editor);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setUserData((key + " " + (title == null ? "" : title)).toLowerCase(Locale.ROOT));
        row.managedProperty().bind(row.visibleProperty());
        return row;
    }

    private Control editor(String key, String value) {
        if (value.equals("true") || value.equals("false")) {
            MFXToggleButton box = new MFXToggleButton();
            box.setSelected(Boolean.parseBoolean(value));
            return track(box, box.selectedProperty(), key, value);
        }
        if (CHOICES.getOrDefault(key, List.of()).contains(value)) {
            ComboBox<String> box = new ComboBox<>();
            box.getItems().setAll(CHOICES.get(key));
            box.setValue(value);
            box.setMaxWidth(Double.MAX_VALUE);
            return track(box, box.valueProperty(), key, value);
        }
        MFXTextField field = key.endsWith("password") ? new MFXPasswordField() : new MFXTextField();
        field.setFloatMode(FloatMode.DISABLED);
        field.setMaxWidth(Double.MAX_VALUE);
        field.setText(value);
        return track(field, field.textProperty(), key, value);
    }

    private Control track(Control control, Property<?> property, String key, String original) {
        control.setAccessibleText(key);
        property.addListener((observable, old, value) -> {
            if (value == null || value.toString().equals(original)) {
                changes.remove(key);
            } else {
                changes.put(key, value.toString());
            }
            updateStatus(changes.isEmpty() ? "" : texts.get("unsaved"));
        });
        return control;
    }

    private void updateStatus(String text) {
        status.setText(text);
        saveButton.setDisable(changes.isEmpty());
    }

    private void applyFilter() {
        String query = filter.getText().trim().toLowerCase(Locale.ROOT);
        for (Node section : rows.getChildren()) {
            boolean anyVisible = false;
            for (Node row : ((VBox) section).getChildren()) {
                if (row.getUserData() instanceof String searchable) {
                    row.setVisible(searchable.contains(query));
                    anyVisible |= row.isVisible();
                }
            }
            section.setVisible(anyVisible);
        }
    }

}
