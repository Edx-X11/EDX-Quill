package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Style;

import javax.swing.text.AttributeSet;
import javax.swing.text.Element;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import java.awt.Color;

/**
 * How paragraphs and runs look on screen. The editor's document stores what a paragraph <i>is</i> (its {@link Style},
 * alignment and list level, under the keys below); this class turns that into fonts, sizes, colours and spacing
 * for the current paper and zoom.
 */
public final class Look {

    /** Paragraph keys. */
    public static final Object STYLE = new Key("quill.style");
    public static final Object LEVEL = new Key("quill.level");
    public static final Object FORMAT = new Key("quill.format");
    /** Character keys. */
    public static final Object COLOR = new Key("quill.color");
    public static final Object HIGHLIGHT = new Key("quill.highlight");
    public static final Object COMMENT = new Key("quill.comment");
    /** A tracked change, on characters, and on a paragraph for its end. */
    public static final Object CHANGE = new Key("quill.change");
    public static final Object END = new Key("quill.end");
    public static final Object CODE = new Key("quill.code");
    public static final Object LINK = new Key("quill.link");
    /** A font family and a size in points chosen by hand (sizes are kept in points and drawn at the zoom). */
    public static final Object FONT = new Key("quill.font");
    public static final Object SIZE = new Key("quill.size");

    /** A named attribute key (Swing compares keys by identity). */
    public record Key(String name) {
        @Override
        public String toString() {
            return name;
        }
    }

    /** Body text size in points at 100%. */
    public static final float BASE_SIZE = 11f;
    /** Screen pixels per point at 100%: 96 dpi. */
    public static final float PX_PER_PT = 96f / 72f;

    private Look() {
    }

    public static Style styleOf(AttributeSet a) {
        Object s = a == null ? null : a.getAttribute(STYLE);
        return s instanceof Style st ? st : Style.NORMAL;
    }

    public static int levelOf(AttributeSet a) {
        Object l = a == null ? null : a.getAttribute(LEVEL);
        return l instanceof Integer i ? i : 0;
    }

    public static ParaFormat formatOf(AttributeSet a) {
        Object f = a == null ? null : a.getAttribute(FORMAT);
        return f instanceof ParaFormat pf ? pf : ParaFormat.DEFAULT;
    }

    public static Align alignOf(AttributeSet a) {
        return switch (StyleConstants.getAlignment(a)) {
            case StyleConstants.ALIGN_CENTER -> Align.CENTER;
            case StyleConstants.ALIGN_RIGHT -> Align.RIGHT;
            case StyleConstants.ALIGN_JUSTIFIED -> Align.JUSTIFY;
            default -> Align.LEFT;
        };
    }

    public static int swingAlign(Align a) {
        return switch (a) {
            case CENTER -> StyleConstants.ALIGN_CENTER;
            case RIGHT -> StyleConstants.ALIGN_RIGHT;
            case JUSTIFY -> StyleConstants.ALIGN_JUSTIFIED;
            default -> StyleConstants.ALIGN_LEFT;
        };
    }

    static float px(float points, float zoom) {
        return points * PX_PER_PT * zoom;
    }

    /** The point size of a style's text at 100%. */
    public static float sizeOf(Style s) {
        return s.points();
    }

