package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.model.Doc;
import org.junit.jupiter.api.Test;
import xyz.etworks.rbicrate.CrateKind;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.VerificationReport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Crates EDX Quill writes are valid v1.0 crates, and a crate is never opened without being verified. */
class CrateExportTest {

    @Test
    void writesAVerifiedQuillDocCrateThatOpensAgain() throws Exception {
        Doc d = Samples.everything();
        Path crate = Files.createTempDirectory("quill").resolve("My notes: draft?.rbicrate");
        Formats.save(d, crate, Formats.Kind.CRATE);

        VerificationReport r = CrateReader.verify(crate);
        assertTrue(r.isVerified(), () -> r.issues().toString());
        assertEquals(CrateKind.QUILL_DOC, r.manifest().kind());
        String primary = r.manifest().metaString("primaryFile");
        assertNotNull(r.manifest().entry(primary), "meta.primaryFile names a file in the crate");
        assertTrue(primary.endsWith(".quill.json"));
        assertEquals(d.meta().title().isBlank() ? "My notes: draft?" : d.meta().title(), r.manifest().name());

        Formats.Opened back = Formats.open(crate);
        assertEquals(Formats.Kind.CRATE, back.kind());
        assertEquals(d.body(), back.doc().body());
    }

    @Test
    void fileNamesInsideAreSafeButTheCrateKeepsTheTypedName() {
        assertEquals("My notes_ draft_", CrateExport.safeName("My notes: draft?"));
        assertEquals("My notes: draft?", CrateExport.displayName("My notes: draft?", "fallback"));
        assertEquals("fallback", CrateExport.displayName("  ", "fallback"));
    }

    @Test
    void aTamperedFileIsRefused() throws Exception {
        Path crate = crate(true, "application/x-rbicrate", false);
        IOException e = assertThrows(IOException.class, () -> Formats.open(crate));
        assertTrue(e.getMessage().contains("failed its checks"), e.getMessage());
    }

    @Test
    void aDamagedOrMissingHeaderDoesNotSkipTheChecks() throws Exception {
        // tampered content behind a compressed mimetype, and behind no mimetype at all: both must be refused,
        // not opened as a plain zip
        for (Path crate : new Path[]{crate(true, "application/x-rbicrate", true), crate(true, null, false)}) {
            assertThrows(IOException.class, () -> Formats.open(crate), crate.getFileName().toString());
            Path renamed = Files.move(crate, crate.resolveSibling(crate.getFileName() + ".zip"));
            assertThrows(IOException.class, () -> Formats.open(renamed), "a crate stays a crate whatever its name");
        }
    }

    @Test
    void aGoodCrateWithoutTheHeaderIsStillCheckedNotTrusted() throws Exception {
        Path crate = crate(false, null, false);
        assertThrows(IOException.class, () -> Formats.open(crate), "no mimetype: the header check fails");
    }

    @Test
    void somethingNamedRbicrateThatIsntAZipIsNotOpenedAsText() throws Exception {
        Path f = Files.createTempDirectory("quill").resolve("note.rbicrate");
        Files.writeString(f, "hello, not a zip");
        IOException e = assertThrows(IOException.class, () -> Formats.open(f));
        assertTrue(e.getMessage().contains("isn't a readable ZIP"), e.getMessage());
    }

    /** A hand-made crate holding files/doc.txt, optionally changed after sealing, with the given mimetype. */
    private static Path crate(boolean tamper, String mimetype, boolean compressMimetype) throws Exception {
        byte[] good = "Original text.\n".getBytes(StandardCharsets.UTF_8);
        byte[] stored = tamper ? "Changed text!!\n".getBytes(StandardCharsets.UTF_8) : good;
        String manifest = "{\"specVersion\":\"1.0\",\"kind\":\"quill-doc\",\"id\":\"9b2f8f1e-3c51-4d7e-a2f7-0b5c1a8e6d41\","
                + "\"name\":\"t\",\"created\":\"2026-12-13T12:00:00Z\",\"entries\":[{\"path\":\"files/doc.txt\",\"size\":"
                + good.length + ",\"sha256\":\"" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(good)) + "\"}]}";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            if (mimetype != null) {
                ZipEntry m = new ZipEntry("mimetype");
                byte[] mt = mimetype.getBytes(StandardCharsets.US_ASCII);
                if (!compressMimetype) {
                    m.setMethod(ZipEntry.STORED);
                    m.setSize(mt.length);
                    java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                    crc.update(mt);
                    m.setCrc(crc.getValue());
                }
                z.putNextEntry(m);
                z.write(mt);
                z.closeEntry();
            }
            z.putNextEntry(new ZipEntry("rbi-crate.json"));
            z.write(manifest.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("files/doc.txt"));
            z.write(stored);
            z.closeEntry();
        }
        Path f = Files.createTempDirectory("quill").resolve("doc.rbicrate");
        Files.write(f, bytes.toByteArray());
        try (ZipFile check = new ZipFile(f.toFile()); InputStream in = check.getInputStream(check.getEntry("files/doc.txt"))) {
            assertArrayEquals(stored, in.readAllBytes());
        }
        return f;
    }
}
