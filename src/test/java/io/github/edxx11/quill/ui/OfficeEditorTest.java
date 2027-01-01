package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.OfficeSample;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;

import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pictures, notes, comments, colours, spacing and rich tables in the editor itself. */
@org.junit.jupiter.api.extension.ExtendWith(OnSwing.class)
class OfficeEditorTest {

    private static EditorPane editor() {
        EditorPane e = new EditorPane(new QuillDocument(Theme.Paper.NIGHT, 1f, 600));
        ((javax.swing.text.DefaultCaret) e.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.ALWAYS_UPDATE);
        return e;
    }

    private static Doc doc(EditorPane e) {
        return e.quillDocument().toDoc(Doc.Meta.DEFAULT);
    }

    private static Block.Para para(EditorPane e, int i) {
        return (Block.Para) doc(e).body().get(i);
    }

    @Test
    void everythingSurvivesTheEditor() {
        EditorPane e = editor();
        Doc d = OfficeSample.doc();
        e.load(d);
        assertEquals(d.body(), doc(e).body());
        // another paper and zoom change how it looks, never what it is
        e.quietly(() -> e.quillDocument().restyle(Theme.Paper.WHITE, 1.7f, 900));
        assertEquals(d.body(), doc(e).body());
        assertFalse(e.canUndo());
    }

    @Test
    void newLinesInOneParagraph() throws Exception {
        EditorPane e = editor();
        e.setSize(400, 400);
        e.replaceSelection("one");
        e.newLine();
        e.newLine();
        e.replaceSelection("two");
        assertEquals("one\n\ntwo", para(e, 0).text());
        assertEquals(1, doc(e).body().size());
        var one = e.modelToView2D(0);
        var two = e.modelToView2D(5);
        assertEquals(one.getX(), two.getX(), 1, "a new line starts at the left");
        assertTrue(two.getY() > one.getY() + 1.8 * one.getHeight() * 0.8, "two lines down");
        Doc d = doc(e);
        e.load(d);
        assertEquals(d.body(), doc(e).body());
    }

    @Test
    void picturesInsertResizeUndo() {
        EditorPane e = editor();
        e.replaceSelection("ab");
        e.setCaretPosition(1);
        Picture p = new Picture(OfficeSample.png(40, 20), "image/png", 30, 15, "");
        e.insertInline(p);
        assertEquals(List.of(Run.plain("a"), Run.of(p), Run.plain("b")), para(e, 0).runs());
        // typing straight after a picture is text, not more picture
        e.replaceSelection("x");
        assertEquals("axb", para(e, 0).text());
        e.replaceInline(1, p.sized(60, 30).described("Sheep"));
        assertEquals(60f, ((Picture) para(e, 0).runs().get(1).inline()).width());
        assertEquals("a[Sheep]xb", para(e, 0).text());
        e.undo();
        assertEquals(30f, ((Picture) para(e, 0).runs().get(1).inline()).width());
        e.undo();
        e.undo();
        assertEquals("ab", para(e, 0).text());
        assertEquals(1, para(e, 0).runs().size());
    }

    @Test
    void footnotesNumberThemselves() {
        EditorPane e = editor();
        e.replaceSelection("one two");
        e.insertInline(new Note("second"));
        e.setCaretPosition(3);
        e.insertInline(new Note("first"));
        List<Object> icons = e.quillDocument().icons();
        assertEquals(1, e.quillDocument().noteNumber(icons.get(0)));
        assertEquals(2, e.quillDocument().noteNumber(icons.get(1)));
        // a footnote on selected words goes after them and keeps them
        e.select(0, 3);
        e.insertInline(new Note("zero"));
        assertEquals("one two", para(e, 0).text());
        assertEquals(new Note("zero"), para(e, 0).runs().get(1).inline());
    }

