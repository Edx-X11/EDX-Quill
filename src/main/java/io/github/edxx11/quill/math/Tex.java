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
import java.util.Map;
import java.util.Set;

/** Reads and writes equations as LaTeX: {@code \frac{a}{b}}, {@code x^2}, {@code \sqrt{x}}. */
public final class Tex {

    /** Something in the LaTeX that can't be read, and where. */
    public static final class Problem extends Exception {
        public final int at;

        Problem(String message, int at) {
            super(message);
            this.at = at;
        }
    }

    private static final int DEEPEST = 120;

    private final String s;
    /** True to carry on past mistakes, showing what can't be read as it's written. */
    private final boolean kind;
    private int at;
    private int depth;

    private Tex(String s, boolean kind) {
        this.s = s;
        this.kind = kind;
    }

    public static Node parse(String tex) throws Problem {
        Tex t = new Tex(tex, false);
        Node n = t.row("");
        if (t.at < tex.length()) throw new Problem(tex.charAt(t.at) == '}' ? "There's a } without its {" : "This doesn't belong here: " + tex.charAt(t.at), t.at);
        return n;
    }

    /** Reads what it can, for showing something that was saved by another program. */
    public static Node read(String tex) {
        Tex t = new Tex(tex, true);
        List<Node> all = new ArrayList<>();
        try {
            while (t.at < tex.length()) {
                int was = t.at;
                all.addAll(Node.items(t.row("")));
                if (t.at < tex.length()) t.at = Math.max(was + 1, t.at + 1);
            }
        } catch (Problem e) {
            return new Sym(tex, Look.TEXT);
        }
        return Node.row(all);
    }

    // ------------------------------------------------------------------------------------------ reading

    private static final Map<String, String[]> GRIDS = Map.ofEntries(Map.entry("matrix", new String[]{"", ""}), Map.entry("smallmatrix", new String[]{"", ""}), Map.entry("array", new String[]{"", ""}),
            Map.entry("pmatrix", new String[]{"(", ")"}), Map.entry("bmatrix", new String[]{"[", "]"}), Map.entry("Bmatrix", new String[]{"{", "}"}),
            Map.entry("vmatrix", new String[]{"|", "|"}), Map.entry("Vmatrix", new String[]{"‖", "‖"}), Map.entry("cases", new String[]{"{", ""}),
            Map.entry("aligned", new String[]{"", ""}), Map.entry("align", new String[]{"", ""}), Map.entry("align*", new String[]{"", ""}), Map.entry("gathered", new String[]{"", ""}),
            Map.entry("split", new String[]{"", ""}), Map.entry("gather", new String[]{"", ""}), Map.entry("gather*", new String[]{"", ""}), Map.entry("equation", new String[]{"", ""}), Map.entry("equation*", new String[]{"", ""}));
    private static final Set<String> LINES = Set.of("cases", "aligned", "align", "align*", "gathered", "split", "gather", "gather*", "equation", "equation*");
    private static final Set<String> NOTHING = Set.of("displaystyle", "textstyle", "scriptstyle", "limits", "nolimits", "big", "Big", "bigg", "Bigg", "bigl", "bigr", "Bigl", "Bigr", "nonumber", "notag", "hline");

    private void blanks() {
        while (at < s.length()) {
            char c = s.charAt(at);
            if (c == '%') {
                while (at < s.length() && s.charAt(at) != '\n') at++;
            } else if (Character.isWhitespace(c)) at++;
            else return;
        }
    }

    /** The command at this place without its backslash, or null. Doesn't move. */
    private String peek() {
        if (at >= s.length() || s.charAt(at) != '\\') return null;
        int i = at + 1;
        while (i < s.length() && (s.charAt(i) >= 'a' && s.charAt(i) <= 'z' || s.charAt(i) >= 'A' && s.charAt(i) <= 'Z')) i++;
        if (i == at + 1 && i < s.length()) i += Character.charCount(s.codePointAt(i));
        return s.substring(at + 1, i);
    }

    private void skip(String command) {
        at += command.length() + 1;
    }

