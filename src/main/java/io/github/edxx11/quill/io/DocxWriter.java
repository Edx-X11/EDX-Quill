package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Formula;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a {@link Doc} as a Word document (.docx, Office Open XML). The package holds only what Word, LibreOffice
 * and Google Docs need: the body, styles, list numbering, links, pictures, footnotes, comments, the header and footer,
 * and document properties.
 */
public final class DocxWriter {

    static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String REL_PKG = "http://schemas.openxmlformats.org/package/2006/relationships";

    private final Map<String, String> links = new LinkedHashMap<>();
    /** One numbering instance per numbered list, so each list restarts at 1. */
    private final List<Integer> numberedLists = new ArrayList<>();

    /** Pictures by content, so the same one is stored once: the picture and its part's name. */
    private final Map<String, Picture> media = new LinkedHashMap<>();
    private final List<Note> notes = new ArrayList<>();
    private final List<Comment> comments = new ArrayList<>();
    private int drawings;
    private int headingMarks;
    private Doc doc;

    /** Numbering ids for checklists, well clear of the numbered lists' own. */
    static final int UNCHECKED = 9001;
    static final int CHECKED = 9002;

    private DocxWriter() {
    }

    public static void write(Doc doc, OutputStream out) throws IOException {
        new DocxWriter().writePackage(doc, out);
    }

    private void writePackage(Doc doc, OutputStream out) throws IOException {
        this.doc = doc;
        String body = document(doc);   // first, so links, lists, pictures and notes are collected
        Doc.Page page = doc.meta().page();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "[Content_Types].xml", contentTypes(page));
            put(zip, "_rels/.rels", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="%s">
                    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                    <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
                    <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
                    </Relationships>
                    """.formatted(REL_PKG));
            put(zip, "word/document.xml", body);
            put(zip, "word/_rels/document.xml.rels", documentRels());
            put(zip, "word/styles.xml", styles());
            put(zip, "word/numbering.xml", numbering());
            put(zip, "word/settings.xml", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <w:settings xmlns:w="%s">%s<w:defaultTabStop w:val="720"/>%s<w:compat><w:compatSetting w:name="compatibilityMode" w:uri="http://schemas.microsoft.com/office/word" w:val="15"/></w:compat></w:settings>
                    """.formatted(W, doc.meta().tracking() ? "<w:trackRevisions/>" : "", notes.isEmpty() ? "" : "<w:footnotePr><w:footnote w:id=\"-1\"/><w:footnote w:id=\"0\"/></w:footnotePr>"));
            for (var e : media.entrySet()) {
                ZipEntry z = new ZipEntry("word/media/" + e.getKey());
                zip.putNextEntry(z);
                zip.write(e.getValue().data());
                zip.closeEntry();
            }
            if (!notes.isEmpty()) put(zip, "word/footnotes.xml", footnotes());
            if (!comments.isEmpty()) put(zip, "word/comments.xml", commentsPart());
            if (!page.header().isEmpty()) put(zip, "word/header1.xml", pageLine("hdr", "Header", page.header()));
            if (!page.footer().isEmpty()) put(zip, "word/footer1.xml", pageLine("ftr", "Footer", page.footer()));
            put(zip, "docProps/core.xml", core(doc));
            put(zip, "docProps/app.xml", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>EDX Quill</Application><AppVersion>2.0000</AppVersion></Properties>
                    """);
        }
    }

    private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private String contentTypes(Doc.Page page) {
        StringBuilder more = new StringBuilder();
        java.util.Set<String> kinds = new java.util.TreeSet<>();
        for (Picture p : media.values()) if (kinds.add(p.extension())) more.append("<Default Extension=\"").append(p.extension()).append("\" ContentType=\"").append(attr(p.type())).append("\"/>\n");
        String part = "<Override PartName=\"/word/%s.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.%s+xml\"/>\n";
        if (!notes.isEmpty()) more.append(part.formatted("footnotes", "footnotes"));
        if (!comments.isEmpty()) more.append(part.formatted("comments", "comments"));
        if (!page.header().isEmpty()) more.append(part.formatted("header1", "header"));
        if (!page.footer().isEmpty()) more.append(part.formatted("footer1", "footer"));
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
                <Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>
                <Override PartName="/word/settings.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml"/>
                <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
                <Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>
                </Types>
                """.replace("</Types>", more + "</Types>");
    }

