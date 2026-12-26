package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Shows folders in the file manager of the operating system. JavaFX cannot do this: on Windows, its
 * {@code HostServices.showDocument} always starts the web browser.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FolderOpener {

    /**
     * Can take several seconds, so do not call it on the JavaFX thread.
     *
     * @param wait how long to wait for a program that does not end
     */
    public static void open(Path folder, Duration wait) throws UserException, InterruptedException {
        if (!Files.isDirectory(folder)) {
            throw new UserException("error.folder.missing", folder);
        }
        boolean opened = System.getProperty("os.name").startsWith("Windows")
                ? openOnWindows(folder)
                : runFirstWorking(linuxCommands(folder.toString()), wait);
        if (!opened) {
            throw new UserException("error.folder.open", folder);
        }
    }

    private static boolean openOnWindows(Path folder) {
        try {
            // Explorer returns an error code even when it succeeds, so only a failed start can be noticed.
            start(windowsCommand(folder.toString()));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static List<String> windowsCommand(String folder) {
        // Explorer splits its arguments at commas, but Java adds quotes only for spaces. A path that ends with a
        // backslash is the root of a drive, where the backslash would escape the closing quote.
        return List.of("explorer.exe", folder.endsWith("\\") ? folder : '"' + folder + '"');
    }

    /**
     * Not every desktop has xdg-open, and gio comes with GTK desktops.
     */
    static List<List<String>> linuxCommands(String folder) {
        return List.of(List.of("xdg-open", folder), List.of("gio", "open", folder));
    }

    static boolean runFirstWorking(List<List<String>> commands, Duration wait) throws InterruptedException {
        for (List<String> command : commands) {
            try {
                Process process = start(command);
                // On some desktops, the command runs until the user closes the file manager.
                if (!process.waitFor(wait.toMillis(), TimeUnit.MILLISECONDS) || process.exitValue() == 0) {
                    return true;
                }
            } catch (IOException e) {
                // The program is not installed, so try the next one.
            }
        }
        return false;
    }

    private static Process start(List<String> command) throws IOException {
        // Nobody reads the output, and a full pipe would block the program.
        return new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
    }
}
