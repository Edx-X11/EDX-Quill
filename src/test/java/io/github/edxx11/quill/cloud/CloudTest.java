package io.github.edxx11.quill.cloud;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.edxx11.quill.io.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.*;

/** Backups against real folders and stand-ins for the three cloud services' APIs. */
class CloudTest {

    @TempDir
    Path tmp;

    private static Map<String, String> query(String q) {
        Map<String, String> m = new HashMap<>();
        if (q != null) for (String p : q.split("&")) m.put(URLDecoder.decode(p.substring(0, p.indexOf('=')), StandardCharsets.UTF_8), URLDecoder.decode(p.substring(p.indexOf('=') + 1), StandardCharsets.UTF_8));
        return m;
    }

    private static void reply(HttpExchange x, int code, byte[] body) throws IOException {
        x.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        if (body.length > 0) x.getResponseBody().write(body);
        x.close();
    }

    private static void reply(HttpExchange x, Object json) throws IOException {
        reply(x, 200, Json.write(json).getBytes(StandardCharsets.UTF_8));
    }

    private interface Handler {
        void handle(HttpExchange x, String base) throws IOException;
    }

    private static HttpServer serve(Handler h) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        s.createContext("/", x -> {
            try {
                h.handle(x, base);
            } catch (RuntimeException | AssertionError e) {
                reply(x, 599, e.toString().getBytes(StandardCharsets.UTF_8));
            }
        });
        s.start();
        return s;
    }

    private static String base(HttpServer s) {
        return "http://127.0.0.1:" + s.getAddress().getPort();
    }

    /** A provider's sign-in and token pages. Tokens are "t1", "t2"...; only the newest works. */
    private static final class Accounts {
        String challenge;
        int tokens;

        boolean handle(HttpExchange x) throws IOException {
            if (!x.getRequestURI().getPath().equals("/token")) return false;
            Map<String, String> f = query(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if ("authorization_code".equals(f.get("grant_type"))) {
                if (!"the code".equals(f.get("code")) || !OAuth.challenge(f.get("code_verifier")).equals(challenge)) {
                    reply(x, 400, "{\"error\":\"invalid_grant\"}".getBytes(StandardCharsets.UTF_8));
                    return true;
                }
            } else if (!"keep me".equals(f.get("refresh_token"))) {
                reply(x, 400, "{\"error\":\"invalid_grant\"}".getBytes(StandardCharsets.UTF_8));
                return true;
            }
            reply(x, Map.of("access_token", "t" + ++tokens, "refresh_token", "keep me", "expires_in", 3600));
            return true;
        }

        void check(HttpExchange x) {
            assertEquals("Bearer t" + tokens, x.getRequestHeaders().getFirst("Authorization"));
        }

        /** Stands in for the person's browser: signs in and is sent back. */
        void browser(URI page) {
            Map<String, String> q = query(page.getRawQuery());
            assertEquals("S256", q.get("code_challenge_method"));
            challenge = q.get("code_challenge");
            try {
                HttpClient c = HttpClient.newHttpClient();
                String back = q.get("redirect_uri").replace("localhost", "127.0.0.1");
                // a stray request and a forged answer must not count
                assertEquals(404, c.send(HttpRequest.newBuilder(URI.create(back + "favicon.ico")).build(), HttpResponse.BodyHandlers.ofString()).statusCode());
                assertEquals(404, c.send(HttpRequest.newBuilder(URI.create(back + "?code=evil&state=guess")).build(), HttpResponse.BodyHandlers.ofString()).statusCode());
                var r = c.send(HttpRequest.newBuilder(URI.create(back + "?state=" + q.get("state") + "&code=the%20code")).build(), HttpResponse.BodyHandlers.ofString());
                assertTrue(r.body().contains("You're connected"));
            } catch (IOException | InterruptedException e) {
                throw new AssertionError(e);
            }
        }
    }

    private OAuth auth(HttpServer s, Accounts a) throws Exception {
        OAuth o = new OAuth(new OAuth.Provider("test", URI.create(base(s) + "/authorize"), URI.create(base(s) + "/token"), "files", "app", "", 0, Map.of()), tmp.resolve("home"));
        assertFalse(o.signedIn());
        Thread[] browser = new Thread[1];
        o.signIn(u -> {
            browser[0] = new Thread(() -> a.browser(u));
            browser[0].start();
        });
        browser[0].join();
        assertTrue(o.signedIn());
        return o;
    }

    /** The same story for every store: copies are made, listed newest first, thinned out, read back. */
    private static void exercise(CloudStore store) throws IOException {
        Backups b = new Backups(3);
        LocalDateTime t = LocalDateTime.of(2026, 12, 29, 20, 0, 0);
        assertEquals(List.of(), Backups.copies("It's a “report”: 50%", store));
        for (int i = 0; i < 5; i++) {
            assertNotNull(b.copyNow("It's a “report”: 50%", "text " + i, ("version " + i).getBytes(StandardCharsets.UTF_8), ".docx", store, t.plusMinutes(i)));
        }
        assertNull(b.copyNow("It's a “report”: 50%", "text 4", "written again".getBytes(StandardCharsets.UTF_8), ".docx", store, t.plusHours(1)), "nothing changed: no new copy");
        List<CloudStore.Item> copies = Backups.copies("It's a “report”: 50%", store);
        assertEquals(3, copies.size());
        assertEquals("It's a “report” 50 2026-12-29 20.04.00.docx", copies.getFirst().name());
        assertEquals("version 4", new String(store.get(copies.getFirst()), StandardCharsets.UTF_8));
        assertEquals("version 2", new String(store.get(copies.getLast()), StandardCharsets.UTF_8));
        store.put("It's a “report” 50", copies.getFirst().name(), "replaced".getBytes(StandardCharsets.UTF_8));
        copies = Backups.copies("It's a “report”: 50%", store);
        assertEquals(3, copies.size());
        assertEquals("replaced", new String(store.get(copies.getFirst()), StandardCharsets.UTF_8));
        List<CloudStore.Item> top = store.list("");
        assertEquals(1, top.size());
        assertTrue(top.getFirst().folder());
    }

    @Test
    void folders() throws IOException {
        FolderStore s = new FolderStore("x", "X", tmp.resolve("Sync/EDX Quill Backups"));
        exercise(s);
        assertThrows(IOException.class, () -> s.put("../../out", "x.docx", new byte[1]));
    }

    @Test
    void googleDrive() throws Exception {
        Accounts a = new Accounts();
        record F(String id, String name, String parent, boolean folder, byte[] data) {
        }
        Map<String, F> files = new LinkedHashMap<>();
        HttpServer s = serve((x, base) -> {
            if (a.handle(x)) return;
            a.check(x);
            String p = x.getRequestURI().getPath();
            Map<String, String> q = query(x.getRequestURI().getRawQuery());
            if (p.equals("/drive/v3/files") && x.getRequestMethod().equals("GET")) {
                var name = java.util.regex.Pattern.compile("name = '((?:[^'\\\\]|\\\\.)*)'").matcher(q.get("q"));
                String want = name.find() ? name.group(1).replace("\\'", "'") : null;
                var in = java.util.regex.Pattern.compile("'([^']*)' in parents").matcher(q.get("q"));
                assertTrue(in.find());
                boolean onlyFolders = q.get("q").contains("mimeType = ");
                List<Object> out = new ArrayList<>();
                for (F f : files.values()) {
                    if (!f.parent().equals(in.group(1)) || want != null && (!f.name().equals(want) || f.folder() != onlyFolders)) continue;
                    out.add(Map.of("id", f.id(), "name", f.name(), "mimeType", f.folder() ? "application/vnd.google-apps.folder" : "x/y", "size", "" + f.data().length, "modifiedTime", "2026-12-29T20:00:00Z"));
                }
                reply(x, Map.of("files", out));
            } else if (p.equals("/drive/v3/files")) {
                Map<?, ?> m = (Map<?, ?>) Json.parse(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String id = "d" + files.size();
                files.put(id, new F(id, (String) m.get("name"), m.get("parents") instanceof List<?> l ? (String) l.getFirst() : "root", true, new byte[0]));
                reply(x, Map.of("id", id));
            } else if (p.startsWith("/upload/drive/v3/files")) {
                String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String b = "--" + x.getRequestHeaders().getFirst("Content-Type").replaceFirst(".*boundary=", "");
                String[] parts = body.split(java.util.regex.Pattern.quote(b));
                Map<?, ?> m = (Map<?, ?>) Json.parse(parts[1].split("\r\n\r\n", 2)[1]);
                String data = parts[2].split("\r\n\r\n", 2)[1].replaceFirst("\r\n$", "");
                boolean update = x.getRequestMethod().equals("PATCH");
                String id = update ? p.substring(p.lastIndexOf('/') + 1) : "f" + files.size() + System.nanoTime();
                files.put(id, new F(id, (String) m.get("name"), update ? files.get(id).parent() : (String) ((List<?>) m.get("parents")).getFirst(), false, data.getBytes(StandardCharsets.UTF_8)));
                reply(x, Map.of("id", id));
            } else if (x.getRequestMethod().equals("DELETE")) {
                files.remove(p.substring(p.lastIndexOf('/') + 1));
                reply(x, 204, new byte[0]);
            } else {
                assertEquals("media", q.get("alt"));
                reply(x, 200, files.get(p.substring(p.lastIndexOf('/') + 1)).data());
            }
        });
        try {
            var store = new OnlineStore.Google(auth(s, a), Map.of("api", base(s)));
            // everything goes in one folder of ours
            exercise(store);
            assertEquals(1, files.values().stream().filter(f -> f.parent().equals("root")).count());
        } finally {
            s.stop(0);
        }
    }

    @Test
    void googleDocs() throws Exception {
        Accounts a = new Accounts();
        String gdoc = "application/vnd.google-apps.document";
        String word = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        Map<String, Map<String, Object>> docs = new LinkedHashMap<>();
        Map<String, byte[]> data = new HashMap<>();
        Map<String, String[]> sessions = new HashMap<>();
        int[] stumble = {0};
        boolean[] stranger = {false};
        HttpServer s = serve((x, base) -> {
            if (a.handle(x)) return;
            a.check(x);
            String p = x.getRequestURI().getPath();
            Map<String, String> q = query(x.getRequestURI().getRawQuery());
            byte[] body = x.getRequestBody().readAllBytes();
            if (p.startsWith("/upload/drive/v3/files")) {
                String id = p.length() > 23 ? p.substring(23) : null;
                assertEquals(id == null ? "POST" : "PATCH", x.getRequestMethod());
                Map<?, ?> m;
                byte[] sent = null;
                if (q.get("uploadType").equals("multipart")) {
                    assertTrue(body.length < 5 << 20, "Google takes no more than 5 MB this way");
                    String[] parts = new String(body, StandardCharsets.ISO_8859_1).split("--" + java.util.regex.Pattern.quote(x.getRequestHeaders().getFirst("Content-Type").replaceFirst(".*boundary=", "")));
                    m = (Map<?, ?>) Json.parse(new String(parts[1].split("\r\n\r\n", 2)[1].getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
                    assertTrue(parts[2].contains("Content-Type: " + word));
                    sent = parts[2].split("\r\n\r\n", 2)[1].replaceFirst("\r\n$", "").getBytes(StandardCharsets.ISO_8859_1);
                } else {
                    m = (Map<?, ?>) Json.parse(new String(body, StandardCharsets.UTF_8));
                    assertEquals(word, x.getRequestHeaders().getFirst("X-Upload-Content-Type"));
                }
                if (id == null) {
                    assertEquals(gdoc, m.get("mimeType"), "otherwise it stays a Word file");
                    id = "doc" + (docs.size() + sessions.size());
                }
                if (sent == null) {
                    sessions.put("s" + sessions.size(), new String[]{id, (String) m.get("name"), x.getRequestHeaders().getFirst("X-Upload-Content-Length")});
                    x.getResponseHeaders().add("Location", (stranger[0] ? "http://elsewhere.example" : base) + "/session/s" + (sessions.size() - 1));
                    reply(x, 200, new byte[0]);
                    return;
                }
                keep(docs, id, (String) m.get("name"), gdoc);
                data.put(id, sent);
                reply(x, docs.get(id));
            } else if (p.startsWith("/session/")) {
                if (stumble[0]-- > 0) {
                    reply(x, 503, new byte[0]);
                    return;
                }
                String[] to = sessions.get(p.substring(9));
                assertEquals(to[2], "" + body.length);
                keep(docs, to[0], to[1], gdoc);
                data.put(to[0], body);
                reply(x, docs.get(to[0]));
            } else if (p.equals("/drive/v3/files")) {
                assertTrue(q.get("q").contains("mimeType = '" + gdoc + "'"));
                reply(x, Map.of("files", List.copyOf(docs.values())));
            } else if (p.endsWith("/export")) {
                assertEquals(word, q.get("mimeType"));
                reply(x, 200, data.get(p.split("/")[4]));
            } else if (docs.containsKey(p.split("/")[4])) reply(x, docs.get(p.split("/")[4]));
            else reply(x, 404, new byte[0]);
        });
        try {
            var g = new OnlineStore.Google(auth(s, a), Map.of("api", base(s)));
            assertEquals(List.of(), g.documents());
            byte[] small = {0, (byte) 200, 13, 10, 45, 45, 7};
            var one = g.make("It's “one”", small);
            assertEquals("It's “one”", one.name());
            assertEquals("Maddie", one.by());
            assertEquals("https://docs.google.com/document/d/" + one.id() + "/edit", one.link());
            assertArrayEquals(small, g.word(one.id()));
            byte[] big = new byte[6 << 20];
            new java.util.Random(1).nextBytes(big);
            stumble[0] = 1;
            assertEquals(one.id(), g.replace(one.id(), big).id());
            assertArrayEquals(big, g.word(one.id()), "a big one, though Google stumbled half-way");
            assertEquals("It's “one”", g.document(one.id()).name(), "it keeps its name");
            assertEquals(1, g.documents().size());
            g.make("two", big);
            assertEquals(2, g.documents().size());
            docs.get(one.id()).put("trashed", true);
            assertNull(g.document(one.id()), "in the bin");
            assertNull(g.document("nobody's"));
            stranger[0] = true;
            assertThrows(IOException.class, () -> g.make("three", big), "the token goes to Google only");
        } finally {
            s.stop(0);
        }
    }

    private static void keep(Map<String, Map<String, Object>> docs, String id, String name, String type) {
        Map<String, Object> m = docs.computeIfAbsent(id, k -> new HashMap<>(Map.of("id", id, "mimeType", type, "trashed", false, "lastModifyingUser", Map.of("displayName", "Maddie"))));
        if (name != null) m.put("name", name);
        m.put("modifiedTime", "2027-01-01T20:00:00.123Z");
    }

    @Test
    void oneDrive() throws Exception {
        Accounts a = new Accounts();
        Map<String, byte[]> files = new TreeMap<>();
        int[] busy = {0};
        HttpServer s = serve((x, base) -> {
            if (a.handle(x)) return;
            String p = x.getRequestURI().getPath();
            if (p.startsWith("/elsewhere/")) {
                assertNull(x.getRequestHeaders().getFirst("Authorization"), "the token stays with Microsoft");
                reply(x, 200, files.get(p.substring(11)));
                return;
            }
            a.check(x);
            if (busy[0]++ == 1) {
                x.getResponseHeaders().add("Retry-After", "0");
                reply(x, 429, new byte[0]);
                return;
            }
            String root = "/me/drive/special/approot";
            if (x.getRequestMethod().equals("PUT")) {
                files.put(p.substring(root.length() + 2, p.length() - ":/content".length()), x.getRequestBody().readAllBytes());
                reply(x, Map.of("id", "x"));
            } else if (p.startsWith(root)) {
                String in = p.equals(root + "/children") ? "" : p.substring(root.length() + 2, p.length() - ":/children".length()).replaceAll("/$", "") + "/";
                List<Object> out = new ArrayList<>();
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (String f : files.keySet()) {
                    if (!f.startsWith(in)) continue;
                    String rest = f.substring(in.length());
                    boolean dir = rest.contains("/");
                    String n = dir ? rest.substring(0, rest.indexOf('/')) : rest;
                    if (!seen.add(n)) continue;
                    Map<String, Object> m = new HashMap<>(Map.of("id", java.util.HexFormat.of().formatHex((in + n).getBytes(StandardCharsets.UTF_8)), "name", n, "size", 5, "lastModifiedDateTime", "2026-12-29T20:00:00Z"));
                    if (dir) m.put("folder", Map.of());
                    out.add(m);
                }
                if (out.isEmpty() && !in.isEmpty()) reply(x, 404, new byte[0]);
                else reply(x, Map.of("value", out));
            } else {
                String id = p.split("/")[4];
                String name = new String(java.util.HexFormat.of().parseHex(id), StandardCharsets.UTF_8);
                if (x.getRequestMethod().equals("DELETE")) {
                    files.remove(name);
                    reply(x, 204, new byte[0]);
                } else {
                    x.getResponseHeaders().add("Location", base + "/elsewhere/" + OAuth.enc(name));
                    reply(x, 302, new byte[0]);
                }
            }
        });
        try {
            exercise(new OnlineStore.OneDrive(auth(s, a), Map.of("api", base(s))));
        } finally {
            s.stop(0);
        }
    }

    @Test
    void dropbox() throws Exception {
        Accounts a = new Accounts();
        Map<String, byte[]> files = new TreeMap<>();
        HttpServer s = serve((x, base) -> {
            if (a.handle(x)) return;
            a.check(x);
            String p = x.getRequestURI().getPath().replace("/2/files/", "");
            byte[] body = x.getRequestBody().readAllBytes();
            String h = x.getRequestHeaders().getFirst("Dropbox-API-Arg");
            Map<?, ?> m = (Map<?, ?>) Json.parse(h != null ? h : new String(body, StandardCharsets.UTF_8));
            String path = (String) m.get("path");
            switch (p) {
                case "upload" -> {
                    files.put(path, body);
                    reply(x, Map.of("name", path));
                }
                case "download" -> reply(x, 200, files.get(path));
                case "delete_v2" -> {
                    files.remove(path);
                    reply(x, Map.of());
                }
                default -> {
                    List<Object> out = new ArrayList<>();
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (String f : files.keySet()) {
                        if (!f.startsWith(path + "/")) continue;
                        String rest = f.substring(path.length() + 1);
                        boolean dir = rest.contains("/");
                        String n = dir ? rest.substring(0, rest.indexOf('/')) : rest;
                        if (seen.add(n)) out.add(Map.of(".tag", dir ? "folder" : "file", "name", n, "path_lower", path + "/" + n, "size", 5, "server_modified", "2026-12-29T20:00:00Z"));
                    }
                    if (out.isEmpty() && !path.isEmpty()) reply(x, 409, "{\"error_summary\":\"path/not_found\"}".getBytes(StandardCharsets.UTF_8));
                    else reply(x, Map.of("entries", out, "has_more", false));
                }
            }
        });
        try {
            exercise(new OnlineStore.Dropbox(auth(s, a), Map.of("api", base(s), "content", base(s))));
        } finally {
            s.stop(0);
        }
    }

    @Test
    void signInIsKeptPrivatelyAndEnds() throws Exception {
        Accounts a = new Accounts();
        HttpServer s = serve((x, base) -> a.handle(x));
        try {
            OAuth o = auth(s, a);
            Path f = tmp.resolve("home/cloud-accounts.json");
            assertTrue(Files.readString(f).contains("keep me"));
            assertFalse(Files.readString(f).contains("\"t1\""), "short-lived tokens aren't written down");
            if (!System.getProperty("os.name").startsWith("Windows")) assertEquals("[OWNER_READ, OWNER_WRITE]", new java.util.TreeSet<>(Files.getPosixFilePermissions(f)).toString());
            assertEquals("t1", o.token());
            o.expire();
            assertEquals("t2", o.token());
            o.signOut();
            assertFalse(o.signedIn());
            assertThrows(IOException.class, o::token);
        } finally {
            s.stop(0);
        }
    }

    @Test
    void findsSyncedFolders() throws IOException {
        Path home = Files.createDirectories(tmp.resolve("home1"));
        Files.createDirectories(home.resolve("OneDrive"));
        Files.createDirectories(home.resolve("OneDrive - RBI"));
        Files.createDirectories(home.resolve("Stuff/Dropbox"));
        Files.createDirectories(home.resolve("iCloudDrive"));
        Files.createDirectories(tmp.resolve("G/My Drive"));
        Files.createDirectories(tmp.resolve("app/Dropbox"));
        Files.writeString(tmp.resolve("app/Dropbox/info.json"), Json.write(Map.of("personal", Map.of("path", home.resolve("Stuff/Dropbox").toString()))));
        Map<String, String> env = Map.of("OneDrive", home.resolve("OneDrive").toString(), "OneDriveCommercial", home.resolve("OneDrive - RBI").toString(), "APPDATA", tmp.resolve("app").toString());
        var found = SyncedFolders.find(home, env::get, "Windows 11", List.of(tmp.resolve("C"), tmp.resolve("G")));
        assertEquals(List.of("onedrive", "onedrive2", "dropbox", "icloud", "google"), found.stream().map(SyncedFolders.Synced::id).toList());
        assertEquals("OneDrive (OneDrive)", found.get(1).label());

        Path mac = Files.createDirectories(tmp.resolve("home2"));
        Files.createDirectories(mac.resolve("Library/Mobile Documents/com~apple~CloudDocs"));
        Files.createDirectories(mac.resolve("Library/CloudStorage/GoogleDrive-a@b.com/My Drive"));
        Files.createDirectories(mac.resolve("Library/CloudStorage/OneDrive-Personal"));
        found = SyncedFolders.find(mac, k -> null, "Mac OS X", List.of());
        assertEquals(List.of("icloud", "google", "onedrive"), found.stream().map(SyncedFolders.Synced::id).toList());
        assertTrue(SyncedFolders.find(tmp.resolve("nobody"), k -> null, "Linux", List.of()).isEmpty());
    }

    @Test
    void namesAreSafeEverywhere() {
        assertEquals("a b c", Backups.safe("a/b\\c"));
        assertEquals("Document", Backups.safe("..."));
        assertEquals("Document", Backups.safe("///"));
        assertEquals(80, Backups.safe("x".repeat(300)).length());
        assertNull(Backups.when("notes.docx"));
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), Backups.when("a 2026-01-02 03.04.05.quill.json"));
    }

    @Test
    void ownDrive() throws Exception {
        TreeMap<String, byte[]> files = new TreeMap<>();
        java.util.TreeSet<String> dirs = new java.util.TreeSet<>(List.of("/dav", "/dav/My files"));
        HttpServer s = serve((x, base) -> {
            String p = x.getRequestURI().getPath().replaceAll("/+$", "");
            byte[] body = x.getRequestBody().readAllBytes();
            String auth = "Basic " + java.util.Base64.getEncoder().encodeToString("maddie:p\u00e4ss".getBytes(StandardCharsets.UTF_8));
            if (!auth.equals(x.getRequestHeaders().getFirst("Authorization"))) {
                reply(x, 401, new byte[0]);
                return;
            }
            String up = p.substring(0, p.lastIndexOf('/'));
            switch (x.getRequestMethod()) {
                case "MKCOL" -> reply(x, dirs.contains(p) ? 405 : !dirs.contains(up) ? 409 : dirs.add(p) ? 201 : 500, new byte[0]);
                case "PUT" -> {
                    if (dirs.contains(up)) files.put(p, body);
                    reply(x, dirs.contains(up) ? 201 : 409, new byte[0]);
                }
                case "GET" -> reply(x, files.containsKey(p) ? 200 : 404, files.getOrDefault(p, new byte[0]));
                case "DELETE" -> reply(x, files.remove(p) != null ? 204 : 404, new byte[0]);
                case "PROPFIND" -> {
                    if (!dirs.contains(p)) {
                        reply(x, 404, new byte[0]);
                        return;
                    }
                    StringBuilder b = new StringBuilder("<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\">");
                    List<String> all = new ArrayList<>(dirs);
                    all.addAll(files.keySet());
                    all.add("/elsewhere/secret.txt");
                    for (String f : all) {
                        if (!f.equals(p) && !f.startsWith(p + "/") && !f.startsWith("/else")) continue;
                        b.append("<D:response><D:href>").append(WebDavStore.segment(f).replace("%2F", "/")).append(dirs.contains(f) ? "/" : "").append("</D:href><D:propstat><D:prop><D:resourcetype>")
                                .append(dirs.contains(f) ? "<D:collection/>" : "").append("</D:resourcetype><D:getcontentlength>").append(files.getOrDefault(f, new byte[0]).length)
                                .append("</D:getcontentlength><D:getlastmodified>Tue, 29 Dec 2026 10:00:00 GMT</D:getlastmodified></D:prop></D:propstat></D:response>");
                    }
                    reply(x, 207, b.append("</D:multistatus>").toString().getBytes(StandardCharsets.UTF_8));
                }
                default -> reply(x, 500, new byte[0]);
            }
        });
        try {
            String url = "http://127.0.0.1:" + s.getAddress().getPort() + "/dav/";
            assertTrue(assertThrows(IOException.class, () -> WebDavStore.connect(new WebDavStore.Account(url, "maddie", "wrong", ""))).getMessage().contains("app password"));
            WebDavStore.Account a = WebDavStore.connect(new WebDavStore.Account(url, "maddie", "p\u00e4ss", ""));
            assertEquals(url + "My%20files/", a.url());
            WebDavStore.save(tmp, a);
            assertEquals(a, WebDavStore.load(tmp));
            WebDavStore d = new WebDavStore(a);
            assertEquals(List.of(), d.list("Caf\u00e9 #1"));
            byte[] data = {1, 2, 3};
            d.put("Caf\u00e9 #1", "2026-12-29 100% done.docx", data);
            List<CloudStore.Item> l = d.list("Caf\u00e9 #1");
            assertEquals(1, l.size());
            assertEquals("2026-12-29 100% done.docx", l.getFirst().name());
            assertEquals(3, l.getFirst().size());
            assertArrayEquals(data, d.get(l.getFirst()));
            d.delete(l.getFirst());
            assertEquals(List.of(), d.list("Caf\u00e9 #1"));
            assertThrows(IOException.class, () -> d.put("..", "x", data));
            assertThrows(IOException.class, () -> new WebDavStore(new WebDavStore.Account("http://nas.local/dav/", "a", "b", "")));
            WebDavStore.save(tmp, null);
            assertNull(WebDavStore.load(tmp));
        } finally {
            s.stop(0);
        }
    }

    /** Against a real EDX Drive, when one is running: -Dedx.drive=address,name,password. */
    @Test
    void realEdxDrive() throws Exception {
        String at = System.getProperty("edx.drive");
        if (at == null) return;
        String[] p = at.split(",");
        WebDavStore.Stranger who = assertThrows(WebDavStore.Stranger.class, () -> WebDavStore.connect(new WebDavStore.Account(p[0], p[1], p[2], "")));
        System.out.println("fingerprint " + who.fingerprint);
        assertThrows(WebDavStore.Stranger.class, () -> WebDavStore.connect(new WebDavStore.Account(p[0], p[1], p[2], "AA:BB")));
        WebDavStore d = new WebDavStore(WebDavStore.connect(new WebDavStore.Account(p[0], p[1], p[2], who.fingerprint)));
        System.out.println(d.label());
        d.put("Notes & caf\u00e9", "one.docx", new byte[]{7, 8});
        List<CloudStore.Item> l = d.list("Notes & caf\u00e9");
        assertEquals(1, l.size());
        assertArrayEquals(new byte[]{7, 8}, d.get(l.getFirst()));
        d.delete(l.getFirst());
        assertEquals(0, d.list("Notes & caf\u00e9").size());
    }
}
