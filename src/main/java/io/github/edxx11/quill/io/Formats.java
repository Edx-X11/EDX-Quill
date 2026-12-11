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
        DOC("Word 97–2003 document", ".doc", false),
        TXT("Plain text", ".txt", true),
        JSON("JSON", ".json", true),
        CRATE("RBI crate", ".rbicrate", false);

        public final String label;
        public final String extension;
        /** Whether EDX Quill can save in this type (crates are made with Export). */
        public final boolean writable;

        Kind(String label, String extension, boolean writable) {
            this.label = label;
            this.extension = extension;
            this.writable = writable;
        }

        public static Kind byName(String fileName) {
            String n = fileName.toLowerCase(Locale.ROOT);
            if (n.endsWith(".docx") || n.endsWith(".docm") || n.endsWith(".dotx")) return DOCX;
            if (n.endsWith(".doc") || n.endsWith(".dot") || n.endsWith(".rtf")) return DOC;
            if (n.endsWith(".json")) return JSON;
            if (n.endsWith(".rbicrate")) return CRATE;
            return TXT;
        }
    }

    /** A file that was opened, and the type it turned out to be. */
    public record Opened(Doc doc, Kind kind) {
    }

    private Formats() {
    }

    public static Opened open(Path file) throws IOException {
        long size = Files.size(file);
        if (size > MAX_FILE) throw new IOException("This file is " + (size >> 20) + " MB. EDX Quill opens files up to 200 MB.");
        byte[] data = Files.readAllBytes(file);
        String name = file.getFileName().toString();
        Kind kind = sniff(data, name);
        return new Opened(read(data, kind), kind);
    }

    /** What a file really is: the contents win over the name (a .doc that is really a .docx still opens). */
    public static Kind sniff(byte[] data, String name) {
        if (CrateExport.looksLike(data)) return Kind.CRATE;
        if (data.length >= 4 && data[0] == 'P' && data[1] == 'K' && data[2] == 3 && data[3] == 4) return Kind.DOCX;
        if (Cfb.looksLike(data)) return Kind.DOC;
        String head = new String(data, 0, Math.min(data.length, 16), StandardCharsets.ISO_8859_1).stripLeading();
        if (head.startsWith("{\\rtf")) return Kind.DOC;
        Kind byName = Kind.byName(name);
        return byName == Kind.DOCX || byName == Kind.CRATE ? Kind.TXT : byName;
    }

    static Doc read(byte[] data, String name) throws IOException {
        return read(data, sniff(data, name));
    }

    public static Doc read(byte[] data, Kind kind) throws IOException {
        try {
            return switch (kind) {
                case DOCX -> DocxReader.read(new ByteArrayInputStream(data));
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
            case TXT -> atomicWrite(file, out -> out.write(TextIO.write(doc)));
            case JSON -> atomicWrite(file, out -> out.write(QuillJson.write(doc).getBytes(StandardCharsets.UTF_8)));
            case CRATE -> CrateExport.write(doc, file);
            case DOC -> throw new IOException("EDX Quill can't save the old .doc format. Save as .docx instead: Word 2007 and later open it.");
        }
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
        Path tmp = Files.createTempFile(dir, ".quill-", ".tmp");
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
