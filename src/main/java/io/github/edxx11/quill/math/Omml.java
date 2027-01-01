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

/** Word's own way of keeping equations (Office Math, ISO 29500 part 1, chapter 22.1). */
public final class Omml {

    private Omml() {
    }

    // ------------------------------------------------------------------------------------------ reading

    /** The equation in an {@code m:oMath} element. */
    public static Node read(Xml e) {
        return Node.row(inside(e));
    }

    private static List<Node> inside(Xml e) {
        List<Node> out = new ArrayList<>();
        if (e != null) for (Xml c : e.children()) add(out, c);
        return out;
    }

    private static Node part(Xml e, String name) {
        return Node.row(inside(e.child(name)));
    }

    /** A setting: {@code <m:chr m:val="x"/>} in the element's properties. Null if it isn't there. */
    private static String set(Xml e, String properties, String name) {
        Xml p = e.child(properties);
        Xml v = p == null ? null : p.child(name);
        return v == null ? null : v.get("val") == null ? "" : v.get("val");
    }

    private static boolean on(String v) {
        return v != null && !v.equals("0") && !v.equals("off") && !v.equals("false");
    }

    private static void add(List<Node> out, Xml e) {
        switch (e.name()) {
            case "r" -> run(out, e);
            case "f" -> {
                String type = set(e, "fPr", "type");
                Node over = part(e, "num");
                Node under = part(e, "den");
                if ("lin".equals(type)) {
                    out.addAll(Node.items(over));
                    out.add(Sym.of("/"));
                    out.addAll(Node.items(under));
                } else out.add(new Frac(over, under, !"noBar".equals(type)));
            }
            case "sSup" -> out.add(new Script(part(e, "e"), null, part(e, "sup")));
            case "sSub" -> out.add(new Script(part(e, "e"), part(e, "sub"), null));
            case "sSubSup" -> out.add(new Script(part(e, "e"), part(e, "sub"), part(e, "sup")));
            case "sPre" -> {
                out.add(new Script(Node.EMPTY, part(e, "sub"), part(e, "sup")));
                out.addAll(inside(e.child("e")));
            }
            case "rad" -> out.add(new Root(part(e, "e"), on(set(e, "radPr", "degHide")) || Node.empty(part(e, "deg")) ? null : part(e, "deg")));
            case "nary" -> {
                String sign = set(e, "naryPr", "chr");
                if (sign == null || sign.isEmpty()) sign = "∫";
                String where = set(e, "naryPr", "limLoc");
                Node from = part(e, "sub");
                Node to = part(e, "sup");
                boolean stacked = where == null ? Signs.STACKED.contains(sign) : where.equals("undOvr");
                if (!Signs.BIG.contains(sign)) out.add(new Limits(Sym.of(sign), empty(from), empty(to)));
                else out.add(new Big(sign, on(set(e, "naryPr", "subHide")) ? null : empty(from), on(set(e, "naryPr", "supHide")) ? null : empty(to), stacked));
                out.addAll(inside(e.child("e")));
            }
            case "d" -> {
                String open = set(e, "dPr", "begChr");
                String close = set(e, "dPr", "endChr");
                List<Node> parts = new ArrayList<>();
                for (Xml c : e.children()) if (c.name().equals("e")) parts.add(Node.row(inside(c)));
                out.add(new Fence(open == null ? "(" : bracket(open), close == null ? ")" : bracket(close), parts));
            }
            case "acc" -> {
                String m = set(e, "accPr", "chr");
                Node base = part(e, "e");
                String mark = m == null ? "^" : switch (m) {
                    case "\u0302", "^", "ˆ" -> "^";
                    case "\u0303", "~", "˜" -> "~";
                    case "\u0304", "\u0305", "‾", "¯" -> "‾";
                    case "\u20D7", "→", "\u20D1" -> "→";
                    case "\u0307", "˙" -> ".";
                    case "\u0308", "¨" -> "..";
                    case "\u030C", "ˇ" -> "ˇ";
                    case "\u0306", "˘" -> "˘";
                    default -> null;
                };
                out.add(mark != null ? new Accent(base, mark) : new Limits(base, null, Sym.of(m)));
            }
            case "bar" -> out.add(new Accent(part(e, "e"), "top".equals(set(e, "barPr", "pos")) ? "‾" : "_"));
            case "groupChr" -> {
                String m = set(e, "groupChrPr", "chr");
                boolean top = "top".equals(set(e, "groupChrPr", "pos"));
                Node base = part(e, "e");
                if (m == null || m.equals("⏟") || m.equals("⏞")) out.add(new Accent(base, top ? "⏞" : "⏟"));
                else if (m.equals("→") && top) out.add(new Accent(base, "→"));
                else out.add(top ? new Limits(base, null, Sym.of(m)) : new Limits(base, Sym.of(m), null));
            }
            case "limLow" -> {
                Node base = part(e, "e");
                out.add(base instanceof Limits l && l.under() == null ? new Limits(l.base(), part(e, "lim"), l.over()) : new Limits(base, part(e, "lim"), null));
            }
            case "limUpp" -> {
                Node base = part(e, "e");
                out.add(base instanceof Limits l && l.over() == null ? new Limits(l.base(), l.under(), part(e, "lim")) : new Limits(base, null, part(e, "lim")));
            }
            case "func" -> {
                for (Node n : inside(e.child("fName"))) out.add(named(n));
                out.addAll(inside(e.child("e")));
            }
            case "m" -> {
                List<List<Node>> rows = new ArrayList<>();
                for (Xml r : e.children()) {
                    if (!r.name().equals("mr")) continue;
                    List<Node> cells = new ArrayList<>();
                    for (Xml c : r.children()) if (c.name().equals("e")) cells.add(Node.row(inside(c)));
                    rows.add(cells);
                }
                out.add(new Grid(rows, false));
            }
            case "eqArr" -> {
                List<List<Node>> rows = new ArrayList<>();
                for (Xml c : e.children()) {
                    if (!c.name().equals("e")) continue;
                    // Word lines them up at an & in the text
                    List<Node> cells = new ArrayList<>();
                    List<Node> now = new ArrayList<>();
                    for (Node n : inside(c)) {
                        if (n instanceof Sym s && s.text().equals("&")) {
                            cells.add(Node.row(now));
                            now = new ArrayList<>();
                        } else now.add(n);
                    }
                    cells.add(Node.row(now));
                    rows.add(cells);
                }
                out.add(new Grid(rows, true));
            }
            case "del", "moveFrom" -> {
                // taken out by someone, with changes tracked
            }
            case "phant" -> {
                if (!"0".equals(set(e, "phantPr", "show"))) out.addAll(inside(e.child("e")));
            }
            case "oMath", "box", "borderBox", "ins", "moveTo", "hyperlink", "smartTag", "sdt", "sdtContent", "e", "num", "den" -> out.addAll(inside(e));
            default -> {
                // settings, and things that don't show
            }
        }
    }

