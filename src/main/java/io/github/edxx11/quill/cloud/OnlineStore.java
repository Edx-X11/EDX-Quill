package io.github.edxx11.quill.cloud;

import io.github.edxx11.quill.io.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Google Drive, OneDrive and Dropbox reached over the web with their own sign-in. Each asks only for a folder of its
 * own: EDX Quill can't see anything else in the account.
 */
public abstract sealed class OnlineStore implements CloudStore permits OnlineStore.Google, OnlineStore.OneDrive, OnlineStore.Dropbox {

    /** The folder backups live in, for services that don't already give each app its own. */
    static final String TOP = "EDX Quill Backups";

    private final String id;
    private final String label;
    final OAuth auth;
    /** Where the service's API is; tests put a stand-in here. */
    final Map<String, String> hosts;

    private OnlineStore(String id, String label, OAuth auth, Map<String, String> hosts) {
        this.id = id;
        this.label = label;
        this.auth = auth;
        this.hosts = hosts;
    }

    /**
     * The three services.
     *
     * @param keys the app keys: "google.id", "google.secret", "onedrive.id", "dropbox.id"
     */
    public static List<OnlineStore> all(Path folder, Map<String, String> keys) {
        return List.of(
                new Google(new OAuth(new OAuth.Provider("google", URI.create("https://accounts.google.com/o/oauth2/v2/auth"), URI.create("https://oauth2.googleapis.com/token"),
                        "https://www.googleapis.com/auth/drive.file", keys.getOrDefault("google.id", ""), keys.getOrDefault("google.secret", ""), 0,
                        Map.of("access_type", "offline", "prompt", "consent")), folder), Map.of("api", "https://www.googleapis.com")),
                new OneDrive(new OAuth(new OAuth.Provider("onedrive", URI.create("https://login.microsoftonline.com/common/oauth2/v2.0/authorize"),
                        URI.create("https://login.microsoftonline.com/common/oauth2/v2.0/token"), "Files.ReadWrite.AppFolder offline_access", keys.getOrDefault("onedrive.id", ""), "", 0, Map.of()), folder),
                        Map.of("api", "https://graph.microsoft.com/v1.0")),
                new Dropbox(new OAuth(new OAuth.Provider("dropbox", URI.create("https://www.dropbox.com/oauth2/authorize"), URI.create("https://api.dropboxapi.com/oauth2/token"), "",
                        keys.getOrDefault("dropbox.id", ""), "", 53683, Map.of("token_access_type", "offline")), folder),
                        Map.of("api", "https://api.dropboxapi.com", "content", "https://content.dropboxapi.com")));
    }

    @Override
    public final String id() {
        return id;
    }

    @Override
    public final String label() {
        return label;
    }

    public final OAuth auth() {
        return auth;
    }

    public final void signIn(Consumer<URI> browser) throws IOException, InterruptedException {
        auth.signIn(browser);
    }

    // -------------------------------------------------------------------------------------- requests

