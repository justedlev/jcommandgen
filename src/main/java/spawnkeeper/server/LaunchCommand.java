package spawnkeeper.server;

import spawnkeeper.UserException;
import spawnkeeper.model.Arguments;
import spawnkeeper.model.ServerProfile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class LaunchCommand {

    private LaunchCommand() {
    }

    /** Builds the command as separate arguments, so no shell quoting is involved. */
    public static List<String> of(ServerProfile profile) throws UserException {
        List<String> command = new ArrayList<>();
        command.add(profile.javaPath().isEmpty() ? defaultJava() : profile.javaPath());
        command.add("-Xms" + profile.minRamMb() + "M");
        command.add("-Xmx" + profile.maxRamMb() + "M");
        command.add("-Dfile.encoding=UTF-8");
        command.add("-Dstdout.encoding=UTF-8");
        command.add("-Dstderr.encoding=UTF-8");
        if (profile.skipOutdatedWarning()) {
            command.add("-DIReallyKnowWhatIAmDoingISwear");
        }
        // Java uses the last value of a repeated option, so the user can override the ones above.
        command.addAll(Arguments.split(profile.javaArguments()));
        command.add("-jar");
        command.add(profile.jarName());
        if (!profile.serverWindow()) {
            command.add("nogui");
        }
        command.addAll(Arguments.split(profile.serverArguments()));
        return command;
    }

    /** The Java running this application, or the one on the PATH when the runtime has no launcher. */
    public static String defaultJava() {
        for (String executable : List.of("java", "java.exe")) {
            Path path = Path.of(System.getProperty("java.home"), "bin", executable);
            if (Files.isRegularFile(path)) {
                return path.toString();
            }
        }
        return "java";
    }

}
