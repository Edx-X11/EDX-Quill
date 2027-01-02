package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.io.QuillJson;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.io.HtmlReader;
import io.github.edxx11.quill.io.Pictures;
import io.github.edxx11.quill.io.WebExport;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Inline;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.TransferHandler;
import javax.swing.event.UndoableEditEvent;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultEditorKit;
import javax.swing.text.Element;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.undo.CannotRedoException;
import javax.swing.undo.CannotUndoException;
import javax.swing.undo.CompoundEdit;
import javax.swing.undo.UndoManager;
import javax.swing.undo.UndoableEdit;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The text area of a document: typing, formatting, Word-style shortcuts, list behaviour, Markdown-style shortcuts,
 * undo that groups typing into words, and copy and paste that keep formatting inside EDX Quill.
 */
public final class EditorPane extends JTextPane {

    /** Copied EDX Quill content: Quill JSON of the selection. */
    static final DataFlavor QUILL_FLAVOR = new DataFlavor("application/x-edx-quill;class=java.lang.String", "EDX Quill");

    private final QuillDocument doc;
    private final UndoManager undo = new UndoManager();
    private CompoundEdit typing;
    private long lastEditAt;
    private char lastTyped;
    /** Groups several edits (a style change, a paste) into one undo step. */
    private CompoundEdit group;
    private int groupDepth;
    private boolean silent;
    private Runnable onEdit = () -> {
    };
    private Runnable onUndoChange = () -> {
    };
    private Consumer<List<java.io.File>> onFilesDropped = files -> {
    };

