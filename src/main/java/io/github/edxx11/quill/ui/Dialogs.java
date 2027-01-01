package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.model.Doc;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.net.URI;
import java.util.List;
import java.util.Locale;

/** The small windows: document settings, insert table, link, shortcuts, about. */
public final class Dialogs {

    public static final String WIKI = "https://github.com/Edx-X11/EDX-Quill/wiki";
    public static final String HOME = "https://github.com/Edx-X11/EDX-Quill";

    private Dialogs() {
    }

    /** A Rose dialog with OK/Cancel. Returns true on OK. */
    static boolean ask(Component parent, String title, JComponent body, String ok) {
        Window owner = parent instanceof Window w ? w : javax.swing.SwingUtilities.getWindowAncestor(parent);
        JDialog d = new JDialog(owner, title, JDialog.ModalityType.APPLICATION_MODAL);
        boolean[] result = {false};
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.NIGHT2);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        body.setOpaque(false);
        root.add(body, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        JButton cancel = new JButton("Cancel");
        JButton yes = new JButton(ok);
        yes.setBackground(Theme.DEEP_ROSE);
        yes.setForeground(Theme.ON_ACCENT);
        cancel.addActionListener(e -> d.dispose());
        yes.addActionListener(e -> {
            result[0] = true;
            d.dispose();
        });
        buttons.add(cancel);
        buttons.add(yes);
        root.add(buttons, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.getRootPane().setDefaultButton(yes);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.pack();
        d.setResizable(false);
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
        return result[0];
    }

    private static JLabel label(String s) {
        JLabel l = new JLabel(s);
        l.setForeground(Theme.DIM);
        return l;
    }

    private static GridBagConstraints at(int x, int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.gridy = y;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 0, 4, 10);
        c.fill = x == 1 ? GridBagConstraints.HORIZONTAL : GridBagConstraints.NONE;
        c.weightx = x == 1 ? 1 : 0;
        return c;
    }