    /** Sends a request with the account's token, renewing it once if it was turned away. */
    final HttpResponse<byte[]> send(Supplier<HttpRequest.Builder> request, int... fine) throws IOException {
        try {
            for (int attempt = 0; ; attempt++) {
                HttpResponse<byte[]> r = OAuth.http().send(request.get().header("Authorization", "Bearer " + auth.token()).timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofByteArray());
                int code = r.statusCode();
                if (code >= 200 && code < 300) return r;
                for (int f : fine) if (code == f) return r;
                if (code == 401 && attempt == 0) {
                    auth.expire();
                    continue;
                }
                if ((code == 429 || code >= 500) && attempt < 3) {
                    Thread.sleep(Math.min(30, r.headers().firstValueAsLong("Retry-After").orElse(1L << attempt)) * 1000);
                    continue;
                }
                throw new IOException(label + " said no (" + code + "): " + reason(r.body()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped.");
        }
    }

    private static String reason(byte[] body) {
        String s = new String(body, StandardCharsets.UTF_8);
        try {
            if (Json.parse(s) instanceof Map<?, ?> m) {
                if (m.get("error") instanceof Map<?, ?> e) return Json.str(e, "message", s);
                if (m.get("error_summary") instanceof String e) return e;
            }
        } catch (RuntimeException e) {
            // not JSON
        }
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    static Map<?, ?> json(HttpResponse<byte[]> r) throws IOException {
        try {
            if (Json.parse(new String(r.body(), StandardCharsets.UTF_8)) instanceof Map<?, ?> m) return m;
        } catch (RuntimeException e) {
            // falls through
        }
        throw new IOException("The cloud service's answer made no sense.");
    }

    private static List<Map<?, ?>> maps(Object list) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (list instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) out.add(m);
        return out;
    }

    private static Instant time(String s) {
        try {
            return Instant.parse(s);
        } catch (RuntimeException e) {
            return Instant.EPOCH;
        }
    }

    private static long number(Object o) {
        try {
            return o == null ? 0 : (long) Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String path(String folder, String name) {
        StringBuilder b = new StringBuilder();
        for (String p : (folder + "/" + name).split("/")) if (!p.isEmpty()) b.append('/').append(OAuth.enc(p));
        return b.toString();
    }

    // ------------------------------------------------------------------------------------------ Google

    public static final class Google extends OnlineStore {
        private static final String DOCUMENT = "application/vnd.google-apps.document";
        private static final String WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        /** Google takes up to 5 MB in one go; anything bigger is announced first and then sent. */
        static final int ONE_GO = 4 << 20;
        private static final String FOLDER = "application/vnd.google-apps.folder";
        private final Map<String, String> folders = new HashMap<>();

        Google(OAuth auth, Map<String, String> hosts) {
            super("google-online", "Google Drive", auth, hosts);
        }

        private String find(String parent, String name, boolean folder) throws IOException {
            String q = "name = '" + name.replace("\\", "\\\\").replace("'", "\\'") + "' and trashed = false and mimeType " + (folder ? "=" : "!=") + " '" + FOLDER + "'"
                    + " and '" + (parent == null ? "root" : parent) + "' in parents";
            var r = send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files?pageSize=1&fields=files(id)&q=" + OAuth.enc(q))));
            var files = maps(json(r).get("files"));
            return files.isEmpty() ? null : Json.str(files.getFirst(), "id", null);
        }

        /** The Drive id of a folder path, making folders on the way if asked; null if it isn't there. */
        private synchronized String folder(String path, boolean make) throws IOException {
            String full = TOP + (path.isEmpty() ? "" : "/" + path);
            String known = folders.get(full);
            if (known != null) return known;
            String at = null;
            for (String name : full.split("/")) {
                String next = find(at, name, true);
                if (next == null) {
                    if (!make) return null;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", name);
                    m.put("mimeType", FOLDER);
                    if (at != null) m.put("parents", List.of(at));
                    next = Json.str(json(send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files?fields=id")).header("Content-Type", "application/json; charset=UTF-8")
                            .POST(HttpRequest.BodyPublishers.ofString(Json.write(m))))), "id", null);
                }
                at = next;
            }
            folders.put(full, at);
            return at;
        }

        @Override
        public List<Item> list(String folder) throws IOException {
            List<Item> out = new ArrayList<>();
            String in = folder(folder, false);
            String page = "";
            while (in != null && page != null) {
                String more = page;
                Map<?, ?> m = json(send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files?pageSize=1000&fields=" + OAuth.enc("nextPageToken,files(id,name,mimeType,size,modifiedTime)")
                        + "&q=" + OAuth.enc("'" + in + "' in parents and trashed = false") + (more.isEmpty() ? "" : "&pageToken=" + OAuth.enc(more))))));
                for (var f : maps(m.get("files"))) {
                    out.add(new Item(Json.str(f, "id", ""), Json.str(f, "name", ""), FOLDER.equals(f.get("mimeType")), number(f.get("size")), time(Json.str(f, "modifiedTime", ""))));
                }
                page = Json.str(m, "nextPageToken", null);
            }
            return out;
        }

        @Override
        public void put(String folder, String name, byte[] data) throws IOException {
            String in;
            try {
                in = folder(folder, true);
            } catch (IOException e) {
                folders.clear();   // a remembered folder may have been deleted since
                throw e;
            }
            String old = find(in, name, false);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            if (old == null) m.put("parents", List.of(in));
            upload(old, m, "application/octet-stream", data, "id");
        }

        /** Sends a file's contents: to a new file, or over {@code old}. What Google says about it comes back. */
        private Map<?, ?> upload(String old, Map<String, Object> about, String type, byte[] data, String fields) throws IOException {
            String url = hosts.get("api") + "/upload/drive/v3/files" + (old == null ? "" : "/" + OAuth.enc(old)) + "?fields=" + OAuth.enc(fields) + "&uploadType=";
            String method = old == null ? "POST" : "PATCH";
            if (data.length <= ONE_GO) {
                String b = "edx-quill-" + java.util.UUID.randomUUID();
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                body.write(("--" + b + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + Json.write(about) + "\r\n--" + b + "\r\nContent-Type: " + type + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                body.write(data);
                body.write(("\r\n--" + b + "--\r\n").getBytes(StandardCharsets.UTF_8));
                return json(send(() -> HttpRequest.newBuilder(URI.create(url + "multipart")).header("Content-Type", "multipart/related; boundary=" + b)
                        .method(method, HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))));
            }
            for (int attempt = 0; ; attempt++) {
                var begun = send(() -> HttpRequest.newBuilder(URI.create(url + "resumable")).header("Content-Type", "application/json; charset=UTF-8")
                        .header("X-Upload-Content-Type", type).header("X-Upload-Content-Length", String.valueOf(data.length))
                        .method(method, HttpRequest.BodyPublishers.ofString(Json.write(about))));
                String at = begun.headers().firstValue("Location").orElse("");
                if (!at.startsWith(hosts.get("api") + "/")) throw new IOException("Google Drive didn't say where to send the file.");   // the token goes to Google only
                int[] stumbles = attempt < 2 ? new int[]{500, 502, 503, 504} : new int[0];
                var r = send(() -> HttpRequest.newBuilder(URI.create(at)).header("Content-Type", type).PUT(HttpRequest.BodyPublishers.ofByteArray(data)), stumbles);
                if (r.statusCode() < 300) return json(r);
                // half of it may have arrived: begin again from the start
            }
        }

        // Google Docs: a Word file sent as one of these is turned into a Google Doc, and a Google Doc comes back as a Word file

        /**
         * A Google Doc.
         *
         * @param modified when it was last changed, and {@code by} whom ("" if Google doesn't say)
         */
        public record Document(String id, String name, Instant modified, String by) {
            public String link() {
                return "https://docs.google.com/document/d/" + OAuth.enc(id) + "/edit";
            }
        }

        private static final String ABOUT = "id,name,mimeType,trashed,modifiedTime,lastModifyingUser(displayName)";

        private static Document document(Map<?, ?> f) throws IOException {
            String id = Json.str(f, "id", "");
            if (id.isEmpty()) throw new IOException("Google's answer made no sense.");
            return new Document(id, Json.str(f, "name", "Google Doc"), time(Json.str(f, "modifiedTime", "")), f.get("lastModifyingUser") instanceof Map<?, ?> u ? Json.str(u, "displayName", "") : "");
        }

        /** The Google Docs that EDX Quill made, newest first. It can't see any others. */
        public List<Document> documents() throws IOException {
            List<Document> out = new ArrayList<>();
            var m = json(send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files?pageSize=200&orderBy=" + OAuth.enc("modifiedTime desc") + "&fields=" + OAuth.enc("files(" + ABOUT + ")")
                    + "&q=" + OAuth.enc("mimeType = '" + DOCUMENT + "' and trashed = false")))));
            for (var f : maps(m.get("files"))) out.add(document(f));
            return out;
        }