    public EditorPane(QuillDocument doc) {
        undo.setLimit(1000);   // Swing's own is 100
        this.doc = doc;
        setEditorKit(new QuillEditorKit());
        setDocument(doc);
        setOpaque(false);
        setCaretColor(Theme.ROSE);
        setSelectionColor(Icons.withAlpha(Theme.DEEP_ROSE, 110));
        setSelectedTextColor(null);
        if (!java.awt.GraphicsEnvironment.isHeadless()) setDragEnabled(true);
        getCaret().setBlinkRate(530);
        doc.addUndoableEditListener(this::recordEdit);
        doc.addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                if (!silent) onEdit.run();
                keepWidths(doc.hasColumns() && doc.holdsObjects(e.getOffset(), e.getLength()));
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                if (!silent) onEdit.run();
                keepWidths(false);
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                if (!silent && e instanceof AbstractDocument.DefaultDocumentEvent de && de.isSignificant()) onEdit.run();
            }
        });
        setTransferHandler(new RichTransfer());
        bindKeys();
        javax.swing.ToolTipManager.sharedInstance().registerComponent(this);
        java.awt.event.MouseAdapter links = new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if ((e.getModifiersEx() & menuMask()) == 0 || e.getButton() != java.awt.event.MouseEvent.BUTTON1) return;
                String url = linkAt(e.getPoint());
                if (url != null) {
                    e.consume();
                    Dialogs.browse(url);
                }
            }

            @Override
            public void mouseMoved(java.awt.event.MouseEvent e) {
                boolean over = linkAt(e.getPoint()) != null && (e.getModifiersEx() & menuMask()) != 0;
                setCursor(java.awt.Cursor.getPredefinedCursor(over ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.TEXT_CURSOR));
            }
        };
        addMouseListener(links);
        addMouseMotionListener(links);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent e) {
                char c = e.getKeyChar();
                if (c != ' ' && c != '"' && c != '\'') return;
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (c == ' ') markdownShortcut();
                    autocorrect(c);
                });
            }
        });
    }

    public QuillDocument quillDocument() {
        return doc;
    }

    /** The web address of a link under the mouse, or null. */
    String linkAt(java.awt.Point p) {
        int pos = viewToModel2D(p);
        if (pos < 0 || pos >= doc.getLength()) return null;
        try {
            // only if the mouse is really over the character, not past the end of a line
            java.awt.geom.Rectangle2D r = modelToView2D(pos);
            java.awt.geom.Rectangle2D next = modelToView2D(Math.min(pos + 1, doc.getLength()));
            if (r == null || next == null || p.y < r.getY() || p.y > r.getMaxY()) return null;
            if (next.getY() == r.getY() && (p.x < Math.min(r.getX(), next.getX()) - 1 || p.x > Math.max(r.getX(), next.getX()) + 1)) {
                // between two characters on the same line: fine; anything further right isn't over text
                if (p.x > Math.max(r.getX(), next.getX()) + 1) return null;
            }
        } catch (BadLocationException e) {
            return null;
        }
        AttributeSet a = doc.getCharacterElement(pos).getAttributes();
        return a.isDefined(Look.LINK) ? String.valueOf(a.getAttribute(Look.LINK)) : null;
    }

    @Override
    public String getToolTipText(java.awt.event.MouseEvent e) {
        int at = viewToModel2D(e.getPoint());
        for (int p = Math.max(0, at - 1); p <= at; p++) {
            if (inline(p) instanceof io.github.edxx11.quill.model.Formula) {
                java.awt.Rectangle r = boxOf(p);
                if (r != null && r.contains(e.getPoint())) return "Double-click to change this equation";
            }
            if (inline(p) instanceof Note n) return tip("Footnote: " + n.text(), "Double-click to edit");
        }
        for (QuillDocument.Found f : changed() ? doc.changes() : List.<QuillDocument.Found>of()) {
            if (f.table() == null && at >= f.from() && at < f.to()) return tip(describe(f.change()), "Right-click to accept or reject it");
        }
        Comment c = at >= 0 && at < doc.getLength() ? Look.commentOf(doc.getCharacterElement(at).getAttributes()) : null;
        if (c != null) return tip((c.author().isEmpty() ? "" : c.author() + ": ") + c.text(), "Comment");
        String url = linkAt(e.getPoint());
        if (url == null) return null;
        String key = modKey();
        return "<html>" + url.replace("&", "&amp;").replace("<", "&lt;") + "<br><span style='color:#b9a0a7'>" + key + "+click to open</span></html>";
    }

    private static String tip(String text, String under) {
        return "<html><div style='width:240px'>" + text.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>")
                + "<br><span style='color:#b9a0a7'>" + under + "</span></div></html>";
    }

    public void onEdit(Runnable r) {
        onEdit = r;
    }

    public void onUndoChange(Runnable r) {
        onUndoChange = r;
    }

    public void onFilesDropped(Consumer<List<java.io.File>> c) {
        onFilesDropped = c;
    }

    /** Loads a document without making it undoable or "changed". */
    public void load(Doc d) {
        silent = true;
        try {
            doc.untracked(() -> doc.load(d));
        } finally {
            silent = false;
        }
        undo.discardAllEdits();
        typing = null;
        setCaretPosition(0);
        onUndoChange.run();
    }

    /** Runs something that changes the look only (paper, zoom): not undoable, not an edit. */
    public void quietly(Runnable r) {
        silent = true;
        try {
            r.run();
        } finally {
            silent = false;
        }
    }

    // ------------------------------------------------------------------------------------------- undo

    private void recordEdit(UndoableEditEvent e) {
        if (silent) return;
        UndoableEdit edit = e.getEdit();
        if (group != null) {
            group.addEdit(edit);
            return;
        }
        long now = System.currentTimeMillis();
        boolean isTyping = edit instanceof AbstractDocument.DefaultDocumentEvent de
                && de.getType() != javax.swing.event.DocumentEvent.EventType.CHANGE && de.getLength() <= 2;
        boolean wordEnd = Character.isWhitespace(lastTyped) || ".,;:!?".indexOf(lastTyped) >= 0;
        if (isTyping && typing != null && now - lastEditAt < 1500 && !wordEnd) {
            typing.addEdit(edit);
        } else {
            if (typing != null) typing.end();
            if (isTyping) {
                typing = new CompoundEdit();
                typing.addEdit(edit);
                undo.addEdit(typing);
            } else {
                typing = null;
                undo.addEdit(edit);
            }
        }
        lastEditAt = now;
        onUndoChange.run();
    }

    /** Starts grouping edits into one undo step; groups nest. */
    public void beginGroup() {
        if (groupDepth++ == 0) {
            endTyping();
            group = new CompoundEdit();
        }
    }

    public void endGroup() {
        if (groupDepth == 0) return;
        if (--groupDepth == 0) {
            CompoundEdit g = group;
            group = null;
            g.end();
            if (g.isSignificant()) undo.addEdit(g);
            onUndoChange.run();
        }
    }

    private void endTyping() {
        if (typing != null) {
            typing.end();
            typing = null;
        }
    }

    public boolean canUndo() {
        return typing != null || undo.canUndo();
    }

    public boolean canRedo() {
        return undo.canRedo();
    }

    public void undo() {
        endTyping();
        try {
            if (undo.canUndo()) undo.undo();
        } catch (CannotUndoException ignored) {
            Toolkit.getDefaultToolkit().beep();
        }
        afterUndo();
    }

    /** Undo puts back text as it looked then: match it to the paper and zoom of now. */
    private void afterUndo() {
        if (doc.restyled()) quietly(() -> doc.restyle(doc.paper(), doc.zoom(), doc.contentWidth()));
        ((QuillEditorKit) getEditorKit()).refreshInputAttributes(this);
        onUndoChange.run();
    }

    /** Remembers a change inside a table, so undo takes it back like any other. */
    void recordTableEdit(Blocks.Table table, Block.Table before, Block.Table after) {
        if (silent) return;
        recordEdit(new UndoableEditEvent(table, new javax.swing.undo.AbstractUndoableEdit() {
            @Override
            public void undo() {
                super.undo();
                table.restore(before);
            }

            @Override
            public void redo() {
                super.redo();
                table.restore(after);
            }
        }));
    }

    /** Deletes a table or other block. */
    void removeBlock(Component block) {
        Element root = doc.getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            if (QuillDocument.blockOf(root.getElement(i)) == block) {
                requestFocusInWindow();
                removeParagraph(root.getElement(i));
                return;
            }
        }
    }

    public void redo() {
        endTyping();
        try {
            if (undo.canRedo()) undo.redo();
        } catch (CannotRedoException ignored) {
            Toolkit.getDefaultToolkit().beep();
        }
        afterUndo();
    }

    // ------------------------------------------------------------------------------------- formatting

    /** The paragraph the caret is in. */
    public Element currentParagraph() {
        return doc.getParagraphElement(getCaretPosition());
    }

    public Style currentStyle() {
        return Look.styleOf(currentParagraph().getAttributes());
    }

    public Align currentAlign() {
        return Look.alignOf(currentParagraph().getAttributes());
    }

    /** The character formatting at the caret (what typing would use). */
    public AttributeSet caretAttributes() {
        int start = getSelectionStart();
        if (getSelectionEnd() > start) return doc.getCharacterElement(start).getAttributes();
        return getInputAttributes();
    }

    public boolean hasMark(Mark m) {
        return QuillDocument.runOf(caretAttributes(), "x").has(m);
    }

    public String currentLink() {
        AttributeSet a = caretAttributes();
        return a.isDefined(Look.LINK) ? String.valueOf(a.getAttribute(Look.LINK)) : null;
    }

    /** Turns a mark on or off for the selection (or for what's typed next). */
    public void toggle(Mark m) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (start == end) {
            MutableAttributeSet input = getInputAttributes();
            boolean on = !QuillDocument.runOf(input, "x").has(m);
            apply(input, m, on);
            return;
        }
        boolean all = true;
        for (int pos = start; pos < end; ) {
            Element leaf = doc.getCharacterElement(pos);
            if (!QuillDocument.isBlock(doc.getParagraphElement(pos)) && !isNewline(pos) && !QuillDocument.runOf(leaf.getAttributes(), "x").has(m)) {
                all = false;
                break;
            }
            pos = Math.max(pos + 1, leaf.getEndOffset());
        }
        boolean on = !all;
        editLeaves(start, end, a -> apply(a, m, on));
    }

    private boolean isNewline(int pos) {
        try {
            return "\n".equals(doc.getText(pos, 1));
        } catch (BadLocationException e) {
            return false;
        }
    }

    private void apply(MutableAttributeSet a, Mark m, boolean on) {
        switch (m) {
            case BOLD -> StyleConstants.setBold(a, on);
            case ITALIC -> StyleConstants.setItalic(a, on);
            case UNDERLINE -> StyleConstants.setUnderline(a, on);
            case STRIKE -> StyleConstants.setStrikeThrough(a, on);
            case CODE -> Look.code(a, on);
            case SUPERSCRIPT, SUBSCRIPT -> Look.script(a, on ? m : null);
        }
    }

    /** Changes each character run in a range through {@code change}, as one undo step. */
    void editLeaves(int start, int end, Consumer<MutableAttributeSet> change) {
        beginGroup();
        try {
            int pos = start;
            while (pos < end) {
                Element leaf = doc.getCharacterElement(pos);
                int e = Math.min(end, leaf.getEndOffset());
                if (leaf.getAttributes().getAttribute(StyleConstants.ComponentAttribute) == null) {
                    SimpleAttributeSet a = new SimpleAttributeSet(leaf.getAttributes().copyAttributes());
                    a.removeAttribute(AttributeSet.ResolveAttribute);
                    change.accept(a);
                    doc.setCharacterAttributes(pos, e - pos, a, true);
                }
                pos = Math.max(pos + 1, e);
            }
        } finally {
            endGroup();
            ((QuillEditorKit) getEditorKit()).refreshInputAttributes(this);
        }
    }

    /** Typing inside a link (not at either end) keeps the link, so a corrected typo stays linked. */
    @Override
    public void replaceSelection(String content) {
        // other programs' page breaks and the like have no business in the text
        if (content != null) content = content.replaceAll("\\r\\n?|[\\f\\x0B\\x85\\u2028\\u2029]", "\n").replaceAll("[\\x00-\\x08\\x0E-\\x1F\\x7F\\uFFFC\\uFFFE\\uFFFF]", "");
        String inside = content == null || content.indexOf('\n') >= 0 ? null : linkAround(getSelectionStart(), getSelectionEnd());
        if (inside == null) {
            super.replaceSelection(content);
            return;
        }
        MutableAttributeSet input = getInputAttributes();
        Look.link(input, inside, doc.paper());
        try {
            super.replaceSelection(content);
        } finally {
            Look.link(input, null, doc.paper());
        }
    }

    /** The link on both sides of a range inside one paragraph, or null. */
    private String linkAround(int start, int end) {
        if (start <= 0 || end >= doc.getLength()) return null;
        Element para = doc.getParagraphElement(start);
        if (start == para.getStartOffset() || end >= para.getEndOffset() - 1) return null;
        Object before = doc.getCharacterElement(start - 1).getAttributes().getAttribute(Look.LINK);
        Object after = doc.getCharacterElement(end).getAttributes().getAttribute(Look.LINK);
        return before instanceof String b && b.equals(after) ? b : null;
    }

    /** The font family chosen by hand at the caret, or null for the style's font. */
    public String currentFont() {
        return Look.fontOf(caretAttributes());
    }

    /** The size in points at the caret: chosen by hand, or the paragraph style's. */
    public float currentSize() {
        float pt = Look.pointsOf(caretAttributes());
        return pt > 0 ? pt : Look.sizeOf(currentStyle());
    }

    /** Sets the font family of the selection (or of what's typed next); null goes back to the style's font. */
    public void setFontFamily(String family) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (start == end) {
            Look.font(getInputAttributes(), family);
            return;
        }
        editLeaves(start, end, a -> Look.font(a, family));
    }

    /** Sets the size in points of the selection (or of what's typed next); 0 goes back to the style's size. */
    public void setFontSize(float points) {
        float pt = points > 0 ? Math.round(Math.min(Run.MAX_SIZE, Math.max(Run.MIN_SIZE, points)) * 2f) / 2f : 0f;
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (start == end) {
            Look.size(getInputAttributes(), pt, doc.zoom());
            return;
        }
        editLeaves(start, end, a -> Look.size(a, pt, doc.zoom()));
    }

    /** Word's Ctrl+] and Ctrl+[: one step bigger or smaller, each run from its own size. */
    public void growFont(int direction) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (start == end) {
            Look.size(getInputAttributes(), step(currentSize(), direction), doc.zoom());
            return;
        }
        editLeaves(start, end, a -> {
            float now = Look.pointsOf(a);
            if (now <= 0) now = Look.sizeOf(Look.styleOf(doc.getParagraphElement(start).getAttributes()));
            Look.size(a, step(now, direction), doc.zoom());
        });
    }

    /** The sizes the size box offers, as in Word. */
    public static final float[] SIZES = {8, 9, 10, 10.5f, 11, 12, 14, 16, 18, 20, 22, 24, 26, 28, 36, 48, 72};

    static float step(float now, int direction) {
        if (direction > 0) {
            for (float s : SIZES) if (s > now + 0.01f) return s;
            return Math.min(Run.MAX_SIZE, now + 10);
        }
        for (int i = SIZES.length - 1; i >= 0; i--) if (SIZES[i] < now - 0.01f) return SIZES[i];
        return Math.max(Run.MIN_SIZE, now - 1);
    }

    /** Removes all character formatting (marks and links) from the selection. */
    public void clearFormatting() {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (start == end) {
            getInputAttributes().removeAttributes(getInputAttributes());
            return;
        }
        editLeaves(start, end, a -> {
            Look.link(a, null, doc.paper());
            Look.code(a, false);
            a.removeAttribute(StyleConstants.Bold);
            a.removeAttribute(StyleConstants.Italic);
            a.removeAttribute(StyleConstants.Underline);
            a.removeAttribute(StyleConstants.StrikeThrough);
            Look.font(a, null);
            Look.size(a, 0f, doc.zoom());
            Look.script(a, null);
            Look.color(a, null, doc.paper());
            Look.highlight(a, null, doc.paper());
        });
    }

    /** Sets the text colour of the selection (or of what's typed next); null goes back to the style's colour. */
    public void setTextColor(String hex) {
        paint(a -> Look.color(a, hex, doc.paper()));
    }

    /** Sets or removes (null) the highlight behind the selection (or what's typed next). */
    public void setHighlight(String hex) {
        paint(a -> Look.highlight(a, hex, doc.paper()));
    }

    private void paint(Consumer<MutableAttributeSet> change) {
        if (getSelectionStart() == getSelectionEnd()) change.accept(getInputAttributes());
        else editLeaves(getSelectionStart(), getSelectionEnd(), change);
    }

    public String currentTextColor() {
        return Look.colorOf(caretAttributes());
    }

    public String currentHighlight() {
        return Look.highlightOf(caretAttributes());
    }

    /** UPPER, lower or Title Case for the selection (or the word at the caret), keeping its formatting. */
    public void changeCase(java.util.function.UnaryOperator<String> how) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (start == end) {
            int[] w = wordAt(start);
            start = w[0];
            end = w[1];
        }
        if (end <= start) return;
        int s = start;
        beginGroup();
        try {
            String now = doc.getText(start, end - start);
            String then = how.apply(now);
            if (then.length() != now.length()) return;   // a few letters change length (ß): leave them all alone
            for (int pos = end; pos > start; ) {   // from the end, so that what's still to do stays where it is
                Element leaf = doc.getCharacterElement(pos - 1);
                int from = Math.max(start, leaf.getStartOffset());
                String part = then.substring(from - start, pos - start);
                Change c = Look.changeOf(leaf.getAttributes());
                if (!part.equals(now.substring(from - start, pos - start)) && Inlines.of(leaf.getAttributes()) == null && (c == null || c.added())) {
                    AttributeSet a = leaf.getAttributes().copyAttributes();
                    doc.insertString(pos, part, a);
                    doc.remove(from, pos - from);
                }
                pos = from;
            }
            select(s, end);
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        } finally {
            endGroup();
        }
    }

    // --------------------------------------------------------------------------------- tracked changes

    /** Starts keeping what's typed and deleted as changes made by {@code who}; null stops. */
    void track(String who) {
        doc.track(who, this::struck);
    }

    /** Text taken out while changes are tracked is still there, so the caret has to step over it. */
    private void struck(int from, int kept, int added) {
        int dot = getCaret().getDot();
        int mark = getCaret().getMark();
        if (added > 0) setCaretPosition(Math.min(doc.getLength(), from + kept + added));
        else if (dot != mark) {
            if (Math.min(dot, mark) >= from && Math.max(dot, mark) <= from + kept) setCaretPosition(from);
        } else if (kept > 0 && dot == from + kept) setCaretPosition(from);
        else if (dot == from) setCaretPosition(Math.min(doc.getLength(), from + kept));
    }

    /** "Added by Ana, 1 Jan 2027, 13:30" */
    static String describe(Change c) {
        String when = "";
        try {
            if (!c.when().isEmpty()) {
                // Word writes the clock on the wall there, whatever the Z says
                when = ", " + java.time.LocalDateTime.parse(c.when().substring(0, 16)).format(java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM, java.time.format.FormatStyle.SHORT));
            }
        } catch (java.time.DateTimeException e) {
            // no date, then
        }
        return (c.added() ? "Added" : "Deleted") + (c.by().isEmpty() ? "" : " by " + c.by()) + when;
    }

    /** Whether there may be any changes: quick, for asking often. */
    private boolean changed() {
        return doc.tracker() != null || !doc.changes().isEmpty();
    }

    /** The change at the caret or in the selection, or null. */
    QuillDocument.Found changeHere() {
        int s = getSelectionStart();
        int e = getSelectionEnd();
        QuillDocument.Found near = null;
        for (QuillDocument.Found f : doc.changes()) {
            if (f.table() != null) continue;
            if (s < e ? f.from() < e && f.to() > s : s >= f.from() && s < f.to()) return f;
            if (s == e && f.to() == s) near = f;   // just after it will do
        }
        return near;
    }

    /** Accepts or rejects the changes in the selection, or the one at the caret. False if there's none. */
    boolean settleHere(boolean accept) {
        int s = getSelectionStart();
        int e = getSelectionEnd();
        QuillDocument.Found f = changeHere();
        if (f == null) return false;
        boolean several = f.from() < s || f.to() < e && doc.changes().stream().anyMatch(o -> o.table() == null && o.from() >= f.to() && o.from() < e);
        settle(several ? s : f.from(), several ? e : f.to(), accept);
        return true;
    }

    void settleAll(boolean accept) {
        settle(0, doc.getLength() + 1, accept);
    }

    private void settle(int from, int to, boolean accept) {
        beginGroup();
        try {
            doc.untracked(() -> {
                try {
                    doc.settle(from, to, accept);
                } catch (BadLocationException e) {
                    Toolkit.getDefaultToolkit().beep();
                }
            });
            setCaretPosition(Math.min(from, doc.getLength()));
        } finally {
            endGroup();
        }
    }

    // ------------------------------------------------------------------------------ copying formatting

    /** Formatting picked up from one place to put on another. */
    public record Brush(Run run, Block.Para para) {
    }

    public Brush pickFormatting() {
        AttributeSet pa = currentParagraph().getAttributes();
        Run r = QuillDocument.runOf(new SimpleAttributeSet(caretAttributes()), "x");
        return new Brush(r, new Block.Para(Look.styleOf(pa), Look.alignOf(pa), Look.levelOf(pa), List.of(), Look.formatOf(pa)));
    }

    /** Puts picked-up formatting on the selection; whole paragraphs take the paragraph style too. */
    public void applyFormatting(Brush b) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (end <= start) return;
        beginGroup();
        try {
            Element first = doc.getParagraphElement(start);
            if (start == first.getStartOffset() && end >= first.getEndOffset() - 1) {
                doc.setParagraph(start, end - start, b.para().style(), b.para().align(), b.para().level(), f -> b.para().format());
            }
            Run r = b.run();
            editLeaves(start, end, a -> {
                for (Mark m : Mark.values()) if (m != Mark.SUPERSCRIPT && m != Mark.SUBSCRIPT) apply(a, m, r.has(m));
                Look.script(a, r.has(Mark.SUPERSCRIPT) ? Mark.SUPERSCRIPT : r.has(Mark.SUBSCRIPT) ? Mark.SUBSCRIPT : null);
                Look.font(a, r.font());
                Look.size(a, r.size(), doc.zoom());
                Look.color(a, r.color(), doc.paper());
                Look.highlight(a, r.highlight(), doc.paper());
            });
        } finally {
            endGroup();
        }
    }

    // ----------------------------------------------------------------------------------------- comments

    public Comment currentComment() {
        int pos = getSelectionStart();
        return pos >= doc.getLength() ? null : Look.commentOf(doc.getCharacterElement(pos).getAttributes());
    }

    /** Puts a comment on the selection, or changes (null: removes) the one at the caret. */
    public void setComment(Comment c) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        Comment here = currentComment();
        if (start == end) {
            if (here != null) {
                int[] r = commentRange(start, here);
                start = r[0];
                end = r[1];
            } else {
                int[] w = wordAt(start);
                start = w[0];
                end = w[1];
            }
        }
        if (end <= start) {
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        editLeaves(start, end, a -> {
            if (c == null || c.text().isEmpty()) a.removeAttribute(Look.COMMENT);
            else a.addAttribute(Look.COMMENT, c);
        });
    }

    private int[] commentRange(int pos, Comment c) {
        int s = pos;
        int e = pos;
        while (s > 0 && c.equals(Look.commentOf(doc.getCharacterElement(s - 1).getAttributes()))) s = doc.getCharacterElement(s - 1).getStartOffset();
        while (e < doc.getLength() && c.equals(Look.commentOf(doc.getCharacterElement(e).getAttributes()))) e = doc.getCharacterElement(e).getEndOffset();
        return new int[]{s, Math.min(e, doc.getLength())};
    }

    /** Selects the next commented text after the caret, going round to the start. False if there's none. */
    public boolean nextComment() {
        int from = getSelectionEnd();
        for (int pass = 0; pass < 2; pass++) {
            for (int pos = pass == 0 ? from : 0; pos < doc.getLength(); ) {
                Element leaf = doc.getCharacterElement(pos);
                Comment c = Look.commentOf(leaf.getAttributes());
                if (c != null && (pass == 1 || leaf.getStartOffset() >= from)) {
                    int[] r = commentRange(leaf.getStartOffset(), c);
                    select(r[0], r[1]);
                    return true;
                }
                pos = Math.max(pos + 1, leaf.getEndOffset());
            }
        }
        return false;
    }

    public void setLink(String url) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        if (start == end) {
            // no selection: link the word at the caret, or insert the address itself
            int[] word = wordAt(start);
            if (word[1] > word[0]) {
                start = word[0];
                end = word[1];
            } else if (url != null && !url.isBlank()) {
                SimpleAttributeSet a = new SimpleAttributeSet(getInputAttributes());
                Look.link(a, url, doc.paper());
                try {
                    doc.insertString(start, url, a);
                } catch (BadLocationException ignored) {
                    // caret was valid a moment ago
                }
                return;
            }
        }
        int s = start;
        int e = end;
        editLeaves(s, e, a -> Look.link(a, url, doc.paper()));
    }

    private int[] wordAt(int pos) {
        try {
            String text = doc.getText(0, doc.getLength());
            int s = pos;
            int e = pos;
            while (s > 0 && !Character.isWhitespace(text.charAt(s - 1))) s--;
            while (e < text.length() && !Character.isWhitespace(text.charAt(e))) e++;
            return new int[]{s, e};
        } catch (BadLocationException e) {
            return new int[]{pos, pos};
        }
    }

    public void setStyle(Style s) {
        beginGroup();
        try {
            int start = getSelectionStart();
            doc.setParagraph(start, getSelectionEnd() - start, s, null, s.isList() ? null : 0);
        } finally {
            endGroup();
        }
    }

    /** Toggles a list style: on for the selected paragraphs, or back to body text if they already are that list. */
    public void toggleList(Style list) {
        setStyle(currentStyle() == list ? Style.NORMAL : list);
    }

    public void setAlign(Align a) {
        beginGroup();
        try {
            int start = getSelectionStart();
            doc.setParagraph(start, getSelectionEnd() - start, null, a, null);
        } finally {
            endGroup();
        }
    }

    public ParaFormat currentFormat() {
        return Look.formatOf(currentParagraph().getAttributes());
    }

    /** Changes the spacing or indents of the selected paragraphs. */
    public void setFormat(java.util.function.UnaryOperator<ParaFormat> change) {
        beginGroup();
        try {
            int start = getSelectionStart();
            doc.setParagraph(start, getSelectionEnd() - start, null, null, null, change);
        } finally {
            endGroup();
        }
    }

    /** Word's indent buttons: lists change level, other paragraphs move by half an inch. */
    public void indentAny(int direction) {
        if (!indent(direction)) setFormat(f -> f.withIndent(Math.max(0f, f.indent() + 36f * direction), f.firstLine()));
    }

    /** Moves list paragraphs in (+1) or out (-1). Returns false if the caret isn't in a list. */
    public boolean indent(int delta) {
        Element para = currentParagraph();
        if (!Look.styleOf(para.getAttributes()).isList()) return false;
        int level = Math.max(0, Math.min(8, Look.levelOf(para.getAttributes()) + delta));
        beginGroup();
        try {
            int start = getSelectionStart();
            doc.setParagraph(start, getSelectionEnd() - start, null, null, level);
        } finally {
            endGroup();
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------- inserting

    /** Inserts a table or page break as its own paragraph at the caret. These aren't tracked. */
    public void insertBlock(Component block) {
        doc.untracked(() -> putBlock(block));
    }

    private boolean keepsWidths = true;
    private boolean setting;

    void keepsWidths(boolean yes) {
        keepsWidths = yes;
    }

    /** After an edit: where the columns changed, or something with a width of its own came into one, sets the text again. */
    private void keepWidths(boolean added) {
        if (!keepsWidths || doc.isCell() || setting) return;
        if (!doc.columnsChanged() && !(added && doc.hasColumns())) return;
        setting = true;
        javax.swing.SwingUtilities.invokeLater(() -> {
            setting = false;
            quietly(() -> doc.restyle(doc.paper(), doc.zoom(), doc.contentWidth()));
        });
    }

    /** The mark that starts the columns the caret is in, or -1 where there's none before it. */
    private int columnMark(int offset) {
        Element root = doc.getDefaultRootElement();
        for (int i = root.getElementIndex(offset); i >= 0; i--) if (QuillDocument.blockOf(root.getElement(i)) instanceof Blocks.Columns && root.getElement(i).getStartOffset() <= offset) return root.getElement(i).getStartOffset();
        return -1;
    }

    /**
     * Puts text in columns: the selected paragraphs if there are some, or everything that has the same columns as the
     * place the caret is in.
     */
    void setColumns(Block.Columns c) {
        int from = getSelectionStart();
        int to = getSelectionEnd();
        boolean some = to > from && doc.getParagraphElement(from) != doc.getParagraphElement(Math.max(from, to - 1));
        List<Block> body = new ArrayList<>(doc.blocks(0, doc.getLength()));
        Element root = doc.getDefaultRootElement();
        int first = root.getElementIndex(from);
        int last = root.getElementIndex(Math.max(from, to - 1));
        List<Block> now = new ArrayList<>();
        Block.Columns here = Block.Columns.ONE;
        int mark = some ? -1 : columnMark(from);
        if (!some && mark < 0) now.add(c);
        for (int i = 0; i < body.size(); i++) {
            Block b = body.get(i);
            if (some && i == first) now.add(c);
            if (b instanceof Block.Columns was) {
                here = was;
                if (some && i >= first && i <= last) continue;
                if (!some && root.getElement(i).getStartOffset() == mark) b = c;
            }
            now.add(b);
            if (some && i == last) now.add(here);
        }
        now = Block.Columns.tidy(now);
        if (now.equals(body)) return;
        List<Block> settled = now;
        int caret = getCaretPosition();
        int shift = (int) (settled.stream().filter(Block.Columns.class::isInstance).count() - body.stream().filter(Block.Columns.class::isInstance).count());
        beginGroup();
        try {
            // only the marks change, from the end so that the places before them stay put
            doc.untracked(() -> marks(body, settled));
        } finally {
            endGroup();
        }
        setCaretPosition(Math.max(0, Math.min(doc.getLength(), caret + (shift > 0 && from == caret ? 2 * (int) settled.subList(0, Math.min(settled.size(), first + 1)).stream().filter(Block.Columns.class::isInstance).count() : 0))));
    }

    /** Takes out every mark and puts the new ones in. */
    private void marks(List<Block> was, List<Block> now) {
        Element root = doc.getDefaultRootElement();
        try {
            for (int i = root.getElementCount() - 1; i >= 0; i--) {
                Element e = root.getElement(i);
                if (QuillDocument.blockOf(e) instanceof Blocks.Columns) doc.remove(e.getStartOffset(), Math.min(e.getEndOffset(), doc.getLength()) - e.getStartOffset());
            }
            int at = 0;   // which paragraph the next one goes before
            for (Block b : now) {
                if (b instanceof Block.Columns c) {
                    Element before = root.getElement(Math.min(at, root.getElementCount() - 1));
                    boolean block = QuillDocument.isBlock(before);
                    int pos = before.getStartOffset();
                    javax.swing.text.AttributeSet look = before.getAttributes().copyAttributes();
                    // a paragraph of its own in front, then what was there gets its looks back
                    doc.insertString(pos, "\n", null);
                    Element mine = root.getElement(at);
                    doc.setParagraph(mine.getStartOffset(), 0, Style.NORMAL, Align.LEFT, 0);
                    SimpleAttributeSet ca = new SimpleAttributeSet();
                    StyleConstants.setComponent(ca, doc.component(c));
                    doc.insertString(pos, " ", ca);
                    SimpleAttributeSet tight = new SimpleAttributeSet();
                    StyleConstants.setSpaceAbove(tight, 0);
                    StyleConstants.setSpaceBelow(tight, 0);
                    doc.setParagraphAttributes(pos, 0, tight, false);
                    if (!block) doc.setParagraphAttributes(root.getElement(at + 1).getStartOffset(), 0, look, true);
                }
                at++;
            }
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        }
    }

    private void putBlock(Component block) {
        beginGroup();
        try {
            int pos = getSelectionStart();
            if (getSelectionEnd() > pos) doc.remove(pos, getSelectionEnd() - pos);
            Element para = doc.getParagraphElement(pos);
            if (QuillDocument.isBlock(para)) {
                // the caret is on another block: the new one goes after it
                pos = Math.min(para.getEndOffset(), doc.getLength());
                para = doc.getParagraphElement(pos);
            }
            // start a fresh paragraph unless the caret is already at the start of an empty one
            boolean emptyPara = para.getEndOffset() - para.getStartOffset() <= 1 && !QuillDocument.isBlock(para);
            if (!emptyPara) {
                if (pos != para.getStartOffset()) {
                    doc.insertString(pos, "\n", null);
                    pos++;
                }
                doc.insertString(pos, "\n", null);
            }
            doc.setParagraph(pos, 0, Style.NORMAL, Align.LEFT, 0);
            SimpleAttributeSet ca = new SimpleAttributeSet();
            StyleConstants.setComponent(ca, block);
            doc.insertString(pos, " ", ca);
            Element blockPara = doc.getParagraphElement(pos);
            SimpleAttributeSet tight = new SimpleAttributeSet();
            StyleConstants.setSpaceAbove(tight, 0);
            StyleConstants.setSpaceBelow(tight, 0);
            doc.setParagraphAttributes(blockPara.getStartOffset(), 0, tight, false);
            int after = blockPara.getEndOffset();
            if (after >= doc.getLength()) {
                doc.insertString(doc.getLength(), "\n", null);
                doc.setParagraph(doc.getLength(), 0, Style.NORMAL, Align.LEFT, 0);
            }
            setCaretPosition(Math.min(doc.getLength(), blockPara.getEndOffset()));
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        } finally {
            endGroup();
        }
    }

    /** Inserts a table, page break, line or table of contents at the caret. */
    public void insertBlock(Block block) {
        if (doc.isCell()) {
            Toolkit.getDefaultToolkit().beep();   // Quill's table cells hold text and pictures
            return;
        }
        insertBlock(doc.component(block));
        doc.refreshContents();
    }

    /** Inserts a picture or footnote as one character at the caret, replacing any selection. */
    public void insertInline(Inline object) {
        beginGroup();
        try {
            int pos = getSelectionStart();
            if (getSelectionEnd() > pos) {
                if (object instanceof Note) pos = getSelectionEnd();   // a footnote goes after the words it's about
                else doc.remove(pos, getSelectionEnd() - pos);
            }
            int before = doc.getLength();
            doc.insertString(pos, Run.OBJECT, doc.runAttributes(Run.of(object)));
            setCaretPosition(Math.min(doc.getLength(), pos + doc.getLength() - before));
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        } finally {
            endGroup();
        }
    }

    /** The words of the paragraph the caret is in. */
    String paragraphText() {
        javax.swing.text.Element p = doc.getParagraphElement(getCaretPosition());
        try {
            return doc.getText(p.getStartOffset(), p.getEndOffset() - p.getStartOffset());
        } catch (BadLocationException e) {
            return "";
        }
    }

    /** Where the one character at {@code pos} is drawn, or null. */
    java.awt.Rectangle boxOf(int pos) {
        try {
            java.awt.geom.Rectangle2D a = modelToView2D(pos);
            java.awt.geom.Rectangle2D b = modelToView2D(pos + 1);
            if (a == null || b == null) return null;
            int w = (int) Math.round(b.getX() - a.getX());
            return new java.awt.Rectangle((int) a.getX(), (int) a.getY(), w > 0 ? w : StyleConstants.getIcon(doc.getCharacterElement(pos).getAttributes()).getIconWidth(), (int) a.getHeight());
        } catch (BadLocationException e) {
            return null;
        }
    }

    /** Inserts an equation. One that has a line of its own gets a paragraph of its own, in the middle. */
    void insertFormula(io.github.edxx11.quill.model.Formula f) {
        beginGroup();
        try {
            if (f.display()) {
                javax.swing.text.Element p = doc.getParagraphElement(getSelectionStart());
                if (!doc.getText(p.getStartOffset(), getSelectionStart() - p.getStartOffset()).isBlank()) replaceSelection("\n");
                p = doc.getParagraphElement(getSelectionStart());
                int at = getSelectionStart();
                if (!doc.getText(at, Math.max(0, p.getEndOffset() - 1 - at)).isBlank()) {
                    doc.insertString(at, "\n", getInputAttributes());
                    setCaretPosition(at);
                }
                if (Look.styleOf(doc.getParagraphElement(getCaretPosition()).getAttributes()) == io.github.edxx11.quill.model.Style.NORMAL) setAlign(io.github.edxx11.quill.model.Align.CENTER);
            }
            insertInline(f);
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        } finally {
            endGroup();
        }
    }

    /** The biggest a new picture may be, in points: the width between the margins, and most of a page tall. */
    public float[] pictureRoom() {
        float w = doc.contentWidth() / Look.PX_PER_PT / doc.zoom();
        return new float[]{Math.max(24f, w - 4f), 620f};
    }

    /** The picture or footnote selected (or just before the caret), as {position}, or -1. */
    int inlineAt(Class<? extends Inline> kind) {
        int s = getSelectionStart();
        int e = getSelectionEnd();
        if (e - s == 1 && kind.isInstance(inline(s))) return s;
        if (e == s && s > 0 && kind.isInstance(inline(s - 1))) return s - 1;
        return e == s && kind.isInstance(inline(s)) ? s : -1;
    }

    Inline inline(int pos) {
        return pos < 0 || pos >= doc.getLength() ? null : Inlines.of(doc.getCharacterElement(pos).getAttributes());
    }

    /** Swaps the picture or footnote at {@code pos} for another (a new size, new text). */
    void replaceInline(int pos, Inline with) {
        beginGroup();
        try {
            SimpleAttributeSet a = new SimpleAttributeSet(doc.getCharacterElement(pos).getAttributes().copyAttributes());
            StyleConstants.setIcon(a, Inlines.icon(with, doc));
            doc.setCharacterAttributes(pos, 1, a, true);
        } finally {
            endGroup();
        }
        if (with instanceof Picture) select(pos, pos + 1);
    }

    /** Inserts document content (from paste or a template) at the caret, keeping its formatting. */
    public void insertBlocks(List<Block> copied) {
        if (copied.isEmpty()) return;
        List<Block> blocks = Doc.settle(copied, true);   // what's copied comes without other people's changes
        beginGroup();
        try {
            int pos = getSelectionStart();
            if (getSelectionEnd() > pos) doc.remove(pos, getSelectionEnd() - pos);
            boolean firstPara = true;
            for (int i = 0; i < blocks.size(); i++) {
                Block b = blocks.get(i);
                boolean lastBlock = i == blocks.size() - 1;
                if (b instanceof Block.Para p) {
                    if (!firstPara) {
                        doc.insertString(pos, "\n", null);
                        pos++;
                    }
                    int paraStart = pos;
                    for (Run r : p.runs()) {
                        doc.insertString(pos, r.text(), doc.runAttributes(r));
                        pos += r.text().length();
                    }
                    // a single pasted line takes on the paragraph it lands in; whole paragraphs bring their style
                    if (blocks.size() > 1) doc.setParagraph(paraStart, 0, p.style(), p.align(), p.level(), f -> p.format());
                    firstPara = false;
                } else {
                    setCaretPosition(pos);
                    insertBlock(doc.component(b));
                    pos = getCaretPosition();
                    firstPara = !lastBlock;
                    if (!lastBlock && blocks.get(i + 1) instanceof Block.Para) firstPara = true;
                }
            }
            setCaretPosition(Math.min(pos, doc.getLength()));
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        } finally {
            endGroup();
        }
    }

    // ---------------------------------------------------------------------------------------- keyboard

    private void bindKeys() {
        int ctrl = menuMask();
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "quill.enter", this::enter);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), "quill.newLine", this::newLine);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "quill.tab", () -> {
            if (!indent(1)) replaceSelection("\t");
        });
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK), "quill.untab", () -> indent(-1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "quill.backspace", this::backspace);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "quill.delete", this::deleteForward);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Z, ctrl), "quill.undo", this::undo);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Y, ctrl), "quill.redo", this::redo);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Z, ctrl | InputEvent.SHIFT_DOWN_MASK), "quill.redo2", this::redo);
        // copy and paste go through RichTransfer
        getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_V, ctrl | InputEvent.SHIFT_DOWN_MASK), "quill.pastePlain");
        getActionMap().put("quill.pastePlain", action(this::pastePlain));
    }

    /** Ctrl on Windows and Linux (Cmd on a Mac). */
    /** "Cmd" on a Mac, "Ctrl" elsewhere: the key shortcuts and Ctrl+click use. */
    public static String modKey() {
        return (menuMask() & InputEvent.META_DOWN_MASK) != 0 ? "Cmd" : "Ctrl";
    }

    static int menuMask() {
        try {
            return Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        } catch (java.awt.HeadlessException e) {
            return InputEvent.CTRL_DOWN_MASK;
        }
    }

    private void bind(KeyStroke ks, String name, Runnable r) {
        getInputMap(JComponent.WHEN_FOCUSED).put(ks, name);
        getActionMap().put(name, action(r));
    }

    static Action action(Runnable r) {
        return new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        };
    }

    @Override
    protected void processKeyEvent(KeyEvent e) {
        if (e.getID() == KeyEvent.KEY_TYPED) lastTyped = e.getKeyChar();
        super.processKeyEvent(e);
    }

    /** Enter: ends an empty list item's list; after a heading, the next paragraph is body text. */
    /** Shift+Enter: a new line in the same paragraph, in the formatting being typed in. */
    void newLine() {
        beginGroup();
        try {
            SimpleAttributeSet a = new SimpleAttributeSet(getInputAttributes());
            StyleConstants.setIcon(a, Inlines.icon(io.github.edxx11.quill.model.Break.LINE, doc));
            int pos = getSelectionStart();
            if (getSelectionEnd() > pos) doc.remove(pos, getSelectionEnd() - pos);
            int before = doc.getLength();
            doc.insertString(pos, Run.OBJECT, a);
            setCaretPosition(Math.min(doc.getLength(), pos + doc.getLength() - before));
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        } finally {
            endGroup();
        }
    }

    private void enter() {
        Element para = currentParagraph();
        Style s = Look.styleOf(para.getAttributes());
        boolean empty = para.getEndOffset() - para.getStartOffset() <= 1;
        if (s.isList() && empty && getSelectionStart() == getSelectionEnd()) {
            if (Look.levelOf(para.getAttributes()) > 0) indent(-1);
            else setStyle(Style.NORMAL);
            return;
        }
        beginGroup();
        try {
            int caret = getSelectionStart();
            boolean atEnd = caret == para.getEndOffset() - 1;
            replaceSelection("\n");
            if (s == Style.CHECKLIST) doc.setParagraph(getCaretPosition(), 0, null, null, null, f -> f.withChecked(false));
            if ((s.isHeading() || s == Style.QUOTE) && atEnd) {
                doc.setParagraph(getCaretPosition(), 0, Style.NORMAL, Align.LEFT, 0);
                // drop marks from the heading so body text starts plain
                getInputAttributes().removeAttributes(getInputAttributes());
            }
        } finally {
            endGroup();
        }
    }

    /** Backspace at the start of a list item or styled paragraph first turns it back into body text. */
    private void backspace() {
        int pos = getSelectionStart();
        Element para = currentParagraph();
        Style s = Look.styleOf(para.getAttributes());
        if (getSelectionEnd() == pos && pos == para.getStartOffset() && pos > 0) {
            // right after a table or page break: delete the whole block
            Element prev = doc.getParagraphElement(pos - 1);
            if (QuillDocument.isBlock(prev)) {
                removeParagraph(prev);
                return;
            }
        }
        if (getSelectionEnd() == pos && QuillDocument.isBlock(para) && pos > para.getStartOffset()) {
            removeParagraph(para);
            return;
        }
        if (getSelectionEnd() == pos && pos == para.getStartOffset() && (s.isList() || s == Style.QUOTE || s == Style.CODE)) {
            if (s.isList() && Look.levelOf(para.getAttributes()) > 0) indent(-1);
            else setStyle(Style.NORMAL);
            return;
        }
        Action delete = getActionMap().get(DefaultEditorKit.deletePrevCharAction);
        if (delete != null) delete.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, null));
    }

    /** Delete at the end of a paragraph that's followed by a table or page break deletes the block. */
    private void deleteForward() {
        int pos = getSelectionStart();
        Element para = currentParagraph();
        if (getSelectionEnd() == pos && pos == para.getEndOffset() - 1 && para.getEndOffset() < doc.getLength()) {
            Element next = doc.getParagraphElement(para.getEndOffset());
            if (QuillDocument.isBlock(next)) {
                removeParagraph(next);
                return;
            }
        }
        if (getSelectionEnd() == pos && QuillDocument.isBlock(para)) {
            removeParagraph(para);
            return;
        }
        Action delete = getActionMap().get(DefaultEditorKit.deleteNextCharAction);
        if (delete != null) delete.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, null));
    }

    /** Removes a whole paragraph (text, block and line ending) as one undo step. */
    void removeParagraph(Element para) {
        int start = para.getStartOffset();
        int end = Math.min(para.getEndOffset(), doc.getLength());
        if (end <= start) return;
        beginGroup();
        try {
            doc.remove(start, end - start);
            setCaretPosition(Math.min(start, doc.getLength()));
        } catch (BadLocationException e) {
            Toolkit.getDefaultToolkit().beep();
        } finally {
            endGroup();
        }
    }

    /** Typing "# ", "## ", "### ", "- ", "* ", "1. " or "> " at the start of a paragraph sets its style. */
    void markdownShortcut() {
        int caret = getCaretPosition();
        Element para = doc.getParagraphElement(caret);
        if (Look.styleOf(para.getAttributes()) != Style.NORMAL) return;
        int start = para.getStartOffset();
        if (caret - start > 4) return;
        String prefix;
        try {
            prefix = doc.getText(start, caret - start);
        } catch (BadLocationException e) {
            return;
        }
        Style s = switch (prefix) {
            case "# " -> Style.HEADING1;
            case "## " -> Style.HEADING2;
            case "### " -> Style.HEADING3;
            case "- ", "* " -> Style.BULLET;
            case "1. ", "1) " -> Style.NUMBERED;
            case "> " -> Style.QUOTE;
            case "[] ", "[ ] " -> Style.CHECKLIST;
            default -> null;
        };
        if (s == null) return;
        beginGroup();
        try {
            doc.remove(start, prefix.length());
            doc.setParagraph(start, 0, s, null, 0);
        } catch (BadLocationException ignored) {
            // the paragraph changed under us: leave it
        } finally {
            endGroup();
        }
    }

    /** Whether typing tidies itself: curly quotes, dashes, © and the like. */
    static boolean smartTyping = true;

    private static final java.util.Map<String, String> SMART = java.util.Map.of("(c)", "©", "(r)", "®", "(tm)", "™",
            "...", "…", "->", "→", "<-", "←", "=>", "⇒", "1/2", "½", "1/4", "¼");

    /** Tidies what was just typed: "quotes" turn curly, two hyphens make a dash, (c) makes ©. One undo takes it back. */
    void autocorrect(char typed) {
        int caret = getCaretPosition();
        if (!smartTyping || caret < 1 || currentStyle() == Style.CODE || hasMark(Mark.CODE)) return;
        try {
            int line = currentParagraph().getStartOffset();
            String before = doc.getText(line, caret - line);
            if (before.isEmpty() || before.charAt(before.length() - 1) != typed) return;
            String prior = before.substring(0, before.length() - 1);
            char prev = prior.isEmpty() ? ' ' : prior.charAt(prior.length() - 1);
            boolean opens = Character.isWhitespace(prev) || "([{\u2018\u201C\u2014\u2013/".indexOf(prev) >= 0;
            if (typed == '"') swap(caret - 1, 1, opens ? "\u201C" : "\u201D");
            else if (typed == '\'') swap(caret - 1, 1, opens ? "\u2018" : "\u2019");
            else if (typed == ' ') {
                if (prior.endsWith(" --") || prior.endsWith(" -") && prior.strip().length() > 1) {
                    int n = prior.endsWith("--") ? 2 : 1;
                    swap(caret - 1 - n, n, "\u2013");
                    return;
                }
                for (var e : SMART.entrySet()) {
                    int n = e.getKey().length();
                    if (!prior.toLowerCase(java.util.Locale.ROOT).endsWith(e.getKey())) continue;
                    char edge = prior.length() > n ? prior.charAt(prior.length() - n - 1) : ' ';
                    // a fraction only stands alone (not 11/2), and -> only outside a longer arrow
                    if (Character.isDigit(e.getKey().charAt(0)) && !Character.isWhitespace(edge) || edge == e.getKey().charAt(0)) continue;
                    swap(caret - 1 - n, n, e.getValue());
                    return;
                }
            }
        } catch (BadLocationException ignored) {
            // the text moved on
        }
    }

    private void swap(int at, int length, String with) throws BadLocationException {
        int caret = getCaretPosition();
        AttributeSet a = doc.getCharacterElement(at).getAttributes().copyAttributes();
        beginGroup();
        try {
            doc.insertString(at + length, with, a);
            doc.remove(at, length);
            setCaretPosition(Math.min(doc.getLength(), caret - length + with.length()));
        } finally {
            endGroup();
        }
    }

    // ------------------------------------------------------------------------------------ clipboard

    // Swing's own copy(), cut() and paste() run whatever "copy", "cut" and "paste" are in the action map. Here those are
    // the menu's commands, which call these: round and round. So these go to the clipboard themselves.

    @Override
    public void copy() {
        clipboard(TransferHandler.getCopyAction(), "copy");
    }

    @Override
    public void cut() {
        if (isEditable() && isEnabled()) clipboard(TransferHandler.getCutAction(), "cut");
    }

    @Override
    public void paste() {
        if (isEditable() && isEnabled()) clipboard(TransferHandler.getPasteAction(), "paste");
    }

    private void clipboard(javax.swing.Action a, String name) {
        a.actionPerformed(new java.awt.event.ActionEvent(this, java.awt.event.ActionEvent.ACTION_PERFORMED, name));
    }

    /** Pastes clipboard text without its formatting. */
    public void pastePlain() {
        Clipboard cb = Toolkit.getDefaultToolkit().getSystemClipboard();
        try {
            if (cb.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                String text = String.valueOf(cb.getData(DataFlavor.stringFlavor)).replace("\r\n", "\n").replace('\r', '\n');
                replaceSelection(text);
            }
        } catch (UnsupportedFlavorException | IOException | IllegalStateException e) {
            Toolkit.getDefaultToolkit().beep();
        }
    }

    /** The selection as Quill JSON. */
    String selectionJson() {
        int s = getSelectionStart();
        int e = getSelectionEnd();
        if (e <= s) return null;
        return QuillJson.write(new Doc(Doc.Meta.DEFAULT, doc.blocks(s, e)));
    }

    String selectionText() {
        int s = getSelectionStart();
        int e = getSelectionEnd();
        if (e <= s) return "";
        StringBuilder sb = new StringBuilder();
        List<Block> blocks = doc.blocks(s, e);
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            String t = new Doc(Doc.Meta.DEFAULT, List.of(b)).plainText();
            if (b instanceof Block.PageBreak) t = "\n";
            if (i == blocks.size() - 1 && t.endsWith("\n")) t = t.substring(0, t.length() - 1);
            sb.append(t);
        }
        return sb.toString();
    }

    static boolean isPicture(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(png|jpe?g|gif|bmp|tiff?|webp|svg)$");
    }

    private static java.awt.image.BufferedImage buffered(java.awt.Image img) {
        if (img instanceof java.awt.image.BufferedImage b) return b;
        java.awt.Image full = new javax.swing.ImageIcon(img).getImage();   // waits until it's loaded
        java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(Math.max(1, full.getWidth(null)), Math.max(1, full.getHeight(null)),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = b.createGraphics();
        g.drawImage(full, 0, 0, null);
        g.dispose();
        return b;
    }

    /** Inserts an image file at the caret, or says why it can't. */
    public boolean insertPicture(java.nio.file.Path file) {
        try {
            if (java.nio.file.Files.size(file) > Pictures.MAX_BYTES) throw new IOException("This picture is over 64 MB. Make it smaller first.");
            float[] room = pictureRoom();
            insertInline(Pictures.of(java.nio.file.Files.readAllBytes(file), "", room[0], room[1]));
            return true;
        } catch (IOException e) {
            javax.swing.JOptionPane.showMessageDialog(this, "Couldn't add " + file.getFileName() + ".\n\n" + e.getMessage(),
                    "Picture", javax.swing.JOptionPane.WARNING_MESSAGE);
            return false;
        }
    }

    // --------------------------------------------------------------------- pictures under the mouse

    /** Where the character at {@code pos} is drawn, if it's a picture. */
    java.awt.Rectangle pictureBox(int pos) {
        if (!(inline(pos) instanceof Picture)) return null;
        try {
            java.awt.geom.Rectangle2D a = modelToView2D(pos);
            java.awt.geom.Rectangle2D b = modelToView2D(pos + 1);
            var icon = StyleConstants.getIcon(doc.getCharacterElement(pos).getAttributes());
            if (a == null || b == null || icon == null) return null;
            // the caret there is as tall as the line; pictures stand on its baseline, which the tallest thing in it sets
            int h = icon.getIconHeight();
            float ascent = Look.px(currentSizeAt(pos), doc.zoom());
            Element para = doc.getParagraphElement(pos);
            for (int i = 0; i < para.getElementCount(); i++) {
                Element leaf = para.getElement(i);
                if (!(Inlines.of(leaf.getAttributes()) instanceof Picture)) continue;
                java.awt.geom.Rectangle2D r = modelToView2D(leaf.getStartOffset());
                if (r != null && r.getY() == a.getY()) ascent = Math.max(ascent, StyleConstants.getIcon(leaf.getAttributes()).getIconHeight());
            }
            return new java.awt.Rectangle((int) a.getX(), (int) Math.round(a.getY() + ascent - h), icon.getIconWidth(), h);
        } catch (BadLocationException e) {
            return null;
        }
    }

    private float currentSizeAt(int pos) {
        return Look.sizeOf(Look.styleOf(doc.getParagraphElement(pos).getAttributes()));
    }

    private int pictureUnder(java.awt.Point p) {
        int hit = viewToModel2D(p);
        for (int pos = Math.max(0, hit - 1); pos <= hit; pos++) {
            java.awt.Rectangle r = pictureBox(pos);
            if (r != null && r.contains(p)) return pos;
        }
        return -1;
    }

    private int[] grabbed;
    private int grabbedAt = -1;
    private java.awt.Rectangle ghost;

    /** The handle of the selected picture under a point, or null. */
    private int[] handleUnder(java.awt.Point p) {
        int pos = getSelectionEnd() - getSelectionStart() == 1 ? getSelectionStart() : -1;
        java.awt.Rectangle r = pos < 0 ? null : pictureBox(pos);
        if (r == null) return null;
        for (int[] h : Inlines.HANDLES) {
            java.awt.Rectangle k = Inlines.handle(r, h);
            k.grow(3, 3);
            if (k.contains(p)) return h;
        }
        return null;
    }

    @Override
    protected void processMouseEvent(java.awt.event.MouseEvent e) {
        if (e.getID() == java.awt.event.MouseEvent.MOUSE_PRESSED && javax.swing.SwingUtilities.isLeftMouseButton(e)) {
            grabbed = handleUnder(e.getPoint());
            if (grabbed != null) {
                grabbedAt = getSelectionStart();
                ghost = pictureBox(grabbedAt);
                e.consume();
                return;
            }
            Element box = checkboxUnder(e.getPoint());
            if (box != null) {
                beginGroup();
                doc.setParagraph(box.getStartOffset(), 0, null, null, null, f -> f.withChecked(!f.checked()));
                endGroup();
                e.consume();
                return;
            }
            int pic = pictureUnder(e.getPoint());
            if (pic >= 0) {
                requestFocusInWindow();
                select(pic, pic + 1);
                e.consume();
                return;
            }
        }
        if (e.getID() == java.awt.event.MouseEvent.MOUSE_RELEASED && grabbed != null) {
            if (ghost != null && inline(grabbedAt) instanceof Picture p) {
                float unit = Look.PX_PER_PT * doc.zoom();
                replaceInline(grabbedAt, p.sized(ghost.width / unit, ghost.height / unit));
            }
            grabbed = null;
            ghost = null;
            repaint();
            return;
        }
        super.processMouseEvent(e);
    }

    @Override
    protected void processMouseMotionEvent(java.awt.event.MouseEvent e) {
        if (grabbed != null && e.getID() == java.awt.event.MouseEvent.MOUSE_DRAGGED) {
            java.awt.Rectangle r = pictureBox(grabbedAt);
            if (r == null) return;
            // the top left corner stays put, so dragging a left or top handle grows the other way
            double w = grabbed[0] == 0 ? r.width : grabbed[0] > 0 ? e.getX() - r.x : r.width + r.x - e.getX();
            double h = grabbed[1] == 0 ? r.height : grabbed[1] > 0 ? e.getY() - r.y : r.height + r.y - e.getY();
            if (grabbed[0] != 0 && grabbed[1] != 0) {   // corners keep the shape
                double k = Math.max(w / r.width, h / r.height);
                w = r.width * k;
                h = r.height * k;
            }
            double most = doc.contentWidth() - 4;
            if (w > most) {
                if (grabbed[0] != 0 && grabbed[1] != 0) h *= most / w;
                w = most;
            }
            ghost = new java.awt.Rectangle(r.x, r.y, (int) Math.max(8, w), (int) Math.max(8, h));
            repaint();
            return;
        }
        int[] h = e.getID() == java.awt.event.MouseEvent.MOUSE_MOVED ? handleUnder(e.getPoint()) : null;
        super.processMouseMotionEvent(e);
        if (h != null) {
            int slant = h[0] * h[1];
            setCursor(java.awt.Cursor.getPredefinedCursor(slant > 0 ? java.awt.Cursor.SE_RESIZE_CURSOR : slant < 0 ? java.awt.Cursor.NE_RESIZE_CURSOR
                    : h[0] != 0 ? java.awt.Cursor.E_RESIZE_CURSOR : java.awt.Cursor.S_RESIZE_CURSOR));
        }
    }

    /** The checklist paragraph whose checkbox is under a point, or null. */
    private Element checkboxUnder(java.awt.Point p) {
        int pos = viewToModel2D(p);
        if (pos < 0) return null;
        Element para = doc.getParagraphElement(pos);
        if (Look.styleOf(para.getAttributes()) != Style.CHECKLIST) return null;
        try {
            java.awt.geom.Rectangle2D r = modelToView2D(para.getStartOffset());
            if (r == null) return null;
            java.awt.Insets in = getInsets();
            int above = Math.round(StyleConstants.getSpaceAbove(para.getAttributes()));
            java.awt.Rectangle box = QuillEditorKit.checkbox(para, doc, new java.awt.Rectangle(in.left, (int) r.getY() - above, 10, 10));
            box.grow(4, 4);
            return box.contains(p) ? para : null;
        } catch (BadLocationException e) {
            return null;
        }
    }

    private final java.util.Map<java.awt.Font, java.awt.FontMetrics> even = new java.util.HashMap<>();
    private static final java.awt.Graphics2D RULER = ruler();

    private static java.awt.Graphics2D ruler() {
        java.awt.Graphics2D g = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB).createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(java.awt.RenderingHints.KEY_FRACTIONALMETRICS, java.awt.RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    /**
     * Letters are measured at their true widths, not rounded to whole pixels: words are spaced evenly, and lines break
     * at the same words on screen, on paper and in a PDF.
     */
    @Override
    public java.awt.FontMetrics getFontMetrics(java.awt.Font f) {
        // called while the superclass is being made, before the map is
        return even == null ? RULER.getFontMetrics(f) : even.computeIfAbsent(f, RULER::getFontMetrics);
    }

    @Override
    protected void paintComponent(java.awt.Graphics g) {
        if (g instanceof java.awt.Graphics2D g2) g2.setRenderingHint(java.awt.RenderingHints.KEY_FRACTIONALMETRICS, java.awt.RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        super.paintComponent(g);
        if (Blocks.printing) return;
        java.awt.Rectangle r = ghost;
        if (r == null && getSelectionEnd() - getSelectionStart() == 1) r = pictureBox(getSelectionStart());
        if (r != null) Inlines.paintFrame(g, r);
    }

    /** Copies and pastes with formatting between EDX Quill windows, and as plain text everywhere else. */
    private final class RichTransfer extends TransferHandler {
        @Override
        public int getSourceActions(JComponent c) {
            return COPY_OR_MOVE;
        }

        @Override
        protected Transferable createTransferable(JComponent c) {
            String json = selectionJson();
            String text = selectionText();
            if (json == null) return null;
            List<Block> blocks = doc.blocks(getSelectionStart(), getSelectionEnd());
            // web formatting too, so Word, mail and Google Docs keep the look
            String html = WebExport.fragment(new Doc(Doc.Meta.DEFAULT, blocks));
            Picture only = blocks.size() == 1 && blocks.getFirst() instanceof Block.Para p && p.runs().size() == 1
                    && p.runs().getFirst().inline() instanceof Picture pic ? pic : null;
            DataFlavor[] flavors = only == null
                    ? new DataFlavor[]{QUILL_FLAVOR, DataFlavor.allHtmlFlavor, DataFlavor.stringFlavor}
                    : new DataFlavor[]{QUILL_FLAVOR, DataFlavor.imageFlavor, DataFlavor.allHtmlFlavor, DataFlavor.stringFlavor};
            return new Transferable() {
                @Override
                public DataFlavor[] getTransferDataFlavors() {
                    return flavors.clone();
                }

                @Override
                public boolean isDataFlavorSupported(DataFlavor f) {
                    return List.of(flavors).contains(f);
                }

                @Override
                public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
                    if (f.equals(QUILL_FLAVOR)) return json;
                    if (f.equals(DataFlavor.allHtmlFlavor)) return html;
                    if (f.equals(DataFlavor.stringFlavor)) return text;
                    if (only != null && f.equals(DataFlavor.imageFlavor)) {
                        try {
                            return Pictures.decode(only.data(), 6000);
                        } catch (IOException e) {
                            throw new UnsupportedFlavorException(f);
                        }
                    }
                    throw new UnsupportedFlavorException(f);
                }
            };
        }

        @Override
        protected void exportDone(JComponent source, Transferable data, int action) {
            if (action == MOVE) {
                int s = getSelectionStart();
                int e = getSelectionEnd();
                if (e > s) {
                    try {
                        doc.remove(s, e - s);
                    } catch (BadLocationException ignored) {
                        // already gone
                    }
                }
            }
        }

        @Override
        public boolean canImport(TransferSupport support) {
            return support.isDataFlavorSupported(QUILL_FLAVOR) || support.isDataFlavorSupported(DataFlavor.stringFlavor)
                    || support.isDataFlavorSupported(DataFlavor.javaFileListFlavor) || support.isDataFlavorSupported(DataFlavor.imageFlavor);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean importData(TransferSupport support) {
            if (support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                try {
                    List<java.io.File> pictures = new ArrayList<>();
                    List<java.io.File> others = new ArrayList<>();
                    for (java.io.File f : (List<java.io.File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)) {
                        (isPicture(f.getName()) ? pictures : others).add(f);
                    }
                    if (support.isDrop()) setCaretPosition(((javax.swing.text.JTextComponent.DropLocation) support.getDropLocation()).getIndex());
                    for (java.io.File f : pictures) insertPicture(f.toPath());
                    if (!others.isEmpty()) onFilesDropped.accept(others);
                    return true;
                } catch (UnsupportedFlavorException | IOException e) {
                    return false;
                }
            }
            beginGroup();
            try {
                if (support.isDrop()) {
                    var loc = (javax.swing.text.JTextComponent.DropLocation) support.getDropLocation();
                    setCaretPosition(loc.getIndex());
                }
                if (support.isDataFlavorSupported(QUILL_FLAVOR)) {
                    String json = String.valueOf(support.getTransferable().getTransferData(QUILL_FLAVOR));
                    Doc pasted = QuillJson.read(json);
                    insertBlocks(new ArrayList<>(pasted.body()));
                    return true;
                }
                boolean html = support.isDataFlavorSupported(DataFlavor.allHtmlFlavor);
                // a copied picture comes with a scrap of HTML around it: take the picture
                if (support.isDataFlavorSupported(DataFlavor.imageFlavor) && !support.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                    float[] room = pictureRoom();
                    insertInline(Pictures.of(buffered((java.awt.Image) support.getTransferable().getTransferData(DataFlavor.imageFlavor)), "", room[0], room[1]));
                    return true;
                }
                if (html) {
                    List<Block> blocks = HtmlReader.read(String.valueOf(support.getTransferable().getTransferData(DataFlavor.allHtmlFlavor))).body();
                    if (blocks.stream().anyMatch(b -> !(b instanceof Block.Para p) || !p.runs().isEmpty())) {
                        insertBlocks(new ArrayList<>(blocks));
                        return true;
                    }
                }
                if (support.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                    String text = String.valueOf(support.getTransferable().getTransferData(DataFlavor.stringFlavor));
                    replaceSelection(text.replace("\r\n", "\n").replace('\r', '\n'));
                    return true;
                }
            } catch (UnsupportedFlavorException | IOException | RuntimeException e) {
                Toolkit.getDefaultToolkit().beep();
            } finally {
                endGroup();
            }
            return false;
        }
    }
}
