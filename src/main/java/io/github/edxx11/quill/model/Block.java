package io.github.edxx11.quill.model;

import java.util.ArrayList;
import java.util.List;

/** One item in a document's body: a paragraph, a table or a page break. */
public sealed interface Block permits Block.Para, Block.Table, Block.PageBreak {

    /**
     * A paragraph.
     *
     * @param level list nesting, 0 for the outermost (used only by list styles)
     */
    record Para(Style style, Align align, int level, List<Run> runs) implements Block {
        public Para {
            style = style == null ? Style.NORMAL : style;
            align = align == null ? Align.LEFT : align;
            level = Math.max(0, Math.min(8, level));
            runs = merge(runs, style);
        }

        public static Para of(Style style, String text) {
            return new Para(style, Align.LEFT, 0, text.isEmpty() ? List.of() : List.of(Run.plain(text)));
        }

        public static Para of(String text) {
            return of(Style.NORMAL, text);
        }

        public String text() {
            StringBuilder sb = new StringBuilder();
            for (Run r : runs) sb.append(r.text());
            return sb.toString();
        }

        public Para withStyle(Style s) {
            return new Para(s, align, level, runs);
        }

        /** Joins neighbouring runs with the same formatting and drops empty ones. */
        private static List<Run> merge(List<Run> in, Style style) {
            List<Run> out = new ArrayList<>();
            if (in == null) return List.of();
            for (Run r : in) {
                if (r.text().isEmpty()) continue;
                // a size the same as the style's own is no choice at all: keep it unset, so changing style resizes it
                if (r.size() > 0 && Math.abs(r.size() - style.points()) < 0.01f) r = new Run(r.text(), r.marks(), r.link(), r.font(), 0f);
                if (!out.isEmpty() && out.getLast().sameFormat(r)) {
                    Run last = out.removeLast();
                    out.add(last.withText(last.text() + r.text()));
                } else {
                    out.add(r);
                }
            }
            return List.copyOf(out);
        }
    }

    /** A table: rows of cells, each cell its own list of paragraphs. The first row is not treated specially. */
    record Table(List<List<List<Para>>> rows) implements Block {
        public Table {
            List<List<List<Para>>> copy = new ArrayList<>();
            for (List<List<Para>> row : rows) {
                List<List<Para>> r = new ArrayList<>();
                // every cell holds at least one paragraph, as in Word
                for (List<Para> cell : row) r.add(cell.isEmpty() ? List.of(Para.of("")) : List.copyOf(cell));
                copy.add(List.copyOf(r));
            }
            rows = List.copyOf(copy);
        }

        public int columns() {
            int c = 0;
            for (List<List<Para>> r : rows) c = Math.max(c, r.size());
            return c;
        }

        /** The text of one cell, its paragraphs joined by spaces. */
        public static String cellText(List<Para> cell) {
            StringBuilder sb = new StringBuilder();
            for (Para p : cell) {
                if (!sb.isEmpty() && !p.text().isEmpty()) sb.append(' ');
                sb.append(p.text());
            }
            return sb.toString();
        }
    }

    record PageBreak() implements Block {
    }
}
