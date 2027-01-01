package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a {@link Doc} as an OpenDocument text (.odt), the format LibreOffice and OpenOffice use as their own. */
public final class OdtWriter {

    private static final String NS = " xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
            + " xmlns:style=\"urn:oasis:names:tc:opendocument:xmlns:style:1.0\" xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\""
            + " xmlns:table=\"urn:oasis:names:tc:opendocument:xmlns:table:1.0\" xmlns:draw=\"urn:oasis:names:tc:opendocument:xmlns:drawing:1.0\""
            + " xmlns:fo=\"urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0\" xmlns:xlink=\"http://www.w3.org/1999/xlink\""
            + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:meta=\"urn:oasis:names:tc:opendocument:xmlns:meta:1.0\""
            + " xmlns:svg=\"urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0\" office:version=\"1.3\"";
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n";

    /** Automatic styles by what they say, so equal ones are shared. */
    private final Map<String, String> textStyles = new LinkedHashMap<>();
    private final Map<String, String> paraStyles = new LinkedHashMap<>();
    private final Map<String, String> cellStyles = new LinkedHashMap<>();
    private final Map<String, String> columnStyles = new LinkedHashMap<>();
    private final List<io.github.edxx11.quill.model.Formula> formulas = new ArrayList<>();
    private final Map<String, Picture> media = new LinkedHashMap<>();
    private final Doc doc;
    private int tables;
    private int notes;
    private int comments;
    private int frames;
    private int headings;
    private boolean inCell;
    private final Map<String, String> sectionStyles = new LinkedHashMap<>();
    private int sections;
    private boolean columns;

    private OdtWriter(Doc doc) {
        this.doc = doc;
    }

    public static void write(Doc doc, OutputStream out) throws IOException {
        new OdtWriter(doc).writePackage(out);
    }

