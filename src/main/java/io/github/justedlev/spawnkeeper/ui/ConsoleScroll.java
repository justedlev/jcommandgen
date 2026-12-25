package io.github.justedlev.spawnkeeper.ui;

import javafx.event.Event;
import javafx.event.EventDispatcher;
import javafx.scene.control.IndexedCell;
import javafx.scene.control.ListView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;

/**
 * Keeps the end of the console in view until the user scrolls away from it. Then, new lines do not move the text.
 *
 * <p>The list alone does neither if its lines have different heights: it only estimates the heights of the lines that
 * it has not shown, and moves the text when a later layout corrects them. Therefore, the position is checked after the
 * layouts that follow a change, before the window is drawn.
 */
final class ConsoleScroll {

    /** One attempt can miss, because it shows lines with heights that were not known before. */
    private static final int ATTEMPTS = 10;
    /** The corrections come with the next layouts. Later, the position only changes if somebody scrolls. */
    private static final int SETTLING_PULSES = 5;
    private static final double TOLERANCE = 1;

    private final ListView<String> lines;
    private final Runnable afterLayout = this::restorePosition;
    /** For how many more pulses the position is restored. */
    private int settling;
    private boolean following = true;
    /** The first line in view, if it must stay where it is, or -1. */
    private int anchor = -1;
    private double anchorTop;
    /** The list applies some input only with its next layout, so the effect is read when it is needed. */
    private boolean moved;
    /** Whether the last input went as far down as possible. The list can still miss the end, which it estimates. */
    private boolean movedToEnd;
    /** Holding the mouse button on the scroll bar scrolls without further events. */
    private boolean pressed;

    ConsoleScroll(ListView<String> lines) {
        this.lines = lines;
        EventDispatcher dispatcher = lines.getEventDispatcher();
        lines.setEventDispatcher((event, tail) -> {
            Event result = dispatcher.dispatchEvent(event, tail);
            afterInput(event);
            return result;
        });
        lines.widthProperty().addListener(observable -> settling = SETTLING_PULSES);
        lines.heightProperty().addListener(observable -> settling = SETTLING_PULSES);
        lines.sceneProperty().addListener((observable, previous, scene) -> {
            if (previous != null) {
                previous.removePostLayoutPulseListener(afterLayout);
            }
            if (scene != null) {
                scene.addPostLayoutPulseListener(afterLayout);
            }
        });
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
        moved = true;
        movedToEnd = flow != null && flow.getPosition() >= 1;
        anchor = -1;
        if (wheel) {
            // Unlike other input, the wheel has already moved the lines, by the exact distance.
            keepFirstLine(flow);
            settling = SETTLING_PULSES;
        }
    }

    /** Call it before changing the lines or their heights. */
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

    /** Call it after removing the oldest lines. */
    void removedOldest(int count) {
        anchor = Math.max(-1, anchor - count);
    }

    /** Shows the newest line and follows new ones from now on. */
    void toEnd() {
        moved = false;
        following = true;
        settling = SETTLING_PULSES;
    }

    private void readPosition() {
        following = moved && movedToEnd || isAtEnd();
        moved = false;
    }

    private void keepFirstLine(VirtualFlow<?> flow) {
        IndexedCell<?> first = flow == null ? null : flow.getFirstVisibleCell();
        if (first != null) {
            anchor = first.getIndex();
            anchorTop = first.getLayoutY();
        }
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
            for (int i = 0; i < ATTEMPTS && anchor >= 0 && !showAnchor(flow()); i++) {
                lines.layout();
            }
        }
        settling--;
        if (settling == 0) {
            anchor = -1;
        }
    }

    /** Unlike {@code scrollTo}, this also shows the end of a line that is higher than the list. */
    private static <T extends IndexedCell<?>> void showEnd(VirtualFlow<T> flow, int last) {
        T cell = flow.getVisibleCell(last);
        if (cell == null) {
            flow.scrollTo(last);
        } else {
            flow.scrollToBottom(cell);
        }
    }

    /** Returns whether the line was already there, or as close as possible. */
    private boolean showAnchor(VirtualFlow<?> flow) {
        IndexedCell<?> cell = flow.getVisibleCell(anchor);
        if (cell == null) {
            flow.scrollToTop(anchor);
            return false;
        }
        // A line that does not wrap anymore can be too low to start as far above the edge as before.
        double difference = cell.getLayoutY() - Math.max(anchorTop, TOLERANCE - cell.getHeight());
        return Math.abs(difference) <= TOLERANCE || flow.scrollPixels(difference) == 0;
    }

    private boolean isAtEnd() {
        VirtualFlow<?> flow = flow();
        if (flow == null || flow.getViewportLength() <= 0 || lines.getItems().isEmpty()) {
            return true;
        }
        lines.layout();
        IndexedCell<?> last = flow.getVisibleCell(lines.getItems().size() - 1);
        return last != null && last.getLayoutY() + last.getHeight() <= flow.getViewportLength() + TOLERANCE;
    }

    /** Does not exist before the list is shown for the first time. */
    private VirtualFlow<?> flow() {
        return (VirtualFlow<?>) lines.lookup(".virtual-flow");
    }

}
