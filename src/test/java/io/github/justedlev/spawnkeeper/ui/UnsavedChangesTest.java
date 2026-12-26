package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.ui.UnsavedChanges.Choice;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnsavedChangesTest {

    private final FakeForm rules = new FakeForm();
    private final FakeForm launch = new FakeForm();
    private final List<List<String>> questions = new ArrayList<>();
    private Choice answer;
    private final UnsavedChanges changes = new UnsavedChanges(
            names -> {
                questions.add(names);
                return answer;
            }, rules.form("rules"), launch.form("launch")
    );

    @Test
    void doesNotAskWithoutChanges() {
        assertTrue(leave(Choice.STAY));
        assertEquals(List.of(), questions);
    }

    @Test
    void asksOnceAndNamesOnlyChangedForms() {
        launch.changed = true;
        assertTrue(leave(Choice.DISCARD));
        rules.changed = true;
        assertTrue(leave(Choice.DISCARD));
        assertEquals(List.of(List.of("launch"), List.of("rules", "launch")), questions);
    }

    @Test
    void savesOnlyChangedForms() {
        launch.changed = true;
        assertTrue(leave(Choice.SAVE));
        assertEquals(0, rules.saves);
        assertEquals(1, launch.saves);
        assertFalse(launch.changed);
    }

    @Test
    void staysAtTheFirstFormThatCannotBeSaved() {
        rules.changed = true;
        rules.valid = false;
        launch.changed = true;
        assertFalse(leave(Choice.SAVE));
        assertTrue(rules.changed);
        assertEquals(0, launch.saves);
    }

    @Test
    void staysIfOnlyTheSecondFormCannotBeSaved() {
        rules.changed = true;
        launch.changed = true;
        launch.valid = false;
        assertFalse(leave(Choice.SAVE));
        assertFalse(rules.changed);
        assertTrue(launch.changed);
    }

    @Test
    void keepsChangesWhenStayingOrDiscarding() {
        rules.changed = true;
        assertFalse(leave(Choice.STAY));
        assertTrue(leave(Choice.DISCARD));
        assertEquals(0, rules.saves);
        // The action can still be canceled, so the form discards them when it is loaded again.
        assertTrue(rules.changed);
    }

    private boolean leave(Choice choice) {
        answer = choice;
        return changes.canLeave();
    }

    private static final class FakeForm {

        private boolean changed;
        private boolean valid = true;
        private int saves;

        private UnsavedChanges.Form form(String name) {
            return new UnsavedChanges.Form(
                    name, () -> changed, () -> {
                saves++;
                changed = !valid;
            }
            );
        }
    }
}
