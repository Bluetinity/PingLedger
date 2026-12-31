package dev.pingledger;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/** Dependency-free tests run by Gradle's smokeTest task. */
public final class SmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Map<String, Integer> data = new HashMap<>();
        data.put("Zulu", 182);
        data.put("Alpha_1", 0);
        data.put("quoted\"name", 7);
        data.put("TooLongForMinecraftName", 7);
        data.put("Negative", -1);
        data.put("NullPing", null);
        data.put(null, 12);
        var snapshot = new PingSnapshot(1234, data);
        data.put("NewAfterCapture", 99);
        String expected = "{\n  \"timestamp\": 1234,\n  \"pings\": {\n    \"Alpha_1\": 0,\n    \"Zulu\": 182\n  }\n}\n";
        check(snapshot.toJson().equals(expected), "sanitization, ordering and JSON format");
        var dir = Files.createTempDirectory("player-ping-export-test-");
        var output = dir.resolve("pings.json");
        try {
            SnapshotFile.write(output, snapshot);
            check(Files.readString(output).equals(expected), "initial write");
            var empty = new PingSnapshot(1235, Map.of());
            SnapshotFile.write(output, empty);
            check(Files.readString(output).equals("{\n  \"timestamp\": 1235,\n  \"pings\": {}\n}\n"), "atomic replacement and empty snapshot");
            try (var files = Files.list(dir)) {
                check(files.count() == 1, "temporary file cleanup");
            }
        } finally {
            Files.deleteIfExists(output);
            Files.deleteIfExists(dir);
        }
        System.out.println("PASS: snapshot formatting, validation, immutability and file replacement.");
    }
}
