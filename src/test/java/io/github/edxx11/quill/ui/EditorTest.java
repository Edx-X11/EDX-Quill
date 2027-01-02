package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.io.QuillJson;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;

import javax.swing.text.BadLocationException;
import java.awt.event.ActionEvent;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The editor without a window: loading, formatting, keys and undo. */
@org.junit.jupiter.api.extension.ExtendWith(OnSwing.class)
class EditorTest {

    private static EditorPane editor() {
        EditorPane e = new EditorPane(new QuillDocument(Theme.Paper.NIGHT, 1f, 600));
        // tests run off the Swing thread: make the caret follow edits as it does when typing
        ((javax.swing.text.DefaultCaret) e.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.ALWAYS_UPDATE);
        return e;
    }

    private static Doc doc(EditorPane e) {
        return e.quillDocument().toDoc(Doc.Meta.DEFAULT);
    }

    private static void press(EditorPane e, String action) {
        e.getActionMap().get(action).actionPerformed(new ActionEvent(e, ActionEvent.ACTION_PERFORMED, null));
    }

    private static void type(EditorPane e, String text) {
        for (char c : text.toCharArray()) {
            if (c == '\n') press(e, "quill.enter");
            else {
                e.replaceSelection(String.valueOf(c));
                if (c == ' ') e.markdownShortcut();
            }
        }
    }

    private static Block.Para para(EditorPane e, int i) {
        return (Block.Para) doc(e).body().get(i);
    }

    @Test
    void linksDoNotSpreadToWhatIsTypedNext() {
        EditorPane e = editor();
        type(e, "Heres a link to github.");
        e.select(16, 23);
        e.setLink("https://github.com/Edx-X11/EDX-Quill");
        e.setCaretPosition(23);
        type(e, " more\nDecember");
        Block.Para first = para(e, 0);
        assertEquals("Heres a link to github. more", first.text());
        assertEquals("https://github.com/Edx-X11/EDX-Quill", first.runs().get(1).link());
        assertNull(first.runs().getLast().link());
        assertTrue(para(e, 1).runs().stream().allMatch(r -> r.link() == null), "after Enter: plain");
        // typing inside a link keeps it
        e.setCaretPosition(18);
        type(e, "X");
        assertEquals("giXthub.", para(e, 0).runs().get(1).text());
        assertEquals("https://github.com/Edx-X11/EDX-Quill", para(e, 0).runs().get(1).link());
    }

    @Test
    void enterAtTheEndOfALinkStartsPlain() {
        EditorPane e = editor();
        type(e, "site");
        e.selectAll();
        e.setLink("example.com");
        e.setCaretPosition(4);
        press(e, "quill.enter");
        type(e, "next");
        assertNull(para(e, 1).runs().getFirst().link());
        assertEquals(1, para(e, 0).runs().size());
    }

    @Test
    void fontsAndSizes() {
        EditorPane e = editor();
        type(e, "one two three");
        e.select(4, 7);
        e.setFontFamily("Georgia");
        e.setFontSize(20);
        Run two = para(e, 0).runs().get(1);
        assertEquals("two", two.text());
        assertEquals("Georgia", two.font());
        assertEquals(20f, two.size());
        assertEquals("Georgia", e.currentFont());
        assertEquals(20f, e.currentSize());
        e.growFont(1);
        assertEquals(22f, para(e, 0).runs().get(1).size());
        e.growFont(-1);
        e.growFont(-1);
        assertEquals(18f, para(e, 0).runs().get(1).size());
        // typed next to it carries on in the same font, like Word
        e.setCaretPosition(7);
        type(e, "!");
        assertEquals("two!", para(e, 0).runs().get(1).text());
        // code text shows in the code font but keeps the chosen font for later
        e.select(4, 8);
        e.toggle(Mark.CODE);
        assertEquals("Georgia", para(e, 0).runs().get(1).font());
        e.toggle(Mark.CODE);
        assertEquals("Georgia", javax.swing.text.StyleConstants.getFontFamily(e.quillDocument().getCharacterElement(5).getAttributes()));
        // clear formatting and back to the style
        e.clearFormatting();
        assertTrue(para(e, 0).runs().stream().allMatch(r -> r.font() == null && r.size() == 0));
        assertEquals(11f, e.currentSize());
        // undo brings it back
        e.undo();
        assertEquals("Georgia", para(e, 0).runs().get(1).font());
    }

