package io.github.justedlev.spawnkeeper.ui;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Decides whether forms with unsaved changes can be left.
 */
final class UnsavedChanges {

    enum Choice {SAVE, DISCARD, STAY}

    /**
     * A form that can have unsaved changes.
     *
     * @param changed whether there are changes to save
     * @param save    saves the changes, or explains the problem to the user and keeps them
     */
    record Form(String name, BooleanSupplier changed, Runnable save) {
    }

    private final Function<List<String>, Choice> question;
    private final List<Form> forms;

    /**
     * @param question asks the user, and receives the names of the changed forms
     */
    UnsavedChanges(Function<List<String>, Choice> question, Form... forms) {
        this.question = question;
        this.forms = List.of(forms);
    }

    /**
     * Asks what to do if there are changes, and returns whether the forms can be left. Discarded changes stay in the
     * forms until these are loaded again, so nothing is lost if the user then cancels the action.
     */
    boolean canLeave() {
        List<String> changed = forms.stream().filter(form -> form.changed().getAsBoolean()).map(Form::name).toList();
        if (changed.isEmpty()) {
            return true;
        }
        return switch (question.apply(changed)) {
            case SAVE -> save();
            case DISCARD -> true;
            case STAY -> false;
        };
    }

    /**
     * Stops at the first form that could not be saved, so the user sees its problem.
     */
    private boolean save() {
        for (Form form : forms) {
            if (form.changed().getAsBoolean()) {
                form.save().run();
                if (form.changed().getAsBoolean()) {
                    return false;
                }
            }
        }
        return true;
    }
}