    /** Everything up to a }, an &, a new line, or the command {@code stop}. */
    private Node row(String stop) throws Problem {
        if (++depth > DEEPEST) throw new Problem("There's too much inside one another", at);
        List<Node> out = new ArrayList<>();
        try {
            while (true) {
                blanks();
                if (at >= s.length()) break;
                char c = s.charAt(at);
                if (c == '}' || c == '&') break;
                if (c == ']' && stop.equals("]")) break;
                String cmd = peek();
                if (cmd != null && (cmd.equals("\\") || cmd.equals("cr") || cmd.equals("end") || cmd.equals("right") || cmd.equals("middle"))) break;
                Node n = scripts(atom());
                if (n != null) out.addAll(Node.items(n));   // { } only keep things together
            }
        } finally {
            depth--;
        }
        return Node.row(out);
    }

    /** Takes in the ^, _ and ' that follow something. */
    private Node scripts(Node base) throws Problem {
        Node sub = null;
        Node sup = null;
        StringBuilder primes = new StringBuilder();
        Boolean stacked = null;
        while (true) {
            blanks();
            if (at >= s.length()) break;
            char c = s.charAt(at);
            String cmd = peek();
            if ("limits".equals(cmd) || "nolimits".equals(cmd)) {
                skip(cmd);
                stacked = cmd.equals("limits");
            } else if (c == '\'' || c == '′') {
                at++;
                primes.append('′');
            } else if (c == '^' || c == '_') {
                int where = at++;
                if ((c == '^' ? sup : sub) != null && !kind) throw new Problem("Two " + (c == '^' ? "raised" : "lowered") + " parts in a row: put { } round them", where);
                Node arg = argument(c == '^' ? "what's raised" : "what's lowered");
                if (c == '^') sup = arg;
                else sub = arg;
            } else break;
        }
        if (!primes.isEmpty()) {
            List<Node> up = new ArrayList<>(List.of(Sym.of(primes.toString())));
            up.addAll(Node.items(sup));
            sup = Node.row(up);
        }
        if (base instanceof Big b) return new Big(b.sign(), sub, sup, stacked != null ? stacked : b.stacked());
        if (sub == null && sup == null) return base;
        if (base == null) base = Node.EMPTY;
        if (base instanceof Accent a && a.mark().equals("⏞") && sub == null) return new Limits(base, null, sup);
        if (base instanceof Accent a && a.mark().equals("⏟") && sup == null) return new Limits(base, sub, null);
        if (base instanceof Sym f && f.look() == Look.NAME && Signs.UNDER.contains(f.text()) && sup == null && !Boolean.FALSE.equals(stacked) || Boolean.TRUE.equals(stacked)) return new Limits(base, sub, sup);
        return new Script(base, sub, sup);
    }

    /** What a command is about: something in { }, or the one thing that follows. */
    private Node argument(String what) throws Problem {
        blanks();
        if (at >= s.length() || s.charAt(at) == '}' || s.charAt(at) == '&') {
            if (kind) return Node.EMPTY;
            throw new Problem("Missing: " + what, Math.min(at, s.length()));
        }
        if (s.charAt(at) == '{') return group();
        char c = s.charAt(at);
        if (c >= '0' && c <= '9') {   // x^23 is x²3
            at++;
            return Sym.of(String.valueOf(c));
        }
        Node n = atom();
        return n == null ? Node.EMPTY : n;
    }

    private Node group() throws Problem {
        int from = at++;
        Node n = row("");
        if (at >= s.length() || s.charAt(at) != '}') {
            if (!kind) throw new Problem("This { has no }", from);
            return n;
        }
        at++;
        return n;
    }

    /** The words in { }, just as they are. */
    private String words() throws Problem {
        blanks();
        if (at >= s.length() || s.charAt(at) != '{') {
            if (kind) return "";
            throw new Problem("Put the words in { }", Math.min(at, s.length()));
        }
        int from = at++;
        StringBuilder b = new StringBuilder();
        for (int open = 1; at < s.length(); at++) {
            char c = s.charAt(at);
            if (c == '\\' && at + 1 < s.length() && "{}%$#&_ \\".indexOf(s.charAt(at + 1)) >= 0) {
                b.append(s.charAt(++at));
                continue;
            }
            if (c == '{') open++;
            else if (c == '}') {
                if (--open > 0) continue;
                at++;
                return b.toString();
            } else b.append(c);
        }
        if (kind) return b.toString();
        throw new Problem("This { has no }", from);
    }