    @Test
    void sizesFollowTheZoom() {
        EditorPane e = editor();
        type(e, "big");
        e.selectAll();
        e.setFontSize(24);
        int at100 = javax.swing.text.StyleConstants.getFontSize(e.quillDocument().getCharacterElement(1).getAttributes());
        e.quillDocument().restyle(Theme.Paper.NIGHT, 2f, 600);
        int at200 = javax.swing.text.StyleConstants.getFontSize(e.quillDocument().getCharacterElement(1).getAttributes());
        assertEquals(at100 * 2, at200, 1);
        assertEquals(24f, para(e, 0).runs().getFirst().size(), "the document keeps points, not pixels");
    }

    @Test
    void stepSizes() {
        assertEquals(12f, EditorPane.step(11f, 1));
        assertEquals(10.5f, EditorPane.step(11f, -1));
        assertEquals(82f, EditorPane.step(72f, 1));
        assertEquals(1f, EditorPane.step(1.5f, -1));
    }

    @Test
    void loadingAndReadingBackLosesNothing() {
        EditorPane e = editor();
        Doc d = Samples.everything();
        e.load(d);
        Doc back = e.quillDocument().toDoc(d.meta());
        assertEquals(d.body().size(), back.body().size());
        for (int i = 0; i < d.body().size(); i++) assertEquals(d.body().get(i), back.body().get(i), "block " + i);
        assertFalse(e.canUndo(), "loading isn't an edit");
    }

    @Test
    void repeatedLoadsDoNotGrow() {
        EditorPane e = editor();
        Doc d = Samples.everything();
        for (int i = 0; i < 3; i++) {
            e.load(d);
            d = doc(e).meta() == null ? d : e.quillDocument().toDoc(d.meta());
        }
        assertEquals(Samples.everything(), d);
    }

    @Test
    void markdownShortcutsSetStyles() {
        EditorPane e = editor();
        type(e, "# Title here\nbody\n## Sub\n- a\nb\n\n1. x\ny\n\n> q\n");
        List<Block> b = doc(e).body();
        List<Style> styles = b.stream().map(x -> ((Block.Para) x).style()).toList();
        assertEquals(List.of(Style.HEADING1, Style.NORMAL, Style.HEADING2, Style.BULLET, Style.BULLET, Style.NUMBERED, Style.NUMBERED, Style.QUOTE),
                styles.subList(0, 8));
        assertEquals("Title here", ((Block.Para) b.get(0)).text());
        assertEquals("a", ((Block.Para) b.get(3)).text());
        assertEquals("x", ((Block.Para) b.get(5)).text());
    }

    @Test
    void shortcutsOnlyAtTheStartOfBodyText() {
        EditorPane e = editor();
        type(e, "price - 5 ");
        assertEquals(Style.NORMAL, ((Block.Para) doc(e).body().getFirst()).style());
        assertEquals("price - 5 ", ((Block.Para) doc(e).body().getFirst()).text());
    }

    @Test
    void enterOnAnEmptyListItemEndsTheList() {
        EditorPane e = editor();
        type(e, "- one\n");
        assertEquals(Style.BULLET, e.currentStyle());
        press(e, "quill.enter");
        assertEquals(Style.NORMAL, e.currentStyle());
        type(e, "after");
        List<Block> b = doc(e).body();
        assertEquals(2, b.size());
        assertEquals("after", ((Block.Para) b.get(1)).text());
    }

