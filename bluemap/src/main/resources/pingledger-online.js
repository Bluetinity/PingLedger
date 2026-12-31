(() => {
    function mount() {
        if (document.getElementById("pingledger-online-panel")) return;
        const panel = document.createElement("details");
        panel.id = "pingledger-online-panel";
        const summary = document.createElement("summary");
        const label = document.createElement("span");
        const count = document.createElement("span");
        const arrow = document.createElement("span");
        label.textContent = "Online players";
        count.className = "pingledger-count";
        count.textContent = "—";
        arrow.className = "pingledger-arrow";
        arrow.textContent = "▴";
        summary.append(label, count, arrow);
        const body = document.createElement("div");
        body.className = "pingledger-body";
        const info = document.createElement("div");
        info.className = "pingledger-info";
        const list = document.createElement("ul");
        body.append(info, list);
        panel.append(summary, body);
        document.body.append(panel);

        const themes = ["theme-contrast", "theme-light", "theme-dark"];
        const selector = themes.map(name => "." + name + ":not(#pingledger-online-panel)").join(",");
        function syncTheme() {
            const host = document.querySelector(selector);
            for (const name of themes) panel.classList.toggle(name, !!host?.classList.contains(name));
        }
        const observer = new MutationObserver(records => {
            if (records.some(r => !panel.contains(r.target) && (r.type === "childList"
                ? [...r.addedNodes, ...r.removedNodes].some(n => n.matches?.(selector) || n.querySelector?.(selector))
                : r.target.matches(selector) || /theme-(light|dark|contrast)/.test(r.oldValue)))) syncTheme();
        });
        observer.observe(document.documentElement, {
            subtree: true, childList: true, attributes: true,
            attributeFilter: ["class"], attributeOldValue: true
        });
        syncTheme();

        function render(value, message, names = [], pings = {}) {
            count.textContent = value;
            info.textContent = message;
            info.hidden = !message;
            list.replaceChildren();
            for (const name of names) {
                const item = document.createElement("li");
                const playerName = document.createElement("span");
                playerName.className = "pingledger-player-name";
                playerName.textContent = name;
                const latency = document.createElement("span");
                latency.className = "pingledger-ping";
                const ping = Object.prototype.hasOwnProperty.call(pings, name)
                    ? pings[name] : null;
                const valid = Number.isInteger(ping) && ping >= 0 && ping <= 2147483647;
                const value = document.createElement("span");
                value.textContent = valid ? ping + " ms" : "—";
                const bars = document.createElement("span");
                bars.className = "pingledger-ping-bars";
                bars.setAttribute("aria-hidden", "true");
                const level = !valid ? 0
                    : ping < 150 ? 5 : ping < 300 ? 4
                    : ping < 600 ? 3 : ping < 1000 ? 2 : 1;
                bars.dataset.quality = level >= 4 ? "good" : level === 3 ? "fair" : "poor";
                for (let i = 0; i < 5; i++) {
                    const bar = document.createElement("span");
                    bar.className = "pingledger-ping-bar";
                    bar.style.height = (4 + i * 3) + "px";
                    if (i < level) bar.classList.add("active");
                    bars.append(bar);
                }
                latency.append(value, bars);
                latency.title = valid ? ping + " ms — PingLedger" : "No recent latency measurement";
                item.append(playerName, latency);
                list.append(item);
            }
            list.hidden = names.length === 0;
        }

        let statusExpiry, pingExpiry;
        function clearExpiry() {
            clearTimeout(statusExpiry);
            clearTimeout(pingExpiry);
        }
        let controller;
        let disposed = false;
        async function refresh() {
            if (controller || disposed) return;
            controller = new AbortController();
            const timeout = setTimeout(() => controller.abort(), 8000);
            try {
                const url = new URL("@STATUS@", document.baseURI);
                if (url.origin !== location.origin) throw new Error();
                url.searchParams.set("t", Date.now());
                const response = await fetch(url, {
                    mode: "same-origin", redirect: "error",
                    cache: "no-store", credentials: "same-origin", signal: controller.signal
                });
                if (!response.ok) throw new Error("Status request failed");
                const data = await response.json();
                if (disposed) return;
                clearExpiry();
                const age = Date.now() / 1000 - data.timestamp;
                if (!Number.isSafeInteger(data.timestamp) || age > 150 || age < -60) {
                    render("—", "Status unavailable"); return;
                }
                if (data.available !== true || !Number.isInteger(data.online) || data.online < 0
                    || !Number.isInteger(data.max) || data.max < 0) {
                    render("—", "Server status unavailable"); return;
                }
                const names = Array.isArray(data.players)
                    ? data.players.filter(n => typeof n === "string" && /^[A-Za-z0-9_]{1,16}$/.test(n)) : [];
                if (names.length > data.online) names.length = 0;
                let message = "";
                if (data.online === 0) message = "Nobody online";
                else if (!data.complete) message = "Showing " + names.length + " of " + data.online + " players";
                const pingAge = Date.now() / 1000 - data.ping_timestamp;
                const pings = Number.isSafeInteger(data.ping_timestamp) && pingAge >= -5
                    && pingAge <= 150 && data.pings && typeof data.pings === "object"
                    ? data.pings : {};
                const total = data.online + "/" + data.max;
                render(total, message, names, pings);
                // Old data must expire even between polls or while a request is stalled.
                if (Object.keys(pings).length && pingAge > age) {
                    pingExpiry = setTimeout(() => render(total, message, names), (150 - pingAge) * 1000);
                }
                statusExpiry = setTimeout(() => {
                    clearExpiry();
                    render("—", "Status unavailable");
                }, (150 - age) * 1000);
            } catch (error) {
                clearExpiry();
                render("—", "Status unavailable");
            } finally {
                clearTimeout(timeout);
                controller = null;
            }
        }
        refresh();
        const interval = setInterval(refresh, @SECONDS@ * 1000);
        const resume = () => { if (!document.hidden) refresh(); };
        document.addEventListener("visibilitychange", resume);
        function teardown() {
            disposed = true;
            clearExpiry();
            controller?.abort();
            clearInterval(interval);
            observer.disconnect();
            document.removeEventListener("visibilitychange", resume);
            panel.remove();
        }
        window.addEventListener("pagehide", teardown, { once: true });
    }
    const key = Symbol.for("pingledger.panel");
    if (window[key]) return;
    window[key] = true;
    window.addEventListener("pageshow", event => { if (event.persisted) mount(); });
    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", mount, { once: true });
    } else mount();
})();
