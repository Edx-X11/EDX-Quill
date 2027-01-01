package io.github.edxx11.quill.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A whole document: its settings and its body. Immutable; editing happens in the editor and produces a new Doc.
 */
public record Doc(Meta meta, List<Block> body) {

    public Doc {
        meta = meta == null ? Meta.DEFAULT : meta;
        body = body == null || body.isEmpty() ? List.of(Block.Para.of("")) : List.copyOf(body);
    }

    public static Doc empty() {
        return new Doc(Meta.DEFAULT, List.of());
    }

    public static Doc ofText(String text) {
        List<Block> body = new ArrayList<>();
        for (String line : text.split("\r\n|\r|\n", -1)) body.add(Block.Para.of(line));
        return new Doc(Meta.DEFAULT, body);
    }

    /** Page size names Word understands; sizes are in twentieths of a point. */
    public enum PageSize {
        A4("A4 (210 × 297 mm)", 11906, 16838), LETTER("Letter (8.5 × 11 in)", 12240, 15840),
        A3("A3 (297 × 420 mm)", 16838, 23811), A5("A5 (148 × 210 mm)", 8391, 11906),
        B5("B5 (176 × 250 mm)", 9978, 14173), LEGAL("Legal (8.5 × 14 in)", 12240, 20160),
        TABLOID("Tabloid (11 × 17 in)", 15840, 24480), EXECUTIVE("Executive (7.25 × 10.5 in)", 10440, 15120);

        public final String label;

        public final int widthTwips;
        public final int heightTwips;

        PageSize(String label, int w, int h) {
            this.label = label;
            widthTwips = w;
            heightTwips = h;
        }

        /** The size nearest to {@code w} by {@code h} twips, whichever way round. */
        public static PageSize nearest(int w, int h) {
            int a = Math.min(w, h);
            int b = Math.max(w, h);
            PageSize best = A4;
            long least = Long.MAX_VALUE;
            for (PageSize s : values()) {
                long d = Math.abs((long) s.widthTwips - a) + Math.abs((long) s.heightTwips - b);
                if (d < least) {
                    least = d;
                    best = s;
                }
            }
            return best;
        }
    }

    /**
     * How the page is laid out beyond its size.
     *
     * @param top    top margin in twips, or -1 for the same as {@link Meta#marginTwips}; likewise right and bottom
     * @param header text at the top of every page. Tabs split it into left, centre and right; {page}, {pages},
     *               {title} and {date} are filled in
     * @param footer the same, at the foot of every page
     */
    public record Page(boolean landscape, int top, int right, int bottom, String header, String footer) {
        /** Page numbers in the middle of the foot. */
        public static final String PAGE_NUMBERS = "\t{page}";
        public static final Page DEFAULT = new Page(false, -1, -1, -1, "", PAGE_NUMBERS);

        public Page {
            top = margin(top);
            right = margin(right);
            bottom = margin(bottom);
            header = line(header);
            footer = line(footer);
        }

        private static int margin(int m) {
            return m < 0 ? -1 : Math.min(5760, m);
        }

        private static String line(String s) {
            if (s == null) return "";
            String t = s.replace("\r", "").replace('\n', ' ');
            while (t.endsWith("\t")) t = t.substring(0, t.length() - 1);
            return t.isBlank() ? "" : t;
        }
    }

    /**
     * Document settings.
     *
     * @param marginTwips the left margin (and the others, unless {@code page} says otherwise), in twentieths of a
     *                    point (1440 = one inch)
     * @param tracking    whether what's typed and deleted is kept as tracked changes
     */
    public record Meta(String title, String author, PageSize pageSize, int marginTwips, Page page, boolean tracking) {
        public static final Meta DEFAULT = new Meta("", "", PageSize.A4, 1440);

        public Meta {
            title = title == null ? "" : title;
            author = author == null ? "" : author;
            pageSize = pageSize == null ? PageSize.A4 : pageSize;
            marginTwips = Math.max(0, Math.min(5760, marginTwips));
            page = page == null ? Page.DEFAULT : page;
            // a margin that's the same as the left one needs no saying
            if (page.top() == marginTwips || page.right() == marginTwips || page.bottom() == marginTwips) {
                page = new Page(page.landscape(), page.top() == marginTwips ? -1 : page.top(), page.right() == marginTwips ? -1 : page.right(),
                        page.bottom() == marginTwips ? -1 : page.bottom(), page.header(), page.footer());
            }
        }

        public Meta(String title, String author, PageSize pageSize, int marginTwips, Page page) {
            this(title, author, pageSize, marginTwips, page, false);
        }

        public Meta(String title, String author, PageSize pageSize, int marginTwips) {
            this(title, author, pageSize, marginTwips, Page.DEFAULT);
        }

        public Meta withTitle(String t) {
            return new Meta(t, author, pageSize, marginTwips, page, tracking);
        }

        public Meta withPage(Page p) {
            return new Meta(title, author, pageSize, marginTwips, p, tracking);
        }

        public Meta withTracking(boolean on) {
            return new Meta(title, author, pageSize, marginTwips, page, on);
        }

        public int widthTwips() {
            return page.landscape() ? pageSize.heightTwips : pageSize.widthTwips;
        }

        public int heightTwips() {
            return page.landscape() ? pageSize.widthTwips : pageSize.heightTwips;
        }

        public int top() {
            return page.top() < 0 ? marginTwips : page.top();
        }

