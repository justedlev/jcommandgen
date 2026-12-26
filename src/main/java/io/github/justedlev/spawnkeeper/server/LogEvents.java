package io.github.justedlev.spawnkeeper.server;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognizes the server log lines that change what the application displays.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class LogEvents {

    // Matches "[12:00:00] [Server thread/INFO]: " and "[12:00:00 INFO]: ". Chat messages never match the
    // patterns below, because they start with the "<player>" prefix.
    private static final String PREFIX = "^(?:\\[[^\\]]*\\]\\s*)+: ";
    private static final Pattern READY = Pattern.compile(PREFIX + "Done \\([^)]*\\)! For help.*");
    // The first join after a name change reads "NewName (formerly known as OldName) joined the game".
    private static final Pattern PLAYER = Pattern.compile(PREFIX
            + "([.\\w]{1,17}) (?:(?:\\(formerly known as [.\\w]{1,17}\\) )?(joined)|left) the game$");
    private static final Pattern SAVED = Pattern.compile(PREFIX + "Saved the (?:game|world).*");

    // Minecraft 1.6 and earlier: "2013-10-01 12:00:00 [INFO] ", or without the date in the console of CraftBukkit.
    // What follows must match to the end of the line: without online mode, these versions accept almost any text of up
    // to 16 characters as a name, such as "Saved the world".
    private static final String OLD_PREFIX = "^(?:\\d{4}-\\d{2}-\\d{2} )?\\d{2}:\\d{2}:\\d{2} \\[INFO\\] ";
    private static final Pattern OLD_READY =
            Pattern.compile(OLD_PREFIX + "Done \\([^)]*\\)! For help, type \"help\" or \"\\?\"$");
    // Only 1.6 logs "joined the game" and "left the game". Earlier versions log just the connection.
    private static final Pattern OLD_JOINED = Pattern.compile(OLD_PREFIX + "([.\\w]{1,17})(?: joined the game"
            + "| ?\\[/(?:\\[[^\\s\\[\\]]*\\])?[^\\s\\[\\]]*\\] logged in with entity id \\d+ at \\(.*\\))$");
    private static final Pattern OLD_LEFT =
            Pattern.compile(OLD_PREFIX + "([.\\w]{1,17}) (?:left the game|lost connection: .*)$");
    // "Saved the world" and "Save complete." do not count: before 1.5.2, the server logs them while another thread
    // still writes the chunks. Since 1.5.2, "save-all flush" reports when that is done. 1.6 lacks the text of this
    // message and logs its key instead (MC-106552).
    private static final Pattern OLD_SAVED =
            Pattern.compile(OLD_PREFIX + "(?:Flushing completed|commands\\.save\\.flushEnd)$");

    // NeoForge colors its first lines, also if no terminal is there. Other servers can be forced to, for example with
    // -Dterminal.ansi=true. Besides colors, there are links and window titles ("ESC ] ... BEL"), and short codes such as
    // "ESC =".
    private static final Pattern ANSI = Pattern.compile("\u001B(?:\\[[0-?]*[ -/]*[@-~]"
            + "|\\][^\u0007\u001B]*(?:\u0007|\u001B\\\\)|[ -/]*[0-~])");
    // Lines without the prefix come from the launchers of Java itself, Paper, and Fabric, never from chat.
    private static final Pattern OLD_JAVA = Pattern.compile(
            "^Minecraft \\S.* requires running the server with Java \\d+ or above.*"
                    + "|^\\s*- (?=.*\\(minecraft\\) ).*\\(java\\)[ ,].*");

    record PlayerChange(String name, boolean joined) {
    }

    static String clean(String line) {
        return ANSI.matcher(line).replaceAll("");
    }

    static boolean isReady(String line) {
        return READY.matcher(line).matches() || OLD_READY.matcher(line).matches();
    }

    static boolean isSaved(String line) {
        return SAVED.matcher(line).matches() || OLD_SAVED.matcher(line).matches();
    }

    static Optional<PlayerChange> playerChange(String line) {
        Matcher matcher = PLAYER.matcher(line);
        if (matcher.matches()) {
            return Optional.of(new PlayerChange(matcher.group(1), matcher.group(2) != null));
        }
        Matcher joined = OLD_JOINED.matcher(line);
        if (joined.matches()) {
            return Optional.of(new PlayerChange(joined.group(1), true));
        }
        return Optional.of(OLD_LEFT.matcher(line))
                .filter(Matcher::matches)
                .map(left -> new PlayerChange(left.group(1), false));
    }

    /**
     * Whether the server refuses to start with this version of Java.
     */
    static boolean needsNewerJava(String line) {
        return line.contains("UnsupportedClassVersionError") || OLD_JAVA.matcher(line).matches();
    }
}
