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
 * from them. The window chrome is always Rose; the page itself can be Night paper or White paper.
 */
public final class Theme {

    // Night: backgrounds
    public static final Color NIGHT0 = hex("#0f080c");
    public static final Color NIGHT1 = hex("#160c12");
    public static final Color NIGHT2 = hex("#24131b");
    public static final Color NIGHT3 = hex("#331a26");
    public static final Color NIGHT4 = hex("#4a2735");
    // Petal: text
    public static final Color FOG = hex("#9e8c99");
    public static final Color DIM = hex("#b9a0a7");
    public static final Color INK = hex("#f1dfe3");
    public static final Color BRIGHT = hex("#fff4f6");
    // Bloom: accents
    public static final Color DEEP_ROSE = hex("#c46b78");
    public static final Color ROSE = hex("#e7a3ad");
    public static final Color BLUSH = hex("#f3c1c9");
    // Weather: signals
    public static final Color STORM = hex("#c45478");
    public static final Color THUNDER = hex("#ec7a98");
    public static final Color SUNSET = hex("#f0a359");
    public static final Color CLEAR = hex("#8fd6a5");
    public static final Color MIST = hex("#78c2c0");

    /** The two page looks. */
    public enum Paper {
        NIGHT("Night paper", NIGHT0, NIGHT2, INK, ROSE, BLUSH, DEEP_ROSE, NIGHT3, NIGHT4, FOG),
        WHITE("White paper", NIGHT1, hex("#fffbfa"), hex("#2b1a22"), hex("#a8475b"), hex("#a8476b"), ROSE, hex("#f6ecee"), hex("#d9c4ca"), hex("#8c7480"));

        public final String label;
        public final Color backdrop;
        public final Color page;
        public final Color text;
        public final Color heading;
        public final Color link;
        public final Color quoteBar;
        public final Color codeBackground;
        public final Color rule;
        public final Color faint;

        Paper(String label, Color backdrop, Color page, Color text, Color heading, Color link, Color quoteBar,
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
        UIManager.put("ScrollBarUI", RoseScrollBarUI.class.getName());
        UIManager.put("ToolTip.font", new FontUIResource(ui(Font.PLAIN, 12)));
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
