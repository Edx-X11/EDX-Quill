package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Doc;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * The page on its backdrop: a sheet the size of the real paper (A4 or Letter, at the current zoom) with the
 * document's margins, a soft shadow, and markers in the margin where each new page will start when printed.
 */
public final class PageView extends JPanel implements Scrollable {

    private final EditorPane editor;
    private final Sheet sheet = new Sheet();
    private Theme.Paper paper;
    private float zoom;
    private Doc.Meta meta;
    /** Where pages start, in editor coordinates; worked out when the layout changes. */
    private final List<Integer> pageStarts = new ArrayList<>();

    /** Which page a place in the text is on, for the table of contents. */
    private int pageOfOffset(int offset) {
        try {
            Rectangle2D r = editor.modelToView2D(Math.min(offset, editor.getDocument().getLength()));
            return r == null ? 1 : pageAt((int) r.getY());
        } catch (BadLocationException e) {
            return 1;
        }
    }

    public PageView(EditorPane editor, Theme.Paper paper, float zoom, Doc.Meta meta) {
        super(new GridBagLayout());
        this.editor = editor;
        sheet.setLayout(new BorderLayout());
        sheet.add(editor, BorderLayout.CENTER);
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.NORTH;
        c.weightx = 1;
        c.weighty = 1;
        c.insets = new Insets(28, 24, 48, 24);
        add(sheet, c);
        editor.quillDocument().pageFinder(this::pageOfOffset);
        configure(paper, zoom, meta);
    }

    public void configure(Theme.Paper paper, float zoom, Doc.Meta meta) {
        this.paper = paper;
        this.zoom = zoom;
        this.meta = meta;
        setBackground(paper.backdrop);
        sheet.setBackground(paper.page);
        sheet.setBorder(BorderFactory.createEmptyBorder(px(meta.top()), marginPx(), px(meta.bottom()), px(meta.right())));
        // (no editor.setForeground: Swing would record that as a change to the document; paragraphs carry colour)
        revalidate();
        repaint();
    }

    public int pageWidthPx() {
        return px(meta.widthTwips());
    }

    public int pageHeightPx() {
        return px(meta.heightTwips());
    }

    public int marginPx() {
        return px(meta.marginTwips());
    }

    private int px(int twips) {
        return Math.round(twips / 1440f * 96f * zoom);
    }

    /** Width available for text inside the margins. */
    public int contentWidthPx() {
        return Math.max(40, pageWidthPx() - marginPx() - px(meta.right()));
    }

    public int pages() {
        return Math.max(1, pageStarts.size());
    }

    /** The page the given editor position is on, from 1. */
    public int pageAt(int y) {
        int n = 1;
        for (int i = 1; i < pageStarts.size(); i++) if (y >= pageStarts.get(i)) n = i + 1;
        return n;
    }

    /** Works out the page starts: every printable-height of text, and after every page break. */
    public void paginate() {
        pageStarts.clear();
        pageStarts.add(0);
        int printable = Math.max(100, pageHeightPx() - px(meta.top()) - px(meta.bottom()));
        record Mark(int top, int bottom, io.github.edxx11.quill.model.Block.Columns columns) {   // columns is null for a page break
        }
        List<Mark> marks = new ArrayList<>();
        QuillDocument doc = editor.quillDocument();
        Element root = doc.getDefaultRootElement();
        try {
            for (int i = 0; i < root.getElementCount(); i++) {
                Element para = root.getElement(i);
                var block = QuillDocument.blockOf(para);
                if (!(block instanceof Blocks.PageBreak) && !(block instanceof Blocks.Columns)) continue;
                Rectangle2D r = editor.modelToView2D(para.getStartOffset());
                if (r != null) marks.add(new Mark((int) r.getY(), (int) (r.getY() + r.getHeight()), block instanceof Blocks.Columns c ? c.columns() : null));
            }
        } catch (BadLocationException | RuntimeException e) {
            // layout not ready yet
        }
        int height = editor.getHeight();
        int at = 0;
        int used = 0;   // how much of this page is taken
        int n = 1;      // columns
        for (int m = 0; m <= marks.size(); m++) {
            int end = m < marks.size() ? marks.get(m).top() : height;
            // columns side by side hold that many times as much
            while (at + (printable - used) * n < end && pageStarts.size() <= 10_000) {
                at += Math.max(1, printable - used) * n;
                pageStarts.add(at);
                used = 0;
            }
            used += (end - at + n - 1) / n;
            if (m == marks.size()) break;
            at = marks.get(m).bottom();
            if (marks.get(m).columns() != null) n = marks.get(m).columns().count();
            else if (at < height) {
                pageStarts.add(at);
                used = 0;
            }
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Rectangle s = sheet.getBounds();
        for (int i = 1; i <= 8; i++) {
            g2.setColor(new Color(0, 0, 0, 30 - i * 3));
            g2.fillRoundRect(s.x - i + 2, s.y - i + 5, s.width + 2 * i - 4, s.height + 2 * i - 2, 6 + i, 6 + i);
        }
        g2.dispose();
    }

    /** The sheet of paper. Draws the page-start markers in its margins. */
    private final class Sheet extends JPanel {
        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(pageWidthPx(), Math.max(d.height, pageHeightPx()));
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintChildren(Graphics g) {
            super.paintChildren(g);
            if (pageStarts.size() < 2) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int m = marginPx();
            int right = px(meta.right());
            g2.setFont(Theme.ui(Font.PLAIN, Math.max(9, 10 * zoom)));
            for (int i = 1; i < pageStarts.size(); i++) {
                int y = px(meta.top()) + pageStarts.get(i);
                g2.setColor(paper.rule);
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{3f, 3f}, 0f));
                g2.drawLine(0, y, m - 8, y);
                g2.drawLine(getWidth() - right + 8, y, getWidth(), y);
                g2.setColor(paper.faint);
                String label = String.valueOf(i + 1);
                int w = g2.getFontMetrics().stringWidth(label);
                g2.drawString(label, getWidth() - right / 2 - w / 2, y - 4);
            }
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------------------------- scrolling

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? Math.round(24 * zoom) : 24;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? visible.height - 48 : visible.width - 48;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return getParent() != null && getParent().getWidth() > getPreferredSize().width;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() > getPreferredSize().height;
    }
}
