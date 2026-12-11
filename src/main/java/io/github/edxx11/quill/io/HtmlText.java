package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Style;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the text out of a web page saved with a .doc name (Word's "Web Page" and "Single File Web Page" saves).
 * Keeps headings and paragraphs; drops scripts, styles and markup.
 */
final class HtmlText {

    private static final Pattern BLOCK = Pattern.compile(
            "<(h[1-6]|p|div|li|tr|br|title)\\b[^>]*>|</(h[1-6]|p|div|li|tr|title)>", Pattern.CASE_INSENSITIVE);

    private HtmlText() {
    }

    static Doc read(byte[] data) {
        String html = new String(data, StandardCharsets.UTF_8);
        if (html.contains("�")) html = new String(data, java.nio.charset.Charset.forName("windows-1252"));
        // quoted-printable "single file web page" (.mht) saves
        if (html.regionMatches(true, 0, "mime-version", 0, 12)) {
            html = html.replaceAll("=\r?\n", "").replace("=3D", "=");
        }
        Matcher t = Pattern.compile("(?is)<title\\b[^>]*>(.*?)</title>").matcher(html);
        String title = t.find() ? decode(t.group(1).replaceAll("<[^>]*>", "")).strip() : "";
        html = html.replaceAll("(?is)<(script|style|head|xml)\\b.*?</\\1>", " ").replaceAll("(?s)<!--.*?-->", " ");
        List<Block> body = new ArrayList<>();
        Matcher m = BLOCK.matcher(html);
        int last = 0;
        Style pending = Style.NORMAL;
        while (m.find()) {
            add(body, html.substring(last, m.start()), pending);
            String open = m.group(1);
            pending = open == null ? Style.NORMAL : switch (open.toLowerCase(Locale.ROOT)) {
                case "h1" -> Style.HEADING1;
                case "h2" -> Style.HEADING2;
                case "h3", "h4", "h5", "h6" -> Style.HEADING3;
                case "li" -> Style.BULLET;
                case "title" -> Style.TITLE;
                default -> Style.NORMAL;
            };
            last = m.end();
        }
        add(body, html.substring(last), pending);
        return new Doc(Doc.Meta.DEFAULT.withTitle(title), body);
    }

    private static void add(List<Block> body, String fragment, Style style) {
        String text = decode(fragment.replaceAll("<[^>]*>", "")).replaceAll("[ \\t\\r\\n\\u00A0]+", " ").strip();
        if (!text.isEmpty()) body.add(Block.Para.of(style, text));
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