    /** A bracket after \left or \right: "." is none. */
    private String bracket() throws Problem {
        blanks();
        if (at >= s.length()) {
            if (kind) return "";
            throw new Problem("Missing: a bracket", at);
        }
        String cmd = peek();
        if (cmd != null) {
            String sign = Signs.BY_NAME.get(cmd);
            if (sign != null) {
                skip(cmd);
                return sign;
            }
            if (kind) return "";
            throw new Problem("That isn't a bracket: \\" + cmd, at);
        }
        char c = s.charAt(at++);
        return c == '.' ? "" : c == '<' ? "⟨" : c == '>' ? "⟩" : String.valueOf(c);
    }

    private Node atom() throws Problem {
        blanks();
        if (at >= s.length()) return null;
        int from = at;
        char c = s.charAt(at);
        if (c == '{') return group();
        if (c == '^' || c == '_' || c == '\'') return null;   // nothing in front of it: scripts() copes
        if (c >= '0' && c <= '9') {
            while (at < s.length() && (Character.isDigit(s.charAt(at)) || (s.charAt(at) == '.' || s.charAt(at) == ',') && at + 1 < s.length() && Character.isDigit(s.charAt(at + 1)))) at++;
            return Sym.of(s.substring(from, at));
        }
        if (c != '\\') {
            int cp = s.codePointAt(at);
            at += Character.charCount(cp);
            if (c == '-') return Sym.of("−");
            if (c == '*') return Sym.of("∗");
            if (c == '~') return new Space(0.33f);
            if (c == '$') {
                if (kind) return null;
                throw new Problem("No $ needed: this is an equation already (for a dollar sign, write \\$)", from);
            }
            String sign = Character.toString(cp);
            return Signs.BIG.contains(sign) ? new Big(sign, null, null, Signs.STACKED.contains(sign)) : Sym.of(sign);
        }
        String cmd = peek();
        skip(cmd);
        switch (cmd) {
            case "frac", "dfrac", "tfrac", "cfrac" -> {
                Node over = argument("the top of the fraction");
                return new Frac(over, argument("the bottom of the fraction"), true);
            }
            case "binom", "dbinom", "tbinom", "choose" -> {
                Node over = argument("the top");
                return new Fence("(", ")", List.of(new Frac(over, argument("the bottom"), false)));
            }
            case "sqrt" -> {
                blanks();
                Node degree = null;
                if (at < s.length() && s.charAt(at) == '[') {
                    at++;
                    degree = row("]");
                    if (at < s.length() && s.charAt(at) == ']') at++;
                    else if (!kind) throw new Problem("This [ has no ]", from);
                }
                return new Root(argument("what the root is of"), Node.empty(degree) ? null : degree);
            }
            case "left" -> {
                return fence(from);
            }
            case "begin" -> {
                return grid(from);
            }
            case "text", "textrm", "textit", "mbox" -> {
                return new Sym(words(), Look.TEXT);
            }
            case "mathrm", "operatorname", "textnormal" -> {
                int back = at;
                String w = words();
                if (!w.codePoints().allMatch(x -> Character.isLetter(x) || x == ' ' || x == '-')) {   // more than a word, like H_2O
                    at = back;
                    return upright(argument("the letters"));
                }
                return new Sym(w, cmd.equals("operatorname") || Signs.FUNCTIONS.contains(w) ? Look.NAME : Look.UPRIGHT);
            }
            case "mathbf", "boldsymbol", "bm", "textbf" -> {
                return bold(argument("what's bold"));
            }
            case "mathit" -> {
                return argument("the letters");
            }
            case "mathbb", "mathcal", "mathscr", "mathfrak" -> {
                blanks();
                String w = at < s.length() && s.charAt(at) != '{' ? String.valueOf(s.charAt(at++)) : words();
                List<Node> l = new ArrayList<>();
                w.codePoints().forEach(x -> l.add(Sym.of(Signs.hand(Signs.HANDS.get(cmd), x))));
                return Node.row(l);
            }
            case "overset", "stackrel" -> {
                Node over = argument("what goes above");
                return new Limits(argument("what it's above"), null, over);
            }
            case "underset" -> {
                Node under = argument("what goes below");
                return new Limits(argument("what it's below"), under, null);
            }
            case "not" -> {
                Node n = atom();
                if (n instanceof Sym x) {
                    String no = java.text.Normalizer.normalize(x.text() + "\u0338", java.text.Normalizer.Form.NFC);
                    return new Sym(no, x.look());
                }
                return n;
            }
            case "pmod" -> {
                return Row.of(new Space(1), Sym.of("("), new Sym("mod", Look.NAME), argument("the number"), Sym.of(")"));
            }
            case "bmod", "mod" -> {
                return new Sym("mod", Look.NAME);
            }
            case "quad" -> {
                return new Space(1);
            }
            case "qquad" -> {
                return new Space(2);
            }
            case ",", "thinspace" -> {
                return new Space(0.17f);
            }
            case ":", ">", "medspace" -> {
                return new Space(0.22f);
            }
            case ";", "thickspace" -> {
                return new Space(0.28f);
            }
            case " " -> {
                return new Space(0.33f);
            }
            case "!" -> {
                return new Space(-0.17f);
            }
            case "" -> {
                if (kind) return Sym.of("\\");
                throw new Problem("A \\ needs a name after it", from);
            }
            default -> {
                if (NOTHING.contains(cmd)) return null;
                if (Signs.ACCENTS.containsKey(cmd)) return new Accent(argument("what goes under it"), Signs.ACCENTS.get(cmd));
                if (Signs.FUNCTIONS.contains(cmd)) return new Sym(cmd, Look.NAME);
                String sign = Signs.BY_NAME.get(cmd);
                if (sign == null) {
                    if (kind) return new Sym("\\" + cmd, Look.TEXT);
                    throw new Problem("EDX Quill doesn't know \\" + cmd, from);
                }
                return Signs.BIG.contains(sign) ? new Big(sign, null, null, Signs.STACKED.contains(sign)) : Sym.of(sign);
            }
        }
    }

