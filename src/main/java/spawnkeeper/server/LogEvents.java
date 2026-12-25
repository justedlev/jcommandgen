package spawnkeeper.server;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Recognizes the server log lines that change what the application displays. */
final class LogEvents {

    // Matches "[12:00:00] [Server thread/INFO]: " and "[12:00:00 INFO]: ". Chat messages never match the
    // patterns below, because they start with the "<player>" prefix.
    private static final String PREFIX = "^(?:\\[[^\\]]*\\]\\s*)+: ";
    private static final Pattern READY = Pattern.compile(PREFIX + "Done \\([^)]*\\)! For help.*");
    // The first join after a name change reads "NewName (formerly known as OldName) joined the game".
    private static final Pattern PLAYER = Pattern.compile(PREFIX
            + "([.\\w]{1,17}) (?:(?:\\(formerly known as [.\\w]{1,17}\\) )?(joined)|left) the game$");
    private static final Pattern SAVED = Pattern.compile(PREFIX + "Saved the (?:game|world).*");
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;?]*[ -/]*[@-~]");
    // Lines without the prefix come from the launchers of Java itself, Paper, and Fabric, never from chat.
    private static final Pattern OLD_JAVA = Pattern.compile(
            "^Minecraft \\S.* requires running the server with Java \\d+ or above.*"
            + "|^\\s*- (?=.*\\(minecraft\\) ).*\\(java\\)[ ,].*");

    record PlayerChange(String name, boolean joined) {
    }

    private LogEvents() {
    }

    static String clean(String line) {
        return ANSI.matcher(line).replaceAll("");
    }

    static boolean isReady(String line) {
        return READY.matcher(line).matches();
    }

    static boolean isSaved(String line) {
        return SAVED.matcher(line).matches();
    }

    static Optional<PlayerChange> playerChange(String line) {
        Matcher matcher = PLAYER.matcher(line);
        return matcher.matches()
                ? Optional.of(new PlayerChange(matcher.group(1), matcher.group(2) != null))
                : Optional.empty();
    }

    /** Whether the server refuses to start with this version of Java. */
    static boolean needsNewerJava(String line) {
        return line.contains("UnsupportedClassVersionError") || OLD_JAVA.matcher(line).matches();
    }

}
