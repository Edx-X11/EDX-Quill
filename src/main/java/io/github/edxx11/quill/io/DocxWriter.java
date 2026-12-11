package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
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
 * and Google Docs need: the body, styles, list numbering, links and document properties.
 */
public final class DocxWriter {

    static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String REL_PKG = "http://schemas.openxmlformats.org/package/2006/relationships";

    private final Map<String, String> links = new LinkedHashMap<>();
    /** One numbering instance per numbered list, so each list restarts at 1. */
    private final List<Integer> numberedLists = new ArrayList<>();

    private DocxWriter() {
    }

    public static void write(Doc doc, OutputStream out) throws IOException {
        new DocxWriter().writePackage(doc, out);
    }

    private void writePackage(Doc doc, OutputStream out) throws IOException {
        String body = document(doc);   // first, so links and lists are collected
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "[Content_Types].xml", contentTypes());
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
                    <w:settings xmlns:w="%s"><w:defaultTabStop w:val="720"/><w:compat><w:compatSetting w:name="compatibilityMode" w:uri="http://schemas.microsoft.com/office/word" w:val="15"/></w:compat></w:settings>
                    """.formatted(W));
            put(zip, "docProps/core.xml", core(doc));
            put(zip, "docProps/app.xml", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>EDX Quill</Application></Properties>
                    """);
        }
    }

    private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String contentTypes() {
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
                """;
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
        List<Block> blocks = doc.body();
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
                case Block.PageBreak pb -> sb.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n");
            }
            previous = b;
        }
        Doc.PageSize size = doc.meta().pageSize();
        int m = doc.meta().marginTwips();
        sb.append("<w:sectPr><w:pgSz w:w=\"").append(size.widthTwips).append("\" w:h=\"").append(size.heightTwips)
                .append("\"/><w:pgMar w:top=\"").append(m).append("\" w:right=\"").append(m).append("\" w:bottom=\"").append(m)
                .append("\" w:left=\"").append(m).append("\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr>\n")
                .append("</w:body></w:document>\n");
        return sb.toString();
    }

    private void para(StringBuilder sb, Block.Para p, int list) {
        sb.append("<w:p><w:pPr>");
        if (p.style() != Style.NORMAL) sb.append("<w:pStyle w:val=\"").append(p.style().id).append("\"/>");
        if (p.style().isList()) {
            int numId = p.style() == Style.BULLET ? 1 : 2 + list;
            sb.append("<w:numPr><w:ilvl w:val=\"").append(p.level()).append("\"/><w:numId w:val=\"").append(numId).append("\"/></w:numPr>");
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
        sb.append("</w:pPr>");
        for (Run r : p.runs()) {
            if (r.link() != null) {
                String id = links.computeIfAbsent(r.link(), k -> "rIdLink" + (links.size() + 1));
                sb.append("<w:hyperlink r:id=\"").append(id).append("\">");
                run(sb, r, true);
                sb.append("</w:hyperlink>");
            } else {
                run(sb, r, false);
            }
        }
        sb.append("</w:p>\n");
    }

    private static void run(StringBuilder sb, Run r, boolean link) {
        sb.append("<w:r>");
        if (link || !r.marks().isEmpty() || r.font() != null || r.size() > 0) {
            sb.append("<w:rPr>");
            if (link) sb.append("<w:rStyle w:val=\"Hyperlink\"/>");
            if (r.has(Mark.CODE)) sb.append("<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\" w:cs=\"Consolas\"/>");
            else if (r.font() != null) {
                String f = attr(r.font());
                sb.append("<w:rFonts w:ascii=\"").append(f).append("\" w:hAnsi=\"").append(f).append("\" w:eastAsia=\"").append(f).append("\" w:cs=\"").append(f).append("\"/>");
            }
            if (r.has(Mark.BOLD)) sb.append("<w:b/>");
            if (r.has(Mark.ITALIC)) sb.append("<w:i/>");
            if (r.has(Mark.STRIKE)) sb.append("<w:strike/>");
            if (r.size() > 0) {   // schema order: sz comes before u
                int half = Math.round(r.size() * 2f);
                sb.append("<w:sz w:val=\"").append(half).append("\"/><w:szCs w:val=\"").append(half).append("\"/>");
            }
            if (r.has(Mark.UNDERLINE)) sb.append("<w:u w:val=\"single\"/>");
            sb.append("</w:rPr>");
        }
        String[] parts = r.text().split("\t", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append("<w:tab/>");
            if (!parts[i].isEmpty()) sb.append("<w:t xml:space=\"preserve\">").append(text(parts[i])).append("</w:t>");
        }
        sb.append("</w:r>");
    }

    private void table(StringBuilder sb, Block.Table t) {
        int cols = Math.max(1, t.columns());
        int width = 9000 / cols;
        sb.append("<w:tbl><w:tblPr><w:tblStyle w:val=\"TableGrid\"/><w:tblW w:w=\"0\" w:type=\"auto\"/></w:tblPr><w:tblGrid>");
        for (int i = 0; i < cols; i++) sb.append("<w:gridCol w:w=\"").append(width).append("\"/>");
        sb.append("</w:tblGrid>\n");
        for (List<List<Block.Para>> row : t.rows()) {
            sb.append("<w:tr>");
            for (int c = 0; c < cols; c++) {
                List<Block.Para> cell = c < row.size() ? row.get(c) : List.of();
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(width).append("\" w:type=\"dxa\"/></w:tcPr>");
                if (cell.isEmpty()) sb.append("<w:p/>");   // every cell needs a paragraph
                for (Block.Para p : cell) para(sb, p.style().isList() ? p.withStyle(Style.NORMAL) : p, 0);
                sb.append("</w:tc>");
            }
            sb.append("</w:tr>\n");
        }
        sb.append("</w:tbl>\n");
    }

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
        sb.append("</w:abstractNum>\n<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>\n");
        int lists = Math.max(1, numberedLists.size());
        for (int i = 0; i < lists; i++) {
            sb.append("<w:num w:numId=\"").append(2 + i).append("\"><w:abstractNumId w:val=\"1\"/>")
                    .append("<w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"1\"/></w:lvlOverride></w:num>\n");
        }
        return sb.append("</w:numbering>\n").toString();
    }

    // --------------------------------------------------------------------------------------- escaping

    /** Escapes text for XML, dropping characters XML 1.0 can't hold (Word refuses files containing them). */
    static String text(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                default -> {
                    if (c >= 0x20 || c == '\t' || c == '\n' || c == '\r') sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    static String attr(String s) {
        return text(s).replace("\"", "&quot;");
    }
}