        /** A Google Doc as it is now; null if it's gone, in the bin, or not one that EDX Quill may see. */
        public Document document(String id) throws IOException {
            var r = send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files/" + OAuth.enc(id) + "?fields=" + OAuth.enc(ABOUT))), 404);
            if (r.statusCode() == 404) return null;
            Map<?, ?> m = json(r);
            return Boolean.TRUE.equals(m.get("trashed")) || !DOCUMENT.equals(m.get("mimeType")) ? null : document(m);
        }

        /** Makes a new Google Doc out of a Word file. */
        public Document make(String name, byte[] docx) throws IOException {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            m.put("mimeType", DOCUMENT);
            return document(upload(null, m, WORD, docx, ABOUT));
        }

        /** Puts a Word file's contents in place of everything in a Google Doc, which keeps its link, name and sharing. */
        public Document replace(String id, byte[] docx) throws IOException {
            return document(upload(id, Map.of(), WORD, docx, ABOUT));
        }

        /** A Google Doc as a Word file. */
        public byte[] word(String id) throws IOException {
            return send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files/" + OAuth.enc(id) + "/export?mimeType=" + OAuth.enc(WORD)))).body();
        }

        @Override
        public byte[] get(Item item) throws IOException {
            return send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files/" + OAuth.enc(item.id()) + "?alt=media"))).body();
        }

