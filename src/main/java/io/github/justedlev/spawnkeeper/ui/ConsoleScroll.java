package io.github.justedlev.spawnkeeper.ui;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.event.Event;
import javafx.event.EventDispatcher;
import javafx.scene.control.IndexedCell;
import javafx.scene.control.ListView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;

import java.util.List;
import java.util.Set;

/**
 * Keeps the end of the console in view until the user scrolls away from it. Then, new lines do not move the text.
 *
 * <p>The list alone does neither if its lines have different heights: it only estimates the heights of the lines that
 * it has not shown, and moves the text when a later layout corrects them. Therefore, the position is checked after the
 * layouts that follow a change, before the window is drawn.
 */
final class ConsoleScroll {

    /**
     * One attempt can miss, because it shows lines with heights that were not known before.
     */
    private static final int ATTEMPTS = 10;
    /**
     * The corrections come with the next layouts. Later, the position only changes if somebody scrolls.
     */
    private static final int SETTLING_PULSES = 5;
    private static final double TOLERANCE = 1;

    private final ListView<ConsoleLine> lines;
    private final Runnable afterLayout = this::afterLayout;
    /**
     * For how many more pulses the position is restored.
     */
    private int settling;
    private boolean following = true;
    /**
     * The first line in view, if it must stay where it is, or -1.
     */
    private int anchor = -1;
    private double anchorTop;
    /**
     * The list applies some input only with its next layout, so the effect is read when it is needed.
     */
    private boolean moved;
    /**
     * Whether the last input went as far down as possible. The list can still miss the end, which it estimates.
     */
    private boolean movedToEnd;
    /**
     * Holding the mouse button on the scroll bar scrolls without further events.
     */
    private boolean pressed;
    /**
     * Whether a found line must stay in view, also if it is so close to the end that the list would follow new lines.
     */
    private boolean held;
    /**
     * The found line, or where the user was before the lines were replaced, or null.
     */
    private Place place;
    private final ReadOnlyBooleanWrapper away = new ReadOnlyBooleanWrapper();

    private record Place(long number, double top) {
    }

    ConsoleScroll(ListView<ConsoleLine> lines) {
        this.lines = lines;
        EventDispatcher dispatcher = lines.getEventDispatcher();
        lines.setEventDispatcher((event, tail) -> {
            if (event instanceof ScrollEvent) {
                // The wheel moves the lines that are laid out, so they must be the current ones at their final place.
                lines.layout();
                restorePosition();
            }
            Event result = dispatcher.dispatchEvent(event, tail);
            afterInput(event);
            return result;
        });
        lines.widthProperty().addListener(observable -> resized());
        lines.heightProperty().addListener(observable -> resized());
        lines.sceneProperty().addListener((observable, previous, scene) -> {
            if (previous != null) {
                previous.removePostLayoutPulseListener(afterLayout);
            }
            if (scene != null) {
                scene.addPostLayoutPulseListener(afterLayout);
            }
        });
    }

    /**
     * Another width changes the heights of wrapped lines. The cells still have their previous places here.
     */
    private void resized() {
        if (!following && !moved && anchor < 0) {
            int index = place == null ? -1 : ConsoleLine.indexFrom(lines.getItems(), place.number);
            if (index >= 0 && index < lines.getItems().size()
                    && lines.getItems().get(index).number() == place.number) {
                anchor = index;
                // The line must not disappear below a lower edge.
                anchorTop = place.top < lines.getHeight() * 2 / 3 ? place.top : lines.getHeight() / 3;
            } else {
                keepFirstLine(flow());
            }
        }
        settling = SETTLING_PULSES;
    }

