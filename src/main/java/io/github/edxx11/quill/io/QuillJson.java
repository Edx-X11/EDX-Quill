package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.util.ArrayList;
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
    public static final int VERSION = 1;

    private QuillJson() {
    }

    public static String write(Doc doc) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("title", doc.meta().title());
        meta.put("author", doc.meta().author());
        meta.put("pageSize", doc.meta().pageSize().name());
        meta.put("marginTwips", doc.meta().marginTwips());
        root.put("meta", meta);
        List<Object> body = new ArrayList<>();
        for (Block b : doc.body()) body.add(block(b));
        root.put("body", body);
        return Json.write(root);
    }

    private static Object block(Block b) {
        Map<String, Object> m = new LinkedHashMap<>();
        switch (b) {
            case Block.Para p -> {
                m.put("type", "paragraph");
                m.put("style", p.style().id);
                if (p.align() != Align.LEFT) m.put("align", p.align().name().toLowerCase(Locale.ROOT));
                if (p.level() > 0) m.put("level", p.level());
                List<Object> runs = new ArrayList<>();
                for (Run r : p.runs()) {
                    Map<String, Object> rm = new LinkedHashMap<>();
                    rm.put("text", r.text());
                    if (!r.marks().isEmpty()) {
                        List<Object> marks = new ArrayList<>();
                        for (Mark mk : r.marks()) marks.add(mk.name().toLowerCase(Locale.ROOT));
                        rm.put("marks", marks);
                    }
                    if (r.link() != null) rm.put("link", r.link());
                    if (r.font() != null) rm.put("font", r.font());
                    if (r.size() > 0) rm.put("size", r.size() == Math.rint(r.size()) ? (Object) (int) r.size() : (Object) (double) r.size());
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
                        for (Block.Para p : cell) paras.add(block(p));
                        cells.add(paras);
                    }
                    rows.add(cells);
                }
                m.put("rows", rows);
            }
            case Block.PageBreak pb -> m.put("type", "pageBreak");
        }
        return m;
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
        }
        List<Block> body = new ArrayList<>();
        for (Object o : (List<?>) root.get("body")) {
            Block b = toBlock(o);
            if (b != null) body.add(b);
        }
        return new Doc(meta, body);
    }

    private static Block toBlock(Object o) {
        if (!(o instanceof Map<?, ?> m)) return null;
        String type = Json.str(m, "type", "paragraph");
        return switch (type) {
            case "pageBreak" -> new Block.PageBreak();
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
                yield new Block.Table(rows);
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
                        runs.add(new Run(text.replace("\r", "").replace("\n", " "), marks, link, font, size));
                    }
                }
                Align align = Align.LEFT;
                try {
                    align = Align.valueOf(Json.str(m, "align", "left").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    // unknown: left
                }
                int level = m.get("level") instanceof Number n ? n.intValue() : 0;
                yield new Block.Para(Style.fromId(Json.str(m, "style", "Normal")), align, level, runs);
            }
        };
    }
}
