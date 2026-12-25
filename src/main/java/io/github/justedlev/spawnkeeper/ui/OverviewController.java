package io.github.justedlev.spawnkeeper.ui;

import io.github.justedlev.spawnkeeper.server.ResourceUsage;
import io.github.justedlev.spawnkeeper.server.Server;
import io.github.justedlev.spawnkeeper.server.UsageHistory;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalLong;

/** The dashboard: cards and charts with the players and resource usage of the selected server. */
public class OverviewController {

    private static final String UNKNOWN = "\u2013";
    private static final double MB = 1024 * 1024;

    private final Texts texts;
    private final UsageTexts usageTexts;
    private final long interval;
    private String maxPlayers = "";
    /** The server in the charts, or null if they are not up to date. */
    private Server charted;
    private long chartedAt;

    @FXML private Label playersValue;
    @FXML private Label uptimeValue;
    @FXML private Label portValue;
    @FXML private Label cpuValue;
    @FXML private Label memoryValue;
    @FXML private Label downloadValue;
    @FXML private Label uploadValue;
    @FXML private Label highestCpu;
    @FXML private Label highestMemory;
    @FXML private UsageChart playersChart;
    @FXML private UsageChart cpuChart;
    @FXML private UsageChart memoryChart;
    @FXML private UsageChart networkChart;

    public OverviewController(UiContext context) {
        texts = context.texts();
        usageTexts = new UsageTexts(texts);
        interval = context.configuration().usageInterval().toNanos();
    }

    @FXML
    void initialize() {
        playersChart.configure(texts, OverviewController::whole, OverviewController::whole, ChartLines::roundUp, 4,
                new UsageChart.Series("", point -> point.players().isEmpty() ? OptionalDouble.empty()
                        : OptionalDouble.of(point.players().getAsInt())));
        cpuChart.configure(texts, share -> usageTexts.cpu(OptionalDouble.of(share)), share -> whole(share * 100) + "%",
                ChartLines::roundUp, 0.1, new UsageChart.Series("", point -> point.usage().cpu()));
        memoryChart.configure(texts, this::megabytes, this::megabytes, ChartLines::roundUpBytes, 64 * MB,
                new UsageChart.Series("", point -> point.usage().memory().isEmpty() ? OptionalDouble.empty()
                        : OptionalDouble.of(point.usage().memory().getAsLong())));
        networkChart.configure(texts, this::speed, this::speed, ChartLines::roundUpBytes, 16 * 1024,
                new UsageChart.Series("\u2193 ", point -> point.usage().computerDownload()),
                new UsageChart.Series("\u2191 ", point -> point.usage().computerUpload()));
    }

    /** Uses the values of {@code server.properties}, or their defaults. */
    void showProperties(Map<String, String> properties) {
        maxPlayers = properties.getOrDefault("max-players", "20");
        portValue.setText(properties.getOrDefault("server-port", "25565"));
    }

    /**
     * @param server  the selected server, or null if there is none
     * @param visible whether the dashboard is shown, because drawing hidden charts would be wasted work
     */
    void refresh(Server server, boolean visible) {
        if (server == null || !visible) {
            charted = null;
        }
        if (server == null) {
            return;
        }
        boolean active = server.process().state().isActive();
        playersValue.setText(active ? server.process().players().size() + " / " + maxPlayers : UNKNOWN);
        Duration uptime = server.process().uptime();
        uptimeValue.setText(active ? String.format("%d:%02d:%02d",
                uptime.toHours(), uptime.toMinutesPart(), uptime.toSecondsPart()) : UNKNOWN);
        ResourceUsage used = active ? server.usage().latest() : ResourceUsage.UNKNOWN;
        cpuValue.setText(usageTexts.cpu(used.cpu()));
        memoryValue.setText(usageTexts.memory(used.memory(), server.profile().maxRamMb()));
        downloadValue.setText(usageTexts.speed(used.computerDownload()));
        uploadValue.setText(usageTexts.speed(used.computerUpload()));
        long now = System.nanoTime();
        if (visible && (server != charted || now - chartedAt >= interval)) {
            charted = server;
            chartedAt = now;
            showCharts(server, now);
        }
    }

    private void showCharts(Server server, long now) {
        UsageHistory history = server.usage();
        List<UsageHistory.Point> points = history.points();
        playersChart.show(points, now, OptionalDouble.empty());
        cpuChart.show(points, now, OptionalDouble.empty());
        memoryChart.show(points, now, OptionalDouble.of(server.profile().maxRamMb() * MB));
        networkChart.show(points, now, OptionalDouble.empty());
        highestCpu.setText(texts.get("chart.highest", usageTexts.cpu(history.highestCpu())));
        OptionalLong memory = history.highestMemory();
        highestMemory.setText(texts.get("chart.highest",
                memory.isEmpty() ? UNKNOWN : megabytes(memory.getAsLong())));
    }

    private String megabytes(double bytes) {
        return texts.get("unit.mb", whole(bytes / MB));
    }

    private String speed(double bytesPerSecond) {
        return usageTexts.speed(OptionalDouble.of(bytesPerSecond));
    }

    private static String whole(double value) {
        return String.valueOf(Math.round(value));
    }

}
