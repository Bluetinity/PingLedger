package dev.pingledger.map;

import com.google.gson.*;
import com.google.gson.stream.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

record Snapshot(boolean available, Integer online, Integer max, List<String> players,
                boolean complete, long timestamp, Map<String,Integer> pings, Long ping_timestamp) {
    private static final Gson JSON = new GsonBuilder().serializeNulls().create();
    static final int LIMIT = 1 << 20;

    static Snapshot unavailable(long now) {
        return new Snapshot(false, null, null, List.of(), false, now, Map.of(), null);
    }

    String json() { return JSON.toJson(this); }

    // Reject duplicate fields, trailing input and deeply nested untrusted status data.
    private static JsonElement read(JsonReader r, int depth) throws IOException {
        if (depth > 48) throw new IOException();
        if (r.peek() == JsonToken.BEGIN_OBJECT) {
            var obj = new JsonObject();
            r.beginObject();
            while (r.hasNext()) {
                String key = r.nextName();
                if (obj.has(key)) throw new IOException();
                obj.add(key, read(r, depth + 1));
            }
            r.endObject();
            return obj;
        }
        if (r.peek() == JsonToken.BEGIN_ARRAY) {
            var array = new JsonArray();
            r.beginArray();
            while (r.hasNext()) array.add(read(r, depth + 1));
            r.endArray();
            return array;
        }
        return JsonParser.parseReader(r);
    }

    private static JsonObject parse(byte[] bytes) throws IOException {
        if (bytes.length > LIMIT) throw new IOException();
        try (var r = new JsonReader(new InputStreamReader(new ByteArrayInputStream(bytes),
                StandardCharsets.UTF_8.newDecoder()))) {
            r.setStrictness(Strictness.STRICT);
            var obj = read(r, 0).getAsJsonObject();
            if (r.peek() != JsonToken.END_DOCUMENT) throw new IOException();
            return obj;
        }
    }

    private static long integer(JsonElement value) {
        if (value instanceof JsonPrimitive p && p.isNumber()) {
            String s = p.getAsString();
            if (s.matches("[0-9]{1,18}")) return Long.parseLong(s);
        }
        return -1;
    }

    static Snapshot merge(byte[] status, Path source, long now) {
        var visible = new TreeSet<String>();
        int online, max;
        try {
            var roster = parse(status).getAsJsonObject("players");
            online = Math.toIntExact(integer(roster.get("online")));
            max = Math.toIntExact(integer(roster.get("max")));
            if (online < 0 || max < 0) return unavailable(now);
            if (roster.has("sample")) {
                for (var entry : roster.getAsJsonArray("sample")) {
                    if (entry instanceof JsonObject player && player.get("name") instanceof JsonPrimitive n
                            && n.isString() && n.getAsString().matches("[A-Za-z0-9_]{1,16}")) {
                        visible.add(n.getAsString());
                    }
                }
            }
            if (visible.size() > online || visible.size() > 4096) visible.clear();
        } catch (IOException | RuntimeException e) {
            return unavailable(now);
        }

        // Only the server-list sample grants visibility. Private keys never expand it.
        var matches = new TreeMap<String,Integer>();
        Long measured = null;
        if (!visible.isEmpty()) {
            try (var in = Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS)) {
                var data = parse(in.readNBytes(LIMIT + 1));
                long time = integer(data.get("timestamp"));
                var values = data.getAsJsonObject("pings");
                if (time >= 0 && time >= now - 120 && time <= now + 5 && values != null) {
                    for (String name : visible) {
                        long ping = integer(values.get(name));
                        if (ping >= 0 && ping <= Integer.MAX_VALUE) matches.put(name, (int) ping);
                    }
                    if (!matches.isEmpty()) measured = time;
                }
            } catch (IOException | RuntimeException e) {
                matches.clear();
                measured = null;
            }
        }
        return new Snapshot(true, online, max, List.copyOf(visible), visible.size() == online,
                now, matches, measured);
    }
}
