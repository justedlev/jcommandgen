package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.download.FakeInstaller;
import io.github.justedlev.spawnkeeper.download.FakeInstaller.Behavior;
import io.github.justedlev.spawnkeeper.download.FakeService;
import io.github.justedlev.spawnkeeper.download.VersionCatalog;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.model.Theme;
import javafx.application.ColorScheme;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Creates a Forge server in the dialog, with a local web server and an imitation of the installer. */
@ExtendWith(JavaFxExtension.class)
@Timeout(180)
class NewServerDialogTest {

    @TempDir
    Path servers;

    private FakeService service;
    private NewServerDialog dialog;

    @BeforeEach
    void setUp() throws Exception {
        service = new FakeService();
        service.serve("/manifest", "{'versions':[{'id':'1.20.1','type':'release','url':'B/minecraft'}]}");
        service.serve("/minecraft", "{'javaVersion':{'majorVersion':17}}");
        service.serve("/promotions", "{'promos':{'1.20.1-recommended':'47.4.0'}}");
        service.serve("/net/minecraftforge/forge/maven-metadata.xml",
                "<metadata><version>1.20.1-47.4.0</version></metadata>".getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() throws Exception {
        TestWindow.onInterface(() -> {
            if (dialog != null) {
                dialog.close();
            }
            return null;
        });
        service.close();
    }

    /** Opens the dialog, chooses Forge, and starts the installation. */
    private void create(Texts texts, Behavior behavior) throws Exception {
        byte[] jar = FakeInstaller.jar(behavior);
        String installer = "/net/minecraftforge/forge/1.20.1-47.4.0/forge-1.20.1-47.4.0-installer.jar";
        service.serve(installer, jar);
        service.serve(installer + ".sha256", HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(jar)).getBytes(StandardCharsets.UTF_8));
        Configuration defaults = Configuration.defaults();
        Configuration configuration = new Configuration(service.uri().resolve("manifest"), service.uri(),
                service.uri(), service.uri(), service.uri().resolve("promotions"), service.uri(), service.uri(),
                Duration.ofSeconds(30), defaults.releaseCheckTimeout(), defaults.saveTimeout(),
                defaults.backupRetryDelay(), defaults.automaticRestarts(), defaults.stableUptime(),
                defaults.consoleLines(), defaults.usageInterval(), defaults.folderTimeout(), defaults.logFileSize(),
                defaults.logFiles());
        TestWindow.onInterface(() -> {
            Themes themes = new Themes(Theme.DARK, new SimpleObjectProperty<>(ColorScheme.DARK), theme -> { });
            dialog = new NewServerDialog(new UiContext(configuration, null, servers,
                    new VersionCatalog(configuration), null, new Background(), texts, new Dialogs(null, texts, themes),
                    address -> { }, language -> { }, Map.of(), shortcuts -> { }, themes, null));
            dialog.show();
            return null;
        });
        awaitReady();
        TestWindow.onInterface(() -> {
            comboBoxes().filter(box -> box.getItems().size() > 1).findFirst().orElseThrow()
                    .getSelectionModel().selectLast();
            return null;
        });
        awaitReady();
        assertTrue(hasLabel(texts.get("create.note.forge")::equals));
        TestWindow.onInterface(() -> {
            createButton().fire();
            return null;
        });
    }

    private void awaitReady() throws Exception {
        TestWindow.awaitTrue("The versions were not loaded", () -> !createButton().isDisabled()
                && comboBoxes().allMatch(box -> box.getValue() != null));
    }

    private Button createButton() {
        return dialog.getDialogPane().getButtonTypes().stream()
                .filter(type -> type.getButtonData() == ButtonBar.ButtonData.OK_DONE)
                .map(type -> (Button) dialog.getDialogPane().lookupButton(type)).findFirst().orElseThrow();
    }

    private Stream<ComboBox<?>> comboBoxes() {
        return dialog.getDialogPane().lookupAll(".combo-box").stream().map(node -> (ComboBox<?>) node);
    }

    private boolean hasLabel(Predicate<String> text) throws Exception {
        return TestWindow.onInterface(() -> dialog.getDialogPane().lookupAll(".label").stream()
                .filter(Node::isVisible).filter(Label.class::isInstance)
                .anyMatch(label -> text.test(((Label) label).getText())));
    }

    private List<Path> folders() throws Exception {
        try (Stream<Path> files = Files.list(servers)) {
            return files.toList();
        }
    }

    @Test
    void createsForgeServer() throws Exception {
        create(new Texts("en"), Behavior.SUCCEED);
        TestWindow.awaitTrue("The dialog is still open", () -> !dialog.isShowing());
        ServerProfile profile = dialog.getResult();
        assertEquals(servers.resolve("Survival"), profile.directoryPath());
        assertTrue(profile.jarName().startsWith("run."), profile.jarName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void showsFailedInstallation(String language) throws Exception {
        Texts texts = new Texts(language);
        create(texts, Behavior.FAIL);
        String message = texts.get("error.install.failed",
                "Установка\njava.io.IOException: Read timed out\nThere was an error during installation");
        TestWindow.awaitTrue("The error is not shown", () -> hasLabel(message::equals));
        assertEquals(texts.get("create.retry"), TestWindow.onInterface(() -> createButton().getText()));
        assertNull(dialog.getResult());
        assertEquals(List.of(), folders());
    }

    @Test
    void stopsInstallationWhenClosed() throws Exception {
        Texts texts = new Texts("en");
        create(texts, Behavior.WAIT);
        TestWindow.awaitTrue("The installation is not shown", () -> hasLabel(texts.get("create.installing")::equals));
        TestWindow.awaitTrue("The installer did not start",
                () -> Files.exists(servers.resolve("Survival").resolve("waiting")));
        TestWindow.onInterface(() -> {
            dialog.close();
            return null;
        });
        TestWindow.awaitTrue("The files were not deleted", () -> folders().isEmpty());
        assertNull(dialog.getResult());
    }

}
