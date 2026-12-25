package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.server.ResourceUsage;
import io.github.justedlev.spawnkeeper.server.Server;
import io.github.justedlev.spawnkeeper.server.UsageMonitor;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

import java.time.Duration;
import java.util.Map;

/** The dashboard: cards with the players, uptime, port, and resource usage of the selected server. */
public class OverviewController {

    private static final String UNKNOWN = "\u2013";

    private final UsageMonitor usage;
    private final UsageTexts usageTexts;
    private String maxPlayers = "";

    @FXML private Label playersValue;
    @FXML private Label uptimeValue;
    @FXML private Label portValue;
    @FXML private Label cpuValue;
    @FXML private Label memoryValue;
    @FXML private Label downloadValue;
    @FXML private Label uploadValue;

    public OverviewController(UiContext context) {
        usage = new UsageMonitor(context.configuration().usageInterval());
        usageTexts = new UsageTexts(context.texts());
    }

    /** Uses the values of {@code server.properties}, or their defaults. */
    void showProperties(Map<String, String> properties) {
        maxPlayers = properties.getOrDefault("max-players", "20");
        portValue.setText(properties.getOrDefault("server-port", "25565"));
    }

    /** @param server the selected server, or null if there is none */
    void refresh(Server server) {
        usage.watch(server == null ? null : server.process());
        if (server == null) {
            return;
        }
        boolean active = server.process().state().isActive();
        playersValue.setText(active ? server.process().players().size() + " / " + maxPlayers : UNKNOWN);
        Duration uptime = server.process().uptime();
        uptimeValue.setText(active ? String.format("%d:%02d:%02d",
                uptime.toHours(), uptime.toMinutesPart(), uptime.toSecondsPart()) : UNKNOWN);
        ResourceUsage used = usage.latest();
        cpuValue.setText(usageTexts.cpu(used.cpu()));
        memoryValue.setText(usageTexts.memory(used.memory(), server.profile().maxRamMb()));
        downloadValue.setText(usageTexts.speed(used.computerDownload()));
        uploadValue.setText(usageTexts.speed(used.computerUpload()));
    }

    /** Stops the measurements. */
    void close() {
        usage.close();
    }

}
