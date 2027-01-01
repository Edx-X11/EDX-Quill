package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.math.Setting;
import io.github.edxx11.quill.math.Tex;
import io.github.edxx11.quill.model.Formula;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.undo.UndoManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

/** Writing an equation: type it, or build it with the buttons, and see it as it will look. */
final class FormulaDialog {

    /** Buttons by group: what each shows, and what it types. A # is where the selected text goes, or the caret. */
    private static final String[][] GROUPS = {
            {"Build", "\\frac{a}{b}|\\frac{#}{}", "x^n|^{#}", "x_n|_{#}", "x_n^m|_{#}^{}", "\\sqrt{x}|\\sqrt{#}", "\\sqrt[n]{x}|\\sqrt[#]{}", "\\left(x\\right)|\\left(#\\right)", "\\left[x\\right]|\\left[#\\right]",
                    "\\left\\{x\\right\\}|\\left\\{#\\right\\}", "\\left|x\\right||\\left|#\\right|", "\\sum_i^n|\\sum_{#}^{}", "\\prod_i^n|\\prod_{#}^{}", "\\int_a^b|\\int_{#}^{}", "\\oint|\\oint", "\\lim_{x}|\\lim_{#}", "\\sin|\\sin #", "\\cos|\\cos #", "\\log_n|\\log_{#}", "\\ln|\\ln #",
                    "\\binom{n}{k}|\\binom{#}{}", "\\begin{pmatrix}a&b\\\\c&d\\end{pmatrix}|\\begin{pmatrix} # & \\\\  &  \\end{pmatrix}", "\\begin{cases}a\\\\b\\end{cases}|\\begin{cases} # & \\text{if } \\\\  & \\text{otherwise} \\end{cases}",
                    "\\begin{aligned}a&=b\\\\&=c\\end{aligned}|\\begin{aligned} # &=  \\\\  &=  \\end{aligned}", "\\vec{a}|\\vec{#}", "\\hat{a}|\\hat{#}", "\\overline{a}|\\overline{#}", "\\dot{a}|\\dot{#}", "\\text{abc}|\\text{#}"},
            {"Signs", "\\pm", "\\times", "\\div", "\\cdot", "\\neq", "\\approx", "\\equiv", "\\leq", "\\geq", "\\ll", "\\gg", "\\propto", "\\sim", "\\infty", "\\partial", "\\nabla", "\\degree", "\\angle", "\\perp", "\\parallel", "\\in", "\\notin", "\\subset", "\\subseteq", "\\cup", "\\cap", "\\emptyset",
                    "\\forall", "\\exists", "\\neg", "\\land", "\\lor", "\\therefore", "\\ldots", "\\cdots", "\\hbar", "\\mathbb{R}", "\\mathbb{N}", "\\mathbb{Z}", "\\mathbb{Q}", "\\mathbb{C}"},
            {"Greek", "\\alpha", "\\beta", "\\gamma", "\\delta", "\\varepsilon", "\\zeta", "\\eta", "\\theta", "\\iota", "\\kappa", "\\lambda", "\\mu", "\\nu", "\\xi", "\\pi", "\\rho", "\\sigma", "\\tau", "\\phi", "\\varphi", "\\chi", "\\psi", "\\omega",
                    "\\Gamma", "\\Delta", "\\Theta", "\\Lambda", "\\Xi", "\\Pi", "\\Sigma", "\\Phi", "\\Psi", "\\Omega"},
            {"Arrows", "\\to", "\\leftarrow", "\\leftrightarrow", "\\Rightarrow", "\\Leftarrow", "\\Leftrightarrow", "\\mapsto", "\\uparrow", "\\downarrow", "\\longrightarrow", "\\implies", "\\iff", "\\rightleftharpoons", "\\nearrow", "\\searrow"}};

    private final JTextArea type = new JTextArea(3, 40);
    private final JLabel wrong = new JLabel(" ");
    private final JCheckBox own;
    private final Preview preview = new Preview();