        public int right() {
            return page.right() < 0 ? marginTwips : page.right();
        }

        public int bottom() {
            return page.bottom() < 0 ? marginTwips : page.bottom();
        }
    }

    /** Header or footer text for one page, split into left, centre and right. */
    public static String[] pageLine(String line, Meta meta, String pageNo, String pages) {
        String[] parts = line.split("\t", 3);
        String[] out = {"", "", ""};
        for (int i = 0; i < parts.length; i++) {
            out[i] = parts[i].replace("{pages}", pages).replace("{page}", pageNo).replace("{title}", meta.title())
                    .replace("{date}", java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG)));
        }
        return out;
    }

    /** Every paragraph in the document, those in table cells too, in order. */
    public List<Block.Para> paragraphs() {
        List<Block.Para> out = new ArrayList<>();
        for (Block b : body) {
            if (b instanceof Block.Para p) out.add(p);
            else if (b instanceof Block.Table t) for (var row : t.rows()) for (var cell : row) out.addAll(cell);
        }
        return out;
    }

    /** The headings (with the title left out), as {level, text}: what a table of contents lists. */
    public List<Block.Para> headings() {
        List<Block.Para> out = new ArrayList<>();
        for (Block b : body) if (b instanceof Block.Para p && p.style().outlineLevel() > 0 && !p.text().isBlank()) out.add(p);
        return out;
    }

    /** Every paragraph's text, one per line, with table cells separated by tabs. */
    public String plainText() {
        StringBuilder sb = new StringBuilder();
        for (Block b : body) {
            switch (b) {
                case Block.Para p -> sb.append(p.text()).append('\n');
                case Block.Table t -> {
                    for (var row : t.rows()) {
                        List<String> cells = new ArrayList<>();
                        for (var cell : row) cells.add(Block.Table.cellText(cell));
                        sb.append(String.join("\t", cells)).append('\n');
                    }
                }
                case Block.PageBreak pb -> sb.append('\f').append('\n');
                case Block.Columns c -> {
                }
                case Block.ColumnBreak c -> {
                }
                case Block.Rule r -> sb.append("----------\n");
                case Block.Contents c -> {
                    for (Block.Para h : headings()) sb.append("  ".repeat(h.style().outlineLevel() - 1)).append(h.text()).append('\n');
                }
            }
        }
        return sb.toString();
    }

    /** Whether any changes are waiting for a decision. */
    public boolean changed() {
        for (Block.Para p : paragraphs()) {
            if (p.end() != null) return true;
            for (Run r : p.runs()) if (r.change() != null) return true;
        }
        return false;
    }

    /** The tracked changes, in order. Neighbouring ones of the same kind by the same person count as one. */
    public List<Change> changes() {
        List<Change> out = new ArrayList<>();
        Change last = null;
        for (Block b : body) {
            if (b instanceof Block.Para p) {
                last = count(List.of(p), last, out);
                continue;
            }
            if (b instanceof Block.Table t) for (var row : t.rows()) for (var cell : row) count(cell, null, out);
            last = null;
        }
        return out;
    }

    private static Change count(List<Block.Para> paras, Change last, List<Change> out) {
        for (Block.Para p : paras) {
            for (Run r : p.runs()) {
                if (r.change() != null && !r.change().like(last)) out.add(r.change());
                last = r.change();
            }
            if (p.end() != null && !p.end().like(last)) out.add(p.end());
            last = p.end();
        }
        return last;
    }

    /** The document with every tracked change decided: all accepted, or all rejected. */
    public Doc settled(boolean accept) {
        return changed() ? new Doc(meta, settle(body, accept)) : this;
    }

    /** These blocks with their tracked changes decided. Where a paragraph's end goes, the next one joins on. */
    public static List<Block> settle(List<? extends Block> in, boolean accept) {
        List<Block> out = new ArrayList<>();
        Block.Para open = null;   // a paragraph whose end went
        for (Block b : in) {
            if (!(b instanceof Block.Para p)) {
                if (open != null && !open.runs().isEmpty()) out.add(open);
                open = null;
                out.add(b instanceof Block.Table t && new Doc(null, List.of(t)).changed() ? settle(t, accept) : b);
                continue;
            }
            List<Run> runs = new ArrayList<>();
            if (open != null) runs.addAll(open.runs());
            for (Run r : p.runs()) if (r.change() == null || !r.change().goes(accept)) runs.add(r.withChange(null));
            // the words that were there first say what the paragraph looks like
            Block.Para made = (open != null && !open.runs().isEmpty() ? open : p).with(runs, null);
            open = p.end() != null && p.end().goes(accept) ? made : null;
            if (open == null) out.add(made);
        }
        if (open != null && (!open.runs().isEmpty() || out.isEmpty())) out.add(open);
        return out;
    }

    private static Block.Table settle(Block.Table t, boolean accept) {
        List<List<List<Block.Para>>> rows = new ArrayList<>();
        for (var row : t.rows()) {
            List<List<Block.Para>> cells = new ArrayList<>();
            for (var cell : row) cells.add(settle(cell, accept).stream().map(b -> (Block.Para) b).toList());
            rows.add(cells);
        }
        return new Block.Table(rows, t.header(), t.widths(), t.fills(), t.merges());
    }

    /** Words in the document, counting table cells. */
    public int wordCount() {
        int n = 0;
        for (String w : plainText().split("\\s+")) if (!w.isBlank()) n++;
        return n;
    }
}