    private static JSpinner cm(double twips) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(Math.round(twips / 1440.0 * 2.54 * 100) / 100.0, 0.0, 10.0, 0.1));
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField().setColumns(4);
        return s;
    }

    private static int twips(JSpinner s) {
        return (int) Math.round(((Number) s.getValue()).doubleValue() / 2.54 * 1440);
    }

    private static JPanel row(Component... parts) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setOpaque(false);
        for (Component c : parts) p.add(c);
        return p;
    }

    /** Three boxes for the left, centre and right of a header or footer. */
    private static JTextField[] edge(String line) {
        String[] parts = line.split("\t", 3);
        JTextField[] f = new JTextField[3];
        for (int i = 0; i < 3; i++) f[i] = new JTextField(i < parts.length ? parts[i] : "", 11);
        return f;
    }

    private static String edge(JTextField[] f) {
        return f[0].getText().strip() + "\t" + f[1].getText().strip() + "\t" + f[2].getText().strip();
    }

    /** Title, author, paper, margins, header and footer. Returns the new settings, or null if cancelled. */
    public static Doc.Meta documentSettings(Component parent, Doc.Meta meta) {
        JPanel p = new JPanel(new GridBagLayout());
        JTextField title = new JTextField(meta.title(), 26);
        JTextField author = new JTextField(meta.author(), 26);
        javax.swing.JComboBox<String> size = new javax.swing.JComboBox<>();
        for (Doc.PageSize s : Doc.PageSize.values()) size.addItem(s.label);
        size.setSelectedIndex(meta.pageSize().ordinal());
        JRadioButton tall = new JRadioButton("Portrait", !meta.page().landscape());
        JRadioButton wide = new JRadioButton("Landscape", meta.page().landscape());
        ButtonGroup g = new ButtonGroup();
        g.add(tall);
        g.add(wide);
        tall.setOpaque(false);
        wide.setOpaque(false);
        JSpinner left = cm(meta.marginTwips());
        JSpinner right = cm(meta.right());
        JSpinner top = cm(meta.top());
        JSpinner bottom = cm(meta.bottom());
        JTextField[] header = edge(meta.page().header());
        JTextField[] footer = edge(meta.page().footer());
        String[] where = {"left", "centre", "right"};
        for (int i = 0; i < 3; i++) {
            header[i].getAccessibleContext().setAccessibleName("Header, " + where[i]);
            footer[i].getAccessibleContext().setAccessibleName("Footer, " + where[i]);
        }
        int y = 0;
        p.add(label("Title"), at(0, y));
        p.add(title, at(1, y++));
        p.add(label("Author"), at(0, y));
        p.add(author, at(1, y++));
        p.add(label("Paper"), at(0, y));
        p.add(size, at(1, y++));
        p.add(label("Direction"), at(0, y));
        p.add(row(tall, wide), at(1, y++));
        p.add(label("Margins (cm)"), at(0, y));
        p.add(row(label("Left"), left, label("Right"), right, label("Top"), top, label("Bottom"), bottom), at(1, y++));
        p.add(label("Header"), at(0, y));
        p.add(row(header), at(1, y++));
        p.add(label("Footer"), at(0, y));
        p.add(row(footer), at(1, y++));
        JButton numbers = new JButton("Page numbers");
        numbers.addActionListener(e -> footer[1].setText("{page}"));
        JButton of = new JButton("Page 1 of 9");
        of.addActionListener(e -> footer[1].setText("Page {page} of {pages}"));
        JButton none = new JButton("Clear both");
        none.addActionListener(e -> {
            for (JTextField f : header) f.setText("");
            for (JTextField f : footer) f.setText("");
        });
        p.add(row(numbers, of, none), at(1, y++));
        JLabel note = label("The three boxes are left, centre and right. {page}, {pages}, {title} and {date} fill themselves in.");
        note.setFont(Theme.ui(Font.PLAIN, 11));
        p.add(note, at(1, y));
        if (!ask(parent, "Page setup", p, "Save settings")) return null;
        return new Doc.Meta(title.getText().strip(), author.getText().strip(), Doc.PageSize.values()[size.getSelectedIndex()], twips(left),
                new Doc.Page(wide.isSelected(), twips(top), twips(right), twips(bottom), edge(header), edge(footer)));
    }

    /** A picture's size and description. Returns the changed picture, or null if cancelled. */
    static io.github.edxx11.quill.model.Picture picture(Component parent, io.github.edxx11.quill.model.Picture pic) {
        JPanel p = new JPanel(new GridBagLayout());
        double k = 2.54 / 72;
        JSpinner w = new JSpinner(new SpinnerNumberModel(Math.round(pic.width() * k * 100) / 100.0, 0.2, 55.0, 0.1));
        JSpinner h = new JSpinner(new SpinnerNumberModel(Math.round(pic.height() * k * 100) / 100.0, 0.2, 55.0, 0.1));
        javax.swing.JCheckBox keep = new javax.swing.JCheckBox("Keep its shape", true);
        keep.setOpaque(false);
        boolean[] busy = {false};
        double shape = pic.height() / (double) pic.width();
        javax.swing.event.ChangeListener link = e -> {
            if (busy[0] || !keep.isSelected()) return;
            busy[0] = true;
            if (e.getSource() == w) h.setValue(Math.min(55, Math.max(0.2, Math.round((Double) w.getValue() * shape * 100) / 100.0)));
            else w.setValue(Math.min(55, Math.max(0.2, Math.round((Double) h.getValue() / shape * 100) / 100.0)));
            busy[0] = false;
        };
        w.addChangeListener(link);
        h.addChangeListener(link);
        JTextField alt = new JTextField(pic.alt(), 30);
        p.add(label("Width (cm)"), at(0, 0));
        p.add(row(w, label("Height (cm)"), h, keep), at(1, 0));
        p.add(label("Description"), at(0, 1));
        p.add(alt, at(1, 1));
        JLabel tip = label("Read aloud by screen readers, and shown where the picture can't be.");
        tip.setFont(Theme.ui(Font.PLAIN, 11));
        p.add(tip, at(1, 2));
        if (!ask(parent, "Picture", p, "Save picture")) return null;
        return pic.sized((float) ((Double) w.getValue() / k), (float) ((Double) h.getValue() / k)).described(alt.getText());
    }

    /** Spacing and indents. Returns the new format, or null if cancelled. */
    static io.github.edxx11.quill.model.ParaFormat spacing(Component parent, io.github.edxx11.quill.model.ParaFormat f) {
        JPanel p = new JPanel(new GridBagLayout());
        String[] lines = {"The style's own", "Single", "1.15", "1.5", "Double", "2.5", "Triple"};
        float[] values = {0, 1, 1.15f, 1.5f, 2, 2.5f, 3};
        javax.swing.JComboBox<String> line = new javax.swing.JComboBox<>(lines);
        for (int i = 0; i < values.length; i++) if (Math.abs(values[i] - f.line()) < 0.02f) line.setSelectedIndex(i);
        JSpinner before = new JSpinner(new SpinnerNumberModel(Math.max(0, f.before()), 0.0, 200.0, 2.0));
        JSpinner after = new JSpinner(new SpinnerNumberModel(Math.max(0, f.after()), 0.0, 200.0, 2.0));
        javax.swing.JCheckBox own = new javax.swing.JCheckBox("As the style has it", f.before() < 0 && f.after() < 0);
        own.setOpaque(false);
        Runnable sync = () -> {
            before.setEnabled(!own.isSelected());
            after.setEnabled(!own.isSelected());
        };
        own.addActionListener(e -> sync.run());
        sync.run();
        double k = 2.54 / 72;
        JSpinner indent = new JSpinner(new SpinnerNumberModel(Math.round(f.indent() * k * 100) / 100.0, 0.0, 15.0, 0.25));
        JSpinner first = new JSpinner(new SpinnerNumberModel(Math.round(f.firstLine() * k * 100) / 100.0, -10.0, 10.0, 0.25));
        p.add(label("Line spacing"), at(0, 0));
        p.add(line, at(1, 0));
        p.add(label("Space (points)"), at(0, 1));
        p.add(row(label("Before"), before, label("After"), after, own), at(1, 1));
        p.add(label("Indent (cm)"), at(0, 2));
        p.add(row(label("Left"), indent, label("First line"), first), at(1, 2));
        JLabel tip = label("A first line below zero hangs out to the left, as in a bibliography.");
        tip.setFont(Theme.ui(Font.PLAIN, 11));
        p.add(tip, at(1, 3));
        if (!ask(parent, "Paragraph spacing", p, "Save spacing")) return null;
        double b = own.isSelected() ? -1 : ((Number) before.getValue()).doubleValue();
        double a = own.isSelected() ? -1 : ((Number) after.getValue()).doubleValue();
        return new io.github.edxx11.quill.model.ParaFormat(values[line.getSelectedIndex()], (float) b, (float) a,
                (float) (((Number) indent.getValue()).doubleValue() / k), (float) (((Number) first.getValue()).doubleValue() / k), f.checked());
    }

    /** Asks for columns: how many, how far apart, and whether there's a line between. Null if cancelled. */
    static io.github.edxx11.quill.model.Block.Columns columns(Component parent, io.github.edxx11.quill.model.Block.Columns now, boolean some) {
        JPanel p = new JPanel(new GridBagLayout());
        javax.swing.JComboBox<String> n = new javax.swing.JComboBox<>(new String[]{"One", "Two", "Three", "Four"});
        n.setSelectedIndex(now.count() - 1);
        JSpinner gap = cm(now.gap() * 20);
        javax.swing.JCheckBox line = new javax.swing.JCheckBox("A line between them", now.line());
        line.setOpaque(false);
        Runnable on = () -> {
            gap.setEnabled(n.getSelectedIndex() > 0);
            line.setEnabled(n.getSelectedIndex() > 0);
        };
        n.addActionListener(e -> on.run());
        on.run();
        p.add(label("Columns"), at(0, 0));
        p.add(n, at(1, 0));
        p.add(label("Space between (cm)"), at(0, 1));
        p.add(gap, at(1, 1));
        p.add(line, at(1, 2));
        GridBagConstraints c = at(0, 3);
        c.gridwidth = 2;
        p.add(label(some ? "For the paragraphs you selected." : "For this part of the document. To change only some paragraphs, select them first."), c);
        if (!ask(parent, "Columns", p, "Set columns")) return null;
        return new io.github.edxx11.quill.model.Block.Columns(n.getSelectedIndex() + 1, twips(gap) / 20f, line.isSelected());
    }

    /** Asks for a few lines of text. Returns null if cancelled. */
    static String words(Component parent, String title, String help, String now, String ok) {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        javax.swing.JTextArea t = new javax.swing.JTextArea(now, 5, 38);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setFont(Theme.ui(Font.PLAIN, 14));
        t.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        t.getAccessibleContext().setAccessibleName(title);
        // Tab moves on rather than typing a tab
        t.setFocusTraversalKeys(java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        t.setFocusTraversalKeys(java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        p.add(label(help), BorderLayout.NORTH);
        p.add(new JScrollPane(t), BorderLayout.CENTER);
        javax.swing.SwingUtilities.invokeLater(t::requestFocusInWindow);
        return ask(parent, title, p, ok) ? t.getText().strip() : null;
    }

    /** Asks for a table size: {rows, columns, 1 for a heading row}, or null. */
    public static int[] tableSize(Component parent) {
        JPanel p = new JPanel(new GridBagLayout());
        JSpinner rows = new JSpinner(new SpinnerNumberModel(3, 1, 200, 1));
        JSpinner cols = new JSpinner(new SpinnerNumberModel(3, 1, 20, 1));
        javax.swing.JCheckBox header = new javax.swing.JCheckBox("First row is a heading row", true);
        p.add(label("Rows"), at(0, 0));
        p.add(rows, at(1, 0));
        p.add(label("Columns"), at(0, 1));
        p.add(cols, at(1, 1));
        header.setOpaque(false);
        p.add(header, at(1, 3));
        JLabel tip = label("Right-click the table later to add rows, colour cells or sort it. Drag a column's edge to resize it.");
        tip.setFont(Theme.ui(Font.PLAIN, 11));
        p.add(tip, at(1, 2));
        if (!ask(parent, "Insert table", p, "Insert table")) return null;
        return new int[]{(Integer) rows.getValue(), (Integer) cols.getValue(), header.isSelected() ? 1 : 0};
    }

    /** Asks for a web address. Returns "" to remove the link, null if cancelled. */
    public static String link(Component parent, String current) {
        JPanel p = new JPanel(new GridBagLayout());
        JTextField url = new JTextField(current == null ? "https://" : current, 32);
        p.add(label("Address"), at(0, 0));
        p.add(url, at(1, 0));
        JLabel tip = label("Leave it empty to remove the link.");
        tip.setFont(Theme.ui(Font.PLAIN, 11));
        p.add(tip, at(1, 1));
        url.selectAll();
        if (!ask(parent, current == null ? "Add link" : "Edit link", p, "Save link")) return null;
        return normaliseUrl(url.getText());
    }

    /** "example.com" becomes "https://example.com"; an empty or bare "https://" means no link. */
    static String normaliseUrl(String s) {
        String u = s == null ? "" : s.strip();
        if (u.isEmpty() || u.equals("https://") || u.equals("http://")) return "";
        String lower = u.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) return u;
        if (u.contains("@") && !u.contains("/")) return "mailto:" + u;
        return "https://" + u;
    }

    public static void shortcuts(Component parent, List<QAction> actions) {
        StringBuilder sb = new StringBuilder("<html><body style='font-family:").append(Theme.UI_FONT)
                .append(";color:#f1dfe3;'><table cellpadding='3'>");
        for (QAction a : actions) {
            if (a.key() == null) continue;
            sb.append("<tr><td style='color:#e7a3ad;padding-right:18px'>").append(QAction.keyText(a.key()))
                    .append("</td><td>").append(a.name().replace("…", "")).append("</td></tr>");
        }
        sb.append("<tr><td style='color:#e7a3ad'>Tab / Shift+Tab</td><td>Indent or outdent a list item</td></tr>")
                .append("<tr><td style='color:#e7a3ad'># ## ### then space</td><td>Heading 1, 2 or 3</td></tr>")
                .append("<tr><td style='color:#e7a3ad'>- or * then space</td><td>Bulleted list</td></tr>")
                .append("<tr><td style='color:#e7a3ad'>1. then space</td><td>Numbered list</td></tr>")
                .append("<tr><td style='color:#e7a3ad'>&gt; then space</td><td>Quote</td></tr>")
                .append("</table></body></html>");
        JLabel l = new JLabel(sb.toString());
        JScrollPane s = new JScrollPane(l);
        s.setPreferredSize(new java.awt.Dimension(520, 460));
        s.getViewport().setBackground(Theme.NIGHT2);
        s.setBorder(BorderFactory.createEmptyBorder());
        JPanel p = new JPanel(new BorderLayout());
        p.add(s);
        ask(parent, "Keyboard shortcuts", p, "Close");
    }

    public static void about(Component parent) {
        JPanel p = new JPanel(new BorderLayout(18, 0));
        Image icon = Icons.appIcon(96);
        p.add(new JLabel(new javax.swing.ImageIcon(icon)), BorderLayout.WEST);
        JLabel text = new JLabel("<html><div style='font-family:" + Theme.UI_FONT + ";color:#f1dfe3;width:300px'>"
                + "<div style='font-size:20px;color:#e7a3ad'><b>" + Main.NAME + "</b></div>"
                + "<div style='color:#b9a0a7'>Version " + Main.VERSION + "</div><br>"
                + "A document editor by EDX. Opens and saves Word and OpenDocument files, exports PDF and web pages, "
                + "and backs up to Google Drive, OneDrive, Dropbox and iCloud Drive.<br><br>"
                + "Themed with E_DX Rose. Free and open source under the MIT licence. English spelling from SCOWL, copyright 2000–2011 Kevin Atkinson.<br><br>"
                + "<span style='color:#b9a0a7'>Java " + Runtime.version().feature() + " · " + System.getProperty("os.name") + "</span>"
                + "</div></html>");
        p.add(text, BorderLayout.CENTER);
        JPanel links = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 8));
        links.setOpaque(false);
        JButton wiki = new JButton("Open the wiki");
        wiki.addActionListener(e -> browse(WIKI));
        links.add(wiki);
        p.add(links, BorderLayout.SOUTH);
        ask(parent, "About " + Main.NAME, p, "Close");
    }

    static void browse(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Exception e) {
            // fall through to showing the address
        }
        JOptionPane.showMessageDialog(null, "Open this address in your browser:\n" + url, Main.NAME, JOptionPane.INFORMATION_MESSAGE);
    }
}
