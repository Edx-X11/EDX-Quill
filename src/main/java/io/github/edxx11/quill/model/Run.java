package io.github.edxx11.quill.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * A stretch of text with the same formatting. Text may contain tabs; never newlines (those split paragraphs).
 *
 * @param link a web address the text links to, or null
 */
public record Run(String text, Set<Mark> marks, String link) {

    public Run {
        Objects.requireNonNull(text, "text");
        marks = marks == null || marks.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(marks));
        if (link != null && link.isBlank()) link = null;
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
        return marks.equals(o.marks) && Objects.equals(link, o.link);
    }
}