    private static Node upright(Node n) {
        return switch (n) {
            case Sym x when x.look() == Look.AUTO && Character.isLetter(x.text().codePointAt(0)) -> new Sym(x.text(), Look.UPRIGHT);
            case Row r -> {
                List<Node> l = new ArrayList<>();
                for (Node i : r.items()) {
                    Node u = upright(i);
                    if (u instanceof Sym s && s.look() == Look.UPRIGHT && !l.isEmpty() && l.getLast() instanceof Sym t && t.look() == Look.UPRIGHT) l.set(l.size() - 1, new Sym(t.text() + s.text(), Look.UPRIGHT));
                    else l.add(u);
                }
                yield new Row(l);
            }
            case Script s -> new Script(upright(s.base()), s.sub() == null ? null : upright(s.sub()), s.sup() == null ? null : upright(s.sup()));
            case Frac f -> new Frac(upright(f.over()), upright(f.under()), f.line());
            default -> n;
        };
    }

    private static Node bold(Node n) {
        return switch (n) {
            case Sym x -> new Sym(x.text(), Look.BOLD);
            case Row r -> new Row(r.items().stream().map(Tex::bold).toList());
            default -> n;
        };
    }

    private Node fence(int from) throws Problem {
        String open = bracket();
        List<Node> parts = new ArrayList<>();
        while (true) {
            parts.add(row(""));
            String cmd = peek();
            if ("middle".equals(cmd)) {
                skip(cmd);
                bracket();
            } else if ("right".equals(cmd)) {
                skip(cmd);
                return new Fence(open, bracket(), parts);
            } else {
                if (kind) return new Fence(open, "", parts);
                throw new Problem("This \\left has no \\right", from);
            }
        }
    }

    private Node grid(int from) throws Problem {
        String name = words();
        String[] sides = GRIDS.get(name);
        if (sides == null) {
            if (kind) return new Sym("\\begin{" + name + "}", Look.TEXT);
            throw new Problem("EDX Quill doesn't know \\begin{" + name + "}", from);
        }
        if (name.equals("array")) words();   // how the columns line up
        List<List<Node>> rows = new ArrayList<>();
        List<Node> now = new ArrayList<>();
        while (true) {
            now.add(row(""));
            String cmd = peek();
            if (at < s.length() && s.charAt(at) == '&') at++;
            else if ("\\".equals(cmd) || "cr".equals(cmd)) {
                skip(cmd);
                rows.add(now);
                now = new ArrayList<>();
            } else if ("end".equals(cmd)) {
                skip(cmd);
                String end = words();
                if (!end.equals(name) && !kind) throw new Problem("\\begin{" + name + "} ends with \\end{" + end + "}", from);
                break;
            } else {
                if (kind) break;
                throw new Problem("\\begin{" + name + "} has no \\end{" + name + "}", from);
            }
        }
        if (now.size() > 1 || !Node.empty(now.getFirst()) || rows.isEmpty()) rows.add(now);
        Grid g = new Grid(rows, LINES.contains(name));
        return sides[0].isEmpty() && sides[1].isEmpty() ? g : new Fence(sides[0], sides[1], List.of(g));
    }