    @Test
    void coloursAndScripts() {
        EditorPane e = editor();
        e.replaceSelection("one two three");
        e.select(4, 7);
        e.setTextColor("C00000");
        e.setHighlight("FFFF00");
        e.toggle(Mark.SUPERSCRIPT);
        Run r = para(e, 0).runs().get(1);
        assertEquals("C00000", r.color());
        assertEquals("FFFF00", r.highlight());
        assertTrue(r.has(Mark.SUPERSCRIPT));
        e.toggle(Mark.SUBSCRIPT);
        r = para(e, 0).runs().get(1);
        assertTrue(r.has(Mark.SUBSCRIPT) && !r.has(Mark.SUPERSCRIPT), "one or the other");
        // a link shows in the link colour and gives the text its own back when it goes
        e.setLink("https://a.b");
        e.setLink(null);
        assertEquals("C00000", para(e, 0).runs().get(1).color());
        e.clearFormatting();
        assertEquals(1, para(e, 0).runs().size());
    }

    @Test
    void formattingCopiesAcross() {
        EditorPane e = editor();
        e.replaceSelection("Heading\nplain");
        e.setCaretPosition(0);
        e.setStyle(Style.HEADING2);
        e.select(0, 7);
        e.toggle(Mark.ITALIC);
        e.setTextColor("1155CC");
        EditorPane.Brush b = e.pickFormatting();
        e.select(8, 13);
        e.applyFormatting(b);
        assertEquals(Style.HEADING2, para(e, 1).style());
        assertEquals("1155CC", para(e, 1).runs().getFirst().color());
        assertTrue(para(e, 1).runs().getFirst().has(Mark.ITALIC));
        e.undo();
        assertEquals(Block.Para.of("plain"), para(e, 1));
    }

    @Test
    void spacingAndIndents() {
        EditorPane e = editor();
        e.replaceSelection("a\nb");
        e.selectAll();
        e.setFormat(f -> f.withLine(2f).withSpace(6, 0));
        assertEquals(new ParaFormat(2f, 6, 0, 0, 0, false), para(e, 1).format());
        e.indentAny(1);
        assertEquals(36f, para(e, 0).format().indent());
        e.indentAny(-1);
        e.indentAny(-1);
        assertEquals(0f, para(e, 0).format().indent());
        // a style change keeps spacing chosen by hand
        e.setStyle(Style.QUOTE);
        assertEquals(2f, para(e, 0).format().line());
    }

    @Test
    void checklists() {
        EditorPane e = editor();
        e.replaceSelection("[] ");
        e.markdownShortcut();
        e.replaceSelection("milk");
        assertEquals(Style.CHECKLIST, para(e, 0).style());
        e.setFormat(f -> f.withChecked(true));
        assertTrue(para(e, 0).format().checked());
        e.getActionMap().get("quill.enter").actionPerformed(new ActionEvent(e, ActionEvent.ACTION_PERFORMED, null));
        e.replaceSelection("eggs");
        assertTrue(para(e, 0).format().checked());
        assertFalse(para(e, 1).format().checked(), "a new item starts unticked");
        e.setStyle(Style.NORMAL);
        assertFalse(para(e, 1).format().checked());
    }

    @Test
    void comments() {
        EditorPane e = editor();
        e.replaceSelection("one two three");
        e.select(4, 7);
        Comment c = new Comment("E", "why?");
        e.setComment(c);
        assertEquals(c, para(e, 0).runs().get(1).comment());
        // typing after commented text isn't commented
        e.setCaretPosition(7);
        ((QuillEditorKit) e.getEditorKit()).refreshInputAttributes(e);
        e.replaceSelection("!");
        assertEquals("two", para(e, 0).runs().get(1).text());
        e.setCaretPosition(0);
        assertTrue(e.nextComment());
        assertEquals("two", e.getSelectedText());
        e.setCaretPosition(5);
        e.setComment(null);
        assertFalse(e.nextComment());
    }

    @Test
    void typingTidiesItself() {
        EditorPane e = editor();
        String typed = "He said \"it's 1/2 -- done\" (c) 11/2 -> ok... ";
        for (char c : typed.toCharArray()) {
            e.replaceSelection(String.valueOf(c));
            if (c == ' ' || c == '"' || c == '\'') e.autocorrect(c);
        }
        assertEquals("He said “it’s ½ – done” © 11/2 → ok… ", para(e, 0).text());
        e.undo();
        assertEquals("ok... ", para(e, 0).text().substring(para(e, 0).text().length() - 6), "one undo gives back what was typed");
        EditorPane code = editor();
        code.setStyle(Style.CODE);
        code.replaceSelection("\"");
        code.autocorrect('"');
        assertEquals("\"", para(code, 0).text());
    }

