package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.io.Formats;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Text in columns: on paper, in files and in the editor. */
class ColumnsTest {

    @TempDir
    Path dir;

    private static Block.Para p(String s) {
        return Block.Para.of(Style.NORMAL, s);
    }

    private static final Block.Columns TWO = new Block.Columns(2, 24, true);

    /** Every line on paper: {page, left, top, bottom} and its words. */
    private record Put(int page, double x, double top, double bottom, String text) {
    }

    private static List<Put> lines(Doc d) {
        PageLayout l = PageLayout.of(d);
        List<Put> out = new ArrayList<>();
        PageLayout.onSwing(() -> {
            for (int i = 0; i < l.pageCount(); i++) for (PageLayout.Line x : l.lines(i)) out.add(new Put(i, x.box().getX(), x.box().getY(), x.box().getMaxY(), x.text().strip()));
        });
        return out;
    }

    private static Put find(List<Put> l, String start) {
        return l.stream().filter(x -> x.text().startsWith(start)).findFirst().orElseThrow(() -> new AssertionError("missing: " + start));
    }

    @Test
    void sideBySideAndLevel() {
        List<Block> b = new ArrayList<>(List.of(p("Above."), TWO));
        for (int i = 0; i < 10; i++) b.add(p("L" + i + "."));
        b.add(Block.Columns.ONE);
        b.add(p("Below."));
        List<Put> l = lines(new Doc(Doc.Meta.DEFAULT, b));
        assertEquals(find(l, "L0.").top(), find(l, "L5.").top(), 1, "both columns start level");
        assertTrue(find(l, "L5.").x() > find(l, "L0.").x() + 200);
        assertEquals(find(l, "L4.").x(), find(l, "L0.").x(), 1);
        assertTrue(find(l, "Below.").top() > find(l, "L4.").bottom() && find(l, "Below.").x() == find(l, "Above.").x());
    }

    @Test
    void theLastColumnsFillUpFirst() {
        List<Block> b = new ArrayList<>(List.of(TWO));
        for (int i = 0; i < 10; i++) b.add(p("L" + i + "."));
        List<Put> l = lines(new Doc(Doc.Meta.DEFAULT, b));
        assertEquals(1, l.stream().filter(x -> x.text().startsWith("L")).mapToLong(x -> Math.round(x.x())).distinct().count(), "as Word does it");
        b.add(5, new Block.ColumnBreak());
        l = lines(new Doc(Doc.Meta.DEFAULT, b));
        assertEquals(find(l, "L0.").top(), find(l, "L4.").top(), 1, "a column break moves on");
    }

    @Test
    void aHeadingStaysWithItsText() {
        for (int n = 1; n < 60; n++) {
            List<Block> b = new ArrayList<>();
            for (int i = 0; i < n; i++) b.add(p("L" + i + "."));
            b.add(Block.Para.of(Style.HEADING1, "Heading"));
            b.add(p("Its text."));
            List<Put> l = lines(new Doc(Doc.Meta.DEFAULT, b));
            assertEquals(find(l, "Heading").page(), find(l, "Its text.").page(), n + " lines before it");
        }
    }

    /** As in Word and LibreOffice: at least two lines of a paragraph on either side of a page's or column's end. */
    @Test
    void noLineIsLeftAlone() {
        for (int n = 1; n < 45; n++) {
            for (Block.Columns c : List.of(Block.Columns.ONE, TWO)) {
                List<Block> b = new ArrayList<>(List.of(c));
                for (int i = 0; i < n; i++) b.add(p("short"));
                for (int i = 0; i < 6; i++) b.add(p("zebra ".repeat(25 + 14 * i)));
                if (n % 2 == 0) b.addAll(List.of(Block.Columns.ONE, p("under")));
                int run = 0;
                int total = 0;
                List<Put> l = lines(new Doc(Doc.Meta.DEFAULT, b));
                for (int i = 0; i < l.size(); i++) {
                    if (!l.get(i).text().startsWith("zebra")) continue;
                    total += l.get(i).text().split(" ").length;
                    run++;
                    boolean ends = i == l.size() - 1 || l.get(i + 1).top() < l.get(i).top() || l.get(i + 1).page() != l.get(i).page() || l.get(i + 1).top() - l.get(i).top() > 24;
                    if (!ends) continue;
                    assertTrue(run > 1, n + " before, " + c + ": alone: " + l.get(i));
                    run = 0;
                }
                assertEquals(6 * 25 + 14 * 15, total);
            }
        }
    }

