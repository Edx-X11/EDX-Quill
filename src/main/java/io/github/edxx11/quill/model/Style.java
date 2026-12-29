package io.github.edxx11.quill.model;

/** What a paragraph is. Each maps to a Word style of the same meaning when saved as .docx. */
public enum Style {
    NORMAL("Normal", "Body text"),
    TITLE("Title", "Title"),
    HEADING1("Heading1", "Heading 1"),
    HEADING2("Heading2", "Heading 2"),
    HEADING3("Heading3", "Heading 3"),
    QUOTE("Quote", "Quote"),
    CODE("Code", "Code"),
    BULLET("ListBullet", "Bulleted list"),
    NUMBERED("ListNumber", "Numbered list"),
    CHECKLIST("Checklist", "Checklist");

    /** The style id used in .docx files and in Quill JSON. */
    public final String id;
    /** What the style menu calls it. */
    public final String label;

    Style(String id, String label) {
        this.id = id;
        this.label = label;
    }

    /** The text size in points this style uses (matching the styles EDX Quill writes into .docx files). */
    public float points() {
        return switch (this) {
            case TITLE -> 26f;
            case HEADING1 -> 18f;
            case HEADING2 -> 15f;
            case HEADING3 -> 13f;
            case CODE -> 10f;
            default -> 11f;
        };
    }

    public boolean isHeading() {
        return this == TITLE || this == HEADING1 || this == HEADING2 || this == HEADING3;
    }

    /** Outline depth: 0 for the title, 1 to 3 for headings, -1 for everything else. */
    public int outlineLevel() {
        return switch (this) {
            case TITLE -> 0;
            case HEADING1 -> 1;
            case HEADING2 -> 2;
            case HEADING3 -> 3;
            default -> -1;
        };
    }

    public boolean isList() {
        return this == BULLET || this == NUMBERED || this == CHECKLIST;
    }

    public static Style fromId(String id) {
        for (Style s : values()) {
            if (s.id.equalsIgnoreCase(id) || s.name().equalsIgnoreCase(id)) return s;
        }
        return NORMAL;
    }
}
