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

    /** A line of text on a page, for the PDF's searchable text layer. */
    public record Line(String text, Rectangle2D box) {
    }

    /** A link on a page. */
    public record Link(String url, Rectangle2D box) {
    }

    /** A heading, for the PDF's bookmarks. */
    public record Heading(String text, int level, int page, double y) {
    }

    private final Doc doc;
    private final EditorPane pane;
    private final int pageW;
    private final int pageH;
    private final int margin;
    private final int contentW;
    private final int contentH;
    /** Each page's {top, bottom} in the laid-out text. */
    private final List<int[]> pages = new ArrayList<>();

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

    private PageLayout(Doc doc) {
        this.doc = doc;
        Doc.Meta meta = doc.meta();
        pageW = Math.round(meta.pageSize().widthTwips / 1440f * 96f);
        pageH = Math.round(meta.pageSize().heightTwips / 1440f * 96f);
        margin = Math.round(meta.marginTwips() / 1440f * 96f);
        contentW = Math.max(100, pageW - 2 * margin);
        contentH = Math.max(100, pageH - 2 * margin);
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
        int h2 = Math.max(h, pane.getPreferredSize().height);
        if (h2 != h) pane.setSize(contentW, h2);
        paginate(h2);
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
        int top = 0;
        while (top < height && pages.size() < 100_000) {
            int limit = top + contentH;
            Integer brk = forced.higher(top);
            int bottom;
            if (brk != null && brk <= limit) {
                bottom = brk;
            } else {
                Integer c = cuts.floor(limit);
                bottom = c != null && c > top ? c : limit;   // a single line taller than a page gets cut
            }
            pages.add(new int[]{top, Math.min(bottom, height)});
            // after a page break, the next page starts below the break's own (invisible) line
            if (brk != null && bottom == brk) {
                Integer after = cuts.higher(brk);
                top = after != null && after - brk < 40 ? after : bottom;
            } else {
                top = bottom;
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
            g2.translate(margin, margin);
            g2.clipRect(0, 0, contentW, p[1] - p[0]);
            g2.translate(0, -p[0]);
            Blocks.printing = true;
            pane.printAll(g2);
        } finally {
            Blocks.printing = false;
            g2.dispose();
        }
        // the page number, small, at the foot of the page
        if (pages.size() > 1) {
            Graphics2D f = (Graphics2D) g.create();
            try {
                f.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                f.setFont(new java.awt.Font(Theme.BODY_FONT, java.awt.Font.PLAIN, 12));
                f.setColor(new java.awt.Color(0x80, 0x70, 0x76));
                String n = String.valueOf(index + 1);
                int w = f.getFontMetrics().stringWidth(n);
                f.drawString(n, (pageW - w) / 2, pageH - Math.max(18, margin / 2));
            } finally {
                f.dispose();
            }
        }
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
        pf.setOrientation(PageFormat.PORTRAIT);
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
                if (block instanceof Component comp) {
                    JTable t = findTable(comp);
                    if (t == null) continue;
                    java.awt.Point at = javax.swing.SwingUtilities.convertPoint(t, 0, 0, pane);
                    int top = at.y;
                    int left = at.x;
                    for (int row = 0; row < t.getRowCount(); row++) {
                        for (int col = 0; col < t.getColumnCount(); col++) {
                            Rectangle cell = t.getCellRect(row, col, false);
                            double y = top + cell.y;
                            if (y < p[0] || y >= p[1]) continue;
                            Object v = t.getValueAt(row, col);
                            String text = v == null ? "" : String.valueOf(v).replace('\n', ' ').strip();
                            if (text.isEmpty()) continue;
                            double lineH = Math.min(cell.height, 22);
                            out.add(new Line(text, new Rectangle2D.Double(margin + left + cell.x + 6, margin + y - p[0] + 4, cell.width - 12, lineH)));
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
                        String text = qd.getText(pos, rowEnd - pos).replace('\n', ' ').replace('\t', ' ');
                        if (!text.isBlank()) {
                            double h = Math.max(a.getHeight(), z.getHeight());
                            out.add(new Line(text, new Rectangle2D.Double(margin + a.getX(), margin + a.getY() - p[0], Math.max(1, z.getX() - a.getX()), h)));
                        }
                    }
                    pos = rowEnd + 1;
                    if (rowEnd >= end) break;
                }
            }
        } catch (BadLocationException | RuntimeException e) {
            // a page without its text layer still shows everything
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
                            out.add(new Link(url, new Rectangle2D.Double(margin + a.getX(), margin + a.getY() - p[0], w, a.getHeight())));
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
                out.add(new Heading(text, level, page, margin + r.getY() - pages.get(page)[0]));
            } catch (BadLocationException e) {
                // skip it
            }
        }
        return out;
    }
}
