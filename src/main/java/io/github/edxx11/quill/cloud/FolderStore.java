package io.github.edxx11.quill.cloud;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Backups in an ordinary folder. When a sync app watches it, they reach the cloud by themselves. */
public final class FolderStore implements CloudStore {

    private final String id;
    private final String label;
    private final Path root;

    public FolderStore(String id, String label, Path root) {
        this.id = id;
        this.label = label;
        this.root = root;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String label() {
        return label;
    }

    public Path root() {
        return root;
    }

    private Path in(String folder) throws IOException {
        Path p = root.resolve(folder).normalize();
        if (!p.startsWith(root.normalize())) throw new IOException("That folder is outside the backups.");
        return p;
    }

    @Override
    public List<Item> list(String folder) throws IOException {
        Path dir = in(folder);
        List<Item> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (n.startsWith(".")) continue;
                out.add(new Item(root.relativize(p).toString(), n, Files.isDirectory(p), Files.size(p), Files.getLastModifiedTime(p).toInstant()));
            }
        }
        return out;
    }

    @Override
    public void put(String folder, String name, byte[] data) throws IOException {
        Path dir = in(folder);
        Files.createDirectories(dir);
        // written beside it first, so a sync app never picks up half a file
        Path tmp = Files.createTempFile(dir, ".quill-", ".tmp");
        try {
            Files.write(tmp, data);
            Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            Files.setLastModifiedTime(dir.resolve(name), java.nio.file.attribute.FileTime.from(Instant.now()));
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @Override
    public byte[] get(Item item) throws IOException {
        return Files.readAllBytes(in(item.id()));
    }

    @Override
    public void delete(Item item) throws IOException {
        Files.deleteIfExists(in(item.id()));
    }
}