    @Test
    void tabIndentsListItemsAndBackspaceLeavesTheList() {
        EditorPane e = editor();
        type(e, "- one\ntwo");
        press(e, "quill.tab");
        assertEquals(1, Look.levelOf(e.currentParagraph().getAttributes()));
        press(e, "quill.untab");
        assertEquals(0, Look.levelOf(e.currentParagraph().getAttributes()));
        e.setCaretPosition(e.currentParagraph().getStartOffset());
        press(e, "quill.backspace");
        assertEquals(Style.NORMAL, e.currentStyle());
        assertEquals("one\ntwo\n", doc(e).plainText(), "backspace changed the style, not the text");
    }

    @Test
    void tabInBodyTextIsATab() {
        EditorPane e = editor();
        type(e, "a");
        press(e, "quill.tab");
        type(e, "b");
        assertEquals("a\tb\n", doc(e).plainText());
    }

    @Test
    void afterAHeadingComesBodyText() {
        EditorPane e = editor();
        e.setStyle(Style.HEADING1);
        type(e, "Heading\nbody");
        List<Block> b = doc(e).body();
        assertEquals(Style.HEADING1, ((Block.Para) b.get(0)).style());
        assertEquals(Style.NORMAL, ((Block.Para) b.get(1)).style());
    }

    @Test
    void marksToggleOverASelection() {
        EditorPane e = editor();
        type(e, "one two three");
        e.select(4, 7);
        e.toggle(Mark.BOLD);
        Block.Para p = (Block.Para) doc(e).body().getFirst();
        assertEquals(List.of(Run.plain("one "), Run.of("two", Mark.BOLD), Run.plain(" three")), p.runs());
        e.select(0, 13);
        e.toggle(Mark.BOLD);   // not all bold: everything becomes bold
        assertEquals(List.of(Run.of("one two three", Mark.BOLD)), ((Block.Para) doc(e).body().getFirst()).runs());
        e.toggle(Mark.BOLD);   // all bold: none is
        assertEquals(List.of(Run.plain("one two three")), ((Block.Para) doc(e).body().getFirst()).runs());
        e.select(0, 3);
        e.toggle(Mark.CODE);
        e.toggle(Mark.CODE);
        assertEquals(List.of(Run.plain("one two three")), ((Block.Para) doc(e).body().getFirst()).runs(), "code off leaves no font behind");
    }

    @Test
    void typingAfterBoldOnContinuesBold() {
        EditorPane e = editor();
        type(e, "a ");
        e.toggle(Mark.BOLD);
        type(e, "b");
        e.toggle(Mark.BOLD);
        type(e, "c");
        assertEquals(List.of(Run.plain("a "), Run.of("b", Mark.BOLD), Run.plain("c")), ((Block.Para) doc(e).body().getFirst()).runs());
    }

    @Test
    void linksAndClearFormatting() {
        EditorPane e = editor();
        type(e, "see the site");
        e.select(8, 12);
        e.setLink("https://example.com");
        assertEquals("https://example.com", ((Block.Para) doc(e).body().getFirst()).runs().get(1).link());
        assertEquals("https://example.com", e.currentLink());
        e.select(0, 12);
        e.toggle(Mark.ITALIC);
        e.clearFormatting();
        assertEquals(List.of(Run.plain("see the site")), ((Block.Para) doc(e).body().getFirst()).runs());
    }

    @Test
    void linkWithoutSelectionLinksTheWord() {
        EditorPane e = editor();
        type(e, "visit rbi today");
        e.setCaretPosition(7);
        e.setLink("https://edx-x11.github.io/rbi/");
        Block.Para p = (Block.Para) doc(e).body().getFirst();
        assertEquals("rbi", p.runs().get(1).text());
        assertEquals("https://edx-x11.github.io/rbi/", p.runs().get(1).link());
    }

