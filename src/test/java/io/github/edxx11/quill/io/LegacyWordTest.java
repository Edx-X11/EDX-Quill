package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Word 97–2003 (.doc), and RTF or HTML saved with a .doc name. */
class LegacyWordTest {

    /** The same document saved by LibreOffice as Word 97 and as RTF reads the same as the .docx original. */
    @Test
    void readsWord97AndRtfLikeTheOriginal() throws IOException {
        Doc docx = DocxReader.read(new java.io.ByteArrayInputStream(Samples.resource("corpus.docx")));
        for (String name : List.of("corpus.doc", "corpus-rtf.doc")) {
            Doc d = DocReader.read(Samples.resource(name));
            assertEquals(texts(docx), texts(d), name + ": same words, same paragraphs");
            List<Block> b = d.body();
            assertEquals(Style.TITLE, ((Block.Para) b.get(0)).style(), name);
            assertEquals(Style.HEADING1, ((Block.Para) b.get(1)).style(), name);
            assertEquals(Style.HEADING2, ((Block.Para) b.get(3)).style(), name);
            assertEquals(Style.BULLET, ((Block.Para) b.get(4)).style(), name);
            assertEquals(Style.NUMBERED, ((Block.Para) b.get(6)).style(), name);
            assertEquals(Align.CENTER, ((Block.Para) b.get(8)).align(), name);
            assertEquals(Style.QUOTE, ((Block.Para) b.get(9)).style(), name);
            Block.Para marks = (Block.Para) b.get(2);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("bold") && r.has(Mark.BOLD)), name);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("italic") && r.has(Mark.ITALIC)), name);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("under") && r.has(Mark.UNDERLINE)), name);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("struck") && r.has(Mark.STRIKE)), name);
            assertTrue(b.get(10) instanceof Block.Table t && t.rows().size() == 2 && t.columns() == 3, name + " table");
            assertTrue(b.stream().anyMatch(x -> x instanceof Block.PageBreak), name + " page break");
        }
    }

    private static List<String> texts(Doc d) {
        return Arrays.stream(d.plainText().split("\n")).filter(s -> !s.equals("\f")).toList();
    }

    @Test
    void readsFontsAndSizes() throws IOException {
        // saved as Word 97 by LibreOffice: Georgia 16 pt, bold Courier New, Verdana 8 pt
        List<Run> runs = ((Block.Para) DocReader.read(Samples.resource("fonts.doc")).body().getFirst()).runs();
        assertEquals("Georgia", runs.get(0).font());
        assertEquals(16f, runs.get(0).size());
        assertTrue(runs.get(1).has(Mark.CODE), "a typewriter font reads as code, as in .docx files");
        assertTrue(runs.get(1).has(Mark.BOLD));
        assertEquals("Verdana", runs.get(2).font());
        assertEquals(8f, runs.get(2).size());
    }

    /** Made by LibreOffice from a document with a bit of everything in it. */
    @Test
    void readsPicturesColoursLinksAndMergedCells() throws IOException {
        Doc d = DocReader.read(Samples.resource("rich.doc"));
        assertTrue(d.meta().page().landscape());
        assertEquals("Loch notes", d.meta().page().header());
        assertEquals("Page {page}", d.meta().page().footer());
        assertEquals(1701, d.meta().marginTwips());
        List<Run> runs = d.paragraphs().stream().flatMap(p -> p.runs().stream()).toList();
        assertEquals("C81E1E", run(runs, "red big").color());
        assertEquals(20f, run(runs, "red big").size());
        assertEquals("FFFF00", run(runs, " yellow").highlight());
        assertTrue(run(runs, "2").has(Mark.SUBSCRIPT));
        assertEquals("https://etworks.xyz/?a=1", run(runs, "the site").link());
        assertEquals("Is this right? café", run(runs, " secret commented").comment().text());
        assertEquals("Ana", run(runs, " secret commented").comment().author());
        List<Picture> pics = runs.stream().filter(r -> r.inline() instanceof Picture).map(r -> (Picture) r.inline()).toList();
        assertEquals(List.of("image/png", "image/jpeg"), pics.stream().map(Picture::type).toList());
        assertEquals(141.75f, pics.getFirst().width(), 1f);
        Block.Table t = (Block.Table) d.body().stream().filter(b -> b instanceof Block.Table).findFirst().orElseThrow();
        assertTrue(t.header());
        assertEquals("F6C1CB", t.fills().getFirst().getFirst());
        assertTrue(t.merges().stream().anyMatch(m -> m.rows() == 3), "tall");
        assertTrue(t.merges().stream().anyMatch(m -> m.rows() == 2), "block");
        assertEquals("a0", t.rows().get(4).getFirst().getFirst().text());
        assertEquals(6, t.rows().size(), "a row too wide for its formatting page is still a row");
        assertTrue(d.plainText().contains("Indented with\ttab and\nnew line"));
    }

    @Test
    void readsNotesTextBoxesAndTrackedChanges() throws IOException {
        Doc d = DocReader.read(Samples.resource("notes.doc"));
        Block.Para first = (Block.Para) d.body().getFirst();
        assertEquals(List.of("A footnote ♥", "An endnote"), first.runs().stream().filter(r -> r.inline() instanceof Note).map(r -> ((Note) r.inline()).text()).toList());
        assertEquals("Before and after added end.", first.text(), "changes show as accepted");
        assertTrue(d.plainText().contains("Inside the box"));
    }

    private static Run run(List<Run> runs, String text) {
        return runs.stream().filter(r -> r.text().equals(text)).findFirst().orElseThrow(() -> new AssertionError("no run '" + text + "' in " + runs.stream().map(Run::text).toList()));
    }

    @Test
    void htmlSavedAsDocOpensAsText() throws IOException {
        byte[] html = "<html><head><style>p{}</style><title>T</title></head><body><h1>Big</h1><p>Hello &amp; welcome&nbsp;here</p><li>item</li></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        Doc d = DocReader.read(html);
        assertEquals(List.of("Big", "Hello & welcome here", "item"), d.body().stream().map(b -> ((Block.Para) b).text()).toList());
        assertEquals("T", d.meta().title());
        assertEquals(Style.HEADING1, ((Block.Para) d.body().get(0)).style());
    }

    @Test
    void notAWordFile() {
        IOException e = assertThrows(IOException.class, () -> DocReader.read("just some words".getBytes(StandardCharsets.UTF_8)));
        assertTrue(e.getMessage().contains("doesn't look like a Word document"));
    }

    @Test
    void encryptedFilesSaySo() throws IOException {
        byte[] doc = Samples.resource("corpus.doc").clone();
        // find the WordDocument stream's FIB in the file and set its "encrypted" flag
        int at = indexOf(doc, new byte[]{(byte) 0xEC, (byte) 0xA5});
        assertTrue(at > 0);
        doc[at + 0x0B] |= 0x01;
        IOException e = assertThrows(IOException.class, () -> DocReader.read(doc));
        assertTrue(e.getMessage().contains("password"), e.getMessage());
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        outer:
        for (int i = 512; i < hay.length - needle.length; i += 512) {
            for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }

    /** Damaged files must fail politely: an IOException with a message, never a crash or a hang. */
    @Test
    void damagedFilesFailPolitely() throws IOException {
        Random random = new Random(20261211);
        for (String name : List.of("corpus.doc", "corpus-rtf.doc", "corpus.docx", "corpus-libreoffice.docx", "rich.doc", "notes.doc")) {
            byte[] good = Samples.resource(name);
            for (int round = 0; round < 150; round++) {
                byte[] bad = good.clone();
                int flips = 1 + random.nextInt(40);
                for (int i = 0; i < flips; i++) bad[random.nextInt(bad.length)] = (byte) random.nextInt(256);
                if (round % 10 == 0) bad = Arrays.copyOf(bad, random.nextInt(bad.length));
                byte[] input = bad;
                long start = System.nanoTime();
                try {
                    Formats.read(input, name);
                } catch (IOException expected) {
                    assertTrue(expected.getMessage() != null, name + " round " + round);
                } catch (RuntimeException | StackOverflowError e) {
                    fail(name + " round " + round + " threw " + e);
                }
                assertTrue(System.nanoTime() - start < 5_000_000_000L, name + " round " + round + " took too long");
            }
        }
    }
}
