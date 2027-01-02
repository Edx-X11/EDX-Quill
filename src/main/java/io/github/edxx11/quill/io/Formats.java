package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Doc;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/** Opening and saving by file type. */
public final class Formats {

    /** Files bigger than this aren't opened: 200 MB is far beyond any real document. */
    public static final long MAX_FILE = 200L * 1024 * 1024;

    /** The file types EDX Quill knows. */
    public enum Kind {
        DOCX("Word document", ".docx", true),
        ODT("OpenDocument text", ".odt", true),
        DOC("Word 97–2003 document", ".doc", false),
        TXT("Plain text", ".txt", true),
        JSON("JSON", ".json", true),
        CRATE("RBI crate", ".rbicrate", false),
        PDF("PDF", ".pdf", false),
        HTML("Web page", ".html", false),
        MARKDOWN("Markdown", ".md", false),
        ZIP("Zip archive", ".zip", false),
        TAR_GZ("Tar archive", ".tar.gz", false),
        GOOGLE("Google Docs document", ".gdoc", false);

        public final String label;
        public final String extension;
        /** Whether EDX Quill can save in this type (crates are made with Export). */
        public final boolean writable;

        Kind(String label, String extension, boolean writable) {
            this.label = label;
            this.extension = extension;
            this.writable = writable;
        }

        /** Whether EDX Quill can open this type (the export-only types can't, except its own .zip). */
        public boolean opens() {
            return this != PDF && this != TAR_GZ;
        }

        public static Kind byName(String fileName) {
            String n = fileName.toLowerCase(Locale.ROOT);
            if (n.endsWith(".docx") || n.endsWith(".docm") || n.endsWith(".dotx")) return DOCX;
            if (n.endsWith(".doc") || n.endsWith(".dot") || n.endsWith(".rtf")) return DOC;
            if (n.endsWith(".odt") || n.endsWith(".ott") || n.endsWith(".fodt")) return ODT;
            if (n.endsWith(".json")) return JSON;
            if (n.endsWith(".rbicrate")) return CRATE;
            if (n.endsWith(".pdf")) return PDF;
            if (n.endsWith(".html") || n.endsWith(".htm")) return HTML;
            if (n.endsWith(".md") || n.endsWith(".markdown")) return MARKDOWN;
            if (n.endsWith(".zip")) return ZIP;
            if (n.endsWith(".tar.gz") || n.endsWith(".tgz")) return TAR_GZ;
            if (n.endsWith(".gdoc")) return GOOGLE;
            return TXT;
        }
    }

    /** A file that was opened, and the type it turned out to be. */
    public record Opened(Doc doc, Kind kind, WordExtras extras, boolean repaired) {
        public Opened(Doc doc, Kind kind, WordExtras extras) {
            this(doc, kind, extras, false);
        }

        public Opened(Doc doc, Kind kind) {
            this(doc, kind, WordExtras.NONE);
        }
    }

    private Formats() {
    }

    public static Opened open(Path file) throws IOException {
        long size = Files.size(file);
        if (size > MAX_FILE) throw new IOException("This file is " + (size >> 20) + " MB. EDX Quill opens files up to 200 MB.");
        byte[] data = Files.readAllBytes(file);
        String name = file.getFileName().toString();
        Kind kind = sniff(data, name);
        String n = name.toLowerCase(Locale.ROOT);
        boolean packed = kind == Kind.DOCX || kind == Kind.ODT || n.endsWith(".docx") || n.endsWith(".odt");
        try {
            // a Word or OpenDocument file whose very start is gone looks like text, and very strange text
            if (packed && kind == Kind.TXT && binary(data)) throw new IOException("This file is too damaged to open.");
            return new Opened(read(data, kind), kind, WordExtras.of(data, kind));
        } catch (IOException | RuntimeException e) {
            // damaged: bring back what can be read of it
            Doc saved = packed ? Repair.read(data) : null;
            if (saved == null) {
                String m = e.getMessage();
                boolean ours = e instanceof IOException && !(e instanceof java.util.zip.ZipException) && !(e instanceof java.io.EOFException) && m != null && !m.contains("ParseError");
                if (ours || !packed) throw e;
                throw new IOException("This file is too damaged to open. If you have a backup or an older version, try that.", e);
            }
            return new Opened(saved, n.endsWith(".odt") ? Kind.ODT : Kind.DOCX, WordExtras.NONE, true);
        }
    }

