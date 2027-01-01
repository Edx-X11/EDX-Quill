package io.github.edxx11.quill.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * A stretch of text with the same formatting. Text may contain tabs; never newlines: a new line in the same
 * paragraph is a {@link Break}.
 *
 * @param link      a web address the text links to, or null
 * @param font      a font family chosen by hand, or null for the paragraph style's font
 * @param size      a font size in points chosen by hand, or 0 for the paragraph style's size
 * @param color     a text colour as six hex digits (RRGGBB), or null for the style's own
 * @param highlight a highlight behind the text as six hex digits, or null
 * @param inline    a picture or footnote this run stands for (its text is then {@link #OBJECT}), or null
 * @param comment   a remark on this text, or null
 * @param change    how this text was added or taken out while changes were tracked, or null
 */
public record Run(String text, Set<Mark> marks, String link, String font, float size, String color, String highlight,
                  Inline inline, Comment comment, Change change) {

    /** Smallest and largest sizes a run can have, in points (Word's limits). */
    public static final float MIN_SIZE = 1f;
    public static final float MAX_SIZE = 1638f;
    /** The character that stands for a picture or footnote in the text. */
    public static final String OBJECT = "\uFFFC";

    public Run {
        Objects.requireNonNull(text, "text");
        if (inline != null) text = OBJECT;
        else if (text.indexOf('\uFFFC') >= 0) text = text.replace(OBJECT, "");
        marks = marks == null || marks.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(marks));
        if (marks.contains(Mark.SUPERSCRIPT) && marks.contains(Mark.SUBSCRIPT)) {
            EnumSet<Mark> m = EnumSet.copyOf(marks);
            m.remove(Mark.SUBSCRIPT);
            marks = Collections.unmodifiableSet(m);
        }
        if (link != null && link.isBlank()) link = null;
        if (font != null) {
            font = font.strip();
            if (font.isEmpty() || font.length() > 64) font = null;
        }
        if (!(size > 0) || Float.isInfinite(size)) size = 0f;
        else size = Math.round(Math.min(MAX_SIZE, Math.max(MIN_SIZE, size)) * 2f) / 2f;   // half points, like Word
        color = hex(color);
        highlight = hex(highlight);
        if (comment != null && comment.text().isEmpty()) comment = null;
    }

    public Run(String text, Set<Mark> marks, String link, String font, float size, String color, String highlight, Inline inline, Comment comment) {
        this(text, marks, link, font, size, color, highlight, inline, comment, null);
    }

    public Run(String text, Set<Mark> marks, String link, String font, float size) {
        this(text, marks, link, font, size, null, null, null, null);
    }

    public Run(String text, Set<Mark> marks, String link) {
        this(text, marks, link, null, 0f);
    }

    /** "#e7a3ad" or "E7A3AD" as "E7A3AD"; anything that isn't a colour as null. */
    public static String hex(String c) {
        if (c == null) return null;
        String h = c.strip();
        if (h.startsWith("#")) h = h.substring(1);
        return h.matches("[0-9a-fA-F]{6}") ? h.toUpperCase(Locale.ROOT) : null;
    }

    /** The same formatting with other text. */
    public Run withText(String t) {
        return new Run(t, marks, link, font, size, color, highlight, null, comment, change);
    }

    public Run withSize(float s) {
        return new Run(text, marks, link, font, s, color, highlight, inline, comment, change);
    }

    public Run withColors(String text, String behind) {
        return new Run(this.text, marks, link, font, size, text, behind, inline, comment, change);
    }

    public Run withComment(Comment c) {
        return new Run(text, marks, link, font, size, color, highlight, inline, c, change);
    }

    public Run withChange(Change c) {
        return new Run(text, marks, link, font, size, color, highlight, inline, comment, c);
    }

    public Run withMarks(Set<Mark> m) {
        return new Run(text, m, link, font, size, color, highlight, inline, comment, change);
    }

    public static Run plain(String text) {
        return new Run(text, Set.of(), null);
    }

    public static Run of(String text, Mark... marks) {
        return new Run(text, marks.length == 0 ? Set.of() : EnumSet.of(marks[0], marks), null);
    }

    /** A picture or footnote. */
    public static Run of(Inline object) {
        return new Run(OBJECT, Set.of(), null, null, 0f, null, null, object, null);
    }

    public boolean has(Mark m) {
        return marks.contains(m);
    }

    /** This run's words: nothing for a footnote, an equation as it would be typed, the description for a picture, a new line for a line break, nothing for words taken out. */
    public String plainText() {
        if (change != null && !change.added()) return "";
        if (inline == null) return text;
        if (inline == Break.LINE) return "\n";
        if (inline instanceof Formula f) return f.plain();
        return inline instanceof Picture p && !p.alt().isEmpty() ? "[" + p.alt() + "]" : "";
    }

    /** Same formatting as {@code o}, so the two can be one run. */
    public boolean sameFormat(Run o) {
        return inline == null && o.inline == null && marks.equals(o.marks) && Objects.equals(link, o.link)
                && Objects.equals(font, o.font) && size == o.size && Objects.equals(color, o.color)
                && Objects.equals(highlight, o.highlight) && Objects.equals(comment, o.comment)
                && Objects.equals(change, o.change);
    }
}