    @Test
    void changeCase() {
        EditorPane e = editor();
        e.replaceSelection("one two");
        e.select(4, 7);
        e.toggle(Mark.BOLD);
        e.selectAll();
        e.changeCase(s -> s.toUpperCase(java.util.Locale.ROOT));
        assertEquals(List.of(Run.plain("ONE "), Run.of("TWO", Mark.BOLD)), para(e, 0).runs());
    }

    // ------------------------------------------------------------------------------------------ tables

    private static Blocks.Table table(EditorPane e) {
        for (int i = 0; i < e.quillDocument().getDefaultRootElement().getElementCount(); i++) {
            if (QuillDocument.blockOf(e.quillDocument().getDefaultRootElement().getElement(i)) instanceof Blocks.Table t) return t;
        }
        throw new AssertionError("no table");
    }

    private static Block.Table grid(String... cells) {
        List<List<List<Block.Para>>> rows = new ArrayList<>();
        for (int i = 0; i < cells.length; i += 2) rows.add(List.of(List.of(Block.Para.of(cells[i])), List.of(Block.Para.of(cells[i + 1]))));
        return new Block.Table(rows, true, List.of(0.25f, 0.75f), List.of());
    }

    private static String words(Block.Table t) {
        StringBuilder b = new StringBuilder();
        for (var r : t.rows()) {
            for (var c : r) b.append(Block.Table.cellText(c)).append('|');
            b.append('/');
        }
        return b.toString();
    }

    @Test
    void rowsColumnsAndSorting() {
        EditorPane e = editor();
        e.load(new Doc(null, List.of(grid("Name", "Cost", "b", "£10", "a", "£9", "c", ""))));
        Blocks.Table t = table(e);
        t.grid().changeSelection(1, 1, false, false);
        t.fillSelected("FFF2CC");
        t.sort(1, false);
        assertEquals("Name|Cost|/a|£9|/b|£10|/c||/", words(t.toBlock()));
        assertEquals("FFF2CC", t.toBlock().fill(2, 1), "a cell's colour moves with it");
        t.sort(0, true);
        assertEquals("Name|Cost|/c||/b|£10|/a|£9|/", words(t.toBlock()));
        t.insertColumn(1);
        assertEquals("Name||Cost|/c|||/b||£10|/a||£9|/", words(t.toBlock()));
        assertEquals("FFF2CC", t.toBlock().fill(2, 2));
        assertEquals(3, t.toBlock().widths().size());
        t.deleteColumn(0);
        t.deleteRow(1);
        assertEquals("|Cost|/|£10|/|£9|/", words(t.toBlock()));
        assertEquals("FFF2CC", t.toBlock().fill(1, 1));
        t.insertRow(1);
        assertEquals("|Cost|/||/|£10|/|£9|/", words(t.toBlock()));
        assertEquals("FFF2CC", t.toBlock().fill(2, 1));
        assertTrue(t.toBlock().header());
    }

    @Test
    void formattingWholeCells() {
        EditorPane e = editor();
        Block.Table before = grid("a", "b", "c", "d");
        e.load(new Doc(null, List.of(before)));
        Blocks.Table t = table(e);
        t.grid().changeSelection(0, 0, false, false);
        t.grid().changeSelection(1, 0, false, true);
        t.formatSelected(x -> x.toggle(Mark.BOLD));
        Block.Table after = t.toBlock();
        assertTrue(after.rows().get(0).getFirst().getFirst().runs().getFirst().has(Mark.BOLD));
        assertTrue(after.rows().get(1).getFirst().getFirst().runs().getFirst().has(Mark.BOLD));
        assertFalse(after.rows().get(1).get(1).getFirst().runs().getFirst().has(Mark.BOLD));
        t.restore(before);
        assertEquals(before, t.toBlock());
    }

    @Test
    void contentsFollowTheHeadings() {
        EditorPane e = editor();
        e.load(OfficeSample.doc());
        assertEquals(List.of("Pictures", "Colour", "Spacing", "Table"), e.quillDocument().headings().stream().map(h -> e.quillDocument().textOf(h)).toList());
        assertEquals(4, PageLayout.headingPages(OfficeSample.doc()).size());
        assertEquals(1, PageLayout.headingPages(OfficeSample.doc()).getFirst().intValue());
    }

