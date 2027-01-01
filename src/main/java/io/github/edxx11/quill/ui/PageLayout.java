package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Style;

import javax.swing.JTable;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultCaret;
import javax.swing.text.Element;
import javax.swing.text.Utilities;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * A document laid out on pages, the way it prints: white paper, 100%, the document's page size and margins.
 * Lines and table rows are never cut in half, and page breaks start new pages. Used for printing and PDF export,
 * and works without a screen (the command line's {@code --convert}).
 *
 * <p>Sizes are in pixels at 96 per inch, as on screen at 100%; a point is 4/3 of a pixel.</p>
 */
public final class PageLayout {

    /** A line of text on a page. */
    public record Line(String text, Rectangle2D box) {
    }

    /** A link on a page. */
    public record Link(String url, Rectangle2D box) {
    }

    /** A line of a table of contents: where it is, and the page (from 0) and height it leads to. */
    public record Jump(Rectangle2D box, int page, double y) {
    }

    /** A heading, for the PDF's bookmarks. */
    public record Heading(String text, int level, int page, double y) {
    }

    private final Doc doc;
    private final EditorPane pane;
    private final int pageW;
    private final int pageH;
    private final int margin;
    private final int top;
    private final int bottom;
    private final int contentW;
    private final int contentH;
    /** Each page's {top, bottom} in the laid-out text. */
    private final List<int[]> pages = new ArrayList<>();
    /** Footnotes in order: where each one's number is in the laid-out text, and its lines at the foot of the page. */
    private final List<Foot> feet = new ArrayList<>();

    private record Foot(int number, double y, List<String> lines) {
    }

    private static final java.awt.Font NOTE_FONT = new java.awt.Font(Theme.BODY_FONT, java.awt.Font.PLAIN, 12);
    private static final int NOTE_LINE = 16;
    /** The gap and line between the text and the footnotes. */
    private static final int NOTE_GAP = 14;

    /** Lays out {@code doc} on pages. Safe from any thread: Swing's own work happens on its event thread. */
    public static PageLayout of(Doc doc) {
        if (javax.swing.SwingUtilities.isEventDispatchThread()) return new PageLayout(doc);
        PageLayout[] out = new PageLayout[1];
        RuntimeException[] failed = new RuntimeException[1];
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                try {
                    out[0] = new PageLayout(doc);
                } catch (RuntimeException e) {
                    failed[0] = e;
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        }
        if (failed[0] != null) throw failed[0];
        return out[0];
    }

    /** The page each heading that a table of contents lists is on, from 1. */
    public static List<Integer> headingPages(Doc doc) {
        PageLayout l = of(doc);
        List<Integer> out = new ArrayList<>();
        onSwing(() -> {
            for (Element h : l.pane.quillDocument().headings()) out.add(l.pageOfOffset(h.getStartOffset()));
        });
        return out;
    }

    private int pageOfOffset(int offset) {
        try {
            Rectangle2D r = pane.modelToView2D(offset);
            return r == null ? 1 : pageOf(r.getY()) + 1;
        } catch (BadLocationException e) {
            return 1;
        }
    }

    /** Runs {@code r} on Swing's event thread and waits for it. */
    public static void onSwing(Runnable r) {
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            r.run();
            return;
        }
        try {
            javax.swing.SwingUtilities.invokeAndWait(r);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException re ? re : new IllegalStateException(e.getCause());
        }
    }

    /** Printed pages and PDFs show the text with its tracked changes accepted. */
    private PageLayout(Doc marked) {
        Doc doc = marked.settled(true);
        this.doc = doc;
        Doc.Meta meta = doc.meta();
        pageW = px(meta.widthTwips());
        pageH = px(meta.heightTwips());
        margin = px(meta.marginTwips());
        top = px(meta.top());
        bottom = px(meta.bottom());
        contentW = Math.max(100, pageW - margin - px(meta.right()));
        contentH = Math.max(100, pageH - top - bottom);
        QuillDocument qd = new QuillDocument(Theme.Paper.WHITE, 1f, contentW);
        pane = new EditorPane(qd);
        pane.setCaret(new DefaultCaret() {
            @Override
            public void paint(java.awt.Graphics g) {
                // no caret on paper
            }
        });
        // Swing draws blocks inside the text (tables) only for components it counts as shown: give the pane a
        // lightweight peer of its own, which needs no window (and works without a screen)
        pane.addNotify();
        pane.load(doc);
        qd.restyle(Theme.Paper.WHITE, 1f, contentW);
        pane.setSize(contentW, Short.MAX_VALUE);
        int h = Math.max(1, pane.getPreferredSize().height);
        pane.setSize(contentW, h);
        // Swing places a table (and any block) inside the text only while drawing it: draw everything once,
        // in strips, unseen, so every block has its place before the pages are measured
        java.awt.image.BufferedImage strip = new java.awt.image.BufferedImage(contentW, 1500, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y += 1500) {
            Graphics2D g = strip.createGraphics();
            g.translate(0, -y);
            g.setClip(0, y, contentW, 1500);
            pane.printAll(g);
            g.dispose();
        }
        layoutChildren(pane);
        findNotes();
        qd.pageFinder(this::pageOfOffset);
        int h2 = Math.max(h, pane.getPreferredSize().height);
        if (h2 != h) pane.setSize(contentW, h2);
        paginate(h2);
    }

    private static int px(int twips) {
        return Math.round(twips / 1440f * 96f);
    }

    /** Lays out the tables and other blocks inside the text, which Swing only does by itself on screen. */
    private static void layoutChildren(java.awt.Container c) {
        c.doLayout();
        for (Component k : c.getComponents()) {
            if (k instanceof java.awt.Container kc) layoutChildren(kc);
        }
    }

    public int pageCount() {
        return pages.size();
    }

    /** Page size in pixels (96 per inch). */
    public int pageWidth() {
        return pageW;
    }

    public int pageHeight() {
        return pageH;
    }

    public Doc doc() {
        return doc;
    }

    // ------------------------------------------------------------------------------------------ footnotes

    private void findNotes() {
        QuillDocument qd = pane.quillDocument();
        java.awt.font.FontRenderContext frc = new java.awt.font.FontRenderContext(null, true, true);
        Element root = qd.getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            Element para = root.getElement(i);
            for (int j = 0; j < para.getElementCount(); j++) {
                Element leaf = para.getElement(j);
                if (Inlines.of(leaf.getAttributes()) instanceof io.github.edxx11.quill.model.Note n) {
                    try {
                        Rectangle2D r = pane.modelToView2D(leaf.getStartOffset());
                        int number = qd.noteNumber(javax.swing.text.StyleConstants.getIcon(leaf.getAttributes()));
                        if (r != null) feet.add(new Foot(number, r.getY(), wrap(n.text(), contentW - 20, frc)));
                    } catch (BadLocationException e) {
                        // it was there a moment ago
                    }
                }
            }
        }
    }

    private static List<String> wrap(String text, int width, java.awt.font.FontRenderContext frc) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && NOTE_FONT.getStringBounds(longer, frc).getWidth() > width) {
                out.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                line.setLength(0);
                line.append(longer);
            }
        }
        out.add(line.toString());
        return out;
    }

    /** How much room the footnotes of the text from {@code from} to {@code to} need at the foot of its page. */
    private int notesHeight(int from, int to) {
        int h = 0;
        for (Foot f : feet) if (f.y() >= from - 1 && f.y() < to - 1) h += f.lines().size() * NOTE_LINE;
        // never so much that no text fits
        return h == 0 ? 0 : Math.min(contentH * 3 / 4, h + NOTE_GAP);
    }

    // ------------------------------------------------------------------------------------------ pagination

    private void paginate(int height) {
        TreeSet<Integer> cuts = new TreeSet<>();      // where a page may end: the bottom of each line or table row
        TreeSet<Integer> forced = new TreeSet<>();    // where a page must end: page breaks
        QuillDocument qd = pane.quillDocument();
        Element root = qd.getDefaultRootElement();
        try {
            for (int i = 0; i < root.getElementCount(); i++) {
                Element para = root.getElement(i);
                Object block = QuillDocument.blockOf(para);
                if (block instanceof Blocks.PageBreak) {
                    Rectangle2D r = pane.modelToView2D(para.getStartOffset());
                    if (r != null) forced.add((int) Math.round(r.getY()));
                    continue;
                }
                if (block instanceof Component comp) {
                    // a table: it may be cut between its rows
                    Rectangle b = javax.swing.SwingUtilities.convertRectangle(comp.getParent(), comp.getBounds(), pane);
                    cuts.add(b.y + b.height);
                    if (comp instanceof Blocks.Contents c) for (int y : c.cuts()) cuts.add(b.y + y);
                    JTable t = findTable(comp);
                    if (t != null) {
                        int top = javax.swing.SwingUtilities.convertPoint(t, 0, 0, pane).y;
                        for (int row = 0; row < t.getRowCount(); row++) {
                            Rectangle cell = t.getCellRect(row, 0, true);
                            cuts.add(top + cell.y + cell.height);
                        }
                    }
                    continue;
                }
                int pos = para.getStartOffset();
                int end = Math.min(para.getEndOffset(), qd.getLength());
                while (pos <= end) {
                    int rowEnd = Utilities.getRowEnd(pane, pos);
                    Rectangle2D r = pane.modelToView2D(pos);
                    if (r == null || rowEnd < pos) break;
                    Rectangle2D e = pane.modelToView2D(Math.max(pos, rowEnd));
                    double bottom = Math.max(r.getMaxY(), e == null ? 0 : e.getMaxY());
                    cuts.add((int) Math.ceil(bottom));
                    if (rowEnd >= end) break;
                    pos = rowEnd + 1;
                }
            }
        } catch (BadLocationException | RuntimeException e) {
            // keep what was measured: pages then simply split at the page height
        }
        cuts.add(height);
        int from = 0;
        while (from < height && pages.size() < 100_000) {
            int limit = from + contentH;
            Integer brk = forced.higher(from);
            int to;
            if (brk != null && brk <= limit) {
                to = brk;
            } else {
                Integer c = cuts.floor(limit);
                to = c != null && c > from ? c : limit;   // a single line taller than a page gets cut
            }
            // footnotes take room from the page their numbers are on: end the text higher until both fit
            for (int tries = 0; tries < 400 && !feet.isEmpty(); tries++) {
                int room = contentH - notesHeight(from, to);
                if (to - from <= room) break;
                Integer c = cuts.floor(Math.min(to - 1, from + room));
                if (c == null || c <= from) break;
                to = c;
            }
            pages.add(new int[]{from, Math.min(to, height)});
            // after a page break, the next page starts below the break's own (invisible) line
            if (brk != null && to == brk) {
                Integer after = cuts.higher(brk);
                from = after != null && after - brk < 40 ? after : to;
            } else {
                from = to;
            }
        }
        if (pages.isEmpty()) pages.add(new int[]{0, Math.max(1, height)});
    }

    private static JTable findTable(Component c) {
        if (c instanceof JTable t) return t;
        if (c instanceof java.awt.Container k) {
            for (Component child : k.getComponents()) {
                JTable t = findTable(child);
                if (t != null) return t;
            }
        }
        return null;
    }

    private int pageOf(double y) {
        for (int i = 0; i < pages.size(); i++) if (y < pages.get(i)[1]) return i;
        return pages.size() - 1;
    }

    // ------------------------------------------------------------------------------------------ drawing

    /**
     * Draws page {@code index} (0-based) with the page's top-left at the origin, in pixels. The caller scales
     * {@code g} for its resolution: 0.75 for points (printing), 2 for a sharp picture.
     */
    public void paint(Graphics2D g, int index) {
        int[] p = pages.get(index);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g2.setColor(java.awt.Color.WHITE);
            g2.fillRect(0, 0, pageW, pageH);
            g2.translate(margin, top);
            g2.clipRect(0, 0, contentW, p[1] - p[0]);
            g2.translate(0, -p[0]);
            Blocks.printing = true;
            pane.printAll(g2);
        } finally {
            Blocks.printing = false;
            g2.dispose();
        }
        Graphics2D f = (Graphics2D) g.create();
        try {
            f.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            f.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            List<Placed> notes = footLines(index);
            if (!notes.isEmpty()) {
                f.setColor(new java.awt.Color(0xB0, 0xA0, 0xA6));
                f.fillRect(margin, (int) notes.getFirst().y() - NOTE_LINE - 2, Math.min(192, contentW / 3), 1);
                f.setColor(Theme.Paper.WHITE.text);
                for (Placed l : notes) {
                    f.setFont(l.small() ? NOTE_FONT.deriveFont(8.5f) : NOTE_FONT);
                    f.drawString(l.text(), (float) l.x(), (float) l.y() - (l.small() ? 4 : 0));
                }
            }
            f.setFont(NOTE_FONT);
            f.setColor(new java.awt.Color(0x70, 0x60, 0x66));
            for (Placed l : edges(index)) f.drawString(l.text(), (float) l.x(), (float) l.y());
        } finally {
            f.dispose();
        }
    }

    /** A line of text outside the main text: its left end and baseline on the page. */
    private record Placed(String text, double x, double y, boolean small) {
    }

    /** The footnotes at the foot of a page. */
    private List<Placed> footLines(int index) {
        int[] p = pages.get(index);
        List<Placed> out = new ArrayList<>();
        int h = notesHeight(p[0], p[1]);
        if (h == 0) return out;
        double y = pageH - bottom - (h - NOTE_GAP) + 12;
        for (Foot n : feet) {
            if (n.y() < p[0] - 1 || n.y() >= p[1] - 1) continue;
            out.add(new Placed(String.valueOf(n.number()), margin, y, true));
            for (String line : n.lines()) {
                out.add(new Placed(line, margin + 16, y, false));
                y += NOTE_LINE;
            }
        }
        return out;
    }

    /** The header and footer of a page, in their left, centre and right parts. */
    private List<Placed> edges(int index) {
        List<Placed> out = new ArrayList<>();
        java.awt.font.FontRenderContext frc = new java.awt.font.FontRenderContext(null, true, true);
        Doc.Meta meta = doc.meta();
        Doc.Page page = meta.page();
        String[] lines = {page.header(), page.footer()};
        double[] ys = {Math.max(16, top / 2.0 + 4), pageH - Math.max(12, bottom / 2.0 - 4)};
        for (int k = 0; k < 2; k++) {
            // a lone page number says nothing on a one-page document
            if (lines[k].isEmpty() || lines[k].equals(Doc.Page.PAGE_NUMBERS) && pages.size() < 2) continue;
            String[] parts = Doc.pageLine(lines[k], meta, String.valueOf(index + 1), String.valueOf(pages.size()));
            for (int i = 0; i < 3; i++) {
                if (parts[i].isBlank()) continue;
                double w = NOTE_FONT.getStringBounds(parts[i], frc).getWidth();
                double x = i == 0 ? margin : i == 1 ? margin + (contentW - w) / 2 : margin + contentW - w;
                out.add(new Placed(parts[i], x, ys[k], false));
            }
        }
        return out;
    }

    /** A Printable that prints these pages on the PageFormat's paper, scaled from pixels to points. */
    public Printable printable() {
        return (g, pf, index) -> {
            if (index >= pages.size()) return Printable.NO_SUCH_PAGE;
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                // the PageFormat's paper is the whole sheet; fit the page to the part the printer can print on
                double s = Math.min(pf.getWidth() / (pageW * 0.75), pf.getHeight() / (pageH * 0.75));
                g2.scale(0.75 * s, 0.75 * s);
                paint(g2, index);
            } finally {
                g2.dispose();
            }
            return Printable.PAGE_EXISTS;
        };
    }

    /** The paper for printing: the document's size, with the whole sheet usable (EDX Quill draws the margins). */
    public PageFormat pageFormat(PageFormat base) {
        PageFormat pf = (PageFormat) base.clone();
        java.awt.print.Paper paper = new java.awt.print.Paper();
        double w = pageW * 0.75;
        double h = pageH * 0.75;
        paper.setSize(w, h);
        paper.setImageableArea(0, 0, w, h);
        pf.setPaper(paper);
        pf.setOrientation(PageFormat.PORTRAIT);   // a landscape page is simply a wide sheet here
        return pf;
    }

    // ------------------------------------------------------------------------------------------ text, links, headings

    /** The lines of text on page {@code index}, with boxes relative to the page's top-left. */
    public List<Line> lines(int index) {
        int[] p = pages.get(index);
        List<Line> out = new ArrayList<>();
        QuillDocument qd = pane.quillDocument();
        Element root = qd.getDefaultRootElement();
        try {
            for (int i = 0; i < root.getElementCount(); i++) {
                Element para = root.getElement(i);
                Object block = QuillDocument.blockOf(para);
                if (block instanceof Blocks.PageBreak) continue;
                if (block instanceof Blocks.Contents c) {
                    java.awt.Point at = javax.swing.SwingUtilities.convertPoint(c, 0, 0, pane);
                    for (Line l : c.lines()) {
                        double y = at.y + l.box().getY();
                        if (y >= p[0] && y < p[1]) out.add(new Line(l.text(), new Rectangle2D.Double(margin + at.x, top + y - p[0], l.box().getWidth(), l.box().getHeight())));
                    }
                    continue;
                }
                if (block instanceof Component comp) {
                    JTable t = findTable(comp);
                    if (t == null || !(comp instanceof Blocks.Table cells)) continue;
                    java.awt.Point at = javax.swing.SwingUtilities.convertPoint(t, 0, 0, pane);
                    int tableTop = at.y;
                    int left = at.x;
                    for (int row = 0; row < t.getRowCount(); row++) {
                        for (int col = 0; col < t.getColumnCount(); col++) {
                            Rectangle cell = t.getCellRect(row, col, false);
                            double y = tableTop + cell.y;
                            if (y < p[0] || y >= p[1]) continue;
                            String text = cells.cellText(row, col).strip();
                            if (text.isEmpty()) continue;
                            double lineH = Math.min(cell.height, 22);
                            out.add(new Line(text, new Rectangle2D.Double(margin + left + cell.x + 6, top + y - p[0] + 4, cell.width - 12, lineH)));
                        }
                    }
                    continue;
                }
                int pos = para.getStartOffset();
                int end = Math.min(para.getEndOffset() - 1, qd.getLength());
                while (pos < end) {
                    int rowEnd = Math.min(Utilities.getRowEnd(pane, pos), end);
                    if (rowEnd < pos) break;
                    Rectangle2D a = pane.modelToView2D(pos);
                    Rectangle2D z = pane.modelToView2D(rowEnd);
                    if (a == null || z == null) break;
                    if (a.getY() >= p[0] && a.getY() < p[1]) {
                        String text = qd.getText(pos, rowEnd - pos).replace('\n', ' ').replace('\t', ' ').replace("\uFFFC", "");
                        if (!text.isBlank()) {
                            double h = Math.max(a.getHeight(), z.getHeight());
                            out.add(new Line(text, new Rectangle2D.Double(margin + a.getX(), top + a.getY() - p[0], Math.max(1, z.getX() - a.getX()), h)));
                        }
                    }
                    pos = rowEnd + 1;
                    if (rowEnd >= end) break;
                }
            }
        } catch (BadLocationException | RuntimeException e) {
            // a page without its text layer still shows everything
        }
        java.awt.font.FontRenderContext frc = new java.awt.font.FontRenderContext(null, true, true);
        List<Placed> extra = new ArrayList<>(footLines(index));
        extra.addAll(edges(index));
        for (Placed l : extra) {
            out.add(new Line(l.text(), new Rectangle2D.Double(l.x(), l.y() - 12, NOTE_FONT.getStringBounds(l.text(), frc).getWidth(), 16)));
        }
        return out;
    }

    /** The links on page {@code index}, one box per line a link covers. */
    public List<Link> links(int index) {
        int[] p = pages.get(index);
        List<Link> out = new ArrayList<>();
        QuillDocument qd = pane.quillDocument();
        try {
            int pos = 0;
            while (pos < qd.getLength()) {
                Element run = qd.getCharacterElement(pos);
                int end = run.getEndOffset();
                if (run.getAttributes().getAttribute(Look.LINK) instanceof String url) {
                    // one box per row the link runs over
                    int from = run.getStartOffset();
                    while (from < end) {
                        int rowEnd = Math.min(Utilities.getRowEnd(pane, from) + 1, end);
                        Rectangle2D a = pane.modelToView2D(from);
                        Rectangle2D z = pane.modelToView2D(Math.max(from, rowEnd - 1));
                        if (a == null || z == null) break;
                        if (a.getY() >= p[0] && a.getY() < p[1]) {
                            double right = z.getMaxX() + (rowEnd == end ? 0 : 0);
                            double w = Math.max(4, (rowEnd - 1 > from ? pane.modelToView2D(rowEnd - 1).getX() + charWidth(rowEnd - 1) : right) - a.getX());
                            out.add(new Link(url, new Rectangle2D.Double(margin + a.getX(), top + a.getY() - p[0], w, a.getHeight())));
                        }
                        if (rowEnd <= from) break;
                        from = rowEnd;
                    }
                }
                pos = Math.max(end, pos + 1);
            }
        } catch (BadLocationException | RuntimeException e) {
            // no clickable links on this page, the text is still there
        }
        return out;
    }

    /** The lines of tables of contents on page {@code index}, which lead to their headings. */
    public List<Jump> jumps(int index) {
        int[] p = pages.get(index);
        List<Jump> out = new ArrayList<>();
        Element root = pane.quillDocument().getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            if (!(QuillDocument.blockOf(root.getElement(i)) instanceof Blocks.Contents c)) continue;
            java.awt.Point at = javax.swing.SwingUtilities.convertPoint(c, 0, 0, pane);
            List<Line> lines = c.lines();
            for (int k = 0; k < lines.size(); k++) {
                Rectangle2D b = lines.get(k).box();
                double y = at.y + b.getY();
                if (y < p[0] || y >= p[1]) continue;
                try {
                    Rectangle2D to = pane.modelToView2D(c.targets().get(k));
                    if (to == null) continue;
                    int page = pageOf(to.getY());
                    out.add(new Jump(new Rectangle2D.Double(margin + at.x, top + y - p[0], b.getWidth(), b.getHeight()), page, top + to.getY() - pages.get(page)[0]));
                } catch (BadLocationException e) {
                    // the heading has gone
                }
            }
        }
        return out;
    }

    private double charWidth(int offset) throws BadLocationException {
        Rectangle2D a = pane.modelToView2D(offset);
        Rectangle2D b = pane.modelToView2D(offset + 1);
        return b != null && a != null && Math.abs(b.getY() - a.getY()) < 1 ? Math.max(0, b.getX() - a.getX()) : 6;
    }

    /** The headings, in order, for the PDF's bookmarks. */
    public List<Heading> headings() {
        List<Heading> out = new ArrayList<>();
        QuillDocument qd = pane.quillDocument();
        Element root = qd.getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            Element para = root.getElement(i);
            Style s = Look.styleOf(para.getAttributes());
            int level = switch (s) {
                case TITLE, HEADING1 -> 1;
                case HEADING2 -> 2;
                case HEADING3 -> 3;
                default -> 0;
            };
            if (level == 0) continue;
            try {
                String text = qd.getText(para.getStartOffset(), para.getEndOffset() - para.getStartOffset()).strip();
                Rectangle2D r = pane.modelToView2D(para.getStartOffset());
                if (text.isEmpty() || r == null) continue;
                int page = pageOf(r.getY());
                out.add(new Heading(text, level, page, top + r.getY() - pages.get(page)[0]));
            } catch (BadLocationException e) {
                // skip it
            }
        }
        return out;
    }
}
