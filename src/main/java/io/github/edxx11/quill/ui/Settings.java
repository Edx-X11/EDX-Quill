package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.io.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Remembered between runs: recent files, paper, zoom, panels and window size. Kept in settings.json in the EDX Quill
 * folder (%APPDATA%\EDX Quill on Windows, ~/.config/edx-quill on Linux). A broken file just means defaults.
 */
public final class Settings {

    private static Settings current;

    public final List<String> recent = new ArrayList<>();
    public Theme.Paper paper = Theme.Paper.NIGHT;
    /** Dark, light (Rose Dawn), or whichever the computer is set to. */
    public Theme.Mode theme = Theme.Mode.AUTO;
    public float zoom = 1f;
    public boolean outline = true;
    public boolean toolbar = true;
    public int width = 1180;
    public int height = 820;
    public boolean maximized;
    /** When EDX Quill last asked GitHub for a newer version (milliseconds since 1970). */
    public long lastUpdateCheck;
    /** Whether to look for a new version once a day. */
    public boolean autoUpdateCheck = true;
    /** What to do about updates: AUTO, ASK (the default), NOTIFY or OFF. */
    public Updates.Mode updateMode = Updates.Mode.ASK;
    /** A version the person said "Not now" to, so it isn't offered again until a newer one comes out. */
    public String skippedVersion = "";

    public static synchronized Settings get() {
        if (current == null) current = load();
        return current;
    }

    /** Where EDX Quill keeps its settings and recovered drafts. */
    public static Path folder() {
        String override = System.getProperty("edx.quill.home");
        if (override != null) return Path.of(override);
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");
        if (os.startsWith("windows")) {
            String appdata = System.getenv("APPDATA");
            return Path.of(appdata != null ? appdata : home, "EDX Quill");
        }
        if (os.startsWith("mac")) return Path.of(home, "Library", "Application Support", "EDX Quill");
        String xdg = System.getenv("XDG_CONFIG_HOME");
        return Path.of(xdg != null && !xdg.isBlank() ? xdg : home + "/.config", "edx-quill");
    }

    private static Settings load() {
        Settings s = new Settings();
        Path f = folder().resolve("settings.json");
        try {
            if (Files.isRegularFile(f) && Json.parse(Files.readString(f, StandardCharsets.UTF_8)) instanceof Map<?, ?> m) {
                if (m.get("recent") instanceof List<?> l) for (Object o : l) if (o instanceof String p) s.recent.add(p);
                try {
                    s.paper = Theme.Paper.valueOf(Json.str(m, "paper", "NIGHT"));
                } catch (IllegalArgumentException ignored) {
                    // unknown paper: default
                }
                try {
                    s.theme = Theme.Mode.valueOf(Json.str(m, "theme", "AUTO"));
                } catch (IllegalArgumentException ignored) {
                    // unknown theme: match the system
                }
                if (m.get("zoom") instanceof Number n) s.zoom = clampZoom(n.floatValue());
                if (m.get("outline") instanceof Boolean b) s.outline = b;
                if (m.get("toolbar") instanceof Boolean b) s.toolbar = b;
                if (m.get("width") instanceof Number n) s.width = Math.max(640, n.intValue());
                if (m.get("height") instanceof Number n) s.height = Math.max(480, n.intValue());
                if (m.get("maximized") instanceof Boolean b) s.maximized = b;
                if (m.get("lastUpdateCheck") instanceof Number n) s.lastUpdateCheck = n.longValue();
                if (m.get("autoUpdateCheck") instanceof Boolean b) s.autoUpdateCheck = b;
                // settings from before update modes: "check automatically" off means off
                if (m.get("updateMode") instanceof String um) s.updateMode = Updates.Mode.parse(um);
                else if (!s.autoUpdateCheck) s.updateMode = Updates.Mode.OFF;
                if (m.get("skippedVersion") instanceof String sv) s.skippedVersion = sv;
            }
        } catch (IOException | RuntimeException e) {
            // unreadable settings: start fresh
        }
        return s;
    }

    public static float clampZoom(float z) {
        return Math.max(0.5f, Math.min(3f, z));
    }

    public synchronized void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("recent", recent);
        m.put("paper", paper.name());
        m.put("theme", theme.name());
        m.put("zoom", (double) zoom);
        m.put("outline", outline);
        m.put("toolbar", toolbar);
        m.put("width", width);
        m.put("height", height);
        m.put("maximized", maximized);
        m.put("lastUpdateCheck", lastUpdateCheck);
        m.put("autoUpdateCheck", updateMode != Updates.Mode.OFF);
        m.put("updateMode", updateMode.name());
        m.put("skippedVersion", skippedVersion);
        try {
            Files.createDirectories(folder());
            Path tmp = folder().resolve("settings.json.tmp");
            Files.writeString(tmp, Json.write(m), StandardCharsets.UTF_8);
            Files.move(tmp, folder().resolve("settings.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // settings are a nicety: never fail over them
        }
    }

    public synchronized void addRecent(Path file) {
        String p = file.toAbsolutePath().normalize().toString();
        recent.remove(p);
        recent.addFirst(p);
        while (recent.size() > 12) recent.removeLast();
        save();
    }
}
