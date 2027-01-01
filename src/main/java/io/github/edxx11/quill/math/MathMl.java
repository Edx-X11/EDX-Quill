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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** MathML: how web pages and OpenDocument files keep equations. */
public final class MathMl {

    private static final String TEX = "application/x-tex";

    private MathMl() {
    }

    // ------------------------------------------------------------------------------------------ writing

    /** A {@code math} element, with the LaTeX inside for programs that would rather have that. */
    public static String write(Node n, String tex, boolean display) {
        StringBuilder b = new StringBuilder("<math xmlns=\"http://www.w3.org/1998/Math/MathML\"").append(display ? " display=\"block\"" : "").append("><semantics><mrow>");
        all(b, Node.items(n));
        return b.append("</mrow><annotation encoding=\"").append(TEX).append("\">").append(Xml.escape(tex)).append("</annotation></semantics></math>").toString();
    }

    private static void row(StringBuilder b, Node n) {
        List<Node> l = Node.items(n);
        if (l.size() == 1) {
            put(b, l.getFirst());
            return;
        }
        b.append("<mrow>");
        all(b, l);
        b.append("</mrow>");
    }

    private static void all(StringBuilder b, List<Node> l) {
        for (int i = 0; i < l.size(); i++) {
            put(b, l.get(i));
            // a function's name keeps off what follows it
            if (Omml.name(l.get(i)) != null && i < l.size() - 1 && !(l.get(i + 1) instanceof Space) && !(l.get(i + 1) instanceof Fence)) b.append("<mspace width=\"0.17em\"/>");
        }
    }

    private static void put(StringBuilder b, Node n) {
        switch (n) {
            case Row r -> row(b, r);
            case Sym s -> sym(b, s);
            case Frac f -> {
                b.append(f.line() ? "<mfrac>" : "<mfrac linethickness=\"0\">");
                row(b, f.over());
                row(b, f.under());
                b.append("</mfrac>");
            }
            case Script s -> {
                String t = s.sub() == null ? "msup" : s.sup() == null ? "msub" : "msubsup";
                b.append('<').append(t).append('>');
                row(b, s.base());
                if (s.sub() != null) row(b, s.sub());
                if (s.sup() != null) row(b, s.sup());
                b.append("</").append(t).append('>');
            }
            case Root r -> {
                b.append(r.degree() == null ? "<msqrt>" : "<mroot>");
                row(b, r.body());
                if (r.degree() != null) row(b, r.degree());
                b.append(r.degree() == null ? "</msqrt>" : "</mroot>");
            }
            case Big g -> {
                String sign = "<mo" + (g.stacked() ? " movablelimits=\"true\"" : "") + ">" + g.sign() + "</mo>";
                if (g.from() == null && g.to() == null) {
                    b.append(sign);
                    break;
                }
                String t = (g.stacked() ? g.from() == null ? "mover" : g.to() == null ? "munder" : "munderover" : g.from() == null ? "msup" : g.to() == null ? "msub" : "msubsup");
                b.append('<').append(t).append('>').append(sign);
                if (g.from() != null) row(b, g.from());
                if (g.to() != null) row(b, g.to());
                b.append("</").append(t).append('>');
            }
            case Fence f -> {
                b.append("<mrow>");
                if (!f.open().isEmpty()) b.append("<mo fence=\"true\" stretchy=\"true\">").append(Xml.escape(f.open())).append("</mo>");
                for (int i = 0; i < f.parts().size(); i++) {
                    if (i > 0) b.append("<mo stretchy=\"true\" separator=\"true\">|</mo>");
                    row(b, f.parts().get(i));
                }
                if (!f.close().isEmpty()) b.append("<mo fence=\"true\" stretchy=\"true\">").append(Xml.escape(f.close())).append("</mo>");
                b.append("</mrow>");
            }
            case Accent a -> {
                boolean under = a.mark().equals("_") || a.mark().equals("⏟");
                b.append(under ? "<munder accentunder=\"true\">" : "<mover accent=\"true\">");
                row(b, a.base());
                String m = switch (a.mark()) {
                    case "." -> "˙";
                    case ".." -> "¨";
                    case "‾" -> "‾";
                    case "_" -> "_";
                    default -> a.mark();
                };
                b.append("<mo stretchy=\"").append(!(a.base() instanceof Sym) || under).append("\">").append(m).append("</mo>").append(under ? "</munder>" : "</mover>");
            }
            case Limits l -> {
                String t = l.under() == null ? "mover" : l.over() == null ? "munder" : "munderover";
                b.append('<').append(t).append('>');
                row(b, l.base());
                if (l.under() != null) row(b, l.under());
                if (l.over() != null) row(b, l.over());
                b.append("</").append(t).append('>');
            }
            case Grid g -> {
                b.append(g.lines() ? "<mtable columnalign=\"" + "right left ".repeat(Math.max(1, (g.columns() + 1) / 2)).strip() + "\" displaystyle=\"true\">" : "<mtable>");
                int cols = g.columns();
                for (List<Node> r : g.rows()) {
                    b.append("<mtr>");
                    for (int i = 0; i < cols; i++) {
                        b.append(g.lines() ? "<mtd style=\"text-align:" + (cols > 1 && i % 2 == 0 && !cases(g) ? "right;direction:rtl" : "left") + ";padding-left:0;padding-right:" + (cases(g) ? "1em" : "0") + "\">" : "<mtd>");
                        // Chrome only lines a cell up on the right if it reads from there
                        if (g.lines()) b.append("<mrow style=\"direction:ltr\">");
                        row(b, i < r.size() ? r.get(i) : Node.EMPTY);
                        b.append(g.lines() ? "</mrow></mtd>" : "</mtd>");
                    }
                    b.append("</mtr>");
                }
                b.append("</mtable>");
            }
            case Space s -> b.append("<mspace width=\"").append(String.format(Locale.ROOT, "%.2f", s.em())).append("em\"/>");
        }
    }

