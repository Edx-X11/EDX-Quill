package io.github.edxx11.quill.model;

import java.util.Arrays;
import java.util.Objects;

/**
 * A picture in a line of text, kept as the file it came from (never recompressed).
 *
 * @param data   the image file's bytes
 * @param type   its media type, e.g. image/png
 * @param width  how wide it shows, in points
 * @param height how tall it shows, in points
 * @param alt    a description for people who can't see it, or ""
 */
public record Picture(byte[] data, String type, float width, float height, String alt) implements Inline {

    /** Biggest side a picture can have, in points: Word's own limit of 22 inches. */
    public static final float MAX_SIDE = 1584f;

    public Picture {
        Objects.requireNonNull(data, "data");
        type = type == null || type.isBlank() ? sniff(data) : type;
        width = clamp(width);
        height = clamp(height);
        alt = alt == null ? "" : alt.replace('\n', ' ').strip();
    }

    private static float clamp(float f) {
        if (!(f > 0) || Float.isInfinite(f)) f = 72f;
        return Math.round(Math.min(MAX_SIDE, Math.max(4f, f)) * 4f) / 4f;
    }

    public Picture sized(float w, float h) {
        return new Picture(data, type, w, h, alt);
    }

    public Picture described(String text) {
        return new Picture(data, type, width, height, text);
    }

    /** The file ending for this picture's type, without the dot. */
    public String extension() {
        return switch (type) {
            case "image/jpeg" -> "jpeg";
            case "image/gif" -> "gif";
            case "image/bmp" -> "bmp";
            case "image/tiff" -> "tiff";
            case "image/webp" -> "webp";
            case "image/svg+xml" -> "svg";
            case "image/x-emf" -> "emf";
            case "image/x-wmf" -> "wmf";
            default -> "png";
        };
    }

    /** What kind of image some bytes are, from their first few; "" if it isn't one EDX Quill knows. */
    public static String sniff(byte[] d) {
        if (d.length < 12) return "";
        if ((d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') return "image/png";
        if ((d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8) return "image/jpeg";
        if (d[0] == 'G' && d[1] == 'I' && d[2] == 'F') return "image/gif";
        if (d[0] == 'B' && d[1] == 'M') return "image/bmp";
        if (d[0] == 'I' && d[1] == 'I' && d[2] == 42 || d[0] == 'M' && d[1] == 'M' && d[3] == 42) return "image/tiff";
        if (d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F' && d[8] == 'W' && d[9] == 'E') return "image/webp";
        if (d[0] == 1 && d[1] == 0 && d[2] == 0 && d[3] == 0) return "image/x-emf";
        if ((d[0] & 0xFF) == 0xD7 && (d[1] & 0xFF) == 0xCD) return "image/x-wmf";
        return "";
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Picture p && width == p.width && height == p.height && type.equals(p.type)
                && alt.equals(p.alt) && Arrays.equals(data, p.data);
    }

    @Override
    public int hashCode() {
        return Objects.hash(Arrays.hashCode(data), width, height, alt);
    }

    @Override
    public String toString() {
        return "Picture[" + type + ", " + data.length + " bytes, " + width + "x" + height + "pt, " + alt + "]";
    }
}
