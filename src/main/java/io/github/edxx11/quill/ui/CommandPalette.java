package io.github.edxx11.quill.ui;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Ctrl+Shift+P: type a few letters of anything EDX Quill can do, then Enter. */
public final class CommandPalette {

    private CommandPalette() {
    }

    public static void show(Window owner, List<QAction> actions) {
        JDialog d = new JDialog(owner);
        d.setUndecorated(true);
        d.setModal(false);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.NIGHT2);
        root.setBorder(BorderFactory.createLineBorder(Theme.NIGHT4));
        JTextField query = new JTextField();
        query.setFont(Theme.ui(Font.PLAIN, 15));
        query.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.NIGHT4),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        query.setBackground(Theme.NIGHT2);
        DefaultListModel<QAction> model = new DefaultListModel<>();
        JList<QAction> list = new JList<>(model);
        list.setBackground(Theme.NIGHT2);
        list.setCellRenderer(new Row());
        list.setFixedCellHeight(30);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        scroll.getViewport().setBackground(Theme.NIGHT2);
        root.add(query, BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        d.setContentPane(root);
        Runnable filter = () -> {
            model.clear();
            String[] terms = query.getText().toLowerCase(Locale.ROOT).trim().split("\\s+");
            List<QAction> hits = new ArrayList<>();
            for (QAction a : actions) {
                if (!a.isEnabled()) continue;
                // every typed word must begin a word of the name or keywords: "ex" finds Export, not "text"
                String[] words = (a.name() + " " + a.keywords).toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
                boolean ok = true;
                for (String t : terms) {
                    if (t.isEmpty()) continue;
                    boolean found = false;
                    for (String w : words) if (w.startsWith(t)) found = true;
                    if (!found) ok = false;
                }
                if (ok) hits.add(a);
            }
            // names starting with what was typed first
            String q = query.getText().toLowerCase(Locale.ROOT).trim();
            hits.sort((x, y) -> Boolean.compare(!x.name().toLowerCase(Locale.ROOT).startsWith(q), !y.name().toLowerCase(Locale.ROOT).startsWith(q)));
            for (QAction a : hits) model.addElement(a);
            if (!model.isEmpty()) list.setSelectedIndex(0);
        };
        Runnable go = () -> {
            QAction a = list.getSelectedValue();
            d.dispose();
            if (a != null) javax.swing.SwingUtilities.invokeLater(a::run);
        };
        query.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filter.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filter.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        query.addActionListener(e -> go.run());
        query.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "down");
        query.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "up");
        query.getActionMap().put("down", EditorPane.action(() -> move(list, 1)));
        query.getActionMap().put("up", EditorPane.action(() -> move(list, -1)));
        root.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        root.getActionMap().put("close", EditorPane.action(d::dispose));
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() >= 1) go.run();
            }
        });
        d.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowLostFocus(WindowEvent e) {
                d.dispose();
            }
        });
        filter.run();
        d.setSize(new Dimension(560, 380));
        Point p = owner.getLocationOnScreen();
        d.setLocation(p.x + (owner.getWidth() - 560) / 2, p.y + 90);
        d.setVisible(true);
        query.requestFocusInWindow();
    }

    private static void move(JList<QAction> list, int by) {
        int n = list.getModel().getSize();
        if (n == 0) return;
        int i = Math.floorMod(list.getSelectedIndex() + by, n);
        list.setSelectedIndex(i);
        list.ensureIndexIsVisible(i);
    }

    private static final class Row extends JPanel implements ListCellRenderer<QAction> {
        private final JLabel name = new JLabel();
        private final JLabel key = new JLabel();

        Row() {
            super(new BorderLayout());
            setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
            name.setFont(Theme.ui(Font.PLAIN, 13));
            key.setFont(Theme.ui(Font.PLAIN, 12));
            add(name, BorderLayout.CENTER);
            add(key, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends QAction> list, QAction a, int index, boolean selected, boolean focus) {
            name.setText(a.name());
            name.setIcon((javax.swing.Icon) a.getValue(javax.swing.Action.SMALL_ICON));
            name.setIconTextGap(10);
            key.setText(QAction.keyText(a.key()));
            setBackground(selected ? Theme.NIGHT3 : Theme.NIGHT2);
            name.setForeground(selected ? Theme.BRIGHT : Theme.INK);
            key.setForeground(selected ? Theme.ROSE : Theme.FOG);
            return this;
        }
    }
}
