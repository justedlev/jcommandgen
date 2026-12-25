package io.github.justedlev.spawnkeeper.server;

import io.github.justedlev.spawnkeeper.Configuration;
import io.github.justedlev.spawnkeeper.UserException;
import io.github.justedlev.spawnkeeper.files.AppLog;
import io.github.justedlev.spawnkeeper.files.Eula;
import io.github.justedlev.spawnkeeper.model.ServerProfile;
import io.github.justedlev.spawnkeeper.mods.local.ServerSoftware;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

/** Runs a server and tracks its state from the process and its log. All methods are thread-safe. */
public final class ServerProcess {

    private final Configuration configuration;
    private final ConsoleLog log;
    private final TreeSet<String> players = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private ServerState state = ServerState.STOPPED;
    private ServerProfile profile;
    private Process process;
    private Instant startedAt;
    private ServerAddress address;
    private boolean restartRequested;
    private boolean reserved;
    private boolean saved;
    private boolean savesOnRequest = true;
    private boolean unsupportedJava;
    /** Without a stable time in between. */
    private int restartsInRow;
    private int crashes;
    private int automaticRestarts;

    ServerProcess(Configuration configuration) {
        this.configuration = configuration;
        log = new ConsoleLog(configuration.consoleLines());
    }

    public ConsoleLog log() {
        return log;
    }

    public synchronized ServerState state() {
        return state;
    }

    public synchronized List<String> players() {
        return List.copyOf(players);
    }

    /** The address the server was started with, or empty if it is not active. The file may have changed since. */
    public synchronized Optional<ServerAddress> address() {
        return state.isActive() ? Optional.of(address) : Optional.empty();
    }

    public synchronized Duration uptime() {
        return state.isActive() ? Duration.between(startedAt, Instant.now()) : Duration.ZERO;
    }

    /** When the server was last started, also if it has stopped since. Empty if this application has not started it. */
    public synchronized Optional<Instant> lastStart() {
        return Optional.ofNullable(startedAt);
    }

    /** How often the server has crashed since this application was started. */
    public synchronized int crashes() {
        return crashes;
    }

    /** How often the server was restarted after a crash since this application was started. */
    public synchronized int automaticRestarts() {
        return automaticRestarts;
    }

    /** The running process of the server, or empty if the server is not active. */
    synchronized Optional<ProcessHandle> handle() {
        return state.isActive() ? Optional.of(process.toHandle()) : Optional.empty();
    }

    /** Whether the last launch failed because the server needs a newer Java version. */
    public synchronized boolean needsNewerJava() {
        return unsupportedJava;
    }

    public synchronized void start(ServerProfile newProfile) throws UserException, IOException {
        if (state.isActive()) {
            throw new UserException("error.server.running");
        }
        if (reserved) {
            throw new UserException("error.server.busy");
        }
        restartsInRow = 0;
        launch(newProfile);
    }

    public synchronized void stop() {
        restartRequested = false;
        requestStop();
    }

    /** Whether the server's files are being backed up, restored, or deleted. */
    public synchronized boolean isReserved() {
        return reserved;
    }

    /** Reserves the server's files. Until {@link #release()}, no server process is launched. */
    synchronized void reserve(boolean onlyStopped) throws UserException {
        if (reserved) {
            throw new UserException("error.server.busy");
        }
        if (onlyStopped && state.isActive()) {
            throw new UserException("error.backup.running");
        }
        reserved = true;
    }

    /** Reserves the world files of a running server. Returns false if it is not running or already reserved. */
    synchronized boolean reserveRunning() {
        if (reserved || state != ServerState.RUNNING) {
            return false;
        }
        reserved = true;
        return true;
    }

    /** Ends the reservation and performs a restart that was waiting for it. */
    synchronized void release() {
        reserved = false;
        restartIfRequested();
    }

    /** Stops the server and starts it again with the given profile. */
    public synchronized void restart(ServerProfile newProfile) {
        if (state.isActive()) {
            profile = newProfile;
            restartRequested = true;
            requestStop();
        }
    }

    public synchronized void kill() {
        if (state.isActive()) {
            restartRequested = false;
            state = ServerState.STOPPING;
            process.destroyForcibly();
        }
    }

