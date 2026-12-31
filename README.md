# PingLedger

A small Paper plugin that exports online player names and estimated latency in milliseconds to a local JSON snapshot. It uses Paper's public `Player#getPing()` API, not console commands, log scraping, RCON, an HTTP server, or another plugin.

## Compatibility

- Target: Paper **26.3**, API build 278, Java 25.
- Standard Paper scheduling, not Folia. Other versions and Folia are not tested.

## Usage

1. Build with JDK 25 and the included Gradle wrapper (`./gradlew clean build`).
2. Copy `build/libs/PingLedger-0.1.0.jar` into the server's `plugins/` directory and start/restart Paper.
3. Edit `plugins/PingLedger/config.yml` if needed and restart normally. Default settings write `plugins/PingLedger/pings.json` every 30 seconds; join and quit trigger an additional snapshot on the next tick.

Example output:

```json
{
  "timestamp": 1798670000,
  "pings": {
    "ExamplePlayer": 42,
    "AnotherPlayer": 123
  }
}
```

`timestamp` is Unix epoch seconds for the captured snapshot. Consumers should reject old snapshots (e.g. over 150 seconds old at the default interval), tolerate missing files, and match names against their current online roster. Empty snapshots have an empty `pings` object. The last file may become stale while a server is paused, stopped, or experiencing a storage failure. On a normal shutdown the plugin attempts to replace it with an empty snapshot.

The ping is Minecraft/Paper's estimated application-layer latency, **not** a separately measured network RTT. It may differ from measurements reported by other plugins.

## Privacy and design

- Output stays in the plugin's data directory by default. No new port, network requests, telemetry, commands or permissions.
- Only valid Minecraft usernames and nonnegative ping values are stored; no coordinates, worlds, UUIDs, addresses, inventory, or history.
- The snapshot covers the Paper online-player collection, which can include vanished players. Do not serve the file publicly if names are sensitive; filter against your intended public roster first.
- File I/O is off-thread. Bukkit state is collected on the main server thread; writes use a bounded, single-worker queue and a same-directory temporary file, with an atomic replacement where supported. Successful periodic exports are silent. Failures are reported once per consecutive failure episode.
- No BlueMap dependency: any local consumer can read the JSON. For map integration, keep a separate authoritative status query for zero-player/paused/offline conditions and merge only fresh pings for current names.

## Tests

`./gradlew check` runs a dependency-free smoke test for name and latency validation, snapshot immutability, deterministic JSON and file replacement/cleanup. It does not start a Minecraft server. For server acceptance testing, verify join, quit, empty-server pause, restart, output permissions and lack of recurring console entries.
