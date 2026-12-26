package io.github.justedlev.spawnkeeper.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Finds a text in the shown lines of the console, and follows the lines that are added and removed.
 */
final class ConsoleSearch {

    /**
     * Null while nothing is searched.
     */
    private Pattern pattern;
    /**
     * The lines with the text, in the order of their numbers.
     */
    private final List<ConsoleLine> matches = new ArrayList<>();
    /**
     * The line that was found last, or null.
     */
    private ConsoleLine current;

    /**
     * Searches other lines or another text. An empty text finds nothing.
     */
    void start(String text, List<ConsoleLine> lines) {
        pattern = text.isEmpty() ? null
                : Pattern.compile(text, Pattern.LITERAL | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        matches.clear();
        add(lines);
    }

    void add(List<ConsoleLine> lines) {
        if (pattern != null) {
            lines.stream().filter(line -> pattern.matcher(line.text()).find()).forEach(matches::add);
        }
    }

    /**
     * Forgets the lines before this number, which are no longer in the console.
     */
    void removeBefore(long number) {
        matches.subList(0, ConsoleLine.indexFrom(matches, number)).clear();
    }

    void clear() {
        matches.clear();
        current = null;
    }

    boolean isActive() {
        return pattern != null;
    }

    int count() {
        return matches.size();
    }

    /**
     * The place of the found line among all of them, starting with 1, or 0 if there is none.
     */
    int position() {
        int index = current == null ? matches.size() : ConsoleLine.indexFrom(matches, current.number());
        return index < matches.size() && matches.get(index).equals(current) ? index + 1 : 0;
    }

    /**
     * Stays at the found line if it still matches. Otherwise, goes to the closest one after it.
     */
    Optional<ConsoleLine> nearest(long firstShown) {
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        // Without a match below, the last one is the closest above.
        int index = ConsoleLine.indexFrom(matches, current == null ? firstShown : current.number());
        return select(Math.min(index, matches.size() - 1));
    }

    /**
     * Goes to the next match, and from the last one to the first.
     *
     * @param firstShown the number of the first line in view, where the search begins
     */
    Optional<ConsoleLine> next(long firstShown) {
        if (matches.isEmpty() || current == null) {
            return nearest(firstShown);
        }
        return select(ConsoleLine.indexFrom(matches, current.number() + 1) % matches.size());
    }

    Optional<ConsoleLine> previous(long firstShown) {
        if (matches.isEmpty() || current == null) {
            return nearest(firstShown);
        }
        return select(Math.floorMod(ConsoleLine.indexFrom(matches, current.number()) - 1, matches.size()));
    }

    private Optional<ConsoleLine> select(int index) {
        current = matches.get(index);
        return Optional.of(current);
    }

    /**
     * Where the text is in a line.
     */
    List<MatchResult> in(String line) {
        return pattern == null ? List.of() : pattern.matcher(line).results().toList();
    }
}
