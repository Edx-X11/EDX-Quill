package io.github.edxx11.quill.model;

import java.util.ArrayList;
import java.util.List;

/** One item in a document's body: a paragraph, a table, a page break, a line across the page or a table of contents. */
public sealed interface Block permits Block.Para, Block.Table, Block.PageBreak, Block.Columns, Block.ColumnBreak, Block.Rule, Block.Contents {

    /**
     * A paragraph.
     *
     * @param level  list nesting, 0 for the outermost (used only by list styles)
     * @param format spacing and indents chosen by hand
     * @param end    how the end of the paragraph was added or taken out while changes were tracked, or null
     */
    record Para(Style style, Align align, int level, List<Run> runs, ParaFormat format, Change end) implements Block {
        public Para {
            style = style == null ? Style.NORMAL : style;
            align = align == null ? Align.LEFT : align;
            level = Math.max(0, Math.min(8, level));
            runs = merge(runs, style);
            format = format == null ? ParaFormat.DEFAULT : style == Style.CHECKLIST ? format : format.withChecked(false);
        }

        public Para(Style style, Align align, int level, List<Run> runs, ParaFormat format) {
            this(style, align, level, runs, format, null);
        }

        public Para(Style style, Align align, int level, List<Run> runs) {
            this(style, align, level, runs, ParaFormat.DEFAULT);
        }

        public static Para of(Style style, String text) {
            return new Para(style, Align.LEFT, 0, text.isEmpty() ? List.of() : List.of(Run.plain(text)));
        }

        public static Para of(String text) {
            return of(Style.NORMAL, text);
        }

        public String text() {
            StringBuilder sb = new StringBuilder();
            for (Run r : runs) sb.append(r.plainText());
            // headings are listed and linked to by their words, on one line
            return style.isHeading() ? sb.toString().replace('\n', ' ') : sb.toString();
        }

        public Para withStyle(Style s) {
            return new Para(s, align, level, runs, format, end);
        }

        public Para with(List<Run> r, Change e) {
            return new Para(style, align, level, r, format, e);
        }

