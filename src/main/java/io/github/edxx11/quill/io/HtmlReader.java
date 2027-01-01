package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads web pages and the HTML that browsers, Word and Google Docs put on the clipboard: headings, lists, quotes,
 * code, tables, links, pictures held in the page itself, and character formatting from tags and inline styles.
 * Nothing is fetched from the web: pictures that live elsewhere show as their description.
 */
public final class HtmlReader {

    private static final Set<String> VOID = Set.of("br", "hr", "img", "meta", "link", "input", "col", "wbr", "area", "base", "source", "o:p");
    private static final Set<String> SKIP = Set.of("script", "style", "head", "template", "noscript", "svg", "xml", "select", "textarea");
    private static final Set<String> BLOCKS = Set.of("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "ul", "ol", "blockquote", "pre",
            "section", "article", "header", "footer", "main", "nav", "aside", "figure", "figcaption", "dl", "dt", "dd", "address", "form",
            "fieldset", "details", "summary", "tr", "td", "th", "table", "tbody", "thead", "tfoot", "caption", "body", "html", "title");

    /** What text looks like inside the tags open right now. */
    private static final class Look implements Cloneable {
        String tag = "";
        EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        String link;
        String font;
        float size;
        String color;
        String highlight;
        Align align = Align.LEFT;
        Style style = Style.NORMAL;
        boolean pre;
        boolean checked;
        /** The columns to go back to when this tag ends, if it's what started some. */
        Block.Columns before;

