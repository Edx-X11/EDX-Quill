package io.github.edxx11.quill.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Find and replace: match case, whole words and regular expressions; every match highlighted, a count, and
 * replace one or all (all is one undo step).
 */
public final class FindBar extends JPanel {

    private final EditorPane editor;
    private final JTextField find = new JTextField(22);
    private final JTextField replace = new JTextField(18);
    private final JCheckBox matchCase = new JCheckBox("Match case");
    private final JCheckBox words = new JCheckBox("Whole words");
    private final JCheckBox regex = new JCheckBox("Regex");
    private final JLabel count = new JLabel(" ");
    private final JPanel replaceRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final List<int[]> matches = new ArrayList<>();
    private final List<Object> tags = new ArrayList<>();
    private final Highlighter.HighlightPainter all = new DefaultHighlighter.DefaultHighlightPainter(Icons.withAlpha(Theme.SUNSET, 70));
    private final Highlighter.HighlightPainter here = new DefaultHighlighter.DefaultHighlightPainter(Icons.withAlpha(Theme.SUNSET, 150));
    private int current = -1;
    private boolean stale = true;

    public FindBar(EditorPane editor) {
        this.editor = editor;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Theme.NIGHT2);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.NIGHT3),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row.setOpaque(false);
        row.add(label("Find"));
        row.add(find);
        row.add(button("Previous", () -> step(-1)));
        row.add(button("Next", () -> step(1)));
        for (JCheckBox c : new JCheckBox[]{matchCase, words, regex}) {
            c.setOpaque(false);
            c.setFocusable(false);
            c.addActionListener(e -> refresh(true));
            row.add(c);
        }
        count.setForeground(Theme.DIM);
        row.add(Box.createHorizontalStrut(8));
        row.add(count);
        row.add(Box.createHorizontalStrut(8));
        row.add(button("Close", this::close));
        add(row);
        replaceRow.setOpaque(false);
        replaceRow.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        replaceRow.add(label("Replace"));
        replaceRow.add(replace);
        replaceRow.add(button("Replace", this::replaceOne));
        replaceRow.add(button("Replace all", this::replaceAll));
        add(replaceRow);
        find.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh(true);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh(true);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        editor.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                stale = true;
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                stale = true;
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        KeyStroke esc = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(esc, "close");
        getActionMap().put("close", EditorPane.action(this::close));
        find.addActionListener(e -> step((e.getModifiers() & java.awt.event.ActionEvent.SHIFT_MASK) != 0 ? -1 : 1));
        replace.addActionListener(e -> replaceOne());
        setVisible(false);
    }

    private static JLabel label(String s) {
        JLabel l = new JLabel(s);
        l.setForeground(Theme.DIM);
        l.setPreferredSize(new Dimension(56, l.getPreferredSize().height));
        return l;
    }

    private static JButton button(String s, Runnable r) {
        JButton b = new JButton(s);
        b.setFocusable(false);
        b.setFont(Theme.ui(Font.PLAIN, 12));
        b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.NIGHT4), BorderFactory.createEmptyBorder(3, 10, 3, 10)));
        b.addActionListener(e -> r.run());
        return b;
    }

    /** Opens the bar, with replace showing or not, searching for the selection if there is a short one. */
    public void open(boolean withReplace) {
        replaceRow.setVisible(withReplace);
        String sel = editor.getSelectedText();
        if (sel != null && !sel.isEmpty() && !sel.contains("\n") && sel.length() < 200) {
            find.setText(sel);
        }
        setVisible(true);
        revalidate();
        find.requestFocusInWindow();
        find.selectAll();
        refresh(true);
    }

    public void close() {
        clearHighlights();
        setVisible(false);
        editor.requestFocusInWindow();
    }

    private Pattern pattern() {
        String q = find.getText();
        if (q.isEmpty()) return null;
        int flags = matchCase.isSelected() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        String body = regex.isSelected() ? q : Pattern.quote(q);
        if (words.isSelected()) body = "(?<![\\p{L}\\p{N}_])(?:" + body + ")(?![\\p{L}\\p{N}_])";
        return Pattern.compile(body, flags);
    }

    private void refresh(boolean keepPlace) {
        clearHighlights();
        matches.clear();
        stale = false;
        find.setForeground(Theme.INK);
        Pattern p;
        try {
            p = pattern();
        } catch (PatternSyntaxException e) {
            count.setText("Invalid pattern");
            find.setForeground(Theme.THUNDER);
            current = -1;
            return;
        }
        if (p == null) {
            count.setText(" ");
            current = -1;
            return;
        }
        String text;
        try {
            text = editor.getDocument().getText(0, editor.getDocument().getLength());
        } catch (BadLocationException e) {
            return;
        }
        Matcher m = p.matcher(text);
        while (m.find() && matches.size() < 50_000) {
            if (m.end() == m.start()) {
                if (m.end() >= text.length()) break;
                continue;   // empty matches find nothing useful
            }
            matches.add(new int[]{m.start(), m.end()});
        }
        Highlighter h = editor.getHighlighter();
        for (int[] mt : matches) {
            try {
                tags.add(h.addHighlight(mt[0], mt[1], all));
            } catch (BadLocationException ignored) {
                // gone
            }
        }
        current = -1;
        if (keepPlace && !matches.isEmpty()) {
            int caret = editor.getSelectionStart();
            for (int i = 0; i < matches.size(); i++) {
                if (matches.get(i)[0] >= caret) {
                    current = i;
                    break;
                }
            }
            if (current < 0) current = 0;
            show(current, false);
        }
        updateCount();
    }

    private void updateCount() {
        if (find.getText().isEmpty()) count.setText(" ");
        else if (matches.isEmpty()) count.setText("No matches");
        else count.setText((current + 1) + " of " + matches.size());
        count.setForeground(matches.isEmpty() && !find.getText().isEmpty() ? Theme.THUNDER : Theme.DIM);
    }

    private Object currentTag;

    private void show(int i, boolean select) {
        if (i < 0 || i >= matches.size()) return;
        int[] m = matches.get(i);
        try {
            if (currentTag != null) editor.getHighlighter().removeHighlight(currentTag);
            currentTag = editor.getHighlighter().addHighlight(m[0], m[1], here);
            var r = editor.modelToView2D(m[0]);
            if (r != null) editor.scrollRectToVisible(r.getBounds().union(new java.awt.Rectangle(r.getBounds().x, r.getBounds().y + 80, 1, 1)));
            if (select) editor.select(m[0], m[1]);
        } catch (BadLocationException ignored) {
            // gone
        }
    }

    public void step(int dir) {
        if (stale || matches.isEmpty()) refresh(true);
        if (matches.isEmpty()) {
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        current = Math.floorMod(current + dir, matches.size());
        show(current, true);
        updateCount();
    }

    private String replacement(int[] m) throws BadLocationException {
        if (!regex.isSelected()) return replace.getText();
        String found = editor.getDocument().getText(m[0], m[1] - m[0]);
        Matcher mm = pattern().matcher(found);
        return mm.matches() ? mm.replaceFirst(replace.getText()) : replace.getText();
    }

    private void replaceOne() {
        if (stale) refresh(true);
        if (current < 0 || current >= matches.size()) {
            step(1);
            return;
        }
        int[] m = matches.get(current);
        try {
            String rep = replacement(m);
            editor.beginGroup();
            try {
                editor.select(m[0], m[1]);
                editor.replaceSelection(rep);
            } finally {
                editor.endGroup();
            }
        } catch (BadLocationException | IllegalArgumentException | IndexOutOfBoundsException e) {
            count.setText("Couldn't replace: " + e.getMessage());
            return;
        }
        refresh(true);
        if (!matches.isEmpty()) show(current, true);
    }

    private void replaceAll() {
        refresh(false);
        if (matches.isEmpty()) return;
        int n = matches.size();
        editor.beginGroup();
        try {
            for (int i = matches.size() - 1; i >= 0; i--) {
                int[] m = matches.get(i);
                String rep = replacement(m);
                editor.select(m[0], m[1]);
                editor.replaceSelection(rep);
            }
        } catch (BadLocationException | IllegalArgumentException | IndexOutOfBoundsException e) {
            count.setText("Couldn't replace: " + e.getMessage());
            return;
        } finally {
            editor.endGroup();
        }
        refresh(false);
        count.setText("Replaced " + n);
        count.setForeground(Theme.CLEAR);
    }

    private void clearHighlights() {
        Highlighter h = editor.getHighlighter();
        for (Object t : tags) h.removeHighlight(t);
        tags.clear();
        if (currentTag != null) h.removeHighlight(currentTag);
        currentTag = null;
    }
}
