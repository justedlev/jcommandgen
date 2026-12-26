package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.server.Server;
import io.github.justedlev.spawnkeeper.server.ServerState;
import io.github.palexdev.mfxresources.fonts.MFXFontIcon;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * A server in the sidebar, with its state.
 */
final class ServerCell extends ListCell<Server> {

    /**
     * Marks the server whose menu is open, which can be another one than the selected server.
     */
    private static final PseudoClass MENU_OPEN = PseudoClass.getPseudoClass("menu-open");

    private final Texts texts;
    private final Supplier<Server> menuServer;
    private final Label name = new Label();
    private final Label status = new Label();
    private final StackPane icon = new StackPane(new MFXFontIcon("fas-server", 14));
    private final HBox content = new HBox(10, icon, new VBox(name, status));

    /**
     * @param menuServer the server whose menu is open, or null
     */
    ServerCell(Texts texts, Supplier<Server> menuServer) {
        this.texts = texts;
        this.menuServer = menuServer;
        content.setAlignment(Pos.CENTER_LEFT);
        name.getStyleClass().add("section");
        setPrefWidth(0);
    }

    /**
     * The style class for the color of a state.
     */
    static String styleClass(ServerState state) {
        return state.name().toLowerCase(Locale.ROOT);
    }

    @Override
    protected void updateItem(Server server, boolean empty) {
        super.updateItem(server, empty);
        setGraphic(empty ? null : content);
        pseudoClassStateChanged(MENU_OPEN, !empty && server == menuServer.get());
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