    private String documentRels() {
        StringBuilder sb = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="%s">
                <Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                <Relationship Id="rIdNumbering" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/>
                <Relationship Id="rIdSettings" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/settings" Target="settings.xml"/>
                """.formatted(REL_PKG));
        for (var e : links.entrySet()) {
            sb.append("<Relationship Id=\"").append(e.getValue())
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink\" Target=\"")
                    .append(attr(e.getKey())).append("\" TargetMode=\"External\"/>\n");
        }
        String base = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/";
        String rel = "<Relationship Id=\"%s\" Type=\"" + base + "%s\" Target=\"%s\"/>\n";
        for (String name : media.keySet()) sb.append(rel.formatted(relId(name), "image", "media/" + name));
        if (!notes.isEmpty()) sb.append(rel.formatted("rIdFootnotes", "footnotes", "footnotes.xml"));
        if (!comments.isEmpty()) sb.append(rel.formatted("rIdComments", "comments", "comments.xml"));
        if (!doc.meta().page().header().isEmpty()) sb.append(rel.formatted("rIdHeader", "header", "header1.xml"));
        if (!doc.meta().page().footer().isEmpty()) sb.append(rel.formatted("rIdFooter", "footer", "footer1.xml"));
        return sb.append("</Relationships>\n").toString();
    }

    private static String core(Doc doc) {
        String now = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
                <dc:title>%s</dc:title><dc:creator>%s</dc:creator>
                <dcterms:modified xsi:type="dcterms:W3CDTF">%s</dcterms:modified>
                </cp:coreProperties>
                """.formatted(text(doc.meta().title()), text(doc.meta().author()), now);
    }

    // ------------------------------------------------------------------------------------------- body

