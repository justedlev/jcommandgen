package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.Clipboard;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;
import spawnkeeper.UserException;
import spawnkeeper.files.Eula;
import spawnkeeper.files.FolderOpener;
import spawnkeeper.model.ServerProfile;
import spawnkeeper.server.ResourceUsage;
import spawnkeeper.server.Server;
import spawnkeeper.server.ServerPorts;
import spawnkeeper.server.ServerState;
import spawnkeeper.server.UsageMonitor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public class MainController {

    private static final String PROJECT = "https://github.com/justedlev/spawnkeeper";

    private final UiContext context;
    private final Texts texts;
    // Server threads update their own state; the window reads it at a fixed rate, however much a server logs.
    private final Timeline refresh = new Timeline(new KeyFrame(Duration.millis(200), event -> refresh()));
    private final UsageMonitor usage;
    private final UsageTexts usageTexts;
    private List<ServerState> shownStates = List.of();
    private List<Boolean> shownBackupProblems = List.of();
    private String maxPlayers = "";
    private boolean exiting;
    /** The server in the forms. The selection in the list can differ until the user decides about unsaved changes. */
    private Server shown;
    private boolean reloading;
    private UnsavedChanges unsavedChanges;
    private TextEditing editing;
    private Shortcuts shortcuts;

    @FXML private ListView<Server> serverList;
    @FXML private MenuButton appMenu;
    @FXML private MenuItem saveItem;
    @FXML private Menu editMenu;
    @FXML private MenuItem undoItem;
    @FXML private MenuItem redoItem;
    @FXML private MenuItem cutItem;
    @FXML private MenuItem copyItem;
    @FXML private MenuItem pasteItem;
    @FXML private MenuItem selectAllItem;
    @FXML private Menu viewMenu;
    @FXML private Menu serverMenu;
    @FXML private MenuItem startItem;
    @FXML private MenuItem stopItem;
    @FXML private MenuItem restartItem;
    @FXML private MenuItem killItem;
    @FXML private MenuItem backupItem;
    @FXML private MenuItem addModsItem;
    @FXML private MenuItem removeItem;
    @FXML private MenuItem deleteItem;
    @FXML private Menu languageMenu;
    @FXML private CheckMenuItem checkReleasesItem;
    @FXML private Hyperlink newVersionLink;
    @FXML private VBox emptyPane;
    @FXML private VBox serverPane;
    @FXML private Label serverName;
    @FXML private Label stateLabel;
    @FXML private Label playersValue;
    @FXML private Label uptimeValue;
    @FXML private Label memoryValue;
    @FXML private Label portValue;
    @FXML private Label cpuValue;
    @FXML private Label downloadValue;
    @FXML private Label uploadValue;
    @FXML private MFXButton startButton;
    @FXML private MFXButton stopButton;
    @FXML private MFXButton restartButton;
    @FXML private MFXButton killButton;
    @FXML private TabPane tabs;
    @FXML private Tab consoleTab;
    @FXML private Tab propertiesTab;
    @FXML private Tab settingsTab;
    @FXML private Tab backupsTab;
    @FXML private Tab modsTab;
    @FXML private ConsoleController consoleController;
    @FXML private PropertiesController propertiesController;
    @FXML private SettingsController settingsController;
    @FXML private BackupsController backupsController;
    @FXML private ModsController modsController;

    public MainController(UiContext context) {
        this.context = context;
        this.texts = context.texts();
        this.usageTexts = new UsageTexts(texts);
        this.usage = new UsageMonitor(context.configuration().usageInterval());
    }

    @FXML
    void initialize() {
        editing = new TextEditing(appMenu);
        appMenu.setOnShowing(event -> updateEditMenu());
        // A disabled item also ignores its shortcut, and the state is only known while the menu is open.
        appMenu.setOnHidden(event -> editMenu.getItems().forEach(item -> item.setDisable(false)));
        for (int i = 0; i < tabs.getTabs().size(); i++) {
            Tab tab = tabs.getTabs().get(i);
            MenuItem item = new MenuItem(tab.getText());
            item.setId(tab.getId());
            item.setAccelerator(KeyCombination.valueOf("Shortcut+" + (i + 1)));
            item.setOnAction(event -> tabs.getSelectionModel().select(tab));
            item.disableProperty().bind(serverPane.visibleProperty().not());
            viewMenu.getItems().add(i, item);
        }
        serverMenu.disableProperty().bind(serverPane.visibleProperty().not());
        ToggleGroup languages = new ToggleGroup();
        Texts.languages().forEach((code, name) -> addLanguage(code, name, languages));
        shortcuts = new Shortcuts(appMenu.getItems(), context.shortcuts());

        showNewVersion();
        serverList.setCellFactory(list -> new ServerCell());
        serverList.getSelectionModel().selectedItemProperty().addListener((property, old, server) -> select(server));
        tabs.getSelectionModel().selectedItemProperty().addListener((property, old, tab) -> {
            if (tab == propertiesTab) {
                propertiesController.refresh();
            } else if (tab == backupsTab) {
                backupsController.refresh();
            } else if (tab == modsTab) {
                modsController.open();
            }
        });
        unsavedChanges = new UnsavedChanges(names -> context.dialogs().askToSave(
                texts.get("unsaved.confirm", shown.profile().name(), String.join(", ", names))),
                form(propertiesTab, propertiesController::canSave, propertiesController::save),
                form(settingsTab, settingsController::canSave, settingsController::save));
        settingsController.onSaved(this::refreshProfile);
        propertiesController.onLoaded(this::showProperties);
        settingsController.setUnsavedChanges(unsavedChanges);
        settingsController.onRemoved(() -> reloadServers(null));
        emptyPane.managedProperty().bind(emptyPane.visibleProperty());
        reloadServers(null);
        // Otherwise the menu button, as the first control, would be highlighted when the window opens.
        Platform.runLater(serverList::requestFocus);
        refresh.setCycleCount(Timeline.INDEFINITE);
        refresh.play();
    }

    private void showNewVersion() {
        ReadOnlyStringProperty version = context.releaseNotice().newVersion();
        newVersionLink.textProperty().bind(Bindings.createStringBinding(
                () -> version.get() == null ? "" : texts.get("sidebar.new-version", version.get()), version));
        newVersionLink.visibleProperty().bind(version.isNotNull());
        newVersionLink.managedProperty().bind(newVersionLink.visibleProperty());
        checkReleasesItem.setSelected(context.releaseNotice().isEnabled());
        context.releaseNotice().start();
    }

    private void addLanguage(String code, String name, ToggleGroup group) {
        RadioMenuItem item = new RadioMenuItem(name);
        item.setToggleGroup(group);
        item.setUserData(code);
        item.setSelected(code.equals(texts.language()));
        item.setOnAction(event -> {
            if (!code.equals(texts.language())) {
                // The menu is still handling the click, so replace the window afterwards.
                Platform.runLater(() -> changeLanguage(code, group));
            }
        });
        languageMenu.getItems().add(item);
    }

    private void changeLanguage(String code, ToggleGroup group) {
        if (unsavedChanges.canLeave()) {
            context.changeLanguage().accept(code);
        } else {
            group.getToggles().stream().filter(item -> texts.language().equals(item.getUserData()))
                    .forEach(group::selectToggle);
        }
    }

    /** Stops updating this window. Called before it is replaced by one in another language. */
    public void dispose() {
        refresh.stop();
        usage.close();
    }

    @FXML
    void createServer() {
        // Asked first, because staying after the download would leave a new server that is not in the list.
        if (unsavedChanges.canLeave()) {
            new NewServerDialog(context).showAndWait().ifPresent(this::add);
        }
    }

    @FXML
    void importServer() {
        if (!unsavedChanges.canLeave()) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(texts.get("import.title"));
        ServerFileChooser.choose(context, chooser).ifPresent(file -> {
            Path jar = file.toPath().toAbsolutePath();
            Path folder = jar.getParent().getFileName();
            add(ServerProfile.create(folder == null ? "Minecraft" : folder.toString(), jar), false);
        });
    }

    @FXML
    void start() {
        Server server = selected();
        if (!confirmPort(server, "port.start")) {
            return;
        }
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
        Server server = selected();
        // Asked before stopping, so the server keeps running if the user cancels.
        if (confirmPort(server, "port.restart")) {
            server.restart();
            refresh();
        }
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
        Path folder = selected().profile().directoryPath();
        context.background().run(() -> {
            FolderOpener.open(folder, context.configuration().folderTimeout());
            return null;
        }, done -> { }, context.dialogs()::error);
    }

    @FXML
    void save() {
        Tab tab = tabs.getSelectionModel().getSelectedItem();
        if (tab == propertiesTab && propertiesController.canSave()) {
            propertiesController.save();
        } else if (tab == settingsTab && settingsController.canSave()) {
            settingsController.save();
        }
    }

    @FXML
    void undo() {
        editing.edit(TextInputControl::undo);
    }

    @FXML
    void redo() {
        editing.edit(TextInputControl::redo);
    }

    @FXML
    void cut() {
        editing.edit(TextInputControl::cut);
    }

    @FXML
    void copy() {
        if (editing.hasSelection()) {
            editing.edit(TextInputControl::copy);
        } else if (consoleTab.isSelected()) {
            consoleController.copySelection();
        }
    }

    @FXML
    void paste() {
        editing.edit(TextInputControl::paste);
    }

    @FXML
    void selectAll() {
        if (editing.field().isPresent()) {
            editing.edit(TextInputControl::selectAll);
        } else if (consoleTab.isSelected()) {
            consoleController.selectAll();
        }
    }

    @FXML
    void backUp() {
        tabs.getSelectionModel().select(backupsTab);
        backupsController.create();
    }

    @FXML
    void addMods() {
        new ClientModsDialog(context, selected()).showAndWait();
        modsController.refresh(modsTab.isSelected());
    }

    @FXML
    void createScript() {
        tabs.getSelectionModel().select(settingsTab);
        settingsController.createScript();
    }

    @FXML
    void removeServer() {
        settingsController.remove();
    }

    @FXML
    void deleteServer() {
        tabs.getSelectionModel().select(settingsTab);
        settingsController.delete();
    }

    @FXML
    void minimize() {
        stage().setIconified(true);
    }

    @FXML
    void maximize() {
        stage().setMaximized(!stage().isMaximized());
    }

    @FXML
    void toggleFullScreen() {
        stage().setFullScreenExitHint(texts.get("window.full-screen.hint"));
        stage().setFullScreen(!stage().isFullScreen());
    }

    @FXML
    void openGuide() {
        context.openDocument().accept(PROJECT + "/blob/main/docs/user-guide.md");
    }

    @FXML
    void openReleases() {
        context.openDocument().accept(PROJECT + "/releases");
    }

    @FXML
    void openNewVersion() {
        context.openDocument().accept(PROJECT + "/releases/tag/v" + context.releaseNotice().newVersion().get());
    }

    @FXML
    void changeReleaseCheck() {
        context.releaseNotice().setEnabled(checkReleasesItem.isSelected());
    }

    @FXML
    void reportProblem() {
        context.openDocument().accept(PROJECT + "/issues/new/choose");
    }

    @FXML
    void showShortcuts() {
        context.dialogs().show(texts.get("help.shortcuts"), new ShortcutsPane(context, appMenu.getItems(), shortcuts));
    }

    @FXML
    void showThirdParty() {
        context.dialogs().show(texts.get("help.third-party"), InfoPanes.thirdParty(context));
    }

    @FXML
    void about() {
        context.dialogs().show(texts.get("help.about"), InfoPanes.about(context, PROJECT, this::showThirdParty));
    }

    /** Exits, after finishing backup work and stopping the running servers if the user agrees. */
    public void exit() {
        if (!exiting && !unsavedChanges.canLeave()) {
            return;
        }
        boolean active = context.manager().hasActiveServers();
        if (!context.manager().hasUnfinishedWork()) {
            Platform.exit();
        } else if (!exiting) {
            if (context.dialogs().confirm(texts.get(active ? "exit.confirm" : "exit.backup.confirm"),
                    texts.get(active ? "exit.stop" : "exit.backup.finish"))) {
                // The regular refresh stops the servers and exits when everything has finished.
                exiting = true;
                closeForms();
                refresh();
            }
        } else if (!active) {
            context.dialogs().info(texts.get("exit.backup.waiting"));
        } else if (context.dialogs().confirm(texts.get("exit.waiting"), texts.get("exit.force"),
                texts.get("exit.keep-waiting"))) {
            context.manager().killAll();
        }
    }

    /** Asks before a start that is likely to fail. It may still work: some programs do not use server.properties. */
    private boolean confirmPort(Server server, String action) {
        return ServerPorts.findConflict(server, context.manager().servers())
                .map(conflict -> context.dialogs().confirm(texts.get("port.confirm", conflict.server().profile().name(),
                        conflict.port(), server.profile().name()), texts.get(action)))
                .orElse(true);
    }

    /** Adds a server that was just created, and gives it a port of its own. */
    private void add(ServerProfile profile) {
        add(profile, true);
    }

    private void add(ServerProfile profile, boolean created) {
        try {
            Server server = context.manager().add(profile);
            try {
                if (created) {
                    ServerPorts.assignFree(server, context.manager().servers());
                }
            } finally {
                reloadServers(server);
            }
        } catch (UserException | IOException e) {
            context.dialogs().error(e);
        }
    }

    private Stage stage() {
        return (Stage) context.dialogs().owner();
    }

    private void updateEditMenu() {
        Optional<TextInputControl> field = editing.field();
        Optional<TextInputControl> editable = field.filter(TextInputControl::isEditable);
        boolean console = serverPane.isVisible() && consoleTab.isSelected();
        undoItem.setDisable(editable.filter(TextInputControl::isUndoable).isEmpty());
        redoItem.setDisable(editable.filter(TextInputControl::isRedoable).isEmpty());
        cutItem.setDisable(editable.isEmpty() || !editing.hasSelection());
        copyItem.setDisable(!editing.hasSelection() && !(console && consoleController.hasSelection()));
        pasteItem.setDisable(editable.isEmpty() || !Clipboard.getSystemClipboard().hasString());
        selectAllItem.setDisable(field.isEmpty() && !console);
    }

    private void updateMenu(Server server) {
        ServerState state = server == null ? ServerState.STOPPED : server.process().state();
        boolean busy = server == null || server.isBusy();
        boolean canStop = state == ServerState.STARTING || state == ServerState.RUNNING;
        Tab tab = tabs.getSelectionModel().getSelectedItem();
        saveItem.setDisable(server == null || !(tab == propertiesTab && propertiesController.canSave()
                || tab == settingsTab && settingsController.canSave()));
        startItem.setDisable(state.isActive() || exiting || busy);
        stopItem.setDisable(!canStop);
        restartItem.setDisable(!canStop);
        killItem.setDisable(state != ServerState.STOPPING);
        backupItem.setDisable(busy);
        addModsItem.setDisable(state.isActive() || busy);
        removeItem.setDisable(state.isActive() || busy);
        deleteItem.setDisable(state.isActive() || busy);
    }

    private Server selected() {
        return shown;
    }

    private void select(Server server) {
        if (reloading || server == shown) {
            return;
        }
        if (propertiesController.canSave() || settingsController.canSave()) {
            // The list is still handling the click, so ask and change the selection back afterwards.
            Platform.runLater(this::leaveForSelection);
        } else {
            show(server);
        }
    }

    private void leaveForSelection() {
        Server target = serverList.getSelectionModel().getSelectedItem();
        if (target == shown) {
            return;
        }
        selectInList(shown);
        // The target can leave the list while the question is open.
        if (unsavedChanges.canLeave() && (target == null || serverList.getItems().contains(target))) {
            show(target);
            selectInList(target);
        }
    }

    private void selectInList(Server server) {
        if (server == null) {
            serverList.getSelectionModel().clearSelection();
        } else {
            serverList.getSelectionModel().select(server);
        }
    }

    private UnsavedChanges.Form form(Tab tab, BooleanSupplier canSave, Runnable save) {
        // Without a server, the forms are hidden and can still have the discarded changes of a removed one.
        BooleanSupplier changed = () -> shown != null && canSave.getAsBoolean();
        return new UnsavedChanges.Form(tab.getText(), changed, () -> {
            // A form can only point to a wrong value while it is visible.
            Tab previous = tabs.getSelectionModel().getSelectedItem();
            tabs.getSelectionModel().select(tab);
            save.run();
            if (!changed.getAsBoolean()) {
                tabs.getSelectionModel().select(previous);
            }
        });
    }

    /** Discards changes and prevents new ones, which would be lost when the application exits by itself. */
    private void closeForms() {
        if (shown != null) {
            propertiesController.show(shown);
            settingsController.show(shown);
        }
        propertiesTab.getContent().setDisable(true);
        settingsTab.getContent().setDisable(true);
    }

    private void reloadServers(Server selection) {
        reloading = true;
        serverList.getItems().setAll(context.manager().servers());
        if (selection != null) {
            serverList.getSelectionModel().select(selection);
        } else {
            serverList.getSelectionModel().selectFirst();
        }
        reloading = false;
        show(serverList.getSelectionModel().getSelectedItem());
    }

    /** A deletion ends in the background, possibly after this window has replaced the one where it began. */
    private void dropDeletedServers() {
        List<Server> servers = context.manager().servers();
        if (servers.containsAll(serverList.getItems())) {
            return;
        }
        if (servers.contains(selected())) {
            serverList.getItems().retainAll(servers);
        } else {
            reloadServers(null);
        }
    }

    private void refreshProfile() {
        ServerProfile profile = selected().profile();
        serverName.setText(profile.name());
        serverList.refresh();
    }

    private void showProperties(Map<String, String> properties) {
        maxPlayers = properties.getOrDefault("max-players", "20");
        portValue.setText(properties.getOrDefault("server-port", "25565"));
    }

    private void show(Server server) {
        shown = server;
        emptyPane.setVisible(server == null);
        serverPane.setVisible(server != null);
        if (server != null) {
            refreshProfile();
            consoleController.show(server);
            propertiesController.show(server);
            settingsController.show(server);
            backupsController.show(server);
            modsController.show(server, modsTab.isSelected());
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
        dropDeletedServers();
        List<ServerState> states = serverList.getItems().stream().map(item -> item.process().state()).toList();
        if (!states.equals(shownStates)) {
            shownStates = states;
            serverList.refresh();
        }
        List<Boolean> backupProblems = serverList.getItems().stream()
                .map(item -> item.automaticBackups().hasProblem()).toList();
        if (!backupProblems.equals(shownBackupProblems)) {
            shownBackupProblems = backupProblems;
            serverList.refresh();
        }
        Server server = selected();
        updateMenu(server);
        usage.watch(server == null ? null : server.process());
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
        ResourceUsage used = usage.latest();
        cpuValue.setText(usageTexts.cpu(used.cpu()));
        memoryValue.setText(usageTexts.memory(used.memory(), server.profile().maxRamMb()));
        downloadValue.setText(usageTexts.speed(used.computerDownload()));
        uploadValue.setText(usageTexts.speed(used.computerUpload()));
        boolean canStop = state == ServerState.STARTING || state == ServerState.RUNNING;
        setShown(startButton, !state.isActive());
        setShown(stopButton, canStop);
        setShown(restartButton, canStop);
        setShown(killButton, state == ServerState.STOPPING);
        startButton.setDisable(exiting || server.isBusy());
        consoleController.refresh();
        settingsController.refresh();
        backupsController.refreshState();
        modsController.refreshState();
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
                boolean backupProblem = server.automaticBackups().hasProblem();
                String stateText = texts.get("state." + state);
                status.setText(backupProblem ? texts.get("sidebar.backup-problem", stateText) : stateText);
                status.getStyleClass().setAll("label", "caption", backupProblem ? "warning" : styleClass(state));
                icon.getStyleClass().setAll("tile", styleClass(state));
            }
        }

    }

}
