package io.github.justedlev.spawnkeeper.ui;

import javafx.application.Platform;

import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/**
 * Runs slow work outside the JavaFX thread and reports the result back on it.
 */
public final class Background {

    private final ExecutorService executor = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "background");
        thread.setDaemon(true);
        return thread;
    });

    private final Executor interfaceThread;

    public Background() {
        this(Platform::runLater);
    }

    /**
     * @param interfaceThread runs the actions that receive the results
     */
    Background(Executor interfaceThread) {
        this.interfaceThread = interfaceThread;
    }

    public <T> Future<?> run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        return executor.submit(() -> {
            try {
                T result = work.call();
                interfaceThread.execute(() -> onSuccess.accept(result));
            } catch (Throwable e) {
                // Without errors such as OutOfMemoryError, the interface would wait for a result forever.
                interfaceThread.execute(() -> onError.accept(e));
            }
        });
    }
}