    private static boolean binary(byte[] data) {
        int odd = 0;
        for (int i = 0; i < Math.min(data.length, 4096); i++) if (data[i] >= 0 && data[i] < 32 && data[i] != '\t' && data[i] != '\n' && data[i] != '\r' && data[i] != '\f') odd++;
        return odd > 8 && TextIO.decode(data).indexOf('\0') >= 0;
    }

    /** Copies a file beside itself as "Report (original).docx", or "(original 2)" if that's taken. */
    public static Path keepOriginal(Path file) throws IOException {
        String n = file.getFileName().toString();
        int dot = n.lastIndexOf('.');
        String stem = dot > 0 ? n.substring(0, dot) : n;
        String ext = dot > 0 ? n.substring(dot) : "";
        for (int i = 1; ; i++) {
            Path to = file.resolveSibling(stem + " (original" + (i == 1 ? "" : " " + i) + ")" + ext);
            try {
                return Files.copy(file, to, StandardCopyOption.COPY_ATTRIBUTES);
            } catch (java.nio.file.FileAlreadyExistsException e) {
                if (i > 999) throw e;
            }
        }
    }

    /** What a file really is: the contents win over the name (a .doc that is really a .docx still opens). */
    public static Kind sniff(byte[] data, String name) {
        if (CrateExport.looksLike(data)) return Kind.CRATE;
        if (OdtReader.looksLike(data)) return Kind.ODT;
        // Anything that claims to be a crate is checked as one, so a crate whose header was damaged or removed (or an
        // older unsigned one) is verified instead of being read as a plain zip with nothing checked.
        if (Kind.byName(name) == Kind.CRATE || CrateExport.holdsManifest(data)) return Kind.CRATE;
        if (data.length >= 4 && data[0] == 'P' && data[1] == 'K' && data[2] == 3 && data[3] == 4) return Kind.DOCX;
        if (Cfb.looksLike(data)) return Kind.DOC;
        String head = new String(data, 0, Math.min(data.length, 16), StandardCharsets.ISO_8859_1).stripLeading();
        if (head.startsWith("{\\rtf")) return Kind.DOC;
        if (head.startsWith("%PDF")) return Kind.PDF;
        if (data.length >= 2 && (data[0] & 0xFF) == 0x1F && (data[1] & 0xFF) == 0x8B) return Kind.TAR_GZ;
        Kind byName = Kind.byName(name);
        if (byName == Kind.HTML || byName == Kind.GOOGLE) return byName;
        if (byName == Kind.MARKDOWN) return Kind.TXT;   // a .md opens and saves as the text it is
        return byName == Kind.DOCX || byName == Kind.ODT || byName == Kind.CRATE || !byName.opens() ? Kind.TXT : byName;
    }

    static Doc read(byte[] data, String name) throws IOException {
        return read(data, sniff(data, name));
    }

