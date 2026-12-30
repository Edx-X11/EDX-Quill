package io.github.edxx11.quill.model;

/**
 * Spacing and indents chosen by hand for a paragraph. The defaults mean "as the style has it".
 *
 * @param line      line spacing as a multiple (1, 1.15, 1.5, 2), or 0 for the style's own
 * @param before    space above in points, or -1 for the style's own
 * @param after     space below in points, or -1 for the style's own
 * @param indent    left indent in points, on top of the style's
 * @param firstLine extra indent of the first line in points; negative for a hanging indent
 * @param checked   whether a checklist item is ticked
 */
public record ParaFormat(float line, float before, float after, float indent, float firstLine, boolean checked) {

    public static final ParaFormat DEFAULT = new ParaFormat(0, -1, -1, 0, 0, false);

    public ParaFormat {
        line = line > 0 ? Math.round(Math.min(10f, Math.max(0.5f, line)) * 100f) / 100f : 0f;
        before = space(before);
        after = space(after);
        indent = half(Math.max(0f, Math.min(720f, indent)));
        firstLine = half(Math.max(-indent - 720f, Math.min(720f, firstLine)));
    }

    private static float space(float f) {
        return f >= 0 ? half(Math.min(1584f, f)) : -1f;
    }

    private static float half(float f) {
        return Float.isNaN(f) ? 0f : Math.round(f * 2f) / 2f + 0f;
    }

    public boolean isDefault() {
        return equals(DEFAULT);
    }

    public ParaFormat withLine(float l) {
        return new ParaFormat(l, before, after, indent, firstLine, checked);
    }

    public ParaFormat withSpace(float b, float a) {
        return new ParaFormat(line, b, a, indent, firstLine, checked);
    }

    public ParaFormat withIndent(float i, float first) {
        return new ParaFormat(line, before, after, i, first, checked);
    }

    public ParaFormat withChecked(boolean c) {
        return new ParaFormat(line, before, after, indent, firstLine, c);
    }
}