    @Test
    void alignmentAndStylesApplyToEverySelectedParagraph() {
        EditorPane e = editor();
        type(e, "a\nb\nc");
        e.select(0, 3);
        e.setAlign(Align.CENTER);
        e.setStyle(Style.QUOTE);
        List<Block> b = doc(e).body();
        assertEquals(Align.CENTER, ((Block.Para) b.get(0)).align());
        assertEquals(Align.CENTER, ((Block.Para) b.get(1)).align());
        assertEquals(Align.LEFT, ((Block.Para) b.get(2)).align());
        assertEquals(Style.QUOTE, ((Block.Para) b.get(1)).style());
    }

    @Test
    void tablesAndPageBreaksInsertAsBlocks() {
        EditorPane e = editor();
        type(e, "before");
        QuillDocument d = e.quillDocument();
        e.insertBlock(new Blocks.Table(new Block.Table(List.of(List.of(List.of(), List.of()))), d.paper(), d.zoom(), 500, () -> {
        }));
        type(e, "after");
        e.insertBlock(new Blocks.PageBreak(d.paper(), d.zoom(), 500));
        type(e, "end");
        List<Block> b = doc(e).body();
        assertEquals(5, b.size(), b.toString());
        assertEquals("before", ((Block.Para) b.get(0)).text());
        assertTrue(b.get(1) instanceof Block.Table t && t.columns() == 2);
        assertEquals("after", ((Block.Para) b.get(2)).text());
        assertTrue(b.get(3) instanceof Block.PageBreak);
        assertEquals("end", ((Block.Para) b.get(4)).text());
    }

    @Test
    void textNeverGoesInsideABlock() {
        EditorPane e = editor();
        type(e, "above");
        QuillDocument d = e.quillDocument();
        e.insertBlock(new Blocks.PageBreak(d.paper(), d.zoom(), 500));
        int blockStart = d.getParagraphElement(e.getCaretPosition() - 1).getStartOffset();
        // typing just after the block's object starts a new paragraph after it
        e.setCaretPosition(blockStart + 1);
        type(e, "after");
        // typing just before it goes to the end of the paragraph above
        e.setCaretPosition(blockStart);
        type(e, "!");
        List<Block> b = doc(e).body();
        assertEquals("above!", ((Block.Para) b.get(0)).text(), b.toString());
        assertTrue(b.get(1) instanceof Block.PageBreak, b.toString());
        assertEquals("after", ((Block.Para) b.get(2)).text(), b.toString());
    }

    @Test
    void blocksCanFollowBlocks() {
        EditorPane e = editor();
        QuillDocument d = e.quillDocument();
        e.insertBlock(new Blocks.PageBreak(d.paper(), d.zoom(), 500));
        e.insertBlock(new Blocks.PageBreak(d.paper(), d.zoom(), 500));
        // and with the caret right after the second one's object
        e.setCaretPosition(d.getParagraphElement(e.getCaretPosition() - 1).getStartOffset() + 1);
        e.insertBlock(new Blocks.Table(new Block.Table(List.of(List.of(List.of()))), d.paper(), d.zoom(), 500, () -> {
        }));
        type(e, "end");
        List<Block> b = doc(e).body();
        long breaks = b.stream().filter(x -> x instanceof Block.PageBreak).count();
        long tables = b.stream().filter(x -> x instanceof Block.Table).count();
        assertEquals(2, breaks, b.toString());
        assertEquals(1, tables, b.toString());
        assertEquals("end", ((Block.Para) b.getLast()).text(), b.toString());
        for (Block x : b) if (x instanceof Block.Para p) assertFalse(p.text().contains(" "), "no stray object characters: " + b);
    }

    @Test
    void backspaceAfterATableDeletesTheTable() {
        EditorPane e = editor();
        type(e, "one");
        QuillDocument d = e.quillDocument();
        e.insertBlock(new Blocks.Table(new Block.Table(List.of(List.of(List.of()))), d.paper(), d.zoom(), 500, () -> {
        }));
        type(e, "two");
        e.setCaretPosition(d.getParagraphElement(e.getCaretPosition()).getStartOffset());
        press(e, "quill.backspace");
        assertEquals(List.of("one", "two"), doc(e).body().stream().map(x -> ((Block.Para) x).text()).toList());
        e.undo();
        assertTrue(doc(e).body().get(1) instanceof Block.Table, "undo brings the table back");
    }

