package dev.pingledger.map;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

final class Status {
    private static void writeInt(OutputStream out, int n) throws IOException {
        while (n >= 128) {
            out.write(n | 128);
            n >>>= 7;
        }
        out.write(n);
    }

    static int readInt(InputStream in) throws IOException {
        int value = 0;
        for (int shift = 0; shift <= 28; shift += 7) {
            int b = in.read();
            if (b < 0 || (shift == 28 && b > 7) || (shift > 0 && b == 0)) throw new IOException();
            value |= (b & 127) << shift;
            if (b < 128) return value;
        }
        throw new IOException();
    }

    static byte[] readPacket(InputStream in) throws IOException {
        int length = readInt(in);
        if (length < 3 || length > Snapshot.LIMIT) throw new IOException();
        byte[] frame = in.readNBytes(length);
        if (frame.length != length) throw new EOFException();
        var body = new ByteArrayInputStream(frame);
        if (readInt(body) != 0 || readInt(body) != body.available()) throw new IOException();
        return body.readAllBytes();
    }

    static byte[] query(String host, int port, int timeout) throws IOException {
        var address = InetAddress.ofLiteral(host);
        if (!address.isLoopbackAddress()) throw new IOException("Expected loopback");
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, port), timeout);
            socket.setSoTimeout(timeout);
            var bytes = new ByteArrayOutputStream();
            var packet = new DataOutputStream(bytes);
            packet.writeByte(0);
            writeInt(packet, 777); // Minecraft 26.3
            byte[] name = host.getBytes(StandardCharsets.UTF_8);
            writeInt(packet, name.length);
            packet.write(name);
            packet.writeShort(port);
            packet.writeByte(1);
            var out = socket.getOutputStream();
            writeInt(out, bytes.size());
            bytes.writeTo(out);
            out.write(new byte[]{1, 0});
            out.flush();
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout);
            return readPacket(new FilterInputStream(socket.getInputStream()) {
                private void check() throws IOException {
                    if (Thread.currentThread().isInterrupted() || System.nanoTime() >= deadline)
                        throw new SocketTimeoutException();
                }
                public int read() throws IOException { check(); return super.read(); }
                public int read(byte[] b, int off, int len) throws IOException {
                    check();
                    return super.read(b, off, len);
                }
            });
        }
    }
}
