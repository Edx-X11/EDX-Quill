package io.github.edxx11.quill.io;

import io.github.edxx11.quill.OfficeSample;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Damaged files: what can be read comes back, the rest is refused with a plain message. */
class RepairTest {

    @TempDir
    Path tmp;

    private static byte[] zip(Map<String, byte[]> parts) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            for (var e : parts.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        return o.toByteArray();
    }

    private static List<Block> lines() {
        List<Block> l = new ArrayList<>();
        l.add(Block.Para.of(Style.HEADING1, "Café & <co>"));
        for (int i = 0; i < 400; i++) l.add(Block.Para.of(Style.NORMAL, "Line " + i + " " + Integer.toHexString(i * 7919)));
        return l;
    }

    private Formats.Opened open(Formats.Kind kind, byte[] b) throws IOException {
        Path f = tmp.resolve("damaged" + kind.extension);
        Files.write(f, b);
        return Formats.open(f);
    }

    private byte[] saved(Doc d, Formats.Kind kind) throws IOException {
        Path f = tmp.resolve("sound" + kind.extension);
        Formats.save(d, f, kind);
        return Files.readAllBytes(f);
    }

    /** A document's main part, changed by hand. */
    private byte[] edit(Doc d, Formats.Kind kind, String part, UnaryOperator<String> how) throws IOException {
        Map<String, byte[]> m = Repair.unzip(saved(d, kind));
        m.computeIfPresent(part, (k, v) -> how.apply(new String(v, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8));
        return zip(m);
    }

    private static final Formats.Kind[] KINDS = {Formats.Kind.DOCX, Formats.Kind.ODT};

    private static String main(Formats.Kind k) {
        return k == Formats.Kind.DOCX ? "word/document.xml" : "content.xml";
    }

    @Test
    void mendingASoundFileChangesNothing() throws IOException {
        for (Formats.Kind k : KINDS) {
            byte[] b = saved(OfficeSample.doc(), k);
            assertEquals(Formats.read(b, k).body(), Repair.read(b).body(), k.label);
            assertFalse(open(k, b).repaired());
        }
    }

    @Test
    void aFileCutShortKeepsItsBeginning() throws IOException {
        for (Formats.Kind k : KINDS) {
            byte[] b = saved(new Doc(Doc.Meta.DEFAULT, lines()), k);
            byte[] d = new byte[0];
            // cut in the middle of the text
            for (int i = 0; i + 60 < b.length; i++) if (new String(b, i, main(k).length(), StandardCharsets.ISO_8859_1).equals(main(k))) {
                int packed = Math.max(3000, b.length / 4);
                d = Arrays.copyOf(b, i + packed);
                break;
            }
            Formats.Opened o = open(k, d);
            assertTrue(o.repaired());
            assertTrue(o.doc().body().size() > 100, k.label + " " + o.doc().body().size());
            assertEquals(lines().subList(0, 90), o.doc().body().subList(0, 90), k.label);
        }
    }

    @Test
    void lostTagsLoseLittle() throws IOException {
        Doc d = new Doc(Doc.Meta.DEFAULT, lines());
        for (Formats.Kind k : KINDS) {
            List<UnaryOperator<String>> harm = List.of(
                    s -> s.replaceFirst("(Line 20 \\w+)</", "$1"),
                    s -> s.replaceFirst("(Line 30 \\w+</[^>]+>)</[^>]+>", "$1"),
                    s -> s.replaceFirst("Line 40", "Line & 40 \uFFFF"),
                    s -> s.replaceFirst("<(w:document|office:document-content)[^>]*>", ""),
                    s -> s.replaceFirst("<(w:body|office:text)>", ""),
                    s -> s.substring(0, s.length() * 9 / 10));
            for (int i = 0; i < harm.size(); i++) {
                Formats.Opened o = open(k, edit(d, k, main(k), harm.get(i)));
                assertTrue(o.repaired(), k.label + " " + i);
                assertTrue(o.doc().plainText().length() > d.plainText().length() * 0.85, k.label + " " + i + ": " + o.doc().body().size());
                assertEquals(d.body().getFirst(), o.doc().body().getFirst(), k.label + " " + i);
            }
        }
    }

    @Test
    void brokenStylesDontTakeTheTextWithThem() throws IOException {
        Doc d = new Doc(Doc.Meta.DEFAULT, lines());
        assertEquals(d.plainText(), open(Formats.Kind.DOCX, edit(d, Formats.Kind.DOCX, "word/styles.xml", s -> "nothing here")).doc().plainText());
        assertEquals(d.plainText(), open(Formats.Kind.ODT, edit(d, Formats.Kind.ODT, "styles.xml", s -> s.substring(0, 500))).doc().plainText());
    }

    @Test
    void whatCantBeReadIsRefusedPlainly() {
        for (Formats.Kind k : KINDS) {
            IOException e = assertThrows(IOException.class, () -> open(k, Arrays.copyOf(saved(OfficeSample.doc(), k), 200)));
            assertFalse(e.getMessage().isBlank());
            byte[] junk = new byte[5000];
            new java.util.Random(1).nextBytes(junk);
            assertThrows(IOException.class, () -> open(k, junk), k.label);
        }
    }

    /** Characters no file can hold never reach one, so what's saved always opens again. */
    @Test
    void oddCharactersAreLeftOut() throws IOException {
        Doc d = new Doc(Doc.Meta.DEFAULT.withTitle("T\uFFFF"), List.of(Block.Para.of(Style.NORMAL, "a\uFFFFb\uFFFEc\u0001d\uD800e\uD83C\uDF39f\uDF39")));
        for (Formats.Kind k : new Formats.Kind[]{Formats.Kind.DOCX, Formats.Kind.ODT, Formats.Kind.HTML}) {
            Formats.Opened o = open(k, saved(d, k));
            assertFalse(o.repaired());
            assertEquals("abcde\uD83C\uDF39f", o.doc().plainText().strip(), k.label);
        }
    }
}