    public static Doc read(byte[] data, Kind kind) throws IOException {
        try {
            return switch (kind) {
                case DOCX, ZIP -> {
                    // a zip that isn't a Word document (no word/document.xml): EDX Quill's own archive, or another
                    Doc inside = isWordZip(data) ? null : ArchiveExport.readZip(data);
                    if (inside != null) yield inside;
                    if (!isWordZip(data)) throw new IOException("This zip file has no document EDX Quill can open (.docx, .doc, .txt or EDX Quill JSON).");
                    yield DocxReader.read(new ByteArrayInputStream(data));
                }
                case ODT -> OdtReader.read(data);
                case HTML -> HtmlText.read(data);
                case MARKDOWN -> TextIO.read(data);
                case GOOGLE -> {
                    try {
                        yield GoogleDocs.fetch(TextIO.decode(data)).doc();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Stopped downloading the Google Doc.");
                    }
                }
                case PDF -> throw new IOException("EDX Quill can't open PDF files. It saves them: File → Export → PDF.");
                case TAR_GZ -> throw new IOException("EDX Quill can't open .tar.gz archives. Unpack it and open the .docx or .quill.json inside.");
                case DOC -> DocReader.read(data);
                case JSON -> QuillJson.read(TextIO.decode(data));
                case CRATE -> CrateExport.read(new ByteArrayInputStream(data));
                case TXT -> TextIO.read(data);
            };
        } catch (Json.JsonException e) {
            throw new IOException("This JSON file has a mistake in it: " + e.getMessage(), e);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /** Saves {@code doc} as {@code kind}. The old file is only replaced once the new one is fully written. */
    public static void save(Doc doc, Path file, Kind kind) throws IOException {
        switch (kind) {
            case DOCX -> atomicWrite(file, out -> DocxWriter.write(doc, out));
            case ODT -> atomicWrite(file, out -> OdtWriter.write(doc, out));
            case TXT -> atomicWrite(file, out -> out.write(TextIO.write(doc)));
            case JSON -> atomicWrite(file, out -> out.write(QuillJson.write(doc).getBytes(StandardCharsets.UTF_8)));
            case CRATE -> CrateExport.write(doc, file);
            case DOC -> throw new IOException("EDX Quill can't save the old .doc format. Save as .docx instead: Word 2007 and later open it.");
            case PDF -> atomicWrite(file, out -> io.github.edxx11.quill.ui.PdfExport.write(doc, out));
            case HTML -> atomicWrite(file, out -> out.write(WebExport.html(doc).getBytes(StandardCharsets.UTF_8)));
            case MARKDOWN -> atomicWrite(file, out -> out.write(WebExport.markdown(doc).getBytes(StandardCharsets.UTF_8)));
            case ZIP -> atomicWrite(file, out -> ArchiveExport.zip(doc, baseName(file), out));
            case TAR_GZ -> atomicWrite(file, out -> ArchiveExport.tarGz(doc, baseName(file), out));
            case GOOGLE -> throw new IOException("EDX Quill can't save to Google Docs. Save a .docx and upload it to Google Drive: Google Docs opens it.");
        }
    }

    /** "report" for report.tar.gz or report.zip. */
    static String baseName(Path file) {
        String n = file.getFileName().toString();
        for (String ext : new String[]{".tar.gz", ".tgz", ".zip"}) {
            if (n.toLowerCase(Locale.ROOT).endsWith(ext)) return n.substring(0, n.length() - ext.length());
        }
        return n;
    }

    /** Whether a zip is a Word document (it has word/document.xml). */
    static boolean isWordZip(byte[] data) {
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new ByteArrayInputStream(data))) {
            for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (e.getName().equals("word/document.xml") || e.getName().equals("[Content_Types].xml")) return true;
            }
        } catch (IOException e) {
            return true;   // let the Word reader say what's wrong
        }
        return false;
    }

    /** Writes text as UTF-8, safely (the old file stays until the new one is complete). */
    public static void saveText(String text, Path file) throws IOException {
        atomicWrite(file, out -> out.write(text.getBytes(StandardCharsets.UTF_8)));
    }

    public interface Writer {
        void write(OutputStream out) throws IOException;
    }

    static void atomicWrite(Path file, Writer writer) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp;
        try {
            tmp = Files.createTempFile(dir, ".quill-", ".tmp");
        } catch (IOException hiddenRefused) {
            // a snap may not make hidden files at the top of the home folder, so fall back to a visible name
            tmp = Files.createTempFile(dir, "quill-saving-", ".tmp");
        }
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) {
                writer.write(out);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