    /**
     * The full paragraph attributes for a paragraph: what it is plus how that looks.
     */
    public static MutableAttributeSet paragraph(Style style, Align align, int level, ParaFormat format, Theme.Paper paper, float zoom) {
        SimpleAttributeSet a = new SimpleAttributeSet();
        ParaFormat f = style == Style.CHECKLIST ? format : format.withChecked(false);
        a.addAttribute(FORMAT, f);
        a.addAttribute(STYLE, style);
        a.addAttribute(LEVEL, style.isList() ? Math.max(0, Math.min(8, level)) : 0);
        StyleConstants.setAlignment(a, swingAlign(align));
        float size = sizeOf(style);
        StyleConstants.setFontSize(a, Math.round(px(size, zoom)));
        StyleConstants.setFontFamily(a, styleFont(style));
        StyleConstants.setBold(a, style.isHeading());
        StyleConstants.setItalic(a, style == Style.QUOTE);
        Color fg = style.isHeading() && style != Style.HEADING3 ? paper.heading : paper.text;
        StyleConstants.setForeground(a, fg);
        float before = switch (style) {
            case QUOTE, CODE -> 6f;
            case TITLE -> 0f;
            case HEADING1 -> 18f;
            case HEADING2 -> 12f;
            case HEADING3 -> 10f;
            default -> 0f;
        };
        float after = switch (style) {
            case TITLE -> 12f;
            case HEADING1, HEADING2 -> 6f;
            case HEADING3 -> 3f;
            case CODE -> 0f;
            case BULLET, NUMBERED, CHECKLIST -> 2f;
            default -> 8f;
        };
        if (f.before() >= 0) before = f.before();
        if (f.after() >= 0) after = f.after();
        StyleConstants.setSpaceAbove(a, px(before, zoom));
        StyleConstants.setSpaceBelow(a, px(after, zoom));
        // Swing adds this much of a line's height below it; it can't squeeze lines closer than single
        StyleConstants.setLineSpacing(a, f.line() > 0 ? Math.max(0f, f.line() - 1f) : style == Style.CODE ? 0.05f : 0.15f);
        float indent = switch (style) {
            case BULLET, NUMBERED, CHECKLIST -> 18f * (level + 1);
            case QUOTE -> 22f;
            case CODE -> 8f;
            default -> 0f;
        };
        StyleConstants.setLeftIndent(a, px(Math.max(0f, indent + f.indent()), zoom));
        StyleConstants.setRightIndent(a, style == Style.CODE ? px(8f, zoom) : 0f);
        StyleConstants.setFirstLineIndent(a, style.isList() ? 0f : px(f.firstLine(), zoom));
        return a;
    }

    /** Re-applies the look of one paragraph element, keeping what it is. */
    public static MutableAttributeSet refresh(Element para, Theme.Paper paper, float zoom) {
        AttributeSet a = para.getAttributes();
        return paragraph(styleOf(a), alignOf(a), levelOf(a), formatOf(a), paper, zoom);
    }

    /** Character attributes for code and links (bold and the rest are plain StyleConstants). */
    public static void code(MutableAttributeSet a, boolean on) {
        if (on) {
            a.addAttribute(CODE, Boolean.TRUE);
            StyleConstants.setFontFamily(a, Theme.MONO_FONT);
        } else {
            a.removeAttribute(CODE);
            a.removeAttribute(StyleConstants.FontFamily);
            if (a.isDefined(FONT)) StyleConstants.setFontFamily(a, String.valueOf(a.getAttribute(FONT)));
        }
    }

    /** Sets or clears a hand-picked font family (code text keeps its own font until code is switched off). */
    public static void font(MutableAttributeSet a, String family) {
        if (family == null || family.isBlank()) {
            a.removeAttribute(FONT);
            if (!local(a, CODE)) a.removeAttribute(StyleConstants.FontFamily);
        } else {
            a.addAttribute(FONT, family);
            if (!local(a, CODE)) StyleConstants.setFontFamily(a, family);
        }
    }

    /** Sets or clears (0) a hand-picked size in points. */
    public static void size(MutableAttributeSet a, float points, float zoom) {
        if (!(points > 0)) {
            a.removeAttribute(SIZE);
            a.removeAttribute(StyleConstants.FontSize);
        } else {
            a.addAttribute(SIZE, points);
            StyleConstants.setFontSize(a, Math.max(1, Math.round(px(points, zoom))));
        }
    }

    public static String fontOf(AttributeSet a) {
        return a != null && a.isDefined(FONT) ? String.valueOf(a.getAttribute(FONT)) : null;
    }

    public static float pointsOf(AttributeSet a) {
        return a != null && a.isDefined(SIZE) && a.getAttribute(SIZE) instanceof Float f ? f : 0f;
    }

    /** The font family a paragraph style draws its text in, when none is chosen by hand. */
    public static String styleFont(Style style) {
        return switch (style) {
            case TITLE, HEADING1, HEADING2 -> Theme.HEADING_FONT;
            case CODE -> Theme.MONO_FONT;
            default -> Theme.BODY_FONT;
        };
    }

    public static void link(MutableAttributeSet a, String url, Theme.Paper paper) {
        if (url == null || url.isBlank()) {
            if (a.isDefined(LINK)) a.removeAttribute(StyleConstants.Underline);
            a.removeAttribute(LINK);
            color(a, colorOf(a), paper);
        } else {
            a.addAttribute(LINK, url);
            StyleConstants.setForeground(a, paper.link);
            StyleConstants.setUnderline(a, true);
        }
    }

