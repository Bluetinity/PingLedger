# PingLedger-BlueMap

A collapsible **Online players** panel for BlueMap. The companion displays the names in the Minecraft server-list sample and adds recent PingLedger measurements for those names. It uses BlueMap's existing web app and runs its own background refresh. No Python, cron, extra web server, RCON or scheduled commands are required.

![Light panel with two synthetic players](light.png)
![Dark panel with two synthetic players](dark.png)
![Contrast panel with two synthetic players](contrast.png)

## Build and install

Use Java 25 and Paper 26.3 build 278. The companion checks for **PingLedger 0.1.0** and **BlueMap 5.31** at startup. Other combinations are untested. The core has no BlueMap dependency.

1. From the repository root run `./gradlew :bluemap:clean :bluemap:build`. The plugin is `bluemap/build/libs/PingLedger-BlueMap-0.1.0.jar`. Build the core separately with `./gradlew :build` or use the [core release](https://github.com/Bluetinity/PingLedger/releases/tag/v0.1.0).
2. In staging, confirm that BlueMap is initialized and that the web app, its assets and JSON are protected by the intended access rules. Keep the entire private plugin data directory outside all served paths. For a position-free map, verify that BlueMap's live player markers are disabled separately.
3. Stop Paper. Put the companion JAR alongside the core and BlueMap JARs in `plugins/`. Start Paper and wait for BlueMap to finish loading.
4. Check `pingledger/pingledger-online.json` relative to the map URL, refresh the page and expand **Online players**. Verify the panel against the server-list sample through each supported access route.

BlueMap's [WebApp API](https://bluecolored.de/bluemapapi/latest/de/bluecolored/bluemap/api/WebApp.html) supplies the web root and registers both assets on enable and reload. Leave the [webapp.conf script and style arrays](https://bluemap.bluecolored.de/wiki/configs/Webapp.html) unchanged. No map render is needed. The companion changes no authentication, map or player-marker settings.

## Configuration

The companion creates `plugins/PingLedger-BlueMap/panel.properties` on first BlueMap initialization. Restart after editing. Use a dedicated output directory that does not already exist. The companion checks its ownership marker before writing.

| Key | Default | Meaning |
| --- | --- | --- |
| `private-file` | `pings.json` | JSON path under the PingLedger data directory. Use forward slashes and avoid symlinks. |
| `directory` | `pingledger` | Single directory name under BlueMap's web root. |
| `status-host` | `127.0.0.1` | Loopback IP literal. Paper must accept local status queries. |
| `status-port` | `0` | Zero selects Paper's actual port. Otherwise use 1–65535. |
| `refresh-seconds` | `30` | Export and browser polling interval, 5–60 seconds. |
| `position` | `bottom-left` | Also accepts bottom-right, top-left and top-right. |
| `width` | `270` | Pixels, 200–600. The panel shrinks on narrow screens. |

The dedicated directory contains `.pingledger` and `pingledger-online.js`, `.css` and `.json` files. Keep it writable only by trusted administrators and the server. Use storage supporting same-directory atomic moves. The built-in web server runs as the Paper user. For separate static hosting, verify the reader can access replacement files without granting access to the private source.

## Data and privacy

Example of a partial sample, with times in Unix seconds and latency in milliseconds.

```json
{"available":true,"online":3,"max":10,"players":["ExampleAlpha","ExampleBeta"],"complete":false,"timestamp":1798710236,"pings":{"ExampleAlpha":183,"ExampleBeta":1},"ping_timestamp":1798710232}
```

- The loopback server-list response controls visibility. Names are unique, sorted, case-sensitive ASCII Java usernames. A hidden or incomplete sample stays incomplete. Counts come from the server. A vanish plugin must remove hidden names from this sample. Verify it with the actual plugin and proxy configuration. Status responses may differ by connecting address.
- `complete` means the number of valid sampled names equals the online count. Contradictory samples and samples over 4,096 unique names yield counts only. Unavailable status yields `available:false`, null counts, an empty array, `complete:false`, empty pings and a null measurement timestamp.
- The private snapshot may include hidden players. Only exact sampled names receive nonnegative integer pings. Missing, invalid, over-120-second-old or more-than-five-seconds-future measurements yield names without latency. No matches means `ping_timestamp` is null. A dash means unknown. Zero is valid.
- The browser rejects status older than 150 seconds or over 60 seconds ahead and measurements older than 150 seconds or over five seconds ahead. The independent single-worker exporter continues while Paper ticks pause. The core measurement timestamp can stop advancing.
- Requests use the same origin, credentials, a changing query parameter and no-store. Verify proxies respect the query parameter and bypass caching for the JSON path. A static file can remain after a crash or storage failure. Other readers must enforce freshness too. Never publish the raw file. Logs report status and write failures once per failure episode.

## Upgrade and remove

Back up existing settings and custom assets first. For an existing bridge, test on an isolated copy with a separate output directory. At an approved cutover, stop the old writer and remove only its panel registrations before enabling the companion. Avoid duplicate panels or writers. Keep backups for rollback.

For upgrades stop Paper, replace only the companion JAR and restart. To remove it, stop Paper, remove that JAR, archive only its owned web directory outside the web root and restart. BlueMap regenerates its settings without the companion. Check that the panel is gone and the core still writes its private file. Restore any previous integration from backup only after the companion is removed.

## Verification

Run `./gradlew --no-daemon clean :build :bluemap:build` for both test suites. See [server and browser checks](TESTING.md) for staging coverage. The companion and core use the repository's [MIT license](../LICENSE).
