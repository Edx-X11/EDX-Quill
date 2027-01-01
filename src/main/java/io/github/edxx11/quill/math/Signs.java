package io.github.edxx11.quill.math;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** The names of mathematical signs, and how much room each wants around it. */
final class Signs {

    private Signs() {
    }

    enum Kind { ORD, BIG, BIN, REL, OPEN, CLOSE, PUNCT }

    /** LaTeX's name for a sign (without the backslash) to the sign. */
    static final Map<String, String> BY_NAME = new LinkedHashMap<>();
    static final Map<String, String> NAME_OF = new HashMap<>();
    static final Set<String> FUNCTIONS = Set.of("sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "coth", "log", "ln", "lg", "exp", "lim",
            "max", "min", "sup", "inf", "limsup", "liminf", "det", "dim", "ker", "gcd", "deg", "arg", "hom", "Pr");
    /** Functions with what goes under them underneath. */
    static final Set<String> UNDER = Set.of("lim", "max", "min", "sup", "inf", "limsup", "liminf", "det", "gcd", "Pr");
    static final String BIG = "∑∏∐∫∬∭∮⋃⋂⨁⨂⋁⋀";
    static final String STACKED = "∑∏∐⋃⋂⨁⨂⋁⋀";
    private static final Map<Integer, Kind> KINDS = new HashMap<>();
    /** LaTeX's command for something over a letter, to the mark. */
    static final Map<String, String> ACCENTS = new LinkedHashMap<>();

    private static void add(Kind k, String pairs) {
        for (String p : pairs.strip().split("\\s+")) {
            int c = p.codePointAt(0);
            String sign = Character.toString(c);
            if (k != Kind.ORD) KINDS.put(c, k);
            for (String name : p.substring(sign.length()).split(",")) {
                if (name.isEmpty()) continue;
                BY_NAME.put(name, sign);
                NAME_OF.putIfAbsent(sign, name);   // the first name is the one that's written
            }
        }
    }

    static {
        add(Kind.ORD, """
                αalpha βbeta γgamma δdelta ϵepsilon εvarepsilon ζzeta ηeta θtheta ϑvartheta ιiota κkappa λlambda μmu νnu ξxi οomicron πpi ϖvarpi ρrho ϱvarrho σsigma ςvarsigma
                τtau υupsilon φvarphi ϕphi χchi ψpsi ωomega ΓGamma ΔDelta ΘTheta ΛLambda ΞXi ΠPi ΣSigma ΥUpsilon ΦPhi ΨPsi ΩOmega
                ∞infty ∂partial ∇nabla ℏhbar ℓell ℜRe ℑIm ℵaleph ∅emptyset,varnothing ∀forall ∃exists ∄nexists ¬neg,lnot ∠angle △triangle □square °degree ′prime
                …ldots,dots ⋯cdots ⋮vdots ⋱ddots ⊤top ⊥bot ♠spadesuit ♥heartsuit ♦diamondsuit ♣clubsuit ♯sharp ♭flat ♮natural †dagger ‡ddagger §S ¶P ©copyright £pounds ðeth ıimath ȷjmath ℘wp %% ## $$ &&""");
        add(Kind.BIG, "∑sum ∏prod ∐coprod ∫int ∬iint ∭iiint ∮oint ⋃bigcup ⋂bigcap ⨁bigoplus ⨂bigotimes ⋁bigvee ⋀bigwedge");
        add(Kind.BIN, "+ − - ± ×times ÷div ·cdot ∗ast ⋆star ∘circ •bullet ±pm ∓mp ∪cup ∩cap ∨vee,lor ∧wedge,land ⊕oplus ⊖ominus ⊗otimes ⊘oslash ⊙odot ∖setminus ⋄diamond ⊎uplus ⊓sqcap ⊔sqcup ≀wr ⨯ ∔dotplus");
        add(Kind.REL, """
                = < > ≠neq,ne ≤leq,le ≥geq,ge ≪ll ≫gg ≡equiv ∼sim ≃simeq ≅cong ≈approx ≉ ∝propto ≐doteq ≺prec ≻succ ⪯preceq ⪰succeq ∈in ∉notin ∋ni ⊂subset ⊃supset ⊆subseteq ⊇supseteq ⊄ ⊈nsubseteq ⊊subsetneq
                ∣mid ∤nmid ∥parallel ∦nparallel ⟂perp ⊢vdash ⊨models ⊣dashv ≜triangleq ≔coloneqq ∴therefore ∵because ⋈bowtie ≍asymp ⌣smile ⌢frown
                →to,rightarrow ←leftarrow,gets ↔leftrightarrow ⇒Rightarrow ⇐Leftarrow ⇔Leftrightarrow ⟶longrightarrow ⟵longleftarrow ⟹Longrightarrow,implies ⟸Longleftarrow,impliedby ⟺Longleftrightarrow,iff
                ↦mapsto ⟼longmapsto ↑uparrow ↓downarrow ↕updownarrow ⇑Uparrow ⇓Downarrow ↗nearrow ↘searrow ↙swarrow ↖nwarrow ↪hookrightarrow ↩hookleftarrow ⇌rightleftharpoons ⇀rightharpoonup ↼leftharpoonup ↛ ⇏ :""");
        add(Kind.OPEN, "( [ {{,lbrace ⟨langle ⌊lfloor ⌈lceil");
        add(Kind.CLOSE, ") ] }},rbrace ⟩rangle ⌋rfloor ⌉rceil !");
        add(Kind.PUNCT, ", ;");
        add(Kind.ORD, "‖|,Vert \\backslash |vert");
        ACCENTS.put("hat", "^");
        ACCENTS.put("widehat", "^");
        ACCENTS.put("tilde", "~");
        ACCENTS.put("widetilde", "~");
        ACCENTS.put("bar", "‾");
        ACCENTS.put("overline", "‾");
        ACCENTS.put("underline", "_");
        ACCENTS.put("vec", "→");
        ACCENTS.put("overrightarrow", "→");
        ACCENTS.put("dot", ".");
        ACCENTS.put("ddot", "..");
        ACCENTS.put("check", "ˇ");
        ACCENTS.put("breve", "˘");
        ACCENTS.put("overbrace", "⏞");
        ACCENTS.put("underbrace", "⏟");
    }

