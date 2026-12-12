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

    /** Title, author, page size and margins. Returns the new settings, or null if cancelled. */
    public static Doc.Meta documentSettings(Component parent, Doc.Meta meta) {
        JPanel p = new JPanel(new GridBagLayout());
        JTextField title = new JTextField(meta.title(), 26);
        JTextField author = new JTextField(meta.author(), 26);
        JRadioButton a4 = new JRadioButton("A4 (210 × 297 mm)", meta.pageSize() == Doc.PageSize.A4);
        JRadioButton letter = new JRadioButton("Letter (8.5 × 11 in)", meta.pageSize() == Doc.PageSize.LETTER);
        ButtonGroup g = new ButtonGroup();
        g.add(a4);
        g.add(letter);
        a4.setOpaque(false);
        letter.setOpaque(false);
        JPanel sizes = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        sizes.setOpaque(false);
        sizes.add(a4);
        sizes.add(letter);
        double cm = Math.round(meta.marginTwips() / 1440.0 * 2.54 * 100) / 100.0;
        JSpinner margin = new JSpinner(new SpinnerNumberModel(cm, 0.0, 10.0, 0.1));
        p.add(label("Title"), at(0, 0));
        p.add(title, at(1, 0));
        p.add(label("Author"), at(0, 1));
        p.add(author, at(1, 1));
        p.add(label("Page size"), at(0, 2));
        p.add(sizes, at(1, 2));
        p.add(label("Margins (cm)"), at(0, 3));
        p.add(margin, at(1, 3));
        JLabel note = label("Title and author are saved in the file's properties.");
        note.setFont(Theme.ui(Font.PLAIN, 11));
        GridBagConstraints c = at(1, 4);
        p.add(note, c);
        if (!ask(parent, "Document settings", p, "Save settings")) return null;
        int twips = (int) Math.round(((Number) margin.getValue()).doubleValue() / 2.54 * 1440);
        return new Doc.Meta(title.getText().strip(), author.getText().strip(), letter.isSelected() ? Doc.PageSize.LETTER : Doc.PageSize.A4, twips);
    }

    /** Asks for a table size: {rows, columns}, or null. */
    public static int[] tableSize(Component parent) {
        JPanel p = new JPanel(new GridBagLayout());
        JSpinner rows = new JSpinner(new SpinnerNumberModel(3, 1, 200, 1));
        JSpinner cols = new JSpinner(new SpinnerNumberModel(3, 1, 20, 1));
        p.add(label("Rows"), at(0, 0));
        p.add(rows, at(1, 0));
        p.add(label("Columns"), at(0, 1));
        p.add(cols, at(1, 1));
        JLabel tip = label("Right-click the table later to add or remove rows and columns.");
        tip.setFont(Theme.ui(Font.PLAIN, 11));
        p.add(tip, at(1, 2));
        if (!ask(parent, "Insert table", p, "Insert table")) return null;
        return new int[]{(Integer) rows.getValue(), (Integer) cols.getValue()};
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
                + "A document editor by EDX. Opens Word (.docx and .doc), text and JSON files, "
                + "saves Word, text and JSON, and packs documents into RBI crates.<br><br>"
                + "Themed with E_DX Rose. Free and open source under the MIT licence.<br><br>"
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
