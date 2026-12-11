package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.Element;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import java.awt.Component;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The editor's document: Swing's styled text, plus the conversions to and from a {@link Doc}. Paragraphs carry
 * their {@link Style} under {@link Look#STYLE}; tables and page breaks are components in a paragraph of their own.
 */
public final class QuillDocument extends DefaultStyledDocument {

    private Theme.Paper paper;
    private float zoom;
    private int contentWidth;
    private Runnable onBlockChange = () -> {
    };
    /** List numbering, worked out on demand and forgotten whenever the text changes. */
    private final Map<Element, Integer> listNumbers = new IdentityHashMap<>();

    public QuillDocument(Theme.Paper paper, float zoom, int contentWidth) {
        this.paper = paper;
        this.zoom = zoom;
        this.contentWidth = contentWidth;
        addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                listNumbers.clear();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                listNumbers.clear();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                listNumbers.clear();
            }
        });
    }

    public void onBlockChange(Runnable r) {
        onBlockChange = r;
    }

    public Theme.Paper paper() {
        return paper;
    }

    public float zoom() {
        return zoom;
    }

    public int contentWidth() {
        return contentWidth;
    }

    // ---------------------------------------------------------------------------------------- loading

    /** Replaces everything with {@code doc}. Builds the whole structure in one pass, so big files load fast. */
    public void load(Doc doc) {
        List<ElementSpec> specs = new ArrayList<>();
        // create() takes the first spec as the root (section) element itself
        specs.add(new ElementSpec(new SimpleAttributeSet(), ElementSpec.StartTagType));
        for (Block b : doc.body()) {
            switch (b) {
                case Block.Para p -> paragraphSpecs(specs, p);
                case Block.Table t -> componentSpecs(specs, new Blocks.Table(t, paper, zoom, contentWidth, onBlockChange));
                case Block.PageBreak pb -> componentSpecs(specs, new Blocks.PageBreak(paper, zoom, contentWidth));
            }
        }
        try {
            create(specs.toArray(new ElementSpec[0]));
            // create() leaves an empty paragraph at the end, where typing after the last block goes: body text
            Element root = getDefaultRootElement();
            Element last = root.getElement(root.getElementCount() - 1);
            setParagraphAttributes(last.getStartOffset(), 0, Look.paragraph(Style.NORMAL, Align.LEFT, 0, paper, zoom), true);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Couldn't lay out the document: " + e.getMessage(), e);
        }
        listNumbers.clear();
    }

    private void paragraphSpecs(List<ElementSpec> specs, Block.Para p) {
        MutableAttributeSet pa = Look.paragraph(p.style(), p.align(), p.level(), paper, zoom);
        specs.add(new ElementSpec(pa, ElementSpec.StartTagType));
        for (Run r : p.runs()) {
            String text = r.text().replace("\n", " ").replace("\r", "");
            if (text.isEmpty()) continue;
            specs.add(new ElementSpec(runAttributes(r), ElementSpec.ContentType, text.toCharArray(), 0, text.length()));
        }
        specs.add(new ElementSpec(new SimpleAttributeSet(), ElementSpec.ContentType, new char[]{'\n'}, 0, 1));
        specs.add(new ElementSpec(pa, ElementSpec.EndTagType));
    }

    private void componentSpecs(List<ElementSpec> specs, Component c) {
        MutableAttributeSet pa = Look.paragraph(Style.NORMAL, Align.LEFT, 0, paper, zoom);
        StyleConstants.setSpaceAbove(pa, 0);
        StyleConstants.setSpaceBelow(pa, 0);
        specs.add(new ElementSpec(pa, ElementSpec.StartTagType));
        SimpleAttributeSet ca = new SimpleAttributeSet();
        StyleConstants.setComponent(ca, c);
        specs.add(new ElementSpec(ca, ElementSpec.ContentType, new char[]{' '}, 0, 1));
        specs.add(new ElementSpec(new SimpleAttributeSet(), ElementSpec.ContentType, new char[]{'\n'}, 0, 1));
        specs.add(new ElementSpec(pa, ElementSpec.EndTagType));
    }

    public MutableAttributeSet runAttributes(Run r) {
        SimpleAttributeSet a = new SimpleAttributeSet();
        if (r.has(Mark.BOLD)) StyleConstants.setBold(a, true);
        if (r.has(Mark.ITALIC)) StyleConstants.setItalic(a, true);
        if (r.has(Mark.UNDERLINE)) StyleConstants.setUnderline(a, true);
        if (r.has(Mark.STRIKE)) StyleConstants.setStrikeThrough(a, true);
        if (r.has(Mark.CODE)) Look.code(a, true);
        if (r.link() != null) Look.link(a, r.link(), paper);
        if (r.font() != null) Look.font(a, r.font());
        if (r.size() > 0) Look.size(a, r.size(), zoom);
        return a;
    }

    // --------------------------------------------------------------------------------------- reading

    /** The component in a paragraph, if it's a table or page break paragraph. */
    public static Component blockOf(Element para) {
        if (para.getElementCount() == 0) return null;
        Element first = para.getElement(0);
        Object c = first.getAttributes().getAttribute(StyleConstants.ComponentAttribute);
        return c instanceof Component comp ? comp : null;
    }

    public static boolean isBlock(Element para) {
        return blockOf(para) != null;
    }

    /** The whole document as a {@link Doc}. */
    public Doc toDoc(Doc.Meta meta) {
        List<Block> body = new ArrayList<>(blocks(0, getLength()));
        // Swing always ends with an empty paragraph; it isn't part of the document
        if (body.size() > 1 && body.getLast() instanceof Block.Para p && p.runs().isEmpty()) body.removeLast();
        return new Doc(meta, body);
    }

    /** The blocks covering text from {@code start} to {@code end} (partial paragraphs are cut to fit). */
    public List<Block> blocks(int start, int end) {
        List<Block> out = new ArrayList<>();
        Element root = getDefaultRootElement();
        int first = root.getElementIndex(start);
        int last = root.getElementIndex(Math.max(start, end - 1));
        for (int i = first; i <= last; i++) {
            Element para = root.getElement(i);
            Component c = blockOf(para);
            if (c instanceof Blocks.Table t) {
                out.add(t.toBlock());
                continue;
            }
            if (c instanceof Blocks.PageBreak) {
                out.add(new Block.PageBreak());
                continue;
            }
            out.add(paragraph(para, Math.max(start, para.getStartOffset()), Math.min(end, para.getEndOffset())));
        }
        return out;
    }

    private Block.Para paragraph(Element para, int from, int to) {
        AttributeSet pa = para.getAttributes();
        List<Run> runs = new ArrayList<>();
        for (int j = 0; j < para.getElementCount(); j++) {
            Element leaf = para.getElement(j);
            int s = Math.max(from, leaf.getStartOffset());
            int e = Math.min(to, leaf.getEndOffset());
            if (e <= s) continue;
            String text;
            try {
                text = getText(s, e - s);
            } catch (BadLocationException ex) {
                continue;
            }
            text = text.replace("\n", "");
            if (text.isEmpty()) continue;
            runs.add(runOf(leaf.getAttributes(), text));
        }
        return new Block.Para(Look.styleOf(pa), Look.alignOf(pa), Look.levelOf(pa), runs);
    }

    static Run runOf(AttributeSet a, String text) {
        EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        Object link = a.isDefined(Look.LINK) ? a.getAttribute(Look.LINK) : null;
        if (Look.local(a, StyleConstants.Bold)) marks.add(Mark.BOLD);
        if (Look.local(a, StyleConstants.Italic)) marks.add(Mark.ITALIC);
        if (link == null && Look.local(a, StyleConstants.Underline)) marks.add(Mark.UNDERLINE);
        if (Look.local(a, StyleConstants.StrikeThrough)) marks.add(Mark.STRIKE);
        if (Look.local(a, Look.CODE)) marks.add(Mark.CODE);
        return new Run(text, marks, link instanceof String s ? s : null, Look.fontOf(a), Look.pointsOf(a));
    }

    // ------------------------------------------------------------------------- keeping blocks whole

    /**
     * Text never goes inside a table's or page break's paragraph (it would be lost on saving): typed or pasted
     * text that lands there goes into the paragraph before the block, or a new one after it.
     */
    @Override
    public void insertString(int offs, String str, AttributeSet a) throws BadLocationException {
        if (str == null || str.isEmpty() || (a != null && a.getAttribute(StyleConstants.ComponentAttribute) != null)) {
            super.insertString(offs, str, a);
            return;
        }
        Element para = getParagraphElement(offs);
        if (!isBlock(para)) {
            super.insertString(offs, str, a);
            return;
        }
        if (offs > para.getStartOffset()) {
            // after the block: a new paragraph straight after it
            int at = para.getEndOffset() - 1;
            super.insertString(at, "\n" + str, a);
            setParagraph(at + 1, 0, Style.NORMAL, Align.LEFT, 0);
            return;
        }
        Element root = getDefaultRootElement();
        int index = root.getElementIndex(offs);
        Element before = index > 0 ? root.getElement(index - 1) : null;
        if (before != null && !isBlock(before)) {
            // before the block: the end of the paragraph above
            super.insertString(before.getEndOffset() - 1, str, a);
        } else {
            super.insertString(offs, str + "\n", a);
            setParagraph(offs, 0, Style.NORMAL, Align.LEFT, 0);
        }
    }

    /** Removing a block's line ending would pull the next paragraph into it: put the break back. */
    @Override
    public void remove(int offs, int len) throws BadLocationException {
        super.remove(offs, len);
        Element para = getParagraphElement(Math.min(offs, getLength()));
        if (isBlock(para) && para.getEndOffset() - para.getStartOffset() > 2) {
            int at = para.getStartOffset() + 1;
            super.insertString(at, "\n", null);
            setParagraph(at + 1, 0, Style.NORMAL, Align.LEFT, 0);
        }
    }

    // ----------------------------------------------------------------------------------- appearance

    /** Switches paper, zoom or page width, re-styling every paragraph and block. Not an edit: no undo, no "changed". */
    public void restyle(Theme.Paper paper, float zoom, int contentWidth) {
        this.paper = paper;
        this.zoom = zoom;
        this.contentWidth = contentWidth;
        writeLock();
        try {
            Element root = getDefaultRootElement();
            for (int i = 0; i < root.getElementCount(); i++) {
                Element para = root.getElement(i);
                MutableAttributeSet look = Look.refresh(para, paper, zoom);
                Component c = blockOf(para);
                if (c instanceof Blocks.Restyle r) {
                    r.restyle(paper, zoom, contentWidth);
                    StyleConstants.setSpaceAbove(look, 0);
                    StyleConstants.setSpaceBelow(look, 0);
                }
                ((MutableAttributeSet) para.getAttributes()).addAttributes(look);
                for (int j = 0; j < para.getElementCount(); j++) {
                    Element leaf = para.getElement(j);
                    AttributeSet la = leaf.getAttributes();
                    if (la.isDefined(Look.LINK)) {
                        ((MutableAttributeSet) la).addAttribute(StyleConstants.Foreground, paper.link);
                    }
                    float pt = Look.pointsOf(la);
                    if (pt > 0) Look.size((MutableAttributeSet) la, pt, zoom);
                }
            }
        } finally {
            writeUnlock();
        }
        // tell the views everything changed, without recording an edit
        fireChangedUpdate(new DefaultDocumentEvent(0, getLength(), DocumentEvent.EventType.CHANGE));
        listNumbers.clear();
    }

    // ----------------------------------------------------------------------------------------- lists

    /** The number shown before a numbered-list paragraph: 1, 2, 3... restarting after anything that isn't a list. */
    public int listNumber(Element para) {
        Integer cached = listNumbers.get(para);
        if (cached != null) return cached;
        Element root = getDefaultRootElement();
        int index = root.getElementIndex(para.getStartOffset());
        int level = Look.levelOf(para.getAttributes());
        int n = 1;
        for (int i = index - 1; i >= 0; i--) {
            Element p = root.getElement(i);
            Style s = Look.styleOf(p.getAttributes());
            if (!s.isList() || isBlock(p)) break;
            int l = Look.levelOf(p.getAttributes());
            if (l < level) break;
            if (l == level) {
                if (s != Style.NUMBERED) break;
                n = listNumber(p) + 1;
                break;
            }
        }
        listNumbers.put(para, n);
        return n;
    }

    /** Re-applies a paragraph's look after its style, alignment or level changed. */
    public void setParagraph(int start, int length, Style style, Align align, Integer level) {
        Element root = getDefaultRootElement();
        int first = root.getElementIndex(start);
        int last = root.getElementIndex(start + Math.max(0, length - 1));
        for (int i = first; i <= last; i++) {
            Element para = root.getElement(i);
            if (isBlock(para)) continue;
            AttributeSet a = para.getAttributes();
            Style s = style == null ? Look.styleOf(a) : style;
            Align al = align == null ? Look.alignOf(a) : align;
            int lv = level == null ? Look.levelOf(a) : level;
            setParagraphAttributes(para.getStartOffset(), 0, Look.paragraph(s, al, lv, paper, zoom), false);
        }
    }
}
