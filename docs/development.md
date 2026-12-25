# Development guide

## Set up

You need JDK 17 or later. The build is tested on JDK 17, 21, and 25.

The project includes the Maven Wrapper, which downloads the right Maven version on the first build. On Windows, use
`mvnw.cmd` instead of `./mvnw`.

<!-- x-release-please-start-version -->
```bash
./mvnw package
java -jar target/spawnkeeper-0.11.0.jar
```
<!-- x-release-please-end -->

`./mvnw package` also copies the dependencies to `target/lib`. JavaFX libraries contain native code, so a build only runs
on the operating system it was made on.

To start the application from an IDE, run `spawnkeeper.SpawnkeeperLauncher`, not `SpawnkeeperApplication`. JavaFX
refuses to start an `Application` class from the class path.

To keep test data away from your own servers, use another home folder:

<!-- x-release-please-start-version -->
```bash
java -Duser.home=/tmp/spawnkeeper-test -jar target/spawnkeeper-0.11.0.jar
```
<!-- x-release-please-end -->

## Structure

| Package | Responsibility |
|---|---|
| `spawnkeeper.model` | `ServerProfile`: the saved settings of a server and their validation |
| `spawnkeeper.server` | Server processes, log parsing, the list of servers, and backups of running servers |
| `spawnkeeper.files` | Reading and writing files: application data, `server.properties`, `eula.txt`, scripts, and backups |
| `spawnkeeper.download` | Mojang's version list and server downloads |
| `spawnkeeper.ui` | JavaFX controllers and dialogs |

Only `spawnkeeper.ui` and `SpawnkeeperApplication` use JavaFX. The layouts and styles are in `src/main/resources/gui`,
and the texts are in `src/main/resources/i18n`.

## How it works

**Processes.** `ServerProcess` starts a server and reads its output on a separate thread. The state changes when known
lines appear in the log, such as `Done (4.1s)! For help`. `LogEvents` contains these patterns. They must not match chat
messages, or players could fake them.

**Window updates.** Server threads never touch the interface. `MainController` reads the state of the servers five
times a second, so a server that logs a lot cannot slow the window down.

**Slow work.** Downloads and backups run through `Background`, which returns results on the JavaFX thread.

**Backups of a running server.** `WorldBackup` turns automatic saving off, asks the server to save, and waits for its
confirmation before it copies files. It turns saving on again even if the backup fails. If the server stops while files
are copied, the backup is discarded.

**Reserved worlds.** During a backup or restore, `ServerProcess` is reserved. The server cannot be started or removed
from the list, and restarts wait until the work ends. Closing the window also waits, because an interrupted restore could
leave the server without its world.

**Errors.** Throw a `UserException` with a text key for problems the user can solve. Other exceptions are shown with
their technical message.

**Files.** `SafeFiles` writes to a temporary file and then replaces the original, so an interrupted write does not
damage it.

**Portable version.** The launcher of the portable version sets `spawnkeeper.portable` to the application folder.
`AppStorage` then saves data there instead of the home folder, and saves paths inside that folder as relative paths. The
rest of the application only sees absolute paths. To try it from source, add
`-Dspawnkeeper.portable=/tmp/spawnkeeper-portable` to the `java` command.

**Shortcuts.** Menu items in `main.fxml` have an `id` and, if needed, a default `accelerator`. `Shortcuts` applies the
user's changes, which are saved in `settings.json` by item `id`, so do not rename one. Each `id` needs a description:
`shortcut.<id>` in the text files.

**Third-party software.** Maven writes the runtime dependencies and their versions to `third-party.txt`. If you add a
library from a new group, add its license to `ThirdParty` and `NOTICE`. `ThirdPartyTest` fails until you do.

## MaterialFX

Most controls come from [MaterialFX](https://github.com/palexdev/MaterialFX), with two exceptions to its usual setup:

- `style.css` imports the MaterialFX stylesheet directly. `UserAgentBuilder` unpacks themes into a shared temporary
  folder, which crashed the application when two copies started together.
- Dropdowns are the standard JavaFX `ComboBox`. `MFXComboBox` 11.17.0 opens almost empty on the first click.

## Tests

```bash
./mvnw test
```

To run one class, use `./mvnw test -Dtest=ServerProcessTest`.

The tests need no internet connection and no Minecraft server. `FakeServer` imitates a server console and runs as a real
process, and `VersionCatalogTest` uses a local web server.

### Interface tests

`InterfaceTest` starts the real application with its data in a temporary home folder. It opens every tab in English and
Russian, selects a server, saves settings, and starts and stops a server. It does not check how the window looks or most
dialogs, so check changes to those by hand in both languages.

The tests open windows for a few seconds. On Linux, they need a display:

- To keep the windows off your screen, install Xvfb and run `xvfb-run -a ./mvnw test`.
- If `DISPLAY` is not set, the tests are skipped, and the output says why. If the variable `CI` is `true`, they fail
  instead, so that a workflow without a display is noticed.

JavaFX writes a copy of the icon font for each icon, so the tests need about 700 MB in the temporary folder. They delete
the copies at the end, but not if you stop them early. If icons fail to load, delete old `+JXF*` files there.

`TestWindow` finds controls by their `fx:id` and only while they are shown. When you add tests:

- Check behavior, not the layout or the text of buttons.
- Wait for a condition with the `await` methods. Never use a fixed delay.
- Open the window in a `try` block. Closing it stops the servers and fails the test if the interface threw an exception.

The helper uses only JavaFX and JUnit. [TestFX](https://github.com/TestFX/TestFX) adds mouse and keyboard control, but
these tests do not need it, and it would be another dependency to keep compatible with JavaFX and JUnit.

## Change texts

Add each text to every `messages*.properties` file. `TextsTest` fails if a key or a placeholder
such as `%s` is missing in one of them.

To add a language:

1. Copy `messages.properties` to `messages_<code>.properties` and translate it.
2. Run `./mvnw test`. `TextsTest` checks every language that has a file.

The language then appears in the menu by itself, and is selected on the first start if the system uses it.
