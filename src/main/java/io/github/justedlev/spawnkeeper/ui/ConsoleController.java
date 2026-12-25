package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.server.ConsoleLog;
import io.github.justedlev.spawnkeeper.server.Server;
import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXTextField;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.fxml.FXML;
import javafx.geometry.Orientation;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.SelectionMode;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.util.ArrayList;
import java.util.List;

public class ConsoleController {

    private final UiContext context;
    private final Texts texts;
    private final List<String> history = new ArrayList<>();
    private int historyIndex;
    private Server server;
    private long position;

    @FXML private Label javaHint;
    @FXML private MFXButton clearButton;
    @FXML private ListView<String> lines;
    @FXML private Label playersTitle;
    @FXML private ListView<String> players;
    @FXML private MFXTextField command;
    @FXML private MFXButton sendButton;

    public ConsoleController(UiContext context) {
        this.context = context;
        this.texts = context.texts();
    }

    @FXML
    void initialize() {
        javaHint.managedProperty().bind(javaHint.visibleProperty());
        lines.setCellFactory(list -> new LineCell());
        lines.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        MenuItem copy = new MenuItem(texts.get("console.copy"));
        copy.setOnAction(event -> copySelection());
        MenuItem clear = new MenuItem(texts.get("console.clear"));
        clear.setOnAction(event -> clear());
        lines.setContextMenu(new ContextMenu(copy, clear));
        BooleanBinding empty = Bindings.isEmpty(lines.getItems());
        clear.disableProperty().bind(empty);
        clearButton.disableProperty().bind(empty);
        players.setPlaceholder(new Label(texts.get("console.players.none")));
        players.setCellFactory(list -> new PlayerCell());
        command.addEventFilter(KeyEvent.KEY_PRESSED, this::browseHistory);
    }

    void show(Server newServer) {
        server = newServer;
        position = 0;
        lines.getItems().clear();
        history.clear();
        historyIndex = 0;
        command.clear();
        refresh();
    }

    void refresh() {
        ConsoleLog.Chunk chunk = server.process().log().readSince(position);
        if (!chunk.lines().isEmpty()) {
            // After clearing, the scroll bar keeps its old position until the next layout.
            boolean follow = lines.getItems().isEmpty() || isScrolledToEnd();
            position = chunk.position();
            lines.getItems().addAll(chunk.lines());
            int excess = lines.getItems().size() - context.configuration().consoleLines();
            if (excess > 0) {
                lines.getItems().remove(0, excess);
            }
            if (follow) {
                lines.scrollTo(lines.getItems().size() - 1);
            }
        }
        List<String> online = server.process().players();
        if (!online.equals(players.getItems())) {
            players.getItems().setAll(online);
        }
        playersTitle.setText(texts.get("console.players", online.size()));
        javaHint.setVisible(server.process().needsNewerJava());
        boolean active = server.process().state().isActive();
        command.setDisable(!active);
        sendButton.setDisable(!active);
    }

    @FXML
    void send() {
        String text = command.getText().trim();
        // Commands typed in the game start with a slash, but console commands do not.
        String line = text.startsWith("/") ? text.substring(1) : text;
        if (!line.isBlank()) {
            server.process().send(line);
            history.add(text);
            historyIndex = history.size();
            command.clear();
            lines.scrollTo(lines.getItems().size() - 1);
            refresh();
        }
    }

    @FXML
    void clear() {
        server.process().log().clear();
        lines.getItems().clear();
    }

    private boolean isScrolledToEnd() {
        return lines.lookupAll(".scroll-bar").stream()
                .map(node -> (ScrollBar) node)
                .filter(bar -> bar.getOrientation() == Orientation.VERTICAL && bar.isVisible())
                .allMatch(bar -> bar.getValue() >= bar.getMax() - 0.001);
    }

    boolean hasSelection() {
        return !lines.getSelectionModel().isEmpty();
    }

    void selectAll() {
        lines.getSelectionModel().selectAll();
    }

    void copySelection() {
        if (!hasSelection()) {
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(String.join("\n", lines.getSelectionModel().getSelectedItems()));
        Clipboard.getSystemClipboard().setContent(content);
    }

    private void browseHistory(KeyEvent event) {
        int step = event.getCode() == KeyCode.UP ? -1 : event.getCode() == KeyCode.DOWN ? 1 : 0;
        if (step != 0) {
            historyIndex = Math.max(0, Math.min(history.size(), historyIndex + step));
            command.setText(historyIndex < history.size() ? history.get(historyIndex) : "");
            command.end();
            event.consume();
        }
    }

    private static final class LineCell extends ListCell<String> {

        @Override
        protected void updateItem(String line, boolean empty) {
            super.updateItem(line, empty);
            getStyleClass().removeAll("warning", "error", "command");
            setText(empty ? null : line);
            if (!empty) {
                if (line.startsWith("> ")) {
                    getStyleClass().add("command");
                } else if (line.matches("^\\[.*?(ERROR|FATAL)].*") || line.contains("Exception")) {
                    getStyleClass().add("error");
                } else if (line.matches("^\\[.*?WARN].*")) {
                    getStyleClass().add("warning");
                }
            }
        }

    }

    private final class PlayerCell extends ListCell<String> {

        private final ContextMenu menu = new ContextMenu(
                item("player.op", "op "), item("player.deop", "deop "), item("player.kick", "kick "), ban());

        private MenuItem item(String key, String prefix) {
            MenuItem item = new MenuItem(texts.get(key));
            item.setOnAction(event -> server.process().send(prefix + getItem()));
            return item;
        }

        private MenuItem ban() {
            MenuItem item = new MenuItem(texts.get("player.ban"));
            item.setOnAction(event -> {
                String player = getItem();
                if (context.dialogs().confirm(texts.get("player.ban.confirm", player), texts.get("player.ban"))) {
                    server.process().send("ban " + player);
                }
            });
            return item;
        }

        @Override
        protected void updateItem(String player, boolean empty) {
            super.updateItem(player, empty);
            setText(empty ? null : player);
            setGraphicTextGap(8);
            setGraphic(empty ? null : new MFXFontIcon("fas-user", 12));
            setContextMenu(empty ? null : menu);
        }

    }

}
