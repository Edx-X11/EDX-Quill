package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Writes a document as a web page (HTML) or as Markdown. Both keep the headings, lists, quotes, code, tables, links
 * and character formatting; the web page also keeps alignment, fonts, sizes and colours, and prints with page breaks. Pictures go
 * inside the file.
 */
public final class WebExport {

    /** Footnotes met so far, in order. */
    private final List<Note> notes = new ArrayList<>();
    private final Doc doc;
    private int headings;
    /** Whether headings need ids, for a table of contents to link to. */
    private final boolean linked;

    private WebExport(Doc doc) {
        this.doc = doc;
        this.linked = doc.body().contains(new Block.Contents());
    }

    // ------------------------------------------------------------------------------------------ HTML

    public static String html(Doc marked) {
        Doc doc = marked.settled(true);
        String title = doc.meta().title().isBlank() ? "Document" : doc.meta().title();
        StringBuilder b = new StringBuilder();
        b.append("""
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="generator" content="EDX Quill %s">
                """.formatted(esc(Main.VERSION)));
        if (!doc.meta().author().isBlank()) b.append("<meta name=\"author\" content=\"").append(esc(doc.meta().author())).append("\">\n");
        b.append("<title>").append(esc(title)).append("</title>\n");
        b.append("""
                <style>
                  body { max-width: 46rem; margin: 3rem auto; padding: 0 1.25rem; font: 1.0625rem/1.6 Calibri, Carlito, "Segoe UI", system-ui, sans-serif; color: #2a2024; background: #fff; }
                  h1, h2, h3, .title { font-family: Cambria, Caladea, Georgia, serif; color: #a9445d; line-height: 1.25; margin: 1.6em 0 0.5em; }
                  .title { font-size: 2.2rem; margin-top: 0; }
                  h1 { font-size: 1.6rem; } h2 { font-size: 1.3rem; } h3 { font-size: 1.1rem; color: #2a2024; }
                  blockquote { margin: 1em 0; padding: 0 1em; border-left: 3px solid #e7a3ad; font-style: italic; }
                  pre, code { font-family: Consolas, "Cascadia Mono", "DejaVu Sans Mono", monospace; font-size: 0.92em; }
                  pre { background: #fbf3f5; padding: 0.75em 1em; overflow-x: auto; border-radius: 4px; }
                  code { background: #fbf3f5; padding: 0.1em 0.3em; border-radius: 3px; }
                  pre code { background: none; padding: 0; }
                  table { border-collapse: collapse; margin: 1em 0; width: 100%; }
                  td { border: 1px solid #e6c9d0; padding: 0.35em 0.6em; vertical-align: top; }
                  td p { margin: 0; }
                  a { color: #a9445d; }
                  img { max-width: 100%; }
                  .checklist { list-style: none; padding-left: 1.2em; }
                  th { border: 1px solid #e6c9d0; padding: 0.35em 0.6em; background: #f6ecee; text-align: left; vertical-align: top; font-weight: inherit; }
                  hr { border: 0; border-top: 1px solid #d8b8c0; } hr.notes { margin-top: 3em; } ol.notes { font-size: 0.9em; }
                  sup, sub { line-height: 0; }
                  @media (max-width: 40em) { .columns { column-count: 1 !important; } }
                  hr.page-break { border: 0; border-top: 1px dashed #d8b8c0; margin: 2em 0; }
                  @media print { hr.page-break { border: 0; margin: 0; break-after: page; } body { margin: 0; max-width: none; } }
                </style>
                </head>
                <body>
                """);
        WebExport w = new WebExport(doc);
        w.blocks(b, Block.Columns.tidy(doc.body()));
        if (w.columns) b.append("</div>\n");
        w.footnotes(b);
        b.append("</body>\n</html>\n");
        return b.toString();
    }

    /** Just the content, for the clipboard. */
    public static String fragment(Doc marked) {
        Doc doc = marked.settled(true);
        StringBuilder b = new StringBuilder("<html><body>\n");
        WebExport w = new WebExport(doc);
        w.blocks(b, Block.Columns.tidy(doc.body()));
        if (w.columns) b.append("</div>\n");
        w.footnotes(b);
        return b.append("</body></html>").toString();
    }

