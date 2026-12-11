package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.io.Json;
import io.github.edxx11.quill.io.QuillJson;
import io.github.edxx11.quill.model.Doc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Drafts of unsaved work, written every half minute while a document has changes, so a crash or power cut loses at
 * most 30 seconds. A draft is deleted when its document is saved or closed on purpose; any left at start-up are
 * offered back.
 */
public final class Recovery {

    /** A draft found at start-up. */
    public record Draft(Path file, Doc doc, String original, Instant savedAt) {
    }

    private final Path file;

    public Recovery() {
        this.file = folder().resolve(UUID.randomUUID() + ".json");
    }

    static Path folder() {
        return Settings.folder().resolve("recovery");
    }

    public void write(Doc doc, Path original) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("original", original == null ? null : original.toAbsolutePath().toString());
        m.put("savedAt", Instant.now().toString());
        m.put("document", Json.parse(QuillJson.write(doc)));
        try {
            Files.createDirectories(folder());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, Json.write(m), StandardCharsets.UTF_8);
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            // best effort
        }
    }

    public void clear() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // nothing to do
        }
    }

    public static List<Draft> leftOver() {
        List<Draft> drafts = new ArrayList<>();
        if (!Files.isDirectory(folder())) return drafts;
        try (Stream<Path> files = Files.list(folder())) {
            long now = System.currentTimeMillis();
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                try {
                    // a draft touched in the last 90 seconds belongs to an EDX Quill that's still running
                    if (now - Files.getLastModifiedTime(p).toMillis() < 90_000) continue;
                    if (Json.parse(Files.readString(p, StandardCharsets.UTF_8)) instanceof Map<?, ?> m) {
                        Doc doc = QuillJson.read(Json.write(m.get("document")));
                        Instant at = Instant.parse(Json.str(m, "savedAt", Instant.EPOCH.toString()));
                        drafts.add(new Draft(p, doc, m.get("original") instanceof String s ? s : null, at));
                    }
                } catch (IOException | RuntimeException e) {
                    // an unreadable draft: leave it on disk for the user
                }
            }
        } catch (IOException e) {
            // no drafts
        }
        return drafts;
    }

    public static void discard(Draft d) {
        try {
            Files.deleteIfExists(d.file());
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
