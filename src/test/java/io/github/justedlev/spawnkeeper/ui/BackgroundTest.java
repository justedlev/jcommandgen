package io.github.justedlev.spawnkeeper.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class BackgroundTest {

    /**
     * Stands in for the JavaFX thread, which the tests do not start.
     */
    private final BlockingQueue<Runnable> interfaceThread = new LinkedBlockingQueue<>();
    private final Background background = new Background(interfaceThread::add);

    @Test
    void returnsResult() throws InterruptedException {
        assertEquals("done", outcome(() -> "done"));
    }

    @Test
    void reportsEveryFailure() throws InterruptedException {
        for (Throwable failure : new Throwable[]{
                new IOException(), new IllegalStateException(), new OutOfMemoryError(), new NoClassDefFoundError()}) {
            assertSame(
                    failure, outcome(() -> {
                        if (failure instanceof Error error) {
                            throw error;
                        }
                        throw (Exception) failure;
                    })
            );
        }
    }

    private Object outcome(Callable<Object> work) throws InterruptedException {
        Object[] outcome = new Object[1];
        background.run(work, result -> outcome[0] = result, error -> outcome[0] = error);
        Runnable report = interfaceThread.poll(10, TimeUnit.SECONDS);
        assertNotNull(report, "Nothing was reported");
        report.run();
        return outcome[0];
    }
}
