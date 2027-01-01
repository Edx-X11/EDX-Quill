package io.github.edxx11.quill.math;

import java.util.List;

/** A piece of an equation. An equation is a tree of these, whichever format it came from. */
public sealed interface Node {

    /** How letters look: AUTO is slanted for letters and upright for the rest. NAME is a function's name, like sin. */
    enum Look { AUTO, UPRIGHT, BOLD, TEXT, NAME }

    /** One after the other. */
    record Row(List<Node> items) implements Node {
        public Row {
            items = List.copyOf(items);
        }

        public static Row of(Node... items) {
            return new Row(List.of(items));
        }
    }

    /** A letter, a number, a sign, or some words. */
    record Sym(String text, Look look) implements Node {
        public static Sym of(String text) {
            return new Sym(text, Look.AUTO);
        }
    }

    /** One thing over another; without the line it's a binomial. */
    record Frac(Node over, Node under, boolean line) implements Node {
    }

    /** Raised and lowered text beside something. Either may be null. */
    record Script(Node base, Node sub, Node sup) implements Node {
    }

    /** A root; {@code degree} is null for a square root. */
    record Root(Node body, Node degree) implements Node {
    }

    /** A sum, product or integral sign with its limits (either may be null). What it's of comes after it in the row. */
    record Big(String sign, Node from, Node to, boolean stacked) implements Node {
    }

    /** Brackets that grow with what's in them. Either side may be "". Parts have a line between them. */
    record Fence(String open, String close, List<Node> parts) implements Node {
        public Fence {
            parts = List.copyOf(parts);
        }
    }

    /** Something drawn over (or under) the whole of something: ^ ~ . .. → ‾ _ ⏞ ⏟ */
    record Accent(Node base, String mark) implements Node {
    }

    /** Small text right above or below something, as in lim. Either may be null. */
    record Limits(Node base, Node under, Node over) implements Node {
    }

    /** Rows and columns. {@code lines} is for equations under each other, which line up at each &. */
    record Grid(List<List<Node>> rows, boolean lines) implements Node {
        public Grid {
            rows = rows.stream().map(List::copyOf).toList();
        }

        public int columns() {
            return rows.stream().mapToInt(List::size).max().orElse(0);
        }
    }

    /** A gap, in ems. */
    record Space(float em) implements Node {
    }

    Row EMPTY = new Row(List.of());

    static boolean empty(Node n) {
        return n == null || n instanceof Row r && r.items().isEmpty();
    }

    /** A row with one thing in it is that thing. */
    static Node row(List<Node> items) {
        return items.size() == 1 ? items.getFirst() : new Row(items);
    }

    static List<Node> items(Node n) {
        return n == null ? List.of() : n instanceof Row r ? r.items() : List.of(n);
    }
}
