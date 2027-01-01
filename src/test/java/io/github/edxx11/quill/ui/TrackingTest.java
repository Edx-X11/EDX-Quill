package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Typing and deleting while changes are tracked. */
@org.junit.jupiter.api.extension.ExtendWith(OnSwing.class)
class TrackingTest {

    private static EditorPane editor(String... paras) {
        EditorPane e = new EditorPane(new QuillDocument(Theme.Paper.WHITE, 1f, 600));
        ((javax.swing.text.DefaultCaret) e.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.ALWAYS_UPDATE);
        e.load(new Doc(Doc.Meta.DEFAULT, java.util.Arrays.stream(paras).map(Block.Para::of).map(b -> (Block) b).toList()));
        e.track("Me");
        return e;
    }

    private static Doc doc(EditorPane e) {
        return e.quillDocument().toDoc(Doc.Meta.DEFAULT);
    }

    private static String after(EditorPane e) {
        return doc(e).settled(true).plainText().strip();
    }

    private static String before(EditorPane e) {
        return doc(e).settled(false).plainText().strip();
    }

    private static void press(EditorPane e, String name) {
        e.getActionMap().get(name).actionPerformed(new java.awt.event.ActionEvent(e, 0, ""));
    }

    @Test
    void typingAndDeleting() {
        EditorPane e = editor("The cat sat");
        e.setCaretPosition(7);
        for (int i = 0; i < 3; i++) press(e, "quill.backspace");
        assertEquals(4, e.getCaretPosition(), "the caret steps over what's still there");
        e.replaceSelection("dog");
        assertEquals("The dog sat", after(e));
        assertEquals("The cat sat", before(e));
        assertEquals(2, doc(e).changes().size());
        // taking your own additions back leaves nothing behind
        for (int i = 0; i < 3; i++) press(e, "quill.backspace");
        assertEquals(1, doc(e).changes().size());
        assertEquals("The  sat", after(e));
        while (e.canUndo()) e.undo();
        assertFalse(doc(e).changed());
        assertEquals("The cat sat", doc(e).plainText().strip());
    }

    @Test
    void replacingASelectionAndDeletingForward() {
        EditorPane e = editor("one two three");
        e.select(4, 7);
        e.replaceSelection("2");
        assertEquals("one 2 three", after(e));
        assertEquals(8, e.getCaretPosition());
        e.setCaretPosition(0);
        for (int i = 0; i < 4; i++) press(e, "quill.delete");
        assertEquals(4, e.getCaretPosition());
        assertEquals("2 three", after(e));
        assertEquals("one two three", before(e));
    }

    @Test
    void paragraphsSplitAndJoin() {
        EditorPane e = editor("first second", "third");
        e.setCaretPosition(5);
        press(e, "quill.enter");
        assertEquals("first\n second\nthird", after(e));
        assertEquals("first second\nthird", before(e));
        press(e, "quill.backspace");
        assertFalse(doc(e).changed(), "taking a new paragraph back leaves nothing");
        e.setCaretPosition(13);
        press(e, "quill.backspace");
        assertEquals("first secondthird", after(e));
        assertEquals("first second\nthird", before(e));
    }

    @Test
    void decidingOneAtATime() {
        EditorPane e = editor("The cat sat on the mat");
        e.select(4, 7);
        e.replaceSelection("dog");
        e.setCaretPosition(e.getDocument().getLength() - 1);
        e.replaceSelection(" today");
        List<QuillDocument.Found> f = e.quillDocument().changes();
        assertEquals(3, f.size());
        e.setCaretPosition(f.get(0).from());
        assertTrue(e.settleHere(true));
        assertEquals("The dog sat on the mat today", doc(e).plainText().strip());
        assertEquals("The  sat on the mat", before(e));
        f = e.quillDocument().changes();
        e.select(f.get(1).from(), f.get(1).to());
        assertTrue(e.settleHere(false));
        assertEquals(1, doc(e).changes().size());
        assertEquals("The dog sat on the mat", after(e));
        e.undo();
        assertEquals("The dog sat on the mat today", after(e));
        e.settleAll(true);
        assertFalse(doc(e).changed());
    }

    @Test
    void tablesAreDecidedToo() throws Exception {
        PageLayout.onSwing(() -> {
            EditorPane e = editor("x");
            Run r = Run.plain("new").withChange(new Change(true, "Ana", ""));
            e.load(new Doc(Doc.Meta.DEFAULT, List.of(Block.Para.of("a"), new Block.Table(List.of(List.of(List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("old "), r)))))), Block.Para.of("b"))));
            assertEquals(1, e.quillDocument().changes().size());
            e.settleAll(false);
            assertFalse(doc(e).changed());
            assertEquals("a\nold \nb", doc(e).plainText().strip());
            e.undo();
            assertEquals("a\nold new\nb", doc(e).plainText().strip());
        });
    }

    /** Whatever is done, rejecting everything gives back the text there was, and accepting it what untracked editing gives. */
    @Test
    void rejectingAlwaysGivesBackTheOriginal() {
        Random r = new Random(20270101);
        for (int round = 0; round < 150; round++) {
            EditorPane e = editor("The first line", "second", "", "a fourth one here");
            EditorPane plain = editor("The first line", "second", "", "a fourth one here");
            plain.track(null);
            String was = before(e);
            StringBuilder did = new StringBuilder();
            for (int k = 0; k < 12; k++) {
                // the same place in both: counted in characters that stand
                String s = after(e);
                int a = r.nextInt(s.length() + 1);
                int b = r.nextInt(4) == 0 ? Math.min(s.length(), a + r.nextInt(12)) : a;
                String put = r.nextInt(3) == 0 ? "" : r.nextInt(5) == 0 ? "\n" : "z" + k;
                did.append(a).append('-').append(b).append(put.replace("\n", "|")).append("; ");
                e.select(place(e, a), place(e, b));
                e.replaceSelection(put);
                assertEquals(was, before(e), did.toString());
                String want = s.substring(0, a) + put + s.substring(b);
                assertEquals(want.strip(), after(e), did.toString());
                if (!want.equals(want.strip())) break;
            }
            e.settleAll(r.nextBoolean());
            assertFalse(doc(e).changed());
        }
    }

    /** Where the {@code n}th character that stands is, counting what was taken out. */
    private static int place(EditorPane e, int n) {
        QuillDocument d = e.quillDocument();
        List<QuillDocument.Found> gone = d.changes().stream().filter(f -> !f.change().added()).toList();
        int p = 0;
        for (int left = n; ; p++) {
            int at = p;
            boolean out = gone.stream().anyMatch(f -> at >= f.from() && at < f.to());
            if (out) continue;
            if (left-- == 0) return Math.min(p, d.getLength());
        }
    }
}