        @Override
        public void delete(Item item) throws IOException {
            send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/drive/v3/files/" + OAuth.enc(item.id()))).DELETE(), 404);
        }
    }

    // ---------------------------------------------------------------------------------------- OneDrive

    /** OneDrive gives each app a folder of its own under Apps, called "approot" here. */
    static final class OneDrive extends OnlineStore {
        OneDrive(OAuth auth, Map<String, String> hosts) {
            super("onedrive-online", "OneDrive", auth, hosts);
        }

        @Override
        public List<Item> list(String folder) throws IOException {
            List<Item> out = new ArrayList<>();
            String url = hosts.get("api") + "/me/drive/special/approot" + (folder.isEmpty() ? "" : ":" + path(folder, "") + ":") + "/children?$top=200";
            while (url != null) {
                String at = url;
                var r = send(() -> HttpRequest.newBuilder(URI.create(at)), 404);
                if (r.statusCode() == 404) return out;
                Map<?, ?> m = json(r);
                for (var f : maps(m.get("value"))) {
                    out.add(new Item(Json.str(f, "id", ""), Json.str(f, "name", ""), f.get("folder") != null, number(f.get("size")), time(Json.str(f, "lastModifiedDateTime", ""))));
                }
                String next = Json.str(m, "@odata.nextLink", null);
                url = next != null && next.startsWith(hosts.get("api")) ? next : null;   // the token goes to Microsoft only
            }
            return out;
        }

        @Override
        public void put(String folder, String name, byte[] data) throws IOException {
            send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/me/drive/special/approot:" + path(folder, name) + ":/content"))
                    .header("Content-Type", "application/octet-stream").PUT(HttpRequest.BodyPublishers.ofByteArray(data)));
        }

        @Override
        public byte[] get(Item item) throws IOException {
            var r = send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/me/drive/items/" + OAuth.enc(item.id()) + "/content")), 302);
            if (r.statusCode() != 302) return r.body();
            // the file itself is at a one-time address elsewhere, which must not be sent the account's token
            URI at = URI.create(r.headers().firstValue("Location").orElseThrow(() -> new IOException("OneDrive didn't say where the file is.")));
            try {
                var file = OAuth.http().send(HttpRequest.newBuilder(at).timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofByteArray());
                if (file.statusCode() != 200) throw new IOException("OneDrive couldn't send the file (" + file.statusCode() + ").");
                return file.body();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Stopped.");
            }
        }

        @Override
        public void delete(Item item) throws IOException {
            send(() -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/me/drive/items/" + OAuth.enc(item.id()))).DELETE(), 404);
        }
    }

    // ----------------------------------------------------------------------------------------- Dropbox

    static final class Dropbox extends OnlineStore {
        Dropbox(OAuth auth, Map<String, String> hosts) {
            super("dropbox-online", "Dropbox", auth, hosts);
        }

        private Supplier<HttpRequest.Builder> rpc(String call, Map<String, Object> args) {
            return () -> HttpRequest.newBuilder(URI.create(hosts.get("api") + "/2/files/" + call)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(Json.write(args)));
        }

        /** JSON for a header: one line, and nothing outside ASCII. */
        private static String arg(Map<String, Object> m) {
            StringBuilder b = new StringBuilder();
            for (char c : Json.write(m).replaceAll("\\R\\s*", "").toCharArray()) {
                if (c < 127) b.append(c);
                else b.append(String.format("\\u%04x", (int) c));
            }
            return b.toString();
        }

        @Override
        public List<Item> list(String folder) throws IOException {
            List<Item> out = new ArrayList<>();
            var r = send(rpc("list_folder", Map.of("path", folder.isEmpty() ? "" : "/" + folder)), 409);
            if (r.statusCode() == 409) return out;   // no such folder yet
            while (true) {
                Map<?, ?> m = json(r);
                for (var f : maps(m.get("entries"))) {
                    out.add(new Item(Json.str(f, "path_lower", ""), Json.str(f, "name", ""), "folder".equals(f.get(".tag")), number(f.get("size")), time(Json.str(f, "server_modified", ""))));
                }
                if (!Boolean.TRUE.equals(m.get("has_more"))) return out;
                r = send(rpc("list_folder/continue", Map.of("cursor", Json.str(m, "cursor", ""))));
            }
        }

        @Override
        public void put(String folder, String name, byte[] data) throws IOException {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("path", "/" + (folder.isEmpty() ? "" : folder + "/") + name);
            a.put("mode", "overwrite");
            a.put("mute", true);
            send(() -> HttpRequest.newBuilder(URI.create(hosts.get("content") + "/2/files/upload")).header("Dropbox-API-Arg", arg(a))
                    .header("Content-Type", "application/octet-stream").POST(HttpRequest.BodyPublishers.ofByteArray(data)));
        }

        @Override
        public byte[] get(Item item) throws IOException {
            return send(() -> HttpRequest.newBuilder(URI.create(hosts.get("content") + "/2/files/download")).header("Dropbox-API-Arg", arg(Map.of("path", item.id())))
                    .POST(HttpRequest.BodyPublishers.noBody())).body();
        }

        @Override
        public void delete(Item item) throws IOException {
            send(rpc("delete_v2", Map.of("path", item.id())), 409);
        }
    }
}
