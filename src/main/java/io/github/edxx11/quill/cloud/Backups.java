package io.github.edxx11.quill.cloud;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Dated copies of documents in any number of places. Each document has a folder of its own there, holding the newest
 * copies; an unchanged document isn't copied twice. Uploads happen one at a time in the background.
 */
public final class Backups {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss");

    private final int keep;
    private final Map<String, String> last = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "EDX Quill backups");
        t.setDaemon(true);
        return t;
    });

    /** @param keep how many copies of each document to keep in each place */
    public Backups(int keep) {
        this.keep = Math.max(1, keep);
    }

    /** What happened to a backup: {@code error} is null if it worked. */
    public record Result(CloudStore store, String name, String error) {
    }

    /**
     * Copies a document to every store, then tells {@code done} about each.
     *
     * @param contents what the document says, to tell whether it changed: the file itself differs each time it's
     *                 written, because it holds the time
     * @param data     makes the file; called in the background
     */
    public void copy(String document, String contents, Callable<byte[]> data, String extension, List<? extends CloudStore> stores, Consumer<Result> done) {
        byte[][] made = new byte[1][];   // the file is made once, by the first store that needs it
        for (CloudStore s : stores) {
            worker.execute(() -> {
                try {
                    if (made[0] == null) made[0] = data.call();
                    done.accept(new Result(s, copyNow(document, contents, made[0], extension, s, LocalDateTime.now()), null));
                } catch (Exception e) {
                    done.accept(new Result(s, null, e.getMessage() == null ? e.toString() : e.getMessage()));
                }
            });
        }
    }

    /** Makes one copy now. Returns its name, or null if the last copy there is already the same. */
    public String copyNow(String document, String contents, byte[] data, String extension, CloudStore store, LocalDateTime when) throws IOException {
        String folder = safe(document);
        String key = store.id() + "/" + folder;
        String hash = hash(contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (hash.equals(last.get(key))) return null;
        String name = folder + " " + STAMP.format(when) + extension;
        store.put(folder, name, data);
        last.put(key, hash);
        List<CloudStore.Item> copies = copies(folder, store);
        for (CloudStore.Item old : copies.subList(Math.min(keep, copies.size()), copies.size())) store.delete(old);
        return name;
    }

    /** A document's copies in a store, newest first (their names say when). Files EDX Quill didn't name are left out. */
    public static List<CloudStore.Item> copies(String document, CloudStore store) throws IOException {
        String folder = safe(document);
        List<CloudStore.Item> out = new ArrayList<>();
        for (CloudStore.Item i : store.list(folder)) if (!i.folder() && when(i.name()) != null) out.add(i);
        out.sort(Comparator.comparing((CloudStore.Item i) -> when(i.name())).reversed());
        return out;
    }

    /** The date in a copy's name, or null. */
    public static LocalDateTime when(String name) {
        var m = java.util.regex.Pattern.compile("(\\d{4}-\\d\\d-\\d\\d \\d\\d\\.\\d\\d\\.\\d\\d)\\.[a-z.]+$").matcher(name);
        try {
            return m.find() ? LocalDateTime.parse(m.group(1), STAMP) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Waits for uploads under way, so closing EDX Quill doesn't cut one off. */
    public boolean finish(long seconds) {
        worker.shutdown();
        try {
            return worker.awaitTermination(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    static String safe(String s) {
        String n = s.replaceAll("[\\\\/:*?\"<>|#%\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip();
        while (n.startsWith(".") || n.endsWith(".")) n = n.startsWith(".") ? n.substring(1).strip() : n.substring(0, n.length() - 1).strip();
        if (n.length() > 80) n = n.substring(0, 80).strip();
        return n.isEmpty() ? "Document" : n;
    }

    private static String hash(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