    /** Without the blanks round it, except for one that belongs to a command: "\\ " is a space. */
    public static String trim(String tex) {
        String s = tex.strip();
        int slashes = 0;
        while (slashes < s.length() && s.charAt(s.length() - 1 - slashes) == '\\') slashes++;
        return slashes % 2 == 1 && tex.stripLeading().length() > s.length() ? s + " " : s;
    }

    // ------------------------------------------------------------------------------------------ writing

    public static String write(Node n) {
        StringBuilder b = new StringBuilder();
        put(b, n);
        return trim(b.toString());
    }

    private static void put(StringBuilder b, Node n) {
        switch (n) {
            case null -> {
            }
            case Row r -> {
                for (Node i : r.items()) {
                    if (i instanceof Row) braces(b, i);
                    else put(b, i);
                }
            }
            case Sym x -> sym(b, x);
            case Frac f -> {
                b.append(f.line() ? "\\frac" : "\\binom");
                braces(b, f.over());
                braces(b, f.under());
            }
            case Script x -> {
                base(b, x.base());
                if (x.base() instanceof Sym f && f.look() == Look.NAME && Signs.UNDER.contains(f.text()) && x.sub() != null && x.sup() == null) b.append("\\nolimits");   // beside it, not under it
                if (x.sub() != null) script(b, '_', x.sub());
                if (x.sup() != null) script(b, '^', x.sup());
            }
            case Root r -> {
                b.append("\\sqrt");
                if (!Node.empty(r.degree())) b.append('[').append(write(r.degree())).append(']');
                braces(b, r.body());
            }
            case Big g -> {
                name(b, Signs.NAME_OF.get(g.sign()));
                if (g.stacked() != Signs.STACKED.contains(g.sign()) && (g.from() != null || g.to() != null)) b.append(g.stacked() ? "\\limits" : "\\nolimits");
                if (g.from() != null) script(b, '_', g.from());
                if (g.to() != null) script(b, '^', g.to());
            }
            case Fence f -> {
                if (f.parts().size() == 1 && f.parts().getFirst() instanceof Frac x && !x.line() && f.open().equals("(") && f.close().equals(")")) {
                    put(b, x);
                    break;
                }
                if (f.parts().size() == 1 && f.parts().getFirst() instanceof Grid g) {
                    String name = null;
                    for (String k : new String[]{"pmatrix", "bmatrix", "Bmatrix", "vmatrix", "Vmatrix", "cases"}) {
                        if (GRIDS.get(k)[0].equals(f.open()) && GRIDS.get(k)[1].equals(f.close()) && LINES.contains(k) == g.lines()) name = k;
                    }
                    if (name != null) {
                        grid(b, g, name);
                        break;
                    }
                }
                b.append("\\left");
                side(b, f.open());
                for (int i = 0; i < f.parts().size(); i++) {
                    if (i > 0) b.append("\\middle|");
                    put(b, f.parts().get(i));
                }
                b.append("\\right");
                side(b, f.close());
            }
            case Accent a -> {
                boolean one = a.base() instanceof Sym x && x.text().codePointCount(0, x.text().length()) == 1;
                String cmd = switch (a.mark()) {
                    case "^" -> one ? "hat" : "widehat";
                    case "~" -> one ? "tilde" : "widetilde";
                    case "‾" -> one ? "bar" : "overline";
                    case "→" -> one ? "vec" : "overrightarrow";
                    default -> Signs.ACCENTS.entrySet().stream().filter(e -> e.getValue().equals(a.mark())).map(Map.Entry::getKey).findFirst().orElse("overline");
                };
                b.append('\\').append(cmd);
                braces(b, a.base());
            }
            case Limits l -> {
                boolean known = l.base() instanceof Sym f && f.look() == Look.NAME && Signs.UNDER.contains(f.text()) && l.over() == null
                        || l.base() instanceof Accent a && (a.mark().equals("⏞") && l.under() == null || a.mark().equals("⏟") && l.over() == null);
                if (known) {
                    put(b, l.base());
                    script(b, l.under() != null ? '_' : '^', l.under() != null ? l.under() : l.over());
                    break;
                }
                if (l.over() != null) {
                    b.append("\\overset");
                    braces(b, l.over());
                    b.append('{');
                }
                if (l.under() != null) {
                    b.append("\\underset");
                    braces(b, l.under());
                    braces(b, l.base());
                } else put(b, l.base());
                if (l.over() != null) b.append('}');
            }
            case Grid g -> grid(b, g, g.lines() ? "aligned" : "matrix");
            case Space x -> b.append(x.em() < 0 ? "\\!" : x.em() < 0.2f ? "\\," : x.em() < 0.25f ? "\\:" : x.em() < 0.3f ? "\\;" : x.em() < 0.7f ? "\\ " : x.em() < 1.5f ? "\\quad " : "\\qquad ");
        }
    }