        Look in(String tag) {
            try {
                Look l = (Look) clone();
                l.marks = EnumSet.copyOf(marks);
                l.tag = tag;
                return l;
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    private static final class Table {
        final List<List<List<Block.Para>>> rows = new ArrayList<>();
        final List<List<String>> fills = new ArrayList<>();
        /** Each cell's {columns, rows}. */
        final List<List<int[]>> spans = new ArrayList<>();
        boolean header;
        /** Where the text outside the table was being collected. */
        List<Block> outer;
    }

    private final String s;
    private int at;
    private List<Block> out = new ArrayList<>();
    private List<Run> runs = new ArrayList<>();
    private Style paraStyle;
    private Align paraAlign;
    private boolean paraChecked;
    private int listDepth = -1;
    private final Deque<Look> open = new ArrayDeque<>();
    private final Deque<Table> tables = new ArrayDeque<>();
    private String title = "";

    private HtmlReader(String html) {
        s = html;
        open.push(new Look());
    }

    /** Reads a page or a scrap of one. */
    public static Doc read(String html) {
        // the clipboard marks the part that was copied
        int from = html.indexOf("<!--StartFragment-->");
        int to = html.lastIndexOf("<!--EndFragment-->");
        if (from >= 0 && to > from) html = html.substring(from + 20, to);
        HtmlReader r = new HtmlReader(html);
        r.run();
        return new Doc(Doc.Meta.DEFAULT.withTitle(r.title), Block.Columns.tidy(r.out));
    }

    private Block.Columns columns = Block.Columns.ONE;

    private void run() {
        while (at < s.length()) {
            int lt = s.indexOf('<', at);
            if (lt < 0) lt = s.length();
            if (lt > at) text(HtmlText.decode(s.substring(at, lt)));
            if (lt >= s.length()) break;
            at = lt;
            if (s.startsWith("<!--", at)) {
                int e = s.indexOf("-->", at + 4);
                at = e < 0 ? s.length() : e + 3;
            } else if (at + 1 < s.length() && (s.charAt(at + 1) == '!' || s.charAt(at + 1) == '?')) {
                int e = s.indexOf('>', at);
                at = e < 0 ? s.length() : e + 1;
            } else if (at + 1 < s.length() && (Character.isLetter(s.charAt(at + 1)) || s.charAt(at + 1) == '/')) {
                tag();
            } else {
                text("<");
                at++;
            }
        }
        while (!tables.isEmpty()) endTable();
        endPara();
        while (!out.isEmpty() && out.getLast() instanceof Block.Para p && p.runs().isEmpty()) out.removeLast();
    }

    private void tag() {
        boolean end = s.charAt(at + 1) == '/';
        int i = at + (end ? 2 : 1);
        int nameFrom = i;
        while (i < s.length() && !Character.isWhitespace(s.charAt(i)) && s.charAt(i) != '>' && s.charAt(i) != '/') i++;
        String name = s.substring(nameFrom, i).toLowerCase(Locale.ROOT);
        Map<String, String> a = new HashMap<>();
        while (i < s.length() && s.charAt(i) != '>') {
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || c == '/') {
                i++;
                continue;
            }
            int k = i;
            while (i < s.length() && "=>/".indexOf(s.charAt(i)) < 0 && !Character.isWhitespace(s.charAt(i))) i++;
            String key = s.substring(k, i).toLowerCase(Locale.ROOT);
            if (i == k) {   // a stray character: step over it
                i++;
                continue;
            }
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
            String v = "";
            if (i < s.length() && s.charAt(i) == '=') {
                i++;
                while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
                if (i < s.length() && (s.charAt(i) == '"' || s.charAt(i) == '\'')) {
                    int q = s.indexOf(s.charAt(i), i + 1);
                    if (q < 0) q = s.length();
                    v = s.substring(i + 1, q);
                    i = Math.min(s.length(), q + 1);
                } else {
                    int q = i;
                    while (i < s.length() && !Character.isWhitespace(s.charAt(i)) && s.charAt(i) != '>') i++;
                    v = s.substring(q, i);
                }
            }
            a.putIfAbsent(key, key.equals("src") && v.startsWith("data:") ? v : HtmlText.decode(v));
        }
        at = Math.min(s.length(), i + 1);
        if (end) close(name);
        else start(name, a);
    }

    private void start(String n, Map<String, String> a) {
        if (n.equals("head")) {
            int e = find("</head");
            String head = s.substring(at, e);
            var m = java.util.regex.Pattern.compile("(?is)<title\\b[^>]*>(.*?)</title>").matcher(head);
            if (m.find()) title = HtmlText.decode(m.group(1)).replaceAll("\\s+", " ").strip();
            at = skipTag(e);
            return;
        }
        if (n.equals("math")) {
            int e = find("</math");
            int from = s.lastIndexOf('<', at - 1);
            String whole = s.substring(from, e) + "</math>";
            at = skipTag(e);
            // entities with names are for web pages only: XML wants the characters
            var m = java.util.regex.Pattern.compile("&(?!amp;|lt;|gt;|quot;|apos;|#)\\w+;").matcher(whole);
            io.github.edxx11.quill.math.Xml x = io.github.edxx11.quill.math.Xml.parse(m.replaceAll(r -> java.util.regex.Matcher.quoteReplacement(HtmlText.decode(r.group()).replace("&", "&amp;"))));
            begin(open.peek());
            if (x != null) runs.add(Run.of(io.github.edxx11.quill.model.Formula.ofMathMl(x, "block".equals(x.attributes().get("display")))));
            return;
        }
        if (SKIP.contains(n)) {
            at = skipTag(find("</" + n));
            return;
        }
        if (n.equals("title")) {
            int e = find("</title");
            title = HtmlText.decode(s.substring(at, e)).replaceAll("\\s+", " ").strip();
            at = skipTag(e);
            return;
        }
        Look now = open.peek();
        switch (n) {
            case "br" -> {
                if (!now.pre && !runs.isEmpty()) runs.add(Run.of(Break.LINE));
                else if (now.pre || paraStyle != null) endPara();
                else out.add(Block.Para.of(""));
                return;
            }
            case "hr" -> {
                endPara();
                if (tables.isEmpty()) out.add(a.getOrDefault("class", "").contains("page-break") ? new Block.PageBreak() : new Block.Rule());
                return;
            }
            case "img" -> {
                image(a);
                return;
            }
            case "input" -> {
                if ("checkbox".equalsIgnoreCase(a.get("type"))) {
                    paraStyle = Style.CHECKLIST;
                    paraChecked = a.containsKey("checked");
                }
                return;
            }
            default -> {
                if (VOID.contains(n)) return;
            }
        }
        // <p>, <li>, <td> and <tr> may be left unclosed
        if (n.equals("li")) closeUpTo("li", Set.of("ul", "ol"));
        if (n.equals("p")) closeUpTo("p", Set.of("div", "li", "td", "th", "blockquote", "section"));
        if (n.equals("td") || n.equals("th")) {
            closeUpTo("td", Set.of("tr", "table"));
            closeUpTo("th", Set.of("tr", "table"));
        }
        if (n.equals("tr")) closeUpTo("tr", Set.of("table"));
        if (BLOCKS.contains(n)) endPara();
        Look l = now.in(n);
        l.before = null;
        if (BLOCKS.contains(n) && tables.isEmpty() && !n.equals("body")) {
            String c = property(a.get("style"), "column-count");
            if (c == null) c = property(a.get("style"), "columns");
            if (c != null && c.strip().matches("[2-9]( .*)?")) {
                String gap = property(a.get("style"), "column-gap");
                String rule = property(a.get("style"), "column-rule");
                l.before = columns;
                columns = new Block.Columns(c.strip().charAt(0) - '0', gap == null || length(gap) <= 0 ? Block.Columns.GAP : length(gap), rule != null && !rule.contains("none"));
                out.add(columns);
            }
            if ("column".equals(property(a.get("style"), "break-after")) && a.getOrDefault("class", "").equals("column-break")) out.add(new Block.ColumnBreak());
        }
        switch (n) {
            case "b", "strong" -> l.marks.add(Mark.BOLD);
            case "i", "em", "cite", "dfn", "var" -> l.marks.add(Mark.ITALIC);
            case "u", "ins" -> l.marks.add(Mark.UNDERLINE);
            case "s", "strike", "del" -> l.marks.add(Mark.STRIKE);
            case "code", "kbd", "samp", "tt" -> {
                if (!l.pre) l.marks.add(Mark.CODE);
            }
            case "sup" -> l.marks.add(Mark.SUPERSCRIPT);
            case "sub" -> l.marks.add(Mark.SUBSCRIPT);
            case "mark" -> l.highlight = "FFFF00";
            case "a" -> {
                String h = a.getOrDefault("href", "").strip();
                if (h.startsWith("http://") || h.startsWith("https://") || h.startsWith("mailto:")) l.link = h;
            }
            case "font" -> {
                if (a.containsKey("color")) l.color = color(a.get("color"));
                if (a.containsKey("face")) l.font = family(a.get("face"));
            }
            case "h1" -> l.style = a.getOrDefault("class", "").equals("title") ? Style.TITLE : Style.HEADING1;
            case "h2" -> l.style = Style.HEADING2;
            case "h3", "h4", "h5", "h6" -> l.style = Style.HEADING3;
            case "blockquote" -> l.style = Style.QUOTE;
            case "pre" -> {
                l.style = Style.CODE;
                l.pre = true;
            }
            case "ul", "ol" -> {
                listDepth++;
                l.style = n.equals("ol") ? Style.NUMBERED : a.getOrDefault("class", "").contains("checklist") ? Style.CHECKLIST : Style.BULLET;
            }
            case "li" -> {
                if (!l.style.isList()) l.style = Style.BULLET;
                if (listDepth < 0) listDepth = 0;
                
                String role = a.getOrDefault("aria-checked", "");
                if (!role.isEmpty()) {
                    l.style = Style.CHECKLIST;
                    l.checked = role.equals("true");
                }
            }
            case "table" -> {
                Table t = new Table();
                t.outer = out;
                out = new ArrayList<>();
                tables.push(t);
                l.style = Style.NORMAL;
                l.align = Align.LEFT;
            }
            case "tr" -> {
                if (!tables.isEmpty()) {
                    tables.peek().rows.add(new ArrayList<>());
                    tables.peek().fills.add(new ArrayList<>());
                    tables.peek().spans.add(new ArrayList<>());
                }
            }
            case "td", "th" -> {
                if (n.equals("th")) l.marks.add(Mark.BOLD);
                if (!tables.isEmpty()) {
                    Table t = tables.peek();
                    if (t.rows.isEmpty()) {
                        t.rows.add(new ArrayList<>());
                        t.fills.add(new ArrayList<>());
                        t.spans.add(new ArrayList<>());
                    }
                    if (n.equals("th") && t.rows.size() == 1) t.header = true;
                    String bg = property(a.get("style"), "background-color");
                    if (bg == null) bg = property(a.get("style"), "background");
                    if (bg == null) bg = a.get("bgcolor");
                    String fill = color(bg);
                    t.fills.getLast().add(fill == null ? "" : fill);
                    t.spans.getLast().add(new int[]{span(a.get("colspan")), span(a.get("rowspan"))});
                    out = new ArrayList<>();
                }
            }
            default -> {
            }
        }
        css(l, a.get("style"), n);
        String al = a.get("align");
        if (al != null) l.align = align(al, l.align);
        open.push(l);
        if (n.equals("pre") && at < s.length() && s.charAt(at) == '\n') at++;
    }

    /** Closes a left-open {@code tag}, unless one of {@code stop} is met first. */
    private void closeUpTo(String tag, Set<String> stop) {
        for (Look l : open) {
            if (l.tag.equals(tag)) {
                close(tag);
                return;
            }
            if (stop.contains(l.tag)) return;
        }
    }

    private void close(String n) {
        if (n.equals("br")) {
            endPara();
            return;
        }
        if (n.equals("p") && open.stream().noneMatch(l -> l.tag.equals("p"))) return;
        if (open.stream().noneMatch(l -> l.tag.equals(n))) return;
        while (open.size() > 1) {
            Look l = open.peek();
            if (BLOCKS.contains(l.tag)) {
                // an empty paragraph is a blank line; an empty wrapper is nothing
                if (l.tag.equals("p") && runs.isEmpty() && paraStyle == null && tables.isEmpty()) out.add(Block.Para.of(""));
                endPara();
            }
            open.pop();
            if (l.before != null) out.add(columns = l.before);
            switch (l.tag) {
                case "ul", "ol" -> listDepth--;
                case "td", "th" -> {
                    if (!tables.isEmpty() && !tables.peek().rows.isEmpty()) {
                        tables.peek().rows.getLast().add(cellOf(out));
                        out = new ArrayList<>();
                    }
                }
                case "table" -> endTable();
                default -> {
                }
            }
            if (l.tag.equals(n)) return;
        }
    }

    private static List<Block.Para> cellOf(List<Block> in) {
        List<Block.Para> cell = new ArrayList<>();
        for (Block b : in) {
            if (b instanceof Block.Para p) cell.add(p);
            else if (b instanceof Block.Table t) for (var row : t.rows()) for (var c : row) cell.addAll(c);
        }
        return cell;
    }

    private void endTable() {
        if (tables.isEmpty()) return;
        Table t = tables.pop();
        List<Block> stray = out;   // text in a table but in no cell (a caption)
        out = t.outer;
        for (Block b : stray) if (b instanceof Block.Para p && !p.runs().isEmpty()) out.add(p);
        // HTML leaves out the cells a merged one covers: put them back, so that every row has every column
        List<List<List<Block.Para>>> rows = new ArrayList<>();
        List<List<String>> fills = new ArrayList<>();
        List<Block.Table.Merge> merges = new ArrayList<>();
        List<int[]> open = new ArrayList<>();   // {column, columns, rows still to cover}
        int cells = 0;
        for (int i = 0; i < t.rows.size(); i++) {
            List<List<Block.Para>> row = new ArrayList<>();
            List<String> fill = new ArrayList<>();
            List<int[]> next = new ArrayList<>();
            for (int k = 0; ; k++) {
                for (int[] o; (o = over(open, row.size())) != null; ) pad(row, fill, o[0] + o[1]);
                if (k >= t.rows.get(i).size()) break;
                int[] s = k < t.spans.get(i).size() ? t.spans.get(i).get(k) : new int[]{1, 1};
                int down = Math.min(s[1], t.rows.size() - i);
                if (s[0] > 1 || down > 1) merges.add(new Block.Table.Merge(rows.size(), row.size(), down, s[0]));
                if (down > 1) next.add(new int[]{row.size(), s[0], down});
                int end = row.size() + s[0];
                row.add(t.rows.get(i).get(k));
                fill.add(k < t.fills.get(i).size() ? t.fills.get(i).get(k) : "");
                pad(row, fill, end);
                cells++;
            }
            for (int[] o : open) pad(row, fill, o[0] + o[1]);
            open.addAll(next);
            open.replaceAll(o -> new int[]{o[0], o[1], o[2] - 1});
            open.removeIf(o -> o[2] < 1);
            if (row.isEmpty()) continue;
            rows.add(row);
            fills.add(fill);
        }
        // a single cell is a page layout trick, not a table
        if (cells == 1) for (var row : t.rows) for (var c : row) out.addAll(c);
        else if (!rows.isEmpty()) out.add(new Block.Table(rows, t.header, List.of(), fills, merges));
    }

    private static int[] over(List<int[]> open, int col) {
        for (int[] o : open) if (col >= o[0] && col < o[0] + o[1]) return o;
        return null;
    }

    private static void pad(List<List<Block.Para>> row, List<String> fill, int to) {
        while (row.size() < to) {
            row.add(new ArrayList<>());
            fill.add("");
        }
    }

    private static int span(String s) {
        try {
            return s == null ? 1 : Math.max(1, Math.min(64, Integer.parseInt(s.strip())));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    // ------------------------------------------------------------------------------------------- text

    private void text(String t) {
        Look l = open.peek();
        if (l.pre) {
            String[] lines = t.replace("\r", "").split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) {
                    begin(l);
                    endPara();
                }
                if (!lines[i].isEmpty()) add(l, lines[i]);
            }
            return;
        }
        // runs of white space are one space, and none at the start of a paragraph
        String x = t.replaceAll("[ \\t\\r\\n\\f]+", " ").replace('\u00A0', ' ');
        boolean afterSpace = runs.isEmpty() || runs.getLast().inline() == null && runs.getLast().text().endsWith(" ");
        if (afterSpace && x.startsWith(" ") && !t.startsWith("\u00A0")) x = x.substring(1);
        if (!x.isEmpty()) add(l, x);
    }

    private void begin(Look l) {
        if (paraStyle == null) paraStyle = l.style;
        if (paraAlign == null) paraAlign = l.align;
        paraChecked |= l.checked;
    }

    private void add(Look l, String t) {
        begin(l);
        runs.add(new Run(t, l.marks, l.link, l.font, l.size, l.color, l.highlight, null, null));
    }

    private void endPara() {
        if (paraStyle == null && runs.isEmpty()) return;
        if (!runs.isEmpty() && open.peek() != null && !open.peek().pre) {
            Run last = runs.getLast();
            if (last.inline() == null && last.text().endsWith(" ")) runs.set(runs.size() - 1, last.withText(last.text().stripTrailing()));
        }
        Style st = paraStyle == null ? Style.NORMAL : paraStyle;
        // headings are bold by nature: saying so again would leave marks behind when the style changes
        if (st.isHeading()) runs.replaceAll(HtmlReader::unbold);
        // a second paragraph inside a list item isn't another item
        out.add(new Block.Para(st, paraAlign, Math.max(0, listDepth), runs, ParaFormat.DEFAULT.withChecked(paraChecked)));
        runs = new ArrayList<>();
        paraStyle = null;
        paraAlign = null;
        paraChecked = false;
    }

    private static Run unbold(Run r) {
        if (!r.has(Mark.BOLD)) return r;
        EnumSet<Mark> m = EnumSet.copyOf(r.marks());
        m.remove(Mark.BOLD);
        return r.withMarks(m);
    }

    private void image(Map<String, String> a) {
        String src = a.getOrDefault("src", "");
        String alt = a.getOrDefault("alt", "").strip();
        Look l = open.peek();
        if (src.startsWith("data:image/") && src.contains(";base64,")) {
            try {
                byte[] data = Base64.getMimeDecoder().decode(src.substring(src.indexOf(',') + 1));
                Picture p = Pictures.of(data, alt, 451f, 620f);
                float w = length(first(property(a.get("style"), "width"), a.get("width")));
                float h = length(first(property(a.get("style"), "height"), a.get("height")));
                if (w > 0) p = p.sized(w, h > 0 ? h : p.height() * w / p.width());
                begin(l);
                runs.add(new Run(Run.OBJECT, l.marks, l.link, null, 0f, null, null, p, null));
                return;
            } catch (IOException | IllegalArgumentException e) {
                // show its description instead
            }
        }
        if (!alt.isEmpty()) add(l, "[" + alt + "]");
    }

    private static String first(String a, String b) {
        return a != null ? a : b;
    }

    // ------------------------------------------------------------------------------------ inline styles

    private void css(Look l, String style, String tag) {
        if (style == null) return;
        String w = property(style, "font-weight");
        if (w != null) {
            boolean bold = w.startsWith("bold") || w.matches("[6-9]00");
            if (bold) l.marks.add(Mark.BOLD);
            else l.marks.remove(Mark.BOLD);   // Google Docs wraps everything in <b style="font-weight:normal">
        }
        String i = property(style, "font-style");
        if (i != null) {
            if (i.startsWith("italic") || i.startsWith("oblique")) l.marks.add(Mark.ITALIC);
            else l.marks.remove(Mark.ITALIC);
        }
        String d = first(property(style, "text-decoration"), property(style, "text-decoration-line"));
        if (d != null) {
            if (d.contains("underline") && l.link == null) l.marks.add(Mark.UNDERLINE);
            if (d.contains("line-through")) l.marks.add(Mark.STRIKE);
        }
        String va = property(style, "vertical-align");
        if ("super".equals(va)) l.marks.add(Mark.SUPERSCRIPT);
        if ("sub".equals(va)) l.marks.add(Mark.SUBSCRIPT);
        String c = color(property(style, "color"));
        // plain black (or near it) is how pages say "ordinary text"
        if (c != null) l.color = plain(c) || l.link != null ? null : c;
        if (!BLOCKS.contains(tag)) {
            String bg = color(first(property(style, "background-color"), property(style, "background")));
            if (bg != null) l.highlight = bg.equals("FFFFFF") ? null : bg;
            String f = property(style, "font-family");
            if (f != null) l.font = family(f);
            float size = length(property(style, "font-size"));
            if (size > 0) l.size = Math.abs(size - l.style.points()) < 0.3f ? 0 : size;
        }
        String ta = property(style, "text-align");
        if (ta != null) l.align = align(ta, l.align);
    }

    private static boolean plain(String hex) {
        int v = Integer.parseInt(hex, 16);
        int r = v >> 16;
        int g = v >> 8 & 255;
        int b = v & 255;
        return Math.max(r, Math.max(g, b)) <= 0x44 && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) <= 12;
    }