    /** Whatever's in the document, every line is on paper once, in order, and on top of nothing else. */
    @Test
    void nothingLostAndNothingCovered() {
        for (int seed = 0; seed < 25; seed++) {
            Random r = new Random(seed);
            List<Block> b = new ArrayList<>();
            int n = 40 + r.nextInt(120);
            for (int i = 0; i < n; i++) {
                int k = r.nextInt(100);
                if (k < 8) b.add(new Block.Columns(1 + r.nextInt(4), r.nextInt(40), r.nextBoolean()));
                else if (k < 10) b.add(new Block.ColumnBreak());
                else if (k < 12) b.add(new Block.PageBreak());
                String s = "L" + i + "." + " words".repeat(r.nextInt(25));
                if (k >= 90) b.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain(s), Run.of(new Note("N" + i + "." + " more".repeat(r.nextInt(30)))))));
                else b.add(Block.Para.of(k > 80 ? Style.HEADING2 : Style.NORMAL, s));
            }
            List<Put> l = lines(new Doc(Doc.Meta.DEFAULT, b));
            int next = 0;
            for (Put x : l) {
                if (!x.text().matches("L\\d+\\..*")) continue;
                assertEquals("L" + next, x.text().substring(0, x.text().indexOf('.')), "seed " + seed);
                next++;
            }
            assertEquals(n, next, "seed " + seed + ": every paragraph");
            int words = l.stream().mapToInt(x -> x.text().split("words", -1).length - 1).sum();
            int wanted = b.stream().mapToInt(x -> x instanceof Block.Para q ? q.text().split("words", -1).length - 1 : 0).sum();
            assertEquals(wanted, words, "seed " + seed + ": every word");
            for (int i = 0; i < l.size(); i++) {
                Put x = l.get(i);
                assertTrue(x.bottom() <= 1123, "seed " + seed + ": off the page: " + x);
                for (int j = i + 1; j < l.size() && l.get(j).page() == x.page(); j++) {
                    Put y = l.get(j);
                    boolean beside = Math.abs(x.x() - y.x()) > 60;
                    assertTrue(beside || y.top() >= x.bottom() - 4 || y.bottom() <= x.top() + 4 || Math.abs(x.top() - y.top()) < 5 && Math.abs(x.x() - y.x()) > 10, "seed " + seed + ": " + x + " covers " + y);
                }
            }
        }
    }

    @Test
    void filesKeepThem() throws Exception {
        List<Block> body = List.of(Block.Para.of(Style.TITLE, "News"), TWO, p("One."), new Block.ColumnBreak(), p("Two."), new Block.Columns(3, 18, false), p("Three."), Block.Columns.ONE, p("Four."), new Block.PageBreak(), new Block.Columns(4, 12.5f, false), p("Five."));
        for (Formats.Kind k : new Formats.Kind[]{Formats.Kind.DOCX, Formats.Kind.ODT, Formats.Kind.HTML, Formats.Kind.JSON}) {
            Path f = dir.resolve("c" + k.extension);
            Formats.save(new Doc(Doc.Meta.DEFAULT, body), f, k);
            Formats.Opened o = Formats.open(f);
            assertEquals(body, o.doc().body(), k.name());
            assertFalse(o.extras().any(), k.name() + " " + o.extras().list());
        }
    }

    @Test
    void wordsOwnSections() throws Exception {
        String sect = "<w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("word/document.xml"));
            z.write(("<w:document xmlns:w=\"" + io.github.edxx11.quill.math.Xml.WORD + "\"><w:body>"
                    + "<w:p><w:pPr><w:sectPr>" + sect + "<w:cols w:space=\"708\"/></w:sectPr></w:pPr><w:r><w:t>Title</w:t></w:r></w:p>"
                    + "<w:p><w:r><w:t>News</w:t></w:r></w:p>"
                    + "<w:p><w:pPr><w:sectPr><w:type w:val=\"continuous\"/>" + sect + "<w:cols w:num=\"2\" w:sep=\"1\" w:space=\"480\"/></w:sectPr></w:pPr></w:p>"
                    + "<w:p><w:r><w:t>Next page</w:t></w:r></w:p><w:sectPr>" + sect + "<w:cols w:space=\"708\"/></w:sectPr></w:body></w:document>").getBytes(StandardCharsets.UTF_8));
        }
        Path f = dir.resolve("word.docx");
        Files.write(f, out.toByteArray());
        Formats.Opened o = Formats.open(f);
        assertEquals(List.of(p("Title"), TWO, p("News"), p(""), new Block.PageBreak(), Block.Columns.ONE, p("Next page")), o.doc().body());
        assertEquals("", o.extras().list());
    }

    @Test
    void picturesFitTheirColumn() {
        Picture wide = new Picture(new byte[]{1}, "image/png", 400, 200, "");
        List<Block> out = Block.Columns.fitted(List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.of(wide))), TWO, new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.of(wide)))), 451);
        assertEquals(400, ((Picture) ((Block.Para) out.get(0)).runs().getFirst().inline()).width());
        assertEquals(212.5, ((Picture) ((Block.Para) out.get(2)).runs().getFirst().inline()).width(), 0.3);
    }

    @Test
    void inTheEditor() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            EditorPane e = new EditorPane(new QuillDocument(Theme.Paper.WHITE, 1f, 600));
            List<Block> was = List.of(Block.Para.of(Style.TITLE, "T"), p("aaa"), Block.Para.of(Style.HEADING1, "bbb"), new Block.Rule(), p("ccc"));
            e.load(new Doc(Doc.Meta.DEFAULT, was));
            String t = e.getText();
            e.select(t.indexOf("aaa") + 1, t.indexOf("bbb") + 2);
            e.setColumns(TWO);
            assertEquals(List.of(was.get(0), TWO, was.get(1), was.get(2), Block.Columns.ONE, was.get(3), was.get(4)), e.quillDocument().toDoc(Doc.Meta.DEFAULT).body());
            QuillDocument d = e.quillDocument();
            assertEquals(284, d.widthAt(e.getText().indexOf("aaa")));
            assertEquals(600, d.widthAt(e.getText().indexOf("ccc")));
            e.undo();
            assertEquals(was, d.toDoc(Doc.Meta.DEFAULT).body(), "undone in one go");
            e.redo();
            e.setCaretPosition(e.getText().indexOf("bbb"));
            e.setColumns(Block.Columns.ONE);
            assertEquals(was, d.toDoc(Doc.Meta.DEFAULT).body(), "back to one column leaves no marks");
            e.setCaretPosition(e.getText().indexOf("ccc"));
            e.setColumns(new Block.Columns(3, 18, false));
            assertEquals(new Block.Columns(3, 18, false), d.toDoc(Doc.Meta.DEFAULT).body().getFirst(), "with nothing selected it's for the whole part");
        });
    }
}