    private void writePackage(OutputStream out) throws IOException {
        StringBuilder body = new StringBuilder();
        blocks(body, joined(Block.Columns.fitted(doc.body(), contentPoints())));
        if (columns) body.append("</text:section>\n");
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            // the type comes first and uncompressed, so a file's kind shows in its first bytes
            byte[] type = "application/vnd.oasis.opendocument.text".getBytes(StandardCharsets.US_ASCII);
            ZipEntry first = new ZipEntry("mimetype");
            CRC32 crc = new CRC32();
            crc.update(type);
            first.setMethod(ZipEntry.STORED);
            first.setSize(type.length);
            first.setCrc(crc.getValue());
            zip.putNextEntry(first);
            zip.write(type);
            zip.closeEntry();
            put(zip, "content.xml", content(body));
            put(zip, "styles.xml", styles());
            put(zip, "meta.xml", XML + "<office:document-meta" + NS + "><office:meta><meta:generator>EDX Quill</meta:generator><dc:title>" + t(doc.meta().title())
                    + "</dc:title><meta:initial-creator>" + t(doc.meta().author()) + "</meta:initial-creator><dc:creator>" + t(doc.meta().author()) + "</dc:creator><dc:date>"
                    + LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS) + "</dc:date></office:meta></office:document-meta>\n");
            StringBuilder manifest = new StringBuilder(XML + "<manifest:manifest xmlns:manifest=\"urn:oasis:names:tc:opendocument:xmlns:manifest:1.0\" manifest:version=\"1.3\">\n");
            manifest.append(file("/", "application/vnd.oasis.opendocument.text"));
            for (String n : List.of("content.xml", "styles.xml", "meta.xml")) manifest.append(file(n, "text/xml"));
            for (var e : media.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().data());
                zip.closeEntry();
                manifest.append(file(e.getKey(), e.getValue().type()));
            }
            for (int i = 0; i < formulas.size(); i++) {
                String o = "Object " + (i + 1) + "/";
                put(zip, o + "content.xml", XML + formulas.get(i).toMathMl());
                manifest.append(file(o + "content.xml", "text/xml")).append(file(o, "application/vnd.oasis.opendocument.formula"));
                // a picture of it, for programs that don't do equations
                String picture = "ObjectReplacements/Object " + (i + 1);
                zip.putNextEntry(new ZipEntry(picture));
                zip.write(picture(formulas.get(i)));
                zip.closeEntry();
                manifest.append(file(picture, "image/png"));
            }
            put(zip, "META-INF/manifest.xml", manifest + "</manifest:manifest>\n");
        }
    }

    private static String file(String path, String type) {
        return "<manifest:file-entry manifest:full-path=\"" + a(path) + "\" manifest:media-type=\"" + a(type) + "\"/>\n";
    }

    private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String t(String s) {
        return DocxWriter.text(s);
    }

    private static String a(String s) {
        return DocxWriter.attr(s);
    }

    private static String pt(float f) {
        return (f == Math.rint(f) ? String.valueOf((int) f) : String.format(Locale.ROOT, "%.2f", f)) + "pt";
    }

    private static String tw(int twips) {
        return pt(twips / 20f);
    }

    private static String name(Map<String, String> styles, String prefix, String props) {
        return styles.computeIfAbsent(props, k -> prefix + (styles.size() + 1));
    }

    // ------------------------------------------------------------------------------------------- body

    // OpenDocument keeps what was taken out apart from the text, with a mark where it was. When the end of a paragraph was
    // taken out, the text has the two paragraphs as one already: so they're joined here, around a stand-in for the gap.

    private final StringBuilder regions = new StringBuilder();
    private int changes;
    /** What each stand-in stands for: the words taken out, line by line. */
    private final Map<Run, List<List<Run>>> gaps = new java.util.IdentityHashMap<>();
    /** The paragraphs that the lines after the first belong to, which say what those look like. */
    private final Map<Run, List<Block.Para>> owners = new java.util.IdentityHashMap<>();
    /** The insertion that's open where the writing has got to, which can run on over paragraphs. */
    private Change adding;

    private String tracked() {
        return regions.isEmpty() && !doc.meta().tracking() ? "" : "<text:tracked-changes text:track-changes=\"" + doc.meta().tracking() + "\">" + regions + "</text:tracked-changes>\n";
    }

    private List<Block> joined(List<? extends Block> in) {
        List<Block> out = new ArrayList<>();
        for (Block b : in) {
            if (b instanceof Block.Para p && !out.isEmpty() && out.getLast() instanceof Block.Para before && before.end() != null && !before.end().added()) {
                out.removeLast();
                List<Run> runs = new ArrayList<>(before.runs());
                List<Run> next = new ArrayList<>(p.runs());
                List<List<Run>> lines = new ArrayList<>();
                List<Block.Para> whose = new ArrayList<>();
                List<Run> line = new ArrayList<>();
                while (!runs.isEmpty() && gone(runs.getLast())) line.addFirst(runs.removeLast());
                for (Run r : line) {
                    if (!gaps.containsKey(r)) {
                        if (lines.isEmpty()) lines.add(new ArrayList<>());
                        lines.getLast().add(r);
                        continue;
                    }
                    List<List<Run>> g = gaps.get(r);   // three paragraphs or more run together
                    if (lines.isEmpty()) lines.add(new ArrayList<>());
                    lines.getLast().addAll(g.getFirst());
                    for (List<Run> l : g.subList(1, g.size())) lines.add(new ArrayList<>(l));
                    whose.addAll(owners.get(r));
                }
                if (lines.isEmpty()) lines.add(new ArrayList<>());
                lines.add(new ArrayList<>());
                whose.add(p);
                while (!next.isEmpty() && gone(next.getFirst())) lines.getLast().add(next.removeFirst());
                Run gap = Run.of(Break.LINE).withChange(before.end());
                gaps.put(gap, lines);
                owners.put(gap, whose);
                runs.add(gap);
                runs.addAll(next);
                out.add(before.with(runs, p.end()));
            } else {
                out.add(b);
            }
        }
        // a change to the last paragraph's end, or to one before a table, has nothing after it to close at
        for (int i = 0; i < out.size(); i++) {
            if (out.get(i) instanceof Block.Para p && p.end() != null && !(i + 1 < out.size() && out.get(i + 1) instanceof Block.Para)) out.set(i, p.with(p.runs(), null));
        }
        return out;
    }

    private static boolean gone(Run r) {
        return r.change() != null && !r.change().added();
    }

    private String region(Change c, String content) {
        String id = "ct" + ++changes;
        String kind = c.added() ? "text:insertion" : "text:deletion";
        String when = c.when().isEmpty() ? "1970-01-01T00:00:00" : c.when().replaceFirst("(T\\d\\d:\\d\\d:\\d\\d).*$", "$1").replaceFirst("(T\\d\\d:\\d\\d)Z$", "$1:00");
        regions.append("<text:changed-region xml:id=\"").append(id).append("\" text:id=\"").append(id).append("\"><").append(kind).append("><office:change-info><dc:creator>")
                .append(t(c.by())).append("</dc:creator><dc:date>").append(t(when)).append("</dc:date></office:change-info>").append(content).append("</").append(kind).append("></text:changed-region>");
        return id;
    }

    /** Opens or closes an insertion, so that {@code c} is what's being written. */
    private void turn(StringBuilder b, Change c) {
        if (c != null && !c.added()) c = null;
        if (Objects.equals(c, adding)) return;
        if (adding != null) b.append("<text:change-end text:change-id=\"ct").append(openId).append("\"/>");
        adding = c;
        if (c != null) {
            region(c, "");
            openId = changes;
            b.append("<text:change-start text:change-id=\"ct").append(openId).append("\"/>");
        }
    }

    private int openId;

    private void takenOut(StringBuilder b, Change c, List<List<Run>> lines, List<Block.Para> whose) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            Block.Para p = i == 0 ? null : whose.get(i - 1);
            int level = p == null ? 0 : p.style().outlineLevel();
            boolean item = p != null && p.style().isList();
            if (item) text.append("<text:list text:style-name=\"").append(listStyle(p)).append("\"><text:list-item>").append("<text:list><text:list-item>".repeat(p.level()));
            text.append(level > 0 ? "<text:h text:outline-level=\"" + level + "\" text:style-name=\"" : "<text:p text:style-name=\"").append(p == null ? "Standard" : paraStyle(p)).append("\">");
            int around = openRemark;   // a comment that's open in the text stays open there
            Comment open = null;
            for (Run r : lines.get(i)) {
                open = remark(text, open, r.comment());
                run(text, r);
            }
            remark(text, open, null);
            openRemark = around;
            text.append(level > 0 ? "</text:h>" : "</text:p>");
            if (item) text.append("</text:list-item></text:list>".repeat(p.level() + 1));
        }
        b.append("<text:change text:change-id=\"").append(region(c, text.toString())).append("\"/>");
    }

    private void blocks(StringBuilder b, List<Block> body) {
        for (int i = 0; i < body.size(); ) {
            Block blk = body.get(i);
            if (blk instanceof Block.Para p && p.style().isList()) {
                i = list(b, body, i, p.level(), true);
                continue;
            }
            switch (blk) {
                case Block.Para p -> para(b, p);
                case Block.Table table -> table(b, table);
                case Block.ColumnBreak cb -> b.append("<text:p text:style-name=\"Quill_20_Column\"/>\n");
                case Block.Columns c -> {
                    if (columns) b.append("</text:section>\n");
                    columns = c.count() > 1;
                    if (columns) b.append("<text:section text:style-name=\"").append(name(sectionStyles, "Se", c.count() + "|" + pt(c.gap()) + "|" + c.line())).append("\" text:name=\"Columns").append(++sections).append("\">\n");
                }
                case Block.PageBreak pb -> b.append("<text:p text:style-name=\"Quill_20_Break\"/>\n");
                case Block.Rule r -> b.append("<text:p text:style-name=\"Horizontal_20_Line\"/>\n");
                case Block.Contents c -> contents(b);
            }
            i++;
        }
    }

    /** Neighbouring list paragraphs from {@code i} as one list; deeper ones nest inside the item before them. */
    private int list(StringBuilder b, List<Block> body, int i, int level, boolean outer) {
        Style kind = ((Block.Para) body.get(i)).style();
        String style = listStyle((Block.Para) body.get(i));
        // a list that starts deeper than the first level still has to go through the levels above it
        int extra = outer ? level : 0;
        b.append("<text:list text:style-name=\"").append(style).append("\">").append("<text:list-item><text:list>".repeat(extra));
        boolean open = false;
        while (i < body.size() && body.get(i) instanceof Block.Para p && p.style().isList() && p.level() >= level) {
            if (p.level() > level) {
                if (!open) b.append("<text:list-item>");
                open = true;
                b.append("<text:list>".repeat(p.level() - level - 1).replace("<text:list>", "<text:list><text:list-item>"));
                int skipped = p.level() - level - 1;
                i = list(b, body, i, p.level(), false);
                b.append("</text:list-item></text:list>".repeat(skipped));
                continue;
            }
            if (p.style() != kind || kind == Style.CHECKLIST && (p.format().checked() != style.equals("Quill_20_Checked"))) break;
            if (open) b.append("</text:list-item>");
            b.append("<text:list-item>");
            para(b, p);
            open = true;
            i++;
        }
        if (open) b.append("</text:list-item>");
        b.append("</text:list></text:list-item>".repeat(extra)).append("</text:list>\n");
        return i;
    }

    private static String listStyle(Block.Para p) {
        return switch (p.style()) {
            case NUMBERED -> "Quill_20_Numbers";
            case CHECKLIST -> p.format().checked() ? "Quill_20_Checked" : "Quill_20_Unchecked";
            default -> "Quill_20_Bullets";
        };
    }

    private String parent(Style s) {
        return switch (s) {
            case TITLE -> "Title";
            case HEADING1 -> "Heading_20_1";
            case HEADING2 -> "Heading_20_2";
            case HEADING3 -> "Heading_20_3";
            case QUOTE -> "Quotations";
            case CODE -> "Preformatted_20_Text";
            case BULLET, NUMBERED, CHECKLIST -> "List";
            default -> inCell ? "Table_20_Contents" : "Standard";
        };
    }

    /** Ends the comment that's open and starts {@code next}, if they aren't the same one. */
    private Comment remark(StringBuilder b, Comment open, Comment next) {
        if (Objects.equals(open, next)) return open;
        if (open != null) b.append("<office:annotation-end office:name=\"c").append(openRemark).append("\"/>");
        if (next != null) {
            openRemark = ++comments;
            b.append("<office:annotation office:name=\"c").append(openRemark).append("\"><dc:creator>").append(t(next.author())).append("</dc:creator><dc:date>")
                    .append(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)).append("</dc:date>");
            for (String line : next.text().split("\n", -1)) b.append("<text:p>").append(t(line)).append("</text:p>");
            b.append("</office:annotation>");
        }
        return next;
    }

    private int openRemark;

    private String paraStyle(Block.Para p) {
        ParaFormat f = p.format();
        StringBuilder props = new StringBuilder();
        if (p.align() != Align.LEFT) props.append(" fo:text-align=\"").append(switch (p.align()) {
            case CENTER -> "center";
            case RIGHT -> "end";
            default -> "justify";
        }).append('"');
        if (f.line() > 0) props.append(" fo:line-height=\"").append(Math.round(f.line() * 100)).append("%\"");
        if (f.before() >= 0) props.append(" fo:margin-top=\"").append(pt(f.before())).append('"');
        if (f.after() >= 0) props.append(" fo:margin-bottom=\"").append(pt(f.after())).append('"');
        if (!p.style().isList() && f.indent() != 0) props.append(" fo:margin-left=\"").append(pt(f.indent() + (p.style() == Style.QUOTE ? DocxWriter.QUOTE_INDENT : 0))).append('"');
        if (!p.style().isList() && f.firstLine() != 0) props.append(" fo:text-indent=\"").append(pt(f.firstLine())).append('"');
        return props.isEmpty() ? parent(p.style()) : name(paraStyles, "P", parent(p.style()) + "|" + props);
    }

    private void para(StringBuilder b, Block.Para p) {
        String style = paraStyle(p);
        int level = p.style().outlineLevel();
        boolean head = level > 0;
        b.append(head ? "<text:h text:outline-level=\"" + level + "\" text:style-name=\"" : "<text:p text:style-name=\"").append(style).append("\">");
        if (head && !p.text().isBlank()) b.append("<text:bookmark text:name=\"_Toc").append(++headings).append("\"/>");
        Comment open = null;
        for (Run r : p.runs()) {
            if (!gone(r)) open = remark(b, open, r.comment());
            turn(b, r.change());
            if (!gone(r)) run(b, r);
            else takenOut(b, r.change(), gaps.getOrDefault(r, List.of(List.of(r))), owners.get(r));
        }
        if (adding != null && !adding.equals(p.end())) turn(b, null);
        if (p.end() != null && p.end().added()) turn(b, p.end());   // closed where the next paragraph starts
        remark(b, open, null);
        b.append(head ? "</text:h>\n" : "</text:p>\n");
    }

    private void run(StringBuilder b, Run r) {
        StringBuilder props = new StringBuilder();
        if (r.has(Mark.CODE)) props.append(" fo:font-family=\"Consolas\"");
        else if (r.font() != null) props.append(" fo:font-family=\"").append(a(r.font())).append('"');
        if (r.size() > 0) props.append(" fo:font-size=\"").append(pt(r.size())).append('"');
        if (r.has(Mark.BOLD)) props.append(" fo:font-weight=\"bold\"");
        if (r.has(Mark.ITALIC)) props.append(" fo:font-style=\"italic\"");
        if (r.has(Mark.UNDERLINE)) props.append(" style:text-underline-style=\"solid\" style:text-underline-width=\"auto\" style:text-underline-color=\"font-color\"");
        if (r.has(Mark.STRIKE)) props.append(" style:text-line-through-style=\"solid\"");
        if (r.has(Mark.SUPERSCRIPT)) props.append(" style:text-position=\"super 58%\"");
        if (r.has(Mark.SUBSCRIPT)) props.append(" style:text-position=\"sub 58%\"");
        if (r.color() != null) props.append(" fo:color=\"#").append(r.color().toLowerCase(Locale.ROOT)).append('"');
        if (r.highlight() != null) props.append(" fo:background-color=\"#").append(r.highlight().toLowerCase(Locale.ROOT)).append('"');
        if (r.link() != null) b.append("<text:a xlink:type=\"simple\" xlink:href=\"").append(a(r.link())).append("\">");
        if (!props.isEmpty()) b.append("<text:span text:style-name=\"").append(name(textStyles, "T", props.toString())).append("\">");
        switch (r.inline()) {
            case null -> text(b, r.text());
            case Break l -> b.append("<text:line-break/>");
            case Picture p -> picture(b, p);
            case io.github.edxx11.quill.model.Formula f -> {
                // a little document of its own inside this one
                formulas.add(f);
                var size = new io.github.edxx11.quill.math.Setting(f.tree(), 11f, f.display(), false);
                b.append("<draw:frame draw:name=\"Equation ").append(formulas.size()).append("\" text:anchor-type=\"as-char\" draw:style-name=\"QuillEquation\" svg:width=\"").append(pt((float) Math.max(4, size.width() + 1))).append("\" svg:height=\"").append(pt((float) Math.max(4, size.ascent() + size.descent() + 1)))
                        .append("\" svg:y=\"").append(pt((float) -size.ascent())).append("\"><draw:object xlink:href=\"./Object ").append(formulas.size())
                        .append("\" xlink:type=\"simple\" xlink:show=\"embed\" xlink:actuate=\"onLoad\"/><draw:image xlink:href=\"./ObjectReplacements/Object ").append(formulas.size())
                        .append("\" xlink:type=\"simple\" xlink:show=\"embed\" xlink:actuate=\"onLoad\"/><svg:desc>").append(t(f.plain())).append("</svg:desc></draw:frame>");
            }
            case Note n -> b.append("<text:note text:id=\"ftn").append(++notes).append("\" text:note-class=\"footnote\"><text:note-citation>").append(notes)
                    .append("</text:note-citation><text:note-body><text:p text:style-name=\"Footnote\"><text:s/>").append(t(n.text())).append("</text:p></text:note-body></text:note>");
        }
        if (!props.isEmpty()) b.append("</text:span>");
        if (r.link() != null) b.append("</text:a>");
    }

    /** Text with tabs and runs of spaces spelled out: XML readers may squash them. */
    private static void text(StringBuilder b, String s) {
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean edge = i == 0 || i == s.length() - 1 || s.charAt(i - 1) == ' ' || s.charAt(i - 1) == '\t';
            if (c == '\t' || c == ' ' && edge) {
                b.append(t(plain.toString()));
                plain.setLength(0);
                b.append(c == '\t' ? "<text:tab/>" : "<text:s/>");
            } else plain.append(c);
        }
        b.append(t(plain.toString()));
    }

    private static byte[] picture(io.github.edxx11.quill.model.Formula f) throws IOException {
        var s = new io.github.edxx11.quill.math.Setting(f.tree(), 44f, f.display(), false);   // four times its size
        int w = (int) Math.max(8, Math.min(8000, Math.ceil(s.width()) + 4));
        int h = (int) Math.max(8, Math.min(8000, Math.ceil(s.ascent() + s.descent()) + 4));
        var img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(java.awt.Color.BLACK);
        s.draw(g, 2, s.ascent() + 2);
        g.dispose();
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private void picture(StringBuilder b, Picture p) {
        String name = null;
        for (var e : media.entrySet()) if (java.util.Arrays.equals(e.getValue().data(), p.data())) name = e.getKey();
        if (name == null) {
            name = "Pictures/image" + (media.size() + 1) + "." + p.extension();
            media.put(name, p);
        }
        b.append("<draw:frame draw:name=\"Picture ").append(++frames).append("\" text:anchor-type=\"as-char\" svg:width=\"").append(pt(p.width())).append("\" svg:height=\"").append(pt(p.height()))
                .append("\"><draw:image xlink:href=\"").append(name).append("\" xlink:type=\"simple\" xlink:show=\"embed\" xlink:actuate=\"onLoad\"/>");
        if (!p.alt().isEmpty()) b.append("<svg:desc>").append(t(p.alt())).append("</svg:desc>");
        b.append("</draw:frame>");
    }

    private void table(StringBuilder b, Block.Table t) {
        int cols = Math.max(1, t.columns());
        b.append("<table:table table:name=\"Table").append(++tables).append("\" table:style-name=\"QuillTable\">\n");
        for (int c = 0; c < cols; c++) {
            String w = " style:column-width=\"" + pt(contentPoints() * t.share(c)) + "\"";
            b.append("<table:table-column table:style-name=\"").append(name(columnStyles, "Co", w)).append("\"/>");
        }
        for (int r = 0; r < t.rows().size(); r++) {
            boolean head = r == 0 && t.header();
            b.append(head ? "<table:table-header-rows>" : "").append("<table:table-row>");
            for (int c = 0; c < cols; c++) {
                Block.Table.Merge m = t.merge(r, c);
                if (m != null && !m.starts(r, c)) {
                    b.append("<table:covered-table-cell/>");
                    continue;
                }
                String fill = t.fill(r, c);
                if (fill == null && head) fill = DocxWriter.HEADER_FILL;
                String props = fill == null ? "" : " fo:background-color=\"#" + fill.toLowerCase(Locale.ROOT) + "\"";
                b.append("<table:table-cell table:style-name=\"").append(name(cellStyles, "Ce", props)).append("\"");
                if (m != null && m.cols() > 1) b.append(" table:number-columns-spanned=\"").append(m.cols()).append('"');
                if (m != null && m.rows() > 1) b.append(" table:number-rows-spanned=\"").append(m.rows()).append('"');
                b.append(" office:value-type=\"string\">");
                List<Block.Para> cell = c < t.rows().get(r).size() ? t.rows().get(r).get(c) : List.of(Block.Para.of(""));
                inCell = true;
                blocks(b, joined(cell));
                inCell = false;
                b.append("</table:table-cell>");
            }
            b.append("</table:table-row>").append(head ? "</table:table-header-rows>" : "").append('\n');
        }
        b.append("</table:table>\n");
    }

    private float contentPoints() {
        return Math.max(36f, (doc.meta().widthTwips() - doc.meta().marginTwips() - doc.meta().right()) / 20f);
    }

    private void contents(StringBuilder b) {
        b.append("<text:table-of-content text:name=\"Contents\" text:protected=\"true\"><text:table-of-content-source text:outline-level=\"3\"><text:index-title-template>Contents</text:index-title-template>");
        for (int l = 1; l <= 3; l++) {
            b.append("<text:table-of-content-entry-template text:outline-level=\"").append(l).append("\" text:style-name=\"Contents_20_").append(l)
                    .append("\"><text:index-entry-text/><text:index-entry-tab-stop style:type=\"right\" style:leader-char=\".\"/><text:index-entry-page-number/></text:table-of-content-entry-template>");
        }
        b.append("</text:table-of-content-source><text:index-body><text:index-title text:name=\"Contents_Head\"><text:p text:style-name=\"Contents_20_Heading\">Contents</text:p></text:index-title>\n");
        List<Integer> pages = io.github.edxx11.quill.ui.PageLayout.headingPages(doc);
        int i = 0;
        for (Block.Para h : doc.headings()) {
            b.append("<text:p text:style-name=\"Contents_20_").append(h.style().outlineLevel()).append("\"><text:a xlink:type=\"simple\" text:style-name=\"Index_20_Link\" text:visited-style-name=\"Index_20_Link\" xlink:href=\"#_Toc").append(i + 1).append("\">").append(t(h.text()))
                    .append("<text:tab/>").append(i < pages.size() ? pages.get(i) : 1).append("</text:a></text:p>\n");
            i++;
        }
        b.append("</text:index-body></text:table-of-content>\n");
    }

    // ----------------------------------------------------------------------------------------- styles

    private String content(StringBuilder body) {
        StringBuilder b = new StringBuilder(XML).append("<office:document-content").append(NS).append("><office:automatic-styles>\n");
        paraStyles.forEach((k, n) -> {
            int bar = k.indexOf('|');
            b.append("<style:style style:name=\"").append(n).append("\" style:family=\"paragraph\" style:parent-style-name=\"").append(k, 0, bar)
                    .append("\"><style:paragraph-properties").append(k.substring(bar + 1)).append("/></style:style>\n");
        });
        sectionStyles.forEach((k, n) -> {
            String[] c = k.split("\\|");
            b.append("<style:style style:name=\"").append(n).append("\" style:family=\"section\"><style:section-properties text:dont-balance-text-columns=\"false\"><style:columns fo:column-count=\"").append(c[0]).append("\" fo:column-gap=\"").append(c[1]).append("\">");
            if (c[2].equals("true")) b.append("<style:column-sep style:width=\"0.5pt\" style:color=\"#c9b8be\" style:height=\"100%\" style:style=\"solid\"/>");
            // each column's share of the width, which LibreOffice wants spelled out
            for (int i = 0; i < Integer.parseInt(c[0]); i++) {
                float half = Float.parseFloat(c[1].replace("pt", "")) / 2;
                b.append("<style:column style:rel-width=\"1000*\" fo:start-indent=\"").append(pt(i == 0 ? 0 : half)).append("\" fo:end-indent=\"").append(pt(i == Integer.parseInt(c[0]) - 1 ? 0 : half)).append("\"/>");
            }
            b.append("</style:columns></style:section-properties></style:style>\n");
        });
        textStyles.forEach((k, n) -> b.append("<style:style style:name=\"").append(n).append("\" style:family=\"text\"><style:text-properties").append(k).append("/></style:style>\n"));
        columnStyles.forEach((k, n) -> b.append("<style:style style:name=\"").append(n).append("\" style:family=\"table-column\"><style:table-column-properties").append(k).append("/></style:style>\n"));
        cellStyles.forEach((k, n) -> b.append("<style:style style:name=\"").append(n).append("\" style:family=\"table-cell\"><style:table-cell-properties fo:padding=\"3pt\" fo:border=\"0.5pt solid #8c7480\"")
                .append(k).append("/></style:style>\n"));
        if (!formulas.isEmpty()) b.append("<style:style style:name=\"QuillEquation\" style:family=\"graphic\"><style:graphic-properties style:vertical-pos=\"from-top\" style:vertical-rel=\"baseline\" draw:ole-draw-aspect=\"1\"/></style:style>\n");
        b.append("<style:style style:name=\"QuillTable\" style:family=\"table\"><style:table-properties style:rel-width=\"100%\" style:width=\"").append(pt(contentPoints())).append("\" table:align=\"left\"/></style:style>\n");
        return b.append("</office:automatic-styles><office:body><office:text>\n").append(tracked()).append(body).append("</office:text></office:body></office:document-content>\n").toString();
    }

    private static String style(String name, String parent, String next, String para, String text) {
        return "<style:style style:name=\"" + name + "\" style:display-name=\"" + name.replace("_20_", " ") + "\" style:family=\"paragraph\""
                + (parent.isEmpty() ? "" : " style:parent-style-name=\"" + parent + "\"") + (next.isEmpty() ? "" : " style:next-style-name=\"" + next + "\"")
                + (name.startsWith("Heading_20_") ? " style:default-outline-level=\"" + name.charAt(name.length() - 1) + "\"" : "")
                + "><style:paragraph-properties " + para + "/>" + (text.isEmpty() ? "" : "<style:text-properties " + text + "/>") + "</style:style>\n";
    }

    private String styles() {
        Doc.Meta m = doc.meta();
        StringBuilder b = new StringBuilder(XML).append("<office:document-styles").append(NS).append("><office:styles>\n");
        String serif = "fo:font-family=\"Cambria\" fo:font-weight=\"bold\" ";
        b.append(style("Standard", "", "", "fo:margin-top=\"0pt\" fo:margin-bottom=\"8pt\" fo:line-height=\"115%\"", "fo:font-family=\"Calibri\" fo:font-size=\"11pt\" fo:language=\"en\" fo:country=\"GB\""))
                .append(style("Title", "Standard", "Standard", "fo:margin-bottom=\"12pt\"", serif + "fo:font-size=\"26pt\""))
                .append(style("Heading_20_1", "Standard", "Standard", "fo:margin-top=\"18pt\" fo:margin-bottom=\"6pt\" fo:keep-with-next=\"always\"", serif + "fo:color=\"#c46b78\" fo:font-size=\"18pt\""))
                .append(style("Heading_20_2", "Standard", "Standard", "fo:margin-top=\"12pt\" fo:margin-bottom=\"4pt\" fo:keep-with-next=\"always\"", serif + "fo:color=\"#c46b78\" fo:font-size=\"15pt\""))
                .append(style("Heading_20_3", "Standard", "Standard", "fo:margin-top=\"10pt\" fo:margin-bottom=\"3pt\" fo:keep-with-next=\"always\"", "fo:font-weight=\"bold\" fo:font-size=\"13pt\""))
                .append(style("Quotations", "Standard", "Standard", "fo:margin-left=\"28.35pt\" fo:border-left=\"2.25pt solid #e7a3ad\" fo:padding-left=\"8pt\"", "fo:font-style=\"italic\""))
                .append(style("Preformatted_20_Text", "Standard", "", "fo:margin-bottom=\"0pt\" fo:background-color=\"#f3edef\"", "fo:font-family=\"Consolas\" fo:font-size=\"10pt\""))
                .append(style("List", "Standard", "", "fo:margin-bottom=\"2pt\"", ""))
                .append(style("Quill_20_Column", "Standard", "", "fo:break-after=\"column\" fo:margin-bottom=\"0pt\"", ""))
                .append(style("Quill_20_Break", "Standard", "", "fo:break-after=\"page\" fo:margin-bottom=\"0pt\"", ""))
                .append(style("Horizontal_20_Line", "Standard", "Standard", "fo:border-bottom=\"0.75pt solid #8c7480\" fo:margin-bottom=\"8pt\"", "fo:font-size=\"6pt\""))
                .append(style("Footnote", "Standard", "", "fo:margin-bottom=\"0pt\"", "fo:font-size=\"9pt\""))
                .append(style("Contents_20_Heading", "Standard", "", "fo:margin-bottom=\"6pt\"", serif + "fo:color=\"#c46b78\" fo:font-size=\"13pt\""));
        for (String n : new String[]{"Header", "Footer", "Contents_20_1", "Contents_20_2", "Contents_20_3"}) {
            boolean toc = n.startsWith("C");
            float in = toc ? 14f * (n.charAt(n.length() - 1) - '1') : 0;
            b.append("<style:style style:name=\"").append(n).append("\" style:display-name=\"").append(n.replace("_20_", " ")).append("\" style:family=\"paragraph\" style:parent-style-name=\"Standard\"><style:paragraph-properties fo:margin-bottom=\"")
                    .append(toc ? "3pt" : "0pt").append("\" fo:margin-left=\"").append(pt(in)).append("\"><style:tab-stops>")
                    .append(toc ? "" : "<style:tab-stop style:position=\"" + pt(contentPoints() / 2) + "\" style:type=\"center\"/>")
                    .append("<style:tab-stop style:position=\"").append(pt(contentPoints() - in)).append("\" style:type=\"right\"").append(toc ? " style:leader-style=\"dotted\" style:leader-text=\".\"" : "")
                    .append("/></style:tab-stops></style:paragraph-properties>").append(toc ? "" : "<style:text-properties fo:font-size=\"9pt\"/>").append("</style:style>\n");
        }
        b.append(style("Table_20_Contents", "Standard", "", "fo:margin-bottom=\"0pt\"", ""));
        b.append("<style:style style:name=\"Index_20_Link\" style:display-name=\"Index Link\" style:family=\"text\"/>\n");
        listStyle(b, "Quill_20_Bullets", "•", "◦", "▪");
        listStyle(b, "Quill_20_Unchecked", "\u2610", "\u2610", "\u2610");
        listStyle(b, "Quill_20_Checked", "\u2612", "\u2612", "\u2612");
        b.append("<text:list-style style:name=\"Quill_20_Numbers\" style:display-name=\"Quill Numbers\">");
        String[] formats = {"1", "a", "i"};
        for (int l = 0; l < 9; l++) b.append("<text:list-level-style-number text:level=\"").append(l + 1).append("\" style:num-suffix=\".\" style:num-format=\"").append(formats[l % 3]).append("\">").append(indent(l)).append("</text:list-level-style-number>");
        b.append("</text:list-style>\n</office:styles>\n<office:automatic-styles><style:page-layout style:name=\"Page\"><style:page-layout-properties fo:page-width=\"").append(tw(m.widthTwips())).append("\" fo:page-height=\"").append(tw(m.heightTwips()))
                .append("\" style:print-orientation=\"").append(m.page().landscape() ? "landscape" : "portrait");
        // OpenDocument puts the header inside the margin's place: margin plus header make up the top margin
        boolean head = !m.page().header().isEmpty();
        boolean foot = !m.page().footer().isEmpty();
        b.append("\" fo:margin-top=\"").append(tw(head ? m.top() / 2 : m.top())).append("\" fo:margin-bottom=\"").append(tw(foot ? m.bottom() / 2 : m.bottom()))
                .append("\" fo:margin-left=\"").append(tw(m.marginTwips())).append("\" fo:margin-right=\"").append(tw(m.right())).append("\"/>");
        if (head) b.append("<style:header-style><style:header-footer-properties svg:height=\"").append(tw(m.top() - m.top() / 2)).append("\" fo:margin-bottom=\"0pt\"/></style:header-style>");
        if (foot) b.append("<style:footer-style><style:header-footer-properties svg:height=\"").append(tw(m.bottom() - m.bottom() / 2)).append("\" fo:margin-top=\"0pt\"/></style:footer-style>");
        b.append("</style:page-layout></office:automatic-styles>\n<office:master-styles><style:master-page style:name=\"Standard\" style:page-layout-name=\"Page\">");
        if (head) b.append("<style:header>").append(pageLine("Header", m.page().header())).append("</style:header>");
        if (foot) b.append("<style:footer>").append(pageLine("Footer", m.page().footer())).append("</style:footer>");
        return b.append("</style:master-page></office:master-styles></office:document-styles>\n").toString();
    }

    private static String indent(int level) {
        return "<style:list-level-properties text:list-level-position-and-space-mode=\"label-alignment\"><style:list-level-label-alignment text:label-followed-by=\"listtab\" text:list-tab-stop-position=\""
                + 36 * (level + 1) + "pt\" fo:text-indent=\"-18pt\" fo:margin-left=\"" + 36 * (level + 1) + "pt\"/></style:list-level-properties>";
    }

    private static void listStyle(StringBuilder b, String name, String... bullets) {
        b.append("<text:list-style style:name=\"").append(name).append("\" style:display-name=\"").append(name.replace("_20_", " ")).append("\">");
        for (int l = 0; l < 9; l++) b.append("<text:list-level-style-bullet text:level=\"").append(l + 1).append("\" text:bullet-char=\"").append(bullets[l % 3]).append("\">").append(indent(l)).append("</text:list-level-style-bullet>");
        b.append("</text:list-style>\n");
    }

    private String pageLine(String style, String line) {
        String out = t(line).replace("\t", "<text:tab/>").replace("{page}", "<text:page-number text:select-page=\"current\">1</text:page-number>")
                .replace("{pages}", "<text:page-count>1</text:page-count>").replace("{title}", "<text:title>" + t(doc.meta().title()) + "</text:title>")
                .replace("{date}", "<text:date>" + t(Doc.pageLine("{date}", doc.meta(), "", "")[0]) + "</text:date>");
        return "<text:p text:style-name=\"" + style + "\">" + out + "</text:p>";
    }
}
