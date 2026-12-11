package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Doc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Packs a document into an RBI crate (.rbicrate), the archive format of rbi (https://github.com/Edx-X11/rbi):
 * a zip that starts with a stored {@code mimetype} entry, then the files, then {@code rbi-crate.json} with every
 * file's SHA-256. The crate holds the document three ways: .docx for Word, Quill JSON for full fidelity and .txt
 * for anything else. {@code rbi crate open} and double-clicking (once rbi is installed) both work on it.
 */
public final class CrateExport {

    public static final String MEDIA_TYPE = "application/vnd.rbi.crate";
    public static final String EXTENSION = ".rbicrate";
    private static final long MAX_ENTRY = 256L * 1024 * 1024;

    private CrateExport() {
    }

    public static void write(Doc doc, String baseName, OutputStream out) throws IOException {
        String base = safeName(baseName);
        Map<String, byte[]> files = new LinkedHashMap<>();
        ByteArrayOutputStream docx = new ByteArrayOutputStream();
        DocxWriter.write(doc, docx);
        files.put(base + ".docx", docx.toByteArray());
        files.put(base + ".quill.json", QuillJson.write(doc).getBytes(StandardCharsets.UTF_8));
        files.put(base + ".txt", TextIO.write(doc));

        List<Map<String, Object>> manifest = new ArrayList<>();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.setComment("RBI crate made by EDX Quill: open it with rbi (https://edx-x11.github.io/rbi/) or EDX Quill");
            byte[] type = MEDIA_TYPE.getBytes(StandardCharsets.US_ASCII);
            ZipEntry mt = new ZipEntry("mimetype");
            mt.setMethod(ZipEntry.STORED);
            mt.setSize(type.length);
            mt.setCompressedSize(type.length);
            CRC32 crc = new CRC32();
            crc.update(type);
            mt.setCrc(crc.getValue());
            zip.putNextEntry(mt);
            zip.write(type);
            zip.closeEntry();
            for (var e : files.entrySet()) {
                zip.putNextEntry(new ZipEntry("files/" + e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("path", e.getKey());
                m.put("sha256", sha256(e.getValue()));
                m.put("bytes", e.getValue().length);
                m.put("world", null);
                m.put("owner", null);
                m.put("department", "baaboost");
                m.put("tags", List.of("document", "edx-quill"));
                m.put("notes", "");
                manifest.add(m);
            }
            Map<String, Object> head = new LinkedHashMap<>();
            head.put("format", "rbi-crate");
            head.put("formatVersion", 2);
            head.put("label", doc.meta().title().isBlank() ? base : doc.meta().title());
            head.put("packedBy", "EDX Quill");
            head.put("packedAt", Instant.now().toString());
            head.put("files", manifest);
            zip.putNextEntry(new ZipEntry("rbi-crate.json"));
            zip.write(Json.write(head).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    /** True if these are the first bytes of an RBI crate. */
    public static boolean looksLike(byte[] head) {
        byte[] want = ("mimetype" + MEDIA_TYPE).getBytes(StandardCharsets.US_ASCII);
        if (head.length < 30 + want.length || head[0] != 'P' || head[1] != 'K') return false;
        for (int i = 0; i < want.length; i++) if (head[30 + i] != want[i]) return false;
        return true;
    }

    /**
     * Opens the document inside a crate: the Quill JSON if there is one, otherwise the first .docx, .doc, .txt or
     * .json. Every file is checked against the manifest's SHA-256 first.
     */
    public static Doc read(InputStream in) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        Map<?, ?> manifest = null;
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                byte[] data = zip.readNBytes((int) MAX_ENTRY + 1);
                if (data.length > MAX_ENTRY || (total += data.length) > 4 * MAX_ENTRY) throw new IOException("This crate is too big to open safely.");
                if (e.getName().equals("rbi-crate.json")) {
                    manifest = Json.parse(new String(data, StandardCharsets.UTF_8)) instanceof Map<?, ?> m ? m : null;
                } else if (e.getName().startsWith("files/") && !e.isDirectory()) {
                    files.put(e.getName().substring(6), data);
                }
            }
        }
        if (manifest == null || !"rbi-crate".equals(manifest.get("format"))) throw new IOException("This isn't an RBI crate (it has no manifest).");
        Map<String, String> sums = new LinkedHashMap<>();
        if (manifest.get("files") instanceof List<?> list) {
            for (Object o : list) if (o instanceof Map<?, ?> m && m.get("path") instanceof String p && m.get("sha256") instanceof String s) sums.put(p, s);
        }
        String[] order = {".quill.json", ".docx", ".doc", ".txt", ".json"};
        for (String ext : order) {
            for (var f : files.entrySet()) {
                if (!f.getKey().toLowerCase(Locale.ROOT).endsWith(ext)) continue;
                String want = sums.get(f.getKey());
                if (want == null || !want.equalsIgnoreCase(sha256(f.getValue()))) {
                    throw new IOException(f.getKey() + " in this crate doesn't match its checksum: the crate was damaged or changed.");
                }
                return Formats.read(f.getValue(), f.getKey());
            }
        }
        throw new IOException("This crate has no document EDX Quill can open (.docx, .doc, .txt or .json).");
    }

    static String safeName(String name) {
        String n = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
        if (n.toLowerCase(Locale.ROOT).endsWith(".docx")) n = n.substring(0, n.length() - 5);
        n = n.replaceAll("\\.+$", "");
        return n.isEmpty() ? "document" : n;
    }

    static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void write(Doc doc, Path target) throws IOException {
        String name = target.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) name = name.substring(0, name.length() - EXTENSION.length());
        String base = name;
        Formats.atomicWrite(target, out -> write(doc, base, out));
    }
}
