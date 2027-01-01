package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

/** A window with one or more open documents in it. With two or more, a row of tabs shows at the top. */
public final class EditorWindow extends JFrame {

    /** Every window, the one used last at the end. */
    static final List<EditorWindow> WINDOWS = new ArrayList<>();
    private static boolean listening;

    private final Settings settings = Settings.get();
    private final List<DocTab> tabs = new ArrayList<>();
    private final CardLayout cards = new CardLayout();
    private final JPanel deck = new JPanel(cards);
    private final TabStrip strip = new TabStrip(this);
    private DocTab front;
    private int made;

    EditorWindow() {
        super(Main.NAME);
        setIconImages(Icons.appIcons());
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout());
        root.add(strip, BorderLayout.NORTH);
        root.add(deck, BorderLayout.CENTER);
        setContentPane(root);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }

            @Override
            public void windowActivated(WindowEvent e) {
                if (WINDOWS.remove(EditorWindow.this)) WINDOWS.add(EditorWindow.this);
            }
        });
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if ((getExtendedState() & Frame.MAXIMIZED_BOTH) == 0) {
                    settings.width = getWidth();
                    settings.height = getHeight();
                }
            }
        });
        setSize(settings.width, settings.height);
        setMinimumSize(new Dimension(640, 420));
        setLocationByPlatform(true);
        if (settings.maximized) setExtendedState(Frame.MAXIMIZED_BOTH);
        WINDOWS.add(this);
        listen();
    }

    /** Ctrl+Tab and Ctrl+Shift+Tab go round the tabs. Swing keeps those keys for moving the focus, so they're caught early. */
    private static void listen() {
        if (listening) return;
        listening = true;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getKeyCode() != KeyEvent.VK_TAB || !e.isControlDown() || e.isAltDown() || e.isMetaDown()) return false;
            if (!(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusedWindow() instanceof EditorWindow w) || w.tabs.size() < 2) return false;
            if (e.getID() == KeyEvent.KEY_PRESSED) w.step(e.isShiftDown() ? -1 : 1);
            e.consume();
            return true;
        });
    }

    List<DocTab> tabs() {
        return List.copyOf(tabs);
    }

    DocTab front() {
        return front;
    }

    /** Puts a document in this window, beside the one in front, and shows it. */
    void add(DocTab t) {
        add(t, front == null ? tabs.size() : tabs.indexOf(front) + 1);
    }

    void add(DocTab t, int at) {
        tabs.add(Math.max(0, Math.min(at, tabs.size())), t);
        t.setName("doc" + made++);
        deck.add(t, t.getName());
        strip.refresh();
        select(t);
    }

    void select(DocTab t) {
        if (!tabs.contains(t)) return;
        boolean change = t != front;
        front = t;
        if (change) {
            cards.show(deck, t.getName());
            setJMenuBar(t.menuBar());
            getRootPane().revalidate();
        }
        renamed(t);
        strip.refresh();
        if (change) t.shown();
    }

    void step(int by) {
        if (tabs.size() > 1) select(tabs.get(Math.floorMod(tabs.indexOf(front) + by, tabs.size())));
    }

    /** Moves a tab along the row. */
    void place(DocTab t, int at) {
        if (!tabs.remove(t)) return;
        tabs.add(Math.max(0, Math.min(at, tabs.size())), t);
        strip.refresh();
    }

    /** A document has a new name, or was changed or saved. */
    void renamed(DocTab t) {
        strip.refresh();
        if (t != front) return;
        setTitle((t.dirty() ? "• " : "") + t.displayName() + " — " + Main.NAME);
        getRootPane().putClientProperty("Window.documentModified", t.dirty());
    }

    /** Takes a document out: it was closed, or goes to another window. The last one takes the window with it. */
    void removed(DocTab t) {
        int at = tabs.indexOf(t);
        if (at < 0) return;
        tabs.remove(t);
        if (tabs.isEmpty()) {
            setJMenuBar(null);
            deck.remove(t);
            WINDOWS.remove(this);
            dispose();
            return;
        }
        if (t == front) {
            front = null;
            select(tabs.get(Math.min(at, tabs.size() - 1)));
        }
        deck.remove(t);
        strip.refresh();
    }

    /** Moves a document to a new window, at a place on the screen if there is one. */
    void detach(DocTab t, Point where) {
        if (tabs.size() < 2) return;
        boolean max = settings.maximized;
        settings.maximized = false;
        EditorWindow w;
        try {
            w = new EditorWindow();
        } finally {
            settings.maximized = max;
        }
        if (where != null) w.setLocation(where.x - 120, Math.max(0, where.y - 20));
        t.hand(w, 0);
        w.setVisible(true);
        SwingUtilities.invokeLater(t::shown);
    }

    /** Brings the documents of every other window into this one. */
    void gather() {
        DocTab was = front;
        for (EditorWindow w : List.copyOf(WINDOWS)) if (w != this) for (DocTab t : w.tabs()) t.hand(this, tabs.size());
        if (was != null) select(was);
    }

    void closeOthers(DocTab keep) {
        List<DocTab> others = tabs().stream().filter(t -> t != keep).toList();
        for (DocTab t : others) if (!t.confirmClose()) return;
        others.forEach(DocTab::discard);
        select(keep);
    }

    /** Closes the window with every document in it. Nothing is closed if one of the questions about unsaved work is cancelled. */
    void close() {
        if (agreed()) tabs().forEach(DocTab::discard);
    }

    /** Asks about each document with unsaved work, showing it. False if the person pressed Cancel. */
    boolean agreed() {
        for (DocTab t : tabs()) if (!t.confirmClose()) return false;
        return true;
    }

    /** Keeps the window's size for next time. */
    void remember() {
        settings.maximized = (getExtendedState() & Frame.MAXIMIZED_BOTH) != 0;
        settings.save();
    }

    /** The window used last, or null. */
    static EditorWindow latest() {
        return WINDOWS.isEmpty() ? null : WINDOWS.getLast();
    }

    /** The window whose row of tabs is at this place on the screen, or null. */
    static EditorWindow stripAt(Point screen) {
        for (EditorWindow w : WINDOWS.reversed()) if (w.strip.isShowing() && new java.awt.Rectangle(w.strip.getLocationOnScreen(), w.strip.getSize()).contains(screen)) return w;
        return null;
    }

    int indexAt(Point screen) {
        return strip.indexAt(screen);
    }
}
