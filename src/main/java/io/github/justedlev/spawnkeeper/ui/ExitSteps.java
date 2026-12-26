package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.server.ServerManager;
import lombok.RequiredArgsConstructor;

/**
 * Ends the application after the servers have stopped and backup work is finished, if the user agrees to that.
 */
@RequiredArgsConstructor
final class ExitSteps {

    private final ServerManager manager;
    private final Dialogs dialogs;
    private final Texts texts;
    private final Runnable end;
    private boolean accepted;

    /**
     * Whether the user has agreed, so that the application ends as soon as possible.
     */
    boolean isAccepted() {
        return accepted;
    }

    /**
     * Ends the application if nothing has to be finished, and asks otherwise. If the user has already agreed, offers to
     * stop waiting instead.
     *
     * @return whether the user has just agreed, so that {@link #proceed} has to be called regularly from now on
     */
    boolean request() {
        boolean active = manager.hasActiveServers();
        if (!manager.hasUnfinishedWork()) {
            end.run();
        } else if (!accepted) {
            if (dialogs.confirm(
                    texts.get(active ? "exit.confirm" : "exit.backup.confirm"),
                    texts.get(active ? "exit.stop" : "exit.backup.finish")
            )) {
                accepted = true;
                return true;
            }
        } else if (!active) {
            dialogs.info(texts.get("exit.backup.waiting"));
        } else if (dialogs.confirm(
                texts.get("exit.waiting"), texts.get("exit.force"),
                texts.get("exit.keep-waiting")
        )) {
            manager.killAll();
        }
        return false;
    }

    /**
     * Stops the servers that are not being backed up. Returns true once everything is finished and the end begins.
     */
    boolean proceed() {
        if (manager.hasUnfinishedWork()) {
            manager.stopIdle();
        } else if (!dialogs.isShowingError()) {
            end.run();
            return true;
        }
        return false;
    }
}
