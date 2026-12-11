package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads Word documents (.docx). Keeps what EDX Quill can edit: paragraph styles (title, headings, quotes, code,
 * lists), alignment, bold, italic, underline, strikethrough, code font, links, tabs, tables and page breaks.
 * Images show as "[image]" and anything else is read as plain text, so no words are lost.
 */
public final class DocxReader {

    /** Biggest part read from a .docx; stops "zip bombs". */
    private static final long MAX_PART = 256L * 1024 * 1024;
    private static final String W = DocxWriter.W;
    private static final String R = DocxWriter.R;

    private final Map<String, Style> styles = new HashMap<>();
    private final Map<String, Integer> styleOutline = new HashMap<>();
    private final Map<String, String> rels = new HashMap<>();
    /** numId -> whether its first level is a bullet. */
    private final Map<String, Boolean> bulletLists = new HashMap<>();

    private DocxReader() {
    }

    public static Doc read(InputStream in) throws IOException {
        Map<String, byte[]> parts = new HashMap<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (!name.endsWith(".xml") && !name.endsWith(".rels")) continue;
                byte[] data = zip.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, MAX_PART + 1));
                if (data.length > MAX_PART || (total += data.length) > 4 * MAX_PART) {
                    throw new IOException("This .docx is too big to open safely.");
                }
                parts.put(name, data);
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("This isn't a readable .docx file (" + e.getMessage() + ").", e);
        }
        byte[] main = parts.get("word/document.xml");
        if (main == null) throw new IOException("This isn't a Word document: there's no word/document.xml inside.");
        DocxReader r = new DocxReader();
        try {
            if (parts.containsKey("word/styles.xml")) r.readStyles(parts.get("word/styles.xml"));
            if (parts.containsKey("word/numbering.xml")) r.readNumbering(parts.get("word/numbering.xml"));
            if (parts.containsKey("word/_rels/document.xml.rels")) r.readRels(parts.get("word/_rels/document.xml.rels"));
            Doc.Meta meta = parts.containsKey("docProps/core.xml") ? r.readCore(parts.get("docProps/core.xml")) : Doc.Meta.DEFAULT;
            return r.readBody(main, meta);
        } catch (XMLStreamException e) {
            throw new IOException("The Word document is damaged: " + e.getMessage(), e);
        }
    }

    static XMLStreamReader xml(byte[] data) throws XMLStreamException {
        XMLInputFactory f = XMLInputFactory.newFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);   // no external entities, no billion laughs
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        f.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        try {
            f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        } catch (IllegalArgumentException ignored) {
            // not every StAX implementation knows it; DTDs are already off
        }
        return f.createXMLStreamReader(new ByteArrayInputStream(data));
    }

    private static String val(XMLStreamReader x) {
        return x.getAttributeValue(W, "val");
    }

    /** Word's on/off properties: present means on unless val is false/0/off. */
    private static boolean on(XMLStreamReader x) {
        String v = val(x);
        return v == null || !(v.equals("0") || v.equalsIgnoreCase("false") || v.equalsIgnoreCase("off") || v.equalsIgnoreCase("none"));
    }

    // ---------------------------------------------------------------------------------------- parts

    private void readStyles(byte[] data) throws XMLStreamException {
        XMLStreamReader x = xml(data);
        String id = null;
        while (x.hasNext()) {
            int ev = x.next();
            if (ev != XMLStreamConstants.START_ELEMENT || !W.equals(x.getNamespaceURI())) continue;
            switch (x.getLocalName()) {
                case "style" -> id = x.getAttributeValue(W, "styleId");
                case "name" -> {
                    if (id != null) {
                        Style s = byName(val(x));
                        if (s != null) styles.put(id, s);
                    }
                }
                case "outlineLvl" -> {
                    if (id != null && val(x) != null) styleOutline.put(id, parseInt(val(x), -1));
                }
                default -> {
                }
            }
        }
        // styles that are only marked by outline level ("My Heading" with outlineLvl 1) become headings too
        for (var e : styleOutline.entrySet()) {
            if (!styles.containsKey(e.getKey())) {
                Style s = switch (e.getValue()) {
                    case 0 -> Style.HEADING1;
                    case 1 -> Style.HEADING2;
                    case 2 -> Style.HEADING3;
                    default -> null;
                };
                if (s != null) styles.put(e.getKey(), s);
            }
        }
    }

    static Style byName(String name) {
        if (name == null) return null;
        String n = name.toLowerCase(Locale.ROOT).replace(" ", "");
        return switch (n) {
            case "title" -> Style.TITLE;
            case "heading1" -> Style.HEADING1;
            case "heading2" -> Style.HEADING2;
            case "heading3", "heading4", "heading5", "heading6", "heading7", "heading8", "heading9" -> Style.HEADING3;
            case "quote", "intensequote", "quotations" -> Style.QUOTE;
            case "code", "htmlpreformatted", "sourcecode", "plaintext" -> Style.CODE;
            case "listbullet", "listbullet2", "listbullet3" -> Style.BULLET;
            case "listnumber", "listnumber2", "listnumber3" -> Style.NUMBERED;
            default -> null;
        };
    }

    private void readNumbering(byte[] data) throws XMLStreamException {
        XMLStreamReader x = xml(data);
        Map<String, Boolean> abstractBullet = new HashMap<>();
        Map<String, String> numToAbstract = new HashMap<>();
        String abs = null;
        String lvl = null;
        String num = null;
        while (x.hasNext()) {
            int ev = x.next();
            if (ev != XMLStreamConstants.START_ELEMENT || !W.equals(x.getNamespaceURI())) continue;
            switch (x.getLocalName()) {
                case "abstractNum" -> abs = x.getAttributeValue(W, "abstractNumId");
                case "lvl" -> lvl = x.getAttributeValue(W, "ilvl");
                case "numFmt" -> {
                    if (abs != null && "0".equals(lvl)) abstractBullet.put(abs, "bullet".equals(val(x)) || "none".equals(val(x)));
                }
                case "num" -> num = x.getAttributeValue(W, "numId");
                case "abstractNumId" -> {
                    if (num != null) numToAbstract.put(num, val(x));
                }
                default -> {
                }
            }
        }
        for (var e : numToAbstract.entrySet()) bulletLists.put(e.getKey(), abstractBullet.getOrDefault(e.getValue(), true));
    }

    private void readRels(byte[] data) throws XMLStreamException {
        XMLStreamReader x = xml(data);
        while (x.hasNext()) {
            if (x.next() == XMLStreamConstants.START_ELEMENT && "Relationship".equals(x.getLocalName())) {
                String id = x.getAttributeValue(null, "Id");
                String target = x.getAttributeValue(null, "Target");
                if (id != null && target != null) rels.put(id, target);
            }
        }
    }

    private Doc.Meta readCore(byte[] data) throws XMLStreamException {
        XMLStreamReader x = xml(data);
        String title = "";
        String author = "";
        while (x.hasNext()) {
            if (x.next() == XMLStreamConstants.START_ELEMENT) {
                switch (x.getLocalName()) {
                    case "title" -> title = x.getElementText().strip();
                    case "creator" -> author = x.getElementText().strip();
                    default -> {
                    }
                }
            }
        }
        return new Doc.Meta(title, author, Doc.PageSize.A4, 1440);
    }

    // ----------------------------------------------------------------------------------------- body

    /** A paragraph being read. */
    private static final class P {
        Style style = Style.NORMAL;
        Align align = Align.LEFT;
        int level;
        String numId;
        boolean pageBreakBefore;
        final List<Run> runs = new ArrayList<>();
        /** Page breaks inside the paragraph split it; the parts collect here. */
        final List<Block> done = new ArrayList<>();

        Block.Para build() {
            return new Block.Para(style, align, style.isList() ? level : 0, runs);
        }
    }

    /** The run being read. */
    private static final class Rn {
        final EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        final StringBuilder text = new StringBuilder();
        String font;
        float size;

        /** A new run carrying on with the same formatting (after a line break inside a run). */
        Rn next() {
            Rn n = new Rn();
            n.marks.addAll(marks);
            n.font = font;
            n.size = size;
            return n;
        }
    }

    private Doc readBody(byte[] data, Doc.Meta meta) throws XMLStreamException {
        XMLStreamReader x = xml(data);
        List<Block> body = new ArrayList<>();
        // tables nest: a stack of (rows, current row, current cell)
        Deque<List<List<List<Block.Para>>>> tables = new ArrayDeque<>();
        Deque<List<List<Block.Para>>> rows = new ArrayDeque<>();
        Deque<List<Block.Para>> cells = new ArrayDeque<>();
        P p = null;
        Rn r = null;
        String link = null;
        boolean inRunProps = false;
        boolean inParaProps = false;
        int skipDepth = 0;   // inside deleted text, field codes, fallback content...
        // fields: true while reading a field's instructions (hidden), false once its result starts (shown)
        Deque<Boolean> fields = new ArrayDeque<>();
        Doc.PageSize size = meta.pageSize();
        int margin = meta.marginTwips();

        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.START_ELEMENT) {
                String ns = x.getNamespaceURI();
                String n = x.getLocalName();
                if (skipDepth > 0) {
                    skipDepth++;
                    continue;
                }
                if ("Fallback".equals(n) || (W.equals(ns) && (n.equals("del") || n.equals("delText") || n.equals("instrText")
                        || n.equals("footnoteReference") || n.equals("endnoteReference") || n.equals("commentReference")))) {
                    skipDepth = 1;
                    continue;
                }
                if (!W.equals(ns)) {
                    if (("drawing".equals(n) || "pict".equals(n) || "object".equals(n)) && r != null) {
                        r.text.append("[image]");
                        skipDepth = 1;
                    }
                    continue;
                }
                switch (n) {
                    case "drawing", "pict", "object" -> {
                        if (r != null) r.text.append("[image]");
                        skipDepth = 1;
                    }
                    case "tbl" -> {
                        tables.push(new ArrayList<>());
                    }
                    case "tr" -> {
                        if (!tables.isEmpty()) rows.push(new ArrayList<>());
                    }
                    case "tc" -> {
                        if (!rows.isEmpty()) cells.push(new ArrayList<>());
                    }
                    case "p" -> {
                        p = new P();
                    }
                    case "pPr" -> inParaProps = true;
                    case "pStyle" -> {
                        if (p != null && inParaProps) p.style = styles.getOrDefault(val(x), Style.NORMAL);
                    }
                    case "outlineLvl" -> {
                        if (p != null && inParaProps && p.style == Style.NORMAL) {
                            p.style = switch (parseInt(val(x), 9)) {
                                case 0 -> Style.HEADING1;
                                case 1 -> Style.HEADING2;
                                case 2 -> Style.HEADING3;
                                default -> p.style;
                            };
                        }
                    }
                    case "ilvl" -> {
                        if (p != null && inParaProps) p.level = parseInt(val(x), 0);
                    }
                    case "numId" -> {
                        if (p != null && inParaProps) {
                            p.numId = val(x);
                            if (!"0".equals(p.numId) && !p.style.isHeading() && !p.style.isList()) {
                                p.style = bulletLists.getOrDefault(p.numId, true) ? Style.BULLET : Style.NUMBERED;
                            }
                        }
                    }
                    case "jc" -> {
                        if (p != null && inParaProps) {
                            p.align = switch (String.valueOf(val(x))) {
                                case "center" -> Align.CENTER;
                                case "right", "end" -> Align.RIGHT;
                                case "both", "distribute" -> Align.JUSTIFY;
                                default -> Align.LEFT;
                            };
                        }
                    }
                    case "pageBreakBefore" -> {
                        if (p != null && inParaProps && on(x)) p.pageBreakBefore = true;
                    }
                    case "hyperlink" -> {
                        String id = x.getAttributeValue(R, "id");
                        link = id == null ? null : rels.get(id);
                        if (link != null && !(link.startsWith("http://") || link.startsWith("https://") || link.startsWith("mailto:"))) {
                            link = null;   // only web and mail links are kept
                        }
                    }
                    case "r" -> {
                        r = new Rn();
                        inRunProps = false;
                    }
                    case "rPr" -> inRunProps = !inParaProps;
                    case "b" -> mark(r, inRunProps, x, Mark.BOLD);
                    case "i" -> mark(r, inRunProps, x, Mark.ITALIC);
                    case "strike", "dstrike" -> mark(r, inRunProps, x, Mark.STRIKE);
                    case "u" -> {
                        if (r != null && inRunProps && on(x)) r.marks.add(Mark.UNDERLINE);
                    }
                    case "rFonts" -> {
                        String font = x.getAttributeValue(W, "ascii");
                        if (font == null) font = x.getAttributeValue(W, "hAnsi");
                        if (r != null && inRunProps && font != null) {
                            if (isMonospace(font)) r.marks.add(Mark.CODE);
                            else r.font = font;
                        }
                    }
                    case "sz" -> {
                        int half = parseInt(val(x), 0);
                        if (r != null && inRunProps && half > 0) r.size = half / 2f;
                    }
                    case "rStyle" -> {
                        String v = String.valueOf(val(x)).toLowerCase(Locale.ROOT);
                        if (r != null && inRunProps && (v.contains("code") || v.contains("verbatim"))) r.marks.add(Mark.CODE);
                    }
                    case "t" -> {
                        String t = x.getElementText();
                        if (r != null && !fields.contains(Boolean.TRUE)) r.text.append(t);
                    }
                    case "tab" -> {
                        if (r != null && !inParaProps) r.text.append('\t');
                    }
                    case "noBreakHyphen" -> {
                        if (r != null) r.text.append('-');
                    }
                    case "br", "cr" -> {
                        if (r == null || p == null) break;
                        String type = x.getAttributeValue(W, "type");
                        flushRun(p, r, link);
                        r = r.next();
                        if ("page".equals(type)) {
                            if (!p.runs.isEmpty() || p.done.isEmpty() && p.style != Style.NORMAL) p.done.add(p.build());
                            p.done.add(new Block.PageBreak());
                            p.runs.clear();
                        } else if (!"column".equals(type)) {
                            // a line break: the next line becomes its own paragraph of the same style
                            p.done.add(p.build());
                            p.runs.clear();
                        }
                    }
                    case "fldChar" -> {
                        String t = x.getAttributeValue(W, "fldCharType");
                        if ("begin".equals(t)) {
                            fields.push(Boolean.TRUE);
                        } else if ("separate".equals(t) && !fields.isEmpty()) {
                            fields.pop();
                            fields.push(Boolean.FALSE);   // show the field's result
                        } else if ("end".equals(t) && !fields.isEmpty()) {
                            fields.pop();
                        }
                    }
                    case "pgSz" -> {
                        int w = parseInt(x.getAttributeValue(W, "w"), 0);
                        size = Math.abs(w - Doc.PageSize.LETTER.widthTwips) < 100 ? Doc.PageSize.LETTER : Doc.PageSize.A4;
                    }
                    case "pgMar" -> margin = parseInt(x.getAttributeValue(W, "left"), margin);
                    default -> {
                    }
                }
            } else if (ev == XMLStreamConstants.END_ELEMENT) {
                if (skipDepth > 0) {
                    skipDepth--;
                    continue;
                }
                if (!W.equals(x.getNamespaceURI())) continue;
                switch (x.getLocalName()) {
                    case "pPr" -> inParaProps = false;
                    case "rPr" -> inRunProps = false;
                    case "r" -> {
                        if (p != null && r != null) flushRun(p, r, link);
                        r = null;
                    }
                    case "hyperlink" -> link = null;
                    case "p" -> {
                        if (p == null) break;
                        List<Block> made = new ArrayList<>();
                        if (p.pageBreakBefore) made.add(new Block.PageBreak());
                        made.addAll(p.done);
                        // text after a page break continues the paragraph; nothing after it means nothing to add
                        if (p.done.isEmpty() || !p.runs.isEmpty() || !(p.done.getLast() instanceof Block.PageBreak)) made.add(p.build());
                        if (!cells.isEmpty()) {
                            for (Block b : made) if (b instanceof Block.Para para) cells.peek().add(para);
                        } else {
                            body.addAll(made);
                        }
                        p = null;
                    }
                    case "tc" -> {
                        if (!cells.isEmpty() && !rows.isEmpty()) rows.peek().add(cells.pop());
                    }
                    case "tr" -> {
                        if (!rows.isEmpty() && !tables.isEmpty()) tables.peek().add(rows.pop());
                    }
                    case "tbl" -> {
                        if (tables.isEmpty()) break;
                        List<List<List<Block.Para>>> t = tables.pop();
                        if (!cells.isEmpty()) {
                            // a table inside a table cell: keep its text as paragraphs in that cell
                            for (var row : t) {
                                List<String> texts = new ArrayList<>();
                                for (var cell : row) texts.add(Block.Table.cellText(cell));
                                cells.peek().add(Block.Para.of(String.join("\t", texts)));
                            }
                        } else if (!t.isEmpty()) {
                            body.add(new Block.Table(t));
                        }
                    }
                    default -> {
                    }
                }
            }
        }
        // the empty paragraph Word puts after every table isn't needed in Quill
        List<Block> tidy = new ArrayList<>();
        for (int i = 0; i < body.size(); i++) {
            Block b = body.get(i);
            // Word needs a paragraph after a table when nothing else follows it (end of document, another table,
            // a page break); that paragraph isn't content
            if (i > 0 && body.get(i - 1) instanceof Block.Table && b instanceof Block.Para pa && pa.runs().isEmpty()
                    && pa.style() == Style.NORMAL && (i + 1 == body.size() || !(body.get(i + 1) instanceof Block.Para))) {
                continue;
            }
            tidy.add(b);
        }
        return new Doc(new Doc.Meta(meta.title(), meta.author(), size, margin), tidy);
    }

    private static void mark(Rn r, boolean inRunProps, XMLStreamReader x, Mark m) {
        if (r != null && inRunProps) {
            if (on(x)) r.marks.add(m);
            else r.marks.remove(m);
        }
    }

    private static void flushRun(P p, Rn r, String link) {
        if (!r.text.isEmpty()) p.runs.add(new Run(r.text.toString(), r.marks, link, r.font, r.size));
        r.text.setLength(0);
    }

    static boolean isMonospace(String font) {
        String f = font.toLowerCase(Locale.ROOT);
        return f.contains("consolas") || f.contains("courier") || f.contains("mono") || f.contains("menlo")
                || f.equals("lucida console") || f.contains("cascadia");
    }

    private static int parseInt(String s, int fallback) {
        try {
            return s == null ? fallback : Integer.parseInt(s.strip());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
