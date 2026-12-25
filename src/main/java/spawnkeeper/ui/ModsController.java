package spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXProgressBar;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.application.Platform;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import spawnkeeper.mods.catalog.ClientSync;
import spawnkeeper.mods.catalog.InstallPlan;
import spawnkeeper.mods.catalog.InstalledMod;
import spawnkeeper.mods.catalog.ServerMods;
import spawnkeeper.mods.catalog.ServerMods.Overview;
import spawnkeeper.server.Server;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class ModsController {

    private final UiContext context;
    private final Texts texts;
    private Server server;
    /** What is shown, or null while it is loading or if mods are not supported. */
    private Overview overview;
    private boolean loaded;
    private Future<?> work;
    private boolean idle = true;
    private boolean changing;
    private Runnable onCancel;
    private File lastClientFolder;

    @FXML private MFXButton addButton;
    @FXML private MFXButton updateButton;
    @FXML private MFXButton reloadButton;
    @FXML private MFXButton syncButton;
    @FXML private Label status;
    @FXML private Label notice;
    @FXML private HBox progressRow;
    @FXML private MFXProgressBar progress;
    @FXML private ListView<InstalledMod> modList;

    public ModsController(UiContext context) {
        this.context = context;
        this.texts = context.texts();
    }

    @FXML
    void initialize() {
        for (Node node : List.of(status, notice, progressRow)) {
            node.managedProperty().bind(node.visibleProperty());
        }
        status.visibleProperty().bind(status.textProperty().isNotEmpty());
        progressRow.setVisible(false);
        showNotice("");
        modList.setPlaceholder(new Label());
        modList.setCellFactory(list -> new ModCell());
    }

    /** @param visible whether the tab is open. Otherwise, the mods are loaded when it is opened. */
    void show(Server newServer, boolean visible) {
        if (server == newServer && loaded) {
            return;
        }
        if (changing) {
            // An installation goes on when another server is selected.
            finish();
        } else {
            cancel();
        }
        server = newServer;
        overview = null;
        loaded = false;
        modList.getItems().clear();
        status.setText("");
        showNotice("");
        if (visible) {
            open();
        }
        refreshState();
    }

    /** Loads the mods when the tab is opened. */
    void open() {
        if (server != null && !loaded && idle) {
            reload();
        }
    }

    void refreshState() {
        boolean active = server.process().state().isActive();
        boolean blocked = !idle || overview == null || active || server.isBusy();
        // Without the catalog, an installed mod could be added a second time.
        addButton.setDisable(blocked || overview.problem() != null);
        updateButton.setDisable(blocked || overview.updates().isEmpty());
        reloadButton.setDisable(!idle);
        syncButton.setDisable(!idle || overview == null || overview.problem() != null || overview.mods().isEmpty());
        // The buttons in the rows cannot be seen in this state, so they do not have to be updated one by one.
        boolean wasDisabled = modList.getProperties().containsKey("blocked");
        if (blocked != wasDisabled) {
            if (blocked) {
                modList.getProperties().put("blocked", true);
            } else {
                modList.getProperties().remove("blocked");
            }
            modList.refresh();
        }
        if (idle && overview != null) {
            status.setText(active ? texts.get("mods.stop-first") : "");
        }
    }

    @FXML
    void reload() {
        Server target = server;
        loaded = true;
        overview = null;
        run("mods.loading", () -> context.mods().load(target), this::showOverview, error -> {
            modList.getItems().clear();
            ((Label) modList.getPlaceholder()).setText("");
            showNotice(texts.describe(error));
        });
    }

    private void showOverview(Overview result) {
        overview = result;
        ((Label) modList.getPlaceholder()).setText(texts.get("mods.none"));
        modList.getItems().setAll(result.mods());
        showNotice(result.problem() == null ? "" : texts.get("mods.offline", texts.describe(result.problem())));
    }

    @FXML
    void add() {
        Overview current = overview;
        new ModSearchDialog(context, current).showAndWait().ifPresent(selected ->
                plan(() -> context.mods().planInstall(current, selected)));
    }

    @FXML
    void updateAll() {
        update(overview.mods().stream().filter(mod -> overview.update(mod) != null).toList());
    }

    private void update(List<InstalledMod> selected) {
        Overview current = overview;
        plan(() -> context.mods().planUpdate(current, selected));
    }

    private void plan(Callable<InstallPlan> planning) {
        run("mods.checking", planning, plan -> {
            // The window keeps updating behind the dialog, so the user could select another server only before it.
            Server target = server;
            if (context.dialogs().confirm(texts.get("mods.confirm.title"), new InstallPlanPane(texts, plan),
                    texts.get("mods.confirm.action"), new SimpleBooleanProperty(false))) {
                change("mods.installing", () -> context.mods().apply(target, plan, this::showProgress));
            }
        }, context.dialogs()::error);
    }

    private void showProgress(double value) {
        Platform.runLater(() -> progress.setProgress(value));
    }

    /** Copies mods to a client. This only reads the server, so it can be running. */
    @FXML
    void sync() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(texts.get("mods.sync.choose"));
        chooser.setInitialDirectory(clientFolder());
        File chosen = chooser.showDialog(context.dialogs().owner());
        if (chosen != null) {
            lastClientFolder = chosen;
            sync(chosen.toPath());
        }
    }

    void sync(Path folder) {
        Server target = server;
        ClientSync service = context.mods().clientSync();
        run("mods.sync.checking", () -> service.plan(target, folder), plan -> {
            SyncPlanPane pane = new SyncPlanPane(texts, plan);
            if (context.dialogs().confirm(texts.get("mods.sync.title"), pane, texts.get("mods.sync.action"),
                    pane.emptyProperty())) {
                List<ClientSync.Item> chosen = pane.chosen();
                change("mods.sync.running", () -> service.apply(target, plan, chosen, this::showProgress),
                        kept -> context.dialogs().info(kept == null ? texts.get("mods.sync.done", chosen.size())
                                : texts.get("mods.sync.done.replaced", chosen.size(), kept)));
            }
        }, context.dialogs()::error);
    }

    /** Suggests the folder of the official launcher, because file dialogs often hide it. */
    private File clientFolder() {
        if (lastClientFolder != null && lastClientFolder.isDirectory()) {
            return lastClientFolder;
        }
        String windows = System.getenv("APPDATA");
        File usual = new File(windows == null ? System.getProperty("user.home") : windows, ".minecraft");
        return usual.isDirectory() ? usual : null;
    }

    private void remove(InstalledMod mod) {
        Server target = server;
        List<InstalledMod> dependents = ServerMods.dependents(overview, mod);
        String file = mod.entry().fileName();
        String message = dependents.isEmpty() ? texts.get("mods.remove.confirm", mod.title(), file)
                : texts.get("mods.remove.needed", mod.title(), file,
                dependents.stream().map(InstalledMod::title).distinct().collect(Collectors.joining(", ")));
        if (context.dialogs().confirm(message, texts.get("mods.remove"))) {
            change("mods.removing", () -> context.mods().remove(target, mod));
        }
    }

    private interface Change {
        void run() throws Exception;
    }

    /** Changes the mods and shows the result, also after an error, because the folder may have changed. */
    private void change(String messageKey, Change change) {
        change(messageKey, () -> {
            change.run();
            return null;
        }, result -> { });
    }

    private <T> void change(String messageKey, Callable<T> change, Consumer<T> onSuccess) {
        Server target = server;
        boolean[] cancelled = new boolean[1];
        onCancel = () -> cancelled[0] = true;
        start(messageKey, change, (result, current) -> {
            changed(target, current);
            onSuccess.accept(result);
        }, (error, current) -> {
            changed(target, current);
            if (!cancelled[0]) {
                context.dialogs().error(error);
            }
        });
        changing = true;
    }

    private void changed(Server target, boolean current) {
        // After a cancellation, or if another server was shown meanwhile, the task is not the current one.
        if (current || server == target && idle && loaded) {
            reload();
        }
    }

    /** Runs a task that only reads. Its result is ignored after a cancellation. */
    private <T> void run(String messageKey, Callable<T> task, Consumer<T> onSuccess, Consumer<Exception> onError) {
        start(messageKey, task, (result, current) -> {
            if (current) {
                onSuccess.accept(result);
            }
        }, (error, current) -> {
            if (current) {
                onError.accept(error);
            }
        });
    }

    private <T> void start(String messageKey, Callable<T> task, BiConsumer<T, Boolean> onSuccess,
                           BiConsumer<Exception, Boolean> onError) {
        idle = false;
        status.setText(texts.get(messageKey));
        progress.setProgress(MFXProgressBar.INDETERMINATE_PROGRESS);
        progressRow.setVisible(true);
        Future<?>[] started = new Future<?>[1];
        started[0] = context.background().run(task, result -> end(started[0], result, onSuccess),
                error -> end(started[0], error, onError));
        work = started[0];
        refreshState();
    }

    private <T> void end(Future<?> ended, T result, BiConsumer<T, Boolean> handler) {
        boolean current = work == ended;
        if (current) {
            finish();
        }
        handler.accept(result, current);
        refreshState();
    }

    private void finish() {
        work = null;
        idle = true;
        changing = false;
        onCancel = null;
        status.setText("");
        progressRow.setVisible(false);
    }

    @FXML
    void cancel() {
        if (work != null) {
            work.cancel(true);
            if (onCancel != null) {
                onCancel.run();
            }
            finish();
            loaded = overview != null;
            if (!loaded) {
                showNotice(texts.get("mods.cancelled"));
            }
        }
    }

    private void showNotice(String text) {
        notice.setText(text);
        notice.setVisible(!text.isEmpty());
    }

    private final class ModCell extends ListCell<InstalledMod> {

        private final Label title = new Label();
        private final Label details = new Label();
        private final MFXButton update = button("fas-circle-up", "mods.update");
        private final MFXButton page = button("fas-arrow-up-right-from-square", "mods.page");
        private final MFXButton remove = button("fas-trash", "mods.remove");
        private final HBox content;

        private ModCell() {
            title.getStyleClass().add("section");
            details.getStyleClass().add("caption");
            VBox text = new VBox(title, details);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            content = new HBox(8, new MFXFontIcon("fas-puzzle-piece", 14), text, update, page, remove);
            content.setAlignment(Pos.CENTER_LEFT);
            // Long names are shortened instead of adding a scroll bar.
            setPrefWidth(0);
            update.setOnAction(event -> update(List.of(getItem())));
            page.setOnAction(event -> context.openDocument().accept(
                    "https://modrinth.com/mod/" + getItem().version().projectId()));
            remove.setOnAction(event -> remove(getItem()));
        }

        private MFXButton button(String icon, String key) {
            MFXButton button = new MFXButton("");
            button.setGraphic(new MFXFontIcon(icon, 14));
            button.setAccessibleText(texts.get(key));
            button.setTooltip(new Tooltip(texts.get(key)));
            button.setMinWidth(USE_PREF_SIZE);
            return button;
        }

        @Override
        protected void updateItem(InstalledMod mod, boolean empty) {
            super.updateItem(mod, empty);
            setGraphic(empty ? null : content);
            if (empty) {
                return;
            }
            var newer = overview == null ? null : overview.update(mod);
            boolean blocked = modList.getProperties().containsKey("blocked");
            title.setText(mod.title());
            details.setText(!mod.isKnown() ? texts.get("mods.unknown", mod.entry().fileName())
                    : newer != null ? texts.get("mods.update.available", mod.version().number(), newer.number())
                    : mod.version().number() + "  \u00b7  " + texts.get("mods.client." + mod.version().side().clientNeed()));
            update.setVisible(newer != null);
            update.setManaged(newer != null);
            update.setDisable(blocked);
            page.setVisible(mod.isKnown());
            page.setManaged(mod.isKnown());
            remove.setDisable(blocked);
        }

    }

}