    @Test
    void joiningAcrossABlockKeepsItSeparate() throws BadLocationException {
        EditorPane e = editor();
        type(e, "one");
        QuillDocument d = e.quillDocument();
        e.insertBlock(new Blocks.PageBreak(d.paper(), d.zoom(), 500));
        type(e, "two");
        var block = d.getParagraphElement(d.getParagraphElement(e.getCaretPosition()).getStartOffset() - 1);
        d.remove(block.getEndOffset() - 1, 1);   // the block's own line ending
        List<Block> b = doc(e).body();
        assertTrue(b.get(1) instanceof Block.PageBreak, b.toString());
        assertEquals("two", ((Block.Para) b.get(2)).text(), b.toString());
    }

    @Test
    void undoGroupsTypingAndRedoRestores() {
        EditorPane e = editor();
        type(e, "hello world");
        e.select(0, 5);
        e.toggle(Mark.BOLD);
        assertTrue(e.canUndo());
        e.undo();
        assertEquals(List.of(Run.plain("hello world")), ((Block.Para) doc(e).body().getFirst()).runs(), "one undo removes the bold");
        e.undo();
        e.undo();
        assertEquals("\n", doc(e).plainText().isEmpty() ? "\n" : doc(e).plainText(), "typing undone a word at a time");
        while (e.canUndo()) e.undo();
        assertEquals("\n", doc(e).plainText());
        while (e.canRedo()) e.redo();
        assertEquals(List.of(Run.of("hello", Mark.BOLD), Run.plain(" world")), ((Block.Para) doc(e).body().getFirst()).runs());
    }

