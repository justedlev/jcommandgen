package io.github.justedlev.spawnkeeper.files;

import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.server.LaunchCommand;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Creates a script that starts a server without this application.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class StartScript {

    public static void write(ServerProfile profile, Path file) throws UserException, IOException {
        boolean batch = file.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(cmd|bat)");
        String content = batch ? batch(profile) : shell(profile);
        SafeFiles.write(file, content.getBytes(StandardCharsets.UTF_8));
        if (!batch) {
            // Ignored on file systems without executable permissions.
            file.toFile().setExecutable(true);
        }
    }

    static String batch(ServerProfile profile) throws UserException, IOException {
        return lines(
                List.of(
                        "@echo off",
                        "chcp 65001 >nul",
                        "cd /d " + batchQuote(profile.directory()),
                        join(profile, true, StartScript::batchArgument),
                        "pause"
                ), "\r\n"
        );
    }

    static String shell(ServerProfile profile) throws UserException, IOException {
        return lines(
                List.of(
                        "#!/bin/sh",
                        "cd " + shellQuote(profile.directory()) + " || exit 1",
                        "exec " + join(profile, false, StartScript::shellQuote)
                ), "\n"
        );
    }

    private static String join(ServerProfile profile, boolean windows, UnaryOperator<String> quote)
            throws UserException, IOException {
        return LaunchCommand.of(profile, windows).stream().map(quote).collect(Collectors.joining(" "));
    }

    private static String lines(List<String> lines, String separator) {
        return String.join(separator, lines) + separator;
    }

    private static String batchArgument(String value) {
        // Java reads \" as a literal quote, so backslashes before the closing quote must be doubled.
        String trailing = value.substring(value.replaceAll("\\\\+$", "").length());
        return batchQuote(value + trailing);
    }

    private static String batchQuote(String value) {
        // Neither Windows paths nor split arguments can contain quotes.
        // A percent sign must be doubled inside a batch file.
        return '"' + value.replace("%", "%%") + '"';
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
