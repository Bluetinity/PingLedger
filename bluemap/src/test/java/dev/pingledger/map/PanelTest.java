package dev.pingledger.map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class PanelTest {
    @TempDir Path temp;
    private static final String STATUS = """
            {"players":{"online":3,"max":10,"sample":[{"name":"Zulu","id":"secret"},
            {"name":"Alpha"},{"name":"Zulu"},{"name":"bad!"},{"name":"MoreThan16Letters"}]}}
            """;
    private Path source() { return temp.resolve("private.json"); }
    private Snapshot merge(String status) {
        return Snapshot.merge(status.getBytes(UTF_8), source(), 1000);
    }

    @Test void visibleSampleOnly() throws Exception {
        Files.writeString(source(), """
                {"timestamp":880,"pings":{"Hidden":92,"Alpha":0,"alpha":2,"Zulu":183}}
                """);
        var data = merge(STATUS);
        assertEquals("""
                {"available":true,"online":3,"max":10,"players":["Alpha","Zulu"],"complete":false,"timestamp":1000,"pings":{"Alpha":0,"Zulu":183},"ping_timestamp":880}
                """.strip(), data.json());
        var hidden = merge("{\"players\":{\"online\":2,\"max\":10}}");
        assertTrue(hidden.available());
        assertTrue(hidden.players().isEmpty());
        assertNull(hidden.ping_timestamp());
        var empty = merge("{\"players\":{\"online\":0,\"max\":10}}");
        assertTrue(empty.complete());
        assertEquals(Map.of(), empty.pings());
        assertTrue(merge(STATUS.replace("Alpha", "ALPHA")).pings().keySet().equals(Set.of("Zulu")));
    }

    @Test void namesSurviveBadPrivateData() throws Exception {
        assertEquals(List.of("Alpha","Zulu"), merge(STATUS).players());
        for (String value : List.of("-1","2147483648","true","null","1.0","1e2","\"7\"")) {
            Files.writeString(source(), "{\"timestamp\":1000,\"pings\":{\"Alpha\":" + value + "}}");
            assertNull(merge(STATUS).ping_timestamp());
        }
        for (String t : List.of("879","1006","false","null","1000.0","\"1000\"","{")) {
            Files.writeString(source(), "{\"timestamp\":" + t + ",\"pings\":{\"Zulu\":9}}");
            var snapshot = merge(STATUS);
            assertEquals(2, snapshot.players().size());
            assertTrue(snapshot.pings().isEmpty());
            assertNull(snapshot.ping_timestamp());
        }
    }

    @Test void badStatusClosesVisibility() throws Exception {
        Files.writeString(source(), "{\"timestamp\":1000,\"pings\":{\"Alpha\":8}}");
        for (String bad : List.of("", "null", "[]", "{}", STATUS + "{}", STATUS.replace("3,", "-1,"),
                STATUS.replace("3,", "3,\"online\":1,"), STATUS.replace("10", "false"))) {
            assertEquals("""
                    {"available":false,"online":null,"max":null,"players":[],"complete":false,"timestamp":1000,"pings":{},"ping_timestamp":null}
                    """.strip(), merge(bad).json());
        }
    }

    @Test void frames() throws Exception {
        assertArrayEquals("{}".getBytes(UTF_8), Status.readPacket(new ByteArrayInputStream(new byte[]{4,0,2,123,125})));
        for (byte[] bytes : List.of(new byte[]{-1}, new byte[]{-1,-1,-1,-1,8}, new byte[]{-125,0},
                new byte[]{5,0,1}, new byte[]{3,1,1,1}, new byte[]{3,0,3,1}, new byte[]{-1,-1,127})) {
            assertThrows(IOException.class, () -> Status.readPacket(new ByteArrayInputStream(bytes)));
        }
    }

    @Test void slowStatusTimesOut() throws Exception {
        try (var silent = new ServerSocket(0, 1, InetAddress.ofLiteral("127.0.0.1"))) {
            assertThrows(SocketTimeoutException.class, () -> Status.query("127.0.0.1", silent.getLocalPort(), 150));
        }
        assertThrows(IOException.class, () -> Status.query("192.0.2.1", 1, 150));
    }

    @Test void privatePathConfinedToCore() throws Exception {
        assertEquals(temp.resolve("sub/pings.json"), PublicFiles.privatePath(temp, "sub/pings.json"));
        Files.createSymbolicLink(temp.resolve("link"), temp);
        for (String path : List.of("../private.json", "/private.json", "link/pings.json", "config.yml")) {
            assertThrows(IOException.class, () -> PublicFiles.privatePath(temp, path));
        }
    }

    @Test void atomicReplacementAndPathSafety() throws Exception {
        Path web = Files.createDirectory(temp.resolve("web"));
        Files.createDirectory(web.resolve("foreign"));
        for (String unsafe : List.of("foreign","..","a/b","/root")) {
            assertThrows(IOException.class, () -> new PublicFiles(web, unsafe, source()));
        }
        assertThrows(IOException.class, () -> new PublicFiles(web,"panel",web.resolve("private.json")));
        var publisher = new PublicFiles(web, "panel", source());
        Path file = web.resolve("panel/pingledger-online.json");
        publisher.publish("json", merge(STATUS).json());
        try (var old = Files.newInputStream(file)) {
            publisher.publish("json", merge("{}").json());
            assertTrue(new String(old.readAllBytes(), UTF_8).contains("Alpha"));
            assertFalse(Files.readString(file).contains("Alpha"));
        }
        Files.writeString(file, "unrelated");
        assertThrows(IOException.class, () -> publisher.publish("json", "{}"));
        Files.delete(file);
        Files.createSymbolicLink(file, source());
        assertThrows(IOException.class, () -> publisher.publish("json", "{}"));
        assertFalse(Files.exists(source()));
    }
}
