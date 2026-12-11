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
        A4(11906, 16838), LETTER(12240, 15840);

        public final int widthTwips;
        public final int heightTwips;

        PageSize(int w, int h) {
            widthTwips = w;
            heightTwips = h;
        }
    }

    /**
     * Document settings.
     *
     * @param marginTwips all four page margins, in twentieths of a point (1440 = one inch)
     */
    public record Meta(String title, String author, PageSize pageSize, int marginTwips) {
        public static final Meta DEFAULT = new Meta("", "", PageSize.A4, 1440);

        public Meta {
            title = title == null ? "" : title;
            author = author == null ? "" : author;
            pageSize = pageSize == null ? PageSize.A4 : pageSize;
            marginTwips = Math.max(0, Math.min(5760, marginTwips));
        }

        public Meta withTitle(String t) {
            return new Meta(t, author, pageSize, marginTwips);
        }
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
            }
        }
        return sb.toString();
    }

    /** Words in the document, counting table cells. */
    public int wordCount() {
        int n = 0;
        for (String w : plainText().split("\\s+")) if (!w.isBlank()) n++;
        return n;
    }
}
