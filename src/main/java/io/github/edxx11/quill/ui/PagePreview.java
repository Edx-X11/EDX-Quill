package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Doc;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.function.Supplier;

/** The document as it prints and as its PDF looks: whole pages, with their columns, headers, footers and footnotes. */
final class PagePreview extends JDialog {

    private final Supplier<Doc> source;
    private final Pages pages = new Pages();
    private final JScrollPane scroll = new JScrollPane(pages);
    private final JLabel count = new JLabel();
    private PageLayout layout;
    /** 0 fits the width of a page; otherwise screen pixels to a page's own (96 to the inch). */
    private float zoom;

    private PagePreview(Frame owner, String name, Supplier<Doc> source, Runnable print, Runnable pdf) {
        super(owner, "Page preview: " + name, ModalityType.MODELESS);
        this.source = source;
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.NIGHT0);
        bar.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        count.setForeground(Theme.DIM);
        count.setFont(Theme.ui(Font.PLAIN, 12));
        bar.add(count, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(button("\u2212", "Smaller", () -> zoom(scale() / 1.2f)));
        buttons.add(button("+", "Larger", () -> zoom(scale() * 1.2f)));
        buttons.add(button("Fit width", "As wide as the window", () -> zoom(0)));
        buttons.add(button("Whole page", "One page at a time", () -> zoom(Math.max(0.1f, (scroll.getViewport().getHeight() - 2f * Pages.GAP) / layout.pageHeight()))));
        buttons.add(button("Refresh", "Show the latest changes (F5)", this::refresh));
        buttons.add(button("PDF\u2026", "Export as PDF", pdf));
        buttons.add(button("Print\u2026", "Print", print));
        bar.add(buttons, BorderLayout.EAST);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.NIGHT1);
        scroll.getVerticalScrollBar().setUnitIncrement(40);
        scroll.getViewport().addChangeListener(e -> where());
        JPanel root = new JPanel(new BorderLayout());
        root.add(bar, BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        setContentPane(root);
        int c = EditorPane.menuMask();
        on(KeyEvent.VK_ESCAPE, 0, this::dispose);
        on(KeyEvent.VK_W, c, this::dispose);
        on(KeyEvent.VK_F5, 0, this::refresh);
        on(KeyEvent.VK_EQUALS, c, () -> zoom(scale() * 1.2f));
        on(KeyEvent.VK_MINUS, c, () -> zoom(scale() / 1.2f));
        on(KeyEvent.VK_0, c, () -> zoom(0));
        on(KeyEvent.VK_PAGE_DOWN, 0, () -> step(1));
        on(KeyEvent.VK_PAGE_UP, 0, () -> step(-1));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(Math.min(owner.getWidth(), 860), Math.max(480, owner.getHeight() - 40));
        setMinimumSize(new Dimension(420, 320));
        setLocationRelativeTo(owner);
    }

    static void open(Frame owner, String name, Supplier<Doc> source, Runnable print, Runnable pdf) {
        PagePreview p = new PagePreview(owner, name, source, print, pdf);
        p.refresh();
        p.setVisible(true);
        p.scroll.requestFocusInWindow();
    }

    private static JButton button(String text, String tip, Runnable r) {
        JButton b = new JButton(text);
        b.setFont(Theme.ui(Font.PLAIN, 12));
        b.setToolTipText(tip);
        b.getAccessibleContext().setAccessibleName(tip);
        b.setFocusable(false);
        b.addActionListener(e -> r.run());
        return b;
    }

    private void on(int key, int mods, Runnable r) {
        KeyStroke k = KeyStroke.getKeyStroke(key, mods & ~InputEvent.SHIFT_DOWN_MASK);
        getRootPane().getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(k, k.toString());
        getRootPane().getActionMap().put(k.toString(), new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    private void refresh() {
        Rectangle at = scroll.getViewport().getViewRect();
        layout = PageLayout.of(source.get());
        pages.revalidate();
        pages.repaint();
        javax.swing.SwingUtilities.invokeLater(() -> {
            pages.scrollRectToVisible(at);
            where();
        });
    }

    private float scale() {
        return zoom > 0 ? zoom : Math.max(0.1f, (scroll.getViewport().getWidth() - 2f * Pages.GAP) / layout.pageWidth());
    }

    private void zoom(float z) {
        double mid = pages.getHeight() == 0 ? 0 : scroll.getViewport().getViewRect().getCenterY() / pages.getHeight();
        zoom = z == 0 ? 0 : Math.max(0.1f, Math.min(4f, z));
        pages.revalidate();
        pages.repaint();
        javax.swing.SwingUtilities.invokeLater(() -> {
            Rectangle v = scroll.getViewport().getViewRect();
            v.y = (int) Math.max(0, mid * pages.getHeight() - v.height / 2.0);
            pages.scrollRectToVisible(v);
        });
    }

    private int showing() {
        int tall = Math.round(layout.pageHeight() * scale()) + Pages.GAP;
        Rectangle v = scroll.getViewport().getViewRect();
        return Math.max(0, Math.min(layout.pageCount() - 1, (v.y + v.height / 3) / tall));
    }

    private void step(int by) {
        int tall = Math.round(layout.pageHeight() * scale()) + Pages.GAP;
        Rectangle v = scroll.getViewport().getViewRect();
        v.y = Math.max(0, Math.min(layout.pageCount() - 1, showing() + by)) * tall;
        pages.scrollRectToVisible(v);
    }

    private void where() {
        if (layout != null) count.setText("Page " + (showing() + 1) + " of " + layout.pageCount());
    }

    /** The pages under each other. Each is drawn as it comes into view. */
    private final class Pages extends JPanel implements Scrollable {
        static final int GAP = 20;

        @Override
        public Dimension getPreferredSize() {
            if (layout == null) return new Dimension(600, 800);
            float s = scale();
            return new Dimension(Math.round(layout.pageWidth() * s) + (zoom > 0 ? 2 * GAP : 0), layout.pageCount() * (Math.round(layout.pageHeight() * s) + GAP) + GAP);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Theme.NIGHT1);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (layout == null) return;
            float s = scale();
            int w = Math.round(layout.pageWidth() * s);
            int h = Math.round(layout.pageHeight() * s);
            int x = Math.max(GAP, (getWidth() - w) / 2);
            Rectangle clip = g.getClipBounds();
            for (int i = Math.max(0, (clip.y - GAP) / (h + GAP)); i < layout.pageCount(); i++) {
                int y = GAP + i * (h + GAP);
                if (y > clip.y + clip.height) break;
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(new Color(0, 0, 0, 60));
                g2.fillRect(x + 3, y + 3, w, h);
                g2.translate(x, y);
                g2.clipRect(0, 0, w, h);
                g2.scale(s, s);
                layout.paint(g2, i);
                g2.dispose();
            }
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) {
            return 40;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return r.height - 40;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return zoom <= 0 || getParent() != null && getParent().getWidth() > getPreferredSize().width;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
