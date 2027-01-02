package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Inline;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads OpenDocument texts (.odt, .ott, .fodt), as LibreOffice, OpenOffice and Google Docs write them. */
public final class OdtReader {

    private static final long MAX_PART = 256L * 1024 * 1024;

    /** A style's properties, with its parents' filled in when asked. */
    private static final class Props {
        String parent;
        String display;
        final Map<String, String> text = new HashMap<>();
        final Map<String, String> para = new HashMap<>();
        final Map<String, String> other = new HashMap<>();
        Block.Columns columns;
        /** Set by hand on this piece of text, rather than a style the writer named. */
        boolean automatic;
    }

    private final Map<String, Props> styles = new HashMap<>();
    private Block.Columns columns = Block.Columns.ONE;
    /** List style -> bullet of each level, or null where the level is numbered. */
    private final Map<String, Map<Integer, String>> lists = new HashMap<>();
    private final Map<String, byte[]> parts;
    private final List<Block> body = new ArrayList<>();
    /** Where paragraphs go: the body, or a table cell's own list. */
    private List<Block> out = body;
    private final Map<String, Comment> remarks = new HashMap<>();
    private Comment remark;

    private OdtReader(Map<String, byte[]> parts) {
        this.parts = parts;
    }

    static boolean looksLike(byte[] data) {
        // the first entry is "mimetype", stored, so the type itself starts at byte 38
        String head = new String(data, 0, Math.min(data.length, 120), java.nio.charset.StandardCharsets.ISO_8859_1);
        return head.contains("mimetypeapplication/vnd.oasis.opendocument.text")
                || !head.startsWith("PK") && head.stripLeading().startsWith("<?xml") && new String(data, 0, Math.min(data.length, 4096), java.nio.charset.StandardCharsets.UTF_8).contains("opendocument.text");
    }

