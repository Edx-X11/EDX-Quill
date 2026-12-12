package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.io.Json;
import io.github.edxx11.quill.update.Updater;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Asks GitHub whether a newer EDX Quill has been released: one request at most a day, never for development
 * builds. What happens next depends on {@link Settings#updateMode}; {@link io.github.edxx11.quill.update.Updater}
 * does the downloading and installing.
 */
public final class Updates {

    public static final String API = "https://api.github.com/repos/Edx-X11/EDX-Quill/releases/latest";
    public static final String RELEASES = "https://github.com/Edx-X11/EDX-Quill/releases/latest";

    /** A newer release: its version, its page, its downloads and its notes. */
    public record Release(String version, String page, List<Updater.Asset> assets, String notes) {

        public Release(String version, String page) {
            this(version, page, List.of(), "");
        }

        /** The SHA256SUMS file, or null. */
        public Updater.Asset sums() {
            return assets.stream().filter(a -> a.name().equals("SHA256SUMS")).findFirst().orElse(null);
        }
    }

    /** What to do when there's an update: the choices in Help → Updates. */
    public enum Mode {
        AUTO("Install updates automatically", "Downloads updates and installs them when you close EDX Quill."),
        ASK("Ask before installing updates", "Downloads updates, then asks before installing them."),
        NOTIFY("Only tell me about updates", "Says when there's a new version; you download it yourself."),
        OFF("Don't check for updates", "EDX Quill never asks GitHub about new versions.");

        public final String label;
        public final String help;

        Mode(String label, String help) {
            this.label = label;
            this.help = help;
        }

        public static Mode parse(String s) {
            for (Mode m : values()) if (m.name().equalsIgnoreCase(s)) return m;
            return ASK;
        }
    }

    private Updates() {
    }

    /** Compares dotted version numbers: 1.0.12 is newer than 1.0.9. Anything unparseable counts as 0. */
    public static int compare(String a, String b) {
        String[] x = strip(a).split("\\.");
        String[] y = strip(b).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length ? num(x[i]) : 0;
            long q = i < y.length ? num(y[i]) : 0;
            if (p != q) return Long.compare(p, q);
        }
        return 0;
    }

    private static String strip(String v) {
        String s = v == null ? "" : v.strip();
        return s.startsWith("v") || s.startsWith("V") ? s.substring(1) : s;
    }

    private static long num(String s) {
        try {
            return Long.parseLong(s.replaceAll("[^0-9].*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Whether this build should ever check: release builds only, and not when switched off. */
    public static boolean allowed() {
        if (io.github.edxx11.quill.update.Install.detect().storeManaged()) return false;   // a snap from the Snap Store: the store updates it
        return !Main.VERSION.equals("dev") && !Main.VERSION.startsWith("0.") && System.getenv("EDX_QUILL_NO_UPDATE_CHECK") == null;
    }

    /** Reads the newest release from GitHub's answer; empty if it isn't newer than {@code current}. */
    public static Optional<Release> newer(String json, String current) {
        if (!(Json.parse(json) instanceof Map<?, ?> m)) return Optional.empty();
        if (Boolean.TRUE.equals(m.get("draft")) || Boolean.TRUE.equals(m.get("prerelease"))) return Optional.empty();
        String tag = Json.str(m, "tag_name", "");
        String page = Json.str(m, "html_url", RELEASES);
        if (tag.isEmpty() || !(m.get("assets") instanceof List<?> assets) || assets.isEmpty()) return Optional.empty();
        if (compare(tag, current) <= 0) return Optional.empty();
        List<Updater.Asset> list = new java.util.ArrayList<>();
        for (Object o : assets) {
            if (o instanceof Map<?, ?> a && a.get("name") instanceof String n && a.get("browser_download_url") instanceof String u) {
                list.add(new Updater.Asset(n, u, a.get("size") instanceof Number sz ? sz.longValue() : -1));
            }
        }
        return Optional.of(new Release(strip(tag), page, List.copyOf(list), Json.str(m, "body", "")));
    }

    /** Asks GitHub for the newest release. Fails (rather than throwing) if Java can't make web requests at all. */
    public static CompletableFuture<HttpResponse<String>> fetchLatest() {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(API)).timeout(Duration.ofSeconds(12))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "EDX-Quill/" + Main.VERSION).GET().build();
            return client.sendAsync(req, HttpResponse.BodyHandlers.ofString());
        } catch (RuntimeException | LinkageError e) {
            // a Java without its web parts (java.net.http): an update check must never stop EDX Quill working
            return CompletableFuture.failedFuture(e);
        }
    }

    /** Checks in the background. Completes with the newer release, or empty (also on any network trouble). */
    public static CompletableFuture<Optional<Release>> check() {
        return fetchLatest()
                .thenApply(r -> r.statusCode() == 200 ? newer(r.body(), Main.VERSION) : Optional.<Release>empty())
                .exceptionally(e -> Optional.empty());
    }

    /** True if the last automatic check was over a day ago (and records that one happens now). */
    static boolean due(Settings s) {
        long now = System.currentTimeMillis();
        if (now - s.lastUpdateCheck < Duration.ofDays(1).toMillis()) return false;
        s.lastUpdateCheck = now;
        s.save();
        return true;
    }
}