    private static void side(StringBuilder b, String bracket) {
        if (bracket.isEmpty()) b.append('.');
        else if ("()[]|".contains(bracket)) b.append(bracket);
        else name(b, Signs.NAME_OF.getOrDefault(bracket, "vert"));
        if (Character.isLetter(b.charAt(b.length() - 1))) b.append(' ');
    }

    private static void grid(StringBuilder b, Grid g, String name) {
        b.append("\\begin{").append(name).append('}');
        for (int r = 0; r < g.rows().size(); r++) {
            if (r > 0) b.append(" \\\\ ");
            for (int c = 0; c < g.rows().get(r).size(); c++) {
                if (c > 0) b.append(" & ");
                put(b, g.rows().get(r).get(c));
            }
        }
        if (g.rows().size() > 1 && g.rows().getLast().size() == 1 && Node.empty(g.rows().getLast().getFirst())) b.append("\\\\ ");   // or it would be taken for none
        b.append("\\end{").append(name).append('}');
    }

    private static void braces(StringBuilder b, Node n) {
        b.append('{').append(write(n == null ? Node.EMPTY : n)).append('}');
    }

    private static void base(StringBuilder b, Node n) {
        if (n instanceof Sym x && (x.look() != Look.AUTO || x.text().codePointCount(0, x.text().length()) == 1 || Character.isDigit(x.text().charAt(0))) || n instanceof Fence || n instanceof Root || n instanceof Accent a && !"⏞⏟".contains(a.mark())) put(b, n);
        else braces(b, n);
    }

    private static void script(StringBuilder b, char mark, Node n) {
        if (!b.isEmpty() && b.charAt(b.length() - 1) == ' ' && b.length() > 1 && Character.isLetter(b.charAt(b.length() - 2))) b.setLength(b.length() - 1);
        List<Node> l = Node.items(n);
        if (mark == '^' && !l.isEmpty() && l.getFirst() instanceof Sym p && !p.text().isEmpty() && p.text().chars().allMatch(c -> c == '′')) {
            b.append("'".repeat(p.text().length()));
            if (l.size() == 1) return;
            n = Node.row(l.subList(1, l.size()));
        }
        b.append(mark);
        String w = write(n);
        if (w.length() == 1 && w.charAt(0) != '\\') b.append(w);
        else b.append('{').append(w).append('}');
    }

    private static void name(StringBuilder b, String name) {
        b.append('\\').append(name);
        if (Character.isLetter(name.charAt(name.length() - 1))) b.append(' ');
    }

    private static String escaped(String s) {
        return s.replace("\\", "\\\\").replace("{", "\\{").replace("}", "\\}").replace("$", "\\$");
    }

