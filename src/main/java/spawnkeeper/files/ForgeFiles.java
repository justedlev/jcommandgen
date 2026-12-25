package spawnkeeper.files;

import spawnkeeper.UserException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds out how an installed Forge or NeoForge server starts.
 *
 * <p>Since Minecraft 1.17, their installers create {@code run.sh} and {@code run.bat}, which pass argument files to
 * Java. An update replaces both scripts but leaves the files of the previous version in {@code libraries}, so only a
 * script tells which version is installed. The scripts are read, never run: another process between this application and
 * the server would survive a forced stop.
 */
public final class ForgeFiles {

    /** Names of the scripts that the installers create. */
    public static final List<String> RUN_SCRIPTS = List.of("run.sh", "run.bat");
    /** Options for Java that belong to the user. An update keeps this file. */
    private static final String USER_ARGUMENTS = "user_jvm_args.txt";

    private static final Pattern ARGUMENT_FILE = Pattern.compile(
            "@\"?(libraries[/\\\\]net[/\\\\](?:minecraftforge|neoforged)[/\\\\](?:forge|neoforge)[/\\\\][^/\\\\\\s\"']+)"
                    + "[/\\\\](?:unix|win)_args\\.txt");
    private static final Pattern COMMENT = Pattern.compile("\\s*(?:#|::|@?rem\\b).*", Pattern.CASE_INSENSITIVE);
    /** Files next to the scripts that look like the server. Current versions of Forge start the shim themselves. */
    private static final Pattern OTHER_JAR = Pattern.compile("(?:neo)?forge-.*-(?:shim|installer)\\.jar");

    private static final Pattern MEMORY = Pattern.compile(
            "(-Xms|-ms|-XX:InitialHeapSize=|-Xmx|-mx|-XX:MaxHeapSize=)(\\d{1,15})([kmgt]?)", Pattern.CASE_INSENSITIVE);

    /** Memory limits in megabytes. Null if they are not set. */
    public record Memory(Integer min, Integer max) {
    }

    private ForgeFiles() {
    }

    public static boolean isRunScript(String fileName) {
        return RUN_SCRIPTS.contains(fileName);
    }

    /** Returns the file that starts the server when the user has chosen the given one, and checks a run script. */
    public static Path serverFile(Path chosen) throws UserException, IOException {
        Path directory = chosen.toAbsolutePath().getParent();
        String name = chosen.getFileName().toString();
        if (isRunScript(name)) {
            versionDirectory(directory, name);
        } else if (OTHER_JAR.matcher(name).matches()) {
            for (String script : RUN_SCRIPTS) {
                if (Files.isRegularFile(directory.resolve(script)) && findVersion(directory.resolve(script)) != null) {
                    return directory.resolve(script);
                }
            }
        }
        return chosen;
    }

    /**
     * Returns the argument file of the installed version, relative to the server's folder.
     *
     * @param windows whether the server starts on Windows. The two files separate paths differently.
     */
    public static String argumentFile(Path directory, String runScript, boolean windows)
            throws UserException, IOException {
        String file = versionDirectory(directory, runScript) + (windows ? "/win_args.txt" : "/unix_args.txt");
        if (!Files.isRegularFile(directory.resolve(file))) {
            throw new UserException("error.forge.incomplete", directory.resolve(file));
        }
        return file;
    }

    /**
     * Returns the folder of the installed version, relative to the server's folder and separated by {@code /}. Its last
     * two parts are the name of the loader and its version. Null if no run script of Forge or NeoForge is found.
     *
     * @param serverFile the file that starts the server. If it is not a run script, the ones next to it are used.
     */
    public static String installedVersion(Path directory, String serverFile) throws IOException {
        for (String script : isRunScript(serverFile) ? List.of(serverFile) : RUN_SCRIPTS) {
            Path file = directory.resolve(script);
            String version = Files.isRegularFile(file) ? findVersion(file) : null;
            if (version != null) {
                return version;
            }
        }
        return null;
    }

    /** Returns the file with the user's own options for Java, or null if there is none. */
    public static String userArgumentFile(Path directory) {
        return Files.isRegularFile(directory.resolve(USER_ARGUMENTS)) ? USER_ARGUMENTS : null;
    }

    /** Reads the memory limits from the user's own options for Java. */
    public static Memory memory(Path directory) throws IOException {
        Integer min = null;
        Integer max = null;
        if (userArgumentFile(directory) != null) {
            for (String line : lines(directory.resolve(USER_ARGUMENTS))) {
                for (String option : line.replaceFirst("#.*", "").trim().split("[\\s\"']+")) {
                    Matcher matcher = MEMORY.matcher(option);
                    if (matcher.matches()) {
                        int megabytes = megabytes(Long.parseLong(matcher.group(2)), matcher.group(3));
                        // Java uses the last value of a repeated option.
                        if (matcher.group(1).matches("-Xms|-ms|.*Initial.*")) {
                            min = megabytes;
                        } else {
                            max = megabytes;
                        }
                    }
                }
            }
        }
        return new Memory(min, max);
    }

    private static int megabytes(long value, String unit) {
        double bytes = value * Math.pow(1024, " kmgt".indexOf(unit.isEmpty() ? " " : unit.toLowerCase()));
        return (int) Math.min(Integer.MAX_VALUE, bytes / (1024 * 1024));
    }

    private static String versionDirectory(Path directory, String runScript) throws UserException, IOException {
        String version = findVersion(directory.resolve(runScript));
        if (version == null) {
            throw new UserException("error.forge.script", directory.resolve(runScript));
        }
        return version;
    }

    private static String findVersion(Path runScript) throws IOException {
        for (String line : lines(runScript)) {
            Matcher matcher = ARGUMENT_FILE.matcher(line);
            if (!COMMENT.matcher(line).matches() && matcher.find()) {
                return matcher.group(1).replace('\\', '/');
            }
        }
        return null;
    }

    private static List<String> lines(Path file) throws IOException {
        // The user can edit these files in any encoding. This one accepts every byte, and the options are ASCII.
        return Files.readAllLines(file, StandardCharsets.ISO_8859_1);
    }

}
