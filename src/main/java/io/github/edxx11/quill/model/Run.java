package io.github.edxx11.quill.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * A stretch of text with the same formatting. Text may contain tabs; never newlines (those split paragraphs).
 *
 * @param link a web address the text links to, or null
 * @param font a font family chosen by hand, or null for the paragraph style's font
 * @param size a font size in points chosen by hand, or 0 for the paragraph style's size
 */
public record Run(String text, Set<Mark> marks, String link, String font, float size) {

    /** Smallest and largest sizes a run can have, in points (Word's limits). */
    public static final float MIN_SIZE = 1f;
    public static final float MAX_SIZE = 1638f;

    public Run {
        Objects.requireNonNull(text, "text");
        marks = marks == null || marks.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(marks));
        if (link != null && link.isBlank()) link = null;
        if (font != null) {
            font = font.strip();
            if (font.isEmpty() || font.length() > 64) font = null;
        }
        if (!(size > 0) || Float.isInfinite(size)) size = 0f;
        else size = Math.round(Math.min(MAX_SIZE, Math.max(MIN_SIZE, size)) * 2f) / 2f;   // half points, like Word
    }

    public Run(String text, Set<Mark> marks, String link) {
        this(text, marks, link, null, 0f);
    }

    /** The same formatting with other text. */
    public Run withText(String t) {
        return new Run(t, marks, link, font, size);
    }

    public static Run plain(String text) {
        return new Run(text, Set.of(), null);
    }

    public static Run of(String text, Mark... marks) {
        return new Run(text, marks.length == 0 ? Set.of() : EnumSet.of(marks[0], marks), null);
    }

    public boolean has(Mark m) {
        return marks.contains(m);
    }

    /** Same formatting as {@code o}, so the two can be one run. */
    public boolean sameFormat(Run o) {
        return marks.equals(o.marks) && Objects.equals(link, o.link) && Objects.equals(font, o.font) && size == o.size;
    }
}