    private static void sym(StringBuilder b, Sym x) {
        switch (x.look()) {
            case TEXT -> b.append("\\text{").append(escaped(x.text())).append('}');
            case UPRIGHT -> b.append("\\mathrm{").append(escaped(x.text())).append('}');
            case NAME -> {
                if (Signs.FUNCTIONS.contains(x.text())) name(b, x.text());
                else b.append("\\operatorname{").append(escaped(x.text())).append('}');
            }
            case BOLD -> {
                b.append("\\mathbf{");
                sym(b, Sym.of(x.text()));
                while (b.charAt(b.length() - 1) == ' ') b.setLength(b.length() - 1);
                b.append('}');
            }
            case AUTO -> x.text().codePoints().forEach(c -> {
                String one = Character.toString(c);
                String[] hand = Signs.plain(c);
                if (one.equals("−")) b.append('-');
                else if (one.equals("∗")) b.append('*');
                else if ("|[](),;:!".contains(one)) b.append(one);
                else if (hand != null) b.append('\\').append(hand[0]).append('{').append(hand[1]).append('}');
                else if (Signs.NAME_OF.containsKey(one)) name(b, Signs.NAME_OF.get(one));
                else if (one.equals("~") || one.equals("^") || one.equals("_")) b.append("\\text{").append(one).append('}');
                else b.append(one);
            });
        }
    }

    // ------------------------------------------------------------------------------------------ plain words

    /** An equation as a line of plain text, as people type them: x^2, (a+b)/c, √(x). */
    public static String plain(Node n) {
        return switch (n) {
            case null -> "";
            case Row r -> {
                StringBuilder b = new StringBuilder();
                for (Node i : r.items()) {
                    String p = plain(i);
                    if (Omml.name(i) != null) {   // with what's beside it: log_2 8
                        if (!b.isEmpty() && Character.isLetterOrDigit(b.codePointBefore(b.length()))) b.append(' ');
                        b.append(p).append(' ');
                    } else if (i instanceof Sym s && Signs.kind(s.text()) == Signs.Kind.REL && !s.text().equals(":")) b.append(' ').append(p).append(' ');
                    else b.append(p);
                }
                yield b.toString().replace("  ", " ").strip();
            }
            case Sym s -> s.text();
            case Frac f -> wrap(f.over()) + (f.line() ? "/" : " over ") + wrap(f.under());
            case Script x -> plain(x.base()) + (x.sub() == null ? "" : "_" + wrap(x.sub())) + (x.sup() == null ? "" : up(x.sup()));
            case Root r -> (r.degree() == null ? "√" : plain(r.degree()).equals("3") ? "∛" : plain(r.degree()).equals("4") ? "∜" : wrap(r.degree()) + "√") + wrap(r.body());
            case Big g -> g.sign() + (g.from() == null ? "" : "_" + wrap(g.from())) + (g.to() == null ? "" : "^" + wrap(g.to())) + " ";
            case Fence f -> f.open() + String.join("|", f.parts().stream().map(Tex::plain).toList()) + f.close();
            case Accent a -> {
                String mark = switch (a.mark()) {
                    case "^" -> "\u0302";
                    case "~" -> "\u0303";
                    case "‾" -> "\u0305";
                    case "→" -> "\u20D7";
                    case "." -> "\u0307";
                    case ".." -> "\u0308";
                    case "_" -> "\u0332";
                    default -> "";
                };
                String p = plain(a.base());
                yield p.codePointCount(0, p.length()) == 1 ? java.text.Normalizer.normalize(p + mark, java.text.Normalizer.Form.NFC) : p;
            }
            case Limits l -> (l.base() instanceof Accent ? "(" + plain(l.base()) + ")" : plain(l.base())) + (l.under() == null ? "" : "_" + wrap(l.under())) + (l.over() == null ? "" : "^" + wrap(l.over()));
            case Grid g -> String.join("; ", g.rows().stream().map(r -> String.join(g.lines() ? " " : ", ", r.stream().map(Tex::plain).toList()).replace("  ", " ")).toList());
            case Space s -> s.em() > 0.1f ? " " : "";
        };
    }

    private static String up(Node n) {
        String p = plain(n);
        if (p.startsWith("′")) return p;
        return p.equals("2") ? "²" : p.equals("3") ? "³" : "^" + wrap(n);
    }

    private static String wrap(Node n) {
        String p = plain(n);
        return p.codePointCount(0, p.length()) <= 1 || p.codePoints().allMatch(Character::isLetterOrDigit) || n instanceof Fence ? p : "(" + p + ")";
    }
}