    static Kind kind(String sign) {
        if (sign.isEmpty()) return Kind.ORD;
        return KINDS.getOrDefault(sign.codePointAt(0), Kind.ORD);
    }

    // ------------------------------------------------------------------------------------------ letters in other hands

    private static final String PLAIN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final Map<Integer, Integer> ODD = Map.ofEntries(Map.entry(0x1D455, 0x210E),
            Map.entry(0x1D49D, 0x212C), Map.entry(0x1D4A0, 0x2130), Map.entry(0x1D4A1, 0x2131), Map.entry(0x1D4A3, 0x210B), Map.entry(0x1D4A4, 0x2110), Map.entry(0x1D4A7, 0x2112),
            Map.entry(0x1D4A8, 0x2133), Map.entry(0x1D4AD, 0x211B), Map.entry(0x1D4BA, 0x212F), Map.entry(0x1D4BC, 0x210A), Map.entry(0x1D4C4, 0x2134),
            Map.entry(0x1D506, 0x212D), Map.entry(0x1D50B, 0x210C), Map.entry(0x1D50C, 0x2111), Map.entry(0x1D515, 0x211C), Map.entry(0x1D51D, 0x2128),
            Map.entry(0x1D53A, 0x2102), Map.entry(0x1D53F, 0x210D), Map.entry(0x1D545, 0x2115), Map.entry(0x1D547, 0x2119), Map.entry(0x1D548, 0x211A), Map.entry(0x1D549, 0x211D), Map.entry(0x1D551, 0x2124));
    static final Map<String, Integer> HANDS = Map.of("mathbb", 0x1D538, "mathcal", 0x1D49C, "mathscr", 0x1D49C, "mathfrak", 0x1D504);
    private static final Map<Integer, String[]> HAND_OF = new HashMap<>();

    static {
        for (String h : new String[]{"mathbb", "mathcal", "mathfrak"}) {
            for (char c : PLAIN.toCharArray()) HAND_OF.put(hand(HANDS.get(h), c).codePointAt(0), new String[]{h, String.valueOf(c)});
        }
    }

    /** A letter in the alphabet that starts at {@code base}: Unicode has one of each for mathematics, with a few elsewhere. */
    static String hand(int base, int letter) {
        int i = PLAIN.indexOf(letter);
        if (i < 0) return Character.toString(letter);
        return Character.toString(ODD.getOrDefault(base + i, base + i));
    }

    /** Which alphabet and letter, for ℝ and the like, or null. */
    static String[] plain(int c) {
        return HAND_OF.get(c);
    }

    /** The slanted letter for mathematics: 𝑥 for x, 𝛼 for α. The same character if there's none. */
    static int slanted(int c) {
        if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z') return hand(0x1D434, c).codePointAt(0);
        if (c >= 'α' && c <= 'ω') return 0x1D6FC + c - 'α';
        return switch (c) {
            case '∂' -> 0x1D715;
            case 'ϵ' -> 0x1D716;
            case 'ϑ' -> 0x1D717;
            case 'ϕ' -> 0x1D719;
            case 'ϱ' -> 0x1D71A;
            case 'ϖ' -> 0x1D71B;
            case 'ı' -> 0x1D6A4;
            case 'ȷ' -> 0x1D6A5;
            default -> c;
        };
    }

    /** The other way: Word and web pages may hold 𝑥 itself. */
    static String upright(String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().forEach(c -> {
            if (c == 0x210E) b.append('h');
            else if (c >= 0x1D434 && c <= 0x1D467) b.append(PLAIN.charAt(c - 0x1D434));
            else if (c >= 0x1D6FC && c <= 0x1D714) b.append((char) ('α' + c - 0x1D6FC));
            else b.appendCodePoint(c == 0x1D715 ? '∂' : c == 0x1D716 ? 'ϵ' : c == 0x1D719 ? 'ϕ' : c);
        });
        return b.toString();
    }
}