    private static Node empty(Node n) {
        return Node.empty(n) ? null : n;
    }

    private static String bracket(String c) {
        return c.equals("∥") ? "‖" : c.equals("〈") ? "⟨" : c.equals("〉") ? "⟩" : c;
    }

    private static Node named(Node n) {
        return switch (n) {
            case Sym s when s.look() != Look.TEXT && s.text().codePoints().allMatch(Character::isLetter) -> new Sym(s.text(), Look.NAME);
            case Script s -> new Script(named(s.base()), s.sub(), s.sup());
            case Limits l -> new Limits(named(l.base()), l.under(), l.over());
            default -> n;
        };
    }

    private static void run(List<Node> out, Xml e) {
        StringBuilder t = new StringBuilder();
        for (Xml c : e.children()) if (c.name().equals("t")) t.append(c.text());
        if (t.isEmpty()) return;
        Look look = Look.AUTO;
        if (e.child("rPr") != null) {
            String sty = set(e, "rPr", "sty");
            if (on(set(e, "rPr", "nor"))) look = Look.TEXT;
            else if ("p".equals(sty)) look = Look.UPRIGHT;
            else if ("b".equals(sty) || "bi".equals(sty)) look = Look.BOLD;
            String script = set(e, "rPr", "scr");
            Integer hand = script == null ? null : Signs.HANDS.get(switch (script) {
                case "double-struck" -> "mathbb";
                case "script" -> "mathcal";
                case "fraktur" -> "mathfrak";
                default -> "";
            });
            if (hand != null) {
                t.toString().codePoints().forEach(c -> out.add(Sym.of(Signs.hand(hand, c))));
                return;
            }
        }
        letters(out, t.toString(), look);
    }

