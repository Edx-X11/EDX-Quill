package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Doc;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Packs a document into a .zip or .tar.gz holding it in several formats, in a folder of its own name: Word, PDF,
 * EDX Quill JSON, Markdown and plain text. Any archive program opens these; EDX Quill opens its own .zip again.
 */
public final class ArchiveExport {

    private ArchiveExport() {
    }

    /** The files that go in, by name inside the archive. */
    static Map<String, byte[]> files(Doc doc, String base) throws IOException {
        String folder = safe(base) + "/";
        String n = safe(base);
        Map<String, byte[]> files = new LinkedHashMap<>();
        ByteArrayOutputStream docx = new ByteArrayOutputStream();
        DocxWriter.write(doc, docx);
        files.put(folder + n + ".docx", docx.toByteArray());
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        io.github.edxx11.quill.ui.PdfExport.write(doc, pdf);
        files.put(folder + n + ".pdf", pdf.toByteArray());
        files.put(folder + n + ".quill.json", QuillJson.write(doc).getBytes(StandardCharsets.UTF_8));
        files.put(folder + n + ".md", WebExport.markdown(doc).getBytes(StandardCharsets.UTF_8));
        files.put(folder + n + ".txt", TextIO.write(doc));
        return files;
    }

    /** A name that's safe as a file name everywhere, kept short enough for tar's 100-byte names. */
    static String safe(String base) {
        String s = base.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) s = "document";
        while (s.getBytes(StandardCharsets.UTF_8).length > 40) s = s.substring(0, s.length() - 1);
        return s;
    }

    public static void zip(Doc doc, String base, OutputStream out) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            zip.setComment("Made by EDX Quill");
            for (var e : files(doc, base).entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
    }

    public static void tarGz(Doc doc, String base, OutputStream out) throws IOException {
        long now = System.currentTimeMillis() / 1000;
        try (GZIPOutputStream gz = new GZIPOutputStream(out, 1 << 16)) {
            String folder = safe(base) + "/";
            gz.write(header(folder, 0, now, '5'));
            for (var e : files(doc, base).entrySet()) {
                byte[] data = e.getValue();
                gz.write(header(e.getKey(), data.length, now, '0'));
                gz.write(data);
                int pad = (512 - data.length % 512) % 512;
                gz.write(new byte[pad]);
            }
            gz.write(new byte[1024]);   // two empty blocks end the archive
        }
    }

    /** A POSIX (ustar) header block. */
    static byte[] header(String name, long size, long mtime, char type) {
        byte[] h = new byte[512];
        byte[] nb = name.getBytes(StandardCharsets.UTF_8);
        if (nb.length > 100) throw new IllegalArgumentException("name too long for tar: " + name);
        System.arraycopy(nb, 0, h, 0, nb.length);
        octal(h, 100, 8, type == '5' ? 0755 : 0644);
        octal(h, 108, 8, 0);
        octal(h, 116, 8, 0);
        octal(h, 124, 12, size);
        octal(h, 136, 12, mtime);
        for (int i = 148; i < 156; i++) h[i] = ' ';
        h[156] = (byte) type;
        byte[] magic = "ustar\0".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, h, 257, magic.length);
        h[263] = '0';
        h[264] = '0';
        byte[] user = "edx-quill".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(user, 0, h, 265, user.length);
        System.arraycopy(user, 0, h, 297, user.length);
        long sum = 0;
        for (byte b : h) sum += b & 0xFF;
        octal(h, 148, 7, sum);
        h[155] = ' ';
        return h;
    }

    private static void octal(byte[] h, int at, int len, long v) {
        String s = Long.toOctalString(v);
        while (s.length() < len - 1) s = "0" + s;
        byte[] b = s.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(b, 0, h, at, Math.min(b.length, len - 1));
        h[at + len - 1] = 0;
    }

    /**
     * Opens the document in a .zip that isn't a Word file: the EDX Quill JSON if there is one, otherwise the first
     * .docx, .doc or .txt. Null if the zip has none of those.
     */
    static Doc readZip(byte[] data) throws IOException {
        byte[] json = null, docx = null, doc = null, txt = null;
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (e.isDirectory()) continue;
                String n = e.getName().toLowerCase(java.util.Locale.ROOT);
                if (!(n.endsWith(".json") || n.endsWith(".docx") || n.endsWith(".doc") || n.endsWith(".txt"))) continue;
                byte[] b = readLimited(zip, 64L << 20);
                if ((total += b.length) > 256L << 20) throw new IOException("This archive is too big to open safely.");
                if (n.endsWith(".quill.json") || (n.endsWith(".json") && json == null)) json = b;
                else if (n.endsWith(".docx") && docx == null) docx = b;
                else if (n.endsWith(".doc") && doc == null) doc = b;
                else if (n.endsWith(".txt") && txt == null) txt = b;
            }
        }
        if (json != null && new String(json, StandardCharsets.UTF_8).contains("\"edx-quill\"")) return QuillJson.read(new String(json, StandardCharsets.UTF_8));
        if (docx != null) return DocxReader.read(new ByteArrayInputStream(docx));
        if (doc != null) return DocReader.read(doc);
        if (txt != null) return TextIO.read(txt);
        return null;
    }

    private static byte[] readLimited(InputStream in, long max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("A file in this archive is too big to open safely.");
        }
        return out.toByteArray();
    }
}
