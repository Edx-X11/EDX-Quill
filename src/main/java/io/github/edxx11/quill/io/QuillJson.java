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

import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * EDX Quill's own JSON document format: the document tree written out, so nothing is lost and other programs can
 * read it. Any other JSON file opens as text, neatly indented, so it can be read and edited.
 *
 * <pre>{ "format": "edx-quill", "version": 1, "meta": {...}, "body": [ {"type": "paragraph", ...} ] }</pre>
 */
public final class QuillJson {

    public static final String FORMAT = "edx-quill";
    /** Version 2 added pictures, footnotes, comments, colours, spacing, table looks, headers and footers. */
    public static final int VERSION = 2;

    private QuillJson() {
    }

    public static String write(Doc doc) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format", FORMAT);
        root.put("version", 1);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("title", doc.meta().title());
        meta.put("author", doc.meta().author());
        meta.put("pageSize", doc.meta().pageSize().name());
        meta.put("marginTwips", doc.meta().marginTwips());
        boolean[] newer = {false};   // set when something only version 2 knows is written
        Doc.Page page = doc.meta().page();
        if (!page.equals(Doc.Page.DEFAULT) || doc.meta().pageSize().ordinal() > 1) {
            newer[0] = true;
            Map<String, Object> pm = new LinkedHashMap<>();
            if (page.landscape()) pm.put("landscape", true);
            if (page.top() >= 0) pm.put("topTwips", page.top());
            if (page.right() >= 0) pm.put("rightTwips", page.right());
            if (page.bottom() >= 0) pm.put("bottomTwips", page.bottom());
            pm.put("header", page.header());
            pm.put("footer", page.footer());
            meta.put("page", pm);
        }
        if (doc.meta().tracking()) {
            newer[0] = true;
            meta.put("trackChanges", true);
        }
        root.put("meta", meta);
        List<Object> body = new ArrayList<>();
        for (Block b : doc.body()) body.add(block(b, newer));
        if (newer[0]) root.put("version", VERSION);   // documents without the new things still open in older versions
        root.put("body", body);
        return Json.write(root);
    }

    private static Object block(Block b, boolean[] newer) {
        Map<String, Object> m = new LinkedHashMap<>();
        switch (b) {
            case Block.Para p -> {
                m.put("type", "paragraph");
                m.put("style", p.style().id);
                if (p.align() != Align.LEFT) m.put("align", p.align().name().toLowerCase(Locale.ROOT));
                if (p.level() > 0) m.put("level", p.level());
                ParaFormat f = p.format();
                if (f.line() > 0) m.put("lineSpacing", number(f.line()));
                if (f.before() >= 0) m.put("spaceBefore", number(f.before()));
                if (f.after() >= 0) m.put("spaceAfter", number(f.after()));
                if (f.indent() != 0) m.put("indent", number(f.indent()));
                if (f.firstLine() != 0) m.put("firstLineIndent", number(f.firstLine()));
                if (f.checked()) m.put("checked", true);
                newer[0] |= !f.isDefault() || p.style() == Style.CHECKLIST;
                if (p.end() != null) m.put("endChange", change(p.end(), newer));
                List<Object> runs = new ArrayList<>();
                for (Run r : p.runs()) {
                    Map<String, Object> rm = new LinkedHashMap<>();
                    rm.put("text", r.inline() == null ? r.text() : "");
                    newer[0] |= r.inline() != null || r.color() != null || r.highlight() != null || r.comment() != null
                            || r.has(Mark.SUPERSCRIPT) || r.has(Mark.SUBSCRIPT);
                    if (r.inline() == Break.LINE) {
                        rm.put("text", " ");   // what an older version shows
                        rm.put("lineBreak", true);
                    }
                    if (r.inline() instanceof Note n) rm.put("footnote", n.text());
                    if (r.inline() instanceof io.github.edxx11.quill.model.Formula eq) {
                        rm.put("text", eq.plain());   // what an older version shows
                        Map<String, Object> fm = new LinkedHashMap<>();
                        fm.put("tex", eq.tex());
                        if (eq.display()) fm.put("display", true);
                        if (!eq.word().isEmpty()) fm.put("word", eq.word());
                        rm.put("equation", fm);
                    }
                    if (r.inline() instanceof Picture pic) {
                        Map<String, Object> pm = new LinkedHashMap<>();
                        pm.put("type", pic.type());
                        pm.put("width", number(pic.width()));
                        pm.put("height", number(pic.height()));
                        if (!pic.alt().isEmpty()) pm.put("alt", pic.alt());
                        pm.put("data", Base64.getEncoder().encodeToString(pic.data()));
                        rm.put("picture", pm);
                    }
                    if (r.change() != null) rm.put("change", change(r.change(), newer));
                    if (r.color() != null) rm.put("color", r.color());
                    if (r.highlight() != null) rm.put("highlight", r.highlight());
                    if (r.comment() != null) {
                        Map<String, Object> cm = new LinkedHashMap<>();
                        cm.put("author", r.comment().author());
                        cm.put("text", r.comment().text());
                        rm.put("comment", cm);
                    }
                    if (!r.marks().isEmpty()) {
                        List<Object> marks = new ArrayList<>();
                        for (Mark mk : r.marks()) marks.add(mk.name().toLowerCase(Locale.ROOT));
                        rm.put("marks", marks);
                    }
                    if (r.link() != null) rm.put("link", r.link());
                    if (r.font() != null) rm.put("font", r.font());
                    if (r.size() > 0) rm.put("size", number(r.size()));
                    runs.add(rm);
                }
                m.put("runs", runs);
            }
            case Block.Table t -> {
                m.put("type", "table");
                List<Object> rows = new ArrayList<>();
                for (var row : t.rows()) {
                    List<Object> cells = new ArrayList<>();
                    for (var cell : row) {
                        List<Object> paras = new ArrayList<>();
                        for (Block.Para p : cell) paras.add(block(p, newer));
                        cells.add(paras);
                    }
                    rows.add(cells);
                }
                m.put("rows", rows);
                if (t.header()) m.put("headerRow", true);
                if (!t.widths().isEmpty()) {
                    List<Object> w = new ArrayList<>();
                    for (float share : t.widths()) w.add(number(share));
                    m.put("widths", w);
                }
                if (!t.fills().isEmpty()) m.put("fills", new ArrayList<Object>(t.fills()));
                if (!t.merges().isEmpty()) {
                    List<Object> l = new ArrayList<>();
                    for (Block.Table.Merge c : t.merges()) l.add(List.<Object>of(c.row(), c.col(), c.rows(), c.cols()));
                    m.put("merged", l);
                    newer[0] = true;
                }
                newer[0] |= t.header() || !t.widths().isEmpty() || !t.fills().isEmpty();
            }
            case Block.PageBreak pb -> m.put("type", "pageBreak");
            case Block.ColumnBreak cb -> {
                m.put("type", "columnBreak");
                newer[0] = true;
            }
            case Block.Columns c -> {
                m.put("type", "columns");
                m.put("count", c.count());
                if (c.count() > 1) m.put("gap", number(c.gap()));
                if (c.line()) m.put("line", true);
                newer[0] = true;
            }
            case Block.Rule r -> {
                m.put("type", "rule");
                newer[0] = true;
            }
            case Block.Contents c -> {
                m.put("type", "contents");
                newer[0] = true;
            }
        }
        return m;
    }

    /** Whole numbers without a decimal point; others without a float's stray digits. */
    private static Object number(float f) {
        return f == Math.rint(f) ? (Object) (int) f : (Object) Double.parseDouble(Float.toString(f));
    }

    private static float number(Map<?, ?> m, String key, float otherwise) {
        return m.get(key) instanceof Number n ? n.floatValue() : otherwise;
    }

    /** True if the parsed JSON is a Quill document. */
    public static boolean isQuill(Object parsed) {
        return parsed instanceof Map<?, ?> m && FORMAT.equals(m.get("format")) && m.get("body") instanceof List<?>;
    }

    /** Opens JSON text: a Quill document as itself, anything else as indented text. */
    public static Doc read(String text) {
        Object parsed = Json.parse(text);
        if (!isQuill(parsed)) return Doc.ofText(Json.write(parsed).stripTrailing());
        Map<?, ?> root = (Map<?, ?>) parsed;
        if (root.get("version") instanceof Number v && v.intValue() > VERSION) {
            throw new IllegalArgumentException("This document was made by a newer EDX Quill (format " + v + "). Update EDX Quill to open it.");
        }
        Doc.Meta meta = Doc.Meta.DEFAULT;
        if (root.get("meta") instanceof Map<?, ?> mm) {
            Doc.PageSize size = Doc.PageSize.A4;
            try {
                size = Doc.PageSize.valueOf(Json.str(mm, "pageSize", "A4").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // unknown size: A4
            }
            int margin = mm.get("marginTwips") instanceof Number n ? n.intValue() : 1440;
            meta = new Doc.Meta(Json.str(mm, "title", ""), Json.str(mm, "author", ""), size, margin);
            if (mm.get("page") instanceof Map<?, ?> pm) {
                meta = meta.withPage(new Doc.Page(Boolean.TRUE.equals(pm.get("landscape")), (int) number(pm, "topTwips", -1), (int) number(pm, "rightTwips", -1),
                        (int) number(pm, "bottomTwips", -1), Json.str(pm, "header", ""), Json.str(pm, "footer", "")));
            }
        }
        if (root.get("meta") instanceof Map<?, ?> mm && Boolean.TRUE.equals(mm.get("trackChanges"))) meta = meta.withTracking(true);
        List<Block> body = new ArrayList<>();
        for (Object o : (List<?>) root.get("body")) {
            Block b = toBlock(o);
            if (b != null) body.add(b);
        }
        return new Doc(meta, body);
    }

    private static Map<String, Object> change(Change c, boolean[] newer) {
        newer[0] = true;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", c.added() ? "added" : "deleted");
        m.put("author", c.by());
        if (!c.when().isEmpty()) m.put("date", c.when());
        return m;
    }

    private static Change change(Object o) {
        return o instanceof Map<?, ?> m ? new Change(!"deleted".equals(m.get("kind")), Json.str(m, "author", ""), Json.str(m, "date", "")) : null;
    }

    private static Block toBlock(Object o) {
        if (!(o instanceof Map<?, ?> m)) return null;
        String type = Json.str(m, "type", "paragraph");
        return switch (type) {
            case "pageBreak" -> new Block.PageBreak();
            case "columnBreak" -> new Block.ColumnBreak();
            case "columns" -> new Block.Columns(Math.round(number(m, "count", 1)), number(m, "gap", Block.Columns.GAP), Boolean.TRUE.equals(m.get("line")));
            case "rule" -> new Block.Rule();
            case "contents" -> new Block.Contents();
            case "table" -> {
                List<List<List<Block.Para>>> rows = new ArrayList<>();
                if (m.get("rows") instanceof List<?> rl) {
                    for (Object r : rl) {
                        List<List<Block.Para>> row = new ArrayList<>();
                        if (r instanceof List<?> cl) {
                            for (Object c : cl) {
                                List<Block.Para> cell = new ArrayList<>();
                                if (c instanceof List<?> pl) for (Object p : pl) if (toBlock(p) instanceof Block.Para para) cell.add(para);
                                row.add(cell);
                            }
                        }
                        rows.add(row);
                    }
                }
                List<Float> widths = new ArrayList<>();
                if (m.get("widths") instanceof List<?> wl) for (Object w : wl) if (w instanceof Number n) widths.add(n.floatValue());
                List<List<String>> fills = new ArrayList<>();
                if (m.get("fills") instanceof List<?> fl) {
                    for (Object f : fl) {
                        List<String> row = new ArrayList<>();
                        if (f instanceof List<?> cl) for (Object c : cl) row.add(String.valueOf(c));
                        fills.add(row);
                    }
                }
                List<Block.Table.Merge> merges = new ArrayList<>();
                if (m.get("merged") instanceof List<?> ml) {
                    for (Object j : ml) {
                        if (j instanceof List<?> q && q.size() == 4 && q.stream().allMatch(Number.class::isInstance)) {
                            int[] n = q.stream().mapToInt(v -> ((Number) v).intValue()).toArray();
                            merges.add(new Block.Table.Merge(n[0], n[1], n[2], n[3]));
                        }
                    }
                }
                yield new Block.Table(rows, Boolean.TRUE.equals(m.get("headerRow")), widths, fills, merges);
            }
            default -> {
                List<Run> runs = new ArrayList<>();
                if (m.get("runs") instanceof List<?> rl) {
                    for (Object r : rl) {
                        if (!(r instanceof Map<?, ?> rm) || !(rm.get("text") instanceof String text)) continue;
                        EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
                        if (rm.get("marks") instanceof List<?> ml) {
                            for (Object mk : ml) {
                                try {
                                    marks.add(Mark.valueOf(String.valueOf(mk).toUpperCase(Locale.ROOT)));
                                } catch (IllegalArgumentException ignored) {
                                    // a mark this version doesn't know
                                }
                            }
                        }
                        String link = rm.get("link") instanceof String s ? s : null;
                        String font = rm.get("font") instanceof String s ? s : null;
                        float size = rm.get("size") instanceof Number n ? n.floatValue() : 0f;
                        Inline inline = rm.get("footnote") instanceof String fn ? new Note(fn) : null;
                        if (rm.get("picture") instanceof Map<?, ?> pm && pm.get("data") instanceof String data) {
                            inline = new Picture(Base64.getMimeDecoder().decode(data), Json.str(pm, "type", ""), number(pm, "width", 72), number(pm, "height", 72), Json.str(pm, "alt", ""));
                        }
                        if (Boolean.TRUE.equals(rm.get("lineBreak"))) inline = Break.LINE;
                        if (rm.get("equation") instanceof Map<?, ?> fm) inline = new io.github.edxx11.quill.model.Formula(Json.str(fm, "tex", ""), Boolean.TRUE.equals(fm.get("display")), Json.str(fm, "word", ""));
                        Comment comment = rm.get("comment") instanceof Map<?, ?> cm ? new Comment(Json.str(cm, "author", ""), Json.str(cm, "text", "")) : null;
                        runs.add(new Run(text.replace("\r", "").replace("\n", " "), marks, link, font, size,
                                Json.str(rm, "color", null), Json.str(rm, "highlight", null), inline, comment, change(rm.get("change"))));
                    }
                }
                Align align = Align.LEFT;
                try {
                    align = Align.valueOf(Json.str(m, "align", "left").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    // unknown: left
                }
                int level = m.get("level") instanceof Number n ? n.intValue() : 0;
                yield new Block.Para(Style.fromId(Json.str(m, "style", "Normal")), align, level, runs, new ParaFormat(number(m, "lineSpacing", 0), number(m, "spaceBefore", -1),
                        number(m, "spaceAfter", -1), number(m, "indent", 0), number(m, "firstLineIndent", 0), Boolean.TRUE.equals(m.get("checked"))), change(m.get("endChange")));
            }
        };
    }
}