    private void afterInput(Event event) {
        boolean wheel = event instanceof ScrollEvent;
        if (event.getEventType() == MouseEvent.MOUSE_PRESSED) {
            pressed = true;
        } else if (event.getEventType() == MouseEvent.MOUSE_RELEASED) {
            pressed = false;
        } else if (!wheel && !(event instanceof KeyEvent) && event.getEventType() != MouseEvent.MOUSE_DRAGGED) {
            return;
        }
        VirtualFlow<?> flow = flow();
        leavePlace();
        moved = true;
        // The position is an estimate, which can also be 1 after scrolling up from the end.
        movedToEnd = flow != null && flow.getPosition() >= 1 && !goesUp(event);
        anchor = -1;
        if (wheel) {
            // Unlike other input, the wheel has already moved the lines, by the exact distance. The next layout can move
            // them again if the estimate is wrong, so what is in view must be read now.
            following = movedToEnd || isEndInView(flow);
            moved = false;
            if (!following) {
                keepFirstLine(flow);
            }
            settling = SETTLING_PULSES;
        }
    }

    private static boolean goesUp(Event event) {
        return switch (event) {
            case ScrollEvent wheel -> wheel.getDeltaY() > 0;
            case KeyEvent key -> Set.of(KeyCode.UP, KeyCode.PAGE_UP, KeyCode.HOME).contains(key.getCode());
            default -> false;
        };
    }

    /**
     * Call it before changing the lines or their heights.
     */
    void beforeChange() {
        // While nothing is restored, others can scroll too, such as a screen reader.
        if (moved || pressed || settling == 0) {
            readPosition();
        }
        // Several changes can happen before the next layout.
        if (!following && !pressed && anchor < 0) {
            keepFirstLine(flow());
        }
        settling = SETTLING_PULSES;
    }

    /**
     * Call it after removing the oldest lines.
     */
    void removedOldest(int count) {
        anchor = Math.max(-1, anchor - count);
    }

    /**
     * Shows the newest line and follows new ones from now on.
     */
    void toEnd() {
        leavePlace();
        moved = false;
        following = true;
        settle();
    }

    /**
     * Whether the end is not in view.
     */
    ReadOnlyBooleanProperty awayProperty() {
        return away.getReadOnlyProperty();
    }

    /**
     * Shows a line, and does not follow new ones until the user scrolls to the end or {@link #release} is called.
     */
    void show(int index) {
        show(index, 0, 0);
    }

    /**
     * Shows a part of a line, which can be higher than the list. Without a height, it is the whole line.
     */
    void show(int index, double partTop, double partHeight) {
        VirtualFlow<?> flow = flow();
        if (flow == null) {
            return;
        }
        lines.layout();
        IndexedCell<?> cell = flow.getVisibleCell(index);
        double height = partHeight > 0 || cell == null ? partHeight : cell.getHeight();
        double length = flow.getViewportLength();
        boolean visible = cell != null && cell.getLayoutY() + partTop >= -TOLERANCE
                && cell.getLayoutY() + partTop + height <= length + TOLERANCE;
        held = true;
        keep(index, visible ? cell.getLayoutY() : length / 3 - partTop);
        place = new Place(lines.getItems().get(index).number(), anchorTop);
    }

    /**
     * Lets the console follow new lines again if the end is in view.
     */
    void release() {
        leavePlace();
    }

    /**
     * The first line in view, or 0.
     */
    int firstShown() {
        lines.layout();
        VirtualFlow<?> flow = flow();
        IndexedCell<?> first = flow == null ? null : flow.getFirstVisibleCell();
        return first == null ? 0 : first.getIndex();
    }

    /**
     * Shows other lines, for example only a part of them, and stays as close as possible to the ones in view. Another
     * call returns to the same place, unless the user scrolls in between.
     *
     * @param selected a line that stays where it is if it is in view, or -1
     */
    void replace(List<ConsoleLine> replacement, int selected) {
        beforeChange();
        boolean wasFollowing = following;
        VirtualFlow<?> flow = flow();
        IndexedCell<?> cell = flow == null || selected < 0 ? null : flow.getVisibleCell(selected);
        if (cell != null) {
            keep(selected, cell.getLayoutY());
            place = null;
        }
        if (place == null && !following && anchor >= 0 && anchor < lines.getItems().size()) {
            place = new Place(lines.getItems().get(anchor).number(), anchorTop);
        }
        lines.getItems().setAll(replacement);
        if (!following && place != null) {
            // A short list shows its end, which must not count as going there.
            held = !wasFollowing;
            keep(Math.min(ConsoleLine.indexFrom(replacement, place.number), replacement.size() - 1), place.top);
        }
        if (wasFollowing) {
            place = null;
        }
        settle();
    }

