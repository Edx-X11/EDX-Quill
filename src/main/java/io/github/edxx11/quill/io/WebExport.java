package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.util.List;
import java.util.Locale;

/**
 * Writes a document as a web page (HTML) or as Markdown. Both keep the headings, lists, quotes, code, tables, links
 * and character formatting; the web page also keeps alignment, fonts and sizes, and prints with page breaks.
 */
public final class WebExport {

    private WebExport() {
    }

    // ------------------------------------------------------------------------------------------ HTML

    public static String html(Doc doc) {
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
                  hr.page-break { border: 0; border-top: 1px dashed #d8b8c0; margin: 2em 0; }
                  @media print { hr.page-break { border: 0; margin: 0; break-after: page; } body { margin: 0; max-width: none; } }
                </style>
                </head>
                <body>
                """);
        blocks(b, doc.body());
        b.append("</body>\n</html>\n");
        return b.toString();
    }

    private static void blocks(StringBuilder b, List<Block> body) {
        int i = 0;
        while (i < body.size()) {
            Block blk = body.get(i);
            if (blk instanceof Block.Para p && p.style().isList()) {
                i = list(b, body, i, 0);
                continue;
            }
            if (blk instanceof Block.PageBreak) b.append("<hr class=\"page-break\">\n");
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
    private static int list(StringBuilder b, List<Block> body, int i, int level) {
        Block.Para first = (Block.Para) body.get(i);
        String tag = first.style() == Style.NUMBERED ? "ol" : "ul";
        b.append("  ".repeat(level)).append('<').append(tag).append(">\n");
        boolean open = false;
        while (i < body.size() && body.get(i) instanceof Block.Para p && p.style().isList() && p.level() >= level) {
            if (p.level() > level) {
                b.append('\n');
                i = list(b, body, i, level + 1);
                continue;
            }
            String t = p.style() == Style.NUMBERED ? "ol" : "ul";
            if (!t.equals(tag)) break;   // a numbered list straight after a bulleted one: a new list
            if (open) b.append("</li>\n");
            b.append("  ".repeat(level + 1)).append("<li").append(alignAttr(p.align())).append('>');
            runs(b, p.runs());
            open = true;
            i++;
        }
        if (open) b.append("</li>\n");
        b.append("  ".repeat(level)).append("</").append(tag).append(">\n");
        return i;
    }

    private static void para(StringBuilder b, Block.Para p) {
        String tag = switch (p.style()) {
            case TITLE -> "h1 class=\"title\"";
            case HEADING1 -> "h1";
            case HEADING2 -> "h2";
            case HEADING3 -> "h3";
            case QUOTE -> "blockquote";
            default -> "p";
        };
        String close = tag.split(" ")[0];
        b.append('<').append(tag).append(alignAttr(p.align())).append('>');
        if (p.runs().isEmpty()) b.append("<br>");
        runs(b, p.runs());
        b.append("</").append(close).append(">\n");
    }

    private static void table(StringBuilder b, Block.Table t) {
        b.append("<table>\n");
        for (List<List<Block.Para>> row : t.rows()) {
            b.append("  <tr>");
            for (List<Block.Para> cell : row) {
                b.append("<td>");
                for (int k = 0; k < cell.size(); k++) {
                    if (cell.size() > 1) b.append("<p>");
                    runs(b, cell.get(k).runs());
                    if (cell.size() > 1) b.append("</p>");
                }
                b.append("</td>");
            }
            b.append("</tr>\n");
        }
        b.append("</table>\n");
    }

    private static String alignAttr(Align a) {
        return switch (a) {
            case CENTER -> " style=\"text-align:center\"";
            case RIGHT -> " style=\"text-align:right\"";
            case JUSTIFY -> " style=\"text-align:justify\"";
            default -> "";
        };
    }

    private static void runs(StringBuilder b, List<Run> runs) {
        for (Run r : runs) {
            StringBuilder open = new StringBuilder();
            StringBuilder close = new StringBuilder();
            if (r.link() != null) wrap(open, close, "a href=\"" + esc(r.link()) + "\"", "a");
            if (r.font() != null || r.size() > 0) {
                String style = (r.font() != null ? "font-family:'" + r.font().replace("'", "") + "'" : "")
                        + (r.font() != null && r.size() > 0 ? ";" : "")
                        + (r.size() > 0 ? "font-size:" + num(r.size()) + "pt" : "");
                wrap(open, close, "span style=\"" + esc(style) + "\"", "span");
            }
            if (r.has(Mark.BOLD)) wrap(open, close, "strong", "strong");
            if (r.has(Mark.ITALIC)) wrap(open, close, "em", "em");
            if (r.has(Mark.UNDERLINE)) wrap(open, close, "u", "u");
            if (r.has(Mark.STRIKE)) wrap(open, close, "s", "s");
            if (r.has(Mark.CODE)) wrap(open, close, "code", "code");
            b.append(open).append(esc(r.text()).replace("\t", "&emsp;")).append(close);
        }
    }

    private static void wrap(StringBuilder open, StringBuilder close, String tag, String end) {
        open.append('<').append(tag).append('>');
        close.insert(0, "</" + end + ">");
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (char c : s.toCharArray()) {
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
    public static String markdown(Doc doc) {
        StringBuilder b = new StringBuilder();
        List<Block> body = doc.body();
        int[] numbers = new int[9];
        for (int i = 0; i < body.size(); i++) {
            Block blk = body.get(i);
            Block prev = i > 0 ? body.get(i - 1) : null;
            boolean prevList = prev instanceof Block.Para pp && pp.style().isList();
            boolean prevCode = prev instanceof Block.Para pc && pc.style() == Style.CODE;
            if (blk instanceof Block.PageBreak) {
                b.append(gap(b)).append("---\n");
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
                            mdRuns(cb, cell.get(k).runs());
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
                    case BULLET, NUMBERED -> {
                        if (!prevList) {
                            b.append(gap(b));
                            java.util.Arrays.fill(numbers, 0);
                        }
                        int lv = Math.min(8, p.level());
                        for (int k = lv + 1; k < numbers.length; k++) numbers[k] = 0;
                        String marker = p.style() == Style.NUMBERED ? (++numbers[lv]) + ". " : "- ";
                        b.append("   ".repeat(lv)).append(marker);
                        mdRuns(b, p.runs());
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
                        mdRuns(line, p.runs());
                        String text = line.toString();
                        if (prefix.isEmpty()) text = escapeLineStart(text);
                        b.append(prefix).append(text).append('\n');
                    }
                }
            }
        }
        return b.toString();
    }

    /** A blank line between blocks (none at the start). */
    private static String gap(StringBuilder b) {
        return b.isEmpty() || b.toString().endsWith("\n\n") ? "" : "\n";
    }

    private static void mdRuns(StringBuilder b, List<Run> runs) {
        for (Run r : runs) {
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
