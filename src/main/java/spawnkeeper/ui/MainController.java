package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import spawnkeeper.UserException;
import spawnkeeper.files.Eula;
import spawnkeeper.model.ServerProfile;
import spawnkeeper.server.Server;
import spawnkeeper.server.ServerState;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public class MainController {

    /** Each language is named in that language, so people can find their own. */
    private static final Map<String, String> LANGUAGES = new TreeMap<>(Map.of("en", "English", "ru", "Русский"));

    private final UiContext context;
    private final Texts texts;
    // Server threads update their own state; the window reads it at a fixed rate, however much a server logs.
    private final Timeline refresh = new Timeline(new KeyFrame(Duration.millis(200), event -> refresh()));
    private final ContextMenu menu = new ContextMenu();
    private List<ServerState> shownStates = List.of();
    private String maxPlayers = "";
    private boolean exiting;

    @FXML private ListView<Server> serverList;
    @FXML private MFXButton menuButton;
    @FXML private VBox emptyPane;
    @FXML private VBox serverPane;
    @FXML private Label serverName;
    @FXML private Label stateLabel;
    @FXML private Label playersValue;
    @FXML private Label uptimeValue;
    @FXML private Label memoryValue;
    @FXML private Label portValue;
    @FXML private MFXButton startButton;
    @FXML private MFXButton stopButton;
    @FXML private MFXButton restartButton;
    @FXML private MFXButton killButton;
    @FXML private TabPane tabs;
    @FXML private Tab propertiesTab;
    @FXML private Tab backupsTab;
    @FXML private ConsoleController consoleController;
    @FXML private PropertiesController propertiesController;
    @FXML private SettingsController settingsController;
    @FXML private BackupsController backupsController;

    public MainController(UiContext context) {
        this.context = context;
        this.texts = context.texts();
    }

    @FXML
    void initialize() {
        menu.getItems().setAll(languageMenu());

        serverList.setCellFactory(list -> new ServerCell());
        serverList.getSelectionModel().selectedItemProperty().addListener((property, old, server) -> show(server));
        tabs.getSelectionModel().selectedItemProperty().addListener((property, old, tab) -> {
            if (tab == propertiesTab) {
                propertiesController.refresh();
            } else if (tab == backupsTab) {
                backupsController.refresh();
            }
        });
        settingsController.onSaved(this::refreshProfile);
        propertiesController.onLoaded(this::showProperties);
        settingsController.onRemoved(() -> reloadServers(null));
        emptyPane.managedProperty().bind(emptyPane.visibleProperty());
        reloadServers(null);
        // Otherwise the settings button, as the first control, would be highlighted when the window opens.
        Platform.runLater(serverList::requestFocus);
        refresh.setCycleCount(Timeline.INDEFINITE);
        refresh.play();
    }

    /** Stops updating this window. Called before it is replaced by one in another language. */
    public void dispose() {
        refresh.stop();
    }

    @FXML
    void toggleMenu() {
        if (menu.isShowing()) {
            menu.hide();
        } else {
            menu.show(menuButton, Side.BOTTOM, 0, 4);
        }
    }

    @FXML
    void createServer() {
        new NewServerDialog(context).showAndWait().ifPresent(this::add);
    }

    @FXML
    void importServer() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(texts.get("import.title"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(texts.get("filter.jar"), "*.jar"));
        File file = chooser.showOpenDialog(context.dialogs().owner());
        if (file != null) {
            Path jar = file.toPath().toAbsolutePath();
            Path folder = jar.getParent().getFileName();
            add(ServerProfile.create(folder == null ? "Minecraft" : folder.toString(), jar));
        }
    }

    @FXML
    void start() {
        Server server = selected();
        Path directory = server.profile().directoryPath();
        try {
            if (!Eula.isAccepted(directory)) {
                if (!context.dialogs().acceptEula(() -> context.openDocument().accept(Eula.URL))) {
                    return;
                }
                Eula.setAccepted(directory, true);
            }
            server.start();
            tabs.getSelectionModel().selectFirst();
            refresh();
        } catch (UserException | IOException e) {
            context.dialogs().error(e);
        }
    }

    @FXML
    void stop() {
        selected().process().stop();
        refresh();
    }

    @FXML
    void restart() {
        selected().restart();
        refresh();
    }

    @FXML
    void kill() {
        Server server = selected();
        if (context.dialogs().confirm(texts.get("kill.confirm", server.profile().name()), texts.get("action.kill"))) {
            server.process().kill();
            refresh();
        }
    }

    @FXML
    void openFolder() {
        context.openDocument().accept(selected().profile().directoryPath().toUri().toString());
    }

    /** Exits, after finishing backup work and stopping the running servers if the user agrees. */
    public void exit() {
        boolean active = context.manager().hasActiveServers();
        if (!context.manager().hasUnfinishedWork()) {
            Platform.exit();
        } else if (!exiting) {
            if (context.dialogs().confirm(texts.get(active ? "exit.confirm" : "exit.backup.confirm"),
                    texts.get(active ? "exit.stop" : "exit.backup.finish"))) {
                // The regular refresh stops the servers and exits when everything has finished.
                exiting = true;
                refresh();
            }
        } else if (!active) {
            context.dialogs().info(texts.get("exit.backup.waiting"));
        } else if (context.dialogs().confirm(texts.get("exit.waiting"), texts.get("exit.force"),
                texts.get("exit.keep-waiting"))) {
            context.manager().killAll();
        }
    }

    private Menu languageMenu() {
        Menu languages = new Menu(texts.get("menu.language"));
        ToggleGroup group = new ToggleGroup();
        LANGUAGES.forEach((code, name) -> {
            RadioMenuItem item = new RadioMenuItem(name);
            item.setToggleGroup(group);
            item.setSelected(code.equals(texts.language()));
            item.setOnAction(event -> {
                if (!code.equals(texts.language())) {
                    // The menu is still handling the click, so replace the window afterwards.
                    Platform.runLater(() -> context.changeLanguage().accept(code));
                }
            });
            languages.getItems().add(item);
        });
        return languages;
    }

    private void add(ServerProfile profile) {
        try {
            reloadServers(context.manager().add(profile));
        } catch (UserException | IOException e) {
            context.dialogs().error(e);
        }
    }

    private Server selected() {
        return serverList.getSelectionModel().getSelectedItem();
    }

    private void reloadServers(Server selection) {
        serverList.getItems().setAll(context.manager().servers());
        if (selection != null) {
            serverList.getSelectionModel().select(selection);
        } else {
            serverList.getSelectionModel().selectFirst();
        }
        show(selected());
    }

    private void refreshProfile() {
        ServerProfile profile = selected().profile();
        serverName.setText(profile.name());
        memoryValue.setText(texts.get("unit.mb", profile.maxRamMb()));
        serverList.refresh();
    }

    private void showProperties(Map<String, String> properties) {
        maxPlayers = properties.getOrDefault("max-players", "20");
        portValue.setText(properties.getOrDefault("server-port", "25565"));
    }

    private void show(Server server) {
        emptyPane.setVisible(server == null);
        serverPane.setVisible(server != null);
        if (server != null) {
            refreshProfile();
            consoleController.show(server);
            propertiesController.show(server);
            settingsController.show(server);
            backupsController.show(server);
            refresh();
        }
    }

    private void refresh() {
        if (exiting) {
            if (context.manager().hasUnfinishedWork()) {
                context.manager().stopIdle();
            } else if (!context.dialogs().isShowingError()) {
                Platform.exit();
                return;
            }
        }
        List<ServerState> states = serverList.getItems().stream().map(item -> item.process().state()).toList();
        if (!states.equals(shownStates)) {
            shownStates = states;
            serverList.refresh();
        }
        Server server = selected();
        if (server == null) {
            return;
        }
        ServerState state = server.process().state();
        stateLabel.setText(texts.get("state." + state));
        stateLabel.getStyleClass().setAll("label", "pill", styleClass(state));
        playersValue.setText(state.isActive() ? server.process().players().size() + " / " + maxPlayers : "\u2013");
        java.time.Duration uptime = server.process().uptime();
        uptimeValue.setText(state.isActive() ? String.format("%d:%02d:%02d",
                uptime.toHours(), uptime.toMinutesPart(), uptime.toSecondsPart()) : "\u2013");
        boolean canStop = state == ServerState.STARTING || state == ServerState.RUNNING;
        setShown(startButton, !state.isActive());
        setShown(stopButton, canStop);
        setShown(restartButton, canStop);
        setShown(killButton, state == ServerState.STOPPING);
        startButton.setDisable(exiting || server.isBusy());
        consoleController.refresh();
        settingsController.refresh();
        backupsController.refreshState();
    }

    private static void setShown(MFXButton button, boolean shown) {
        button.setVisible(shown);
        button.setManaged(shown);
    }

    private static String styleClass(ServerState state) {
        return state.name().toLowerCase(Locale.ROOT);
    }

    private final class ServerCell extends ListCell<Server> {

        private final Label name = new Label();
        private final Label status = new Label();
        private final StackPane icon = new StackPane(new MFXFontIcon("fas-server", 14));
        private final HBox content = new HBox(10, icon, new VBox(name, status));

        private ServerCell() {
            content.setAlignment(Pos.CENTER_LEFT);
            name.getStyleClass().add("section");
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(Server server, boolean empty) {
            super.updateItem(server, empty);
            setGraphic(empty ? null : content);
            if (!empty) {
                ServerState state = server.process().state();
                name.setText(server.profile().name());
                status.setText(texts.get("state." + state));
                status.getStyleClass().setAll("label", "caption", styleClass(state));
                icon.getStyleClass().setAll("tile", styleClass(state));
            }
        }

    }

}
