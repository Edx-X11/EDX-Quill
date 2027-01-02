package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.math.Xml;
import io.github.edxx11.quill.model.Formula;
import io.github.edxx11.quill.model.Inline;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads Word documents (.docx). Keeps what EDX Quill can edit: paragraph styles (title, headings, quotes, code,
 * lists), alignment, spacing, character formatting and colours, links, pictures, footnotes, comments, tables, page
 * breaks, the table of contents, the header and footer. Drawings EDX Quill has no match for show as their words, or
 * as "[image]", so no words are lost.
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

    /** numIds whose bullet is an empty or a ticked box. */
    private final Set<String> boxes = new HashSet<>();
    private final Set<String> ticked = new HashSet<>();
    private final Map<String, String> notes = new HashMap<>();
    private final Map<String, String> endnotes = new HashMap<>();
    private final Map<String, Comment> comments = new HashMap<>();
    private Map<String, byte[]> parts = Map.of();
    /** Pictures read so far by part, so one used twice is held once. */
    private final Map<String, byte[]> media = new HashMap<>();

    private boolean tracking;

    private DocxReader() {
    }

    public static Doc read(InputStream in) throws IOException {
        Map<String, byte[]> parts = new HashMap<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (!name.endsWith(".xml") && !name.endsWith(".rels") && !name.contains("/media/")) continue;
                byte[] data = zip.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, MAX_PART + 1));
                if (data.length > MAX_PART || (total += data.length) > 4 * MAX_PART) {
                    throw new IOException("This .docx is too big to open safely.");
                }
                parts.put(name, data);
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("This isn't a readable .docx file (" + e.getMessage() + ").", e);
        }
        return read(parts);
    }

    /** The document in a .docx file that's already unzipped. */
    static Doc read(Map<String, byte[]> parts) throws IOException {
        byte[] main = parts.get("word/document.xml");
        if (main == null) throw new IOException("This isn't a Word document: there's no word/document.xml inside.");
        DocxReader r = new DocxReader();
        r.parts = parts;
        try {
            if (parts.containsKey("word/styles.xml")) r.readStyles(parts.get("word/styles.xml"));
            if (parts.containsKey("word/numbering.xml")) r.readNumbering(parts.get("word/numbering.xml"));
            if (parts.containsKey("word/_rels/document.xml.rels")) r.readRels(parts.get("word/_rels/document.xml.rels"));
            Doc.Meta meta = parts.containsKey("docProps/core.xml") ? r.readCore(parts.get("docProps/core.xml")) : Doc.Meta.DEFAULT;
            r.readNotes(parts.get("word/footnotes.xml"), "footnote", r.notes);
            r.readNotes(parts.get("word/endnotes.xml"), "endnote", r.endnotes);
            r.readComments(parts.get("word/comments.xml"));
            // documents from EDX Quill 1 say nothing about page numbers, but were always printed with them
            r.tracking = tracks(parts.get("word/settings.xml"));
            byte[] app = parts.get("docProps/app.xml");
            String made = app == null ? "" : new String(app, java.nio.charset.StandardCharsets.UTF_8);
            boolean older = made.contains("<Application>EDX Quill<") && !made.contains("<AppVersion>");
            return r.readBody(main, meta.withPage(new Doc.Page(false, -1, -1, -1, "", older ? Doc.Page.PAGE_NUMBERS : "")));
        } catch (XMLStreamException e) {
            throw new IOException("The Word document is damaged: " + e.getMessage(), e);
        }
    }

    /** Whether the document asks for changes to be tracked. */
    private static boolean tracks(byte[] settings) throws XMLStreamException {
        if (settings == null) return false;
        XMLStreamReader x = xml(settings);
        while (x.hasNext()) if (x.next() == XMLStreamConstants.START_ELEMENT && x.getLocalName().equals("trackRevisions") && W.equals(x.getNamespaceURI())) return on(x);
        return false;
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
        Map<String, String> abstractText = new HashMap<>();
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
                case "lvlText" -> {
                    if (abs != null && num == null && "0".equals(lvl)) abstractText.put(abs, String.valueOf(val(x)));
                }
                case "num" -> num = x.getAttributeValue(W, "numId");
                case "abstractNumId" -> {
                    if (num != null) numToAbstract.put(num, val(x));
                }
                default -> {
                }
            }
        }
        for (var e : numToAbstract.entrySet()) {
            bulletLists.put(e.getKey(), abstractBullet.getOrDefault(e.getValue(), true));
            switch (abstractText.getOrDefault(e.getValue(), "")) {
                case "\u2610", "\uF0A8", "\uF06F" -> boxes.add(e.getKey());   // the last two are Wingdings' boxes
                case "\u2611", "\u2612", "\uF0FE", "\uF0FD" -> ticked.add(e.getKey());
                default -> {
                }
            }
        }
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

    /** Footnote or endnote texts by id. */
    private void readNotes(byte[] data, String kind, Map<String, String> into) throws XMLStreamException {
        if (data == null) return;
        XMLStreamReader x = xml(data);
        String id = null;
        StringBuilder text = new StringBuilder();
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.START_ELEMENT) {
                String n = x.getLocalName();
                if (n.equals(kind)) {
                    id = x.getAttributeValue(W, "type") == null ? x.getAttributeValue(W, "id") : null;   // not the separators
                    text.setLength(0);
                } else if (n.equals("t") && W.equals(x.getNamespaceURI())) text.append(x.getElementText());
                else if (n.equals("tab") || n.equals("p") && !text.isEmpty()) text.append(' ');
            } else if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals(kind) && id != null) {
                into.put(id, text.toString().strip());
            }
        }
    }

    private void readComments(byte[] data) throws XMLStreamException {
        if (data == null) return;
        XMLStreamReader x = xml(data);
        String id = null;
        String author = "";
        StringBuilder text = new StringBuilder();
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.START_ELEMENT) {
                switch (x.getLocalName()) {
                    case "comment" -> {
                        id = x.getAttributeValue(W, "id");
                        author = x.getAttributeValue(W, "author");
                        text.setLength(0);
                    }
                    case "p" -> {
                        if (!text.isEmpty()) text.append('\n');
                    }
                    case "t" -> text.append(x.getElementText());
                    default -> {
                    }
                }
            } else if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("comment") && id != null) {
                comments.put(id, new Comment(author, text.toString()));
            }
        }
    }

    /** A header or footer part as one line, its page number and date fields as {page}, {date} and so on. */
    private String readPageLine(String rel) throws XMLStreamException {
        String target = rel == null ? null : rels.get(rel);
        byte[] data = target == null ? null : parts.get(target.startsWith("/") ? target.substring(1) : "word/" + target);
        if (data == null) return "";
        XMLStreamReader x = xml(data);
        StringBuilder all = new StringBuilder();
        StringBuilder para = new StringBuilder();
        StringBuilder instr = new StringBuilder();
        String jc = "";
        int hidden = 0;          // inside a field: its instructions, or a result {page} stands for
        boolean instructions = false;
        boolean known = false;
        boolean props = false;
        int simple = 0;
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.START_ELEMENT) {
                switch (x.getLocalName()) {
                    case "pPr" -> props = true;
                    case "p" -> {
                        para.setLength(0);
                        jc = "";
                    }
                    case "jc" -> jc = String.valueOf(val(x));
                    case "tab" -> {
                        if (!props && hidden == 0) para.append('\t');
                    }
                    case "fldSimple" -> {
                        String f = field(x.getAttributeValue(W, "instr"));
                        if (f != null) {
                            para.append(f);
                            simple++;
                            hidden++;
                        }
                    }
                    case "fldChar" -> {
                        switch (String.valueOf(x.getAttributeValue(W, "fldCharType"))) {
                            case "begin" -> {
                                instructions = true;
                                instr.setLength(0);
                                known = false;
                            }
                            case "separate" -> {
                                instructions = false;
                                String f = field(instr.toString());
                                known = f != null;
                                if (known) {
                                    para.append(f);
                                    hidden++;
                                }
                            }
                            default -> {
                                if (instructions) {   // a field with no result yet
                                    String f = field(instr.toString());
                                    if (f != null) para.append(f);
                                }
                                instructions = false;
                                if (known) hidden--;
                                known = false;
                            }
                        }
                    }
                    case "instrText" -> instr.append(x.getElementText());
                    case "t" -> {
                        String t = x.getElementText();
                        if (hidden == 0 && !instructions) para.append(t);
                    }
                    default -> {
                    }
                }
            } else if (ev == XMLStreamConstants.END_ELEMENT) {
                switch (x.getLocalName()) {
                    case "pPr" -> props = false;
                    case "fldSimple" -> {
                        if (simple > 0) {
                            simple--;
                            hidden--;
                        }
                    }
                    case "p" -> {
                        if (para.toString().isBlank()) break;
                        if (para.indexOf("\t") < 0) {
                            if (jc.equals("center")) para.insert(0, '\t');
                            else if (jc.equals("right") || jc.equals("end")) para.insert(0, "\t\t");
                        }
                        if (!all.isEmpty()) all.append(' ');
                        all.append(para);
                    }
                    default -> {
                    }
                }
            }
        }
        return all.toString();
    }

    private static String field(String instr) {
        if (instr == null) return null;
        return switch (instr.strip().split("\\s+")[0].toUpperCase(Locale.ROOT)) {
            case "PAGE" -> "{page}";
            case "NUMPAGES", "SECTIONPAGES" -> "{pages}";
            case "TITLE" -> "{title}";
            case "DATE", "SAVEDATE", "PRINTDATE" -> "{date}";
            default -> null;
        };
    }

    /**
     * Reads a drawing to its end: the picture in it, or else the words of a text box or shape. The reader is left on
     * the drawing's end tag.
     */
    private Object readDrawing(XMLStreamReader x) throws XMLStreamException {
        int depth = 1;
        int fallback = 0;
        float w = 0;
        float h = 0;
        String alt = "";
        String embed = null;
        StringBuilder words = new StringBuilder();
        while (depth > 0 && x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.END_ELEMENT) {
                depth--;
                if (fallback > depth) fallback = 0;
                continue;
            }
            if (ev != XMLStreamConstants.START_ELEMENT) continue;
            depth++;
            if (fallback > 0) continue;
            switch (x.getLocalName()) {
                case "Fallback" -> fallback = depth;
                case "extent" -> {
                    w = parseInt(x.getAttributeValue(null, "cx"), 0) / 12700f;
                    h = parseInt(x.getAttributeValue(null, "cy"), 0) / 12700f;
                }
                case "docPr" -> {
                    String d = x.getAttributeValue(null, "descr");
                    if (d != null) alt = d;
                }
                case "blip" -> {
                    if (embed == null) embed = x.getAttributeValue(R, "embed");
                }
                case "imagedata" -> {
                    if (embed == null) embed = x.getAttributeValue(R, "id");
                }
                case "shape" -> {
                    String style = x.getAttributeValue(null, "style");
                    if (w == 0) w = HtmlReader.length(HtmlReader.property(style, "width"));
                    if (h == 0) h = HtmlReader.length(HtmlReader.property(style, "height"));
                    String a = x.getAttributeValue(null, "alt");
                    if (a != null) alt = a;
                }
                case "p" -> {
                    if (!words.isEmpty()) words.append(' ');
                }
                case "t" -> {
                    words.append(x.getElementText());
                    depth--;   // getElementText read the end tag too
                }
                default -> {
                }
            }
        }
        String target = embed == null ? null : rels.get(embed);
        if (target != null) {
            String name = target.startsWith("/") ? target.substring(1) : "word/" + target;
            byte[] data = media.computeIfAbsent(name, parts::get);
            if (data != null && data.length > 0) {
                String type = Picture.sniff(data);
                if (type.isEmpty()) type = name.endsWith(".svg") ? "image/svg+xml" : name.endsWith(".wmf") ? "image/x-wmf" : name.endsWith(".emf") ? "image/x-emf" : "image/png";
                return new Picture(data, type, w > 0 ? w : 144f, h > 0 ? h : 144f, alt);
            }
        }
        return words.toString().isBlank() ? alt.isBlank() ? "[image]" : "[" + alt + "]" : words.toString();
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
        /** Where an equation with nothing in front of it goes. */
        Align alone;
        int level;
        String numId;
        boolean pageBreakBefore;
        boolean ruled;
        /** The settings of the part of the document that ends with this paragraph. */
        Part part;
        boolean tiny;
        /** How its end was added or taken out. */
        Change end;
        float line;
        float before = -1;
        float after = -1;
        float left;
        float first;
        boolean checked;
        final List<Run> runs = new ArrayList<>();
        /** Page breaks inside the paragraph split it; the parts collect here. */
        final List<Block> done = new ArrayList<>();

        Block.Para build() {
            float base = style == Style.QUOTE ? DocxWriter.QUOTE_INDENT : 0f;
            // list paragraphs carry their list's own indents: only a level is kept
            ParaFormat f = style.isList() ? new ParaFormat(line, before, after, 0, 0, checked)
                    : new ParaFormat(line, before, after, left > 0 ? left - base : 0, first, false);
            // where its only equation goes; with words after it, the words decide
            Align align = alone != null && runs.stream().allMatch(r -> r.inline() instanceof Formula || r.inline() instanceof Break) ? alone : this.align;
            return new Block.Para(style, align, style.isList() ? level : 0, runs, f, end);
        }
    }

    /** A part of the document ("section"): where it starts, its columns, and how it follows the one before. */
    private record Part(int at, int count, float gap, boolean line, String type) {
    }

    /** The run being read. */
    private static final class Rn {
        final EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        final StringBuilder text = new StringBuilder();
        String font;
        float size;
        String color;
        String highlight;
        Change change;

        /** A new run carrying on with the same formatting (after a line break inside a run). */
        Rn next() {
            Rn n = new Rn();
            n.marks.addAll(marks);
            n.font = font;
            n.size = size;
            n.color = color;
            n.highlight = highlight;
            n.change = change;
            return n;
        }
    }

    /** A table being read. */
    private static final class T {
        final List<List<List<Block.Para>>> rows = new ArrayList<>();
        final List<List<String>> fills = new ArrayList<>();
        final List<Float> widths = new ArrayList<>();
        boolean header;
        /** The cell being read: columns it covers, its colour. */
        int span = 1;
        String fill = "";
        /** Whether it's joined to the one above: 1 starts a merged cell, 2 carries one on. */
        int down;
        /** Merged cells so far as {row, column, rows, columns}, those still growing by column, and this row's cells. */
        final List<int[]> merges = new ArrayList<>();
        Map<Integer, int[]> growing = new HashMap<>();
        final List<int[]> row = new ArrayList<>();

        void endRow() {
            Map<Integer, int[]> next = new HashMap<>();
            int at = rows.size() - 1;
            for (int[] c : row) {   // {column, columns, down}
                int[] up = growing.get(c[0]);
                if (c[2] == 2 && up != null && up[3] == c[1]) {
                    up[2]++;
                    next.put(c[0], up);
                    List<List<Block.Para>> cells = rows.getLast();
                    cells.set(c[0], List.of());   // Word hides what's in these
                } else if (c[2] > 0 || c[1] > 1) {
                    int[] m = {at, c[0], 1, c[1]};
                    merges.add(m);
                    if (c[2] > 0) next.put(c[0], m);
                }
            }
            growing = next;
        }

        Block.Table build() {
            List<Block.Table.Merge> l = new ArrayList<>();
            for (int[] m : merges) l.add(new Block.Table.Merge(m[0], m[1], m[2], m[3]));
            return new Block.Table(rows, header, widths, fills, l);
        }
    }

    private Doc readBody(byte[] data, Doc.Meta meta) throws XMLStreamException {
        XMLStreamReader x = xml(data);
        List<Block> body = new ArrayList<>();
        // tables nest: a stack of (rows, current row, current cell)
        Deque<T> tables = new ArrayDeque<>();
        Deque<List<List<Block.Para>>> rows = new ArrayDeque<>();
        Deque<List<Block.Para>> cells = new ArrayDeque<>();
        P p = null;
        Rn r = null;
        String link = null;
        boolean inRunProps = false;
        boolean inParaProps = false;
        Deque<Change> open = new ArrayDeque<>();   // the tracked changes being read, innermost first
        int skipDepth = 0;   // inside deleted text, field codes, fallback content...
        // fields: true while reading a field's instructions (hidden), false once its result starts (shown)
        Deque<Boolean> fields = new ArrayDeque<>();
        // comments open here; Word lets them overlap, EDX Quill keeps the newest
        Deque<String> remarks = new ArrayDeque<>();
        boolean inCellProps = false;
        boolean inRowProps = false;
        int sdt = 0;             // depth of content controls, and the one that holds the table of contents
        int tocSdt = 0;
        // the parts of the document with their own settings: what matters here is their columns
        List<Part> parts = new ArrayList<>();
        int partStart = 0;
        Part cols = null;
        String headerRel = null;
        String footerRel = null;
        boolean landscape = false;
        int top = -1;
        int right = -1;
        int bottom = -1;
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
                boolean change = W.equals(ns) && (n.equals("ins") || n.equals("del") || n.equals("moveFrom") || n.equals("moveTo"));
                if (change) {
                    boolean out = n.equals("del") || n.equals("moveFrom");
                    Change made = new Change(!out, x.getAttributeValue(W, "author"), x.getAttributeValue(W, "date"));
                    if (inParaProps || inRunProps) {   // about the paragraph's end, not about words
                        if (p != null && inParaProps && (p.end == null || out)) p.end = made;
                        skipDepth = 1;
                        continue;
                    }
                    if (inRowProps) {   // the row stays: its words say they were taken out themselves
                        skipDepth = 1;
                        continue;
                    }
                    open.push(made);
                    continue;
                }
                if ("Fallback".equals(n) || (W.equals(ns) && (n.equals("instrText") || n.equals("delInstrText")
                        || n.endsWith("PrChange") || n.equals("tblGridChange")
                        || n.equals("commentReference")))) {
                    skipDepth = 1;
                    continue;
                }
                if (ns != null && ns.endsWith("/math") && (n.equals("oMath") || n.equals("oMathPara"))) {
                    Xml m = Xml.read(x);   // the reader is at its end now
                    if (p == null || tocSdt > 0) continue;
                    boolean own = n.equals("oMathPara");
                    boolean alone = own && p.runs.isEmpty() && (r == null || r.text.isEmpty());
                    boolean first = true;
                    for (Xml one : own ? m.children().stream().filter(c -> c.name().equals("oMath")).toList() : List.of(m)) {
                        if (!first) p.runs.add(Run.of(Break.LINE).withChange(open.peek()));
                        first = false;
                        p.runs.add(new Run(Run.OBJECT, Set.of(), link, null, 0f, null, null, Formula.ofWord(one, own), remark(remarks), open.peek()));
                    }
                    if (alone) {   // in the middle, unless it says otherwise
                        String jc = m.children().stream().filter(c -> c.name().equals("oMathParaPr")).flatMap(c -> c.children().stream()).filter(c -> c.name().equals("jc")).map(c -> c.attributes().get("val")).findFirst().orElse("centerGroup");
                        p.alone = jc.equals("left") ? Align.LEFT : jc.equals("right") ? Align.RIGHT : Align.CENTER;
                    }
                    continue;
                }
                if (!W.equals(ns)) continue;
                if (tocSdt > 0 && !n.equals("sdt")) continue;   // the table of contents is made again from the headings
                switch (n) {
                    case "drawing", "pict", "object" -> {
                        Object d = readDrawing(x);
                        if (p == null || r == null) break;
                        if (d instanceof Picture pic) addInline(p, r, link, pic, remark(remarks));
                        else r.text.append(d);
                    }
                    case "footnoteReference", "endnoteReference" -> {
                        String text = (n.startsWith("f") ? notes : endnotes).get(x.getAttributeValue(W, "id"));
                        if (p != null && r != null && text != null) addInline(p, r, link, new Note(text), remark(remarks));
                    }
                    case "commentRangeStart" -> remarks.push(String.valueOf(x.getAttributeValue(W, "id")));
                    case "commentRangeEnd" -> remarks.remove(String.valueOf(x.getAttributeValue(W, "id")));
                    case "sdt" -> sdt++;
                    case "docPartGallery" -> {
                        if (sdt > 0 && "Table of Contents".equals(val(x)) && cells.isEmpty()) {
                            tocSdt = sdt;
                            body.add(new Block.Contents());
                        }
                    }
                    case "tbl" -> {
                        tables.push(new T());
                    }
                    case "tr" -> {
                        if (!tables.isEmpty()) {
                            rows.push(new ArrayList<>());
                            tables.peek().fills.add(new ArrayList<>());
                            tables.peek().row.clear();
                        }
                    }
                    case "gridCol" -> {
                        if (!tables.isEmpty()) tables.peek().widths.add((float) parseInt(x.getAttributeValue(W, "w"), 0));
                    }
                    case "tblHeader" -> {
                        if (!tables.isEmpty() && tables.peek().rows.isEmpty() && on(x)) tables.peek().header = true;
                    }
                    case "trPr" -> inRowProps = true;
                    case "tcPr" -> inCellProps = true;
                    case "gridSpan" -> {
                        if (!tables.isEmpty()) tables.peek().span = Math.max(1, Math.min(63, parseInt(val(x), 1)));
                    }
                    case "vMerge" -> {
                        if (inCellProps && !tables.isEmpty()) tables.peek().down = "restart".equals(val(x)) ? 1 : 2;
                    }
                    case "shd" -> {
                        String fill = Run.hex(x.getAttributeValue(W, "fill"));
                        if (inCellProps && !tables.isEmpty()) tables.peek().fill = fill == null ? "" : fill;
                        else if (r != null && inRunProps && fill != null) r.highlight = fill;
                    }
                    case "tc" -> {
                        if (!rows.isEmpty()) cells.push(new ArrayList<>());
                        if (!tables.isEmpty()) {
                            tables.peek().span = 1;
                            tables.peek().down = 0;
                            tables.peek().fill = "";
                        }
                    }
                    case "p" -> {
                        p = new P();
                    }
                    case "pPr" -> inParaProps = true;
                    case "pStyle" -> {
                        if (p != null && inParaProps) {
                            Style s = styles.get(val(x));
                            if (s == null && styles.isEmpty()) s = byName(val(x));   // no list of styles: their ids say enough
                            p.style = s == null ? Style.NORMAL : s;
                        }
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
                            if (p.style.isList() && (boxes.contains(p.numId) || ticked.contains(p.numId))) {
                                p.style = Style.CHECKLIST;
                                p.checked = ticked.contains(p.numId);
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
                    case "spacing" -> {
                        if (p == null || !inParaProps || inRunProps) break;
                        p.before = points(x.getAttributeValue(W, "before"), p.before);
                        p.after = points(x.getAttributeValue(W, "after"), p.after);
                        int line = parseInt(x.getAttributeValue(W, "line"), 0);
                        String rule = x.getAttributeValue(W, "lineRule");
                        p.tiny = line > 0 && line <= 20 && "exact".equals(rule);
                        if (line > 0 && (rule == null || rule.equals("auto"))) p.line = line / 240f;
                    }
                    case "ind" -> {
                        if (p == null || !inParaProps) break;
                        String left = x.getAttributeValue(W, "left");
                        p.left = points(left == null ? x.getAttributeValue(W, "start") : left, 0);
                        float hang = points(x.getAttributeValue(W, "hanging"), 0);
                        p.first = hang > 0 ? -hang : points(x.getAttributeValue(W, "firstLine"), 0);
                    }
                    case "bottom" -> {
                        if (p != null && inParaProps && val(x) != null && !val(x).equals("none") && !val(x).equals("nil")) p.ruled = true;
                    }
                    case "color" -> {
                        if (r != null && inRunProps) r.color = Run.hex(val(x));
                    }
                    case "highlight" -> {
                        if (r != null && inRunProps) for (var h : DocxWriter.HIGHLIGHTERS.entrySet()) if (h.getValue().equals(val(x))) r.highlight = h.getKey();
                    }
                    case "vertAlign" -> {
                        if (r == null || !inRunProps) break;
                        if ("superscript".equals(val(x))) r.marks.add(Mark.SUPERSCRIPT);
                        if ("subscript".equals(val(x))) r.marks.add(Mark.SUBSCRIPT);
                    }
                    case "headerReference" -> {
                        if ("default".equals(x.getAttributeValue(W, "type"))) headerRel = x.getAttributeValue(R, "id");
                    }
                    case "footerReference" -> {
                        if ("default".equals(x.getAttributeValue(W, "type"))) footerRel = x.getAttributeValue(R, "id");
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
                        for (Change c : open) if (r.change == null || !c.added()) r.change = c;   // taken out again counts as taken out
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
                    case "t", "delText" -> {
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
                        if (fields.contains(Boolean.TRUE)) break;
                        flushRun(p, r, link, remark(remarks));
                        r = r.next();
                        if ("page".equals(type)) {
                            if (!p.runs.isEmpty() || p.done.isEmpty() && p.style != Style.NORMAL) p.done.add(p.build());
                            p.done.add(new Block.PageBreak());
                            p.runs.clear();
                        } else if ("column".equals(type)) {
                            if (!p.runs.isEmpty()) p.done.add(p.build());
                            p.done.add(new Block.ColumnBreak());
                            p.runs.clear();
                        } else {
                            p.runs.add(Run.of(Break.LINE).withChange(r.change));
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
                    case "sectPr" -> {
                        cols = new Part(partStart, 1, Block.Columns.GAP, false, "nextPage");
                    }
                    case "type" -> {
                        if (cols != null) cols = new Part(cols.at, cols.count, cols.gap, cols.line, String.valueOf(val(x)));
                    }
                    case "cols" -> {
                        if (cols != null) cols = new Part(cols.at, parseInt(x.getAttributeValue(W, "num"), 1), parseInt(x.getAttributeValue(W, "space"), 720) / 20f, "1".equals(x.getAttributeValue(W, "sep")) || "true".equals(x.getAttributeValue(W, "sep")) || "on".equals(x.getAttributeValue(W, "sep")), cols.type);
                    }
                    case "pgSz" -> {
                        int w = parseInt(x.getAttributeValue(W, "w"), 0);
                        int h = parseInt(x.getAttributeValue(W, "h"), 0);
                        size = Doc.PageSize.nearest(w, h);
                        landscape = w > h;
                    }
                    case "pgMar" -> {
                        margin = parseInt(x.getAttributeValue(W, "left"), margin);
                        top = Math.abs(parseInt(x.getAttributeValue(W, "top"), margin));   // negative: may overlap the header
                        right = parseInt(x.getAttributeValue(W, "right"), margin);
                        bottom = Math.abs(parseInt(x.getAttributeValue(W, "bottom"), margin));
                    }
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
                    case "del", "moveFrom", "ins", "moveTo" -> open.poll();
                    default -> {
                    }
                }
                if (x.getLocalName().equals("sdt")) {
                    if (tocSdt == sdt) tocSdt = 0;
                    sdt--;
                }
                if (tocSdt > 0) continue;
                switch (x.getLocalName()) {
                    case "sectPr" -> {
                        if (cols != null && p != null) p.part = cols;
                        else if (cols != null && cells.isEmpty()) parts.add(cols);
                        cols = null;
                    }
                    case "pPr" -> inParaProps = false;
                    case "trPr" -> inRowProps = false;
                    case "tcPr" -> inCellProps = false;
                    case "rPr" -> inRunProps = false;
                    case "r" -> {
                        if (p != null && r != null) flushRun(p, r, link, remark(remarks));
                        r = null;
                    }
                    case "hyperlink" -> link = null;
                    case "p" -> {
                        if (p == null) break;
                        Part part = p.part;
                        if (part != null && p.tiny && p.runs.isEmpty() && p.done.isEmpty()) {   // only there to hold the settings
                            parts.add(part);
                            partStart = body.size();
                            p = null;
                            break;
                        }
                        List<Block> made = new ArrayList<>();
                        if (p.ruled && p.runs.isEmpty() && p.done.isEmpty() && cells.isEmpty()) {
                            body.add(new Block.Rule());
                            p = null;
                            break;
                        }
                        if (p.pageBreakBefore) made.add(new Block.PageBreak());
                        made.addAll(p.done);
                        // text after a page break continues the paragraph; nothing after it means nothing to add
                        if (p.done.isEmpty() || !p.runs.isEmpty() || !(p.done.getLast() instanceof Block.PageBreak || p.done.getLast() instanceof Block.ColumnBreak)) made.add(p.build());
                        if (!cells.isEmpty()) {
                            for (Block b : made) if (b instanceof Block.Para para) cells.peek().add(para);
                        } else {
                            body.addAll(made);
                            if (part != null) {
                                parts.add(part);
                                partStart = body.size();
                            }
                        }
                        p = null;
                    }
                    case "tc" -> {
                        if (cells.isEmpty() || rows.isEmpty()) break;
                        T t = tables.peek();
                        t.row.add(new int[]{rows.peek().size(), t.span, t.down});
                        rows.peek().add(cells.pop());
                        t.fills.getLast().add(t.fill);
                        // a cell across several columns: empty cells after it keep the columns lined up
                        for (int i = 1; i < t.span; i++) {
                            rows.peek().add(new ArrayList<>());
                            t.fills.getLast().add(t.fill);
                        }
                        t.span = 1;
                    }
                    case "tr" -> {
                        if (rows.isEmpty() || tables.isEmpty()) break;
                        T t = tables.peek();
                        List<List<Block.Para>> row = rows.pop();
                        t.rows.add(row);
                        t.endRow();
                    }
                    case "tbl" -> {
                        if (tables.isEmpty()) break;
                        T t = tables.pop();
                        if (!cells.isEmpty()) {
                            // a table inside a table cell: keep its text as paragraphs in that cell
                            for (var row : t.rows) {
                                List<String> texts = new ArrayList<>();
                                for (var cell : row) texts.add(Block.Table.cellText(cell));
                                cells.peek().add(Block.Para.of(String.join("\t", texts)));
                            }
                        } else if (!t.rows.isEmpty()) {
                            if (t.header) {
                                // the shading EDX Quill gives a heading row isn't a colour somebody chose
                                List<String> first = t.fills.getFirst();
                                first.replaceAll(f -> f.equals(DocxWriter.HEADER_FILL) ? "" : f);
                            }
                            body.add(t.build());
                        }
                    }
                    default -> {
                    }
                }
            }
        }
        for (int i = parts.size() - 1; i >= 0; i--) {
            Part c = parts.get(i);
            int at = Math.min(c.at, body.size());
            body.add(at, new Block.Columns(c.count, c.gap, c.line));
            if (i == 0 || c.type.equals("continuous")) continue;
            if (c.type.equals("nextColumn")) body.add(at, new Block.ColumnBreak());
            else if (at > 0 && at < body.size() - 1 && !(body.get(at - 1) instanceof Block.PageBreak)) body.add(at, new Block.PageBreak());
        }
        body = new ArrayList<>(Block.Columns.tidy(body));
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
        String header = readPageLine(headerRel);
        String footer = footerRel == null ? meta.page().footer() : readPageLine(footerRel);
        return new Doc(new Doc.Meta(meta.title(), meta.author(), size, margin, new Doc.Page(landscape, top, right, bottom, header, footer), tracking), tidy);
    }

    private static void mark(Rn r, boolean inRunProps, XMLStreamReader x, Mark m) {
        if (r != null && inRunProps) {
            if (on(x)) r.marks.add(m);
            else r.marks.remove(m);
        }
    }

    private Comment remark(Deque<String> open) {
        for (String id : open) if (comments.containsKey(id)) return comments.get(id);
        return null;
    }

    private static void addInline(P p, Rn r, String link, Inline what, Comment remark) {
        flushRun(p, r, link, remark);
        p.runs.add(what instanceof Note ? new Run(Run.OBJECT, Set.of(), null, null, 0f, null, null, what, remark, r.change)
                : new Run(Run.OBJECT, r.marks, link, null, 0f, null, null, what, remark, r.change));
    }

    private static float points(String twips, float otherwise) {
        return twips == null ? otherwise : parseInt(twips, 0) / 20f;
    }

    private static void flushRun(P p, Rn r, String link, Comment remark) {
        if (!r.text.isEmpty()) p.runs.add(new Run(r.text.toString(), r.marks, link, r.font, r.size, r.color, r.highlight, null, remark, r.change));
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
