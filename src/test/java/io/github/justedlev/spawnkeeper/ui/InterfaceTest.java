package io.github.justedlev.spawnkeeper.ui;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.justedlev.spawnkeeper.files.AppStorage;
import io.github.justedlev.spawnkeeper.files.Eula;
import io.github.justedlev.spawnkeeper.files.PropertiesFile;
import io.github.justedlev.spawnkeeper.model.BackupSchedule;
import io.github.justedlev.spawnkeeper.model.BackupSchedule.Mode;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.model.Theme;
import io.github.justedlev.spawnkeeper.server.FakeServer;
import io.github.justedlev.spawnkeeper.server.PlayerAddress;
import io.github.justedlev.spawnkeeper.server.Server;
import io.github.justedlev.spawnkeeper.server.ServerState;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.Clipboard;
import javafx.scene.input.DataFormat;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HeaderBar;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.io.TempDirDeletionStrategy;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Uses the main window like a user does. */
@ExtendWith(JavaFxExtension.class)
@Timeout(180)
class InterfaceTest {

    // The application may keep a file open until the process ends, and Windows cannot delete open files.
    @TempDir(deletionStrategy = TempDirDeletionStrategy.IgnoreFailures.class)
    Path home;

    @TempDir
    Path servers;

    /** Writes the saved files directly, so a new setting only matters here if a test uses it. */
    private TestWindow open(String language, String... names) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        ArrayNode profiles = mapper.createArrayNode();
        for (String name : names) {
            Path directory = Files.createDirectory(servers.resolve(name));
            ObjectNode profile = mapper.valueToTree(ServerProfile.create(name, FakeServer.createJar(directory)));
            profiles.add(profile.put("minRamMb", 512).put("maxRamMb", 512));
            Eula.setAccepted(directory, true);
            PropertiesFile.update(directory.resolve("server.properties"), Map.of("motd", "Welcome to " + name));
        }
        Path data = Files.createDirectory(home.resolve(".spawnkeeper"));
        // The tests must not use the internet, for example to look for new releases.
        mapper.writeValue(data.resolve("settings.json").toFile(), Map.of("language", language, "checkReleases", false));
        mapper.writeValue(data.resolve("servers.json").toFile(), profiles);
        return TestWindow.open(home);
    }

    private ServerProfile savedServer() throws Exception {
        return AppStorage.inHome(home).loadServers().get(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void opensEveryTab(String language) throws Exception {
        Texts texts = new Texts(language);
        try (TestWindow window = open(language, "First")) {
            window.awaitText("serverName", "First");
            window.awaitText("stateLabel", texts.get("state.STOPPED"));
            List<String> tabs = window.read("tabs", TabPane.class,
                    pane -> pane.getTabs().stream().map(tab -> tab.getId()).toList());
            assertTrue(tabs.containsAll(List.of("consoleTab", "propertiesTab", "settingsTab", "backupsTab")));
            for (String tab : tabs) {
                window.selectTab(tab);
                window.await("tabs", TabPane.class, pane -> pane.getSelectionModel().getSelectedItem().getContent()
                        instanceof Region content && content.getWidth() > 0 && content.getHeight() > 0);
            }
            window.selectTab("consoleTab");
            window.awaitText("playersTitle", texts.get("console.players", 0));
            window.selectTab("propertiesTab");
            window.awaitProperty("motd", "Welcome to First");
            window.selectTab("settingsTab");
            window.await("name", TextInputControl.class, field -> field.getText().equals("First"));
            window.selectTab("backupsTab");
            window.await("backups", ListView.class,
                    list -> ((Label) list.getPlaceholder()).getText().equals(texts.get("backups.none")));
            window.selectTab("modsTab");
            window.click("reloadButton");
            window.awaitText("notice", texts.get("error.catalog.loader"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void switchesBetweenDashboardAndTabs(String language) throws Exception {
        Texts texts = new Texts(language);
        try (TestWindow window = open(language, "First")) {
            window.await("dashboardButton", RadioButton.class,
                    button -> button.getText().equals(texts.get("pane.dashboard")));
            window.await("manageButton", RadioButton.class,
                    button -> button.getText().equals(texts.get("pane.manage")) && button.isSelected());
            assertFalse(window.isShown("overview"));
            window.selectTab("backupsTab");

            window.click("dashboardButton");
            assertDashboard(window, texts);
            // A second click must not turn both panes off.
            window.click("dashboardButton");
            assertDashboard(window, texts);
            window.click("manageButton");
            assertTab(window, "backupsTab", texts);

            window.pressShortcut(KeyCode.DIGIT0);
            assertDashboard(window, texts);
            window.pressShortcut(KeyCode.DIGIT3);
            assertTab(window, "settingsTab", texts);
        }
    }

    @Test
    void menuActionsLeaveDashboard() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First")) {
            for (String tab : List.of("consoleTab", "propertiesTab", "settingsTab", "backupsTab", "modsTab")) {
                window.fireMenuItem("dashboard");
                window.await("overview", Region.class, pane -> true);
                window.fireMenuItem(tab);
                assertTab(window, tab, texts);
            }

            window.click("dashboardButton");
            window.fireMenuItem("deleteServer");
            TestWindow.answer("Spawnkeeper", texts.get("action.cancel"));
            assertTab(window, "settingsTab", texts);

            window.click("dashboardButton");
            window.click("startButton");
            assertTab(window, "consoleTab", "First");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));

            window.click("dashboardButton");
            window.fireMenuItem("backUp");
            assertTab(window, "backupsTab", "First");
        }
    }

    /** Ctrl+S saves the open tab, so it must not save a form that the dashboard hides. */
    @Test
    void dashboardKeepsUnsavedChanges() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First", "Second")) {
            window.selectTab("settingsTab");
            window.type("name", "Survival");
            TestWindow.awaitTrue("The changes cannot be saved", () -> !window.isMenuItemDisabled("save"));
            window.click("dashboardButton");
            TestWindow.awaitTrue("The hidden form can be saved", () -> window.isMenuItemDisabled("save"));
            window.pressShortcut(KeyCode.S);
            assertEquals("First", savedServer().name());

            window.click("manageButton");
            window.await("name", TextInputControl.class, field -> field.getText().equals("Survival"));

            window.click("dashboardButton");
            window.selectServer("Second");
            TestWindow.answer("Spawnkeeper", texts.get("action.save"));
            window.awaitText("serverName", "Second");
            assertTrue(window.isShown("overview"));
            assertFalse(window.isShown("tabs"));
            assertEquals("Survival", savedServer().name());
        }
    }

    @Test
    void opensWithoutServers() throws Exception {
        try (TestWindow window = open("en")) {
            window.await("emptyPane", Region.class, pane -> pane.getHeight() > 0);
            assertFalse(window.isShown("serverPane"));
        }
    }

    /** Without a header bar at the top, users could not move the window. */
    @Test
    void hasMenuInTitleBar() throws Exception {
        try (TestWindow window = open("en")) {
            window.await("appMenu", MenuButton.class, menu -> menu.getParent() instanceof HeaderBar bar
                    && bar.localToScene(0, 0).getY() == 0 && bar.getWidth() == menu.getScene().getWidth());
        }
    }

    /** The dialog opens before its list of versions is loaded, so this does not need the internet. */
    @Test
    void opensNewServerDialogWithoutServers() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en")) {
            window.fireMenuItem("createServer");
            TestWindow.awaitDialog(texts.get("create.title"), texts.get("action.cancel"));
        }
    }

    /** Closing the window fails if the canceled dialog left an exception behind. */
    @Test
    void cancelsNewServerDialog() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en")) {
            window.fireMenuItem("createServer");
            TestWindow.answer(texts.get("create.title"), texts.get("action.cancel"));
            TestWindow.awaitNoDialog(texts.get("create.title"));
            assertTrue(window.isShown("emptyPane"));
            assertEquals(List.of(), AppStorage.inHome(home).loadServers());
        }
    }

    @Test
    void changesLanguageWithoutServers() throws Exception {
        try (TestWindow window = open("en")) {
            var russian = window.menuItem(item -> Texts.languages().get("ru").equals(item.getText()));
            TestWindow.onInterface(() -> {
                russian.fire();
                return null;
            });
            TestWindow.awaitTrue("The language did not change",
                    () -> AppStorage.inHome(home).loadSettings().language().equals("ru"));
            window.await("emptyPane", Region.class, pane -> pane.getHeight() > 0);
        }
    }

    @Test
    void forgetsDiscardedChangesOfRemovedServer() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First")) {
            window.selectTab("settingsTab");
            window.type("name", "Survival");
            window.fireMenuItem("removeServer");
            TestWindow.answer("Spawnkeeper", texts.get("settings.remove"));
            TestWindow.answer("Spawnkeeper", texts.get("unsaved.discard"));
            window.await("emptyPane", Region.class, pane -> pane.getHeight() > 0);

            window.fireMenuItem("createServer");
            TestWindow.awaitDialog(texts.get("create.title"), texts.get("action.cancel"));
        }
    }

    @Test
    void changesLanguage() throws Exception {
        try (TestWindow window = open("en", "First")) {
            window.awaitText("stateLabel", new Texts("en").get("state.STOPPED"));
            var russian = window.menuItem(item -> Texts.languages().get("ru").equals(item.getText()));
            TestWindow.onInterface(() -> {
                russian.fire();
                return null;
            });
            window.awaitText("stateLabel", new Texts("ru").get("state.STOPPED"));
            window.awaitText("serverName", "First");
            assertEquals("ru", AppStorage.inHome(home).loadSettings().language());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void changesTheme(String language) throws Exception {
        Texts texts = new Texts(language);
        try (TestWindow window = open(language, "First")) {
            assertTheme(window, Theme.DARK);
            assertTrue(isBackgroundDark(window));

            window.selectTab("settingsTab");
            window.type("name", "Survival");
            chooseTheme(window, texts, Theme.LIGHT);
            assertFalse(isBackgroundDark(window));
            // Nothing was reloaded.
            window.await("name", TextInputControl.class, field -> field.getText().equals("Survival"));
            window.awaitText("status", texts.get("unsaved"));

            window.fireMenuItem("about");
            TestWindow.awaitTrue("The dialog does not have the theme", () -> Window.getWindows().stream()
                    .map(shown -> shown.getScene().getRoot()).filter(DialogPane.class::isInstance)
                    .anyMatch(dialog -> !isDark((Region) dialog)));
            TestWindow.onInterface(() -> {
                List.copyOf(Window.getWindows()).stream()
                        .filter(shown -> shown.getScene().getRoot() instanceof DialogPane).forEach(Window::hide);
                return null;
            });
        }
        assertEquals(Theme.LIGHT, AppStorage.inHome(home).loadSettings().theme());
        // The data stays locked until the process ends, so the next start needs a copy.
        Path next = home.resolve("next");
        Files.createDirectories(next.resolve(".spawnkeeper"));
        for (String file : List.of("settings.json", "servers.json")) {
            Files.copy(home.resolve(".spawnkeeper").resolve(file), next.resolve(".spawnkeeper").resolve(file));
        }
        try (TestWindow window = TestWindow.open(next)) {
            assertTheme(window, Theme.LIGHT);
            assertFalse(isBackgroundDark(window));
            chooseTheme(window, texts, Theme.SYSTEM);
            assertEquals(TestWindow.onInterface(() -> Platform.getPreferences().getColorScheme()) == ColorScheme.DARK,
                    isBackgroundDark(window));
        }
        assertEquals(Theme.SYSTEM, AppStorage.inHome(next).loadSettings().theme());
    }

    /** Popups are windows of their own, are kept after they are closed, and only take new colors when they open. */
    @Test
    void openedMenuGetsNewTheme() throws Exception {
        try (TestWindow window = open("en", "First")) {
            // Several times, because wrong colors depend on when JavaFX draws the window.
            for (int i = 0; i < 10; i++) {
                assertTrue(isMenuDark(window, Theme.DARK));
                assertFalse(isMenuDark(window, Theme.LIGHT));
            }
        }
    }

    /** Opens the menu together with the change, so that JavaFX cannot draw the window in between. */
    private static boolean isMenuDark(TestWindow window, Theme theme) throws Exception {
        MenuItem item = window.menuItem(candidate -> theme == candidate.getUserData());
        CompletableFuture<Void> drawn = new CompletableFuture<>();
        Scene popup = window.read("appMenu", MenuButton.class, menu -> {
            item.fire();
            menu.show();
            Scene scene = menu.getItems().getFirst().getParentPopup().getScene();
            scene.addPostLayoutPulseListener(() -> drawn.complete(null));
            Platform.requestNextPulse();
            return scene;
        });
        // A menu only keeps wrong colors if it was drawn with them.
        TestWindow.awaitTrue("The menu was not drawn", drawn::isDone);
        return window.read("appMenu", MenuButton.class, menu -> {
            Color text = (Color) ((Label) popup.getRoot().lookup(".menu-item > .label")).getTextFill();
            menu.hide();
            return text.getBrightness() > 0.5;
        });
    }

    private static void chooseTheme(TestWindow window, Texts texts, Theme theme) throws Exception {
        MenuItem item = window.menuItem(candidate -> theme == candidate.getUserData());
        assertEquals(texts.get("theme." + theme), item.getText());
        TestWindow.onInterface(() -> {
            // A click does both.
            ((RadioMenuItem) item).setSelected(true);
            item.fire();
            return null;
        });
        assertTheme(window, theme);
    }

    private static void assertTheme(TestWindow window, Theme theme) throws Exception {
        for (Theme candidate : Theme.values()) {
            MenuItem item = window.menuItem(shown -> candidate == shown.getUserData());
            assertEquals(candidate == theme, ((RadioMenuItem) item).isSelected());
        }
    }

    private static boolean isBackgroundDark(TestWindow window) throws Exception {
        return window.read("appMenu", MenuButton.class, menu -> isDark((Region) menu.getScene().getRoot()));
    }

    private static boolean isDark(Region region) {
        region.applyCss();
        return ((Color) region.getBackground().getFills().getLast().getFill()).getBrightness() < 0.5;
    }

    @Test
    void showsSelectedServer() throws Exception {
        try (TestWindow window = open("en", "First", "Second")) {
            window.awaitText("serverName", "First");
            window.selectServer("Second");
            window.awaitText("serverName", "Second");
            window.selectTab("settingsTab");
            window.await("name", TextInputControl.class, field -> field.getText().equals("Second"));
            window.selectTab("propertiesTab");
            window.awaitProperty("motd", "Welcome to Second");
        }
    }

    @Test
    void savesLaunchSettings() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First")) {
            window.selectTab("settingsTab");
            assertTrue(window.isDisabled("saveButton"));

            window.type("name", "Survival");
            window.type("maxRam", "1024");
            window.awaitText("status", texts.get("unsaved"));
            assertEquals("First", savedServer().name());

            window.click("saveButton");
            window.awaitText("status", texts.get("properties.saved"));
            window.awaitText("serverName", "Survival");
            assertTrue(window.isDisabled("saveButton"));
            assertEquals("Survival", savedServer().name());
            assertEquals(1024, savedServer().maxRamMb());
        }
    }

    @Test
    void savesServerProperties() throws Exception {
        Texts texts = new Texts("ru");
        try (TestWindow window = open("ru", "First")) {
            Path file = servers.resolve("First").resolve("server.properties");
            window.selectTab("propertiesTab");
            assertTrue(window.isDisabled("saveButton"));

            window.typeProperty("motd", "Привет");
            window.typeProperty("max-players", "7");
            window.awaitText("status", texts.get("unsaved"));
            assertEquals("Welcome to First", PropertiesFile.read(file).get("motd"));

            window.click("saveButton");
            window.awaitText("status", texts.get("properties.saved"));
            assertTrue(window.isDisabled("saveButton"));
            assertEquals("Привет", PropertiesFile.read(file).get("motd"));
            assertEquals("7", PropertiesFile.read(file).get("max-players"));
        }
    }

    @Test
    void propertiesFollowFile() throws Exception {
        try (TestWindow window = open("en", "First", "Second")) {
            Path file = servers.resolve("First").resolve("server.properties");
            window.selectTab("propertiesTab");
            window.awaitProperty("motd", "Welcome to First");

            window.selectTab("consoleTab");
            PropertiesFile.update(file, Map.of("motd", "Changed", "new-setting", "1"));
            window.selectTab("propertiesTab");
            window.awaitProperty("motd", "Changed");
            window.awaitProperty("new-setting", "1");

            // Edits are more important than changes to the file, until the user reloads it.
            window.typeProperty("motd", "Edited");
            PropertiesFile.update(file, Map.of("motd", "Changed again"));
            window.selectTab("consoleTab");
            window.selectTab("propertiesTab");
            window.awaitProperty("motd", "Edited");
            assertEquals("Changed again", PropertiesFile.read(file).get("motd"));
            window.click("reloadButton");
            window.awaitProperty("motd", "Changed again");
            assertTrue(window.isDisabled("saveButton"));

            // A server selected while the tab is closed is shown when it opens.
            window.selectTab("consoleTab");
            window.selectServer("Second");
            window.selectTab("propertiesTab");
            window.awaitProperty("motd", "Welcome to Second");
        }
    }

    @Test
    void propertiesStayWhileFileIsUnchanged() throws Exception {
        try (TestWindow window = open("en", "First")) {
            window.selectTab("propertiesTab");
            window.withProperty("motd", field -> {
                field.appendText("!");
                return null;
            });
            window.awaitProperty("motd", "Welcome to First!");
            assertFalse(window.isDisabled("saveButton"));
            TextInputControl field = window.withProperty("motd", shown -> {
                shown.undo();
                return shown;
            });
            window.awaitProperty("motd", "Welcome to First");
            assertFalse(window.withProperty("motd", TextInputControl::isUndoable));
            assertTrue(window.isDisabled("saveButton"));

            window.type("filter", "port");
            assertTrue(window.isPropertyShown("server-port"));
            assertFalse(window.isPropertyShown("motd"));
            window.selectTab("consoleTab");
            window.selectTab("propertiesTab");
            assertFalse(window.isPropertyShown("motd"));
            assertSame(field, window.withProperty("motd", shown -> shown));
        }
    }

    @Test
    void marksWrongProperties() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First")) {
            window.selectTab("propertiesTab");
            window.typeProperty("server-port", "abc");
            window.type("filter", "motd");
            window.click("saveButton");
            window.awaitText("status", texts.get("properties.invalid"));
            assertTrue(window.isPropertyShown("server-port"));
            assertTrue(window.withProperty("server-port", Node::getStyleClass).contains("invalid"));

            window.typeProperty("server-port", "25570");
            assertFalse(window.withProperty("server-port", Node::getStyleClass).contains("invalid"));
            window.click("saveButton");
            window.awaitText("status", texts.get("properties.saved"));
            assertEquals("25570", PropertiesFile.read(
                    servers.resolve("First").resolve("server.properties")).get("server-port"));
        }
    }

    @Test
    void buttonsFollowServerState() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First")) {
            assertStopped(window, texts);

            window.click("startButton");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));
            window.awaitHidden("startButton");
            assertFalse(window.isDisabled("stopButton"));
            assertFalse(window.isDisabled("restartButton"));
            assertFalse(window.isShown("killButton"));
            assertTrue(window.isMenuItemDisabled("start"));
            assertFalse(window.isMenuItemDisabled("stop"));
            assertFalse(window.isMenuItemDisabled("restart"));
            assertTrue(window.isMenuItemDisabled("removeServer"));
            assertTrue(window.isMenuItemDisabled("deleteServer"));
            assertTrue(window.isDisabled("deleteServerButton"));
            window.selectTab("settingsTab");
            assertTrue(window.isDisabled("removeButton"));

            window.selectTab("consoleTab");
            window.type("command", "/say hello");
            window.click("sendButton");
            awaitLine(window, "INFO]: say hello");

            window.click("stopButton");
            assertStopped(window, texts);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void deletesServerWithButton(String language) throws Exception {
        Texts texts = new Texts(language);
        Path first = servers.resolve("First");
        Path second = servers.resolve("Second");
        try (TestWindow window = open(language, "First", "Second")) {
            assertEquals(texts.get("action.delete"),
                    window.read("deleteServerButton", Node.class, Node::getAccessibleText));

            window.click("dashboardButton");
            window.click("deleteServerButton");
            TestWindow.answer("Spawnkeeper", texts.get("action.cancel"));
            window.awaitText("serverName", "First");
            assertTrue(Files.exists(first.resolve("server.properties")));
            assertEquals(2, AppStorage.inHome(home).loadServers().size());

            window.click("dashboardButton");
            window.click("deleteServerButton");
            TestWindow.answer("Spawnkeeper", texts.get("delete.action"));
            window.awaitText("serverName", "Second");
            assertFalse(Files.exists(first));
            assertTrue(Files.exists(second.resolve("server.properties")));
            assertEquals(List.of("Second"),
                    AppStorage.inHome(home).loadServers().stream().map(ServerProfile::name).toList());

            window.selectTab("consoleTab");
            window.click("manageButton");
            window.click("deleteServerButton");
            TestWindow.answer("Spawnkeeper", texts.get("delete.action"));
            window.await("emptyPane", Region.class, pane -> true);
            assertFalse(Files.exists(second));
            assertEquals(List.of(), AppStorage.inHome(home).loadServers());
        }
    }

    /** Backups and restores reserve the server in the same way. */
    @Test
    void cannotDeleteBusyServer() throws Exception {
        try (TestWindow window = open("en", "First")) {
            assertFalse(window.isDisabled("deleteServerButton"));
            Server server = window.read("serverList", ListView.class, list -> (Server) list.getItems().getFirst());
            server.whileStopped(() -> {
                window.await("deleteServerButton", Node.class, Node::isDisabled);
                assertTrue(window.isMenuItemDisabled("deleteServer"));
                return null;
            });
            window.await("deleteServerButton", Node.class, button -> !button.isDisabled());
            assertFalse(window.isMenuItemDisabled("deleteServer"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void serverMenuRepeatsActions(String language) throws Exception {
        Texts texts = new Texts(language);
        try (TestWindow window = open(language, "First", "Second")) {
            window.rightClickServer("Second");
            ContextMenu menu = TestWindow.serverMenu().orElseThrow();
            assertEquals(Stream.of("action.start", "action.stop", "action.restart", "action.kill", "",
                    "backups.create", "mods.add", "settings.script", "action.folder", "",
                    "menu.open", "", "settings.remove", "delete.menu")
                    .map(key -> key.isEmpty() ? "" : texts.get(key)).toList(), itemTexts(menu.getItems()));
            Menu open = (Menu) menu.getItems().get(10);
            assertEquals(Stream.of("pane.dashboard", "tab.console", "tab.properties", "tab.settings", "tab.backups",
                    "tab.mods").map(texts::get).toList(), itemTexts(open.getItems()));
            // Only the action selects the server.
            window.awaitText("serverName", "First");
            TestWindow.awaitTrue("The server is not marked", () -> window.markedServers().equals(List.of("Second")));

            for (String tab : List.of("dashboard", "consoleTab", "propertiesTab", "settingsTab", "backupsTab",
                    "modsTab")) {
                window.selectServer("First");
                window.awaitText("serverName", "First");
                window.rightClickServer("Second");
                TestWindow.fireServerMenuItem(tab);
                window.awaitText("serverName", "Second");
                if (tab.equals("dashboard")) {
                    assertTrue(window.isShown("overview"));
                } else {
                    assertTab(window, tab, "Second");
                }
                assertEquals("Second", selectedServer(window));
                assertTrue(TestWindow.serverMenu().isEmpty());
                TestWindow.awaitTrue("The server is still marked", () -> window.markedServers().isEmpty());
            }
        }
    }

    private static List<String> itemTexts(List<MenuItem> items) {
        return items.stream().map(item -> item instanceof SeparatorMenuItem ? "" : item.getText()).toList();
    }

    private static String selectedServer(TestWindow window) throws Exception {
        return window.read("serverList", ListView.class,
                list -> ((Server) list.getSelectionModel().getSelectedItem()).profile().name());
    }

    @Test
    void serverMenuOpensWithKeyboard() throws Exception {
        try (TestWindow window = open("en", "First", "Second")) {
            window.selectServer("Second");
            window.awaitText("serverName", "Second");
            window.pressInServerList(KeyCode.F10, false);
            assertTrue(TestWindow.serverMenu().isEmpty());
            window.pressInServerList(KeyCode.F10, true);
            assertEquals(List.of("Second"), awaitMarked(window));
            hideServerMenu();
            window.pressInServerList(KeyCode.CONTEXT_MENU, false);
            assertEquals(List.of("Second"), awaitMarked(window));
        }
    }

    private static List<String> awaitMarked(TestWindow window) throws Exception {
        TestWindow.awaitTrue("No server is marked", () -> !window.markedServers().isEmpty());
        assertTrue(TestWindow.serverMenu().isPresent());
        return window.markedServers();
    }

    private static void hideServerMenu() throws Exception {
        ContextMenu menu = TestWindow.serverMenu().orElseThrow();
        TestWindow.onInterface(() -> {
            menu.hide();
            return null;
        });
    }

    @Test
    void emptyPartOfListHasNoMenu() throws Exception {
        try (TestWindow window = open("en", "First")) {
            window.rightClickEmptyPart();
            assertTrue(TestWindow.serverMenu().isEmpty());
            window.fireMenuItem("removeServer");
            TestWindow.answer("Spawnkeeper", new Texts("en").get("settings.remove"));
            window.await("emptyPane", Region.class, pane -> true);
            window.rightClickEmptyPart();
            window.pressInServerList(KeyCode.F10, true);
            assertTrue(TestWindow.serverMenu().isEmpty());
        }
    }

    /** The shown server is stopped, so the rules must come from the server that was clicked. */
    @Test
    void serverMenuFollowsClickedServer() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First", "Second")) {
            window.rightClickServer("Second");
            TestWindow.fireServerMenuItem("start");
            window.awaitText("serverName", "Second");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));
            window.selectServer("First");
            window.awaitText("serverName", "First");

            window.rightClickServer("Second");
            assertServerMenuDisabled(Set.of("start", "kill", "addMods", "removeServer", "deleteServer"));
            Server second = window.read("serverList", ListView.class, list -> (Server) list.getItems().get(1));
            second.process().stop();
            // The menu stays open and follows the state.
            TestWindow.awaitTrue("The menu does not follow the state",
                    () -> !TestWindow.isServerMenuItemDisabled("start"));
            assertServerMenuDisabled(Set.of("stop", "restart", "kill"));
            second.whileStopped(() -> {
                TestWindow.awaitTrue("The menu does not follow the backup",
                        () -> TestWindow.isServerMenuItemDisabled("start"));
                assertServerMenuDisabled(Set.of("start", "stop", "restart", "kill", "backUp", "addMods",
                        "removeServer", "deleteServer"));
                return null;
            });
            window.awaitText("serverName", "First");
        }
    }

    private static void assertServerMenuDisabled(Set<String> expected) throws Exception {
        ContextMenu menu = TestWindow.serverMenu().orElseThrow();
        assertEquals(expected, TestWindow.onInterface(() -> menu.getItems().stream().filter(MenuItem::isDisable)
                .map(MenuItem::getId).collect(Collectors.toSet())));
    }

    /** After the user decides to keep editing, no action may reach the clicked server or the shown one. */
    @Test
    void canceledServerMenuActionDoesNothing() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First", "Second")) {
            PropertiesFile.update(servers.resolve("Second").resolve("server.properties"),
                    Map.of("server-port", "25570"));
            for (String name : List.of("First", "Second")) {
                window.selectServer(name);
                window.awaitText("serverName", name);
                window.click("startButton");
                window.awaitText("stateLabel", texts.get("state.RUNNING"));
            }
            window.selectServer("First");
            window.awaitText("serverName", "First");
            window.selectTab("settingsTab");
            window.type("name", "Survival");
            List<Server> both = window.read("serverList", ListView.class,
                    list -> ((ListView<?>) list).getItems().stream().map(Server.class::cast).toList());

            for (String action : List.of("stop", "restart", "backUp", "dashboard", "backupsTab")) {
                keepEditing(window, action, texts);
                both.forEach(server -> assertEquals(ServerState.RUNNING, server.process().state(), action));
            }

            both.forEach(server -> server.process().stop());
            for (Server server : both) {
                TestWindow.awaitTrue("The server does not stop",
                        () -> server.process().state() == ServerState.STOPPED);
            }
            for (String action : List.of("start", "removeServer", "deleteServer")) {
                keepEditing(window, action, texts);
                both.forEach(server -> assertEquals(ServerState.STOPPED, server.process().state(), action));
                assertEquals(2, AppStorage.inHome(home).loadServers().size());
            }
            for (String name : List.of("First", "Second")) {
                assertTrue(Files.exists(servers.resolve(name).resolve("server.properties")));
                assertFalse(Files.exists(servers.resolve(name).resolve("backups")));
            }
        }
    }

    private static void keepEditing(TestWindow window, String action, Texts texts) throws Exception {
        window.rightClickServer("Second");
        TestWindow.fireServerMenuItem(action);
        TestWindow.answer("Spawnkeeper", texts.get("unsaved.stay"));
        TestWindow.awaitNoDialogs();
        // An action that ran anyway would do so before the interface handles the next event.
        assertTab(window, "settingsTab", "First");
        assertEquals("First", selectedServer(window));
        window.await("name", TextInputControl.class, field -> field.getText().equals("Survival"));
        TestWindow.awaitNoDialogs();
    }

    @Test
    void serverMenuActionsReachOnlyClickedServer() throws Exception {
        Texts texts = new Texts("en");
        Path first = servers.resolve("First");
        try (TestWindow window = open("en", "First", "Second", "Third")) {
            // Without unsaved changes.
            window.rightClickServer("Third");
            TestWindow.fireServerMenuItem("removeServer");
            TestWindow.answer("Spawnkeeper", texts.get("settings.remove"));
            window.awaitText("serverName", "First");
            assertEquals(List.of("First", "Second"), savedNames());
            assertTrue(Files.exists(servers.resolve("Third").resolve("server.properties")));

            window.selectTab("settingsTab");
            window.type("name", "Survival");
            window.rightClickServer("Second");
            TestWindow.fireServerMenuItem("deleteServer");
            TestWindow.answer("Spawnkeeper", texts.get("action.save"));
            // The confirmation of the deletion is still there.
            TestWindow.answer("Spawnkeeper", texts.get("action.cancel"));
            window.awaitText("serverName", "Second");
            assertEquals(List.of("Survival", "Second"), savedNames());

            window.selectServer("Survival");
            window.awaitText("serverName", "Survival");
            window.type("name", "Discarded");
            window.rightClickServer("Second");
            TestWindow.fireServerMenuItem("deleteServer");
            TestWindow.answer("Spawnkeeper", texts.get("unsaved.discard"));
            TestWindow.answer("Spawnkeeper", texts.get("delete.action"));
            window.awaitText("serverName", "Survival");
            assertEquals(List.of("Survival"), savedNames());
            assertFalse(Files.exists(servers.resolve("Second")));
            assertTrue(Files.exists(first.resolve("server.properties")));
        }
    }

    private List<String> savedNames() throws Exception {
        return AppStorage.inHome(home).loadServers().stream().map(ServerProfile::name).toList();
    }

    @Test
    void serverMenuStopsOnlyClickedServer() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First", "Second")) {
            PropertiesFile.update(servers.resolve("Second").resolve("server.properties"),
                    Map.of("server-port", "25570"));
            for (String name : List.of("First", "Second")) {
                window.selectServer(name);
                window.awaitText("serverName", name);
                window.click("startButton");
                window.awaitText("stateLabel", texts.get("state.RUNNING"));
            }
            window.rightClickServer("First");
            TestWindow.fireServerMenuItem("stop");
            window.awaitText("serverName", "First");
            window.awaitText("stateLabel", texts.get("state.STOPPED"));
            window.selectServer("Second");
            window.awaitText("serverName", "Second");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void clearsConsole(String language) throws Exception {
        Texts texts = new Texts(language);
        try (TestWindow window = open(language, "First", "Second")) {
            window.selectTab("consoleTab");
            assertTrue(window.isDisabled("clearButton"));
            assertEquals(texts.get("console.clear"), window.read("clearButton", Node.class, Node::getAccessibleText));
            MenuItem clear = window.read("lines", ListView.class, list -> list.getContextMenu().getItems().stream()
                    .filter(item -> texts.get("console.clear").equals(item.getText())).findFirst().orElseThrow());
            assertTrue(TestWindow.onInterface(clear::isDisable));

            window.click("startButton");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));
            window.type("command", "say old");
            window.click("sendButton");
            awaitLine(window, "INFO]: say old");
            window.click("clearButton");
            window.type("command", "say new");
            window.click("sendButton");
            awaitLine(window, "INFO]: say new");
            assertEquals(List.of("> say new", "[12:00:02] [Server thread/INFO]: say new"), consoleLines(window));

            // The console reads the whole log again when a server is selected.
            window.selectServer("Second");
            window.awaitText("serverName", "Second");
            assertEquals(List.of(), consoleLines(window));
            window.selectServer("First");
            window.awaitText("serverName", "First");
            assertEquals(List.of("> say new", "[12:00:02] [Server thread/INFO]: say new"), consoleLines(window));
            window.awaitText("stateLabel", texts.get("state.RUNNING"));

            window.click("stopButton");
            window.awaitText("stateLabel", texts.get("state.STOPPED"));
            awaitLine(window, "Exit code: 0");
            TestWindow.onInterface(() -> {
                clear.fire();
                return null;
            });
            assertEquals(List.of(), consoleLines(window));
            assertTrue(window.isDisabled("clearButton"));
            assertTrue(TestWindow.onInterface(clear::isDisable));
        }
    }

    private static void awaitLine(TestWindow window, String end) throws Exception {
        window.await("lines", ListView.class, list -> ((ListView<?>) list).getItems().stream()
                .anyMatch(line -> line.toString().endsWith(end)));
    }

    private static List<String> consoleLines(TestWindow window) throws Exception {
        return window.read("lines", ListView.class,
                list -> ((ListView<?>) list).getItems().stream().map(Object::toString).toList());
    }

    @Test
    void overviewFollowsServer() throws Exception {
        String unknown = "\u2013";
        try (TestWindow window = open("en", "First", "Second")) {
            PropertiesFile.update(servers.resolve("Second").resolve("server.properties"),
                    Map.of("server-port", "25570", "max-players", "7"));
            window.click("dashboardButton");
            window.awaitText("portValue", "25565");
            window.selectServer("Second");
            window.awaitText("portValue", "25570");
            for (String value : List.of("playersValue", "uptimeValue", "cpuValue", "downloadValue", "uploadValue")) {
                window.awaitText(value, unknown);
            }
            window.awaitText("memoryValue", unknown + " / 512 MB");

            window.click("startButton");
            // Starting shows the console.
            window.await("lines", ListView.class, list -> true);
            window.click("dashboardButton");
            window.awaitText("playersValue", "0 / 7");
            window.await("uptimeValue", Label.class, label -> label.getText().matches("0:00:\\d\\d"));
            window.await("memoryValue", Label.class, label -> label.getText().matches("\\d+ / 512 MB"));

            for (String chart : List.of("playersChart", "cpuChart", "memoryChart", "networkChart")) {
                window.await(chart, UsageChart.class, shown -> shown.lineCount() > 0);
            }
            window.await("highestMemory", Label.class,
                    label -> label.getText().matches("Highest since the start: \\d+ MB"));
            window.await("highestCpu", Label.class,
                    label -> label.getText().matches("Highest since the start: [\\d.]+%"));

            window.selectServer("First");
            window.awaitText("playersValue", unknown);
            window.await("memoryChart", UsageChart.class, chart -> chart.lineCount() == 0);
            window.awaitText("highestMemory", "Highest since the start: " + unknown);
            window.awaitText("memoryValue", unknown + " / 512 MB");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void dashboardShowsDetails(String language) throws Exception {
        Texts texts = new Texts(language);
        String unknown = "\u2013";
        try (TestWindow window = open(language, "First", "Second")) {
            Path directory = servers.resolve("First");
            Files.write(Files.createDirectories(directory.resolve("world")).resolve("level.dat"),
                    new byte[3 * 1024 * 1024]);
            window.click("dashboardButton");
            // Known without a running server.
            window.awaitText("worldsSize", texts.get("unit.mb", language.equals("ru") ? "3,0" : "3.0"));
            window.awaitText("backupsSize", texts.get("unit.mb", language.equals("ru") ? "0,0" : "0.0"));
            for (String size : List.of("totalSize", "freeSpace")) {
                window.await(size, Label.class, label -> !label.getText().equals(unknown));
            }
            window.await("javaVersion", Label.class, label -> Runtime.version().toString().startsWith(label.getText()));
            // The type of the test server is not known, and nothing has happened yet.
            for (String value : List.of("serverType", "minecraftVersion", "lastStart", "crashes", "automaticRestarts",
                    "lastBackup", "backupResult")) {
                window.awaitText(value, unknown);
            }
            window.awaitText("nextBackup", texts.get("overview.backup.next.off"));

            window.fireMenuItem("backUp");
            window.await("backups", ListView.class, list -> !list.getItems().isEmpty());
            window.click("startButton");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));
            window.type("command", "crash");
            window.click("sendButton");
            window.awaitText("stateLabel", texts.get("state.CRASHED"));
            window.click("dashboardButton");
            window.awaitText("backupResult", texts.get("overview.backup.successful"));
            window.awaitText("crashes", "1");
            window.awaitText("automaticRestarts", "0");
            for (String time : List.of("lastStart", "lastBackup")) {
                window.await(time, Label.class, label -> !label.getText().equals(unknown));
            }

            window.selectServer("Second");
            for (String value : List.of("worldsSize", "lastStart", "crashes", "lastBackup")) {
                window.awaitText(value, unknown);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void copiesAddress(String language) throws Exception {
        Texts texts = new Texts(language);
        String previous = TestWindow.onInterface(() -> Clipboard.getSystemClipboard().getString());
        try (TestWindow window = open(language, "First", "Second")) {
            Path properties = servers.resolve("First").resolve("server.properties");
            PropertiesFile.update(properties, Map.of("server-ip", "127.0.0.1", "server-port", "25570"));
            window.click("dashboardButton");
            copyAddress(window, texts, "127.0.0.1:25570");
            window.awaitText("addressNote", texts.get("overview.address.note.COMPUTER"));

            window.click("startButton");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));
            // The running server still uses the previous address.
            PropertiesFile.update(properties, Map.of("server-ip", "", "server-port", "25580"));
            window.click("dashboardButton");
            window.awaitText("portValue", "25570");
            copyAddress(window, texts, "127.0.0.1:25570");
            window.click("stopButton");
            window.awaitText("portValue", "25580");

            // The other addresses depend on the computer, but this one always exists.
            window.selectServer("Second");
            window.awaitText("portValue", "25565");
            window.read("address", ComboBox.class, list -> {
                list.getSelectionModel().selectLast();
                return null;
            });
            copyAddress(window, texts, "localhost");

            PropertiesFile.update(servers.resolve("Second").resolve("server.properties"), Map.of("server-port", "0"));
            window.awaitText("addressNote", texts.get("overview.address.note.none"));
            assertTrue(window.isDisabled("copyAddressButton"));
        } finally {
            if (previous != null) {
                putInClipboard(previous);
            }
        }
    }

    private static void copyAddress(TestWindow window, Texts texts, String expected) throws Exception {
        putInClipboard("");
        window.await("address", ComboBox.class,
                list -> list.getValue() instanceof PlayerAddress address && address.text().equals(expected));
        window.click("copyAddressButton");
        window.awaitText("addressNote", texts.get("overview.address.copied"));
        assertEquals(expected, TestWindow.onInterface(() -> Clipboard.getSystemClipboard().getString()));
    }

    private static void putInClipboard(String text) throws Exception {
        TestWindow.onInterface(() -> Clipboard.getSystemClipboard().setContent(Map.of(DataFormat.PLAIN_TEXT, text)));
    }

    @Test
    void keepsRunningIfExitIsCanceled() throws Exception {
        Texts texts = new Texts("en");
        try (TestWindow window = open("en", "First")) {
            window.click("startButton");
            window.awaitText("stateLabel", texts.get("state.RUNNING"));
            window.fireMenuItem("exit");
            TestWindow.answer("Spawnkeeper", texts.get("action.cancel"));
            window.click("stopButton");
            assertStopped(window, texts);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru"})
    void choosesWhenBackupsAreMade(String language) throws Exception {
        Texts texts = new Texts(language);
        try (TestWindow window = open(language, "First", "Second")) {
            window.selectTab("backupsTab");
            window.await("mode", ComboBox.class, box -> box.getValue() == Mode.OFF);
            assertFalse(window.isShown("interval") || window.isShown("time") || window.isShown("days"));
            assertTrue(window.isDisabled("keep"));
            window.awaitText("next", "");

            choose(window, "mode", Mode.INTERVAL);
            choose(window, "interval", 6);
            assertFalse(window.isShown("time") || window.isShown("days"));
            assertEquals(new BackupSchedule(6, 10), savedSchedule());

            choose(window, "mode", Mode.DAILY);
            choose(window, "time", LocalTime.of(23, 30));
            choose(window, "keep", 20);
            assertFalse(window.isShown("interval") || window.isShown("days"));
            BackupSchedule daily = savedSchedule();
            assertEquals(BackupSchedule.daily(LocalTime.of(23, 30), 20, daily.since()), daily);
            Instant planned = daily.nextAfter(daily.since(), ZoneId.systemDefault());
            window.awaitText("next", texts.get("backups.auto.next",
                    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.forLanguageTag(language))
                            .format(planned.atZone(ZoneId.systemDefault()))));

            choose(window, "mode", Mode.WEEKLY);
            // At least one day must stay.
            assertTrue(window.isDisabled("MONDAY"));
            window.click("SATURDAY");
            window.click("MONDAY");
            assertTrue(window.isDisabled("SATURDAY"));
            assertEquals(Set.of(DayOfWeek.SATURDAY), savedSchedule().days());

            window.selectServer("Second");
            window.await("mode", ComboBox.class, box -> box.getValue() == Mode.OFF);
            window.selectServer("First");
            window.await("mode", ComboBox.class, box -> box.getValue() == Mode.WEEKLY);
            window.await("time", ComboBox.class, box -> LocalTime.of(23, 30).equals(box.getValue()));
            window.await("SATURDAY", CheckBox.class, CheckBox::isSelected);
            assertEquals(Set.of(DayOfWeek.SATURDAY), savedSchedule().days());

            choose(window, "mode", Mode.OFF);
            window.awaitText("next", "");
            assertEquals(new BackupSchedule(0, 20), savedSchedule());
        }
    }

    @SuppressWarnings("unchecked")
    private static void choose(TestWindow window, String id, Object value) throws Exception {
        window.await(id, ComboBox.class, box -> !box.isDisabled());
        window.read(id, ComboBox.class, box -> {
            assertTrue(box.getItems().contains(value));
            box.setValue(value);
            return null;
        });
    }

    private BackupSchedule savedSchedule() throws Exception {
        return AppStorage.inHome(home).loadBackupSchedules().get(savedServer().id());
    }

    private static void assertDashboard(TestWindow window, Texts texts) throws Exception {
        window.await("overview", Region.class, pane -> pane.getWidth() > 0 && pane.getHeight() > 0);
        window.awaitText("portValue", "25565");
        assertFalse(window.isShown("tabs"));
        assertHeader(window, texts);
    }

    private static void assertTab(TestWindow window, String tab, Texts texts) throws Exception {
        assertTab(window, tab, "First");
        assertHeader(window, texts);
    }

    private static void assertTab(TestWindow window, String tab, String server) throws Exception {
        window.await("tabs", TabPane.class,
                pane -> tab.equals(pane.getSelectionModel().getSelectedItem().getId()));
        assertFalse(window.isShown("overview"));
        window.awaitText("serverName", server);
    }

    /** The name, state, and actions of the stopped server. */
    private static void assertHeader(TestWindow window, Texts texts) throws Exception {
        window.awaitText("serverName", "First");
        window.awaitText("stateLabel", texts.get("state.STOPPED"));
        assertTrue(window.isShown("startButton"));
    }

    private static void assertStopped(TestWindow window, Texts texts) throws Exception {
        window.awaitText("stateLabel", texts.get("state.STOPPED"));
        assertFalse(window.isDisabled("startButton"));
        for (String button : List.of("stopButton", "restartButton", "killButton")) {
            assertFalse(window.isShown(button), button);
        }
        assertFalse(window.isMenuItemDisabled("start"));
        assertTrue(window.isMenuItemDisabled("stop"));
        assertTrue(window.isMenuItemDisabled("restart"));
        assertFalse(window.isMenuItemDisabled("removeServer"));
        assertFalse(window.isMenuItemDisabled("deleteServer"));
        assertFalse(window.isDisabled("deleteServerButton"));
        window.selectTab("settingsTab");
        assertFalse(window.isDisabled("removeButton"));
        window.selectTab("consoleTab");
        assertTrue(window.isDisabled("command"));
        assertTrue(window.isDisabled("sendButton"));
    }

}