    /** Sets or clears a text colour. Links keep the link colour. */
    public static void color(MutableAttributeSet a, String hex, Theme.Paper paper) {
        if (hex == null) a.removeAttribute(COLOR);
        else a.addAttribute(COLOR, hex);
        tint(a, paper);
    }

    /**
     * The colours as they show on this paper. Text and highlight chosen together show exactly as chosen: they were
     * picked to be read against each other, not against the page.
     */
    private static void tint(MutableAttributeSet a, Theme.Paper paper) {
        String text = colorOf(a);
        String back = highlightOf(a);
        if (a.isDefined(LINK)) StyleConstants.setForeground(a, paper.link);
        else if (text == null) a.removeAttribute(StyleConstants.Foreground);
        else StyleConstants.setForeground(a, back != null ? rgb(text) : readable(rgb(text), paper));
        if (back == null) a.removeAttribute(StyleConstants.Background);
        else StyleConstants.setBackground(a, text != null && !a.isDefined(LINK) ? rgb(back) : behind(rgb(back), paper));
    }

    public static void highlight(MutableAttributeSet a, String hex, Theme.Paper paper) {
        if (hex == null) a.removeAttribute(HIGHLIGHT);
        else a.addAttribute(HIGHLIGHT, hex);
        tint(a, paper);
    }

    public static String colorOf(AttributeSet a) {
        return a != null && a.isDefined(COLOR) ? String.valueOf(a.getAttribute(COLOR)) : null;
    }

    public static String highlightOf(AttributeSet a) {
        return a != null && a.isDefined(HIGHLIGHT) ? String.valueOf(a.getAttribute(HIGHLIGHT)) : null;
    }

    public static Comment commentOf(AttributeSet a) {
        return a != null && a.isDefined(COMMENT) && a.getAttribute(COMMENT) instanceof Comment c ? c : null;
    }

    public static Change changeOf(AttributeSet a) {
        return a != null && a.isDefined(CHANGE) && a.getAttribute(CHANGE) instanceof Change c ? c : null;
    }

    public static Change endOf(AttributeSet a) {
        return a != null && a.isDefined(END) && a.getAttribute(END) instanceof Change c ? c : null;
    }

    /** Green for what was added, red for what was taken out, as it can be read on this paper. */
    static Color changeColor(Change c, Theme.Paper paper) {
        boolean pale = light(paper.page) > 0.5;
        return c.added() ? new Color(pale ? 0x1D7A47 : 0x8FD6A5) : new Color(pale ? 0xB02E2E : 0xFF9A9A);
    }

    public static void script(MutableAttributeSet a, Mark which) {
        a.removeAttribute(StyleConstants.Superscript);
        a.removeAttribute(StyleConstants.Subscript);
        if (which == Mark.SUPERSCRIPT) StyleConstants.setSuperscript(a, true);
        if (which == Mark.SUBSCRIPT) StyleConstants.setSubscript(a, true);
    }

    static Color rgb(String hex) {
        return new Color(Integer.parseInt(hex, 16));
    }

    private static double light(Color c) {
        return (0.2126 * c.getRed() + 0.7152 * c.getGreen() + 0.0722 * c.getBlue()) / 255.0;
    }

    /** A text colour as it shows on this paper: on dark paper, dark colours are lightened so they can be read. */
    static Color readable(Color c, Theme.Paper paper) {
        if (light(paper.page) > 0.5) return c;
        double l = light(c);
        if (l >= 0.45) return c;
        return mix(c, paper.text, (float) Math.min(0.85, (0.55 - l) / Math.max(0.1, light(paper.text) - l)));
    }

    /** A highlight or cell colour as it shows on this paper: toned down on dark paper, so light text still reads. */
    static Color behind(Color c, Theme.Paper paper) {
        if (light(paper.page) > 0.5 || light(c) < 0.25) return c;
        return mix(c, paper.page, 0.62f);
    }

    static Color mix(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    /** Whether a character element itself (not its paragraph) has a boolean attribute switched on. */
    public static boolean local(AttributeSet a, Object key) {
        return a.isDefined(key) && Boolean.TRUE.equals(a.getAttribute(key));
    }
}