    private FormulaDialog(Formula now) {
        own = new JCheckBox("On a line of its own, set larger", now != null && now.display());
        own.setOpaque(false);
        type.setText(now == null ? "" : now.tex());
    }

    /** Asks for an equation, starting from {@code now} (null for a new one). Returns null if cancelled or left empty. */
    static Formula ask(Component parent, Formula now, boolean display) {
        FormulaDialog d = new FormulaDialog(now);
        if (now == null) d.own.setSelected(display);
        JPanel body = d.body();
        SwingUtilities.invokeLater(d.type::requestFocusInWindow);
        if (!Dialogs.ask(parent, now == null ? "New equation" : "Equation", body, now == null ? "Add equation" : "Save equation")) return null;
        String tex = Tex.trim(Tex.trim(d.type.getText()).replaceFirst("^\\$\\$?(.*?)\\$?\\$$", "$1"));
        if (tex.isEmpty()) return null;
        // Word's own version stays only as long as nothing changed
        if (now != null && tex.equals(now.tex())) return new Formula(tex, d.own.isSelected(), now.word());
        return new Formula(tex, d.own.isSelected());
    }

    private JPanel body() {
        type.setLineWrap(true);
        type.setWrapStyleWord(true);
        type.setFont(new Font(Theme.MONO_FONT, Font.PLAIN, 15));
        type.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        type.getAccessibleContext().setAccessibleName("Equation, as LaTeX");
        type.setFocusTraversalKeys(java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        type.setFocusTraversalKeys(java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        UndoManager undo = new UndoManager();
        type.getDocument().addUndoableEditListener(undo);
        on(KeyStroke.getKeyStroke(KeyEvent.VK_Z, EditorPane.menuMask()), () -> {
            if (undo.canUndo()) undo.undo();
        });
        on(KeyStroke.getKeyStroke(KeyEvent.VK_Y, EditorPane.menuMask()), () -> {
            if (undo.canRedo()) undo.redo();
        });
        on(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), () -> SwingUtilities.getRootPane(type).getDefaultButton().doClick());
        type.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                check();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                check();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                check();
            }
        });
        own.addActionListener(e -> check());

        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        for (JComponent c : new JComponent[]{preview, palette(), new JScrollPane(type), wrong, own}) {
            c.setAlignmentX(0);
            p.add(c);
            p.add(Box.createVerticalStrut(c == wrong ? 4 : 10));
        }
        wrong.setFont(Theme.ui(Font.PLAIN, 12));
        check();
        return p;
    }

    private void on(KeyStroke k, Runnable r) {
        type.getInputMap().put(k, k.toString());
        type.getActionMap().put(k.toString(), new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    private void check() {
        String s = type.getText();
        preview.show(s, own.isSelected());
        String say = s.isBlank() ? "Use the buttons, or type LaTeX: x^2, \\frac{a}{b}, \\sqrt{x}, \\alpha" : " ";
        Color c = Theme.DIM;
        try {
            Tex.parse(s);
        } catch (Tex.Problem e) {
            say = e.getMessage();
            c = Theme.SUNSET;
        }
        wrong.setText(say);
        wrong.setForeground(c);
    }

    private JPanel palette() {
        CardLayout cards = new CardLayout();
        JPanel deck = new JPanel(cards);
        deck.setOpaque(false);
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        tabs.setOpaque(false);
        ButtonGroup g = new ButtonGroup();
        for (String[] group : GROUPS) {
            JToggleButton t = new JToggleButton(group[0]);
            t.setFont(Theme.ui(Font.PLAIN, 12));
            t.setFocusable(false);
            t.addActionListener(e -> cards.show(deck, group[0]));
            g.add(t);
            tabs.add(t);
            if (g.getButtonCount() == 1) t.setSelected(true);
            JPanel grid = new JPanel(new GridLayout(0, 14, 2, 2));
            grid.setOpaque(false);
            for (int i = 1; i < group.length; i++) {
                int cut = -1;
                // the | of |x| is part of what's shown: what's typed comes after the one followed by \ ^ or _
                String shows = group[i];
                String types = shows;
                for (int k = group[i].indexOf('|'); k >= 0 && k < group[i].length() - 1; k = group[i].indexOf('|', k + 1)) {
                    if ("\\^_".indexOf(group[i].charAt(k + 1)) >= 0 && !group[i].startsWith("\\right", k + 1)) {
                        cut = k;
                        break;
                    }
                }
                if (cut >= 0) {
                    shows = group[i].substring(0, cut);
                    types = group[i].substring(cut + 1);
                }
                grid.add(button(shows, types));
            }
            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            top.add(grid, BorderLayout.NORTH);
            deck.add(top, group[0]);
        }
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.add(tabs, BorderLayout.NORTH);
        p.add(deck, BorderLayout.CENTER);
        return p;
    }

    private JButton button(String shows, String types) {
        JButton b = new JButton(new Drawn(shows));
        b.setPreferredSize(new Dimension(46, 38));
        b.setMargin(new java.awt.Insets(0, 0, 0, 0));
        b.setFocusable(false);
        b.setToolTipText(types.replace("#", ""));
        b.getAccessibleContext().setAccessibleName(types.replace("#", ""));
        b.addActionListener(e -> insert(types));
        return b;
    }

    private void insert(String types) {
        String sel = type.getSelectedText() == null ? "" : type.getSelectedText();
        int from = type.getSelectionStart();
        int hole = types.indexOf('#');
        String s = hole < 0 ? types : types.substring(0, hole) + sel + types.substring(hole + 1);
        // a name needs a gap before a letter that follows, and ^ goes straight on what's before it
        if (hole < 0 && Character.isLetter(s.charAt(s.length() - 1))) s += " ";
        type.replaceSelection(s);
        int caret = from + s.length();
        if (hole >= 0) {
            int next = s.indexOf("{}", hole);
            caret = sel.isEmpty() ? from + hole : next >= 0 ? from + next + 1 : from + s.length();
        }
        type.setCaretPosition(Math.min(caret, type.getDocument().getLength()));
        type.requestFocusInWindow();
    }

    private static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    /** A small equation on a button. */
    private record Drawn(String tex) implements Icon {
        @Override
        public int getIconWidth() {
            return 42;
        }

        @Override
        public int getIconHeight() {
            return 34;
        }

        @Override
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            Graphics2D g = (Graphics2D) g0.create();
            smooth(g);
            g.setColor(Theme.INK);
            var tree = Tex.read(tex);
            Setting s = new Setting(tree, 15, false, false);
            double k = Math.min(1, Math.min(38 / s.width(), 30 / (s.ascent() + s.descent())));
            if (k < 1) s = new Setting(tree, (float) (15 * k), false, false);
            s.draw(g, x + (42 - s.width()) / 2, y + (34 - s.ascent() - s.descent()) / 2 + s.ascent());
            g.dispose();
        }
    }

    private static final class Preview extends JLabel {
        private String tex = "";
        private boolean display;

        Preview() {
            setPreferredSize(new Dimension(670, 130));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
            getAccessibleContext().setAccessibleName("How it will look");
        }

        void show(String tex, boolean display) {
            this.tex = tex;
            this.display = display;
            getAccessibleContext().setAccessibleDescription(Tex.plain(Tex.read(tex)));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            smooth(g);
            Theme.Paper paper = Settings.get().paper;
            g.setColor(paper.page);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            g.setColor(paper.text);
            var tree = Tex.read(tex);
            Setting s = new Setting(tree, 26, display, true);
            double k = Math.min(1, Math.min((getWidth() - 40) / Math.max(1, s.width()), (getHeight() - 20) / Math.max(1, s.ascent() + s.descent())));
            if (k < 1) s = new Setting(tree, (float) (26 * k), display, true);
            s.draw(g, (getWidth() - s.width()) / 2, (getHeight() - s.ascent() - s.descent()) / 2 + s.ascent());
            g.dispose();
        }
    }
}
