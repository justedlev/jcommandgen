package io.github.justedlev.spawnkeeper.ui;

import javafx.application.Platform;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/**
 * Starts JavaFX for tests that open windows.
 *
 * <p>Without a display, the tests are skipped. In CI they fail instead, so that nobody misses it.
 */
class JavaFxExtension implements ExecutionCondition, BeforeAllCallback {

    private static final Queue<Throwable> UNCAUGHT = new ConcurrentLinkedQueue<>();

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        ConditionEvaluationResult result = evaluate(System.getProperty("os.name"), System.getenv());
        if (result.isDisabled()) {
            // Maven only prints the number of skipped tests.
            System.out.println("Skipped " + context.getDisplayName() + ": " + result.getReason().orElseThrow());
        }
        return result;
    }

    static ConditionEvaluationResult evaluate(String system, Map<String, String> environment) {
        // JavaFX uses X11 on Linux, also on a Wayland desktop. Windows always has a display.
        if (!system.equals("Linux") || !environment.getOrDefault("DISPLAY", "").isBlank()) {
            return ConditionEvaluationResult.enabled("There is a display");
        }
        String reason = "There is no display (DISPLAY is not set). Use xvfb-run to run the interface tests without one.";
        // GitHub Actions and most other CI systems set this variable.
        if (environment.getOrDefault("CI", "").equals("true")) {
            throw new IllegalStateException(reason);
        }
        return ConditionEvaluationResult.disabled(reason);
    }

    /**
     * JavaFX can only be started once in a process, so all test classes share it.
     */
    @Override
    public void beforeAll(ExtensionContext context) {
        context.getRoot().getStore(ExtensionContext.Namespace.GLOBAL)
                .computeIfAbsent(Toolkit.class, key -> new Toolkit(), Toolkit.class);
    }

    /**
     * Returns the exceptions that nothing caught on the JavaFX thread since the last call.
     */
    static List<Throwable> takeUncaught() {
        List<Throwable> errors = List.copyOf(UNCAUGHT);
        UNCAUGHT.clear();
        return errors;
    }

    /**
     * JUnit closes it after the last test.
     */
    private static final class Toolkit implements AutoCloseable {

        private final Thread thread;

        private Toolkit() {
            CompletableFuture<Thread> started = new CompletableFuture<>();
            Platform.startup(() -> {
                Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> UNCAUGHT.add(error));
                started.complete(Thread.currentThread());
            });
            thread = started.orTimeout(TestWindow.TIMEOUT.toSeconds(), TimeUnit.SECONDS).join();
            // Otherwise JavaFX would end together with the first window.
            Platform.setImplicitExit(false);
        }

        /**
         * Without this, JavaFX leaves its copies of the fonts in the temporary folder.
         */
        @Override
        public void close() throws InterruptedException {
            Platform.exit();
            thread.join(TestWindow.TIMEOUT.toMillis());
        }
    }
}
