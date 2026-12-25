package io.github.justedlev.spawnkeeper.model;

import io.github.justedlev.spawnkeeper.UserException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits command-line arguments that the user typed as one line.
 *
 * <p>Spaces separate arguments, and double quotes keep spaces inside one. Everything else is literal, including
 * backslashes, because they are common in Windows paths. An argument can therefore never contain a double quote, which
 * could not be passed on safely in a Windows batch file.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Arguments {

    public static List<String> split(String line) throws UserException {
        List<String> arguments = new ArrayList<>();
        // Null between arguments, so that "" can be an empty argument.
        StringBuilder current = null;
        int openQuote = -1;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (Character.isISOControl(c) && c != '\t') {
                // A line break would start a new command in a batch file, even inside quotes.
                throw new UserException("error.arguments.control");
            }
            if (openQuote < 0 && (c == ' ' || c == '\t')) {
                if (current != null) {
                    arguments.add(current.toString());
                    current = null;
                }
                continue;
            }
            if (current == null) {
                current = new StringBuilder();
            }
            if (c == '"') {
                openQuote = openQuote < 0 ? i : -1;
            } else {
                current.append(c);
            }
        }
        if (openQuote >= 0) {
            throw new UserException("error.arguments.quote", line.substring(openQuote));
        }
        if (current != null) {
            arguments.add(current.toString());
        }
        return arguments;
    }

}
