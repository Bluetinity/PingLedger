package dev.pingledger.map;

import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.WebApp;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.Properties;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class Companion extends JavaPlugin implements Listener {
    private final Consumer<BlueMapAPI> enable = api -> start(api.getWebApp());
    private final Consumer<BlueMapAPI> disable = api -> stop();
    private ScheduledThreadPoolExecutor worker;
    private ScheduledFuture<?> job;
    private volatile long generation;
    private Path core;
    private int serverPort;
    // Accessed only by the single exporter thread.
    private PublicFiles output;
    private boolean statusFailed;
    private boolean writeFailed;

    @Override public void onEnable() {
        var plugins = getServer().getPluginManager();
        var ledger = plugins.getPlugin("PingLedger");
        var blueMap = plugins.getPlugin("BlueMap");
        if (ledger == null || !ledger.isEnabled() || !ledger.getPluginMeta().getVersion().equals("0.1.0")
                || blueMap == null || !blueMap.isEnabled() || !blueMap.getPluginMeta().getVersion().equals("5.31")) {
            getLogger().severe("Requires enabled PingLedger 0.1.0 and BlueMap 5.31.");
            plugins.disablePlugin(this);
            return;
        }
        core = ledger.getDataFolder().toPath();
        serverPort = getServer().getPort();
        worker = new ScheduledThreadPoolExecutor(1, Thread.ofPlatform()
                .name("PingLedger-BlueMap").daemon().factory());
        worker.setRemoveOnCancelPolicy(true);
        plugins.registerEvents(this, this);
        BlueMapAPI.onDisable(disable);
        BlueMapAPI.onEnable(enable);
    }

    @EventHandler public void dependencyStopped(PluginDisableEvent event) {
        String name = event.getPlugin().getName();
        if (name.equals("BlueMap") || name.equals("PingLedger")) {
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private synchronized void start(WebApp web) {
        if (worker.isShutdown()) return;
        stop();
        long token = generation;
        worker.execute(() -> {
            if (token != generation) return;
            try {
                install(web, token);
            } catch (Exception | LinkageError e) {
                getLogger().severe("Panel setup failed. Check panel.properties, BlueMap web root, "
                        + "directory ownership and permissions (" + e.getClass().getSimpleName() + ").");
            }
        });
    }

    private static int number(Properties p, String key, int min, int max) {
        int value = Integer.parseInt(p.getProperty(key));
        if (value < min || value > max) throw new IllegalArgumentException(key);
        return value;
    }

    private String resource(String name) throws IOException {
        try (var stream = getResource(name)) {
            if (stream == null) throw new IOException(name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void install(WebApp web, long token) throws IOException {
        Path config = getDataFolder().toPath().resolve("panel.properties");
        Files.createDirectories(config.getParent());
        if (!Files.exists(config)) Files.writeString(config, resource("panel.properties"), StandardOpenOption.CREATE_NEW);
        var p = new Properties();
        try (var reader = Files.newBufferedReader(config)) { p.load(reader); }
        String host = p.getProperty("status-host");
        if (!InetAddress.ofLiteral(host).isLoopbackAddress()) throw new IllegalArgumentException();
        int port = number(p, "status-port", 0, 65535);
        int seconds = number(p, "refresh-seconds", 5, 60);
        int width = number(p, "width", 200, 600);
        String position = p.getProperty("position");
        if (!position.matches("(top|bottom)-(left|right)")) throw new IllegalArgumentException();
        String dir = PublicFiles.component(p.getProperty("directory"));
        Path source = PublicFiles.privatePath(core, p.getProperty("private-file"));
        output = new PublicFiles(web.getWebRoot(), dir, source);
        clear();
        String base = dir + "/pingledger-online.";
        output.asset("css", resource("pingledger-online.css")
                .replace("bottom: 10px", position.split("-")[0] + ": 10px")
                .replace("    left: 10px", "    " + position.split("-")[1] + ": 10px")
                .replace("width: 270px", "width: " + width + "px"));
        output.asset("js", resource("pingledger-online.js")
                .replace("@STATUS@", base + "json").replace("@SECONDS@", Integer.toString(seconds)));
        if (token != generation) return;
        web.registerStyle(base + "css");
        web.registerScript(base + "js");
        synchronized (this) {
            if (token == generation) job = worker.scheduleWithFixedDelay(
                    () -> refresh(host, port == 0 ? serverPort : port, source, token),
                    0, seconds, TimeUnit.SECONDS);
        }
    }

    private static long now() { return Instant.now().getEpochSecond(); }

    private void refresh(String host, int port, Path source, long token) {
        Snapshot snapshot;
        try {
            snapshot = Snapshot.merge(Status.query(host, port, 2000), source, now());
        } catch (IOException | RuntimeException e) {
            snapshot = Snapshot.unavailable(now());
        }
        if (generation != token) return;
        try {
            output.publish("json", snapshot.json());
            writeFailed = false;
            if (!snapshot.available() && !statusFailed) {
                getLogger().warning("Server-list status unavailable. Check loopback status settings.");
            }
            statusFailed = !snapshot.available();
        } catch (IOException | RuntimeException e) {
            if (!writeFailed) getLogger().warning("Cannot publish panel status. Check web root permissions.");
            writeFailed = true;
        }
    }

    private void clear() throws IOException {
        output.publish("json", Snapshot.unavailable(now()).json());
    }

    private synchronized void stop() {
        generation++;
        if (job != null) job.cancel(true);
        if (!worker.isShutdown()) worker.execute(() -> {
            if (output == null) return;
            try { clear(); }
            catch (IOException e) { getLogger().warning("Could not clear panel status."); }
            output = null;
        });
    }

    @Override public void onDisable() {
        if (worker == null) return;
        BlueMapAPI.unregisterListener(enable);
        BlueMapAPI.unregisterListener(disable);
        stop();
        worker.shutdown();
    }
}
