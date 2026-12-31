package dev.pingledger.map;

import java.io.*;
import java.nio.file.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class PublicFiles {
    private static final String OWNER = "PingLedger-BlueMap v1";
    private final Path folder;

    static String component(String name) throws IOException {
        if (name == null || !name.matches("[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,62}"))
            throw new IOException("Invalid filename");
        return name;
    }

    static Path privatePath(Path core, String relative) throws IOException {
        Path path = core.toRealPath();
        for (String part : relative.split("/", -1)) {
            path = path.resolve(component(part));
            if (Files.isSymbolicLink(path)) throw new IOException("Symlink in private path");
        }
        if (!relative.endsWith(".json")) throw new IOException("Expected private JSON file");
        return path;
    }

    PublicFiles(Path web, String directory, Path source) throws IOException {
        Path root = web.toRealPath();
        if (source.toAbsolutePath().normalize().startsWith(root)
                || (Files.exists(source.getParent()) && source.getParent().toRealPath().startsWith(root))
                || Files.isSymbolicLink(source)) throw new IOException("Unsafe private source");
        folder = root.resolve(component(directory));
        if (!Files.exists(folder, NOFOLLOW_LINKS)) {
            Files.createDirectory(folder);
            Files.writeString(folder.resolve(".pingledger"), OWNER, StandardOpenOption.CREATE_NEW);
        }
        verify();
    }

    private void verify() throws IOException {
        Path owner = folder.resolve(".pingledger");
        if (!folder.toRealPath().equals(folder) || !Files.isRegularFile(owner, NOFOLLOW_LINKS)
                || Files.size(owner) != OWNER.length() || !Files.readString(owner).equals(OWNER))
            throw new IOException("Unowned output directory");
    }

    void publish(String extension, String text) throws IOException {
        verify();
        if (!extension.matches("js|css|json")) throw new IOException();
        Path file = folder.resolve("pingledger-online." + extension);
        if (Files.exists(file, NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(file, NOFOLLOW_LINKS) || Files.size(file) > Snapshot.LIMIT)
                throw new IOException();
            String old = Files.readString(file);
            if (old.equals(text)) return;
            if (extension.equals("json")) {
                if (!old.startsWith("{\"available\":") || !old.contains("\"ping_timestamp\":"))
                    throw new IOException("Unrecognized JSON");
            } else if (!old.startsWith("/* " + OWNER + " */")) throw new IOException("Unowned asset");
        }
        Path tmp = Files.createTempFile(folder, ".panel-", ".tmp");
        try {
            Files.writeString(tmp, text);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    void asset(String extension, String data) throws IOException {
        publish(extension, "/* " + OWNER + " */\n" + data);
    }
}
