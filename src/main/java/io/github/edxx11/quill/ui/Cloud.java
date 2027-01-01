package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.cloud.Backups;
import io.github.edxx11.quill.cloud.CloudStore;
import io.github.edxx11.quill.cloud.FolderStore;
import io.github.edxx11.quill.cloud.OnlineStore;
import io.github.edxx11.quill.cloud.SyncedFolders;
import io.github.edxx11.quill.cloud.WebDavStore;
import io.github.edxx11.quill.io.QuillJson;
import io.github.edxx11.quill.model.Doc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** The app's backup places and version history, and which of them are switched on. */
final class Cloud {

    private static Cloud current;

    private final Settings settings = Settings.get();
    private final Backups backups = new Backups(settings.backupKeep);
    /** Versions kept on this computer, for File → Version history. */
    private final Backups versions = new Backups(60);
    private final CloudStore history = new FolderStore("history", "This computer", Settings.folder().resolve("history"));
    private List<SyncedFolders.Synced> synced = SyncedFolders.find();
    private List<OnlineStore> online = OnlineStore.all(Settings.folder(), keys());
    /** What last happened at each place, to show in the dialog. */
    private final Map<String, String> news = new ConcurrentHashMap<>();

    static synchronized Cloud get() {
        if (current == null) current = new Cloud();
        return current;
    }

    /** The app keys that came with this copy, with the person's own put over them. */
    private Map<String, String> keys() {
        Map<String, String> k = new LinkedHashMap<>();
        Properties p = new Properties();
        try (InputStream in = Cloud.class.getResourceAsStream("/cloud.properties")) {
            if (in != null) p.load(in);
        } catch (IOException e) {
            // none came with it
        }
        p.forEach((a, v) -> k.put(String.valueOf(a), String.valueOf(v).strip()));
        settings.cloudKeys.forEach((a, v) -> {
            if (!v.isBlank()) k.put(a, v.strip());
        });
        return k;
    }

    /** Looks again for synced folders and keys. */
    void refresh() {
        synced = SyncedFolders.find();
        online = OnlineStore.all(Settings.folder(), keys());
    }

    List<SyncedFolders.Synced> synced() {
        return synced;
    }

    List<OnlineStore> online() {
        return online;
    }

    /** Google, if it's connected. */
    OnlineStore.Google google() {
        for (OnlineStore o : online) if (o instanceof OnlineStore.Google g && g.auth().configured() && g.auth().signedIn()) return g;
        return null;
    }

    CloudStore history() {
        return history;
    }

    static FolderStore store(SyncedFolders.Synced s) {
        return new FolderStore(s.id(), s.label(), s.path().resolve("EDX Quill Backups"));
    }

    boolean on(String id) {
        return settings.backupTo.contains(id);
    }

    void set(String id, boolean on) {
        settings.backupTo.remove(id);
        if (on) settings.backupTo.add(id);
        settings.save();
    }

    /** The WebDAV drive that's been set up, or null. */
    WebDavStore drive() {
        WebDavStore.Account a = WebDavStore.load(Settings.folder());
        try {
            return a == null ? null : new WebDavStore(a);
        } catch (IOException e) {
            return null;
        }
    }

    /** The places that are switched on and can be reached. */
    List<CloudStore> stores() {
        List<CloudStore> out = new ArrayList<>();
        for (SyncedFolders.Synced s : synced) if (on(s.id())) out.add(store(s));
        if (!settings.backupFolder.isBlank() && on("folder")) out.add(new FolderStore("folder", "Your folder", Path.of(settings.backupFolder, "EDX Quill Backups")));
        for (OnlineStore o : online) if (on(o.id()) && o.auth().configured() && o.auth().signedIn()) out.add(o);
        if (on(WebDavStore.ID) && drive() instanceof WebDavStore d) out.add(d);
        return out;
    }

    String news(String id) {
        return news.getOrDefault(id, "");
    }

    /** Backs up a file that was just saved, everywhere that's switched on. */
    void saved(Path file, Doc doc, Consumer<String> note) {
        List<CloudStore> to = stores();
        if (to.isEmpty()) return;
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        backups.copy(dot > 0 ? name.substring(0, dot) : name, QuillJson.write(doc), () -> Files.readAllBytes(file), dot > 0 ? name.substring(dot).toLowerCase(java.util.Locale.ROOT) : ".docx", to, r -> {
            String at = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            if (r.error() != null) {
                news.put(r.store().id(), "Couldn't back up at " + at + ": " + r.error());
                note.accept("Backup to " + r.store().label() + " didn't work: see File → Backup and cloud");
            } else {
                news.put(r.store().id(), "Last backup at " + at);
                if (r.name() != null) note.accept("Saved and backed up to " + r.store().label());
            }
        });
    }

    /** Keeps a version of a document on this computer. */
    void version(Path file, Doc doc) {
        String json = QuillJson.write(doc);
        versions.copy(key(file), json, () -> json.getBytes(StandardCharsets.UTF_8), ".quill.json", List.of(history), r -> {
        });
    }

    /** A history folder's name: the file's, and a few digits of its full path so two "notes.docx" stay apart. */
    static String key(Path file) {
        String full = file.toAbsolutePath().normalize().toString();
        return DocTab.stripExtension(file.getFileName().toString()) + " " + String.format("%08x", full.hashCode());
    }

    /** Lets uploads under way finish before EDX Quill closes. */
    void finish() {
        versions.finish(5);
        backups.finish(30);
    }
}