    private void footnotes(StringBuilder b) {
        if (notes.isEmpty()) return;
        b.append("<hr class=\"notes\">\n<ol class=\"notes\">\n");
        for (int i = 1; i <= notes.size(); i++) {
            b.append("  <li id=\"note-").append(i).append("\">").append(esc(notes.get(i - 1).text())).append(" <a href=\"#ref-").append(i)
                    .append("\" aria-label=\"Back to the text\">&#8617;</a></li>\n");
        }
        b.append("</ol>\n");
    }

    private void contents(StringBuilder b) {
        b.append("<nav class=\"contents\"><p><strong>Contents</strong></p>\n");
        int i = 0;
        for (Block.Para h : doc.headings()) {
            b.append("<p style=\"margin:0 0 0 ").append(num((h.style().outlineLevel() - 1) * 1.25f)).append("em\"><a href=\"#h-").append(++i).append("\">")
                    .append(esc(h.text())).append("</a></p>\n");
        }
        b.append("</nav>\n");
    }

    private boolean columns;

    private void blocks(StringBuilder b, List<Block> body) {
        int i = 0;
        while (i < body.size()) {
            Block blk = body.get(i);
            if (blk instanceof Block.Para p && p.style().isList()) {
                i = list(b, body, i, 0);
                continue;
            }
            if (blk instanceof Block.Columns c) {
                if (columns) b.append("</div>\n");
                columns = c.count() > 1;
                if (columns) b.append("<div class=\"columns\" style=\"column-count:").append(c.count()).append(";column-gap:").append(num(c.gap())).append("pt").append(c.line() ? ";column-rule:1px solid #c9b8be" : "").append("\">\n");
            } else if (blk instanceof Block.ColumnBreak) b.append("<div class=\"column-break\" style=\"break-after:column\"></div>\n");
            else if (blk instanceof Block.PageBreak) b.append("<hr class=\"page-break\">\n");
            else if (blk instanceof Block.Rule) b.append("<hr>\n");
            else if (blk instanceof Block.Contents) contents(b);
            else if (blk instanceof Block.Table t) table(b, t);
            else if (blk instanceof Block.Para p && p.style() == Style.CODE) {
                // neighbouring code paragraphs make one block
                b.append("<pre><code>");
                int j = i;
                while (j < body.size() && body.get(j) instanceof Block.Para q && q.style() == Style.CODE) {
                    if (j > i) b.append('\n');
                    b.append(esc(q.text()));
                    j++;
                }
                b.append("</code></pre>\n");
                i = j;
                continue;
            } else if (blk instanceof Block.Para p) para(b, p);
            i++;
        }
    }

    /** A list from {@code i}, at {@code level}; returns the index after it. */
    private int list(StringBuilder b, List<Block> body, int i, int level) {
        Block.Para first = (Block.Para) body.get(i);
        String tag = first.style() == Style.NUMBERED ? "ol" : "ul";
        boolean checks = first.style() == Style.CHECKLIST;
        b.append("  ".repeat(level)).append('<').append(tag).append(checks ? " class=\"checklist\"" : "").append(">\n");
        boolean open = false;
        while (i < body.size() && body.get(i) instanceof Block.Para p && p.style().isList() && p.level() >= level) {
            if (p.level() > level) {
                b.append('\n');
                i = list(b, body, i, level + 1);
                continue;
            }
            String t = p.style() == Style.NUMBERED ? "ol" : "ul";
            if (!t.equals(tag) || (p.style() == Style.CHECKLIST) != checks) break;   // a numbered list straight after a bulleted one: a new list
            if (open) b.append("</li>\n");
            b.append("  ".repeat(level + 1)).append("<li").append(look(p)).append('>');
            if (checks) b.append("<input type=\"checkbox\" disabled").append(p.format().checked() ? " checked> " : "> ");
            runs(b, p.runs());
            open = true;
            i++;
        }
        if (open) b.append("</li>\n");
        b.append("  ".repeat(level)).append("</").append(tag).append(">\n");
        return i;
    }

    private void para(StringBuilder b, Block.Para p) {
        String tag = switch (p.style()) {
            case TITLE -> "h1 class=\"title\"";
            case HEADING1 -> "h1";
            case HEADING2 -> "h2";
            case HEADING3 -> "h3";
            case QUOTE -> "blockquote";
            default -> "p";
        };
        String close = tag.split(" ")[0];
        String id = linked && !inCell && p.style().outlineLevel() > 0 && !p.text().isBlank() ? " id=\"h-" + ++headings + "\"" : "";
        b.append('<').append(tag).append(id).append(look(p)).append('>');
        if (p.runs().isEmpty()) b.append("<br>");
        runs(b, p.runs());
        b.append("</").append(close).append(">\n");
    }

