package io.github.justedlev.spawnkeeper.ui;

import javafx.util.StringConverter;
import lombok.RequiredArgsConstructor;

import java.util.function.Function;

/**
 * Shows the items of a list that the user can choose from, but not type into.
 */
@RequiredArgsConstructor
final class DisplayConverter<T> extends StringConverter<T> {

    private final Function<T, String> text;

    @Override
    public String toString(T item) {
        return item == null ? "" : text.apply(item);
    }

    @Override
    public T fromString(String string) {
        throw new UnsupportedOperationException();
    }
}
