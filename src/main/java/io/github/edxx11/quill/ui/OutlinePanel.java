package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Style;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.Timer;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** The left drawer: every title and heading, indented by level. Click one to go there. */
public final class OutlinePanel extends JPanel {

    private record Entry(String text, int level, int offset) {
    }

    private final EditorPane editor;
    private final DefaultListModel<Entry> model = new DefaultListModel<>();
    private final JList<Entry> list = new JList<>(model);
    private final JLabel empty = new JLabel("<html><div style='width:150px'>Headings show up here. Use the style menu, or type # and a space at the start of a line.</div></html>");
    private final Timer refresh;

    public OutlinePanel(EditorPane editor) {
        super(new BorderLayout());
        this.editor = editor;
        setBackground(Theme.NIGHT1);
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.NIGHT3));
        setPreferredSize(new Dimension(230, 100));
        JLabel title = new JLabel("Outline");
        title.setFont(Theme.ui(Font.BOLD, 12));
        title.setForeground(Theme.ROSE);
        title.setBorder(BorderFactory.createEmptyBorder(12, 14, 8, 14));
        add(title, BorderLayout.NORTH);
        list.setBackground(Theme.NIGHT1);
        list.setCellRenderer(new Row());
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int i = list.locationToIndex(e.getPoint());
                if (i >= 0 && list.getCellBounds(i, i).contains(e.getPoint())) go(model.get(i));
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        scroll.getViewport().setBackground(Theme.NIGHT1);
        add(scroll, BorderLayout.CENTER);
        empty.setForeground(Theme.FOG);
        empty.setFont(Theme.ui(Font.PLAIN, 12));
        empty.setBorder(BorderFactory.createEmptyBorder(4, 14, 4, 14));
        empty.setVerticalAlignment(JLabel.TOP);
        refresh = new Timer(450, e -> rebuild());
        refresh.setRepeats(false);
        rebuild();
    }

    /** Asks for a rebuild shortly (typing restarts the wait). */
    public void changed() {
        refresh.restart();
    }

    public void rebuild() {
        QuillDocument doc = editor.quillDocument();
        Element root = doc.getDefaultRootElement();
        model.clear();
        for (int i = 0; i < root.getElementCount() && model.size() < 2000; i++) {
            Element p = root.getElement(i);
            Style s = Look.styleOf(p.getAttributes());
            if (!s.isHeading()) continue;
            try {
                String text = doc.getText(p.getStartOffset(), p.getEndOffset() - p.getStartOffset()).strip();
                if (!text.isEmpty()) model.addElement(new Entry(text, s.outlineLevel(), p.getStartOffset()));
            } catch (BadLocationException ignored) {
                // changed while reading
            }
        }
        Component c = ((BorderLayout) getLayout()).getLayoutComponent(BorderLayout.SOUTH);
        if (model.isEmpty() && c == null) add(empty, BorderLayout.SOUTH);
        if (!model.isEmpty() && c != null) remove(c);
        revalidate();
        repaint();
    }

    private void go(Entry e) {
        try {
            int pos = Math.min(e.offset(), editor.getDocument().getLength());
            editor.setCaretPosition(pos);
            var r = editor.modelToView2D(pos);
            if (r != null) {
                java.awt.Rectangle b = r.getBounds();
                java.awt.Rectangle visible = editor.getVisibleRect();
                editor.scrollRectToVisible(new java.awt.Rectangle(b.x, b.y, 1, Math.max(visible.height - 40, b.height)));
            }
            editor.requestFocusInWindow();
        } catch (BadLocationException ignored) {
            // document changed
        }
    }

    private static final class Row extends JLabel implements ListCellRenderer<Entry> {
        Row() {
            setOpaque(true);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Entry> list, Entry e, int index, boolean selected, boolean focus) {
            String t = e.text().length() > 60 ? e.text().substring(0, 57) + "..." : e.text();
            setText(t);
            setToolTipText(e.text());
            setFont(Theme.ui(e.level() <= 1 ? Font.BOLD : Font.PLAIN, e.level() == 0 ? 13 : 12));
            setForeground(e.level() <= 1 ? Theme.INK : Theme.DIM);
            setBackground(selected ? Theme.NIGHT3 : Theme.NIGHT1);
            setBorder(BorderFactory.createEmptyBorder(5, 14 + Math.max(0, e.level() - 1) * 14, 5, 10));
            return this;
        }
    }
}