    private boolean inCell;

    private void table(StringBuilder b, Block.Table t) {
        b.append("<table>\n");
        if (!t.widths().isEmpty()) {
            b.append("  <colgroup>");
            for (float w : t.widths()) b.append("<col style=\"width:").append(num(w * 100)).append("%\">");
            b.append("</colgroup>\n");
        }
        for (int r = 0; r < t.rows().size(); r++) {
            List<List<Block.Para>> row = t.rows().get(r);
            String tag = r == 0 && t.header() ? "th" : "td";
            b.append("  <tr>");
            for (int c = 0; c < row.size(); c++) {
                Block.Table.Merge m = t.merge(r, c);
                if (m != null && !m.starts(r, c)) continue;
                List<Block.Para> cell = row.get(c);
                String fill = t.fill(r, c);
                b.append('<').append(tag);
                if (m != null && m.cols() > 1) b.append(" colspan=\"").append(m.cols()).append('"');
                if (m != null && m.rows() > 1) b.append(" rowspan=\"").append(m.rows()).append('"');
                b.append(fill == null ? "" : " style=\"background-color:#" + fill + "\"").append('>');
                if (cell.stream().anyMatch(p -> p.style() != Style.NORMAL)) {   // lists, headings and the like, as on the page
                    inCell = true;
                    blocks(b.append('\n'), new ArrayList<>(cell));
                    inCell = false;
                    b.append("</").append(tag).append('>');
                    continue;
                }
                boolean paras = cell.size() > 1 || !look(cell.getFirst()).isEmpty();
                for (Block.Para p : cell) {
                    if (paras) b.append("<p").append(look(p)).append('>');
                    runs(b, p.runs());
                    if (paras) b.append("</p>");
                }
                b.append("</").append(tag).append('>');
            }
            b.append("</tr>\n");
        }
        b.append("</table>\n");
    }

    /** A paragraph's alignment, spacing and indents as a style attribute, or nothing. */
    private static String look(Block.Para p) {
        StringBuilder s = new StringBuilder();
        if (p.align() != Align.LEFT) s.append("text-align:").append(p.align().name().toLowerCase(Locale.ROOT)).append(';');
        ParaFormat f = p.format();
        if (f.line() > 0) s.append(String.format(Locale.ROOT, "line-height:%.2f;", f.line() * 1.2f));
        if (f.before() >= 0) s.append("margin-top:").append(num(f.before())).append("pt;");
        if (f.after() >= 0) s.append("margin-bottom:").append(num(f.after())).append("pt;");
        if (f.indent() > 0) s.append("margin-left:").append(num(f.indent())).append("pt;");
        if (f.firstLine() != 0) s.append("text-indent:").append(num(f.firstLine())).append("pt;");
        if (s.isEmpty()) return "";
        s.setLength(s.length() - 1);
        return " style=\"" + s + "\"";
    }

    private void runs(StringBuilder b, List<Run> runs) {
        for (Run r : runs) {
            StringBuilder open = new StringBuilder();
            StringBuilder close = new StringBuilder();
            if (r.link() != null) wrap(open, close, "a href=\"" + esc(r.link()) + "\"", "a");
            StringBuilder css = new StringBuilder();
            if (r.font() != null) css.append(";font-family:'").append(r.font().replace("'", "")).append('\'');
            if (r.size() > 0) css.append(";font-size:").append(num(r.size())).append("pt");
            if (r.color() != null) css.append(";color:#").append(r.color().toLowerCase(Locale.ROOT));
            if (r.highlight() != null) css.append(";background-color:#").append(r.highlight().toLowerCase(Locale.ROOT));
            if (!css.isEmpty()) wrap(open, close, "span style=\"" + esc(css.substring(1)) + "\"", "span");
            if (r.has(Mark.BOLD)) wrap(open, close, "strong", "strong");
            if (r.has(Mark.ITALIC)) wrap(open, close, "em", "em");
            if (r.has(Mark.UNDERLINE)) wrap(open, close, "u", "u");
            if (r.has(Mark.STRIKE)) wrap(open, close, "s", "s");
            if (r.has(Mark.CODE)) wrap(open, close, "code", "code");
            if (r.has(Mark.SUPERSCRIPT)) wrap(open, close, "sup", "sup");
            if (r.has(Mark.SUBSCRIPT)) wrap(open, close, "sub", "sub");
            String text = switch (r.inline()) {
                case null -> esc(r.text()).replace("\t", "&emsp;");
                case Break l -> "<br>";
                case io.github.edxx11.quill.model.Formula f -> f.toMathMl();
                case Picture p -> "<img src=\"data:" + esc(p.type()) + ";base64," + Base64.getEncoder().encodeToString(p.data()) + "\" alt=\"" + esc(p.alt())
                        + "\" style=\"width:" + num(p.width()) + "pt;" + (p.width() > 468 ? "height:auto" : "height:" + num(p.height()) + "pt") + "\">";
                case Note n -> {
                    notes.add(n);
                    int i = notes.size();
                    yield "<sup id=\"ref-" + i + "\"><a href=\"#note-" + i + "\">" + i + "</a></sup>";
                }
            };
            b.append(open).append(text).append(close);
        }
    }

