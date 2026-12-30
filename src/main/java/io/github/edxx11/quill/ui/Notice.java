package io.github.edxx11.quill.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;

/** A strip above the page that says something about the document and offers what to do, without getting in the way. */
final class Notice extends JPanel {

    private final JLabel text = new JLabel();
    private final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));

    /** A button on the strip. */
    record Choice(String label, Runnable run) {
    }

    Notice() {
        super(new BorderLayout(12, 0));
        setVisible(false);
        buttons.setOpaque(false);
        add(text, BorderLayout.CENTER);
        add(buttons, BorderLayout.EAST);
    }

    void say(String s, List<Choice> choices) {
        setBackground(Theme.NIGHT3);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.DEEP_ROSE), BorderFactory.createEmptyBorder(8, 14, 8, 10)));
        text.setForeground(Theme.INK);
        text.setText("<html>" + s.replace("&", "&amp;").replace("<", "&lt;") + "</html>");   // names in it come from the file
        text.getAccessibleContext().setAccessibleName(s);
        buttons.removeAll();
        for (Choice c : choices) button(c.label(), c.run());
        button("Close", () -> setVisible(false));
        setVisible(true);
        revalidate();
        repaint();
    }

    private void button(String label, Runnable r) {
        JButton b = new JButton(label);
        b.setFocusable(false);
        b.addActionListener(e -> r.run());
        buttons.add(b);
    }
}