    /** Splits text into letters, whole numbers, and whole words where they belong together. */
    static void letters(List<Node> out, String text, Look look) {
        String s = Signs.upright(text);
        if (look == Look.TEXT) {
            out.add(new Sym(s, look));
            return;
        }
        int i = 0;
        while (i < s.length()) {
            int c = s.codePointAt(i);
            int from = i;
            i += Character.charCount(c);
            if (Character.isDigit(c)) {
                while (i < s.length() && (Character.isDigit(s.charAt(i)) || (s.charAt(i) == '.' || s.charAt(i) == ',') && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1)))) i++;
                out.add(new Sym(s.substring(from, i), look == Look.UPRIGHT ? Look.AUTO : look));
            } else if (look == Look.UPRIGHT && Character.isLetter(c)) {
                while (i < s.length() && Character.isLetter(s.charAt(i))) i++;
                String w = s.substring(from, i);
                out.add(new Sym(w, Signs.FUNCTIONS.contains(w) ? Look.NAME : look));
            } else if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                out.add(new Space(c == 0x2003 ? 1f : c == 0x2009 ? 0.17f : c == 0x205F ? 0.22f : c == 0x2005 ? 0.28f : 0.33f));
            } else if (c != 0x2061 && c != 0x2062 && c != 0x200B) {   // signs that don't show
                String one = Character.toString(c);
                one = switch (one) {
                    case "-", "–" -> "−";
                    case "*" -> "∗";
                    default -> one;
                };
                if (Signs.BIG.contains(one)) out.add(new Big(one, null, null, Signs.STACKED.contains(one)));
                else if (c == '′' && !out.isEmpty() && out.getLast() instanceof Sym p && p.text().startsWith("′")) out.set(out.size() - 1, Sym.of(p.text() + "′"));
                else out.add(new Sym(one, Character.isLetter(c) ? look : look == Look.BOLD ? look : Look.AUTO));
            }
        }
    }

    // ------------------------------------------------------------------------------------------ writing

    /** The equation as an {@code m:oMath} element that says itself what its prefixes mean. */
    public static String write(Node n) {
        StringBuilder b = new StringBuilder("<m:oMath xmlns:m=\"").append(Xml.WORD_MATH).append("\" xmlns:w=\"").append(Xml.WORD).append("\">");
        row(b, Node.items(n));
        return b.append("</m:oMath>").toString();
    }

    private static void row(StringBuilder b, List<Node> items) {
        StringBuilder text = new StringBuilder();
        Look look = Look.AUTO;
        for (int i = 0; i < items.size(); i++) {
            Node n = items.get(i);
            String word = n instanceof Space s ? gap(s) : n instanceof Sym s && s.look() != Look.NAME ? s.text() : n instanceof Big g && g.from() == null && g.to() == null && i == items.size() - 1 ? g.sign() : null;
            if (word != null) {
                Look now = n instanceof Sym s ? s.look() : text.isEmpty() ? Look.AUTO : look;
                if (now != look && !text.isEmpty()) flush(b, text, look);
                look = now;
                text.append(word);
                continue;
            }
            flush(b, text, look);
            if (n instanceof Big g) {
                int to = i + 1;
                // what it's of: everything up to an = or the like
                while (to < items.size() && !(items.get(to) instanceof Sym s && s.look() == Look.AUTO && Signs.kind(s.text()) == Signs.Kind.REL)) to++;
                b.append("<m:nary><m:naryPr><m:chr m:val=\"").append(g.sign()).append("\"/><m:limLoc m:val=\"").append(g.stacked() ? "undOvr" : "subSup").append("\"/>");
                if (g.from() == null) b.append("<m:subHide m:val=\"1\"/>");
                if (g.to() == null) b.append("<m:supHide m:val=\"1\"/>");
                b.append("</m:naryPr>");
                part(b, "sub", g.from());
                part(b, "sup", g.to());
                b.append("<m:e>");
                row(b, items.subList(i + 1, to));
                b.append("</m:e></m:nary>");
                i = to - 1;
            } else if (name(n) != null) {
                b.append("<m:func><m:fName>");
                one(b, n);
                b.append("</m:fName><m:e>");
                int to = i + 1;
                while (to < items.size() && items.get(to) instanceof Space) to++;
                if (to < items.size() && !(items.get(to) instanceof Sym s && s.look() == Look.AUTO && Signs.kind(s.text()) != Signs.Kind.ORD)) to++;
                else to = i + 1;
                row(b, items.subList(i + 1, to));
                b.append("</m:e></m:func>");
                i = to - 1;
            } else one(b, n);
        }
        flush(b, text, look);
    }

    /** The function a piece of an equation is the name of (with what's under or beside it), or null. */
    static String name(Node n) {
        return switch (n) {
            case Sym s when s.look() == Look.NAME -> s.text();
            case Script s -> name(s.base());
            case Limits l -> name(l.base());
            case null, default -> null;
        };
    }

    private static String gap(Space s) {
        return s.em() <= 0 ? "" : s.em() < 0.2f ? "\u2009" : s.em() < 0.25f ? "\u205F" : s.em() < 0.3f ? "\u2005" : s.em() < 0.7f ? "\u00A0" : "\u2003".repeat(Math.max(1, Math.round(s.em())));
    }

    private static void flush(StringBuilder b, StringBuilder text, Look look) {
        if (text.isEmpty()) return;
        b.append("<m:r>");
        switch (look) {
            case TEXT -> b.append("<m:rPr><m:nor/></m:rPr>");
            case UPRIGHT, NAME -> b.append("<m:rPr><m:sty m:val=\"p\"/></m:rPr>");
            case BOLD -> b.append("<m:rPr><m:sty m:val=\"b\"/></m:rPr>");
            default -> {
            }
        }
        b.append("<w:rPr><w:rFonts w:ascii=\"Cambria Math\" w:hAnsi=\"Cambria Math\"/></w:rPr><m:t xml:space=\"preserve\">").append(Xml.escape(text.toString())).append("</m:t></m:r>");
        text.setLength(0);
    }

    private static void part(StringBuilder b, String name, Node n) {
        b.append("<m:").append(name).append('>');
        row(b, Node.items(n));
        b.append("</m:").append(name).append('>');
    }

    private static void one(StringBuilder b, Node n) {
        switch (n) {
            case Row r -> row(b, r.items());
            case Sym s -> flush(b, new StringBuilder(s.text()), s.look());
            case Space s -> flush(b, new StringBuilder(gap(s)), Look.AUTO);
            case Big g -> row(b, List.of(g));
            case Frac f -> {
                b.append("<m:f>");
                if (!f.line()) b.append("<m:fPr><m:type m:val=\"noBar\"/></m:fPr>");
                part(b, "num", f.over());
                part(b, "den", f.under());
                b.append("</m:f>");
            }
            case Script s -> {
                String kind = s.sub() == null ? "sSup" : s.sup() == null ? "sSub" : "sSubSup";
                b.append("<m:").append(kind).append("><m:e>");
                if (s.base() instanceof Sym f) one(b, f);
                else row(b, Node.items(s.base()));
                b.append("</m:e>");
                if (s.sub() != null) part(b, "sub", s.sub());
                if (s.sup() != null) part(b, "sup", s.sup());
                b.append("</m:").append(kind).append('>');
            }
            case Root r -> {
                b.append("<m:rad><m:radPr>").append(r.degree() == null ? "<m:degHide m:val=\"1\"/>" : "").append("</m:radPr>");
                part(b, "deg", r.degree());
                part(b, "e", r.body());
                b.append("</m:rad>");
            }
            case Fence f -> {
                b.append("<m:d><m:dPr><m:begChr m:val=\"").append(Xml.escape(f.open())).append("\"/><m:endChr m:val=\"").append(Xml.escape(f.close())).append("\"/></m:dPr>");
                for (Node p : f.parts()) part(b, "e", p);
                b.append("</m:d>");
            }
            case Accent a -> {
                switch (a.mark()) {
                    case "‾", "_" -> {
                        b.append("<m:bar><m:barPr><m:pos m:val=\"").append(a.mark().equals("_") ? "bot" : "top").append("\"/></m:barPr>");
                        part(b, "e", a.base());
                        b.append("</m:bar>");
                    }
                    case "⏞", "⏟" -> {
                        boolean top = a.mark().equals("⏞");
                        b.append("<m:groupChr><m:groupChrPr><m:chr m:val=\"").append(a.mark()).append("\"/><m:pos m:val=\"").append(top ? "top" : "bot").append("\"/>").append(top ? "<m:vertJc m:val=\"bot\"/>" : "").append("</m:groupChrPr>");
                        part(b, "e", a.base());
                        b.append("</m:groupChr>");
                    }
                    default -> {
                        String c = switch (a.mark()) {
                            case "~" -> "\u0303";
                            case "→" -> "\u20D7";
                            case "." -> "\u0307";
                            case ".." -> "\u0308";
                            case "ˇ" -> "\u030C";
                            case "˘" -> "\u0306";
                            default -> "\u0302";
                        };
                        b.append("<m:acc><m:accPr><m:chr m:val=\"").append(c).append("\"/></m:accPr>");
                        part(b, "e", a.base());
                        b.append("</m:acc>");
                    }
                }
            }
            case Limits l -> {
                if (l.over() != null) b.append("<m:limUpp><m:e>");
                if (l.under() != null) b.append("<m:limLow><m:e>");
                if (l.base() instanceof Sym f) one(b, f);
                else row(b, Node.items(l.base()));
                if (l.under() != null) {
                    b.append("</m:e>");
                    part(b, "lim", l.under());
                    b.append("</m:limLow>");
                }
                if (l.over() != null) {
                    b.append("</m:e>");
                    part(b, "lim", l.over());
                    b.append("</m:limUpp>");
                }
            }
            case Grid g -> {
                if (g.lines()) {
                    b.append("<m:eqArr>");
                    for (List<Node> r : g.rows()) {
                        List<Node> all = new ArrayList<>();
                        for (int i = 0; i < r.size(); i++) {
                            if (i > 0) all.add(Sym.of("&"));
                            all.addAll(Node.items(r.get(i)));
                        }
                        part(b, "e", new Row(all));
                    }
                    b.append("</m:eqArr>");
                    break;
                }
                int cols = Math.max(1, g.columns());
                b.append("<m:m><m:mPr><m:mcs><m:mc><m:mcPr><m:count m:val=\"").append(cols).append("\"/><m:mcJc m:val=\"center\"/></m:mcPr></m:mc></m:mcs></m:mPr>");
                for (List<Node> r : g.rows()) {
                    b.append("<m:mr>");
                    for (int i = 0; i < cols; i++) part(b, "e", i < r.size() ? r.get(i) : null);
                    b.append("</m:mr>");
                }
                b.append("</m:m>");
            }
        }
    }
}