    private String document(Doc doc) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                .append("<w:document xmlns:w=\"").append(W).append("\" xmlns:r=\"").append(R).append("\"><w:body>\n");
        int currentList = -1;
        Block previous = null;
        List<Block> blocks = Block.Columns.fitted(doc.body(), contentTwips() / 20f);
        Block.Columns columns = Block.Columns.ONE;
        int parts = 0;
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            if (b instanceof Block.Para p && p.style() == Style.NUMBERED) {
                boolean continues = previous instanceof Block.Para q && q.style() == Style.NUMBERED;
                if (!continues || currentList < 0) {
                    numberedLists.add(numberedLists.size());
                    currentList = numberedLists.size() - 1;
                }
            }
            switch (b) {
                case Block.Para p -> para(sb, p, currentList);
                case Block.Table t -> {
                    table(sb, t);
                    // Word needs a paragraph between a table and anything that isn't one, and at the very end
                    if (i + 1 >= blocks.size() || !(blocks.get(i + 1) instanceof Block.Para)) sb.append("<w:p/>\n");
                }
                case Block.ColumnBreak cb -> sb.append("<w:p><w:r><w:br w:type=\"column\"/></w:r></w:p>\n");
                case Block.Columns c -> {
                    if (i > 0) {   // the settings of what came before, in a paragraph too small to see
                        sb.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"20\" w:lineRule=\"exact\"/>");
                        section(sb, columns, parts++ > 0);
                        sb.append("</w:pPr></w:p>\n");
                    }
                    columns = c;
                }
                case Block.PageBreak pb -> sb.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n");
                case Block.Rule r -> sb.append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"8C7480\"/></w:pBdr></w:pPr></w:p>\n");
                case Block.Contents c -> contents(sb);
            }
            previous = b;
        }
        section(sb, columns, parts > 0);
        return sb.append("\n</w:body></w:document>\n").toString();
    }

    /** The paper, margins and columns of a part of the document. */
    private void section(StringBuilder sb, Block.Columns c, boolean goesOn) {
        Doc.Meta m = doc.meta();
        sb.append("<w:sectPr>");
        if (!m.page().header().isEmpty()) sb.append("<w:headerReference w:type=\"default\" r:id=\"rIdHeader\"/>");
        if (!m.page().footer().isEmpty()) sb.append("<w:footerReference w:type=\"default\" r:id=\"rIdFooter\"/>");
        if (goesOn) sb.append("<w:type w:val=\"continuous\"/>");
        sb.append("<w:pgSz w:w=\"").append(m.widthTwips()).append("\" w:h=\"").append(m.heightTwips()).append(m.page().landscape() ? "\" w:orient=\"landscape" : "")
                .append("\"/><w:pgMar w:top=\"").append(m.top()).append("\" w:right=\"").append(m.right()).append("\" w:bottom=\"").append(m.bottom())
                .append("\" w:left=\"").append(m.marginTwips()).append("\" w:header=\"").append(Math.min(708, m.top() / 2)).append("\" w:footer=\"")
                .append(Math.min(708, m.bottom() / 2)).append("\" w:gutter=\"0\"/>");
        if (c.count() > 1) sb.append("<w:cols w:num=\"").append(c.count()).append("\" w:space=\"").append(Math.round(c.gap() * 20)).append(c.line() ? "\" w:sep=\"1" : "").append("\"/>");
        sb.append("</w:sectPr>");
    }

    private int contentTwips() {
        return Math.max(720, doc.meta().widthTwips() - doc.meta().marginTwips() - doc.meta().right());
    }

    /** A table of contents Word can update, already filled in so it reads right before anyone does. */
    private void contents(StringBuilder sb) {
        List<Block.Para> heads = doc.headings();
        List<Integer> pages = io.github.edxx11.quill.ui.PageLayout.headingPages(doc);
        String tab = "<w:tabs><w:tab w:val=\"right\" w:leader=\"dot\" w:pos=\"" + contentTwips() + "\"/></w:tabs>";
        String begin = "<w:r><w:fldChar w:fldCharType=\"begin\"/></w:r><w:r><w:instrText xml:space=\"preserve\"> TOC \\o \"1-3\" \\h \\z \\u </w:instrText></w:r><w:r><w:fldChar w:fldCharType=\"separate\"/></w:r>";
        sb.append("<w:sdt><w:sdtPr><w:docPartObj><w:docPartGallery w:val=\"Table of Contents\"/><w:docPartUnique/></w:docPartObj></w:sdtPr><w:sdtContent>\n")
                .append("<w:p><w:pPr><w:pStyle w:val=\"TOCHeading\"/></w:pPr><w:r><w:t>Contents</w:t></w:r></w:p>\n");
        if (heads.isEmpty()) sb.append("<w:p>").append(begin).append("</w:p>\n");
        for (int i = 0; i < heads.size(); i++) {
            int level = heads.get(i).style().outlineLevel();
            sb.append("<w:p><w:pPr><w:pStyle w:val=\"TOC").append(level).append("\"/>").append(tab).append("</w:pPr>").append(i == 0 ? begin : "")
                    .append("<w:hyperlink w:anchor=\"_Toc").append(i + 1).append("\" w:history=\"1\"><w:r><w:t xml:space=\"preserve\">").append(text(heads.get(i).text()))
                    .append("</w:t></w:r><w:r><w:tab/></w:r><w:r><w:t>").append(i < pages.size() ? pages.get(i) : 1).append("</w:t></w:r></w:hyperlink></w:p>\n");
        }
        sb.append("<w:p><w:r><w:fldChar w:fldCharType=\"end\"/></w:r></w:p>\n</w:sdtContent></w:sdt>\n");
    }

    /** How the paragraph being written lines up. */
    private Align align = Align.LEFT;

    private void para(StringBuilder sb, Block.Para p, int list) {
        align = p.align();
        sb.append("<w:p><w:pPr>");
        if (p.style() != Style.NORMAL) sb.append("<w:pStyle w:val=\"").append(p.style().id).append("\"/>");
        if (p.style().isList()) {
            int numId = p.style() == Style.BULLET ? 1 : p.style() == Style.CHECKLIST ? p.format().checked() ? CHECKED : UNCHECKED : 2 + list;
            sb.append("<w:numPr><w:ilvl w:val=\"").append(p.level()).append("\"/><w:numId w:val=\"").append(numId).append("\"/></w:numPr>");
        }
        ParaFormat f = p.format();
        if (f.line() > 0 || f.before() >= 0 || f.after() >= 0) {
            sb.append("<w:spacing");
            if (f.before() >= 0) sb.append(" w:before=\"").append(Math.round(f.before() * 20)).append('"');
            if (f.after() >= 0) sb.append(" w:after=\"").append(Math.round(f.after() * 20)).append('"');
            if (f.line() > 0) sb.append(" w:line=\"").append(Math.round(f.line() * 240)).append("\" w:lineRule=\"auto\"");
            sb.append("/>");
        }
        if (f.indent() != 0 || f.firstLine() != 0) {
            // the style's own indent is added in: Word's is measured from the margin
            float base = p.style().isList() ? 36f * (p.level() + 1) : p.style() == Style.QUOTE ? QUOTE_INDENT : 0f;
            sb.append("<w:ind w:left=\"").append(Math.round((base + f.indent()) * 20)).append('"');
            if (p.style().isList()) sb.append(" w:hanging=\"360\"");
            else if (f.firstLine() > 0) sb.append(" w:firstLine=\"").append(Math.round(f.firstLine() * 20)).append('"');
            else if (f.firstLine() < 0) sb.append(" w:hanging=\"").append(Math.round(-f.firstLine() * 20)).append('"');
            sb.append("/>");
        }
        if (p.align() != Align.LEFT) {
            String jc = switch (p.align()) {
                case CENTER -> "center";
                case RIGHT -> "right";
                case JUSTIFY -> "both";
                default -> "left";
            };
            sb.append("<w:jc w:val=\"").append(jc).append("\"/>");
        }
        if (p.end() != null) sb.append("<w:rPr>").append(change(p.end())).append("/></w:rPr>");
        sb.append("</w:pPr>");
        int mark = p.style().outlineLevel() > 0 && !p.text().isBlank() ? ++headingMarks : 0;
        if (mark > 0) sb.append("<w:bookmarkStart w:id=\"").append(mark).append("\" w:name=\"_Toc").append(mark).append("\"/>");
        Comment open = null;
        for (Run r : p.runs()) {
            if (!java.util.Objects.equals(open, r.comment())) {
                if (open != null) endComment(sb);
                open = r.comment();
                if (open != null) {
                    comments.add(open);
                    sb.append("<w:commentRangeStart w:id=\"").append(comments.size() - 1).append("\"/>");
                }
            }
            if (r.link() != null) {
                String id = links.computeIfAbsent(r.link(), k -> "rIdLink" + (links.size() + 1));
                sb.append("<w:hyperlink r:id=\"").append(id).append("\">");
                run(sb, r, true);
                sb.append("</w:hyperlink>");
            } else {
                run(sb, r, false);
            }
        }
        if (open != null) endComment(sb);
        if (mark > 0) sb.append("<w:bookmarkEnd w:id=\"").append(mark).append("\"/>");
        sb.append("</w:p>\n");
    }

    private void endComment(StringBuilder sb) {
        int id = comments.size() - 1;
        sb.append("<w:commentRangeEnd w:id=\"").append(id).append("\"/><w:r><w:commentReference w:id=\"").append(id).append("\"/></w:r>");
    }

    /** The left indent of the Quote style, in points. */
    static final float QUOTE_INDENT = 567 / 20f;

    /** Word's highlighter colours: the only ones its own highlight button knows. */
    static final Map<String, String> HIGHLIGHTERS = Map.ofEntries(Map.entry("FFFF00", "yellow"), Map.entry("00FF00", "green"), Map.entry("00FFFF", "cyan"),
            Map.entry("FF00FF", "magenta"), Map.entry("0000FF", "blue"), Map.entry("FF0000", "red"), Map.entry("000080", "darkBlue"),
            Map.entry("008080", "darkCyan"), Map.entry("008000", "darkGreen"), Map.entry("800080", "darkMagenta"), Map.entry("800000", "darkRed"),
            Map.entry("808000", "darkYellow"), Map.entry("808080", "darkGray"), Map.entry("C0C0C0", "lightGray"), Map.entry("000000", "black"));

    private int changes = 90_000;   // well clear of the numbers bookmarks and comments use

    /** The start of a tracked change, without its closing bracket. */
    private String change(Change c) {
        return (c.added() ? "<w:ins" : "<w:del") + " w:id=\"" + ++changes + "\" w:author=\"" + attr(c.by().isEmpty() ? "Unknown" : c.by()) + '"'
                + (c.when().isEmpty() ? "" : " w:date=\"" + attr(c.when()) + '"');
    }

    private void run(StringBuilder sb, Run r, boolean link) {
        boolean gone = r.change() != null && !r.change().added();
        if (r.inline() instanceof Formula f) {   // equations stand beside the runs, not in them
            if (r.change() != null) sb.append(change(r.change())).append('>');
            if (f.display()) sb.append("<m:oMathPara xmlns:m=\"").append(io.github.edxx11.quill.math.Xml.WORD_MATH).append("\"><m:oMathParaPr><m:jc m:val=\"").append(align == Align.LEFT ? "left" : align == Align.RIGHT ? "right" : "center").append("\"/></m:oMathParaPr>");
            sb.append(f.toWord());
            if (f.display()) sb.append("</m:oMathPara>");
            if (r.change() != null) sb.append(gone ? "</w:del>" : "</w:ins>");
            return;
        }
        if (r.change() != null) sb.append(change(r.change())).append('>');
        sb.append("<w:r>");
        StringBuilder pr = new StringBuilder();   // in the order Word's schema asks for
        if (r.inline() instanceof Note) pr.append("<w:rStyle w:val=\"FootnoteReference\"/>");
        else if (link) pr.append("<w:rStyle w:val=\"Hyperlink\"/>");
        if (r.has(Mark.CODE)) pr.append("<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\" w:cs=\"Consolas\"/>");
        else if (r.font() != null) {
            String f = attr(r.font());
            pr.append("<w:rFonts w:ascii=\"").append(f).append("\" w:hAnsi=\"").append(f).append("\" w:eastAsia=\"").append(f).append("\" w:cs=\"").append(f).append("\"/>");
        }
        if (r.has(Mark.BOLD)) pr.append("<w:b/>");
        if (r.has(Mark.ITALIC)) pr.append("<w:i/>");
        if (r.has(Mark.STRIKE)) pr.append("<w:strike/>");
        if (r.color() != null) pr.append("<w:color w:val=\"").append(r.color()).append("\"/>");
        if (r.size() > 0) {
            int half = Math.round(r.size() * 2f);
            pr.append("<w:sz w:val=\"").append(half).append("\"/><w:szCs w:val=\"").append(half).append("\"/>");
        }
        String pen = r.highlight() == null ? null : HIGHLIGHTERS.get(r.highlight());
        if (pen != null) pr.append("<w:highlight w:val=\"").append(pen).append("\"/>");
        if (r.has(Mark.UNDERLINE)) pr.append("<w:u w:val=\"single\"/>");
        if (r.highlight() != null && pen == null) pr.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"").append(r.highlight()).append("\"/>");
        if (r.has(Mark.SUPERSCRIPT)) pr.append("<w:vertAlign w:val=\"superscript\"/>");
        if (r.has(Mark.SUBSCRIPT)) pr.append("<w:vertAlign w:val=\"subscript\"/>");
        if (!pr.isEmpty()) sb.append("<w:rPr>").append(pr).append("</w:rPr>");
        if (r.inline() instanceof Note n) {
            notes.add(n);
            sb.append("<w:footnoteReference w:id=\"").append(notes.size()).append("\"/>");
        } else if (r.inline() instanceof Picture p) {
            drawing(sb, p);
        } else if (r.inline() == Break.LINE) {
            sb.append("<w:br/>");
        } else {
            String[] parts = r.text().split("\t", -1);
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) sb.append("<w:tab/>");
                if (!parts[i].isEmpty()) sb.append(gone ? "<w:delText" : "<w:t").append(" xml:space=\"preserve\">").append(text(parts[i])).append(gone ? "</w:delText>" : "</w:t>");
            }
        }
        sb.append("</w:r>");
        if (r.change() != null) sb.append(gone ? "</w:del>" : "</w:ins>");
    }

    // --------------------------------------------------------------------------- pictures, notes, comments

    private static String relId(String mediaName) {
        return "rIdImg" + mediaName.replaceAll("\\D", "");
    }

    private void drawing(StringBuilder sb, Picture p) {
        String name = null;
        for (var e : media.entrySet()) if (java.util.Arrays.equals(e.getValue().data(), p.data())) name = e.getKey();
        if (name == null) {
            name = "image" + (media.size() + 1) + "." + p.extension();
            media.put(name, p);
        }
        long cx = Math.round(p.width() * 12700d);   // 12700 EMU to a point
        long cy = Math.round(p.height() * 12700d);
        int id = ++drawings;
        String alt = attr(p.alt());
        sb.append("<w:drawing><wp:inline xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent cx=\"")
                .append(cx).append("\" cy=\"").append(cy).append("\"/><wp:docPr id=\"").append(id).append("\" name=\"Picture ").append(id).append("\" descr=\"").append(alt)
                .append("\"/><wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                .append("<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                .append("<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:nvPicPr><pic:cNvPr id=\"").append(id).append("\" name=\"").append(name).append("\"/><pic:cNvPicPr/></pic:nvPicPr>")
                .append("<pic:blipFill><a:blip r:embed=\"").append(relId(name)).append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                .append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(cx).append("\" cy=\"").append(cy)
                .append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing>");
    }

    private String footnotes() {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<w:footnotes xmlns:w=\"").append(W).append("\">\n")
                .append("<w:footnote w:type=\"separator\" w:id=\"-1\"><w:p><w:r><w:separator/></w:r></w:p></w:footnote>\n")
                .append("<w:footnote w:type=\"continuationSeparator\" w:id=\"0\"><w:p><w:r><w:continuationSeparator/></w:r></w:p></w:footnote>\n");
        for (int i = 0; i < notes.size(); i++) {
            sb.append("<w:footnote w:id=\"").append(i + 1).append("\"><w:p><w:pPr><w:pStyle w:val=\"FootnoteText\"/></w:pPr><w:r><w:rPr><w:rStyle w:val=\"FootnoteReference\"/></w:rPr><w:footnoteRef/></w:r><w:r><w:t xml:space=\"preserve\"> ")
                    .append(text(notes.get(i).text())).append("</w:t></w:r></w:p></w:footnote>\n");
        }
        return sb.append("</w:footnotes>\n").toString();
    }

    private String commentsPart() {
        String now = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<w:comments xmlns:w=\"").append(W).append("\">\n");
        for (int i = 0; i < comments.size(); i++) {
            Comment c = comments.get(i);
            String who = c.author().isEmpty() ? "Author" : c.author();
            sb.append("<w:comment w:id=\"").append(i).append("\" w:author=\"").append(attr(c.author())).append("\" w:date=\"").append(now).append("\" w:initials=\"")
                    .append(attr(who.substring(0, who.offsetByCodePoints(0, 1)))).append("\">");
            for (String line : c.text().split("\n", -1)) sb.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(text(line)).append("</w:t></w:r></w:p>");
            sb.append("</w:comment>\n");
        }
        return sb.append("</w:comments>\n").toString();
    }

    /** A header or footer: left, centre and right by tab stops, with fields for the parts that change. */
    private String pageLine(String root, String style, String line) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<w:").append(root).append(" xmlns:w=\"").append(W)
                .append("\"><w:p><w:pPr><w:pStyle w:val=\"").append(style).append("\"/><w:tabs><w:tab w:val=\"center\" w:pos=\"").append(contentTwips() / 2)
                .append("\"/><w:tab w:val=\"right\" w:pos=\"").append(contentTwips()).append("\"/></w:tabs></w:pPr>");
        var m = java.util.regex.Pattern.compile("\t|\\{(page|pages|title|date)\\}|[^\t{]+|\\{").matcher(line);
        while (m.find()) {
            String t = m.group();
            if (t.equals("\t")) sb.append("<w:r><w:tab/></w:r>");
            else if (m.group(1) != null) {
                String field = switch (m.group(1)) {
                    case "page" -> "PAGE";
                    case "pages" -> "NUMPAGES";
                    case "title" -> "TITLE";
                    default -> "DATE \\@ &quot;d MMMM yyyy&quot;";
                };
                String shown = Doc.pageLine(t, doc.meta(), "1", "1")[0];
                sb.append("<w:fldSimple w:instr=\" ").append(field).append(" \"><w:r><w:t xml:space=\"preserve\">").append(text(shown)).append("</w:t></w:r></w:fldSimple>");
            } else sb.append("<w:r><w:t xml:space=\"preserve\">").append(text(t)).append("</w:t></w:r>");
        }
        return sb.append("</w:p></w:").append(root).append(">\n").toString();
    }

    private void table(StringBuilder sb, Block.Table t) {
        int cols = Math.max(1, t.columns());
        int[] width = new int[cols];
        for (int i = 0; i < cols; i++) width[i] = Math.max(60, Math.round(contentTwips() * t.share(i)));
        sb.append("<w:tbl><w:tblPr><w:tblStyle w:val=\"TableGrid\"/><w:tblW w:w=\"5000\" w:type=\"pct\"/><w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>");
        for (int w : width) sb.append("<w:gridCol w:w=\"").append(w).append("\"/>");
        sb.append("</w:tblGrid>\n");
        for (int r = 0; r < t.rows().size(); r++) {
            List<List<Block.Para>> row = t.rows().get(r);
            boolean head = r == 0 && t.header();
            sb.append("<w:tr>").append(head ? "<w:trPr><w:tblHeader/></w:trPr>" : "");
            for (int c = 0; c < cols; c++) {
                Block.Table.Merge m = t.merge(r, c);
                int wide = m == null ? 1 : m.cols();
                int w = 0;
                for (int i = 0; i < wide; i++) w += width[c + i];
                List<Block.Para> cell = c < row.size() && (m == null || r == m.row()) ? row.get(c) : List.of();
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(w).append("\" w:type=\"dxa\"/>");
                if (wide > 1) sb.append("<w:gridSpan w:val=\"").append(wide).append("\"/>");
                if (m != null && m.rows() > 1) sb.append(r == m.row() ? "<w:vMerge w:val=\"restart\"/>" : "<w:vMerge/>");
                String fill = t.fill(m == null ? r : m.row(), c);
                if (fill == null && head) fill = HEADER_FILL;
                if (fill != null) sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"").append(fill).append("\"/>");
                sb.append("</w:tcPr>");
                if (cell.isEmpty()) sb.append("<w:p/>");   // every cell needs a paragraph
                // each cell's numbered lists count from 1 on their own
                int list = -1;
                for (Block.Para p : cell) {
                    if (p.style() == Style.NUMBERED) {
                        if (list < 0) {
                            numberedLists.add(numberedLists.size());
                            list = numberedLists.size() - 1;
                        }
                    } else list = -1;
                    para(sb, p, Math.max(0, list));
                }
                sb.append("</w:tc>");
                c += wide - 1;
            }
            sb.append("</w:tr>\n");
        }
        sb.append("</w:tbl>\n");
    }

    /** What a heading row is shaded with when its cells have no colour of their own. */
    static final String HEADER_FILL = "F6ECEE";

    // ----------------------------------------------------------------------------------------- styles

    private static String styles() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:styles xmlns:w="%s">
                <w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Calibri" w:cs="Calibri"/><w:sz w:val="22"/><w:szCs w:val="22"/><w:lang w:val="en-GB"/></w:rPr></w:rPrDefault>
                <w:pPrDefault><w:pPr><w:spacing w:after="160" w:line="276" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>
                <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>
                <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:spacing w:after="240"/><w:outlineLvl w:val="0"/></w:pPr><w:rPr><w:rFonts w:ascii="Cambria" w:hAnsi="Cambria"/><w:b/><w:sz w:val="52"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="360" w:after="120"/><w:outlineLvl w:val="0"/></w:pPr><w:rPr><w:rFonts w:ascii="Cambria" w:hAnsi="Cambria"/><w:b/><w:color w:val="C46B78"/><w:sz w:val="36"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="240" w:after="80"/><w:outlineLvl w:val="1"/></w:pPr><w:rPr><w:rFonts w:ascii="Cambria" w:hAnsi="Cambria"/><w:b/><w:color w:val="C46B78"/><w:sz w:val="30"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="200" w:after="60"/><w:outlineLvl w:val="2"/></w:pPr><w:rPr><w:b/><w:sz w:val="26"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="Quote"><w:name w:val="Quote"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:pBdr><w:left w:val="single" w:sz="18" w:space="8" w:color="E7A3AD"/></w:pBdr><w:ind w:left="567"/></w:pPr><w:rPr><w:i/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="Code"><w:name w:val="Code"/><w:basedOn w:val="Normal"/><w:qFormat/><w:pPr><w:shd w:val="clear" w:color="auto" w:fill="F3EDEF"/><w:spacing w:after="0"/></w:pPr><w:rPr><w:rFonts w:ascii="Consolas" w:hAnsi="Consolas" w:cs="Consolas"/><w:sz w:val="20"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="ListBullet"><w:name w:val="List Bullet"/><w:basedOn w:val="Normal"/><w:qFormat/><w:pPr><w:contextualSpacing/></w:pPr></w:style>
                <w:style w:type="paragraph" w:styleId="ListNumber"><w:name w:val="List Number"/><w:basedOn w:val="Normal"/><w:qFormat/><w:pPr><w:contextualSpacing/></w:pPr></w:style>
                <w:style w:type="paragraph" w:styleId="Checklist"><w:name w:val="Checklist"/><w:basedOn w:val="Normal"/><w:qFormat/><w:pPr><w:contextualSpacing/></w:pPr></w:style>
                <w:style w:type="paragraph" w:styleId="Header"><w:name w:val="header"/><w:basedOn w:val="Normal"/><w:pPr><w:spacing w:after="0" w:line="240" w:lineRule="auto"/></w:pPr><w:rPr><w:sz w:val="18"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="Footer"><w:name w:val="footer"/><w:basedOn w:val="Normal"/><w:pPr><w:spacing w:after="0" w:line="240" w:lineRule="auto"/></w:pPr><w:rPr><w:sz w:val="18"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="TOCHeading"><w:name w:val="TOC Heading"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:rPr><w:rFonts w:ascii="Cambria" w:hAnsi="Cambria"/><w:b/><w:color w:val="C46B78"/><w:sz w:val="26"/></w:rPr></w:style>
                <w:style w:type="paragraph" w:styleId="TOC1"><w:name w:val="toc 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:pPr><w:spacing w:after="60"/></w:pPr></w:style>
                <w:style w:type="paragraph" w:styleId="TOC2"><w:name w:val="toc 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:pPr><w:spacing w:after="60"/><w:ind w:left="280"/></w:pPr></w:style>
                <w:style w:type="paragraph" w:styleId="TOC3"><w:name w:val="toc 3"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:pPr><w:spacing w:after="60"/><w:ind w:left="560"/></w:pPr></w:style>
                <w:style w:type="paragraph" w:styleId="FootnoteText"><w:name w:val="footnote text"/><w:basedOn w:val="Normal"/><w:pPr><w:spacing w:after="0" w:line="240" w:lineRule="auto"/></w:pPr><w:rPr><w:sz w:val="18"/></w:rPr></w:style>
                <w:style w:type="character" w:styleId="FootnoteReference"><w:name w:val="footnote reference"/><w:rPr><w:vertAlign w:val="superscript"/></w:rPr></w:style>
                <w:style w:type="character" w:default="1" w:styleId="DefaultParagraphFont"><w:name w:val="Default Paragraph Font"/><w:uiPriority w:val="1"/><w:semiHidden/></w:style>
                <w:style w:type="character" w:styleId="Hyperlink"><w:name w:val="Hyperlink"/><w:basedOn w:val="DefaultParagraphFont"/><w:rPr><w:color w:val="0563C1"/><w:u w:val="single"/></w:rPr></w:style>
                <w:style w:type="table" w:default="1" w:styleId="TableNormal"><w:name w:val="Normal Table"/><w:tblPr><w:tblInd w:w="0" w:type="dxa"/><w:tblCellMar><w:top w:w="0" w:type="dxa"/><w:left w:w="108" w:type="dxa"/><w:bottom w:w="0" w:type="dxa"/><w:right w:w="108" w:type="dxa"/></w:tblCellMar></w:tblPr></w:style>
                <w:style w:type="table" w:styleId="TableGrid"><w:name w:val="Table Grid"/><w:basedOn w:val="TableNormal"/><w:pPr><w:spacing w:after="0" w:line="240" w:lineRule="auto"/></w:pPr><w:tblPr><w:tblBorders><w:top w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:left w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:bottom w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:right w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:insideH w:val="single" w:sz="4" w:space="0" w:color="auto"/><w:insideV w:val="single" w:sz="4" w:space="0" w:color="auto"/></w:tblBorders></w:tblPr></w:style>
                </w:styles>
                """.formatted(W);
    }

    private String numbering() {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<w:numbering xmlns:w=\"")
                .append(W).append("\">\n");
        String[] bullets = {"•", "◦", "▪"};
        sb.append("<w:abstractNum w:abstractNumId=\"0\"><w:multiLevelType w:val=\"hybridMultilevel\"/>");
        for (int l = 0; l < 9; l++) {
            sb.append("<w:lvl w:ilvl=\"").append(l).append("\"><w:start w:val=\"1\"/><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"")
                    .append(bullets[l % 3]).append("\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"").append(720 * (l + 1))
                    .append("\" w:hanging=\"360\"/></w:pPr></w:lvl>");
        }
        sb.append("</w:abstractNum>\n<w:abstractNum w:abstractNumId=\"1\"><w:multiLevelType w:val=\"hybridMultilevel\"/>");
        String[] formats = {"decimal", "lowerLetter", "lowerRoman"};
        for (int l = 0; l < 9; l++) {
            sb.append("<w:lvl w:ilvl=\"").append(l).append("\"><w:start w:val=\"1\"/><w:numFmt w:val=\"").append(formats[l % 3])
                    .append("\"/><w:lvlText w:val=\"%").append(l + 1).append(".\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"")
                    .append(720 * (l + 1)).append("\" w:hanging=\"360\"/></w:pPr></w:lvl>");
        }
        sb.append("</w:abstractNum>\n");
        for (int box = 0; box < 2; box++) {
            sb.append("<w:abstractNum w:abstractNumId=\"").append(2 + box).append("\"><w:multiLevelType w:val=\"hybridMultilevel\"/>");
            for (int l = 0; l < 9; l++) {
                sb.append("<w:lvl w:ilvl=\"").append(l).append("\"><w:start w:val=\"1\"/><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"")
                        .append(box == 0 ? "\u2610" : "\u2612").append("\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"").append(720 * (l + 1))
                        .append("\" w:hanging=\"360\"/></w:pPr><w:rPr><w:rFonts w:ascii=\"Segoe UI Symbol\" w:hAnsi=\"Segoe UI Symbol\" w:cs=\"Segoe UI Symbol\"/></w:rPr></w:lvl>");
            }
            sb.append("</w:abstractNum>\n");
        }
        sb.append("<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>\n");
        int lists = Math.max(1, numberedLists.size());
        for (int i = 0; i < lists; i++) {
            sb.append("<w:num w:numId=\"").append(2 + i).append("\"><w:abstractNumId w:val=\"1\"/>")
                    .append("<w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"1\"/></w:lvlOverride></w:num>\n");
        }
        sb.append("<w:num w:numId=\"").append(UNCHECKED).append("\"><w:abstractNumId w:val=\"2\"/></w:num>\n<w:num w:numId=\"").append(CHECKED)
                .append("\"><w:abstractNumId w:val=\"3\"/></w:num>\n");
        return sb.append("</w:numbering>\n").toString();
    }

    // --------------------------------------------------------------------------------------- escaping

    /** Escapes text for XML, dropping characters XML 1.0 can't hold (Word refuses files containing them). */
    static String text(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!storable(s, i)) continue;
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Whether a file can hold the character at {@code i}: not control characters, U+FFFE, U+FFFF or half a surrogate pair. */
    static boolean storable(CharSequence s, int i) {
        char c = s.charAt(i);
        if (Character.isHighSurrogate(c)) return i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1));
        if (Character.isLowSurrogate(c)) return i > 0 && Character.isHighSurrogate(s.charAt(i - 1));
        return c >= 0x20 && c < 0xFFFE || c == '\t' || c == '\n' || c == '\r';
    }

    static String attr(String s) {
        return text(s).replace("\"", "&quot;");
    }
}
