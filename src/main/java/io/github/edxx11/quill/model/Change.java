package io.github.edxx11.quill.model;

/**
 * A tracked change: words (or the end of a paragraph) that somebody added or took out, waiting for a decision.
 *
 * @param added true for something added, false for something taken out
 * @param by    who did it, or ""
 * @param when  the time as Word writes it, such as 2027-01-01T13:30:00Z, or ""
 */
public record Change(boolean added, String by, String when) {

    public Change {
        by = by == null ? "" : by.replaceAll("\\s+", " ").strip();
        when = when != null && when.matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d.*") && when.length() < 40 ? when : "";
    }

    /** Whether deciding this way takes the words out: rejecting an addition, or accepting a deletion. */
    public boolean goes(boolean accept) {
        return added != accept;
    }

    /** The same person doing the same thing: shown and decided on together. */
    public boolean like(Change o) {
        return o != null && added == o.added && by.equals(o.by);
    }
}