    /** Lines that start with a condition's value, not with one side of an equation. */
    static boolean cases(Grid g) {
        for (List<Node> r : g.rows()) {
            if (r.size() < 2) continue;
            List<Node> l = Node.items(r.get(1));
            return l.isEmpty() || !(l.getFirst() instanceof Sym s && Signs.kind(s.text()) == Signs.Kind.REL);
        }
        return false;
    }

    private static void sym(StringBuilder b, Sym s) {
        String t = Xml.escape(s.text());
        switch (s.look()) {
            case TEXT -> b.append("<mtext>").append(t.startsWith(" ") || t.endsWith(" ") ? t.replace(' ', '\u00A0') : t).append("</mtext>");
            case NAME -> b.append("<mi mathvariant=\"normal\">").append(t).append("</mi>");
            case UPRIGHT -> b.append("<mi mathvariant=\"normal\">").append(t).append("</mi>");
            case BOLD -> b.append("<mi mathvariant=\"bold\" style=\"font-weight:bold;text-transform:none\">"   /* browsers go by the second */).append(t).append("</mi>");
            case AUTO -> {
                int c = s.text().isEmpty() ? ' ' : s.text().codePointAt(0);
                if (Character.isDigit(c)) b.append("<mn>").append(t).append("</mn>");
                else if (Character.isLetter(c) || c == '∞' || c == '∅') b.append(upright(c) ? "<mi mathvariant=\"normal\">" : "<mi>").append(t).append("</mi>");
                // brackets typed by hand keep their size
                else b.append("()[]{}|".indexOf(c) >= 0 ? "<mo stretchy=\"false\">" : "<mo>").append(t).append("</mo>");
            }
        }
    }

    static boolean upright(int c) {
        return c >= 'Α' && c <= 'Ω';
    }

    // ------------------------------------------------------------------------------------------ reading

    /** The LaTeX a {@code math} element carries with it, or null. */
    public static String tex(Xml e) {
        if (e.name().equals("annotation") && TEX.equals(e.get("encoding"))) return Tex.trim(e.text());
        for (Xml c : e.children()) {
            String t = tex(c);
            if (t != null) return t;
        }
        return null;
    }

    public static Node read(Xml e) {
        List<Node> out = new ArrayList<>();
        add(out, e);
        return Node.row(out);
    }

    private static List<Node> inside(Xml e) {
        List<Node> out = new ArrayList<>();
        for (Xml c : e.children()) add(out, c);
        return out;
    }

    private static Node part(Xml e, int i) {
        List<Node> out = new ArrayList<>();
        if (i < e.children().size()) add(out, e.children().get(i));
        return Node.row(out);
    }

    private static final Map<String, String> MARKS = Map.ofEntries(Map.entry("^", "^"), Map.entry("ˆ", "^"), Map.entry("\u0302", "^"), Map.entry("~", "~"), Map.entry("˜", "~"), Map.entry("\u0303", "~"),
            Map.entry("‾", "‾"), Map.entry("¯", "‾"), Map.entry("―", "‾"), Map.entry("\u0304", "‾"), Map.entry("→", "→"), Map.entry("⃗", "→"), Map.entry("˙", "."), Map.entry("¨", ".."), Map.entry("\u0307", "."),
            Map.entry("\u0308", ".."), Map.entry("ˇ", "ˇ"), Map.entry("˘", "˘"), Map.entry("⏞", "⏞"));