    public synchronized void send(String command) {
        String line = command.replaceAll("[\\r\\n]+", " ").trim();
        if (state.isActive() && !line.isEmpty()) {
            log.add("> " + line);
            write(line);
        }
    }

    /**
     * Whether {@link #save} can work with the server that was last started. Its file may have changed since, but that
     * does not change the running server.
     */
    synchronized boolean savesOnRequest() {
        return savesOnRequest;
    }

    /** Asks the server to write the world to disk and waits until it confirms. */
    public synchronized boolean save(Duration timeout) throws InterruptedException {
        saved = false;
        send("save-all flush");
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!saved && state.isActive()) {
            long remaining = (deadline - System.nanoTime()) / 1_000_000;
            if (remaining <= 0) {
                break;
            }
            wait(remaining);
        }
        return saved;
    }

    private void requestStop() {
        if (state == ServerState.STARTING || state == ServerState.RUNNING) {
            state = ServerState.STOPPING;
            log.add("> stop");
            write("stop");
        }
    }

    private void write(String line) {
        try {
            OutputStream input = process.getOutputStream();
            input.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            input.flush();
        } catch (IOException e) {
            // The process is exiting; its end is reported by the reader thread.
            log.add("[Spawnkeeper] " + e.getMessage());
        }
    }

    private void launch(ServerProfile newProfile) throws UserException, IOException {
        newProfile.validate();
        if (!Files.isRegularFile(newProfile.jarPath())) {
            throw new UserException("error.jar.missing", newProfile.jarPath());
        }
        ServerAddress newAddress = ServerAddress.of(newProfile.directoryPath());
        if (!Eula.isAccepted(newProfile.directoryPath())) {
            throw new UserException("error.eula");
        }
        List<String> command = LaunchCommand.of(newProfile);
        boolean canSave = ServerSoftware.detect(newProfile).savesOnRequest();
        Process started = new ProcessBuilder(command)
                .directory(newProfile.directoryPath().toFile())
                .redirectErrorStream(true)
                .start();
        profile = newProfile;
        process = started;
        address = newAddress;
        savesOnRequest = canSave;
        startedAt = Instant.now();
        restartRequested = false;
        unsupportedJava = false;
        players.clear();
        state = ServerState.STARTING;
        log.add("[Spawnkeeper] " + String.join(" ", command));
        Thread reader = new Thread(() -> read(started), "server-output-" + newProfile.name());
        reader.setDaemon(true);
        reader.start();
    }

    private void read(Process source) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(source.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                handle(LogEvents.clean(line));
            }
        } catch (IOException e) {
            log.add("[Spawnkeeper] " + e.getMessage());
        }
        try {
            exited(source.waitFor());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void handle(String line) {
        log.add(line);
        if (state == ServerState.STARTING && LogEvents.isReady(line)) {
            state = ServerState.RUNNING;
        }
        if (LogEvents.needsNewerJava(line)) {
            unsupportedJava = true;
        }
        if (LogEvents.isSaved(line)) {
            saved = true;
            notifyAll();
        }
        LogEvents.playerChange(line).ifPresent(change -> {
            if (change.joined()) {
                players.add(change.name());
            } else {
                players.remove(change.name());
            }
        });
    }

    private synchronized void exited(int code) {
        boolean crashed = state != ServerState.STOPPING && code != 0;
        crashes += crashed ? 1 : 0;
        boolean stable = uptime().compareTo(configuration.stableUptime()) > 0;
        state = crashed ? ServerState.CRASHED : ServerState.STOPPED;
        players.clear();
        log.add("[Spawnkeeper] Exit code: " + code);
        notifyAll();

        if (crashed && profile.autoRestart() && !unsupportedJava) {
            restartsInRow = stable ? 1 : restartsInRow + 1;
            restartRequested = restartsInRow <= configuration.automaticRestarts();
        }
        restartIfRequested();
    }

    private void restartIfRequested() {
        if (restartRequested && !reserved && !state.isActive()) {
            restartRequested = false;
            // Only a running server can be restarted by the user, and that is not a crash.
            boolean automatic = state == ServerState.CRASHED;
            try {
                launch(profile);
                automaticRestarts += automatic ? 1 : 0;
            } catch (UserException | IOException e) {
                AppLog.error(e);
                state = ServerState.CRASHED;
                log.add("[Spawnkeeper] Restart failed: " + e.getMessage());
            }
        }
    }

}
