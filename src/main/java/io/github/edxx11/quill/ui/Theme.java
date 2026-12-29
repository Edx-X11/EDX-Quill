package io.github.edxx11.quill.ui;

import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * E_DX Rose (https://github.com/Edx-X11/E_DX-Rose): the palette, the fonts EDX Quill uses, and the Swing look built
 * from them, in its dark version or Rose Dawn, the light one. The page itself can be Night (or Blush) paper or White paper.
 */
public final class Theme {

    // The palette in use: E_DX Rose (dark) or E_DX Rose Dawn (light). use() fills these in before any window
    // is made, so every part of the editor follows the theme chosen in View → Theme.
    // Night: backgrounds
    public static Color NIGHT0, NIGHT1, NIGHT2, NIGHT3, NIGHT4;
    // Petal: text
    public static Color FOG, DIM, INK, BRIGHT;
    // Bloom: accents
    public static Color DEEP_ROSE, ROSE, BLUSH;
    // Weather: signals
    public static Color STORM, THUNDER, SUNSET, CLEAR, MIST;
    /** Text on a Deep Rose button: the bright petal on dark, white on Rose Dawn. */
    public static Color ON_ACCENT;
    /** True while Rose Dawn (the light theme) is in use. */
    public static boolean light;

    /** The two palettes, same order as the fields above. */
    private static final String[] DARK = {"#0f080c", "#160c12", "#24131b", "#331a26", "#4a2735", "#9e8c99", "#b9a0a7", "#f1dfe3", "#fff4f6",
            "#c46b78", "#e7a3ad", "#f3c1c9", "#c45478", "#ec7a98", "#f0a359", "#8fd6a5", "#78c2c0"};
    private static final String[] DAWN = {"#efe2e5", "#fbf4f5", "#f5e9ec", "#ecd9de", "#dcc0c7", "#725a68", "#5c4452", "#3a2430", "#22121a",
            "#933f53", "#9e475c", "#8a3449", "#b0365e", "#ae3249", "#8d520d", "#26704a", "#24706e"};

    /** Which theme to use: follow the computer's light or dark setting, or always one of them. */
    public enum Mode {
        AUTO("Match the system"), DARK("E_DX Rose (dark)"), DAWN("Rose Dawn (light)");

        public final String label;

        Mode(String label) {
            this.label = label;
        }

        /** True if this mode means the light theme on this computer right now. */
        public boolean isLight() {
            return this == DAWN || this == AUTO && SystemTheme.prefersLight();
        }
    }

    static {
        use(false);
    }

    /** Switches the palette. Call before any window is made: colours already on screen keep the old theme. */
    public static void use(boolean dawn) {
        String[] h = dawn ? DAWN : DARK;
        light = dawn;
        NIGHT0 = hex(h[0]); NIGHT1 = hex(h[1]); NIGHT2 = hex(h[2]); NIGHT3 = hex(h[3]); NIGHT4 = hex(h[4]);
        FOG = hex(h[5]); DIM = hex(h[6]); INK = hex(h[7]); BRIGHT = hex(h[8]);
        DEEP_ROSE = hex(h[9]); ROSE = hex(h[10]); BLUSH = hex(h[11]);
        STORM = hex(h[12]); THUNDER = hex(h[13]); SUNSET = hex(h[14]); CLEAR = hex(h[15]); MIST = hex(h[16]);
        ON_ACCENT = dawn ? Color.WHITE : BRIGHT;
        for (Paper p : Paper.values()) p.refresh();
    }

    /** The two page looks. Night paper follows the theme (Blush paper on Rose Dawn); White paper is always white. */
    public enum Paper {
        NIGHT, WHITE;

        public String label;
        public Color backdrop;
        public Color page;
        public Color text;
        public Color heading;
        public Color link;
        public Color quoteBar;
        public Color codeBackground;
        public Color rule;
        public Color faint;

        void refresh() {
            if (this == NIGHT) {
                set(light ? "Blush paper" : "Night paper", NIGHT0, NIGHT2, INK, ROSE, BLUSH, DEEP_ROSE, NIGHT3, NIGHT4, FOG);
            } else {
                set("White paper", NIGHT1, hex("#fffbfa"), hex("#2b1a22"), hex("#a8475b"), hex("#a8476b"), light ? hex("#c46b78") : ROSE, hex("#f6ecee"), hex("#d9c4ca"), hex("#8c7480"));
            }
        }

        private void set(String label, Color backdrop, Color page, Color text, Color heading, Color link, Color quoteBar,
                         Color codeBackground, Color rule, Color faint) {
            this.label = label;
            this.backdrop = backdrop;
            this.page = page;
            this.text = text;
            this.heading = heading;
            this.link = link;
            this.quoteBar = quoteBar;
            this.codeBackground = codeBackground;
            this.rule = rule;
            this.faint = faint;
        }
    }

    private static final Set<String> FAMILIES = new HashSet<>();
    public static final String UI_FONT;
    public static final String BODY_FONT;
    public static final String HEADING_FONT;
    public static final String MONO_FONT;

    static {
        try {
            FAMILIES.addAll(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        } catch (RuntimeException | Error e) {
            // headless or no fonts: logical fonts below
        }
        UI_FONT = pick("Segoe UI", "Inter", "Noto Sans", "Cantarell", "Ubuntu", "DejaVu Sans", "SansSerif");
        BODY_FONT = pick("Calibri", "Carlito", "Aptos", "Noto Sans", "Liberation Sans", "DejaVu Sans", "SansSerif");
        HEADING_FONT = pick("Cambria", "Caladea", "Georgia", "Noto Serif", "Liberation Serif", "DejaVu Serif", "Serif");
        MONO_FONT = pick("Consolas", "Cascadia Mono", "JetBrains Mono", "Noto Sans Mono", "Liberation Mono", "DejaVu Sans Mono", "Monospaced");
    }

    private Theme() {
    }

    /** Every font family installed, sorted, without hidden system ones. */
    public static java.util.List<String> families() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String f : FAMILIES) if (!f.startsWith(".") && !f.startsWith("@")) out.add(f);
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** The installed family with this name (ignoring case), or null. */
    public static String installed(String name) {
        for (String f : FAMILIES) if (f.equalsIgnoreCase(name)) return f;
        return null;
    }

    private static String pick(String... names) {
        for (String n : names) if (FAMILIES.contains(n)) return n;
        return names[names.length - 1];
    }

    static Color hex(String h) {
        return new Color(Integer.parseInt(h.substring(1), 16));
    }

    public static Font ui(int style, float size) {
        return new Font(UI_FONT, style, Math.round(size));
    }

    /** Installs the Rose look for every Swing component. */
    public static void install() {
        MetalLookAndFeel.setCurrentTheme(new RoseMetal());
        try {
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Exception e) {
            // Metal is always there; if not, the default look still works
        }
        Font font = ui(Font.PLAIN, 13);
        Object[] defaults = {
                "Panel.background", NIGHT1,
                "Label.foreground", INK,
                "Viewport.background", NIGHT1,
                "ScrollPane.background", NIGHT1,
                "ScrollPane.border", BorderFactory.createEmptyBorder(),
                "SplitPane.background", NIGHT1,
                "SplitPane.border", BorderFactory.createEmptyBorder(),
                "SplitPaneDivider.border", BorderFactory.createEmptyBorder(),
                "MenuBar.background", NIGHT0,
                "MenuBar.border", BorderFactory.createMatteBorder(0, 0, 1, 0, NIGHT3),
                "Menu.background", NIGHT0,
                "Menu.foreground", INK,
                "Menu.selectionBackground", NIGHT3,
                "Menu.selectionForeground", BRIGHT,
                "MenuItem.background", NIGHT2,
                "MenuItem.foreground", INK,
                "MenuItem.selectionBackground", NIGHT3,
                "MenuItem.selectionForeground", BRIGHT,
                "MenuItem.acceleratorForeground", FOG,
                "MenuItem.acceleratorSelectionForeground", ROSE,
                "MenuItem.border", BorderFactory.createEmptyBorder(4, 6, 4, 6),
                "Menu.border", BorderFactory.createEmptyBorder(4, 8, 4, 8),
                "CheckBoxMenuItem.background", NIGHT2,
                "CheckBoxMenuItem.foreground", INK,
                "CheckBoxMenuItem.selectionBackground", NIGHT3,
                "CheckBoxMenuItem.selectionForeground", BRIGHT,
                "RadioButtonMenuItem.background", NIGHT2,
                "RadioButtonMenuItem.foreground", INK,
                "RadioButtonMenuItem.selectionBackground", NIGHT3,
                "RadioButtonMenuItem.selectionForeground", BRIGHT,
                "PopupMenu.background", NIGHT2,
                "PopupMenu.border", BorderFactory.createLineBorder(NIGHT4),
                "Separator.foreground", NIGHT4,
                "Separator.background", NIGHT2,
                "PopupMenuSeparator.foreground", NIGHT4,
                "ToolTip.background", NIGHT3,
                "ToolTip.foreground", BRIGHT,
                "ToolTip.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(NIGHT4), BorderFactory.createEmptyBorder(3, 6, 3, 6)),
                "Button.background", NIGHT3,
                "Button.foreground", INK,
                "Button.select", NIGHT4,
                "Button.focus", ROSE,
                "Button.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(NIGHT4), BorderFactory.createEmptyBorder(5, 14, 5, 14)),
                "Button.gradient", null,
                "ToggleButton.background", NIGHT2,
                "ToggleButton.foreground", INK,
                "ToggleButton.select", NIGHT4,
                "ToggleButton.gradient", null,
                "CheckBox.background", NIGHT2,
                "CheckBox.foreground", INK,
                "CheckBox.gradient", null,
                "RadioButton.background", NIGHT2,
                "RadioButton.foreground", INK,
                "RadioButton.gradient", null,
                "TextField.background", NIGHT1,
                "TextField.foreground", INK,
                "TextField.caretForeground", ROSE,
                "TextField.selectionBackground", NIGHT4,
                "TextField.selectionForeground", BRIGHT,
                "TextField.inactiveForeground", FOG,
                "TextField.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(NIGHT4), BorderFactory.createEmptyBorder(4, 6, 4, 6)),
                "FormattedTextField.background", NIGHT1,
                "FormattedTextField.foreground", INK,
                "FormattedTextField.caretForeground", ROSE,
                "FormattedTextField.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(NIGHT4), BorderFactory.createEmptyBorder(4, 6, 4, 6)),
                "Spinner.background", NIGHT1,
                "Spinner.foreground", INK,
                "Spinner.border", BorderFactory.createLineBorder(NIGHT4),
                "TextArea.background", NIGHT1,
                "TextArea.foreground", INK,
                "TextArea.caretForeground", ROSE,
                "TextArea.selectionBackground", NIGHT4,
                "ComboBox.background", NIGHT2,
                "ComboBox.foreground", INK,
                "ComboBox.selectionBackground", NIGHT3,
                "ComboBox.selectionForeground", BRIGHT,
                "ComboBox.buttonBackground", NIGHT2,
                "ComboBox.buttonDarkShadow", NIGHT4,
                "ComboBox.border", BorderFactory.createLineBorder(NIGHT4),
                "List.background", NIGHT2,
                "List.foreground", INK,
                "List.selectionBackground", NIGHT3,
                "List.selectionForeground", BRIGHT,
                "Table.background", NIGHT2,
                "Table.foreground", INK,
                "Table.gridColor", NIGHT4,
                "Table.selectionBackground", NIGHT3,
                "Table.selectionForeground", BRIGHT,
                "TableHeader.background", NIGHT3,
                "TableHeader.foreground", INK,
                "OptionPane.background", NIGHT2,
                "OptionPane.messageForeground", INK,
                "OptionPane.messageFont", font,
                "OptionPane.buttonFont", font,
                "FileChooser.listViewBackground", NIGHT2,
                "Tree.background", NIGHT2,
                "Tree.textBackground", NIGHT2,
                "Tree.textForeground", INK,
                "Tree.selectionBackground", NIGHT3,
                "Tree.selectionForeground", BRIGHT,
                "TitledBorder.titleColor", ROSE,
                "TabbedPane.background", NIGHT2,
                "TabbedPane.foreground", INK,
                "TabbedPane.selected", NIGHT3,
                "ProgressBar.foreground", DEEP_ROSE,
                "ProgressBar.background", NIGHT2,
                "ScrollBar.width", 12,
        };
        for (int i = 0; i < defaults.length; i += 2) {
            Object v = defaults[i + 1];
            if (v instanceof Color c) v = new ColorUIResource(c);
            UIManager.put(defaults[i], v);
        }
        // Metal's own boxes all but vanish on dark backgrounds
        UIManager.put("CheckBox.icon", new Box(false, 16));
        UIManager.put("RadioButton.icon", new Box(true, 16));
        UIManager.put("CheckBoxMenuItem.checkIcon", new Box(false, 13));
        UIManager.put("RadioButtonMenuItem.checkIcon", new Box(true, 13));
        UIManager.put("ScrollBarUI", RoseScrollBarUI.class.getName());
        UIManager.put("ToolTip.font", new FontUIResource(ui(Font.PLAIN, 12)));
    }

    /** A tick box or radio button in the theme's colours. */
    private record Box(boolean round, int size) implements javax.swing.Icon, javax.swing.plaf.UIResource {
        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            boolean on = c instanceof javax.swing.AbstractButton b && b.isSelected();
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create(x, y, size, size);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_STROKE_CONTROL, java.awt.RenderingHints.VALUE_STROKE_PURE);
            float in = 1.5f;
            float w = size - 2 * in;
            java.awt.Shape s = round ? new java.awt.geom.Ellipse2D.Float(in, in, w, w) : new java.awt.geom.RoundRectangle2D.Float(in, in, w, w, 5, 5);
            g2.setColor(on ? DEEP_ROSE : NIGHT0);
            if (c.isEnabled()) g2.fill(s);
            g2.setColor(on ? DEEP_ROSE : c.isEnabled() ? DIM : NIGHT4);
            g2.setStroke(new java.awt.BasicStroke(1.3f));
            g2.draw(s);
            if (on) {
                g2.setColor(ON_ACCENT);
                if (round) {
                    float d = size * 0.36f;
                    g2.fill(new java.awt.geom.Ellipse2D.Float((size - d) / 2, (size - d) / 2, d, d));
                } else {
                    g2.setStroke(new java.awt.BasicStroke(size / 8f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    java.awt.geom.Path2D tick = new java.awt.geom.Path2D.Float();
                    tick.moveTo(size * 0.28f, size * 0.52f);
                    tick.lineTo(size * 0.44f, size * 0.68f);
                    tick.lineTo(size * 0.73f, size * 0.34f);
                    g2.draw(tick);
                }
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }

    /** Metal, coloured Rose, with the UI font everywhere. */
    private static final class RoseMetal extends DefaultMetalTheme {
        private final FontUIResource control = new FontUIResource(ui(Font.PLAIN, 13));
        private final FontUIResource small = new FontUIResource(ui(Font.PLAIN, 12));

        @Override
        public String getName() {
            return "E_DX Rose";
        }

        @Override
        protected ColorUIResource getPrimary1() {
            return new ColorUIResource(ROSE);
        }

        @Override
        protected ColorUIResource getPrimary2() {
            return new ColorUIResource(NIGHT4);
        }

        @Override
        protected ColorUIResource getPrimary3() {
            return new ColorUIResource(NIGHT3);
        }

        @Override
        protected ColorUIResource getSecondary1() {
            return new ColorUIResource(NIGHT4);
        }

        @Override
        protected ColorUIResource getSecondary2() {
            return new ColorUIResource(NIGHT3);
        }

        @Override
        protected ColorUIResource getSecondary3() {
            return new ColorUIResource(NIGHT2);
        }

        @Override
        protected ColorUIResource getBlack() {
            return new ColorUIResource(INK);
        }

        @Override
        protected ColorUIResource getWhite() {
            return new ColorUIResource(NIGHT1);
        }

        @Override
        public ColorUIResource getSystemTextColor() {
            return new ColorUIResource(INK);
        }

        @Override
        public ColorUIResource getControlTextColor() {
            return new ColorUIResource(INK);
        }

        @Override
        public ColorUIResource getInactiveControlTextColor() {
            return new ColorUIResource(FOG);
        }

        @Override
        public ColorUIResource getMenuForeground() {
            return new ColorUIResource(INK);
        }

        @Override
        public ColorUIResource getUserTextColor() {
            return new ColorUIResource(INK);
        }

        @Override
        public ColorUIResource getHighlightedTextColor() {
            return new ColorUIResource(BRIGHT);
        }

        @Override
        public ColorUIResource getFocusColor() {
            return new ColorUIResource(ROSE);
        }

        @Override
        public ColorUIResource getMenuDisabledForeground() {
            return new ColorUIResource(NIGHT4.brighter());
        }

        @Override
        public FontUIResource getControlTextFont() {
            return control;
        }

        @Override
        public FontUIResource getMenuTextFont() {
            return control;
        }

        @Override
        public FontUIResource getSystemTextFont() {
            return control;
        }

        @Override
        public FontUIResource getUserTextFont() {
            return control;
        }

        @Override
        public FontUIResource getWindowTitleFont() {
            return control;
        }

        @Override
        public FontUIResource getSubTextFont() {
            return small;
        }
    }
}
