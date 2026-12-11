package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Align;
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
    /** Character keys. */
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
    public static MutableAttributeSet paragraph(Style style, Align align, int level, Theme.Paper paper, float zoom) {
        SimpleAttributeSet a = new SimpleAttributeSet();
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
            case BULLET, NUMBERED -> 2f;
            default -> 8f;
        };
        StyleConstants.setSpaceAbove(a, px(before, zoom));
        StyleConstants.setSpaceBelow(a, px(after, zoom));
        StyleConstants.setLineSpacing(a, style == Style.CODE ? 0.05f : 0.15f);
        float indent = switch (style) {
            case BULLET, NUMBERED -> 18f * (level + 1);
            case QUOTE -> 22f;
            case CODE -> 8f;
            default -> 0f;
        };
        StyleConstants.setLeftIndent(a, px(indent, zoom));
        StyleConstants.setRightIndent(a, style == Style.CODE ? px(8f, zoom) : 0f);
        StyleConstants.setFirstLineIndent(a, 0f);
        return a;
    }

    /** Re-applies the look of one paragraph element, keeping what it is. */
    public static MutableAttributeSet refresh(Element para, Theme.Paper paper, float zoom) {
        AttributeSet a = para.getAttributes();
        return paragraph(styleOf(a), alignOf(a), levelOf(a), paper, zoom);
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
            a.removeAttribute(LINK);
            a.removeAttribute(StyleConstants.Foreground);
            a.removeAttribute(StyleConstants.Underline);
        } else {
            a.addAttribute(LINK, url);
            StyleConstants.setForeground(a, paper.link);
            StyleConstants.setUnderline(a, true);
        }
    }

    /** Whether a character element itself (not its paragraph) has a boolean attribute switched on. */
    public static boolean local(AttributeSet a, Object key) {
        return a.isDefined(key) && Boolean.TRUE.equals(a.getAttribute(key));
    }
}