        /** Joins neighbouring runs with the same formatting and drops empty ones. */
        private static List<Run> merge(List<Run> in, Style style) {
            List<Run> out = new ArrayList<>();
            if (in == null) return List.of();
            for (Run r : in) {
                if (r.text().isEmpty()) continue;
                // a size the same as the style's own is no choice at all: keep it unset, so changing style resizes it
                if (r.size() > 0 && Math.abs(r.size() - style.points()) < 0.01f) r = r.withSize(0f);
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

    /**
     * A table: rows of cells, each cell its own list of paragraphs.
     *
     * @param header whether the first row is a heading row (shaded, and repeated on each page by Word)
     * @param widths each column's share of the width, adding up to 1; empty for equal columns
     * @param fills  each cell's background colour as six hex digits, or "" for none; empty for no fills at all
     * @param merges cells joined into one; the first holds the words and the ones it covers are blank
     */
    record Table(List<List<List<Para>>> rows, boolean header, List<Float> widths, List<List<String>> fills, List<Merge> merges) implements Block {
        public Table {
            List<List<List<Para>>> copy = new ArrayList<>();
            int cols = 0;
            for (List<List<Para>> row : rows) cols = Math.max(cols, row.size());
            merges = fit(merges, rows.size(), cols);
            for (List<List<Para>> row : rows) {
                List<List<Para>> r = new ArrayList<>();
                // every cell holds at least one paragraph, as in Word
                for (List<Para> cell : row) r.add(cell.isEmpty() ? List.of(Para.of("")) : List.copyOf(cell));
                // merged cells need the whole grid to be there
                while (!merges.isEmpty() && r.size() < cols) r.add(List.of(Para.of("")));
                copy.add(List.copyOf(r));
            }
            rows = List.copyOf(copy);
            widths = shares(widths, cols);
            fills = tidy(fills == null || fills.size() <= rows.size() ? fills : fills.subList(0, rows.size()));
        }

        public Table(List<List<List<Para>>> rows) {
            this(rows, false, List.of(), List.of());
        }

        public Table(List<List<List<Para>>> rows, boolean header, List<Float> widths, List<List<String>> fills) {
            this(rows, header, widths, fills, List.of());
        }

        /** Cells joined into one: the first one's place, and how many rows and columns it covers. */
        public record Merge(int row, int col, int rows, int cols) {
            public boolean covers(int r, int c) {
                return r >= row && r < row + rows && c >= col && c < col + cols;
            }

            public boolean starts(int r, int c) {
                return r == row && c == col;
            }

            boolean meets(Merge o) {
                return row < o.row + o.rows && o.row < row + rows && col < o.col + o.cols && o.col < col + cols;
            }
        }

        /** The merges that fit the table and don't overlap an earlier one, in reading order. */
        private static List<Merge> fit(List<Merge> in, int rows, int cols) {
            if (in == null || in.isEmpty()) return List.of();
            List<Merge> out = new ArrayList<>();
            for (Merge m : in) {
                if (m.row < 0 || m.col < 0 || m.row >= rows || m.col >= cols) continue;
                Merge cut = new Merge(m.row, m.col, Math.min(m.rows, rows - m.row), Math.min(m.cols, cols - m.col));
                if (cut.rows < 1 || cut.cols < 1 || cut.rows * cut.cols < 2 || out.stream().anyMatch(cut::meets)) continue;
                out.add(cut);
            }
            out.sort(java.util.Comparator.comparingInt(Merge::row).thenComparingInt(Merge::col));
            return List.copyOf(out);
        }

        /** The merged cell covering a place, or null. */
        public Merge merge(int row, int col) {
            for (Merge m : merges) if (m.covers(row, col)) return m;
            return null;
        }

        /** Whether a place is hidden under a merged cell that starts elsewhere. */
        public boolean covered(int row, int col) {
            Merge m = merge(row, col);
            return m != null && !m.starts(row, col);
        }

        /** Widths as shares of 1, rounded; none if they don't fit the table or are all the same anyway. */
        private static List<Float> shares(List<Float> w, int cols) {
            if (w == null || cols == 0 || w.size() != cols) return List.of();
            float sum = 0;
            for (Float f : w) {
                if (f == null || !(f > 0) || f.isInfinite()) return List.of();
                sum += f;
            }
            List<Float> out = new ArrayList<>();
            boolean equal = true;
            for (Float f : w) {
                float share = Math.round(Math.max(0.02f, f / sum) * 1000f) / 1000f;
                if (Math.abs(share - 1f / cols) > 0.006f) equal = false;
                out.add(share);
            }
            return equal ? List.of() : List.copyOf(out);
        }

        private static List<List<String>> tidy(List<List<String>> in) {
            if (in == null) return List.of();
            boolean any = false;
            List<List<String>> out = new ArrayList<>();
            for (List<String> row : in) {
                List<String> r = new ArrayList<>();
                for (String c : row) {
                    String h = Run.hex(c);
                    any |= h != null;
                    r.add(h == null ? "" : h);
                }
                out.add(List.copyOf(r));
            }
            return any ? List.copyOf(out) : List.of();
        }

        /** A cell's background colour, or null. */
        public String fill(int row, int col) {
            if (row >= fills.size() || col >= fills.get(row).size()) return null;
            String f = fills.get(row).get(col);
            return f.isEmpty() ? null : f;
        }

        /** A column's share of the table's width. */
        public float share(int col) {
            return widths.isEmpty() ? 1f / Math.max(1, columns()) : widths.get(col);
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
                sb.append(p.text().replace('\n', ' '));
            }
            return sb.toString();
        }
    }

    record PageBreak() implements Block {
    }

    /** What follows starts at the top of the next column (or page, where there are no columns). */
    record ColumnBreak() implements Block {
    }

    /**
     * From here on the text is in columns, until the next one of these. A document starts with one column.
     *
     * @param count how many, 1 to 4
     * @param gap   the room between two, in points
     * @param line  whether there's a line between them
     */
    record Columns(int count, float gap, boolean line) implements Block {
        public static final float GAP = 36f;
        public static final int MOST = 4;
        public static final Columns ONE = new Columns(1, GAP, false);

        public Columns {
            count = Math.max(1, Math.min(MOST, count));
            gap = count == 1 || !(gap >= 0) ? GAP : Math.round(Math.min(144f, gap) * 4f) / 4f;
            line = line && count > 1;
        }

        /** Each column's width, where the text is {@code width} wide. Everything in the same unit as the gap given. */
        public double width(double width, double gap) {
            return Math.max(width / 12, (width - gap * (count - 1)) / count);
        }

        /**
         * The document with its pictures no wider than the column they're in. EDX Quill shows them so anyway; Word and
         * LibreOffice let a wide one run over its neighbour.
         *
         * @param width the page's width inside its margins, in points
         */
        public static List<Block> fitted(List<Block> body, float width) {
            List<Block> out = new ArrayList<>();
            float room = Float.MAX_VALUE;
            for (Block b : tidy(body)) {
                if (b instanceof Columns c) room = c.count() == 1 ? Float.MAX_VALUE : (float) c.width(width, c.gap()) - 1;
                if (b instanceof Para p && room < Float.MAX_VALUE) {
                    float most = room;
                    List<Run> runs = new ArrayList<>();
                    boolean any = false;
                    for (Run r : p.runs()) {
                        if (r.inline() instanceof Picture pic && pic.width() > most) {
                            any = true;
                            r = new Run(r.text(), r.marks(), r.link(), r.font(), r.size(), r.color(), r.highlight(), pic.sized(most, pic.height() * most / pic.width()), r.comment(), r.change());
                        }
                        runs.add(r);
                    }
                    if (any) b = new Para(p.style(), p.align(), p.level(), runs, p.format(), p.end());
                }
                out.add(b);
            }
            return out;
        }

        /** Takes out the ones that change nothing: twice in a row, the same as before, or at the very end. */
        public static List<Block> tidy(List<Block> body) {
            if (body.stream().noneMatch(Columns.class::isInstance)) return body;
            List<Block> out = new ArrayList<>();
            Columns now = ONE;
            Columns waiting = null;
            for (Block b : body) {
                if (b instanceof Columns c) {
                    waiting = c;
                    continue;
                }
                if (waiting != null && !waiting.equals(now)) out.add(now = waiting);
                waiting = null;
                out.add(b);
            }
            return out;
        }
    }

    /** A line across the page. */
    record Rule() implements Block {
    }

    /** A table of contents, made from the document's headings wherever it's shown. */
    record Contents() implements Block {
    }
}
