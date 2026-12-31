package dev.pingledger;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Paper adapter: reads game state on the server thread, writes files on its own worker. */
public final class PingLedgerPlugin extends JavaPlugin implements Listener {
    private Path output;
    private ThreadPoolExecutor writer;
    private boolean refreshQueued;
    // Only accessed by the single writer thread.
    private boolean writeFailed;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        int seconds;
        try {
            if (!getConfig().isInt("update-interval-seconds") || !getConfig().isString("output-file")) {
                throw new IllegalArgumentException("Expected an integer interval and a string output path");
            }
            seconds = getConfig().getInt("update-interval-seconds", 30);
            if (seconds < 5 || seconds > 3600) {
                throw new IllegalArgumentException("update-interval-seconds must be between 5 and 3600");
            }
            output = resolveOutput(getConfig().getString("output-file", "pings.json"));
        } catch (IllegalArgumentException ex) {
            getLogger().severe("Invalid configuration: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        // One active write and at most one queued write. Slow storage never creates a backlog.
        writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1), runnable -> {
                    var thread = new Thread(runnable, "PingLedger-writer");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.DiscardOldestPolicy());
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::capture, 1L, seconds * 20L);
    }

    private Path resolveOutput(String configured) {
        if (configured == null || configured.isBlank()) {
            throw new IllegalArgumentException("output-file must be a non-empty JSON path");
        }
        Path base = getDataFolder().toPath().toAbsolutePath().normalize();
        Path path = Path.of(configured);
        Path resolved = path.isAbsolute() ? path.normalize() : base.resolve(path).normalize();
        if (!path.isAbsolute() && !resolved.startsWith(base)) {
            throw new IllegalArgumentException("relative output-file must stay in the plugin data folder");
        }
        if (resolved.getFileName() == null || !resolved.getFileName().toString()
                .toLowerCase(Locale.ROOT).endsWith(".json")) {
            throw new IllegalArgumentException("output-file must end in .json");
        }
        return resolved;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) { requestRefresh(); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) { requestRefresh(); }

    private void requestRefresh() {
        if (refreshQueued) return;
        refreshQueued = true;
        // By the next tick the online player collection reflects the join/quit.
        getServer().getScheduler().runTask(this, () -> {
            refreshQueued = false;
            capture();
        });
    }

    private void capture() {
        Map<String, Integer> pings = new HashMap<>();
        for (var player : getServer().getOnlinePlayers()) {
            pings.put(player.getName(), player.getPing());
        }
        enqueue(new PingSnapshot(Instant.now().getEpochSecond(), pings));
    }

    private void enqueue(PingSnapshot snapshot) {
        if (writer == null || writer.isShutdown()) return;
        writer.execute(() -> {
            try {
                SnapshotFile.write(output, snapshot);
                writeFailed = false;
            } catch (IOException | SecurityException ex) {
                // Warn only once per consecutive failure; successful snapshots are silent.
                if (!writeFailed) {
                    getLogger().warning("Cannot write latency snapshot: " + ex.getMessage());
                    writeFailed = true;
                }
            }
        });
    }

    @Override
    public void onDisable() {
        getServer().getScheduler().cancelTasks(this);
        if (writer == null) return;
        // Replace the last online snapshot with an empty one on normal shutdown.
        enqueue(new PingSnapshot(Instant.now().getEpochSecond(), Map.of()));
        writer.shutdown();
        try {
            if (!writer.awaitTermination(1, TimeUnit.SECONDS)) writer.shutdownNow();
        } catch (InterruptedException ex) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
