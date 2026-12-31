package dev.pingledger;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** A pure, immutable snapshot; only validated Minecraft names and integer milliseconds. */
record PingSnapshot(long timestamp, Map<String, Integer> pings) {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    PingSnapshot {
        if (timestamp < 0) throw new IllegalArgumentException("Negative timestamp");
        var sanitized = new TreeMap<String, Integer>();
        pings.forEach((name, ping) -> {
            if (name != null && NAME.matcher(name).matches() && ping != null && ping >= 0) {
                sanitized.put(name, ping);
            }
        });
        pings = Collections.unmodifiableMap(sanitized);
    }

    String toJson() {
        var json = new StringBuilder("{\n  \"timestamp\": ").append(timestamp)
                .append(",\n  \"pings\": {");
        boolean first = true;
        for (var entry : pings.entrySet()) {
            if (!first) json.append(',');
            // Names have already been validated and cannot contain JSON metacharacters.
            json.append("\n    \"").append(entry.getKey()).append("\": ").append(entry.getValue());
            first = false;
        }
        if (!first) json.append('\n').append("  ");
        return json.append("}\n}\n").toString();
    }
}
