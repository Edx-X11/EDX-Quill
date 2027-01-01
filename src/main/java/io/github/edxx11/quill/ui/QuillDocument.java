package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Inline;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.ParaFormat;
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
    /** Footnote numbers by their icon, worked out the same way. */
    private Map<Object, Integer> noteNumbers;
    /** True for the text of a table cell: no space after paragraphs, and no empty paragraph at the end. */
    private boolean cell;
    /** Set when the look changed since loading: undo then has to put the look right again. */
    private boolean restyled;

    public QuillDocument(Theme.Paper paper, float zoom, int contentWidth) {
        this.paper = paper;
        this.zoom = zoom;
        this.contentWidth = contentWidth;
        addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                forget();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                forget();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                forget();
            }
        });
    }

    private void forget() {
        listNumbers.clear();
        noteNumbers = null;
        columnMarks = null;
    }

    // ---------------------------------------------------------------------------------------- columns

    /** Where the number of columns changes: {offset, Block.Columns}, in order. Worked out when it's asked for. */
    private List<Map.Entry<Integer, Block.Columns>> columnMarks;
    private List<Block.Columns> columnsBefore = List.of();

    private List<Map.Entry<Integer, Block.Columns>> columnMarks() {
        if (columnMarks == null) {
            List<Map.Entry<Integer, Block.Columns>> l = new ArrayList<>();
            Element root = getDefaultRootElement();
            for (int i = 0; i < root.getElementCount(); i++) if (blockOf(root.getElement(i)) instanceof Blocks.Columns c) l.add(Map.entry(root.getElement(i).getStartOffset(), c.columns()));
            columnMarks = l;
        }
        return columnMarks;
    }

    /** The columns the text at {@code offset} is in. */
    public Block.Columns columnsAt(int offset) {
        Block.Columns now = Block.Columns.ONE;
        for (var m : columnMarks()) {
            if (m.getKey() >= offset) break;
            now = m.getValue();
        }
        return now;
    }

    /** How wide the text at {@code offset} is, in pixels: the page's width inside its margins, or a column's. */
    public int widthAt(int offset) {
        Block.Columns c = columnsAt(offset);
        return c.count() == 1 ? contentWidth : (int) Math.floor(c.width(contentWidth, Math.round(Look.px(c.gap(), zoom))));
    }

    /** Whether the columns changed since this was last asked, so that the text needs setting again. */
    boolean columnsChanged() {
        List<Block.Columns> now = columnMarks().stream().map(Map.Entry::getValue).toList();
        boolean yes = !now.equals(columnsBefore);
        columnsBefore = now;
        return yes;
    }

    boolean hasColumns() {
        return !columnMarks().isEmpty();
    }

    /** Makes this the text of a table cell. */
    QuillDocument asCell() {
        cell = true;
        return this;
    }

    boolean isCell() {
        return cell;
    }

    boolean restyled() {
        return restyled;
    }

    /** Sets paper, zoom and width for what's loaded next, without touching what's here. */
    void prepare(Theme.Paper paper, float zoom, int contentWidth) {
        this.paper = paper;
        this.zoom = zoom;
        this.contentWidth = contentWidth;
    }

    /** A paragraph's attributes, as this document shows them. */
    private MutableAttributeSet look(Style s, Align al, int level, ParaFormat f) {
        MutableAttributeSet a = Look.paragraph(s, al, level, f, paper, zoom);
        if (cell && f.after() < 0) StyleConstants.setSpaceBelow(a, 0f);
        return a;
    }

    // the views hear about a change before the listeners do, and ask about columns straight away

    @Override
    protected void fireInsertUpdate(DocumentEvent e) {
        columnMarks = null;
        super.fireInsertUpdate(e);
    }

    @Override
    protected void fireRemoveUpdate(DocumentEvent e) {
        columnMarks = null;
        super.fireRemoveUpdate(e);
    }

    @Override
    protected void fireChangedUpdate(DocumentEvent e) {
        columnMarks = null;
        super.fireChangedUpdate(e);
    }

    /** Whether there's a table, a picture or the like in a piece of the text. */
    boolean holdsObjects(int from, int length) {
        for (int at = from; at < from + length && at < getLength(); ) {
            Element leaf = getCharacterElement(at);
            AttributeSet a = leaf.getAttributes();
            if (a.isDefined(StyleConstants.IconAttribute) || a.isDefined(StyleConstants.ComponentAttribute)) return true;
            at = Math.max(at + 1, leaf.getEndOffset());
        }
        return false;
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
                default -> componentSpecs(specs, component(b));
            }
        }
        try {
            create(specs.toArray(new ElementSpec[0]));
            // create() leaves an empty paragraph at the end, where typing after the last block goes: body text
            Element root = getDefaultRootElement();
            Element last = root.getElement(root.getElementCount() - 1);
            setParagraphAttributes(last.getStartOffset(), 0, look(Style.NORMAL, Align.LEFT, 0, ParaFormat.DEFAULT), true);
            if (cell && getLength() > 0) {
                Element end = root.getElement(root.getElementCount() - 2);
                AttributeSet keep = end.getAttributes().copyAttributes();
                super.remove(getLength() - 1, 1);
                setParagraphAttributes(getLength(), 0, keep, true);
            }
        } catch (BadLocationException e) {
            throw new IllegalStateException(e);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Couldn't lay out the document: " + e.getMessage(), e);
        }
        restyled = false;
        forget();
        refreshContents();
    }

    /** Which page a place in the text is on; set by whoever lays out the pages. */
    private java.util.function.IntUnaryOperator pageFinder = offset -> 1;

    void pageFinder(java.util.function.IntUnaryOperator f) {
        pageFinder = f;
    }

    int pageOf(int offset) {
        return pageFinder.applyAsInt(offset);
    }

    /** Brings every table of contents up to date with the headings and page numbers. */
    void refreshContents() {
        Element root = getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) if (blockOf(root.getElement(i)) instanceof Blocks.Contents c) c.refresh();
    }

    /** The Swing component for a block that isn't a paragraph. */
    Component component(Block b) {
        return switch (b) {
            case Block.Table t -> new Blocks.Table(t, paper, zoom, contentWidth, () -> onBlockChange.run());
            case Block.PageBreak pb -> new Blocks.PageBreak(paper, zoom, contentWidth);
            case Block.ColumnBreak cb -> new Blocks.ColumnBreak(paper, zoom, contentWidth);
            case Block.Columns c -> new Blocks.Columns(c, paper, zoom, contentWidth);
            case Block.Rule r -> new Blocks.Rule(paper, zoom, contentWidth);
            case Block.Contents c -> new Blocks.Contents(this, paper, zoom, contentWidth);
            case Block.Para p -> throw new IllegalArgumentException("a paragraph is text");
        };
    }

    private void paragraphSpecs(List<ElementSpec> specs, Block.Para p) {
        MutableAttributeSet pa = look(p.style(), p.align(), p.level(), p.format());
        if (p.end() != null) pa.addAttribute(Look.END, p.end());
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
        MutableAttributeSet pa = look(Style.NORMAL, Align.LEFT, 0, ParaFormat.DEFAULT);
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
        if (r.has(Mark.SUPERSCRIPT)) Look.script(a, Mark.SUPERSCRIPT);
        if (r.has(Mark.SUBSCRIPT)) Look.script(a, Mark.SUBSCRIPT);
        if (r.color() != null) Look.color(a, r.color(), paper);
        if (r.highlight() != null) Look.highlight(a, r.highlight(), paper);
        if (r.comment() != null) a.addAttribute(Look.COMMENT, r.comment());
        if (r.change() != null) a.addAttribute(Look.CHANGE, r.change());
        if (r.inline() != null) StyleConstants.setIcon(a, Inlines.icon(r.inline(), this));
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
        if (!cell && body.size() > 1 && body.getLast() instanceof Block.Para p && p.runs().isEmpty()) body.removeLast();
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
            if (c instanceof Blocks.ColumnBreak) {
                out.add(new Block.ColumnBreak());
                continue;
            }
            if (c instanceof Blocks.Columns m) {
                out.add(m.columns());
                continue;
            }
            if (c instanceof Blocks.Rule) {
                out.add(new Block.Rule());
                continue;
            }
            if (c instanceof Blocks.Contents) {
                out.add(new Block.Contents());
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
            Inline in = Inlines.of(leaf.getAttributes());
            if (in != null) {
                // neighbouring copies of one picture can share a leaf: one run for each
                for (int k = 0; k < text.length(); k++) runs.add(runOf(leaf.getAttributes(), Run.OBJECT));
                continue;
            }
            runs.add(runOf(leaf.getAttributes(), text));
        }
        return new Block.Para(Look.styleOf(pa), Look.alignOf(pa), Look.levelOf(pa), runs, Look.formatOf(pa), to >= para.getEndOffset() ? Look.endOf(pa) : null);
    }

    static Run runOf(AttributeSet a, String text) {
        EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        Object link = a.isDefined(Look.LINK) ? a.getAttribute(Look.LINK) : null;
        if (Look.local(a, StyleConstants.Bold)) marks.add(Mark.BOLD);
        if (Look.local(a, StyleConstants.Italic)) marks.add(Mark.ITALIC);
        if (link == null && Look.local(a, StyleConstants.Underline)) marks.add(Mark.UNDERLINE);
        if (Look.local(a, StyleConstants.StrikeThrough)) marks.add(Mark.STRIKE);
        if (Look.local(a, Look.CODE)) marks.add(Mark.CODE);
        if (Look.local(a, StyleConstants.Superscript)) marks.add(Mark.SUPERSCRIPT);
        if (Look.local(a, StyleConstants.Subscript)) marks.add(Mark.SUBSCRIPT);
        return new Run(text, marks, link instanceof String s ? s : null, Look.fontOf(a), Look.pointsOf(a),
                Look.colorOf(a), Look.highlightOf(a), Inlines.of(a), Look.commentOf(a), Look.changeOf(a));
    }

    // ------------------------------------------------------------------------- keeping blocks whole

    /**
     * Text never goes inside a table's or page break's paragraph (it would be lost on saving): typed or pasted
     * text that lands there goes into the paragraph before the block, or a new one after it.
     */
    @Override
    public void insertString(int offs, String str, AttributeSet a) throws BadLocationException {
        boolean block = a != null && a.getAttribute(StyleConstants.ComponentAttribute) != null;
        if (!block && str != null && !str.isEmpty() && by != null) {
            SimpleAttributeSet mine = a == null ? new SimpleAttributeSet() : new SimpleAttributeSet(a);
            mine.addAttribute(Look.CHANGE, now(true));
            a = mine;
        }
        int before = getLength();
        place(offs, str, a);
        if (block || str == null || str.indexOf('\n') < 0) return;
        // a paragraph cut in two: both halves took its end's tracked change, which belongs to the second only
        int to = offs + getLength() - before;
        Change made = by == null ? null : now(true);
        Element root = getDefaultRootElement();
        for (int i = root.getElementIndex(offs); i < root.getElementCount() && root.getElement(i).getEndOffset() <= to; i++) end(root.getElement(i), made);
    }

    private void place(int offs, String str, AttributeSet a) throws BadLocationException {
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
        if (by == null) {
            // the paragraph that's left ends where the last of them did
            Change end = Look.endOf(getParagraphElement(offs + len).getAttributes());
            boolean joins = getParagraphElement(offs) != getParagraphElement(offs + len);
            take(offs, len);
            if (joins) end(getParagraphElement(Math.min(offs, getLength())), end);
            return;
        }
        int before = getLength();
        strike(offs, offs + len);
        if (moved != null && !replacing) moved.at(offs, len - (before - getLength()), 0);
    }

    // ------------------------------------------------------------------------------- tracked changes

    /** Whose changes are being tracked, or null while they aren't. */
    private String by;
    private boolean replacing;
    private Moved moved;

    /** Told where a tracked deletion left {@code kept} characters standing, with {@code added} new ones after them. */
    interface Moved {
        void at(int from, int kept, int added);
    }

    void track(String who, Moved m) {
        by = who;
        moved = m;
    }

    String tracker() {
        return by;
    }

    /** Does something to the text itself, whether or not changes are being tracked. */
    void untracked(Runnable r) {
        String was = by;
        by = null;
        try {
            r.run();
        } finally {
            by = was;
        }
    }

    private Change now(boolean added) {
        return new Change(added, by, java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString());
    }

    private void end(Element para, Change c) {
        if (java.util.Objects.equals(Look.endOf(para.getAttributes()), c)) return;
        SimpleAttributeSet a = new SimpleAttributeSet(para.getAttributes());
        if (c == null) a.removeAttribute(Look.END);
        else a.addAttribute(Look.END, c);
        setParagraphAttributes(para.getStartOffset(), 0, a, true);
    }

    /**
     * Typing over a selection while changes are tracked: what was there stays, marked, and the new words come after it.
     */
    @Override
    public void replace(int offs, int len, String text, AttributeSet a) throws BadLocationException {
        if (by == null || len == 0) {
            super.replace(offs, len, text, a);
            return;
        }
        int before = getLength();
        replacing = true;
        try {
            strike(offs, offs + len);
        } finally {
            replacing = false;
        }
        int kept = len - (before - getLength());
        before = getLength();
        if (text != null && !text.isEmpty()) insertString(offs + kept, text, a);
        if (moved != null) moved.at(offs, kept, getLength() - before);
    }

    /** Marks text as taken out. Tracked additions really go: taking one out is the same as rejecting it. */
    private void strike(int from, int to) throws BadLocationException {
        Element root = getDefaultRootElement();
        for (int i = root.getElementIndex(Math.max(from, to - 1)); i >= 0; i--) {
            Element para = root.getElement(i);
            int start = Math.max(from, para.getStartOffset());
            int end = Math.min(to, para.getEndOffset());
            if (end <= from) break;
            if (isBlock(para)) {   // tables and page breaks aren't tracked
                take(start, Math.min(end, getLength()) - start);
                continue;
            }
            if (end == para.getEndOffset() && end <= getLength()) {
                end--;
                Change was = Look.endOf(para.getAttributes());
                Element next = root.getElement(i + 1);
                if (was != null && was.added() && next != null && !isBlock(next)) join(para, next);
                else if (was == null && next != null && !isBlock(next)) end(para, now(false));
            }
            leaves(start, end, c -> c != null && !c.added() ? KEEP : c != null ? GO : now(false));
        }
    }

    private static final Change KEEP = new Change(true, "keep", "");
    private static final Change GO = new Change(true, "go", "");

    /** Takes a paragraph's end out, so the next one joins it. */
    private void join(Element para, Element next) throws BadLocationException {
        Change end = Look.endOf(next.getAttributes());
        boolean empty = para.getEndOffset() - para.getStartOffset() == 1;
        AttributeSet look = new SimpleAttributeSet(next.getAttributes());
        int at = para.getStartOffset();
        take(para.getEndOffset() - 1, 1);
        Element left = getParagraphElement(at);
        if (empty) setParagraphAttributes(at, 0, look, true);   // the words that are left say what it looks like
        else end(left, end);
    }

    /** Gives each stretch of characters the change {@code to} says: null for none, GO to take it out. */
    private void leaves(int from, int to, java.util.function.UnaryOperator<Change> how) throws BadLocationException {
        for (int pos = to; pos > from; ) {
            Element leaf = getCharacterElement(pos - 1);
            int s = Math.max(from, leaf.getStartOffset());
            Change was = Look.changeOf(leaf.getAttributes());
            Change now = how.apply(was);
            if (now == GO) take(s, pos - s);
            else if (now != KEEP && !java.util.Objects.equals(now, was)) {
                SimpleAttributeSet a = new SimpleAttributeSet(leaf.getAttributes().copyAttributes());
                a.removeAttribute(AttributeSet.ResolveAttribute);
                if (now == null) a.removeAttribute(Look.CHANGE);
                else a.addAttribute(Look.CHANGE, now);
                setCharacterAttributes(s, pos - s, a, true);
            }
            pos = s;
        }
    }

    /** Decides the tracked changes between two places: accepts or rejects them. */
    void settle(int from, int to, boolean accept) throws BadLocationException {
        Element root = getDefaultRootElement();
        for (int i = root.getElementIndex(Math.max(from, to - 1)); i >= 0; i--) {
            Element para = root.getElement(i);
            int start = Math.max(from, para.getStartOffset());
            int end = Math.min(to, para.getEndOffset());
            if (end <= from) break;
            if (blockOf(para) instanceof Blocks.Table t) t.settle(accept);
            if (isBlock(para)) continue;
            if (end == para.getEndOffset()) {
                end--;
                Change was = Look.endOf(para.getAttributes());
                Element next = root.getElement(i + 1);
                if (was != null && was.goes(accept) && next != null && !isBlock(next)) join(para, next);
                else end(para, null);
            }
            leaves(start, end, c -> c == null ? KEEP : c.goes(accept) ? GO : null);
        }
    }

    /** The text, with anything that was taken out (and is only still there to be decided on) blanked. */
    String standing() throws BadLocationException {
        StringBuilder sb = new StringBuilder(getText(0, getLength()));
        for (Found f : changes()) {
            if (f.table() != null || f.change().added()) continue;
            for (int i = f.from(); i < Math.min(f.to(), sb.length()); i++) if (sb.charAt(i) != '\n') sb.setCharAt(i, '\uFFFC');
        }
        return sb.toString();
    }

    /** A tracked change: where it is, or the cell it's in. */
    record Found(int from, int to, Change change, Blocks.Table table, int row, int col) {
    }

    /** Every tracked change in order. Neighbouring ones of the same kind by the same person are one. */
    List<Found> changes() {
        List<Found> out = new ArrayList<>();
        Element root = getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            Element para = root.getElement(i);
            if (blockOf(para) instanceof Blocks.Table t) t.changes(para.getStartOffset(), out);
            if (isBlock(para)) continue;
            for (int j = 0; j < para.getElementCount(); j++) {
                Element leaf = para.getElement(j);
                int end = Math.min(leaf.getEndOffset(), para.getEndOffset() - 1);
                if (end > leaf.getStartOffset()) found(out, leaf.getStartOffset(), end, Look.changeOf(leaf.getAttributes()));
            }
            found(out, para.getEndOffset() - 1, para.getEndOffset(), Look.endOf(para.getAttributes()));
        }
        return out;
    }

    private static void found(List<Found> out, int from, int to, Change c) {
        if (c == null) return;
        Found last = out.isEmpty() ? null : out.getLast();
        if (last != null && last.table() == null && last.to() == from && last.change().like(c)) out.set(out.size() - 1, new Found(last.from(), to, last.change(), null, 0, 0));
        else out.add(new Found(from, to, c, null, 0, 0));
    }

    private void take(int offs, int len) throws BadLocationException {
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
        restyled = true;
        columnMarks = null;
        writeLock();
        try {
            Element root = getDefaultRootElement();
            for (int i = 0; i < root.getElementCount(); i++) {
                Element para = root.getElement(i);
                AttributeSet was = para.getAttributes();
                MutableAttributeSet look = look(Look.styleOf(was), Look.alignOf(was), Look.levelOf(was), Look.formatOf(was));
                Component c = blockOf(para);
                if (c instanceof Blocks.Restyle r) {
                    r.restyle(paper, zoom, r instanceof Blocks.Marker ? contentWidth : widthAt(para.getStartOffset()));
                    StyleConstants.setSpaceAbove(look, 0);
                    StyleConstants.setSpaceBelow(look, 0);
                }
                ((MutableAttributeSet) para.getAttributes()).addAttributes(look);
                for (int j = 0; j < para.getElementCount(); j++) {
                    Element leaf = para.getElement(j);
                    AttributeSet la = leaf.getAttributes();
                    if (la.isDefined(StyleConstants.IconAttribute) && StyleConstants.getIcon(la) instanceof Inlines.Item item) item.room(widthAt(leaf.getStartOffset()));
                    if (la.isDefined(Look.LINK) || la.isDefined(Look.COLOR)) Look.color((MutableAttributeSet) la, Look.colorOf(la), paper);
                    if (la.isDefined(Look.HIGHLIGHT)) Look.highlight((MutableAttributeSet) la, Look.highlightOf(la), paper);
                    float pt = Look.pointsOf(la);
                    if (pt > 0) Look.size((MutableAttributeSet) la, pt, zoom);
                }
            }
        } finally {
            writeUnlock();
        }
        // tell the views everything changed, without recording an edit
        fireChangedUpdate(new DefaultDocumentEvent(0, getLength(), DocumentEvent.EventType.CHANGE));
        forget();
    }

    // ------------------------------------------------------------------------------------- footnotes

    /** The number a footnote shows: its place among the document's footnotes. */
    int noteNumber(Object icon) {
        if (noteNumbers == null) {
            Map<Object, Integer> m = new IdentityHashMap<>();
            for (Object i : icons()) if (i instanceof Inlines.NoteIcon) m.putIfAbsent(i, m.size() + 1);
            noteNumbers = m;
        }
        return noteNumbers.getOrDefault(icon, 1);
    }

    /** Every picture and footnote icon in the text, in order (those inside tables aren't included). */
    List<Object> icons() {
        List<Object> out = new ArrayList<>();
        Element root = getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            Element para = root.getElement(i);
            for (int j = 0; j < para.getElementCount(); j++) {
                AttributeSet a = para.getElement(j).getAttributes();
                if (a.isDefined(StyleConstants.IconAttribute)) out.add(StyleConstants.getIcon(a));
            }
        }
        return out;
    }

    /** The headings below the title, in order: what a table of contents lists. */
    List<Element> headings() {
        List<Element> out = new ArrayList<>();
        Element root = getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            Element p = root.getElement(i);
            if (Look.styleOf(p.getAttributes()).outlineLevel() > 0 && !textOf(p).isBlank()) out.add(p);
        }
        return out;
    }

    String textOf(Element para) {
        try {
            int from = para.getStartOffset();
            StringBuilder text = new StringBuilder(getText(from, para.getEndOffset() - from));
            for (int i = text.length() - 1; i >= 0; i--) {
                if (text.charAt(i) != Run.OBJECT.charAt(0)) continue;
                // a heading on two lines is still one heading: the break reads as a space
                boolean line = Inlines.of(getCharacterElement(from + i).getAttributes()) == io.github.edxx11.quill.model.Break.LINE;
                text.replace(i, i + 1, line ? " " : "");
            }
            return text.toString().strip();
        } catch (BadLocationException e) {
            return "";
        }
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
        setParagraph(start, length, style, align, level, f -> f);
    }

    /** The same, also changing the spacing and indents chosen by hand. */
    public void setParagraph(int start, int length, Style style, Align align, Integer level, java.util.function.UnaryOperator<ParaFormat> format) {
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
            setParagraphAttributes(para.getStartOffset(), 0, look(s, al, lv, format.apply(Look.formatOf(a))), false);
        }
    }
}
