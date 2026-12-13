package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class FormatsTest {

    @TempDir
    Path dir;

    // ------------------------------------------------------------------------------------- text

    @Test
    void textEncodingsAreRecognised() {
        String s = "café 🐑 日本語\nline two";
        assertEquals(s, TextIO.decode(s.getBytes(StandardCharsets.UTF_8)));
        assertEquals(s, TextIO.decode(concat(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, s.getBytes(StandardCharsets.UTF_8))));
        assertEquals(s, TextIO.decode(concat(new byte[]{(byte) 0xFF, (byte) 0xFE}, s.getBytes(StandardCharsets.UTF_16LE))));
        assertEquals(s, TextIO.decode(concat(new byte[]{(byte) 0xFE, (byte) 0xFF}, s.getBytes(StandardCharsets.UTF_16BE))));
        assertEquals("plain ascii", TextIO.decode("plain ascii".getBytes(StandardCharsets.UTF_16LE)));
        assertEquals("café", TextIO.decode("café".getBytes(Charset.forName("windows-1252"))));
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    @Test
    void textLineEndingsAllSplitParagraphs() {
        Doc d = TextIO.read("a\r\nb\rc\nd".getBytes(StandardCharsets.UTF_8));
        assertEquals(4, d.body().size());
        assertEquals("a\nb\nc\nd\n", d.plainText());
    }

    @Test
    void textRoundTripKeepsEveryLine() throws IOException {
        Path f = dir.resolve("notes.txt");
        String text = "first\n\n  indented\ttab\nlast";
        Files.writeString(f, text);
        Formats.Opened o = Formats.open(f);
        assertEquals(Formats.Kind.TXT, o.kind());
        Formats.save(o.doc(), f, Formats.Kind.TXT);
        assertEquals(text, Files.readString(f).replace(System.lineSeparator(), "\n"));
    }

    // ------------------------------------------------------------------------------------- json

    @Test
    void quillJsonRoundTrip() {
        Doc d = Samples.everything();
        assertEquals(d, QuillJson.read(QuillJson.write(d)));
    }

    @Test
    void otherJsonOpensAsIndentedText() {
        Doc d = QuillJson.read("{\"name\":\"rbi\",\"list\":[1,2,{\"a\":null}]}");
        assertTrue(d.plainText().contains("\"name\": \"rbi\""), d.plainText());
        assertTrue(d.body().size() > 3, "one line per paragraph");
    }

    @Test
    void newerQuillJsonIsRefusedClearly() {
        IOException e = assertThrows(IOException.class, () -> Formats.read(
                "{\"format\":\"edx-quill\",\"version\":99,\"body\":[]}".getBytes(StandardCharsets.UTF_8), Formats.Kind.JSON));
        assertTrue(e.getMessage().contains("newer"), e.getMessage());
    }

    @Test
    void brokenJsonSaysWhere() {
        IOException e = assertThrows(IOException.class, () -> Formats.read("{\"a\": [1, 2,}".getBytes(StandardCharsets.UTF_8), Formats.Kind.JSON));
        assertTrue(e.getMessage().contains("mistake"), e.getMessage());
    }

    // ------------------------------------------------------------------------------------ crate

    @Test
    void crateHoldsTheDocumentThreeWaysWithChecksums() throws IOException {
        Doc d = Samples.everything();
        Path crate = dir.resolve("Report.rbicrate");
        Formats.save(d, crate, Formats.Kind.CRATE);
        byte[] bytes = Files.readAllBytes(crate);
        assertTrue(CrateExport.looksLike(bytes), "starts with the RBI crate signature");
        Map<String, byte[]> entries = new java.util.LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) entries.put(e.getName(), z.readAllBytes());
        }
        assertEquals(List.of("mimetype", "rbi-crate.json", "files/Report.docx", "files/Report.quill.json", "files/Report.txt"),
                List.copyOf(entries.keySet()));
        assertEquals("mimetypeapplication/x-rbicrate", new String(bytes, 30, 30, StandardCharsets.US_ASCII));
        Map<?, ?> manifest = (Map<?, ?>) Json.parse(new String(entries.get("rbi-crate.json"), StandardCharsets.UTF_8));
        assertEquals("1.0", manifest.get("specVersion"));
        assertEquals("quill-doc", manifest.get("kind"));
        assertEquals("files/Report.quill.json", ((Map<?, ?>) manifest.get("meta")).get("primaryFile"));
        for (Object f : (List<?>) manifest.get("entries")) {
            Map<?, ?> m = (Map<?, ?>) f;
            assertEquals(CrateExport.sha256(entries.get((String) m.get("path"))), m.get("sha256"));
        }
        // the RBI Crate library agrees it's a valid crate
        assertTrue(xyz.etworks.rbicrate.CrateReader.verify(crate).isVerified());
        Formats.Opened back = Formats.open(crate);
        assertEquals(Formats.Kind.CRATE, back.kind());
        assertEquals(d, back.doc());
    }

    @Test
    void tamperedCratesAreRefused() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CrateExport.write(Samples.everything(), "x", out);
        byte[] b = out.toByteArray();
        // change one byte inside the stored mimetype-free part: rewrite the quill json entry's content
        // rewrite the crate with one changed byte in the .quill.json copy, the one EDX Quill opens
        ByteArrayOutputStream rewritten = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(b)); java.util.zip.ZipOutputStream o = new java.util.zip.ZipOutputStream(rewritten)) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                byte[] data = in.readAllBytes();
                if (e.getName().endsWith(".quill.json")) data[10] ^= 0x01;
                ZipEntry copy = new ZipEntry(e.getName());
                if (e.getName().equals("mimetype")) {
                    copy.setMethod(ZipEntry.STORED);
                    copy.setSize(data.length);
                    copy.setCompressedSize(data.length);
                    java.util.zip.CRC32 c = new java.util.zip.CRC32();
                    c.update(data);
                    copy.setCrc(c.getValue());
                }
                o.putNextEntry(copy);
                o.write(data);
                o.closeEntry();
            }
        }
        IOException ex = assertThrows(IOException.class, () -> CrateExport.read(new ByteArrayInputStream(rewritten.toByteArray())));
        assertTrue(ex.getMessage().contains("failed its checks"), ex.getMessage());
    }

    @Test
    void cratesFromEarlierVersionsStillOpen() throws IOException {
        // what EDX Quill wrote before: application/vnd.rbi.crate and an "rbi-crate" format 2 manifest
        byte[] json = QuillJson.write(Samples.everything()).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream old = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(old)) {
            byte[] type = "application/vnd.rbi.crate".getBytes(StandardCharsets.US_ASCII);
            ZipEntry mt = new ZipEntry("mimetype");
            mt.setMethod(ZipEntry.STORED);
            mt.setSize(type.length);
            mt.setCompressedSize(type.length);
            java.util.zip.CRC32 c = new java.util.zip.CRC32();
            c.update(type);
            mt.setCrc(c.getValue());
            z.putNextEntry(mt);
            z.write(type);
            z.closeEntry();
            z.putNextEntry(new ZipEntry("files/Old.quill.json"));
            z.write(json);
            z.closeEntry();
            z.putNextEntry(new ZipEntry("rbi-crate.json"));
            z.write(("{\"format\":\"rbi-crate\",\"formatVersion\":2,\"label\":\"Old\",\"packedBy\":\"EDX Quill\",\"packedAt\":\"2026-12-01T10:00:00Z\","
                    + "\"files\":[{\"path\":\"Old.quill.json\",\"sha256\":\"" + CrateExport.sha256(json) + "\",\"bytes\":" + json.length + "}]}")
                    .getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        assertTrue(CrateExport.looksLike(old.toByteArray()));
        assertEquals(Samples.everything(), CrateExport.read(new ByteArrayInputStream(old.toByteArray())));
    }

    @Test
    void crateNamesAreMadeSafe() {
        assertEquals("a_b_c", CrateExport.safeName("a/b\\c"));
        assertEquals("document", CrateExport.safeName("..."));
        assertEquals("Report", CrateExport.safeName("Report.docx"));
    }

    // ------------------------------------------------------------------------------------ sniffing

    @Test
    void contentsWinOverTheName() throws IOException {
        byte[] docx = Samples.resource("corpus.docx");
        assertEquals(Formats.Kind.DOCX, Formats.sniff(docx, "actually.doc"));
        assertEquals(Formats.Kind.DOC, Formats.sniff(Samples.resource("corpus.doc"), "renamed.docx"));
        assertEquals(Formats.Kind.DOC, Formats.sniff("{\\rtf1 hi}".getBytes(StandardCharsets.US_ASCII), "x.txt"));
        assertEquals(Formats.Kind.TXT, Formats.sniff("hello".getBytes(StandardCharsets.US_ASCII), "x.docx"));
        assertEquals(Formats.Kind.JSON, Formats.sniff("{}".getBytes(StandardCharsets.US_ASCII), "x.json"));
    }

    @Test
    void savingIsAtomic() throws IOException {
        Path f = dir.resolve("doc.docx");
        Formats.save(Samples.everything(), f, Formats.Kind.DOCX);
        Formats.save(Samples.everything(), f, Formats.Kind.DOCX);
        try (var files = Files.list(dir)) {
            assertEquals(List.of("doc.docx"), files.map(p -> p.getFileName().toString()).toList(), "no temp files left behind");
        }
        assertThrows(IOException.class, () -> Formats.save(Samples.everything(), dir.resolve("x.doc"), Formats.Kind.DOC));
    }

    @Test
    void emptyDocumentsWork() throws IOException {
        Doc empty = Doc.empty();
        for (Formats.Kind k : List.of(Formats.Kind.DOCX, Formats.Kind.TXT, Formats.Kind.JSON, Formats.Kind.CRATE)) {
            Path f = dir.resolve("empty" + k.extension);
            Formats.save(empty, f, k);
            Doc back = Formats.open(f).doc();
            assertEquals("", back.plainText().strip(), k.name());
            assertEquals(1, back.body().size(), k.name());
            assertTrue(back.body().getFirst() instanceof Block.Para);
        }
    }
}
