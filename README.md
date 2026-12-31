# PingLedger

[![Build](https://github.com/Bluetinity/PingLedger/actions/workflows/build.yml/badge.svg)](https://github.com/Bluetinity/PingLedger/actions/workflows/build.yml)
[Latest release](https://github.com/Bluetinity/PingLedger/releases/latest) · [Report an issue](https://github.com/Bluetinity/PingLedger/issues) · [MIT license](LICENSE)

PingLedger writes each online player's estimated ping in milliseconds to a local JSON file. Use it to feed a status page or monitoring script without opening a network port. Each snapshot replaces the previous one.

Tested on **Paper 26.3 build 278 with Java 25**. Other builds and Folia are untested.

## Install

1. Download the plugin JAR from [GitHub Releases](https://github.com/Bluetinity/PingLedger/releases/latest).
2. Place it in the server's `plugins/` directory and restart Paper.
3. Check `plugins/PingLedger/pings.json`. An empty server produces an empty `pings` object.

## Configuration

Paper creates `plugins/PingLedger/config.yml` on first start. Restart after editing.

```yaml
update-interval-seconds: 30
output-file: pings.json
```

The interval accepts whole seconds from 5 to 3600 and follows server ticks. Joins and quits trigger an additional snapshot on the next tick. Relative paths stay under the plugin directory. An absolute path can point elsewhere. Use a dedicated JSON file outside the web root because PingLedger replaces it on every write.

## Read the snapshot

```json
{
  "timestamp": 1798670000,
  "pings": {
    "AnotherPlayer": 123,
    "ExamplePlayer": 42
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

## Build and test

With JDK 25, run `./gradlew clean build` (Windows `gradlew.bat clean build`). Find the JAR in `build/libs/`. The build runs smoke tests for validation, snapshot immutability, deterministic JSON and file replacement. [CI builds](https://github.com/Bluetinity/PingLedger/actions/workflows/build.yml) are for development.

For server testing, check file permissions, join with two players and disconnect one at a time. Verify each roster change, the periodic timestamp refresh and the empty snapshot after shutdown. Successful writes should produce no console messages.

## Optional BlueMap panel

[PingLedger-BlueMap](bluemap/README.md) is a separate companion JAR. It adds a collapsible online-player panel to BlueMap using the server-list sample as its visibility boundary. The core JAR works independently. Build just the core with `./gradlew :build`.
