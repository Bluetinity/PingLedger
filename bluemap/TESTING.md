# Staging checks

Use a disposable Paper 26.3 build 278 server with Java 25, BlueMap 5.31 and PingLedger 0.1.0. Use synthetic players and a loopback-only game listener. Keep BlueMap's web server disabled unless using an existing protected test route. Do not copy production data into the fixture.

## Server

1. Build both JARs with the command in the [README](README.md). Check the core SHA-256 against its release. Inspect the companion JAR for its descriptor, classes, MIT license, panel resources and default properties.
2. Start without BlueMap. Expect Paper to report the missing dependency once and the core to keep running. Stop, install BlueMap and initialize its web app. Disable its live player markers. Start with both plugins. Check that the generated web settings include one companion script and one stylesheet.
3. For quicker testing set `refresh-seconds=5` and reload BlueMap. Join with two listed Java players. Allow one core measurement interval plus two companion polls. Compare the sampled names with the public JSON. Disconnect one at a time and verify the counts and pings shrink to zero and an empty object. Check for recurring logs and unexpected listening sockets.
4. Repeat with `settings.sample-count` in `spigot.yml` set to 1. With two players, expect only the sampled name and its ping, an online count of 2 and `complete:false`. Repeat with both clients opted out of listing. If Paper supplies anonymous placeholders, no private names or measurements should appear. Verify the same property with any actual vanish plugin before deployment.
5. Temporarily point the companion at an unused loopback port. Reload BlueMap. Expect an unavailable snapshot with no names or latency, and one warning across repeated polls. Restore the port. Test a missing private file by changing `private-file` to an unused JSON filename. Expect names without latency.
6. Set `pause-when-empty-seconds=60` in the fixture. Once Paper logs the pause, verify that the empty public timestamp continues advancing while the core timestamp stops. Restore default settings after testing.
7. Reload BlueMap twice. Verify the settings reference each asset once, the output continues updating, and there is only one panel. Stop normally and inspect the unavailable snapshot. Restart without the companion and move its owned folder outside the web root. Check that the settings no longer reference it and the core snapshot continues updating.

## Browser

Use the generated web app with Chromium and no extensions. For deterministic cases intercept only the companion JSON request with browser test tooling. Return the README example with current epoch seconds. Never edit a live status file.

1. Toggle each native theme and reload in each mode. Compare the panel to the control bar. Check light, dark and contrast backgrounds, separators and hover. Collapse and expand using both pointer and keyboard. Verify that the canvas dimensions stay constant.
2. At 265 CSS pixels wide expect a 245-pixel panel with ten-pixel margins. Try a 16-character name. Check that the numeric value and bars remain visible. Missing latency shows a dash. Test 149, 150, 300, 600 and 1000 ms for five through one active bars. The bar container should be hidden from assistive technology.
3. Return a partial sample, zero players, missing pings, a malformed name containing markup, stale ping and status timestamps, unavailable status and HTTP errors. Confirm old names clear on failure, stale values disappear and markup never creates elements.
4. In Network tools verify one poll per interval, another on returning to the tab, an eight-second abort on a stalled request and no overlapping requests. Load the script twice and return via browser history. Verify one panel and one polling loop.
5. Before any live cutover, check the intended LAN, Basic-auth and email-auth routes separately. Verify subpath URLs, session continuity, unauthenticated denial on protected routes, new timestamps despite any proxy caches and no access to the private file through any served path. If these conditions fail, keep the existing setup.
