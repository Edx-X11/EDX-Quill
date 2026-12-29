package io.github.edxx11.quill.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;

/** A grid of colours to pick from, with a box for any other as a hex code. */
final class ColorPicker {

    /** Greys, then the Rose colours, then a spread of hues from strong to pale. */
    private static final String[] COLORS = {
            "000000", "434343", "666666", "999999", "B7B7B7", "D9D9D9", "F3F3F3", "FFFFFF",
            "8E3B4F", "A8475B", "C46B78", "E7A3AD", "F3C1C9", "FBF3F5", "2B1A22", "160C12",
            "C00000", "E06C1F", "BF9000", "38761D", "0B7A75", "1155CC", "5B2A9D", "A61C6B",
            "FF0000", "FF9900", "FFD966", "6AA84F", "45B8AC", "4A86E8", "8E7CC3", "D5589A",
            "F4CCCC", "FCE5CD", "FFF2CC", "D9EAD3", "D0EDEA", "CFE2F3", "D9D2E9", "F4D6E6"};
    /** The five highlighters Word also knows by name. */
    static final String[] HIGHLIGHTS = {"FFFF00", "00FF00", "00FFFF", "FF00FF", "F3C1C9", "FFE599", "B6D7A8", "9FC5E8"};

    private ColorPicker() {
    }

    /** Asks for a colour. Returns six hex digits, "" for none, or null if cancelled. */
    static String ask(Component parent, String title, String current, boolean fills) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog d = new JDialog(owner, title, JDialog.ModalityType.APPLICATION_MODAL);
        String[] picked = {null};
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Theme.NIGHT2);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.setOpaque(false);
        JButton none = new JButton(fills ? "No colour" : "Automatic (the style's colour)");
        none.addActionListener(e -> {
            picked[0] = "";
            d.dispose();
        });
        top.add(none, BorderLayout.NORTH);
        if (fills) top.add(swatches(HIGHLIGHTS, current, picked, d), BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);
        root.add(swatches(COLORS, current, picked, d), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        bottom.setOpaque(false);
        JLabel l = new JLabel("Hex code");
        l.setForeground(Theme.DIM);
        JTextField hex = new JTextField(current == null ? "#" : "#" + current, 8);
        hex.getAccessibleContext().setAccessibleName("Hex colour code");
        JButton use = new JButton("Use this colour");
        use.addActionListener(e -> {
            String h = io.github.edxx11.quill.model.Run.hex(hex.getText());
            if (h == null) {
                l.setText("Six digits, like #E7A3AD");
                hex.requestFocusInWindow();
                hex.selectAll();
                d.pack();
                return;
            }
            picked[0] = h;
            d.dispose();
        });
        hex.addActionListener(e -> use.doClick());
        bottom.add(l);
        bottom.add(hex);
        bottom.add(use);
        root.add(bottom, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), javax.swing.KeyStroke.getKeyStroke("ESCAPE"), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.pack();
        d.setResizable(false);
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
        return picked[0];
    }

    private static JPanel swatches(String[] colors, String current, String[] picked, JDialog d) {
        JPanel p = new JPanel(new GridLayout(0, 8, 5, 5));
        p.setOpaque(false);
        for (String c : colors) {
            JButton b = new JButton();
            Color color = Look.rgb(c);
            b.setBackground(color);
            b.setOpaque(true);
            b.setPreferredSize(new Dimension(30, 26));
            b.setFont(Theme.ui(Font.PLAIN, 10));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.setBorder(BorderFactory.createLineBorder(c.equals(current) ? Theme.BRIGHT : Theme.NIGHT4, c.equals(current) ? 3 : 1));
            b.setToolTipText("#" + c);
            b.getAccessibleContext().setAccessibleName("Colour " + c);
            b.addActionListener(e -> {
                picked[0] = c;
                d.dispose();
            });
            p.add(b);
        }
        return p;
    }
}