    private static void wrap(StringBuilder open, StringBuilder close, String tag, String end) {
        open.append('<').append(tag).append('>');
        close.insert(0, "</" + end + ">");
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!DocxWriter.storable(s, i)) continue;
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    private static String num(float f) {
        return f == Math.rint(f) ? String.valueOf((int) f) : String.format(Locale.ROOT, "%.1f", f);
    }

    // ------------------------------------------------------------------------------------------ Markdown

    /** GitHub-flavoured Markdown: what Markdown can't show (alignment, fonts, sizes, underline) is left out. */
    public static String markdown(Doc marked) {
        Doc doc = marked.settled(true);
        StringBuilder b = new StringBuilder();
        List<Block> body = doc.body();
        int[] numbers = new int[9];
        List<Note> notes = new ArrayList<>();
        for (int i = 0; i < body.size(); i++) {
            Block blk = body.get(i);
            Block prev = i > 0 ? body.get(i - 1) : null;
            boolean prevList = prev instanceof Block.Para pp && pp.style().isList();
            boolean prevCode = prev instanceof Block.Para pc && pc.style() == Style.CODE;
            if (blk instanceof Block.Columns || blk instanceof Block.ColumnBreak) continue;   // Markdown has no columns
            if (blk instanceof Block.PageBreak || blk instanceof Block.Rule) {
                b.append(gap(b)).append("---\n");
            } else if (blk instanceof Block.Contents) {
                b.append(gap(b));
                for (Block.Para h : doc.headings()) {
                    String slug = h.text().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} _-]", "").replace(' ', '-');
                    b.append("  ".repeat(h.style().outlineLevel() - 1)).append("- [").append(mdEsc(h.text())).append("](#").append(slug).append(")\n");
                }
            } else if (blk instanceof Block.Table t) {
                b.append(gap(b));
                List<List<List<Block.Para>>> rows = t.rows();
                int cols = Math.max(1, t.columns());
                for (int r = 0; r < rows.size(); r++) {
                    b.append('|');
                    for (int c = 0; c < cols; c++) {
                        List<Block.Para> cell = c < rows.get(r).size() ? rows.get(r).get(c) : List.of();
                        StringBuilder cb = new StringBuilder();
                        for (int k = 0; k < cell.size(); k++) {
                            if (k > 0) cb.append("<br>");
                            mdRuns(cb, cell.get(k).runs(), notes);
                        }
                        b.append(' ').append(cb.toString().replace("|", "\\|")).append(" |");
                    }
                    b.append('\n');
                    if (r == 0) b.append("|").append(" --- |".repeat(cols)).append('\n');
                }
            } else if (blk instanceof Block.Para p) {
                switch (p.style()) {
                    case CODE -> {
                        if (!prevCode) b.append(gap(b)).append("```\n");
                        b.append(p.text()).append('\n');
                        boolean nextCode = i + 1 < body.size() && body.get(i + 1) instanceof Block.Para n && n.style() == Style.CODE;
                        if (!nextCode) b.append("```\n");
                    }
                    case BULLET, NUMBERED, CHECKLIST -> {
                        if (!prevList) {
                            b.append(gap(b));
                            java.util.Arrays.fill(numbers, 0);
                        }
                        int lv = Math.min(8, p.level());
                        for (int k = lv + 1; k < numbers.length; k++) numbers[k] = 0;
                        String marker = p.style() == Style.NUMBERED ? (++numbers[lv]) + ". "
                                : p.style() == Style.CHECKLIST ? p.format().checked() ? "- [x] " : "- [ ] " : "- ";
                        b.append("   ".repeat(lv)).append(marker);
                        mdRuns(b, p.runs(), notes);
                        b.append('\n');
                    }
                    default -> {
                        b.append(gap(b));
                        String prefix = switch (p.style()) {
                            case TITLE, HEADING1 -> "# ";
                            case HEADING2 -> "## ";
                            case HEADING3 -> "### ";
                            case QUOTE -> "> ";
                            default -> "";
                        };
                        StringBuilder line = new StringBuilder();
                        mdRuns(line, p.runs(), notes);
                        String text = line.toString();
                        if (prefix.isEmpty()) text = escapeLineStart(text);
                        b.append(prefix).append(text).append('\n');
                    }
                }
            }
        }
        for (int i = 0; i < notes.size(); i++) b.append(i == 0 ? gap(b) : "").append("[^").append(i + 1).append("]: ").append(mdEsc(notes.get(i).text())).append('\n');
        return b.toString();
    }

    /** A blank line between blocks (none at the start). */
    private static String gap(StringBuilder b) {
        int n = b.length();
        return n == 0 || n > 1 && b.charAt(n - 1) == '\n' && b.charAt(n - 2) == '\n' ? "" : "\n";
    }

    private static void mdRuns(StringBuilder b, List<Run> runs, List<Note> notes) {
        for (Run r : runs) {
            if (r.inline() == Break.LINE) {
                b.append("<br>");   // two spaces at the end of a line are too easily lost, and break headings and tables
                continue;
            }
            if (r.inline() instanceof io.github.edxx11.quill.model.Formula f) {
                b.append(f.display() ? "$$" : "$").append(f.tex()).append(f.display() ? "$$" : "$");   // GitHub and most notes apps know these
                continue;
            }
            if (r.inline() instanceof Note n) {
                notes.add(n);
                b.append("[^").append(notes.size()).append(']');
                continue;
            }
            if (r.inline() instanceof Picture p) {
                // the picture itself travels in the text, so one .md file is still the whole document
                b.append("![").append(mdEsc(p.alt())).append("](data:").append(p.type()).append(";base64,").append(Base64.getEncoder().encodeToString(p.data())).append(')');
                continue;
            }
            String t = r.has(Mark.CODE) ? codeSpan(r.text()) : mdEsc(r.text());
            if (!r.has(Mark.CODE) && !t.isBlank()) {
                // keep spaces outside the markers, or Markdown won't read them as formatting
                String lead = t.substring(0, t.length() - t.stripLeading().length());
                String trail = t.substring(t.stripTrailing().length());
                String core = t.strip();
                if (r.has(Mark.STRIKE)) core = "~~" + core + "~~";
                if (r.has(Mark.ITALIC)) core = "*" + core + "*";
                if (r.has(Mark.BOLD)) core = "**" + core + "**";
                if (r.has(Mark.UNDERLINE)) core = "<u>" + core + "</u>";
                if (r.has(Mark.SUPERSCRIPT)) core = "<sup>" + core + "</sup>";
                if (r.has(Mark.SUBSCRIPT)) core = "<sub>" + core + "</sub>";
                if (r.highlight() != null) core = "<mark>" + core + "</mark>";
                t = lead + core + trail;
            }
            if (r.link() != null) t = "[" + t + "](" + r.link().replace(" ", "%20").replace(")", "%29") + ")";
            b.append(t);
        }
    }

    private static String codeSpan(String s) {
        String fence = s.contains("`") ? "`` " : "`";
        String end = s.contains("`") ? " ``" : "`";
        return fence + s + end;
    }

    private static String mdEsc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            if ("\\`*_[]<>~".indexOf(c) >= 0) b.append('\\');   // | only matters in tables, which escape it
            b.append(c);
        }
        return b.toString();
    }

    /** Body text that would read as a heading, list or quote at the start of a line gets a backslash. */
    private static String escapeLineStart(String s) {
        if (s.matches("^\\d+[.)]\\s.*")) return s.replaceFirst("^(\\d+)([.)])", "$1\\\\$2");   // "1\. "
        if (s.matches("^(#{1,6}\\s|[-+]\\s|>).*")) return "\\" + s;
        return s;
    }
}