    @Test
    void pastedContentKeepsItsFormatting() {
        EditorPane e = editor();
        type(e, "start ");
        Doc clip = QuillJson.read(QuillJson.write(new Doc(Doc.Meta.DEFAULT, List.of(
                new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.of("pasted", Mark.ITALIC)))))));
        e.insertBlocks(clip.body());
        Block.Para p = (Block.Para) doc(e).body().getFirst();
        assertEquals(List.of(Run.plain("start "), Run.of("pasted", Mark.ITALIC)), p.runs());
        // several paragraphs bring their styles
        e.insertBlocks(List.of(Block.Para.of(" end"), Block.Para.of(Style.HEADING2, "New heading"), Block.Para.of("text")));
        List<Block> b = doc(e).body();
        assertEquals(Style.HEADING2, ((Block.Para) b.get(1)).style());
        assertEquals("text", ((Block.Para) b.get(2)).text());
    }

    @Test
    void copyingASelectionGivesQuillJsonAndText() throws BadLocationException {
        EditorPane e = editor();
        e.load(Samples.everything());
        e.select(0, e.getDocument().getLength());
        Doc copied = QuillJson.read(e.selectionJson());
        assertEquals(Samples.everything().body().size(), copied.body().size());
        assertTrue(e.selectionText().startsWith("Quarterly report\nSummary\n"));
    }

    @Test
    void restyleIsNotAnEdit() {
        EditorPane e = editor();
        e.load(Samples.everything());
        e.quietly(() -> e.quillDocument().restyle(Theme.Paper.WHITE, 1.5f, 900));
        assertFalse(e.canUndo());
        assertEquals(Samples.everything(), e.quillDocument().toDoc(Samples.everything().meta()));
    }

    @Test
    void listNumbersRestartAfterOtherText() {
        EditorPane e = editor();
        e.load(Samples.everything());
        QuillDocument d = e.quillDocument();
        var root = d.getDefaultRootElement();
        List<String> markers = new java.util.ArrayList<>();
        for (int i = 0; i < root.getElementCount(); i++) {
            String m = QuillEditorKit.marker(d, root.getElement(i));
            if (m != null) markers.add(m);
        }
        assertEquals(List.of("•", "◦", "•", "1.", "2.", "1."), markers);
    }

    @Test
    void urlsAreTidied() {
        assertEquals("https://example.com", Dialogs.normaliseUrl("example.com"));
        assertEquals("mailto:baa@rbi.example", Dialogs.normaliseUrl("baa@rbi.example"));
        assertEquals("", Dialogs.normaliseUrl("https://"));
        assertEquals("http://x.y", Dialogs.normaliseUrl("  http://x.y "));
    }

    @Test
    void romanAndLetterNumbering() {
        assertEquals("a", QuillEditorKit.letters(1));
        assertEquals("z", QuillEditorKit.letters(26));
        assertEquals("aa", QuillEditorKit.letters(27));
        assertEquals("iv", QuillEditorKit.roman(4));
        assertEquals("xiv", QuillEditorKit.roman(14));
    }

    @Test
    void onlyTextGoesIn() {
        EditorPane e = new EditorPane(new QuillDocument(Theme.Paper.WHITE, 1f, 600));
        e.replaceSelection("a\fb\r\nc\rd\u0000\u0007e\tf\uFFFC");
        assertEquals("a\nb\nc\nde\tf\n", e.quillDocument().toDoc(Doc.Meta.DEFAULT).plainText());
    }

    @Test
    void tablesSortNumbersHoweverTheyreWritten() {
        Object[][] some = {{"1,5", 1.5}, {"1.5", 1.5}, {"1,234", 1234.0}, {"1,234.5", 1234.5}, {"1.234,5", 1234.5}, {"1.234.567", 1234567.0}, {"£12", 12.0}, {"-€3,20", -3.2}, {"3,20 €", 3.2}, {"45 %", 45.0}, {"1 000", 1000.0}, {"ten", null}, {"1.2.3", null}, {"", null}, {"12a", null}, {"NaN", null}};
        for (Object[] x : some) assertEquals(x[1], Blocks.Table.number((String) x[0]), (String) x[0]);
    }

    @Test
    void undoGoesBackALongWay() {
        EditorPane e = new EditorPane(new QuillDocument(Theme.Paper.WHITE, 1f, 600));
        for (int i = 0; i < 600; i++) {
            e.beginGroup();
            e.replaceSelection("x");
            e.endGroup();
        }
        int n = 0;
        for (; e.canUndo(); n++) e.undo();
        assertEquals(600, n);
        assertEquals("", e.getText().strip());
    }

    /** With the menu's commands in the action map, as in the app: they once called each other for ever. */
    @Test
    void copyCutAndPasteAsTheMenuDoesThem() throws Exception {
        PageLayout.onSwing(() -> {
            EditorPane e = new EditorPane(new QuillDocument(Theme.Paper.WHITE, 1f, 600));
            e.load(new Doc(Doc.Meta.DEFAULT, List.of(Block.Para.of(Style.NORMAL, "one two three"))));
            e.getActionMap().put("copy", command(e::copy));
            e.getActionMap().put("cut", command(e::cut));
            e.getActionMap().put("paste", command(e::paste));
            e.select(0, 4);
            run(e, "copy");
            e.setCaretPosition(e.getDocument().getLength());
            run(e, "paste");
            assertEquals("one two threeone ", e.getText().replace("\n", ""));
            e.select(0, 4);
            run(e, "cut");
            assertEquals("two threeone ", e.getText().replace("\n", ""));
            e.setCaretPosition(4);
            run(e, "paste");
            assertEquals("two one threeone ", e.getText().replace("\n", ""));
            e.setEditable(false);
            e.select(0, 4);
            run(e, "cut");
            run(e, "paste");
            assertEquals("two one threeone ", e.getText().replace("\n", ""));
        });
    }

    private static void run(EditorPane e, String command) {
        e.getActionMap().get(command).actionPerformed(new java.awt.event.ActionEvent(e, java.awt.event.ActionEvent.ACTION_PERFORMED, command));
    }

    private static javax.swing.Action command(Runnable r) {
        return new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent x) {
                r.run();
            }
        };
    }
}
