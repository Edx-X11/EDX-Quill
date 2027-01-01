package io.github.edxx11.quill.math;

import io.github.edxx11.quill.math.Node.Accent;
import io.github.edxx11.quill.math.Node.Big;
import io.github.edxx11.quill.math.Node.Fence;
import io.github.edxx11.quill.math.Node.Frac;
import io.github.edxx11.quill.math.Node.Grid;
import io.github.edxx11.quill.math.Node.Limits;
import io.github.edxx11.quill.math.Node.Look;
import io.github.edxx11.quill.math.Node.Root;
import io.github.edxx11.quill.math.Node.Row;
import io.github.edxx11.quill.math.Node.Script;
import io.github.edxx11.quill.math.Node.Space;
import io.github.edxx11.quill.math.Node.Sym;

import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Sets an equation in type: works out where each letter, line and bracket goes, and draws them. The proportions follow
 * the rules in Donald Knuth's TeXbook (appendix G), simplified. Brackets, roots and the like are drawn as shapes, so
 * they can be any size in any font.
 */
public final class Setting {

    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    /** Fonts made for mathematics, best first: Word's, the Mac's, then the ones Linux has. */
    private static final String[] FONTS = {"Cambria Math", "STIX Two Math", "STIXTwoMath", "XITS Math", "Libertinus Math", "TeX Gyre Termes Math", "Latin Modern Math", "STIXGeneral", "DejaVu Math TeX Gyre", "Noto Sans Math"};
    private static Font face;

    /** Something with a size that can be drawn. Sizes are from its left end on the line the letters stand on. */
    private static final class Box {
        final double w;
        final double up;
        final double down;
        final Ink ink;
        /** True for a single letter: what's raised beside it sits at the usual height. */
        boolean letter;
        /** How far its top leans out to the right. */
        double lean;

        Box(double w, double up, double down, Ink ink) {
            this.w = w;
            this.up = up;
            this.down = down;
            this.ink = ink;
        }

        void ink(Graphics2D g, double x, double y) {
            if (ink != null) ink.draw(g, x, y);
        }
    }

    private interface Ink {
        void draw(Graphics2D g, double x, double y);
    }

    private final boolean hints;
    private final Box all;
    private int depth;

    /**
     * @param size    of the letters, in pixels
     * @param display whether it has a line of its own, where sums and fractions are set larger
     * @param hints   whether to draw a box where something is still missing
     */
    public Setting(Node n, float size, boolean display, boolean hints) {
        this.hints = hints;
        all = set(n, size, display, 0);
    }

    public double width() {
        return all.w;
    }

    public double ascent() {
        return all.up;
    }

    public double descent() {
        return all.down;
    }

    /** Draws it in the current colour, standing on {@code y}. */
    public void draw(Graphics2D g, double x, double y) {
        if (all.ink != null) all.ink.draw(g, x, y);
    }

    // ------------------------------------------------------------------------------------------ letters

