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
    /** Whether another document opens as a tab in the same window, or in a window of its own. */
    public boolean tabs = true;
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
    /** Whether mistakes get a wavy line, and which dictionary says so. */
    public boolean spelling = true;
    public String dictionary = io.github.edxx11.quill.spell.Spelling.ENGLISH;
    /** Curly quotes, dashes and © while typing. */
    public boolean smartTyping = true;
    /** Saves changed documents that already have a file, twice a minute. */
    public boolean autoSave;
    /** The name on comments. */
    public String author = "";
    /** Which backup places are on, by {@link io.github.edxx11.quill.cloud.CloudStore#id}. */
    public final List<String> backupTo = new ArrayList<>();
    /** A backup folder chosen by hand, or "". */
    public String backupFolder = "";
    public int backupKeep = 30;
    /** The person's own app keys for signing in to cloud services directly. */
    public final Map<String, String> cloudKeys = new LinkedHashMap<>();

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
                if (m.get("tabs") instanceof Boolean b) s.tabs = b;
                if (m.get("width") instanceof Number n) s.width = Math.max(640, n.intValue());
                if (m.get("height") instanceof Number n) s.height = Math.max(480, n.intValue());
                if (m.get("maximized") instanceof Boolean b) s.maximized = b;
                if (m.get("lastUpdateCheck") instanceof Number n) s.lastUpdateCheck = n.longValue();
                if (m.get("autoUpdateCheck") instanceof Boolean b) s.autoUpdateCheck = b;
                // settings from before update modes: "check automatically" off means off
                if (m.get("updateMode") instanceof String um) s.updateMode = Updates.Mode.parse(um);
                else if (!s.autoUpdateCheck) s.updateMode = Updates.Mode.OFF;
                if (m.get("skippedVersion") instanceof String sv) s.skippedVersion = sv;
                if (m.get("spelling") instanceof Boolean b) s.spelling = b;
                s.dictionary = Json.str(m, "dictionary", s.dictionary);
                if (m.get("smartTyping") instanceof Boolean b) s.smartTyping = b;
                if (m.get("autoSave") instanceof Boolean b) s.autoSave = b;
                s.author = Json.str(m, "author", "");
                s.backupTo.addAll(Json.strings(m, "backupTo"));
                s.backupFolder = Json.str(m, "backupFolder", "");
                if (m.get("backupKeep") instanceof Number n) s.backupKeep = Math.max(1, Math.min(500, n.intValue()));
                if (m.get("cloudKeys") instanceof Map<?, ?> k) k.forEach((a, v) -> s.cloudKeys.put(String.valueOf(a), String.valueOf(v)));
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
        m.put("tabs", tabs);
        m.put("width", width);
        m.put("height", height);
        m.put("maximized", maximized);
        m.put("lastUpdateCheck", lastUpdateCheck);
        m.put("autoUpdateCheck", updateMode != Updates.Mode.OFF);
        m.put("updateMode", updateMode.name());
        m.put("skippedVersion", skippedVersion);
        m.put("spelling", spelling);
        m.put("dictionary", dictionary);
        m.put("smartTyping", smartTyping);
        m.put("autoSave", autoSave);
        m.put("author", author);
        m.put("backupTo", backupTo);
        m.put("backupFolder", backupFolder);
        m.put("backupKeep", backupKeep);
        m.put("cloudKeys", cloudKeys);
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
