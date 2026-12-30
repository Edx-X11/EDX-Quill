package io.github.edxx11.quill.cloud;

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
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Finds the folders that Google Drive, OneDrive, Dropbox and iCloud Drive keep in step with the cloud on this
 * computer. Anything saved there uploads by itself, with no sign-in in EDX Quill.
 */
public final class SyncedFolders {

    /** A synced folder. {@code id} is "google", "onedrive", "dropbox" or "icloud", with a number after a second one. */
    public record Synced(String id, String label, Path path) {
    }

    private SyncedFolders() {
    }

    public static List<Synced> find() {
        List<Path> drives = new ArrayList<>();
        for (Path r : java.nio.file.FileSystems.getDefault().getRootDirectories()) drives.add(r);
        return find(Path.of(System.getProperty("user.home")), System::getenv, System.getProperty("os.name", ""), drives);
    }

    static List<Synced> find(Path home, UnaryOperator<String> env, String os, List<Path> drives) {
        Map<Path, String[]> found = new LinkedHashMap<>();
        String sys = os.toLowerCase(Locale.ROOT);
        // OneDrive says where it is; personal and work accounts have their own folders
        for (String v : new String[]{"OneDriveConsumer", "OneDriveCommercial", "OneDrive"}) add(found, env.apply(v), "onedrive", "OneDrive");
        add(found, home.resolve("OneDrive"), "onedrive", "OneDrive");
        // Dropbox writes down its folders in info.json
        for (String base : new String[]{env.apply("APPDATA"), env.apply("LOCALAPPDATA"), home.resolve(".dropbox").toString()}) {
            if (base == null) continue;
            Path info = base.endsWith(".dropbox") ? Path.of(base, "info.json") : Path.of(base, "Dropbox", "info.json");
            try {
                if (Files.isRegularFile(info) && Json.parse(Files.readString(info, StandardCharsets.UTF_8)) instanceof Map<?, ?> m) {
                    for (Object account : m.values()) if (account instanceof Map<?, ?> a && a.get("path") instanceof String p) add(found, p, "dropbox", "Dropbox");
                }
            } catch (IOException | RuntimeException e) {
                // not readable: the usual place is tried next
            }
        }
        add(found, home.resolve("Dropbox"), "dropbox", "Dropbox");
        // iCloud Drive: a system folder on a Mac, iCloud for Windows' folder there
        if (sys.startsWith("mac")) add(found, home.resolve("Library/Mobile Documents/com~apple~CloudDocs"), "icloud", "iCloud Drive");
        add(found, home.resolve("iCloudDrive"), "icloud", "iCloud Drive");
        add(found, home.resolve("iCloud Drive"), "icloud", "iCloud Drive");
        // newer Mac apps all live in CloudStorage: GoogleDrive-name@gmail.com, OneDrive-Personal, Dropbox
        Path storage = home.resolve("Library/CloudStorage");
        if (Files.isDirectory(storage)) {
            try (Stream<Path> s = Files.list(storage)) {
                for (Path p : s.sorted().toList()) {
                    String n = p.getFileName().toString();
                    if (n.startsWith("GoogleDrive")) {
                        Path mine = p.resolve("My Drive");
                        add(found, Files.isDirectory(mine) ? mine : p, "google", "Google Drive");
                    } else if (n.startsWith("OneDrive")) add(found, p, "onedrive", "OneDrive");
                    else if (n.startsWith("Dropbox")) add(found, p, "dropbox", "Dropbox");
                }
            } catch (IOException e) {
                // no access
            }
        }
        // Google Drive for desktop shows as a drive of its own on Windows, usually G:
        if (sys.startsWith("windows")) {
            for (Path d : drives) {
                Path mine = d.resolve("My Drive");
                if (Files.isDirectory(mine)) add(found, mine, "google", "Google Drive");
            }
        }
        for (String n : new String[]{"My Drive", "Google Drive/My Drive", "Google Drive", "GoogleDrive", "google-drive"}) add(found, home.resolve(n), "google", "Google Drive");
        List<Synced> out = new ArrayList<>();
        Map<String, Integer> count = new LinkedHashMap<>();
        for (var e : found.entrySet()) {
            int n = count.merge(e.getValue()[0], 1, Integer::sum);
            String more = n > 1 ? " (" + e.getKey().getFileName() + ")" : "";
            out.add(new Synced(e.getValue()[0] + (n > 1 ? n : ""), e.getValue()[1] + more, e.getKey()));
        }
        return out;
    }

    private static void add(Map<Path, String[]> found, String path, String id, String label) {
        if (path == null || path.isBlank()) return;
        try {
            add(found, Path.of(path), id, label);
        } catch (java.nio.file.InvalidPathException e) {
            // not a path on this system
        }
    }

    private static void add(Map<Path, String[]> found, Path p, String id, String label) {
        if (!Files.isDirectory(p)) return;
        Path real;
        try {
            real = p.toRealPath();
        } catch (IOException e) {
            real = p.toAbsolutePath().normalize();
        }
        // a folder inside one already found is the same account ("Google Drive" holding "My Drive")
        for (Path k : found.keySet()) if (k.startsWith(real) || real.startsWith(k)) return;
        found.put(real, new String[]{id, label});
    }
}