    public static Doc read(byte[] data) throws IOException {
        Map<String, byte[]> parts = new HashMap<>();
        if (data.length > 2 && data[0] == 'P' && data[1] == 'K') {
            long total = 0;
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                    String n = e.getName();
                    if (e.isDirectory() || !(n.equals("content.xml") || n.equals("styles.xml") || n.equals("meta.xml") || n.startsWith("Pictures/") || n.matches("[^/]+/content\\.xml") || n.startsWith("media/"))) continue;
                    byte[] b = zip.readNBytes((int) MAX_PART + 1);
                    if (b.length > MAX_PART || (total += b.length) > 4 * MAX_PART) throw new IOException("This .odt is too big to open safely.");
                    parts.put(n, b);
                }
            } catch (IllegalArgumentException e) {
                throw new IOException("This isn't a readable .odt file (" + e.getMessage() + ").", e);
            }
            if (!parts.containsKey("content.xml")) throw new IOException("This isn't an OpenDocument text, or it's protected with a password.");
        } else {
            for (String n : new String[]{"content.xml", "styles.xml", "meta.xml"}) parts.put(n, data);   // "flat" .fodt: everything in one file
        }
        return read(parts);
    }

    /** The document in an .odt file that's already unzipped. */
    static Doc read(Map<String, byte[]> parts) throws IOException {
        return new OdtReader(parts).read();
    }

    private static Element parse(byte[] data) throws IOException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);   // OpenDocument's prefixes are fixed in practice
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setExpandEntityReferences(false);
            var b = f.newDocumentBuilder();
            b.setErrorHandler(null);
            return b.parse(new ByteArrayInputStream(data)).getDocumentElement();
        } catch (Exception e) {
            throw new IOException("The OpenDocument file is damaged: " + e.getMessage(), e);
        }
    }

    private static List<Element> children(Node n) {
        List<Element> l = new ArrayList<>();
        for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) if (c instanceof Element e) l.add(e);
        return l;
    }

    private static Element find(Element in, String name) {
        if (in.getTagName().equals(name)) return in;
        var l = in.getElementsByTagName(name);
        return l.getLength() == 0 ? null : (Element) l.item(0);
    }

    private Doc read() throws IOException {
        Element content = parse(parts.get("content.xml"));
        Element styleDoc = parts.containsKey("styles.xml") ? parse(parts.get("styles.xml")) : null;
        if (styleDoc != null) readStyles(styleDoc);
        readStyles(content);
        String title = "";
        String author = "";
        if (parts.containsKey("meta.xml")) {
            Element m = parse(parts.get("meta.xml"));
            Element t = find(m, "dc:title");
            Element a = find(m, "meta:initial-creator");
            if (a == null || a.getTextContent().isBlank()) a = find(m, "dc:creator");
            title = t == null ? "" : t.getTextContent().strip();
            author = a == null ? "" : a.getTextContent().strip();
        }
        Element text = find(content, "office:text");
        if (text == null) throw new IOException("This OpenDocument file isn't a text document.");
        boolean tracking = readChanges(text);
        blocks(text, -1, null);
        return new Doc(page(styleDoc == null ? content : styleDoc, new Doc.Meta(title, author, Doc.PageSize.A4, 1134)).withTracking(tracking), tidy());
    }

    /** The empty paragraphs around page breaks are how the break is written, not lines somebody typed. */
    private List<Block> tidy() {
        while (body.size() > 1 && body.getLast() instanceof Block.Para p && p.runs().isEmpty() && body.get(body.size() - 2) instanceof Block.Table) body.removeLast();
        return Block.Columns.tidy(body);
    }

    // ----------------------------------------------------------------------------------------- styles

    private void readStyles(Element root) {
        for (String group : new String[]{"office:styles", "office:automatic-styles"}) {
            var found = root.getTagName().equals(group) ? null : root.getElementsByTagName(group);
            if (found == null) continue;
            for (int i = 0; i < found.getLength(); i++) {
                for (Element e : children(found.item(i))) {
                    if (e.getTagName().equals("style:style")) {
                        Props p = new Props();
                        p.parent = e.getAttribute("style:parent-style-name");
                        p.display = e.getAttribute("style:display-name");
                        p.automatic = group.endsWith("automatic-styles");
                        for (Element k : children(e)) {
                            var into = switch (k.getTagName()) {
                                case "style:text-properties" -> p.text;
                                case "style:paragraph-properties" -> p.para;
                                default -> p.other;
                            };
                            Element cols = k.getTagName().equals("style:section-properties") ? find(k, "style:columns") : null;
                            if (cols != null && num(cols.getAttribute("fo:column-count"), 1) > 1) {
                                float gap = HtmlReader.length(cols.getAttribute("fo:column-gap"));
                                List<Element> each = children(cols).stream().filter(x -> x.getTagName().equals("style:column")).toList();
                                // other programs give each column its own edges instead
                                if (gap <= 0 && each.size() > 1) gap = HtmlReader.length(each.get(0).getAttribute("fo:end-indent")) + HtmlReader.length(each.get(1).getAttribute("fo:start-indent"));
                                p.columns = new Block.Columns((int) num(cols.getAttribute("fo:column-count"), 1), gap > 0 ? gap : cols.hasAttribute("fo:column-gap") || !each.isEmpty() ? 0 : Block.Columns.GAP, find(cols, "style:column-sep") != null);
                            }
                            var at = k.getAttributes();
                            for (int j = 0; j < at.getLength(); j++) into.put(at.item(j).getNodeName(), at.item(j).getNodeValue());
                        }
                        String list = e.getAttribute("style:list-style-name");
                        if (!list.isEmpty()) p.other.put("list", list);
                        styles.put(e.getAttribute("style:family") + "/" + e.getAttribute("style:name"), p);
                    } else if (e.getTagName().equals("text:list-style")) {
                        Map<Integer, String> levels = new HashMap<>();
                        for (Element k : children(e)) {
                            int level = (int) num(k.getAttribute("text:level"), 1);
                            if (!k.getTagName().endsWith("-number")) levels.put(level, k.getAttribute("text:bullet-char"));
                            else if (k.getAttribute("style:num-format").isEmpty()) levels.put(level, "");
                        }
                        lists.put(e.getAttribute("style:name"), levels);
                    }
                }
            }
        }
    }

    private static float num(String s, float otherwise) {
        try {
            return s == null || s.isEmpty() ? otherwise : Float.parseFloat(s);
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** What a named paragraph style stands for, going up through its parents. */
    private Style kind(String name) {
        Set<String> seen = new HashSet<>();
        for (String n = name; n != null && !n.isEmpty() && seen.add(n); ) {
            Props p = styles.get("paragraph/" + n);
            String d = p != null && !p.display.isEmpty() ? p.display : n.replace("_20_", " ");
            Style s = switch (d.toLowerCase(Locale.ROOT)) {
                case "preformatted text" -> Style.CODE;
                case "quotations" -> Style.QUOTE;
                case "subtitle" -> Style.HEADING3;
                default -> DocxReader.byName(d);
            };
            if (s != null) return s.isList() ? Style.NORMAL : s;   // lists come from text:list
            n = p == null ? null : p.parent;
        }
        return Style.NORMAL;
    }

    /** A property set by hand on a paragraph: from its automatic style only. */
    private String own(String style, String key) {
        Props p = styles.get("paragraph/" + style);
        return p == null || !p.automatic ? null : p.para.get(key);
    }

    // ------------------------------------------------------------------------------------------- body

    private void blocks(Element in, int level, String list) throws IOException {
        for (Element e : children(in)) {
            switch (e.getTagName()) {
                case "text:p", "text:h" -> para(e, level, list);
                case "text:list" -> {
                    String own = e.getAttribute("text:style-name");
                    blocks(e, level + 1, own.isEmpty() ? list : own);
                }
                case "text:section" -> {
                    Props p = styles.get("section/" + e.getAttribute("text:style-name"));
                    Block.Columns c = p == null || out != body ? null : p.columns;
                    Block.Columns was = columns;
                    if (c != null) out.add(columns = c);
                    blocks(e, level, list);
                    if (c != null) out.add(columns = was);
                }
                case "text:list-item", "text:list-header" -> blocks(e, level, list);
                case "text:table-of-content" -> {
                    if (out == body) out.add(new Block.Contents());
                }
                case "text:alphabetical-index", "text:illustration-index", "text:bibliography", "text:user-index" -> {
                    Element b = find(e, "text:index-body");
                    if (b != null) blocks(b, level, list);
                }
                case "text:index-title" -> blocks(e, level, list);
                case "table:table" -> table(e);
                default -> {
                    // settings, forms and change records hold nothing to show
                }
            }
        }
    }

    /** What a paragraph is, apart from its words. */
    private record Shape(Style style, Align align, int level, ParaFormat format) {
        Block.Para with(List<Run> runs, Change end) {
            return new Block.Para(style, align, level, runs, format, end);
        }
    }

    /** The paragraph being read. It turns into another where the end of one was taken out, with changes tracked. */
    private Shape shape;

    private Shape shape(Element e, int level, String list) {
        String name = e.getAttribute("text:style-name");
        Style st = kind(name);
        if (e.getTagName().equals("text:h") && !st.isHeading()) {
            st = switch ((int) num(e.getAttribute("text:outline-level"), 1)) {
                case 1 -> Style.HEADING1;
                case 2 -> Style.HEADING2;
                default -> Style.HEADING3;
            };
        }
        boolean checked = false;
        if (level >= 0 && !st.isHeading()) {
            Map<Integer, String> levels = lists.getOrDefault(list, Map.of());
            String bullet = levels.get(level + 1);
            st = bullet == null ? levels.isEmpty() && !lists.containsKey(list) ? Style.BULLET : Style.NUMBERED : Style.BULLET;
            if (bullet != null && "\u2610".equals(bullet)) st = Style.CHECKLIST;
            if (bullet != null && ("\u2611".equals(bullet) || "\u2612".equals(bullet))) {
                st = Style.CHECKLIST;
                checked = true;
            }
        }
        Align al = switch (String.valueOf(own(name, "fo:text-align"))) {
            case "center" -> Align.CENTER;
            case "end", "right" -> Align.RIGHT;
            case "justify" -> Align.JUSTIFY;
            default -> Align.LEFT;
        };
        String lh = own(name, "fo:line-height");
        float line = lh != null && lh.endsWith("%") ? num(lh.replace("%", ""), 0) / 100f : 0f;
        float left = HtmlReader.length(own(name, "fo:margin-left"));
        ParaFormat f = new ParaFormat(line, space(own(name, "fo:margin-top")), space(own(name, "fo:margin-bottom")),
                st.isList() ? 0 : left > 0 ? left - (st == Style.QUOTE ? DocxWriter.QUOTE_INDENT : 0) : 0,
                st.isList() ? 0 : HtmlReader.length(own(name, "fo:text-indent")), checked);
        return new Shape(st, al, Math.max(0, level), f);
    }

    private void para(Element e, int level, String list) throws IOException {
        String name = e.getAttribute("text:style-name");
        Props whole = styles.get("paragraph/" + name);
        String display = whole == null || whole.display.isEmpty() ? name.replace("_20_", " ") : whole.display;
        List<Run> runs = new ArrayList<>();
        List<Block> pieces = new ArrayList<>();
        Look look = new Look();
        if (whole != null && whole.automatic) look = look.with(whole.text, false);
        shape = shape(e, level, list);
        inline(e, look, null, runs, () -> {
            pieces.add(shape.with(new ArrayList<>(runs), change));
            runs.clear();
        });
        if (display.equals("Horizontal Line") && runs.isEmpty() && pieces.isEmpty() && out == body) {
            out.add(new Block.Rule());
            return;
        }
        if ("page".equals(any(name, "fo:break-before")) && out == body && !body.isEmpty()) out.add(new Block.PageBreak());
        if ("column".equals(any(name, "fo:break-before")) && out == body && !body.isEmpty()) out.add(new Block.ColumnBreak());
        boolean column = "column".equals(any(name, "fo:break-after")) && out == body;
        boolean after = column || "page".equals(any(name, "fo:break-after")) && out == body;
        out.addAll(pieces);
        if (!after || !runs.isEmpty()) out.add(shape.with(runs, change));
        if (after) out.add(column ? new Block.ColumnBreak() : new Block.PageBreak());
    }

    private static float space(String v) {
        return v == null ? -1f : HtmlReader.length(v);
    }

    /** A paragraph property from a style or any of its parents. */
    private String any(String style, String key) {
        Set<String> seen = new HashSet<>();
        for (String n = style; n != null && !n.isEmpty() && seen.add(n); ) {
            Props p = styles.get("paragraph/" + n);
            if (p == null) return null;
            if (p.para.containsKey(key)) return p.para.get(key);
            n = p.parent;
        }
        return null;
    }

    /** Character formatting while walking into spans. */
    private record Look(Set<Mark> marks, String font, float size, String color, String highlight) {
        Look() {
            this(Set.of(), null, 0f, null, null);
        }

        Look with(Map<String, String> p, boolean spans) {
            EnumSet<Mark> m = EnumSet.noneOf(Mark.class);
            m.addAll(marks);
            set(m, Mark.BOLD, p.get("fo:font-weight"), "normal");
            set(m, Mark.ITALIC, p.get("fo:font-style"), "normal");
            set(m, Mark.UNDERLINE, p.get("style:text-underline-style"), "none");
            set(m, Mark.STRIKE, p.get("style:text-line-through-style"), "none");
            String pos = p.get("style:text-position");
            if (pos != null) {
                m.remove(Mark.SUPERSCRIPT);
                m.remove(Mark.SUBSCRIPT);
                float up = pos.startsWith("super") ? 1 : pos.startsWith("sub") ? -1 : num(pos.split("[ %]")[0], 0);
                if (up > 0) m.add(Mark.SUPERSCRIPT);
                if (up < 0) m.add(Mark.SUBSCRIPT);
            }
            String fam = p.getOrDefault("fo:font-family", p.get("style:font-name"));
            String fo = font;
            if (fam != null) {
                fam = fam.replace("'", "").replace("\"", "").split(",")[0].replaceAll("\\d+$", "").strip();
                if (DocxReader.isMonospace(fam)) m.add(Mark.CODE);
                else fo = fam;
            }
            float sz = HtmlReader.length(p.get("fo:font-size"));
            String c = p.containsKey("fo:color") ? Run.hex(p.get("fo:color")) : color;
            String bg = p.get("fo:background-color");
            return new Look(m, fo, sz > 0 ? sz : size, "true".equals(p.get("style:use-window-font-color")) ? null : c,
                    bg == null ? highlight : Run.hex(bg));
        }

        private static void set(Set<Mark> m, Mark mark, String v, String off) {
            if (v == null) return;
            if (v.equals(off)) m.remove(mark);
            else m.add(mark);
        }
    }

    private void inline(Element in, Look look, String link, List<Run> runs, Runnable lineBreak) throws IOException {
        for (Node n = in.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE) {
                String s = n.getNodeValue().replaceAll("[ \\t\\r\\n]+", " ");
                boolean spaced = runs.isEmpty() || runs.getLast().inline() == null && runs.getLast().text().endsWith(" ");
                if (spaced && s.startsWith(" ") && !(n.getPreviousSibling() instanceof Element)) s = s.substring(1);
                add(runs, s, look, link);
                continue;
            }
            if (!(n instanceof Element e)) continue;
            switch (e.getTagName()) {
                case "text:span" -> {
                    Look l = look;
                    // named character styles count too, from the outermost parent in
                    List<Props> chain = new ArrayList<>();
                    Set<String> seen = new HashSet<>();
                    for (String s = e.getAttribute("text:style-name"); s != null && !s.isEmpty() && seen.add(s); ) {
                        Props p = styles.get("text/" + s);
                        if (p == null) break;
                        chain.addFirst(p);
                        s = p.parent;
                    }
                    for (Props p : chain) l = l.with(p.text, true);
                    inline(e, l, link, runs, lineBreak);
                }
                case "text:a" -> {
                    String h = e.getAttribute("xlink:href");
                    inline(e, look, h.startsWith("http://") || h.startsWith("https://") || h.startsWith("mailto:") ? h : null, runs, lineBreak);
                }
                case "text:s" -> add(runs, " ".repeat((int) Math.max(1, Math.min(1000, num(e.getAttribute("text:c"), 1)))), look, link);
                case "text:tab" -> add(runs, "\t", look, link);
                case "text:line-break" -> runs.add(Run.of(Break.LINE).withChange(change));
                case "text:soft-page-break", "text:bookmark", "text:bookmark-start", "text:bookmark-end", "text:tracked-changes" -> {
                }
                case "text:change-start" -> change = changes.get(e.getAttribute("text:change-id"));
                case "text:change-end" -> change = null;
                case "text:change" -> {
                    Element gone = deleted.get(e.getAttribute("text:change-id"));
                    if (gone == null) break;
                    Change before = change;
                    change = changes.get(e.getAttribute("text:change-id"));
                    Comment around = remark;   // what was taken out has its own
                    remark = null;
                    takenOut(gone, -1, "", new boolean[]{true}, look, link, runs, lineBreak);
                    remark = around;
                    change = before;
                }
                case "text:note" -> {
                    Element b = find(e, "text:note-body");
                    if (b != null) object(runs, new Note(words(b)), look, null);
                }
                case "office:annotation" -> {
                    Element who = find(e, "dc:creator");
                    StringBuilder text = new StringBuilder();
                    for (Element p : children(e)) if (p.getTagName().equals("text:p") || p.getTagName().equals("text:list")) text.append(text.isEmpty() ? "" : "\n").append(words(p));
                    Comment c = new Comment(who == null ? "" : who.getTextContent(), text.toString());
                    String id = e.getAttribute("office:name");
                    if (id.isEmpty()) break;   // a comment on a spot, not on words: nothing to hang it on
                    remarks.put(id, c);
                    remark = c;
                }
                case "office:annotation-end" -> {
                    if (remarks.get(e.getAttribute("office:name")) == remark) remark = null;
                }
                case "draw:frame" -> frame(e, look, link, runs);
                case "draw:a" -> inline(e, look, link, runs, lineBreak);
                default -> inline(e, look, link, runs, lineBreak);   // fields and the rest: what they show
            }
        }
    }

    private void takenOut(Element in, int level, String list, boolean[] first, Look look, String link, List<Run> runs, Runnable lineBreak) throws IOException {
        for (Element p : children(in)) {
            switch (p.getTagName()) {
                case "text:list" -> takenOut(p, level + 1, p.getAttribute("text:style-name").isEmpty() ? list : p.getAttribute("text:style-name"), first, look, link, runs, lineBreak);
                case "text:list-item", "text:list-header" -> takenOut(p, level, list, first, look, link, runs, lineBreak);
                case "text:p", "text:h" -> {
                    if (!first[0]) {
                        lineBreak.run();   // the end of a paragraph was taken out too
                        shape = shape(p, level, list);
                    }
                    first[0] = false;
                    inline(p, look, link, runs, lineBreak);
                }
                default -> {
                    // who and when
                }
            }
        }
    }

    /** The tracked change being read, and all of them by number; what was taken out is kept apart from the text. */
    private Change change;
    private final Map<String, Change> changes = new HashMap<>();
    private final Map<String, Element> deleted = new HashMap<>();

    /** Reads the list of tracked changes. True if the document asks for more to be tracked. */
    private boolean readChanges(Element text) {
        Element list = null;
        for (Element e : children(text)) if (e.getTagName().equals("text:tracked-changes")) list = e;
        if (list == null) return false;
        for (Element region : children(list)) {
            String id = region.getAttribute("text:id").isEmpty() ? region.getAttribute("xml:id") : region.getAttribute("text:id");
            for (Element e : children(region)) {
                boolean out = e.getTagName().equals("text:deletion");
                if (!out && !e.getTagName().equals("text:insertion")) continue;
                Element who = find(e, "dc:creator");
                Element when = find(e, "dc:date");
                changes.put(id, new Change(!out, who == null ? "" : who.getTextContent(), when == null || when.getTextContent().startsWith("1970-01-01T00:00:00") ? "" : when.getTextContent().replaceFirst("\\.\\d+$", "") + "Z"));
                if (out) deleted.put(id, e);
            }
        }
        return !"false".equals(list.getAttribute("text:track-changes"));
    }

    private static String words(Element e) {
        return e.getTextContent().replaceAll("\\s+", " ").strip();
    }

    private void add(List<Run> runs, String s, Look l, String link) {
        if (!s.isEmpty()) runs.add(new Run(s, l.marks(), link, l.font(), l.size(), l.color(), l.highlight(), null, remark, change));
    }

    private void object(List<Run> runs, Inline o, Look l, String link) {
        runs.add(new Run(Run.OBJECT, o instanceof Note ? Set.of() : l.marks(), link, null, 0f, null, null, o, remark, change));
    }

    private static io.github.edxx11.quill.math.Xml xml(Element e, int depth) {
        java.util.Map<String, String> a = new java.util.HashMap<>();
        for (int i = 0; i < e.getAttributes().getLength(); i++) a.put(e.getAttributes().item(i).getNodeName().replaceFirst(".*:", ""), e.getAttributes().item(i).getNodeValue());
        List<io.github.edxx11.quill.math.Xml> in = new ArrayList<>();
        if (depth < 300) for (Element c : children(e)) in.add(xml(c, depth + 1));
        return new io.github.edxx11.quill.math.Xml("", e.getTagName().replaceFirst(".*:", ""), a, in, in.isEmpty() ? e.getTextContent() : "");
    }

    private void frame(Element e, Look look, String link, List<Run> runs) throws IOException {
        Element desc = find(e, "svg:desc");
        String alt = desc == null ? "" : words(desc);
        float w = HtmlReader.length(e.getAttribute("svg:width"));
        float h = HtmlReader.length(e.getAttribute("svg:height"));
        for (Element o : children(e)) {
            if (!o.getTagName().equals("draw:object")) continue;
            byte[] inside = parts.get(o.getAttribute("xlink:href").replaceFirst("^\\./", "").replaceFirst("/$", "") + "/content.xml");
            io.github.edxx11.quill.math.Xml math = null;
            if (inside != null && inside.length < 4_000_000) math = io.github.edxx11.quill.math.Xml.parse(new String(inside, java.nio.charset.StandardCharsets.UTF_8).replaceFirst("(?s)<!DOCTYPE[^>]*>", ""));
            else if (find(o, "math:math") != null || find(o, "math") != null) math = xml(find(o, "math:math") != null ? find(o, "math:math") : find(o, "math"), 0);
            if (math == null || !math.name().equals("math")) continue;
            object(runs, io.github.edxx11.quill.model.Formula.ofMathMl(math, "block".equals(math.attributes().get("display"))), look, link);
            return;
        }
        for (Element img : children(e)) {
            if (!img.getTagName().equals("draw:image")) continue;
            String href = img.getAttribute("xlink:href").replaceFirst("^\\./", "");
            byte[] data = parts.get(href);
            Element inside = find(img, "office:binary-data");
            if (data == null && inside != null) data = java.util.Base64.getMimeDecoder().decode(inside.getTextContent().strip());
            if (data == null || data.length == 0) continue;
            String type = Picture.sniff(data);
            if (type.isEmpty()) type = href.endsWith(".svg") ? "image/svg+xml" : "image/png";
            // LibreOffice stores a drawing and a PNG of it side by side: take the one that can be shown
            boolean more = img.getNextSibling() instanceof Element next && next.getTagName().equals("draw:image");
            if (more && (type.equals("image/svg+xml") || type.contains("mf"))) continue;
            object(runs, new Picture(data, type, w > 0 ? w : 144f, h > 0 ? h : 144f, alt), look, link);
            return;
        }
        Element box = find(e, "draw:text-box");
        if (box != null) {
            add(runs, words(box), look, link);
            return;
        }
        add(runs, alt.isEmpty() ? "[image]" : "[" + alt + "]", look, link);
    }

    // ----------------------------------------------------------------------------------------- tables

    private void table(Element e) throws IOException {
        List<Float> widths = new ArrayList<>();
        List<List<List<Block.Para>>> rows = new ArrayList<>();
        List<List<String>> fills = new ArrayList<>();
        boolean[] header = {false};
        List<Block.Table.Merge> merges = new ArrayList<>();
        rows(e, widths, rows, fills, merges, header, false);
        if (rows.isEmpty()) return;
        if (header[0]) fills.getFirst().replaceAll(f -> DocxWriter.HEADER_FILL.equals(Run.hex(f)) ? "" : f);
        if (out != body) {   // a table in a table cell: its text
            for (var r : rows) {
                List<String> cells = new ArrayList<>();
                for (var c : r) cells.add(Block.Table.cellText(c));
                out.add(Block.Para.of(String.join("\t", cells)));
            }
            return;
        }
        out.add(new Block.Table(rows, header[0], widths, fills, merges));
    }

    private void rows(Element in, List<Float> widths, List<List<List<Block.Para>>> rows, List<List<String>> fills, List<Block.Table.Merge> merges, boolean[] header, boolean head) throws IOException {
        for (Element k : children(in)) {
            switch (k.getTagName()) {
                case "table:table-columns", "table:table-header-columns", "table:table-column-group", "table:table-rows", "table:table-row-group" -> rows(k, widths, rows, fills, merges, header, head);
                case "table:table-header-rows" -> {
                    header[0] = rows.isEmpty();
                    rows(k, widths, rows, fills, merges, header, true);
                }
                case "table:table-column" -> {
                    Props p = styles.get("table-column/" + k.getAttribute("table:style-name"));
                    float w = p == null ? 0 : HtmlReader.length(p.other.get("style:column-width"));
                    for (int i = 0; i < Math.min(64, num(k.getAttribute("table:number-columns-repeated"), 1)); i++) widths.add(w);
                }
                case "table:table-row" -> {
                    List<List<Block.Para>> row = new ArrayList<>();
                    List<String> fill = new ArrayList<>();
                    for (Element c : children(k)) {
                        if (!c.getTagName().endsWith("table-cell")) continue;
                        int across = (int) num(c.getAttribute("table:number-columns-spanned"), 1);
                        int down = (int) num(c.getAttribute("table:number-rows-spanned"), 1);
                        if (across > 1 || down > 1) merges.add(new Block.Table.Merge(rows.size(), row.size(), Math.max(1, down), Math.max(1, across)));
                        boolean hidden = c.getTagName().equals("table:covered-table-cell");
                        Props p = styles.get("table-cell/" + c.getAttribute("table:style-name"));
                        String bg = p == null ? null : Run.hex(p.other.get("fo:background-color"));
                        for (int i = 0; i < Math.min(64, num(c.getAttribute("table:number-columns-repeated"), 1)); i++) {
                            List<Block> keep = out;
                            out = new ArrayList<>();
                            blocks(c, -1, null);
                            List<Block.Para> cell = new ArrayList<>();
                            for (Block b : out) if (b instanceof Block.Para para && !hidden) cell.add(para);
                            out = keep;
                            row.add(cell);
                            fill.add(bg == null ? "" : bg);
                        }
                    }
                    rows.add(row);
                    fills.add(fill);
                }
                default -> {
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------- page

    private Doc.Meta page(Element root, Doc.Meta meta) {
        Element master = null;
        var pages = root.getElementsByTagName("style:master-page");
        for (int i = 0; i < pages.getLength(); i++) {
            Element m = (Element) pages.item(i);
            if (master == null || m.getAttribute("style:name").equals("Standard")) master = m;
        }
        if (master == null) return meta;
        Element layout = null;
        var layouts = root.getElementsByTagName("style:page-layout");
        for (int i = 0; i < layouts.getLength(); i++) {
            Element l = (Element) layouts.item(i);
            if (l.getAttribute("style:name").equals(master.getAttribute("style:page-layout-name"))) layout = l;
        }
        Element p = layout == null ? null : find(layout, "style:page-layout-properties");
        String header = pageLine(master, "style:header");
        String footer = pageLine(master, "style:footer");
        if (p == null) return meta.withPage(new Doc.Page(false, -1, -1, -1, header, footer));
        int w = twips(p, "fo:page-width", 11906);
        int h = twips(p, "fo:page-height", 16838);
        int top = twips(p, "fo:margin-top", 1134) + (header.isEmpty() ? 0 : extra(layout, "style:header-style", "fo:margin-bottom"));
        int bottom = twips(p, "fo:margin-bottom", 1134) + (footer.isEmpty() ? 0 : extra(layout, "style:footer-style", "fo:margin-top"));
        return new Doc.Meta(meta.title(), meta.author(), Doc.PageSize.nearest(w, h), twips(p, "fo:margin-left", 1134),
                new Doc.Page(w > h, top, twips(p, "fo:margin-right", 1134), bottom, header, footer));
    }

    /** The room a header or footer takes on top of the page margin. */
    private static int extra(Element layout, String which, String gap) {
        Element s = find(layout, which);
        Element p = s == null ? null : find(s, "style:header-footer-properties");
        if (p == null) return 0;
        int h = twips(p, "svg:height", 0);
        return h > 0 ? h : Math.max(twips(p, "fo:min-height", 0), 240) + twips(p, gap, 0);
    }

    private static int twips(Element e, String key, int otherwise) {
        String v = e.getAttribute(key);
        return v.isEmpty() ? otherwise : Math.round(HtmlReader.length(v) * 20);
    }

    private static String pageLine(Element master, String which) {
        Element e = null;
        for (Element k : children(master)) if (k.getTagName().equals(which) && !"false".equals(k.getAttribute("style:display"))) e = k;
        if (e == null) return "";
        StringBuilder all = new StringBuilder();
        var ps = e.getElementsByTagName("text:p");
        for (int i = 0; i < ps.getLength(); i++) {
            StringBuilder b = new StringBuilder();
            fields(ps.item(i), b);
            if (!b.toString().isBlank()) all.append(all.isEmpty() ? "" : " ").append(b);
        }
        return all.toString();
    }

    private static void fields(Node in, StringBuilder b) {
        for (Node n = in.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.TEXT_NODE) b.append(n.getNodeValue());
            if (!(n instanceof Element e)) continue;
            switch (e.getTagName()) {
                case "text:tab" -> b.append('\t');
                case "text:s" -> b.append(' ');
                case "text:page-number" -> b.append("{page}");
                case "text:page-count" -> b.append("{pages}");
                case "text:title" -> b.append("{title}");
                case "text:date" -> b.append("{date}");
                default -> fields(e, b);
            }
        }
    }
}
