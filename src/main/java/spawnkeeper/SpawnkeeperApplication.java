package spawnkeeper;

import io.github.palexdev.materialfx.controls.MFXButton;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import spawnkeeper.download.VersionCatalog;
import spawnkeeper.files.AppStorage;
import spawnkeeper.server.ServerManager;
import spawnkeeper.ui.Background;
import spawnkeeper.ui.Dialogs;
import spawnkeeper.ui.MainController;
import spawnkeeper.ui.Texts;
import spawnkeeper.ui.UiContext;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

public class SpawnkeeperApplication extends Application {

    private final AppStorage storage = AppStorage.create();
    private final VersionCatalog catalog = new VersionCatalog();
    private final Background background = new Background();
    private ServerManager manager;
    private MainController controller;
    private Stage stage;

    @Override
    public void start(Stage primaryStage) throws IOException {
        stage = primaryStage;
        String language = "en";
        try {
            language = storage.loadSettings().language();
            storage.checkWritable();
            manager = new ServerManager(storage);
        } catch (IOException e) {
            // Continuing with an empty list would overwrite the saved servers.
            Texts texts = new Texts("en");
            new Dialogs(null, texts).error(texts.get("error.startup", e.getMessage()));
            Platform.exit();
            return;
        } catch (UserException e) {
            new Dialogs(null, new Texts(language)).error(e);
            Platform.exit();
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(manager::stopAll));

        for (String style : List.of("Regular", "Bold")) {
            Font.loadFont(MFXButton.class.getResourceAsStream(
                    "/io/github/palexdev/materialfx/fonts/OpenSans/OpenSans-" + style + ".ttf"), 13);
        }
        stage.setTitle("Spawnkeeper");
        stage.getIcons().add(new Image(Objects.requireNonNull(
                getClass().getResourceAsStream("/gui/assets/icon.png"))));
        stage.setMinWidth(980);
        stage.setMinHeight(600);
        stage.setOnCloseRequest(event -> {
            event.consume();
            controller.exit();
        });
        show(language);
        stage.show();
    }

    private void show(String language) throws IOException {
        if (controller != null) {
            controller.dispose();
        }
        Texts texts = new Texts(language);
        UiContext context = new UiContext(manager, storage.serversDirectory(), catalog, background, texts,
                new Dialogs(stage, texts), uri -> getHostServices().showDocument(uri), this::changeLanguage);
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/main.fxml"), texts.bundle());
        loader.setControllerFactory(type -> create(type, context));
        Parent root = loader.load();
        controller = loader.getController();
        if (stage.getScene() == null) {
            stage.setScene(new Scene(root, 1120, 720));
        } else {
            stage.getScene().setRoot(root);
        }
    }

    private void changeLanguage(String language) {
        try {
            storage.saveSettings(new AppStorage.Settings(language));
            show(language);
        } catch (IOException e) {
            Texts texts = new Texts(language);
            new Dialogs(stage, texts).error(texts.describe(e));
        }
    }

    private static Object create(Class<?> type, UiContext context) {
        try {
            return type.getConstructor(UiContext.class).newInstance(context);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }

}
