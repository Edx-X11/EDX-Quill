package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Doc;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the text out of a web page saved with a .doc name (Word's "Web Page" and "Single File Web Page" saves).
 * {@link HtmlReader} does the reading; this works out the text encoding first.
 */
final class HtmlText {

    private HtmlText() {
    }

    static Doc read(byte[] data) {
        String html = new String(data, StandardCharsets.UTF_8);
        if (html.contains("�")) html = new String(data, java.nio.charset.Charset.forName("windows-1252"));
        // quoted-printable "single file web page" (.mht) saves
        if (html.regionMatches(true, 0, "mime-version", 0, 12)) {
            html = html.replaceAll("=\r?\n", "").replace("=3D", "=");
        }
        return HtmlReader.read(html);
    }

    static String decode(String s) {
        Matcher m = Pattern.compile("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);").matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String e = m.group(1);
            String rep = switch (e) {
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "quot" -> "\"";
                case "apos" -> "'";
                case "nbsp" -> " ";
                case "mdash" -> "—";
                case "ndash" -> "–";
                case "hellip" -> "…";
                case "rsquo" -> "’";
                case "lsquo" -> "‘";
                case "rdquo" -> "”";
                case "ldquo" -> "“";
                default -> {
                    try {
                        if (e.startsWith("#x") || e.startsWith("#X")) yield new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
                        if (e.startsWith("#")) yield new String(Character.toChars(Integer.parseInt(e.substring(1))));
                    } catch (IllegalArgumentException ignored) {
                        // fall through
                    }
                    yield m.group();
                }
            };
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
