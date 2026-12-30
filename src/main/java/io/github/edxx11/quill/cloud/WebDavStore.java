package io.github.edxx11.quill.cloud;

import io.github.edxx11.quill.io.Json;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Backups on an EDX Drive, a NAS, Nextcloud or anything else that speaks WebDAV. */
public final class WebDavStore implements CloudStore {

    public static final String ID = "webdav";
    private static final String TOP = "EDX Quill Backups";

    /**
     * How to reach it.
     *
     * @param trust the SHA-256 fingerprint of a certificate nobody vouches for that the person accepted, or ""
     */
    public record Account(String url, String user, String password, String trust) {
    }

    /** The server's certificate isn't vouched for by anyone, as is usual at home: the person should compare it. */
    public static final class Stranger extends IOException {
        private static final long serialVersionUID = 1L;
        public final String fingerprint;

        Stranger(String fingerprint) {
            super("Nobody vouches for that server's certificate.");
            this.fingerprint = fingerprint;
        }
    }

    private final Account account;
    private final URI base;
    private final HttpClient web;

    public WebDavStore(Account a) throws IOException {
        account = a;
        URI u;
        try {
            u = URI.create(a.url().strip());
        } catch (IllegalArgumentException e) {
            throw new IOException("That address can't be read. It should look like https://192.168.1.20:8443/dav/");
        }
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
        boolean here = "127.0.0.1".equals(u.getHost()) || "localhost".equals(u.getHost());
        if (u.getHost() == null || u.getUserInfo() != null || !(scheme.equals("https") || scheme.equals("http") && here)) {
            throw new IOException("The address should start with https:// so that your password and documents are encrypted on the way.");
        }
        String s = a.url().strip();
        int cut = s.indexOf('?') >= 0 ? s.indexOf('?') : s.indexOf('#');
        if (cut >= 0) s = s.substring(0, cut);
        base = URI.create(s.endsWith("/") ? s : s + "/");
        try {
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(null, new TrustManager[]{new Trust(a.trust())}, null);
            web = HttpClient.newBuilder().sslContext(tls).version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(12))
                    .followRedirects(HttpClient.Redirect.NEVER).build();   // the password goes nowhere nobody agreed to
        } catch (GeneralSecurityException e) {
            throw new IOException("This Java can't make a safe connection: " + e.getMessage(), e);
        }
    }

    /** Trusts what the system does, and one certificate more that the person compared by eye. */
    private static final class Trust extends X509ExtendedTrustManager {
        private final X509ExtendedTrustManager usual;
        private final String accepted;

        Trust(String accepted) throws GeneralSecurityException {
            this.accepted = accepted == null ? "" : accepted;
            TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            f.init((KeyStore) null);
            X509ExtendedTrustManager found = null;
            for (TrustManager t : f.getTrustManagers()) if (t instanceof X509ExtendedTrustManager x) found = x;
            if (found == null) throw new GeneralSecurityException("no trusted certificates");
            usual = found;
        }

        private interface Check {
            void run() throws CertificateException;
        }

        private void check(X509Certificate[] chain, Check c) throws CertificateException {
            String mine = fingerprint(chain[0]);
            if (mine.equalsIgnoreCase(accepted)) return;
            try {
                c.run();
            } catch (CertificateException e) {
                throw new CertificateException("stranger " + mine, e);
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] c, String t, SSLEngine e) throws CertificateException {
            check(c, () -> usual.checkServerTrusted(c, t, e));
        }

        @Override
        public void checkServerTrusted(X509Certificate[] c, String t, Socket s) throws CertificateException {
            check(c, () -> usual.checkServerTrusted(c, t, s));
        }

        @Override
        public void checkServerTrusted(X509Certificate[] c, String t) throws CertificateException {
            check(c, () -> usual.checkServerTrusted(c, t));
        }

        @Override
        public void checkClientTrusted(X509Certificate[] c, String t, SSLEngine e) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] c, String t, Socket s) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] c, String t) throws CertificateException {
            throw new CertificateException("not a server");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return usual.getAcceptedIssuers();
        }
    }

    /** A certificate's SHA-256 in pairs, the way browsers and EDX Drive show it. */
    static String fingerprint(X509Certificate c) throws CertificateException {
        try {
            return HexFormat.ofDelimiter(":").withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(c.getEncoded()));
        } catch (GeneralSecurityException e) {
            throw new CertificateException(e);
        }
    }

    // ------------------------------------------------------------------------------------- remembering

    /** The saved account, or null. */
    public static Account load(Path folder) {
        try {
            Path f = folder.resolve("webdav.json");
            if (!Files.isRegularFile(f) || !(Json.parse(Files.readString(f)) instanceof Map<?, ?> m)) return null;
            return new Account(Json.str(m, "url", ""), Json.str(m, "user", ""), Json.str(m, "password", ""), Json.str(m, "trust", ""));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Saves an account where only this person can read it, or forgets it if it's null. */
    public static void save(Path folder, Account a) throws IOException {
        Path f = folder.resolve("webdav.json");
        if (a == null) {
            Files.deleteIfExists(f);
            return;
        }
        Files.createDirectories(folder);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("url", a.url());
        m.put("user", a.user());
        m.put("password", a.password());
        m.put("trust", a.trust());
        Path tmp = folder.resolve("webdav.json.tmp");
        Files.deleteIfExists(tmp);
        try {
            Files.createFile(tmp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException windows) {
            Files.createFile(tmp);   // the settings folder is private there already
        }
        Files.writeString(tmp, Json.write(m), StandardCharsets.UTF_8);
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Checks an account works, by making the backup folder. Gives back the account to keep. */
    public static Account connect(Account a) throws IOException {
        WebDavStore s = new WebDavStore(a);
        List<Item> top = s.entries("");
        // the top of an EDX Drive is a list of its locations, and files go in one of those
        if (s.base.getPath().matches("(?i)/dav/?")) {
            Item first = top.stream().filter(Item::folder).findFirst().orElseThrow(() -> new IOException("That EDX Drive has no location you can use."));
            a = new Account(s.base + segment(first.name()) + "/", a.user(), a.password(), a.trust());
            s = new WebDavStore(a);
        }
        s.folder("");
        return a;
    }

    // ----------------------------------------------------------------------------------------- the store

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return (base.getPath().startsWith("/dav/") ? "EDX Drive" : "WebDAV") + " on " + base.getHost();
    }

    static String segment(String s) {
        StringBuilder b = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (x & 0xFF);
            if (c < 128 && (Character.isLetterOrDigit(c) || "-._~".indexOf(c) >= 0)) b.append(c);
            else b.append('%').append(HexFormat.of().withUpperCase().toHexDigits(x));
        }
        return b.toString();
    }

    private URI at(String... parts) throws IOException {
        StringBuilder b = new StringBuilder(base.toString());
        for (String p : parts) {
            for (String s : p.split("/")) {
                if (s.isEmpty()) continue;
                if (s.equals("..") || s.equals(".")) throw new IOException("That folder is outside the backups.");
                if (b.charAt(b.length() - 1) != '/') b.append('/');
                b.append(segment(s));
            }
        }
        return URI.create(b.toString());
    }

    private HttpResponse<byte[]> send(String method, URI u, byte[] body, String... headers) throws IOException {
        HttpRequest.Builder r = HttpRequest.newBuilder(u).timeout(Duration.ofMinutes(5))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
        if (!account.user().isEmpty()) {
            r.header("Authorization", "Basic " + Base64.getEncoder().encodeToString((account.user() + ":" + account.password()).getBytes(StandardCharsets.UTF_8)));
        }
        if (headers.length > 0) r.headers(headers);
        HttpResponse<byte[]> a;
        try {
            a = web.send(r.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped.");
        } catch (IOException e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t.getMessage() != null && t.getMessage().startsWith("stranger ")) throw new Stranger(t.getMessage().substring(9));
            }
            throw new IOException("The drive can't be reached. Is it on, and are you on the same network?", e);
        }
        if (a.statusCode() == 401) throw new IOException("The drive didn't accept that name and password. With two-step sign-in, it needs an app password.");
        if (a.statusCode() == 403) throw new IOException("You aren't allowed to change files there.");
        if (a.statusCode() == 507) throw new IOException("The drive is full.");
        return a;
    }

    private static final byte[] ASK = "<?xml version=\"1.0\" encoding=\"utf-8\"?><propfind xmlns=\"DAV:\"><prop><resourcetype/><getcontentlength/><getlastmodified/></prop></propfind>"
            .getBytes(StandardCharsets.UTF_8);

    /** What's in a folder below the address, or nothing if it isn't there. */
    private List<Item> entries(String path) throws IOException {
        String u = at(path).toString();
        URI folder = URI.create(u.endsWith("/") ? u : u + "/");
        HttpResponse<byte[]> a = send("PROPFIND", folder, ASK, "Depth", "1", "Content-Type", "application/xml");
        if (a.statusCode() == 404) return List.of();
        if (a.statusCode() != 207) throw new IOException("There's no WebDAV drive at that address (it said " + a.statusCode() + ").");
        List<Item> out = new ArrayList<>();
        String top = trim(folder.getPath());
        try {
            XMLInputFactory f = XMLInputFactory.newFactory();
            f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            try {
                f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            } catch (IllegalArgumentException ignored) {
                // DTDs are off already
            }
            XMLStreamReader x = f.createXMLStreamReader(new ByteArrayInputStream(a.body()));
            String href = null;
            boolean dir = false;
            long size = 0;
            Instant when = Instant.EPOCH;
            while (x.hasNext()) {
                int ev = x.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    switch (x.getLocalName()) {
                        case "response" -> {
                            href = null;
                            dir = false;
                            size = 0;
                            when = Instant.EPOCH;
                        }
                        case "href" -> href = x.getElementText().strip();
                        case "collection" -> dir = true;
                        case "getcontentlength" -> {
                            String n = x.getElementText().strip();
                            if (n.matches("\\d{1,18}")) size = Long.parseLong(n);
                        }
                        case "getlastmodified" -> {
                            try {
                                when = Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(x.getElementText().strip()));
                            } catch (RuntimeException e) {
                                // a date nobody can read: the copy's name has one too
                            }
                        }
                        default -> {
                        }
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("response") && href != null) {
                    String p = trim(folder.resolve(href).getPath());
                    int cut = p.lastIndexOf('/');
                    // only what's straight inside: nothing from elsewhere, whatever the server says
                    if (cut >= 0 && p.substring(0, cut).equals(top)) {
                        String name = p.substring(cut + 1);
                        if (!name.isEmpty()) out.add(new Item(path.isEmpty() ? name : path + "/" + name, name, dir, size, when));
                    }
                }
            }
        } catch (XMLStreamException | IllegalArgumentException e) {
            throw new IOException("The drive's answer can't be read.", e);
        }
        return out;
    }

    private static String trim(String p) {
        String s = p;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private String path(String folder) {
        return folder.isEmpty() ? TOP : TOP + "/" + folder;
    }

    private void folder(String folder) throws IOException {
        for (String p : folder.isEmpty() ? new String[]{TOP} : new String[]{TOP, path(folder)}) {
            int c = send("MKCOL", at(p), null).statusCode();
            if (c != 201 && c != 200 && c != 405) throw new IOException("The backup folder couldn't be made (it said " + c + ").");   // 405: it's there
        }
    }

    @Override
    public List<Item> list(String folder) throws IOException {
        return entries(path(folder));
    }

    @Override
    public void put(String folder, String name, byte[] data) throws IOException {
        URI u = at(path(folder), name);
        int c = send("PUT", u, data, "Content-Type", "application/octet-stream").statusCode();
        if (c == 404 || c == 409) {
            folder(folder);
            c = send("PUT", u, data, "Content-Type", "application/octet-stream").statusCode();
        }
        if (c / 100 != 2) throw new IOException("The drive wouldn't take the file (it said " + c + ").");
    }

    @Override
    public byte[] get(Item item) throws IOException {
        HttpResponse<byte[]> a = send("GET", at(item.id()), null);
        if (a.statusCode() != 200) throw new IOException("That version isn't there any more.");
        return a.body();
    }

    @Override
    public void delete(Item item) throws IOException {
        int c = send("DELETE", at(item.id()), null).statusCode();
        if (c / 100 != 2 && c != 404) throw new IOException("An old copy couldn't be deleted (it said " + c + ").");
    }
}
