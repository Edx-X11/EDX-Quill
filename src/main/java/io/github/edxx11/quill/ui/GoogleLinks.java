package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.cloud.OnlineStore.Google;
import io.github.edxx11.quill.io.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Remembers which Google Doc a file on this computer was sent to, so that sending it again changes the same one. */
final class GoogleLinks {

    /** A Google Doc, and when it had last been changed when EDX Quill last sent or fetched it. */
    record Link(String id, String name, Instant seen) {
        static Link of(Google.Document d) {
            return new Link(d.id(), d.name(), d.modified());
        }

        /** Whether someone changed it since. Google may still be tidying up for a moment after it gets a file. */
        boolean changed(Google.Document now) {
            return Duration.between(seen, now.modified()).compareTo(Duration.ofSeconds(5)) > 0;
        }
    }

    private static final int MOST = 500;

    private GoogleLinks() {
    }

    private static Path store() {
        return Settings.folder().resolve("google-docs.json");
    }

    private static String key(Path file) {
        return file.toAbsolutePath().normalize().toString();
    }

    private static Map<String, Object> all() {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            if (Files.isRegularFile(store()) && Json.parse(Files.readString(store(), StandardCharsets.UTF_8)) instanceof Map<?, ?> m) m.forEach((k, v) -> out.put(String.valueOf(k), v));
        } catch (IOException | RuntimeException e) {
            // unreadable: the next one sent makes a new Google Doc
        }
        return out;
    }

    static synchronized Link get(Path file) {
        try {
            if (all().get(key(file)) instanceof Map<?, ?> m && !Json.str(m, "id", "").isEmpty()) return new Link(Json.str(m, "id", ""), Json.str(m, "name", "Google Doc"), Instant.parse(Json.str(m, "seen", "")));
        } catch (RuntimeException e) {
            // damaged: as good as none
        }
        return null;
    }

    static synchronized void put(Path file, Link l) {
        Map<String, Object> m = all();
        m.remove(key(file));   // the newest go at the end
        m.put(key(file), Map.of("id", l.id(), "name", l.name(), "seen", l.seen().toString()));
        while (m.size() > MOST) m.remove(m.keySet().iterator().next());
        try {
            Files.createDirectories(Settings.folder());
            Path tmp = store().resolveSibling("google-docs.json.tmp");
            Files.writeString(tmp, Json.write(m), StandardCharsets.UTF_8);
            Files.move(tmp, store(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // it was sent; only the memory of it is lost
        }
    }
}
