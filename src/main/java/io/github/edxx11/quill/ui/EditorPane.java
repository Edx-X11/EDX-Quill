package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.io.QuillJson;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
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
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                if (!silent) onEdit.run();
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
                if (e.getKeyChar() == ' ') javax.swing.SwingUtilities.invokeLater(EditorPane.this::markdownShortcut);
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
        String url = linkAt(e.getPoint());
        if (url == null) return null;
        String key = modKey();
        return "<html>" + url.replace("&", "&amp;").replace("<", "&lt;") + "<br><span style='color:#b9a0a7'>" + key + "+click to open</span></html>";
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
            doc.load(d);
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
        ((QuillEditorKit) getEditorKit()).refreshInputAttributes(this);
        onUndoChange.run();
    }

    public void redo() {
        endTyping();
        try {
            if (undo.canRedo()) undo.redo();
        } catch (CannotRedoException ignored) {
            Toolkit.getDefaultToolkit().beep();
        }
        ((QuillEditorKit) getEditorKit()).refreshInputAttributes(this);
        onUndoChange.run();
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
        });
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

    /** Inserts a table or page break as its own paragraph at the caret. */
    public void insertBlock(Component block) {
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

    /** Inserts document content (from paste or a template) at the caret, keeping its formatting. */
    public void insertBlocks(List<Block> blocks) {
        if (blocks.isEmpty()) return;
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
                    if (blocks.size() > 1) doc.setParagraph(paraStart, 0, p.style(), p.align(), p.level());
                    firstPara = false;
                } else {
                    setCaretPosition(pos);
                    insertBlock(b instanceof Block.Table t
                            ? new Blocks.Table(t, doc.paper(), doc.zoom(), doc.contentWidth(), () -> onEdit.run())
                            : new Blocks.PageBreak(doc.paper(), doc.zoom(), doc.contentWidth()));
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

    // ------------------------------------------------------------------------------------ clipboard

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
            if (i == blocks.size() - 1 && t.endsWith("\n")) t = t.substring(0, t.length() - 1);
            sb.append(t);
        }
        return sb.toString();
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
            return new Transferable() {
                @Override
                public DataFlavor[] getTransferDataFlavors() {
                    return new DataFlavor[]{QUILL_FLAVOR, DataFlavor.stringFlavor};
                }

                @Override
                public boolean isDataFlavorSupported(DataFlavor f) {
                    return f.equals(QUILL_FLAVOR) || f.equals(DataFlavor.stringFlavor);
                }

                @Override
                public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
                    if (f.equals(QUILL_FLAVOR)) return json;
                    if (f.equals(DataFlavor.stringFlavor)) return text;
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
                    || support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean importData(TransferSupport support) {
            if (support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                try {
                    onFilesDropped.accept((List<java.io.File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor));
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
