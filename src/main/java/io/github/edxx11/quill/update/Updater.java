package io.github.edxx11.quill.update;

import io.github.edxx11.quill.Main;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

/**
 * Downloads a new EDX Quill, checks it against the release's SHA256SUMS, and installs it once EDX Quill has
 * closed. Installing happens in a small script started as EDX Quill exits, because a running program can't
 * replace its own files (Windows won't allow it at all). The script waits for EDX Quill to finish, swaps in the
 * new version, keeps the old one until the new one is in place, optionally starts EDX Quill again, and writes
 * what it did to {@code update.log}.
 */
public final class Updater {

    /** A download from a release. */
    public record Asset(String name, String url, long size) {
    }

    /** A downloaded, checked update waiting to be installed. */
    public record Ready(String version, Path file, Install install) {
    }

    /** Only these hosts serve EDX Quill's downloads. */
    private static final List<String> HOSTS = List.of("github.com", "objects.githubusercontent.com",
            "release-assets.githubusercontent.com", "github-releases.githubusercontent.com");

    private Updater() {
    }

    /** Where downloads and the log go. */
    public static Path folder(Path settingsFolder) {
        return settingsFolder.resolve("updates");
    }

    /** The release file that replaces this install, or null if the release has none. */
    public static Asset pick(List<Asset> assets, Install install) {
        return pick(assets, install, install.kind().ending());
    }

    static Asset pick(List<Asset> assets, Install install, String ending) {
        if (ending == null) return null;
        for (Asset a : assets) {
            String n = a.name().toLowerCase(Locale.ROOT);
            if (install.kind() == Install.Kind.WINDOWS_MSI && n.endsWith("portable.zip")) continue;
            if (n.endsWith(ending.toLowerCase(Locale.ROOT))) return a;
        }
        return null;
    }

    /** Reads the checksum for {@code name} from a SHA256SUMS file ("hash  name" lines), or null. */
    public static String sumFor(String sums, String name) {
        for (String line : sums.split("\\R")) {
            String[] p = line.strip().split("\\s+\\*?", 2);
            if (p.length == 2 && p[1].strip().equals(name) && p[0].matches("(?i)[0-9a-f]{64}")) return p[0].toLowerCase(Locale.ROOT);
        }
        return null;
    }

    public static String sha256(Path f) throws IOException {
        try (InputStream in = Files.newInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    static void checkHost(String url) throws IOException {
        URI u = URI.create(url);
        if (!"https".equals(u.getScheme()) || u.getHost() == null || !HOSTS.contains(u.getHost().toLowerCase(Locale.ROOT))) {
            throw new IOException("Refusing to download from " + u.getHost());
        }
    }

    /**
     * Downloads {@code asset}, checks it against the release's SHA256SUMS and keeps it in {@code dir}. An earlier
     * complete download of the same file is reused. Progress goes to {@code progress} as 0 to 1.
     */
    public static Path download(Asset asset, Asset sums, Path dir, DoubleConsumer progress) throws IOException, InterruptedException {
        if (sums == null) throw new IOException("The release has no SHA256SUMS to check the download against.");
        checkHost(asset.url());
        checkHost(sums.url());
        if (asset.name().contains("/") || asset.name().contains("\\") || asset.name().startsWith(".")) throw new IOException("Odd file name " + asset.name());
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        String sumText = client.send(get(sums.url()), HttpResponse.BodyHandlers.ofString()).body();
        String want = sumFor(sumText, asset.name());
        if (want == null) throw new IOException("SHA256SUMS doesn't list " + asset.name() + ".");
        Files.createDirectories(dir);
        Path target = dir.resolve(asset.name());
        if (Files.isRegularFile(target) && want.equals(sha256(target))) return target;
        Path part = dir.resolve(asset.name() + ".part");
        HttpResponse<InputStream> r = client.send(get(asset.url()), HttpResponse.BodyHandlers.ofInputStream());
        if (r.statusCode() != 200) throw new IOException("GitHub answered " + r.statusCode() + " for " + asset.name());
        checkHost(r.uri().toString());
        long total = asset.size() > 0 ? asset.size() : r.headers().firstValueAsLong("content-length").orElse(-1);
        try (InputStream in = r.body(); OutputStream out = Files.newOutputStream(part)) {
            byte[] buf = new byte[1 << 16];
            long got = 0;
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                got += n;
                if (total > 0) progress.accept(Math.min(1.0, got / (double) total));
                if (Thread.interrupted()) throw new InterruptedException();
            }
        }
        String have = sha256(part);
        if (!want.equals(have)) {
            Files.deleteIfExists(part);
            throw new IOException("The download of " + asset.name() + " didn't match its checksum, so it was thrown away.");
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return target;
    }

    private static HttpRequest get(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(10))
                .header("User-Agent", "EDX-Quill/" + Main.VERSION).GET().build();
    }

    /** Removes downloads other than {@code keep} (older updates, broken downloads). */
    public static void tidy(Path dir, Path keep) {
        try (var files = Files.list(dir)) {
            files.filter(f -> !f.equals(keep) && !f.getFileName().toString().startsWith("update.")).forEach(f -> {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // tried
                }
            });
        } catch (IOException ignored) {
            // no folder yet
        }
    }

    /**
     * Starts the script that installs {@code ready} once the process {@code pid} has ended. Returns the log the
     * script writes to; its last line is {@code done} or starts with {@code failed}.
     */
    public static Path startInstaller(Ready ready, long pid, boolean restart, Path dir) throws IOException {
        Files.createDirectories(dir);
        Path log = dir.resolve("update.log");
        Files.writeString(log, "EDX Quill " + Main.VERSION + " → " + ready.version() + " (" + ready.install().kind().label + ")\n", StandardCharsets.UTF_8);
        Install in = ready.install();
        List<String> cmd = new ArrayList<>();
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            Path script = dir.resolve("update.ps1");
            Files.writeString(script, Scripts.WINDOWS, StandardCharsets.UTF_8);
            cmd.addAll(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
                    "-File", script.toString(), "-Kind", in.kind().name(), "-Package", ready.file().toString(),
                    "-Root", in.root().toString(), "-Launcher", String.valueOf(in.launcher()), "-WaitPid", String.valueOf(pid),
                    "-Restart", restart ? "1" : "0", "-Log", log.toString(),
                    "-Java", ProcessHandle.current().info().command().orElse("java")));
        } else {
            Path script = dir.resolve("update.sh");
            Files.writeString(script, Scripts.UNIX, StandardCharsets.UTF_8);
            String java = ProcessHandle.current().info().command().orElse("java");
            // nohup and a background job, so the script outlives EDX Quill and any terminal it was started from
            cmd.addAll(List.of("/bin/sh", "-c", "nohup /bin/sh \"$0\" \"$@\" >/dev/null 2>&1 &", script.toString(),
                    in.kind().name(), ready.file().toString(), in.root().toString(), String.valueOf(in.launcher()),
                    String.valueOf(pid), restart ? "1" : "0", log.toString(), java));
        }
        // the script's own messages go to the log; anything else it prints goes to update.out
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true)
                .redirectOutput(dir.resolve("update.out").toFile());
        pb.environment().remove("APPIMAGE");   // the restarted AppImage sets its own
        pb.start();
        return log;
    }
}