    private void leavePlace() {
        held = false;
        place = null;
    }

    private void keep(int index, double top) {
        moved = false;
        following = false;
        anchor = index;
        anchorTop = top;
        settle();
    }

    private void settle() {
        settling = SETTLING_PULSES;
        // Not every caller changes something that needs a new layout.
        Platform.requestNextPulse();
    }

    private void readPosition() {
        following = !held && (moved && movedToEnd || isAtEnd());
        moved = false;
    }

    private void keepFirstLine(VirtualFlow<?> flow) {
        IndexedCell<?> first = flow == null ? null : flow.getFirstVisibleCell();
        if (first != null) {
            anchor = first.getIndex();
            anchorTop = first.getLayoutY();
        }
    }

    private void afterLayout() {
        restorePosition();
        away.set(!isAtEnd() && !(settling > 0 ? following : moved && movedToEnd));
    }

    private void restorePosition() {
        if (settling == 0) {
            return;
        }
        if (moved) {
            readPosition();
        }
        if (following) {
            for (int i = 0; i < ATTEMPTS && !isAtEnd(); i++) {
                showEnd(flow(), lines.getItems().size() - 1);
                lines.layout();
            }
        } else {
            for (int i = 0; i < ATTEMPTS && anchor >= 0 && !showAnchor(flow(), i == 0); i++) {
                lines.layout();
            }
        }
        settling--;
        if (settling == 0) {
            anchor = -1;
        }
    }

    /**
     * Unlike {@code scrollTo}, this also shows the end of a line that is higher than the list.
     */
    private static <T extends IndexedCell<?>> void showEnd(VirtualFlow<T> flow, int last) {
        T cell = flow.getVisibleCell(last);
        if (cell == null) {
            flow.scrollTo(last);
        } else {
            flow.scrollToBottom(cell);
        }
    }

    /**
     * Returns whether the line was already there, or as close as possible.
     */
    private boolean showAnchor(VirtualFlow<?> flow, boolean first) {
        IndexedCell<?> cell = flow.getVisibleCell(anchor);
        if (cell == null) {
            IndexedCell<?> last = flow.getLastVisibleCell();
            if (!first && last != null && last.getIndex() < anchor) {
                // The list stopped too early, because it estimates its end. That does not change by trying again.
                showEnd(flow, lines.getItems().size() - 1);
            } else {
                flow.scrollToTop(anchor);
            }
            return false;
        }
        // A line that does not wrap anymore can be too low to start as far above the edge as before.
        double difference = cell.getLayoutY() - Math.max(anchorTop, TOLERANCE - cell.getHeight());
        return Math.abs(difference) <= TOLERANCE || flow.scrollPixels(difference) == 0;
    }

    private boolean isAtEnd() {
        lines.layout();
        return isEndInView(flow());
    }

    private boolean isEndInView(VirtualFlow<?> flow) {
        if (flow == null || flow.getViewportLength() <= 0 || lines.getItems().isEmpty()) {
            return true;
        }
        IndexedCell<?> last = flow.getVisibleCell(lines.getItems().size() - 1);
        return last != null && last.getLayoutY() + last.getHeight() <= flow.getViewportLength() + TOLERANCE;
    }

    /**
     * Does not exist before the list is shown for the first time.
     */
    private VirtualFlow<?> flow() {
        return (VirtualFlow<?>) lines.lookup(".virtual-flow");
    }
}
