package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.io.Json;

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
 * Asks GitHub whether a newer EDX Quill has been released. Nothing is downloaded or installed: EDX Quill only
 * says so and opens the release page if you ask. One request at most a day, and never for development builds.
 */
public final class Updates {

    public static final String API = "https://api.github.com/repos/Edx-X11/EDX-Quill/releases/latest";
    public static final String RELEASES = "https://github.com/Edx-X11/EDX-Quill/releases/latest";

    /** A newer release: its version and where to get it. */
    public record Release(String version, String page) {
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
        return !Main.VERSION.equals("dev") && !Main.VERSION.startsWith("0.") && System.getenv("EDX_QUILL_NO_UPDATE_CHECK") == null;
    }

    /** Reads the newest release from GitHub's answer; empty if it isn't newer than {@code current}. */
    static Optional<Release> newer(String json, String current) {
        if (!(Json.parse(json) instanceof Map<?, ?> m)) return Optional.empty();
        if (Boolean.TRUE.equals(m.get("draft")) || Boolean.TRUE.equals(m.get("prerelease"))) return Optional.empty();
        String tag = Json.str(m, "tag_name", "");
        String page = Json.str(m, "html_url", RELEASES);
        if (tag.isEmpty() || !(m.get("assets") instanceof List<?> assets) || assets.isEmpty()) return Optional.empty();
        return compare(tag, current) > 0 ? Optional.of(new Release(strip(tag), page)) : Optional.empty();
    }

    /** Checks in the background. Completes with the newer release, or empty (also on any network trouble). */
    public static CompletableFuture<Optional<Release>> check() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(API)).timeout(Duration.ofSeconds(12))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "EDX-Quill/" + Main.VERSION).GET().build();
        return client.sendAsync(req, HttpResponse.BodyHandlers.ofString())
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
