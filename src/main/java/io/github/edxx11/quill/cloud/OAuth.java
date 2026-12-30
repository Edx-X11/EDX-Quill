package io.github.edxx11.quill.cloud;

import io.github.edxx11.quill.io.Json;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Signing in to a cloud account the way desktop apps should (RFC 8252): the person signs in on the provider's own page
 * in their own browser, and the answer comes back to this computer only, protected by a one-time PKCE key. EDX Quill
 * never sees a password.
 */
public final class OAuth {

    /**
     * What a provider needs.
     *
     * @param clientId     the app's public id with the provider
     * @param clientSecret Google also wants this for desktop apps, though it isn't a secret there; else ""
     * @param port         the port the answer comes back to, or 0 for any (Dropbox needs one fixed in advance)
     */
    public record Provider(String id, URI authorize, URI token, String scope, String clientId, String clientSecret, int port, Map<String, String> extra) {
    }

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NEVER).build();

    private final Provider provider;
    private final Path file;
    private String access;
    private Instant expires = Instant.EPOCH;

    /** @param folder where the sign-in is kept, in a file only this person's account can read */
    public OAuth(Provider provider, Path folder) {
        this.provider = provider;
        this.file = folder.resolve("cloud-accounts.json");
    }

    public boolean configured() {
        return !provider.clientId().isBlank();
    }

    public boolean signedIn() {
        return refreshToken() != null;
    }

    static HttpClient http() {
        return HTTP;
    }

    // ------------------------------------------------------------------------------------- signing in

    /** Opens the provider's page through {@code browser} and waits (up to five minutes) for the person to finish. */
    public void signIn(Consumer<URI> browser) throws IOException, InterruptedException {
        if (!configured()) throw new IOException("This cloud service needs an app key first.");
        String verifier = random(48);
        String state = random(24);
        try (ServerSocket server = new ServerSocket(provider.port(), 4, InetAddress.getLoopbackAddress())) {
            String redirect = "http://" + (provider.port() == 0 && provider.id().equals("google") ? "127.0.0.1" : "localhost") + ":" + server.getLocalPort() + "/";
            Map<String, String> q = new LinkedHashMap<>();
            q.put("client_id", provider.clientId());
            q.put("response_type", "code");
            q.put("redirect_uri", redirect);
            if (!provider.scope().isEmpty()) q.put("scope", provider.scope());
            q.put("state", state);
            q.put("code_challenge", challenge(verifier));
            q.put("code_challenge_method", "S256");
            q.putAll(provider.extra());
            browser.accept(URI.create(provider.authorize() + "?" + form(q)));
            String code = await(server, state);
            Map<String, String> f = new LinkedHashMap<>();
            f.put("grant_type", "authorization_code");
            f.put("code", code);
            f.put("redirect_uri", redirect);
            f.put("code_verifier", verifier);
            Map<?, ?> t = exchange(f);
            String refresh = Json.str(t, "refresh_token", "");
            if (refresh.isEmpty()) throw new IOException("The sign-in didn't allow EDX Quill to stay connected. Try again.");
            keep(refresh);
        }
    }

    private String await(ServerSocket server, String state) throws IOException {
        long end = System.nanoTime() + Duration.ofMinutes(5).toNanos();
        while (true) {
            long left = (end - System.nanoTime()) / 1_000_000;
            if (left <= 0) throw new IOException("The sign-in wasn't finished in time.");
            server.setSoTimeout((int) Math.min(left, 300_000));
            try (Socket s = server.accept()) {
                s.setSoTimeout(5000);
                byte[] buf = new byte[8192];
                int n = 0;
                // only the request line matters: GET /?code=...&state=... HTTP/1.1
                while (n < buf.length) {
                    int r = s.getInputStream().read(buf, n, buf.length - n);
                    if (r < 0) break;
                    n += r;
                    if (new String(buf, 0, n, StandardCharsets.ISO_8859_1).contains("\r\n\r\n")) break;
                }
                String line = new String(buf, 0, n, StandardCharsets.ISO_8859_1).split("\r\n", 2)[0];
                String[] p = line.split(" ");
                Map<String, String> q = p.length > 1 && p[1].contains("?") ? query(p[1].substring(p[1].indexOf('?') + 1)) : Map.of();
                boolean ours = state.equals(q.get("state"));
                boolean ok = ours && q.containsKey("code");
                String said = ok ? "You're connected. You can close this page and go back to EDX Quill." : "EDX Quill wasn't connected. Go back to it and try again.";
                byte[] page = ("<!DOCTYPE html><meta charset=utf-8><title>EDX Quill</title><body style=\"background:#160c12;color:#f1dfe3;font:18px system-ui;display:grid;place-items:center;height:90vh\"><p>"
                        + said + "</p>").getBytes(StandardCharsets.UTF_8);
                s.getOutputStream().write(("HTTP/1.1 " + (ours ? "200 OK" : "404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + page.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                s.getOutputStream().write(page);
                s.getOutputStream().flush();
                if (ok) return q.get("code");
                if (ours) throw new IOException("The sign-in was cancelled.");
                // anything else (a favicon, a stray request) isn't the answer: keep waiting
            } catch (SocketTimeoutException e) {
                // look at the clock again
            }
        }
    }

    private Map<?, ?> exchange(Map<String, String> f) throws IOException, InterruptedException {
        f.put("client_id", provider.clientId());
        if (!provider.clientSecret().isEmpty()) f.put("client_secret", provider.clientSecret());
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(provider.token()).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form(f))).build(), HttpResponse.BodyHandlers.ofString());
        Object o;
        try {
            o = Json.parse(r.body());
        } catch (RuntimeException e) {
            o = null;
        }
        if (!(o instanceof Map<?, ?> m)) throw new IOException("The cloud service's answer made no sense (" + r.statusCode() + ").");
        if (r.statusCode() != 200) {
            if ("invalid_grant".equals(m.get("error"))) {
                signOut();
                throw new IOException("The connection has ended. Connect again.");
            }
            throw new IOException("The cloud service said no: " + Json.str(m, "error_description", Json.str(m, "error", String.valueOf(r.statusCode()))));
        }
        access = Json.str(m, "access_token", "");
        expires = Instant.now().plusSeconds((m.get("expires_in") instanceof Number n ? n.longValue() : 3600) - 60);
        return m;
    }

    /** A token for the next request, renewed when the last one is about to run out. */
    public synchronized String token() throws IOException, InterruptedException {
        if (access != null && Instant.now().isBefore(expires)) return access;
        String refresh = refreshToken();
        if (refresh == null) throw new IOException("Not connected. Connect it in File → Backup and cloud.");
        Map<String, String> f = new LinkedHashMap<>();
        f.put("grant_type", "refresh_token");
        f.put("refresh_token", refresh);
        String newer = Json.str(exchange(f), "refresh_token", "");
        if (!newer.isEmpty() && !newer.equals(refresh)) keep(newer);
        return access;
    }

    /** Forces the next {@link #token} to renew, after a request was turned away. */
    synchronized void expire() {
        expires = Instant.EPOCH;
    }

    // ------------------------------------------------------------------------------------- keeping it

    private static final Object FILE = new Object();

    private Map<String, Object> accounts() {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            if (Files.isRegularFile(file) && Json.parse(Files.readString(file, StandardCharsets.UTF_8)) instanceof Map<?, ?> m) m.forEach((k, v) -> out.put(String.valueOf(k), v));
        } catch (IOException | RuntimeException e) {
            // unreadable: as good as signed out
        }
        return out;
    }

    private String refreshToken() {
        synchronized (FILE) {
            return accounts().get(provider.id()) instanceof String s ? s : null;
        }
    }

    private void keep(String refresh) throws IOException {
        synchronized (FILE) {
            Map<String, Object> m = accounts();
            if (refresh == null) m.remove(provider.id());
            else m.put(provider.id(), refresh);
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling("cloud-accounts.json.tmp");
            Files.deleteIfExists(tmp);
            try {
                Files.createFile(tmp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            } catch (UnsupportedOperationException windows) {
                Files.createFile(tmp);   // %APPDATA% is already private to the person
            }
            Files.writeString(tmp, Json.write(m), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public synchronized void signOut() {
        access = null;
        expires = Instant.EPOCH;
        try {
            keep(null);
        } catch (IOException e) {
            // nothing was kept
        }
    }

    // -------------------------------------------------------------------------------------- small parts

    private static String random(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String form(Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        m.forEach((k, v) -> b.append(b.isEmpty() ? "" : "&").append(enc(k)).append('=').append(enc(v)));
        return b.toString();
    }

    static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static Map<String, String> query(String q) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String p : q.split("&")) {
            int e = p.indexOf('=');
            try {
                if (e > 0) m.put(URLDecoder.decode(p.substring(0, e), StandardCharsets.UTF_8), URLDecoder.decode(p.substring(e + 1), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) {
                // not ours
            }
        }
        return m;
    }
}