    private static synchronized Font face() {
        if (face == null) {
            Set<String> have = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            have.addAll(List.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            String pick = Font.SERIF;
            for (String f : FONTS) {
                if (have.contains(f)) {
                    pick = f;
                    break;
                }
            }
            face = new Font(pick, Font.PLAIN, 1);
        }
        return face;
    }

    private static final Map<Integer, Font> SPARE = new HashMap<>();

    /** The mathematics font, or one that has the character if it doesn't. */
    private static synchronized Font with(int c) {
        Font f = face();
        if (f.canDisplay(c)) return f;
        return SPARE.computeIfAbsent(c, k -> {
            Font serif = new Font(Font.SERIF, Font.PLAIN, 1);
            if (serif.canDisplay(k)) return serif;
            for (Font x : GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts()) if (x.canDisplay(k)) return x.deriveFont(1f);
            return serif;
        });
    }

    private static Box letters(String s, Look look, float size) {
        StringBuilder b = new StringBuilder();
        int style = look == Look.BOLD ? Font.BOLD : Font.PLAIN;
        boolean slant = false;
        int first = s.isEmpty() ? ' ' : s.codePointAt(0);
        if (look == Look.AUTO) {
            for (int c : s.codePoints().toArray()) {
                int to = Signs.slanted(c);
                if (to != c && !face().canDisplay(to)) {
                    slant = true;
                    to = c;
                }
                b.appendCodePoint(to);
            }
        } else b.append(s);
        String t = b.toString();
        Font f = with(t.isEmpty() ? ' ' : t.codePointAt(0)).deriveFont(style | (slant ? Font.ITALIC : 0), size);
        for (int c : t.codePoints().toArray()) if (!f.canDisplay(c)) f = with(c).deriveFont(style, size);
        GlyphVector v = f.createGlyphVector(FRC, t);
        Rectangle2D ink = v.getVisualBounds();
        double w = v.getLogicalBounds().getWidth();
        Font font = f;
        Box x = new Box(w, Math.max(0, -ink.getMinY()), Math.max(0, ink.getMaxY()), (g, px, py) -> {
            g.setFont(font);
            g.drawString(t, (float) px, (float) py);
        });
        x.letter = s.codePointCount(0, s.length()) == 1 && Character.isLetterOrDigit(first) || look == Look.NAME || look == Look.UPRIGHT || Character.isDigit(first);
        x.lean = Math.max(0, ink.getMaxX() - w);
        return x;
    }

    // ------------------------------------------------------------------------------------------ measures

    private static double line(double size) {
        return Math.max(0.6, size * 0.05);
    }

    /** How far the middle of a + is above the line the letters stand on. */
    private static final Map<Float, Double> MIDDLE = new HashMap<>();

    private static synchronized double middle(float size) {
        return MIDDLE.computeIfAbsent(size, s -> {
            Rectangle2D r = with('+').deriveFont(s).createGlyphVector(FRC, "+").getVisualBounds();
            return -r.getCenterY();
        });
    }

    private static float smaller(float size, int level) {
        return level == 0 ? size * 0.72f : level == 1 ? size * 0.78f : size;
    }

    private static Box nothing() {
        return new Box(0, 0, 0, null);
    }

    private static Box stroke(double w, double up, double down, double thick, Path2D p) {
        return new Box(w, up, down, (g, x, y) -> {
            Path2D here = new Path2D.Double(p);
            here.transform(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
            g.fill(new BasicStroke((float) thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(here));
        });
    }

    // ------------------------------------------------------------------------------------------ setting

    private Box set(Node n, float size, boolean big, int level) {
        if (++depth > 400) {
            depth--;
            return letters("…", Look.TEXT, size);
        }
        try {
            return switch (n) {
                case null -> nothing();
                case Row r -> row(r.items(), size, big, level);
                case Sym s -> s.look() == Look.AUTO && "()[]{}|".contains(s.text()) ? letters(s.text(), Look.UPRIGHT, size) : letters(s.text(), s.look(), size);
                case Space s -> new Box(s.em() * size, 0, 0, null);
                case Frac f -> frac(f, size, big, level);
                case Script s -> script(s, size, big, level);
                case Root r -> root(r, size, big, level);
                case Big g -> big(g, size, big, level);
                case Fence f -> fence(f, size, big, level);
                case Accent a -> accent(a, size, big, level);
                case Limits l -> limits(set(l.base(), size, big, level), need(l.under(), smaller(size, level), level + 1), need(l.over(), smaller(size, level), level + 1), size);
                case Grid g -> grid(g, size, level);
            };
        } finally {
            depth--;
        }
    }

    /** Like set, but something has to be there. */
    private Box need(Node n, float size, int level) {
        return n == null ? null : Node.empty(n) ? hole(size) : set(n, size, false, level);
    }

    private Box hole(float size) {
        if (!hints) return new Box(size * 0.3, size * 0.5, 0, null);
        double s = size * 0.55;
        return new Box(s + size * 0.1, s, size * 0.05, (g, x, y) -> {
            BasicStroke dots = new BasicStroke(Math.max(0.8f, size * 0.04f), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[]{size * 0.12f, size * 0.09f}, 0);
            g.fill(dots.createStrokedShape(new Rectangle2D.Double(x + size * 0.05, y - s, s, s + size * 0.05)));
        });
    }

    private static Signs.Kind kind(Node n) {
        return switch (n) {
            case Sym s -> s.look() == Look.NAME ? Signs.Kind.BIG : s.look() == Look.AUTO || s.look() == Look.BOLD ? Signs.kind(s.text()) : Signs.Kind.ORD;
            case Big b -> Signs.Kind.BIG;
            case Script s -> Node.empty(s.base()) ? Signs.Kind.ORD : kind(s.base());
            case Limits l -> kind(l.base());
            case null, default -> Signs.Kind.ORD;
        };
    }

    /** The gap between two neighbours, in eighteenths of an em. */
    private static int gap(Signs.Kind a, Signs.Kind b, boolean small) {
        if (a == null) return 0;
        int g = switch (a) {
            case ORD, CLOSE -> switch (b) {
                case BIG -> 3;
                case BIN -> -4;
                case REL -> -5;
                default -> 0;
            };
            case BIG -> switch (b) {
                case ORD, BIG -> 3;
                case REL -> -5;
                default -> 0;
            };
            case BIN -> -4;
            case REL -> b == Signs.Kind.REL || b == Signs.Kind.CLOSE ? 0 : -5;
            case OPEN -> 0;
            case PUNCT -> -3;
        };
        // the negative ones go away where the letters are small
        return g < 0 ? small ? 0 : -g : g;
    }

    private Box row(List<Node> items, float size, boolean big, int level) {
        List<Box> boxes = new ArrayList<>();
        List<Double> xs = new ArrayList<>();
        double x = 0;
        double up = 0;
        double down = 0;
        Signs.Kind last = null;
        for (int i = 0; i < items.size(); i++) {
            Node n = items.get(i);
            Box b = set(n, size, big, level);
            if (n instanceof Space) {
                x += b.w;
                continue;
            }
            Signs.Kind k = kind(n);
            // a minus at the start, or after another sign, belongs to what follows it
            if (k == Signs.Kind.BIN && (last == null || last == Signs.Kind.BIN || last == Signs.Kind.REL || last == Signs.Kind.OPEN || last == Signs.Kind.PUNCT || last == Signs.Kind.BIG || i == items.size() - 1)) k = Signs.Kind.ORD;
            x += gap(last, k, level > 0) * size / 18.0;
            last = k;
            boxes.add(b);
            xs.add(x);
            x += b.w;
            up = Math.max(up, b.up);
            down = Math.max(down, b.down);
        }
        Box out = new Box(Math.max(0, x), up, down, (g, px, py) -> {
            for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).ink != null) boxes.get(i).ink.draw(g, px + xs.get(i), py);
        });
        if (boxes.size() == 1) {
            out.letter = boxes.getFirst().letter;
            out.lean = boxes.getFirst().lean;
        }
        return out;
    }

    private Box frac(Frac f, float size, boolean big, int level) {
        float s = big ? size : smaller(size, level);
        int l = big ? level : level + 1;
        Box a = need(f.over() == null ? Node.EMPTY : f.over(), s, l);
        Box b = need(f.under() == null ? Node.EMPTY : f.under(), s, l);
        double rule = line(size);
        double mid = middle(size);
        double room = size * (big ? 0.16 : 0.1);
        double w = Math.max(a.w, b.w) + size * 0.16;
        double side = size * 0.08;
        double ya = mid + rule / 2 + room + a.down;
        double yb = -mid + rule / 2 + room + b.up;
        boolean bar = f.line();
        return new Box(w + 2 * side, ya + a.up, yb + b.down, (g, x, y) -> {
            a.ink(g, x + side + (w - a.w) / 2, y - ya);
            b.ink(g, x + side + (w - b.w) / 2, y + yb);
            if (bar) g.fill(new Rectangle2D.Double(x + side, y - mid - rule / 2, w, rule));
        });
    }

    private Box script(Script s, float size, boolean big, int level) {
        return beside(set(s.base(), size, big, level), need(s.sub(), smaller(size, level), level + 1), need(s.sup(), smaller(size, level), level + 1), size, 0);
    }

    private static Box beside(Box base, Box sub, Box sup, float size, double tuck) {
        double raise = 0;
        double lower = 0;
        if (sup != null) raise = Math.max(size * 0.4, Math.max(base.letter ? 0 : base.up - size * 0.3, sup.down + size * 0.25));
        if (sub != null) lower = Math.max(size * (sup == null ? 0.16 : 0.24), Math.max(base.letter ? 0 : base.down + size * 0.12, sub.up - size * 0.36));
        if (sub != null && sup != null) {
            double between = raise - sup.down - (sub.up - lower);
            if (between < size * 0.14) lower += size * 0.14 - between;
        }
        double r = raise;
        double l = lower;
        double xs = base.w + Math.max(base.lean, sup != null ? size * 0.04 : 0);
        double xl = base.w - tuck + size * 0.02;
        double w = Math.max(base.w, Math.max(sup == null ? 0 : xs + sup.w, sub == null ? 0 : xl + sub.w)) + size * 0.04;
        return new Box(w, Math.max(base.up, sup == null ? 0 : r + sup.up), Math.max(base.down, sub == null ? 0 : l + sub.down), (g, x, y) -> {
            base.ink(g, x, y);
            if (sup != null) sup.ink(g, x + xs, y - r);
            if (sub != null) sub.ink(g, x + xl, y + l);
        });
    }

    private static Box limits(Box base, Box under, Box over, float size) {
        double w = Math.max(base.w, Math.max(under == null ? 0 : under.w, over == null ? 0 : over.w));
        double room = size * 0.14;
        double yo = over == null ? 0 : base.up + room + over.down;
        double yu = under == null ? 0 : base.down + room + under.up;
        return new Box(w, over == null ? base.up : yo + over.up, under == null ? base.down : yu + under.down, (g, x, y) -> {
            base.ink(g, x + (w - base.w) / 2, y);
            if (over != null) over.ink(g, x + (w - over.w) / 2, y - yo);
            if (under != null) under.ink(g, x + (w - under.w) / 2, y + yu);
        });
    }

    private Box big(Big b, float size, boolean big, int level) {
        boolean integral = "∫∬∭∮".contains(b.sign());
        // as tall as it should be, whatever the font's own idea is
        double want = size * (integral ? big ? 2.2 : 1.35 : big ? 1.4 : 1.02);
        Rectangle2D own = with(b.sign().codePointAt(0)).deriveFont(size).createGlyphVector(FRC, b.sign()).getVisualBounds();
        float s = (float) (size * want / Math.max(1, own.getHeight()));
        Box sign = letters(b.sign(), Look.UPRIGHT, s);
        double drop = (sign.up - sign.down) / 2 - middle(size);
        double lean = sign.lean;
        Box centred = new Box(sign.w, sign.up - drop, sign.down + drop, (g, x, y) -> sign.ink(g, x, y + drop));
        centred.lean = lean;
        Box from = need(b.from(), smaller(size, level), level + 1);
        Box to = need(b.to(), smaller(size, level), level + 1);
        if (from == null && to == null) return centred;
        if (b.stacked() && big) return limits(centred, from, to, size);
        return beside(centred, from, to, size, integral ? size * (big ? 0.35 : 0.2) : 0);
    }

    private Box root(Root r, float size, boolean big, int level) {
        Box in = need(r.body() == null ? Node.EMPTY : r.body(), size, level);
        if (big && !Node.empty(r.body())) in = set(r.body(), size, true, level);
        Box body = in;
        double rule = line(size);
        double up = Math.max(body.up, size * 0.5) + size * 0.12 + rule;
        double down = Math.max(body.down, size * 0.06);
        double h = up + down;
        double w = size * 0.5 + Math.min(size * 0.3, h * 0.06);
        Box degree = r.degree() == null ? null : need(r.degree(), size * 0.55f, level + 2);
        double before = degree == null ? 0 : Math.max(0, degree.w - w * 0.42);
        double lift = degree == null ? 0 : -down + h * 0.55 + degree.down;
        double top = -up + rule / 2;
        double foot = down - rule / 2;
        return new Box(before + w + body.w + size * 0.08, Math.max(up, degree == null ? 0 : lift + degree.up), down, (g, x, y) -> {
            double x0 = x + before;
            Path2D thin = new Path2D.Double();
            thin.moveTo(x0 + size * 0.04, y + foot - h * 0.42);
            thin.lineTo(x0 + w * 0.26, y + foot - h * 0.5);
            thin.moveTo(x0 + w * 0.5, y + foot);
            thin.lineTo(x0 + w * 0.94, y + top);
            thin.lineTo(x0 + w + body.w + size * 0.06, y + top);
            g.fill(new BasicStroke((float) rule, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER).createStrokedShape(thin));
            Path2D thick = new Path2D.Double();
            thick.moveTo(x0 + w * 0.24, y + foot - h * 0.5);
            thick.lineTo(x0 + w * 0.5, y + foot);
            g.fill(new BasicStroke((float) (rule * 2), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER).createStrokedShape(thick));
            body.ink(g, x0 + w, y);
            if (degree != null) degree.ink(g, x + Math.max(0, w * 0.42 - degree.w), y - lift);
        });
    }

    private Box fence(Fence f, float size, boolean big, int level) {
        List<Box> parts = new ArrayList<>();
        for (Node p : f.parts()) parts.add(Node.empty(p) ? hole(size) : set(p, size, big, level));
        double mid = middle(size);
        double reach = size * 0.42;   // from the middle, up and down
        for (Box b : parts) reach = Math.max(reach, Math.max(b.up - mid, b.down + mid));
        reach += size * 0.06;
        List<Box> all = new ArrayList<>();
        all.add(bracket(f.open(), reach, mid, size, true));
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                all.add(new Box(size * 0.1, 0, 0, null));
                all.add(bracket("|", reach, mid, size, true));
                all.add(new Box(size * 0.1, 0, 0, null));
            }
            all.add(parts.get(i));
        }
        all.add(bracket(f.close(), reach, mid, size, false));
        double w = 0;
        double up = 0;
        double down = 0;
        for (Box b : all) {
            w += b.w;
            up = Math.max(up, b.up);
            down = Math.max(down, b.down);
        }
        return new Box(w, up, down, (g, x, y) -> {
            double at = x;
            for (Box b : all) {
                b.ink(g, at, y);
                at += b.w;
            }
        });
    }

    /** A bracket that reaches so far up and down from the middle. */
    private static Box bracket(String c, double reach, double mid, float size, boolean left) {
        if (c.isEmpty()) return new Box(size * 0.06, 0, 0, null);
        double rule = line(size) * 1.1;
        double t = -mid - reach;
        double b = -mid + reach;
        double h = 2 * reach;
        double pad = size * 0.07;
        Path2D p = new Path2D.Double();
        double w;
        switch (c) {
            case "(", ")" -> {
                w = Math.min(size * 0.55, size * 0.2 + h * 0.07);
                // a crescent: thin at the ends, thicker in the middle
                double far = pad;
                double near = pad + w;
                double fat = Math.min(size * 0.13, rule + h * 0.015);
                double m = -mid;
                p.moveTo(near, t);
                p.curveTo(near - w * 0.75, t + h * 0.16, far, t + h * 0.32, far, m);
                p.curveTo(far, b - h * 0.32, near - w * 0.75, b - h * 0.16, near, b);
                p.lineTo(near, b - rule * 0.5);
                p.curveTo(near - w * 0.55, b - h * 0.18, far + fat, b - h * 0.34, far + fat, m);
                p.curveTo(far + fat, t + h * 0.34, near - w * 0.55, t + h * 0.18, near, t + rule * 0.5);
                p.closePath();
                double all = w + pad * 1.6;
                if (c.equals(")")) p.transform(new java.awt.geom.AffineTransform(-1, 0, 0, 1, all, 0));
                return new Box(all, -t, b, (g, x, y) -> {
                    Path2D here = new Path2D.Double(p);
                    here.transform(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
                    g.fill(here);
                });
            }
            case "[", "]", "⌊", "⌋", "⌈", "⌉" -> {
                w = size * 0.2;
                double spine = "[⌊⌈".contains(c) ? pad * 1.5 : pad + w;
                double tip = "[⌊⌈".contains(c) ? pad * 1.5 + w : pad;
                boolean top = "[]⌈⌉".contains(c);
                boolean foot = "[]⌊⌋".contains(c);
                if (top) {
                    p.moveTo(tip, t);
                    p.lineTo(spine, t);
                } else p.moveTo(spine, t);
                p.lineTo(spine, b);
                if (foot) p.lineTo(tip, b);
                Path2D q = p;
                return new Box(w + pad * 2.5, -t, b, (g, x, y) -> {
                    Path2D here = new Path2D.Double(q);
                    here.transform(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
                    g.fill(new BasicStroke((float) rule, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER).createStrokedShape(here));
                });
            }
            case "{", "}" -> {
                w = Math.min(size * 0.5, size * 0.26 + h * 0.03);
                double m = -mid;
                double x1 = pad + w;
                double xm = pad + w * 0.5;
                double x0 = pad;
                double bend = Math.min(h * 0.25, size * 0.5);
                p.moveTo(x1, t);
                p.curveTo(xm, t, xm, t + bend * 0.3, xm, t + bend);
                p.lineTo(xm, m - bend * 0.9);
                p.curveTo(xm, m - bend * 0.25, xm, m, x0, m);
                p.curveTo(xm, m, xm, m + bend * 0.25, xm, m + bend * 0.9);
                p.lineTo(xm, b - bend);
                p.curveTo(xm, b - bend * 0.3, xm, b, x1, b);
                double all = w + pad * 2;
                if (c.equals("}")) p.transform(new java.awt.geom.AffineTransform(-1, 0, 0, 1, all, 0));
                return stroke(all, -t, b, rule * 1.15, p);
            }
            case "|", "‖", "∣" -> {
                p.moveTo(pad * 1.5, t);
                p.lineTo(pad * 1.5, b);
                double all = pad * 3;
                if (c.equals("‖")) {
                    p.moveTo(pad * 1.5 + size * 0.16, t);
                    p.lineTo(pad * 1.5 + size * 0.16, b);
                    all += size * 0.16;
                }
                return stroke(all, -t, b, rule, p);
            }
            case "⟨", "⟩" -> {
                w = Math.min(size * 0.5, size * 0.22 + h * 0.06);
                p.moveTo(pad + w, t);
                p.lineTo(pad, -mid);
                p.lineTo(pad + w, b);
                double all = w + pad * 2;
                if (c.equals("⟩")) p.transform(new java.awt.geom.AffineTransform(-1, 0, 0, 1, all, 0));
                return stroke(all, -t, b, rule, p);
            }
            default -> {
                // something else (an arrow, a slash): as big as the font will make it
                Box own = letters(c, Look.UPRIGHT, size);
                float s = (float) Math.min(size * 4, size * h / Math.max(1, own.up + own.down));
                Box tall = letters(c, Look.UPRIGHT, Math.max(size, s));
                double drop = (tall.up - tall.down) / 2 - mid;
                return new Box(tall.w, tall.up - drop, tall.down + drop, (g, x, y) -> tall.ink(g, x, y + drop));
            }
        }
    }

    private Box accent(Accent a, float size, boolean big, int level) {
        Box b = Node.empty(a.base()) ? hole(size) : set(a.base(), size, big, level);
        double rule = line(size);
        double room = size * 0.1;
        double high = size * 0.2;
        boolean one = b.letter && b.w < size * 0.95;
        double shift = one ? size * 0.08 : 0;   // slanted letters lean to the right
        double w = one ? Math.min(Math.max(b.w * 0.8, size * 0.34), size * 0.5) : b.w;
        double x0 = (b.w - w) / 2 + shift;
        double top = -b.up - room;
        Path2D p = new Path2D.Double();
        switch (a.mark()) {
            case "_" -> {
                double y = b.down + room;
                p.moveTo(0, y);
                p.lineTo(b.w, y);
                return over(b, stroke(b.w, 0, y + rule, rule, p));
            }
            case "‾" -> {
                p.moveTo(x0, top);
                p.lineTo(x0 + w, top);
                return over(b, stroke(b.w, -top + rule, 0, rule, p));
            }
            case "^" -> {
                double hh = one ? high * 0.8 : high;
                double side = one ? w * 0.12 : 0;
                p.moveTo(x0 + side, top);
                p.lineTo(x0 + w / 2, top - hh);
                p.lineTo(x0 + w - side, top);
                return over(b, stroke(b.w, -top + hh + rule, 0, rule, p));
            }
            case "ˇ" -> {
                p.moveTo(x0, top - high * 0.8);
                p.lineTo(x0 + w / 2, top);
                p.lineTo(x0 + w, top - high * 0.8);
                return over(b, stroke(b.w, -top + high + rule, 0, rule, p));
            }
            case "˘" -> {
                p.moveTo(x0, top - high * 0.8);
                p.quadTo(x0 + w / 2, top + high * 0.5, x0 + w, top - high * 0.8);
                return over(b, stroke(b.w, -top + high + rule, 0, rule, p));
            }
            case "~" -> {
                p.moveTo(x0, top);
                p.curveTo(x0 + w * 0.3, top - high * 1.3, x0 + w * 0.65, top + high * 0.5, x0 + w, top - high * 0.75);
                return over(b, stroke(b.w, -top + high + rule, 0, rule * 1.15, p));
            }
            case "→" -> {
                double tip = size * 0.11;
                double y = top - tip;
                p.moveTo(x0, y);
                p.lineTo(x0 + w, y);
                p.moveTo(x0 + w - tip * 1.2, y - tip);
                p.lineTo(x0 + w, y);
                p.lineTo(x0 + w - tip * 1.2, y + tip);
                return over(b, stroke(b.w, -y + tip + rule, 0, rule, p));
            }
            case ".", ".." -> {
                double r = size * 0.062;
                double y = top - r;
                int n = a.mark().length();
                double c = x0 + w / 2;
                return over(b, new Box(b.w, -y + r, 0, (g, x, py) -> {
                    for (int i = 0; i < n; i++) g.fill(new Ellipse2D.Double(x + c + (i - (n - 1) / 2.0) * r * 3.6 - r, py + y - r, 2 * r, 2 * r));
                }));
            }
            default -> {   // ⏞ ⏟
                boolean under = a.mark().equals("⏟");
                double hh = size * 0.3;
                double y = under ? b.down + room : top;
                double k = under ? 1 : -1;
                double bend = Math.min(b.w * 0.25, size * 0.4);
                double m = b.w / 2;
                p.moveTo(0, y);
                p.curveTo(0, y + k * hh / 2, bend * 0.3, y + k * hh / 2, bend, y + k * hh / 2);
                p.lineTo(m - bend * 0.9, y + k * hh / 2);
                p.curveTo(m - bend * 0.25, y + k * hh / 2, m, y + k * hh / 2, m, y + k * hh);
                p.curveTo(m, y + k * hh / 2, m + bend * 0.25, y + k * hh / 2, m + bend * 0.9, y + k * hh / 2);
                p.lineTo(b.w - bend, y + k * hh / 2);
                p.curveTo(b.w - bend * 0.3, y + k * hh / 2, b.w, y + k * hh / 2, b.w, y);
                return over(b, stroke(b.w, under ? 0 : -y + hh + rule, under ? y + hh + rule : 0, rule * 1.15, p));
            }
        }
    }

    /** Two things in the same place. */
    private static Box over(Box a, Box b) {
        return new Box(a.w, Math.max(a.up, b.up), Math.max(a.down, b.down), (g, x, y) -> {
            a.ink(g, x, y);
            b.ink(g, x, y);
        });
    }

    private Box grid(Grid t, float size, int level) {
        int cols = Math.max(1, t.columns());
        boolean lines = t.lines();
        boolean cases = lines && MathMl.cases(t);
        List<List<Box>> all = new ArrayList<>();
        double[] w = new double[cols];
        double[] ups = new double[t.rows().size()];
        double[] downs = new double[t.rows().size()];
        for (int r = 0; r < t.rows().size(); r++) {
            List<Box> row = new ArrayList<>();
            ups[r] = size * 0.66;
            downs[r] = size * 0.22;
            for (int c = 0; c < t.rows().get(r).size(); c++) {
                Node n = t.rows().get(r).get(c);
                Box b = Node.empty(n) ? lines ? nothing() : hole(size) : set(n, size, lines && !cases, level);
                // the sign that the lines line up at keeps its room
                if (lines && !cases && c % 2 == 1 && !Node.items(n).isEmpty() && kind(Node.items(n).getFirst()) == Signs.Kind.REL) b = pad(b, size * 5 / 18.0);
                row.add(b);
                w[c] = Math.max(w[c], b.w);
                ups[r] = Math.max(ups[r], b.up);
                downs[r] = Math.max(downs[r], b.down);
            }
            all.add(row);
        }
        double between = lines && !cases ? 0 : size;
        double leading = size * 0.28;
        double h = 0;
        for (int r = 0; r < ups.length; r++) h += ups[r] + downs[r] + (r > 0 ? leading : 0);
        double width = between * (cols - 1);
        for (double v : w) width += v;
        double top = -middle(size) - h / 2;
        double side = lines ? 0 : size * 0.1;
        return new Box(width + 2 * side, -top, top + h, (g, x, y) -> {
            double at = y + top;
            for (int r = 0; r < all.size(); r++) {
                if (r > 0) at += leading;
                double px = x + side;
                for (int c = 0; c < all.get(r).size(); c++) {
                    Box b = all.get(r).get(c);
                    double off = cases || lines && c % 2 == 1 || lines && cols == 1 ? 0 : lines ? w[c] - b.w : (w[c] - b.w) / 2;
                    b.ink(g, px + off, at + ups[r]);
                    px += w[c] + between;
                }
                at += ups[r] + downs[r];
            }
        });
    }

    private static Box pad(Box b, double by) {
        return new Box(b.w + by, b.up, b.down, (g, x, y) -> b.ink(g, x + by, y));
    }
}
