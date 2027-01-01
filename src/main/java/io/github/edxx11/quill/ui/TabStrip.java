package io.github.edxx11.quill.ui;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The row of tabs in a window with two or more documents. Drag a tab along the row to reorder it, or out of the row to
 * give it a window of its own (or onto another window's row to move it there). The middle button closes one.
 */
final class TabStrip extends JPanel {

    static final int HEIGHT = 34;
    private static final int WIDEST = 230;
    private static final int NARROWEST = 112;
    /** The part at the right of a tab that closes it. */
    private static final int CROSS = 26;

    private final EditorWindow window;
    private final JPanel row = new JPanel(null);
    private final JButton more = small("", "Every open document", this::showAll);
    private final JButton plus = small("+", "New document (" + EditorPane.modKey() + "+N)", () -> QuillApp.newDocument(window()));
    private final List<Tab> shown = new ArrayList<>();
    private int scrolled;

    TabStrip(EditorWindow window) {
        super(null);
        this.window = window;
        setBackground(Theme.NIGHT1);
        row.setOpaque(false);
        add(row);
        add(more);
        add(plus);
        more.setIcon(new javax.swing.Icon() {
            @Override
            public void paintIcon(java.awt.Component c, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(c.getForeground());
                g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawPolyline(new int[]{x + 1, x + 5, x + 9}, new int[]{y + 1, y + 5, y + 1}, 3);
                g.dispose();
            }

            @Override
            public int getIconWidth() {
                return 11;
            }

            @Override
            public int getIconHeight() {
                return 7;
            }
        });
        setVisible(false);
        getAccessibleContext().setAccessibleName("Open documents");
        addMouseWheelListener(e -> {
            scrolled += (int) Math.round(e.getPreciseWheelRotation() * 60);
            doLayout();
            repaint();
        });
        setTransferHandler(new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport s) {
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            public boolean importData(TransferSupport s) {
                try {
                    for (Object f : (List<?>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)) window.front().openFile(((File) f).toPath());
                    return true;
                } catch (Exception e) {
                    return false;
                }
            }
        });
    }

    private EditorWindow window() {
        return window;
    }

    /** Shows the window's documents as they are now. */
    void refresh() {
        List<DocTab> docs = window.tabs();
        if (!shown.stream().map(t -> t.doc).toList().equals(docs)) {
            List<Tab> old = new ArrayList<>(shown);
            shown.clear();
            row.removeAll();
            for (DocTab d : docs) {
                Tab t = old.stream().filter(o -> o.doc == d).findFirst().orElseGet(() -> new Tab(d));
                shown.add(t);
                row.add(t);
            }
        }
        for (Tab t : shown) t.update(docs);
        boolean show = docs.size() > 1;
        if (show != isVisible()) setVisible(show);
        bringIntoView();
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(200, HEIGHT);
    }

    private int tabWidth(int room) {
        return shown.isEmpty() ? WIDEST : Math.max(NARROWEST, Math.min(WIDEST, room / shown.size()));
    }

    @Override
    public void doLayout() {
        int room = getWidth() - 34 - 6;
        boolean tight = shown.size() * NARROWEST > room;
        if (tight) room -= 30;
        int w = tabWidth(room);
        scrolled = Math.max(0, Math.min(scrolled, w * shown.size() - room));
        int used = Math.min(room, w * shown.size());
        row.setBounds(6, 0, Math.max(0, used), HEIGHT);
        for (int i = 0; i < shown.size(); i++) shown.get(i).setBounds(i * w - scrolled, 4, w, HEIGHT - 4);
        plus.setBounds(6 + used + 2, 5, 28, 25);
        more.setVisible(tight);
        more.setBounds(6 + used + 32, 5, 28, 25);
    }

    private void bringIntoView() {
        if (window.front() == null || getWidth() == 0) return;
        int at = window.tabs().indexOf(window.front());
        if (at < 0) return;
        doLayout();
        int w = shown.get(at).getWidth();
        if (at * w < scrolled) scrolled = at * w;
        else if ((at + 1) * w > scrolled + row.getWidth()) scrolled = (at + 1) * w - row.getWidth();
        doLayout();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        g.setColor(Theme.NIGHT3);
        g.fillRect(0, getHeight() - 1, getWidth(), 1);
    }

    /** Where a tab dropped here would go. */
    int indexAt(Point screen) {
        Point p = new Point(screen);
        SwingUtilities.convertPointFromScreen(p, row);
        for (int i = 0; i < shown.size(); i++) if (p.x < shown.get(i).getX() + shown.get(i).getWidth() / 2) return i;
        return shown.size();
    }

    private void showAll() {
        JPopupMenu m = new JPopupMenu();
        for (Tab t : shown) {
            JMenuItem i = new JMenuItem((t.doc.dirty() ? "• " : "") + t.name);
            if (t.doc == window.front()) i.setFont(i.getFont().deriveFont(Font.BOLD));
            i.addActionListener(e -> window.select(t.doc));
            m.add(i);
        }
        m.show(more, 0, more.getHeight());
    }

    private static JButton small(String text, String tip, Runnable r) {
        JButton b = new JButton(text);
        b.setFont(Theme.ui(Font.PLAIN, 15));
        b.setForeground(Theme.DIM);
        b.setContentAreaFilled(false);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setFocusable(false);
        b.setToolTipText(tip);
        b.getAccessibleContext().setAccessibleName(tip);
        b.addActionListener(e -> r.run());
        hover(b);
        return b;
    }

    private static void hover(AbstractButton b) {
        b.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                b.setForeground(Theme.BRIGHT);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                b.setForeground(Theme.DIM);
            }
        });
    }

    private final class Tab extends JToggleButton {
        private final DocTab doc;
        private String name = "";
        private boolean over;
        private boolean overCross;
        private boolean pressedCross;
        private Point from;
        private boolean dragging;

        Tab(DocTab doc) {
            this.doc = doc;
            setFocusable(false);
            setBorder(BorderFactory.createEmptyBorder());
            setContentAreaFilled(false);
            setFont(Theme.ui(Font.PLAIN, 12));
            // the button's own listeners would select on release, which fights with dragging
            for (var l : getMouseListeners()) removeMouseListener(l);
            for (var l : getMouseMotionListeners()) removeMouseMotionListener(l);
            addActionListener(e -> window.select(doc));
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (menu(e)) return;
                    pressedCross = onCross(e);
                    if (!SwingUtilities.isLeftMouseButton(e) || pressedCross) return;
                    from = e.getPoint();
                    dragging = false;
                    window.select(doc);
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (from == null || !dragging && from.distance(e.getPoint()) < 8) return;
                    dragging = true;
                    boolean out = away(e);
                    setCursor(Cursor.getPredefinedCursor(out ? Cursor.MOVE_CURSOR : Cursor.DEFAULT_CURSOR));
                    if (out) return;
                    int x = SwingUtilities.convertPoint(Tab.this, e.getPoint(), row).x + scrolled;
                    int at = Math.max(0, Math.min(x / Math.max(1, getWidth()), shown.size() - 1));
                    if (at != shown.indexOf(Tab.this)) window.place(doc, at);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    setCursor(Cursor.getDefaultCursor());
                    boolean drag = dragging;
                    from = null;
                    dragging = false;
                    if (menu(e)) return;
                    if (drag) {
                        if (away(e)) drop(e.getLocationOnScreen());
                    } else if (SwingUtilities.isMiddleMouseButton(e) && contains(e.getPoint()) || pressedCross && onCross(e)) {
                        doc.close();
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    overCross = onCross(e);
                    repaint();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    over = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    over = false;
                    overCross = false;
                    repaint();
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            javax.swing.ToolTipManager.sharedInstance().registerComponent(this);
        }

        private boolean onCross(MouseEvent e) {
            return e.getX() >= getWidth() - CROSS && contains(e.getPoint());
        }

        private boolean away(MouseEvent e) {
            return e.getY() < -HEIGHT || e.getY() > HEIGHT * 2;
        }

        private void drop(Point at) {
            EditorWindow to = EditorWindow.stripAt(at);
            if (to == null) window.detach(doc, at);
            else if (to != window) doc.hand(to, to.indexAt(at));
        }

        private boolean menu(MouseEvent e) {
            if (!e.isPopupTrigger()) return false;
            JPopupMenu m = new JPopupMenu();
            item(m, "Close", doc::close);
            item(m, "Close the others", () -> window.closeOthers(doc));
            m.addSeparator();
            item(m, "Move to a window of its own", () -> window.detach(doc, null));
            Path f = doc.file();
            if (f != null && f.toAbsolutePath().getParent() != null) {
                m.addSeparator();
                item(m, "Copy the file's path", () -> java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new java.awt.datatransfer.StringSelection(f.toAbsolutePath().toString()), null));
            }
            m.show(this, e.getX(), e.getY());
            return true;
        }

        private void item(JPopupMenu m, String name, Runnable r) {
            JMenuItem i = new JMenuItem(name);
            i.addActionListener(e -> r.run());
            m.add(i);
        }

        void update(List<DocTab> docs) {
            String n = doc.displayName();
            // two files with the same name: say which folder each is in
            if (doc.file() != null && docs.stream().filter(d -> d.displayName().equals(n)).count() > 1) {
                Path p = doc.file().toAbsolutePath().getParent();
                name = n + (p == null || p.getFileName() == null ? "" : " — " + p.getFileName());
            } else {
                name = n;
            }
            setSelected(doc == window.front());
            setToolTipText(doc.file() == null ? name : doc.file().toAbsolutePath().toString());
            getAccessibleContext().setAccessibleName(name + (doc.dirty() ? ", edited" : ""));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Object hints = java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if (hints instanceof java.util.Map<?, ?> h) g.addRenderingHints(h);
            int w = getWidth();
            int h = getHeight();
            boolean on = isSelected();
            if (on || over) {
                g.setColor(on ? Theme.NIGHT0 : Theme.NIGHT2);
                g.fillRoundRect(0, 0, w - 2, h + 8, 10, 10);
            }
            if (on) {
                g.setColor(Theme.ROSE);
                g.fillRoundRect(10, 0, w - 22, 2, 2, 2);
            } else {
                g.setColor(Theme.NIGHT3);
                g.fillRect(0, h - 1, w, 1);
                if (!over) g.fillRect(w - 1, 8, 1, h - 16);
            }
            g.setFont(getFont());
            FontMetrics m = g.getFontMetrics();
            g.setColor(on ? Theme.BRIGHT : Theme.DIM);
            g.drawString(fit(name, m, w - 12 - CROSS), 12, (h - m.getHeight()) / 2 + m.getAscent());
            int cx = w - CROSS / 2 - 3;
            int cy = h / 2;
            if (doc.dirty() && !over) {
                g.setColor(Theme.SUNSET);
                g.fillOval(cx - 3, cy - 3, 7, 7);
            } else if (on || over) {
                if (overCross) {
                    g.setColor(Theme.NIGHT3);
                    g.fillRoundRect(cx - 8, cy - 8, 17, 17, 6, 6);
                }
                g.setColor(overCross ? Theme.BRIGHT : Theme.DIM);
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(cx - 3, cy - 3, cx + 4, cy + 4);
                g.drawLine(cx + 4, cy - 3, cx - 3, cy + 4);
            }
            g.dispose();
        }
    }

    static String fit(String s, FontMetrics m, int room) {
        if (m.stringWidth(s) <= room) return s;
        int n = s.length();
        while (n > 1 && m.stringWidth(s.substring(0, n) + "…") > room) n = s.offsetByCodePoints(n, -1);
        return s.substring(0, n).stripTrailing() + "…";
    }
}
