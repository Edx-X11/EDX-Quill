package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.model.Doc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Opens Google Docs: a link to a document, or a .gdoc file from Google Drive for desktop (which holds the link).
 * Google lets anyone download a document shared with "Anyone with the link" as a Word file, which EDX Quill then
 * opens like any .docx. Private documents need signing in to Google, which EDX Quill doesn't do: for those, Google
 * Docs' File → Download → Microsoft Word gives a file to open.
 */
public final class GoogleDocs {

    /** What a link points at: a Google Docs document, or a file kept in Google Drive. */
    public record Target(boolean document, String id) {

        public URI download() {
            return document
                    ? URI.create("https://docs.google.com/document/d/" + id + "/export?format=docx")
                    : URI.create("https://drive.google.com/uc?export=download&id=" + id);
        }
    }

    /** A downloaded document, and the name Google gave it. */
    public record Fetched(Doc doc, String name) {
    }

    private static final Pattern DOC = Pattern.compile("docs\\.google\\.com/document/(?:u/\\d+/)?d/([A-Za-z0-9_-]{20,})");
    private static final Pattern PUBLISHED = Pattern.compile("docs\\.google\\.com/document/(?:u/\\d+/)?d/e/");
    private static final Pattern OTHER = Pattern.compile("docs\\.google\\.com/(spreadsheets|presentation|forms|drawings)/");
    private static final Pattern DRIVE_FILE = Pattern.compile("drive\\.google\\.com/(?:file/(?:u/\\d+/)?d/|open\\?id=|uc\\?(?:[^\\s]*&)?id=)([A-Za-z0-9_-]{20,})");
    private static final long MAX = 100L << 20;

    private GoogleDocs() {
    }

    /** Whether some text looks like something this class opens (a link, or the inside of a .gdoc file). */
    public static boolean looksLike(String s) {
        if (s == null) return false;
        String t = s.strip();
        return t.contains("docs.google.com/") || t.contains("drive.google.com/") || t.startsWith("{") && t.contains("doc_id");
    }

    /** Reads a link, or a .gdoc file's contents, into what to download. */
    public static Target parse(String text) throws IOException {
        String t = text == null ? "" : text.strip();
        if (t.startsWith("{")) {
            // a .gdoc file: {"url": "https://docs.google.com/document/d/…/edit", "doc_id": "…", …}
            Object o;
            try {
                o = Json.parse(t);
            } catch (RuntimeException e) {
                throw new IOException("This .gdoc file is damaged.");
            }
            if (o instanceof Map<?, ?> m) {
                if (m.get("url") instanceof String url && !url.isBlank()) return parse(url);
                if (m.get("doc_id") instanceof String id && id.matches("[A-Za-z0-9_-]{20,}")) {
                    String resource = m.get("resource_id") instanceof String r ? r : "document:";
                    if (!resource.startsWith("document:")) throw new IOException("EDX Quill opens Google Docs documents, not Sheets, Slides or other Google files.");
                    return new Target(true, id);
                }
            }
            throw new IOException("This .gdoc file doesn't say which document it is.");
        }
        t = URLDecoder.decode(t, StandardCharsets.UTF_8);
        if (OTHER.matcher(t).find()) throw new IOException("EDX Quill opens Google Docs documents, not Sheets, Slides or other Google files.");
        if (PUBLISHED.matcher(t).find()) {
            throw new IOException("That's a \"Publish to the web\" link, which Google doesn't offer as a Word file. "
                    + "Use the document's own link (Share → Copy link) instead.");
        }
        Matcher m = DOC.matcher(t);
        if (m.find()) return new Target(true, m.group(1));
        m = DRIVE_FILE.matcher(t);
        if (m.find()) return new Target(false, m.group(1));
        throw new IOException("That doesn't look like a Google Docs link. It should look like https://docs.google.com/document/d/…");
    }

    /** Downloads the document as a Word file and opens it. */
    public static Fetched fetch(String linkOrGdoc) throws IOException, InterruptedException {
        Target target = parse(linkOrGdoc);
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest req = HttpRequest.newBuilder(target.download()).timeout(Duration.ofMinutes(2))
                .header("User-Agent", "EDX-Quill/" + Main.VERSION).GET().build();
        HttpResponse<InputStream> r;
        try {
            r = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw new IOException("Couldn't reach Google: " + e.getMessage(), e);
        }
        String host = r.uri().getHost() == null ? "" : r.uri().getHost().toLowerCase(Locale.ROOT);
        String type = r.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
        if (host.equals("accounts.google.com") || r.statusCode() == 401 || r.statusCode() == 403
                || r.statusCode() == 200 && type.startsWith("text/html")) {
            r.body().close();
            throw new IOException("This document isn't shared with \"Anyone with the link\", so Google won't let EDX Quill download it.\n\n"
                    + "Either share it that way (Share → General access → Anyone with the link), or in Google Docs choose "
                    + "File → Download → Microsoft Word (.docx) and open the downloaded file.");
        }
        if (r.statusCode() == 404) {
            r.body().close();
            throw new IOException("Google says there's no document at that link. Check it's copied in full.");
        }
        if (r.statusCode() != 200) {
            r.body().close();
            throw new IOException("Google answered " + r.statusCode() + ". Try again in a moment, or download it as Word from Google Docs.");
        }
        if (!(host.endsWith(".google.com") || host.endsWith(".googleusercontent.com") || host.equals("google.com"))) {
            r.body().close();
            throw new IOException("The download went somewhere other than Google (" + host + "), so EDX Quill stopped.");
        }
        byte[] data;
        try (InputStream in = r.body()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                if (out.size() > MAX) throw new IOException("This document is over 100 MB, too big to open.");
            }
            data = out.toByteArray();
        }
        String name = fileName(r.headers().firstValue("content-disposition").orElse(""));
        Formats.Kind kind = Formats.sniff(data, name == null ? "download.docx" : name);
        Doc doc = Formats.read(data, kind);
        String base = name == null ? "Google Doc" : name.replaceFirst("(?i)\\.(docx|doc|txt|rtf)$", "");
        return new Fetched(doc, base);
    }

    /** The file name in a Content-Disposition header (preferring the UTF-8 form), or null. */
    static String fileName(String disposition) {
        Matcher star = Pattern.compile("filename\\*\\s*=\\s*(?:UTF-8|utf-8)''([^;]+)").matcher(disposition);
        if (star.find()) return clean(URLDecoder.decode(star.group(1).strip(), StandardCharsets.UTF_8));
        Matcher plain = Pattern.compile("filename\\s*=\\s*\"?([^\";]+)\"?").matcher(disposition);
        if (plain.find()) return clean(plain.group(1).strip());
        return null;
    }

    private static String clean(String n) {
        String s = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
        return s.isEmpty() ? null : s;
    }
}
