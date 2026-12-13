package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.model.Doc;
import xyz.etworks.rbicrate.CrateEntry;
import xyz.etworks.rbicrate.CrateKind;
import xyz.etworks.rbicrate.CrateManifest;
import xyz.etworks.rbicrate.CratePacker;
import xyz.etworks.rbicrate.CratePaths;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.VerificationReport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Packs a document into an RBI crate (.rbicrate, https://rbicrate.etworks.xyz/), the self-checking archive shared by
 * RBI Crate, rbi and EDX Quill, written and checked by the {@code xyz.etworks.rbicrate} library. The crate is a
 * {@code quill-doc} crate holding the document three ways: .docx for Word, Quill JSON for full fidelity (named as
 * {@code meta.primaryFile}) and .txt for anything else, each with its SHA-256. The RBI Crate app shows its word count
 * and can open it in EDX Quill; {@code rbi crate open} unpacks it. Crates EDX Quill made before (the earlier
 * {@code application/vnd.rbi.crate} format) still open.
 */
public final class CrateExport {

    public static final String MEDIA_TYPE = CrateReader.MEDIA_TYPE;
    public static final String EXTENSION = ".rbicrate";
    private static final int MAX_DOCUMENT = 256 * 1024 * 1024;

    private CrateExport() {
    }

    /** Packs the document into a crate and writes it to {@code out}. */
    public static void write(Doc doc, String baseName, OutputStream out) throws IOException {
        Path tmp = Files.createTempDirectory("edx-quill-crate");
        try {
            Path crate = tmp.resolve("crate" + EXTENSION);
            pack(doc, baseName, crate);
            Files.copy(crate, out);
        } finally {
            try (var walk = Files.walk(tmp)) {
                for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }

    /** Packs the document straight into {@code target}: written to {@code target.tmp}, verified, then moved in place. */
    public static void write(Doc doc, Path target) throws IOException {
        String name = target.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) name = name.substring(0, name.length() - EXTENSION.length());
        pack(doc, name, target);
    }

    private static void pack(Doc doc, String baseName, Path target) throws IOException {
        String base = safeName(baseName);
        ByteArrayOutputStream docx = new ByteArrayOutputStream();
        DocxWriter.write(doc, docx);
        String title = !doc.meta().title().isBlank() ? doc.meta().title() : displayName(baseName, base);
        CratePacker p = CratePacker.create()
                .kind(CrateKind.QUILL_DOC)
                .name(title)
                .tags(List.of("document", "edx-quill"))
                .createdBy("EDX Quill", Main.VERSION, doc.meta().author().isBlank() ? null : doc.meta().author())
                .addBytes(base + ".docx", docx.toByteArray())
                .addBytes(base + ".quill.json", QuillJson.write(doc).getBytes(StandardCharsets.UTF_8))
                .addBytes(base + ".txt", TextIO.write(doc))
                .putMeta("primaryFile", "files/" + base + ".quill.json");
        p.pack(target);
    }

    /** True if these are the first bytes of an RBI crate, in this format or the earlier one. */
    public static boolean looksLike(byte[] head) {
        return startsWith(head, "mimetype" + MEDIA_TYPE) || startsWith(head, "mimetype" + CrateReader.LEGACY_MEDIA_TYPE);
    }

    /**
     * True if this is a zip with an {@code rbi-crate.json} at its root: a crate, even if its header is missing or
     * damaged, so it must be verified rather than opened as a plain zip.
     */
    public static boolean holdsManifest(byte[] data) {
        if (data.length < 4 || data[0] != 'P' || data[1] != 'K' || data[2] != 3 || data[3] != 4) return false;
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(data), StandardCharsets.UTF_8)) {
            for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (e.getName().equals(CrateManifest.FILE_NAME)) return true;
            }
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
        return false;
    }

    private static boolean startsWith(byte[] head, String magic) {
        byte[] want = magic.getBytes(StandardCharsets.US_ASCII);
        if (head.length < 30 + want.length || head[0] != 'P' || head[1] != 'K') return false;
        for (int i = 0; i < want.length; i++) if (head[30 + i] != want[i]) return false;
        return true;
    }

    /**
     * Opens the document inside a crate: {@code meta.primaryFile} if it names one, otherwise the Quill JSON, then
     * the first .docx, .doc, .txt or .json. The whole crate is checked first (every file's SHA-256 and size, missing
     * and unlisted files), and a crate that fails isn't opened.
     */
    public static Doc read(InputStream in) throws IOException {
        Path tmp = Files.createTempFile("edx-quill-open", EXTENSION);
        try {
            try (OutputStream o = Files.newOutputStream(tmp)) {
                in.transferTo(o);
            }
            CrateReader opened;
            try {
                opened = CrateReader.open(tmp);
            } catch (IOException e) {
                throw new IOException("This crate is damaged: it isn't a readable ZIP archive.", e);
            }
            try (CrateReader crate = opened) {
                VerificationReport r = crate.report();
                if (r.manifest() == null) {
                    VerificationReport.Issue why = r.errors().isEmpty() ? null : r.errors().get(0);
                    throw new IOException(why == null || why.code() == VerificationReport.Code.MANIFEST_MISSING
                            ? "This isn't an RBI crate (it has no rbi-crate.json)."
                            : "This crate's manifest is broken, so EDX Quill won't open it: " + why.message() + ".");
                }
                if (!r.isVerified()) {
                    VerificationReport.Issue first = r.errors().get(0);
                    throw new IOException("This crate failed its checks, so EDX Quill won't open it: " + first.code().title()
                            + (first.path() == null ? "" : " (" + CratePaths.toRelative(first.path()) + ")")
                            + ". It was damaged or changed after it was made.");
                }
                CrateManifest m = r.manifest();
                List<String> order = new ArrayList<>();
                String primary = m.metaString("primaryFile");
                if (primary != null && m.entry(primary) != null) order.add(primary);
                for (String ext : new String[]{".quill.json", ".docx", ".doc", ".txt", ".json"}) {
                    for (CrateEntry e : m.entries()) {
                        if (e.path().toLowerCase(Locale.ROOT).endsWith(ext) && !order.contains(e.path())) order.add(e.path());
                    }
                }
                if (order.isEmpty()) throw new IOException("This crate has no document EDX Quill can open (.docx, .doc, .txt or .json).");
                String path = order.get(0);
                if (m.entry(path).size() > MAX_DOCUMENT) throw new IOException("The document in this crate is too big to open safely.");
                return Formats.read(crate.read(path, MAX_DOCUMENT), CratePaths.fileName(path));
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** The crate's human-readable name when the document has no title: the file name as typed, minus its extension. */
    static String displayName(String baseName, String fallback) {
        String n = baseName == null ? "" : baseName.replaceAll("\\p{Cntrl}", "").strip();
        if (n.toLowerCase(Locale.ROOT).endsWith(".docx")) n = n.substring(0, n.length() - 5);
        return n.isEmpty() ? fallback : n;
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

}