    static String property(String style, String name) {
        if (style == null) return null;
        for (String decl : style.split(";")) {
            int c = decl.indexOf(':');
            if (c > 0 && decl.substring(0, c).strip().equalsIgnoreCase(name)) {
                return decl.substring(c + 1).replace("!important", "").strip().toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    private static Align align(String v, Align otherwise) {
        return switch (v.strip().toLowerCase(Locale.ROOT)) {
            case "center", "middle" -> Align.CENTER;
            case "right", "end" -> Align.RIGHT;
            case "justify" -> Align.JUSTIFY;
            case "left", "start" -> Align.LEFT;
            default -> otherwise;
        };
    }

    /** A CSS length in points: "12pt", "16px", "1.5em", or a bare number of pixels. */
    static float length(String v) {
        if (v == null) return 0f;
        String t = v.strip().toLowerCase(Locale.ROOT);
        String num = t.replaceAll("[a-z%]+$", "").strip();
        try {
            float f = Float.parseFloat(num);
            return switch (t.substring(num.length()).strip()) {
                case "pt" -> f;
                case "in" -> f * 72f;
                case "cm" -> f * 72f / 2.54f;
                case "mm" -> f * 72f / 25.4f;
                case "em", "rem" -> f * 12f;
                case "px", "" -> f * 0.75f;
                default -> 0f;
            };
        } catch (NumberFormatException e) {
            return 0f;
        }
    }

    private static final Map<String, String> NAMES = Map.ofEntries(Map.entry("black", "000000"), Map.entry("white", "FFFFFF"),
            Map.entry("red", "FF0000"), Map.entry("green", "008000"), Map.entry("lime", "00FF00"), Map.entry("blue", "0000FF"),
            Map.entry("navy", "000080"), Map.entry("yellow", "FFFF00"), Map.entry("orange", "FFA500"), Map.entry("purple", "800080"),
            Map.entry("gray", "808080"), Map.entry("grey", "808080"), Map.entry("silver", "C0C0C0"), Map.entry("maroon", "800000"),
            Map.entry("teal", "008080"), Map.entry("aqua", "00FFFF"), Map.entry("cyan", "00FFFF"), Map.entry("magenta", "FF00FF"),
            Map.entry("fuchsia", "FF00FF"), Map.entry("olive", "808000"), Map.entry("pink", "FFC0CB"), Map.entry("brown", "A52A2A"));

    /** A CSS colour as six hex digits; null for none, transparent, or anything unknown. */
    static String color(String v) {
        if (v == null) return null;
        String t = v.strip().toLowerCase(Locale.ROOT);
        if (t.matches("#[0-9a-f]{3}")) t = "#" + t.charAt(1) + t.charAt(1) + t.charAt(2) + t.charAt(2) + t.charAt(3) + t.charAt(3);
        if (t.matches("#?[0-9a-f]{6}")) return Run.hex(t);
        if (t.startsWith("rgb")) {
            String[] n = t.replaceAll("^rgba?\\(|\\).*$", "").split("[,/\\s]+");
            try {
                if (n.length > 3 && Float.parseFloat(n[3].replace("%", "")) == 0f) return null;
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < 3; i++) b.append(String.format("%02X", Math.max(0, Math.min(255, Math.round(Float.parseFloat(n[i]))))));
                return b.toString();
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                return null;
            }
        }
        return NAMES.get(t);
    }

    /** The first real font in a font-family list. */
    private static String family(String v) {
        for (String f : v.split(",")) {
            String n = f.replace("\"", "").replace("'", "").replace("&quot;", "").strip();
            if (n.isEmpty() || n.startsWith("-") || Set.of("inherit", "initial", "serif", "sans-serif", "monospace", "system-ui", "cursive").contains(n)) continue;
            // CSS names come in any case: "times new roman"
            StringBuilder b = new StringBuilder();
            for (String word : n.split("\\s+")) {
                if (!b.isEmpty()) b.append(' ');
                b.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
            return b.toString();
        }
        return null;
    }

    private int find(String what) {
        for (int i = at; i + what.length() <= s.length(); i++) if (s.regionMatches(true, i, what, 0, what.length())) return i;
        return s.length();
    }

    private int skipTag(int from) {
        int e = s.indexOf('>', from);
        return e < 0 ? s.length() : e + 1;
    }
}