    private static void add(List<Node> out, Xml e) {
        switch (e.name()) {
            case "mi", "mn" -> {
                String t = e.text().strip();
                String v = e.get("mathvariant");
                Look look = v == null ? t.codePointCount(0, t.length()) > 1 && Character.isLetter(t.codePointAt(0)) ? Look.UPRIGHT : Look.AUTO
                        : v.startsWith("bold") ? Look.BOLD : v.equals("normal") && !(t.length() == 1 && upright(t.charAt(0))) ? Look.UPRIGHT : Look.AUTO;
                Integer hand = v == null ? null : Signs.HANDS.get(switch (v) {
                    case "double-struck" -> "mathbb";
                    case "script" -> "mathcal";
                    case "fraktur" -> "mathfrak";
                    default -> "";
                });
                if (hand != null) t.codePoints().forEach(c -> out.add(Sym.of(Signs.hand(hand, c))));
                else if (look == Look.UPRIGHT && Signs.FUNCTIONS.contains(t)) out.add(new Sym(t, Look.NAME));
                else Omml.letters(out, t, look);
            }
            case "mo" -> Omml.letters(out, e.text().strip(), Look.AUTO);
            case "mtext", "ms" -> {
                if (!e.text().isEmpty()) out.add(new Sym(e.text().replace('\u00A0', ' '), Look.TEXT));
            }
            case "mspace" -> {
                try {
                    String w = String.valueOf(e.get("width"));
                    // the gap after a function's name is drawn anyway
                    boolean name = !out.isEmpty() && Omml.name(out.getLast()) != null;
                    if (w.endsWith("em") && !name) out.add(new Space(Math.max(-1f, Math.min(4f, Float.parseFloat(w.substring(0, w.length() - 2))))));
                } catch (NumberFormatException ignored) {
                    // some other measure: no gap
                }
            }
            case "mfrac" -> out.add(new Frac(part(e, 0), part(e, 1), !String.valueOf(e.get("linethickness")).matches("0(\\D.*)?")));
            case "msqrt" -> out.add(new Root(Node.row(inside(e)), null));
            case "mroot" -> out.add(new Root(part(e, 0), part(e, 1)));
            case "msub", "msup", "msubsup" -> {
                Node base = part(e, 0);
                Node sub = e.name().equals("msup") ? null : part(e, 1);
                Node sup = e.name().equals("msub") ? null : part(e, e.name().equals("msup") ? 1 : 2);
                out.add(base instanceof Big g ? new Big(g.sign(), sub, sup, false) : new Script(base, sub, sup));
            }
            case "munder", "mover", "munderover" -> {
                Node base = part(e, 0);
                Node under = e.name().equals("mover") ? null : part(e, 1);
                Node over = e.name().equals("munder") ? null : part(e, e.name().equals("mover") ? 1 : 2);
                String mark = over instanceof Sym s ? MARKS.get(s.text()) : null;
                if (base instanceof Big g) out.add(new Big(g.sign(), under, over, true));
                else if (under == null && mark != null) out.add(new Accent(base, mark));
                else if (over == null && under instanceof Sym s && "_‾¯⏟".contains(s.text())) out.add(new Accent(base, s.text().equals("⏟") ? "⏟" : "_"));
                else out.add(new Limits(base, under, over));
            }
            case "mfenced" -> {
                List<Node> parts = new ArrayList<>();
                for (Xml c : e.children()) {
                    List<Node> l = new ArrayList<>();
                    add(l, c);
                    if (!parts.isEmpty()) parts.add(Sym.of(","));
                    parts.addAll(l);
                }
                out.add(new Fence(e.get("open") == null ? "(" : e.get("open"), e.get("close") == null ? ")" : e.get("close"), List.of(Node.row(parts))));
            }
            case "mtable" -> {
                List<List<Node>> rows = new ArrayList<>();
                for (Xml r : e.children()) {
                    List<Node> cells = new ArrayList<>();
                    for (Xml c : r.children()) if (c.name().equals("mtd")) cells.add(Node.row(inside(c)));
                    rows.add(cells);
                }
                out.add(new Grid(rows, String.valueOf(e.get("columnalign")).contains("left")));
            }
            case "mrow", "math", "semantics", "mstyle", "mpadded", "menclose", "merror", "maction" -> {
                List<Node> in = new ArrayList<>();
                List<Integer> cuts = new ArrayList<>();
                for (Xml c : e.children()) {
                    if (c.name().equals("mo") && "true".equals(c.get("separator")) && "true".equals(c.get("stretchy"))) cuts.add(in.size());
                    else add(in, c);
                }
                Xml a = e.children().isEmpty() ? null : e.children().getFirst();
                Xml z = e.children().isEmpty() ? null : e.children().getLast();
                boolean grows = grows(a) || grows(z);
                int from = grows(a) ? 1 : 0;
                int to = in.size() - (grows(z) && z != a ? 1 : 0);
                if (grows && in.size() >= 2 && from <= to) {
                    String open = from == 1 && in.getFirst() instanceof Sym s ? s.text() : "";
                    String close = to < in.size() && in.getLast() instanceof Sym s ? s.text() : "";
                    List<Node> parts = new ArrayList<>();
                    for (int cut : cuts) {
                        parts.add(Node.row(in.subList(from, cut)));
                        from = cut;
                    }
                    parts.add(Node.row(in.subList(from, to)));
                    out.add(new Fence(open, close, parts));
                } else if (e.name().equals("mrow") && in.size() != 1 && !out.isEmpty() && in.isEmpty()) out.add(Node.EMPTY);
                else out.addAll(in);
            }
            default -> {
                // notes for other programs, and things that don't show
            }
        }
    }

    private static boolean grows(Xml e) {
        return e != null && e.name().equals("mo") && "true".equals(e.get("fence")) && "true".equals(e.get("stretchy"));
    }
}