    @Test
    void longFootnotesNeverHideText() {
        List<Block> body = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            body.add(new Block.Para(Style.NORMAL, io.github.edxx11.quill.model.Align.LEFT, 0, List.of(Run.plain("Line " + i), Run.of(new Note("Note " + i + " " + "words and more words ".repeat(12))))));
        }
        PageLayout l = PageLayout.of(new Doc(Doc.Meta.DEFAULT, body));
        StringBuilder all = new StringBuilder();
        PageLayout.onSwing(() -> {
            for (int p = 0; p < l.pageCount(); p++) {
                List<PageLayout.Line> lines = l.lines(p);
                double text = 0;
                double notes = Double.MAX_VALUE;
                for (PageLayout.Line x : lines) {
                    all.append(x.text()).append('\n');
                    if (x.text().startsWith("Line ")) text = Math.max(text, x.box().getMaxY());
                    if (x.text().startsWith("Note ")) notes = Math.min(notes, x.box().getY());
                }
                assertTrue(text <= notes + 1, "page " + (p + 1) + ": text to " + text + ", notes from " + notes);
            }
        });
        for (int i = 0; i < 60; i++) assertTrue(all.indexOf("Line " + i + "\n") >= 0 && all.indexOf("Note " + i + " ") >= 0, "line and note " + i);
    }

    @Test
    void mergingAndSplittingCells() throws Exception {
        PageLayout.onSwing(() -> {
            List<List<List<Block.Para>>> rows = new java.util.ArrayList<>();
            for (int r = 0; r < 3; r++) {
                List<List<Block.Para>> row = new java.util.ArrayList<>();
                for (int c = 0; c < 3; c++) row.add(List.of(Block.Para.of("r" + r + "c" + c)));
                rows.add(row);
            }
            Blocks.Table t = new Blocks.Table(new Block.Table(rows), Theme.Paper.WHITE, 1f, 500, () -> {
            });
            javax.swing.JTable g = t.grid();
            g.changeSelection(0, 0, false, false);
            assertFalse(t.canMerge());
            g.changeSelection(1, 1, false, true);
            assertTrue(t.canMerge());
            t.mergeSelected();
            var m = new Block.Table.Merge(0, 0, 2, 2);
            assertEquals(List.of(m), t.toBlock().merges());
            assertEquals("r0c0 r0c1 r1c0 r1c1", t.cellText(0, 0));
            java.awt.Rectangle a = g.getCellRect(0, 0, true);
            assertEquals(g.getCellRect(0, 2, true).x, a.x + a.width);
            assertEquals(g.getCellRect(2, 0, true).y, a.y + a.height);
            java.awt.Point in = new java.awt.Point(a.x + a.width - 5, a.y + a.height - 3);
            assertEquals(0, g.rowAtPoint(in));
            assertEquals(0, g.columnAtPoint(in));
            g.changeSelection(0, 0, false, false);
            g.changeSelection(0, 1, false, false);   // the right arrow
            assertEquals(2, g.getSelectedColumn());
            g.changeSelection(1, 1, false, false);   // and back again
            assertEquals(0, g.getSelectedColumn());

            t.insertRow(1);
            t.insertColumn(1);
            assertEquals(List.of(new Block.Table.Merge(0, 0, 3, 3)), t.toBlock().merges());
            t.insertColumn(0);
            assertEquals(List.of(new Block.Table.Merge(0, 1, 3, 3)), t.toBlock().merges());
            t.deleteColumn(0);
            t.deleteRow(0);   // the words move down with what's left of it
            assertEquals("r0c0 r0c1 r1c0 r1c1", t.cellText(0, 0));
            t.deleteColumn(0);
            assertEquals("r0c0 r0c1 r1c0 r1c1", t.cellText(0, 0));
            assertEquals(List.of(new Block.Table.Merge(0, 0, 2, 2)), t.toBlock().merges());

            g.changeSelection(0, 0, false, false);
            assertTrue(t.canSplit());
            t.splitSelected();
            assertEquals(List.of(), t.toBlock().merges());
            assertEquals("r0c0 r0c1 r1c0 r1c1", t.cellText(0, 0));
        });
    }
}
