// Equations as they're typed: LaTeX to and from Word's own kind (Office Math). The same as Tex.java, Signs.java and
// Omml.java in the version for computers, and tested against them: what one writes, the other reads.
//
// An equation is a tree: row(items), sym(text, look), frac(over, under, line), script(base, sub, sup), root(body, degree),
// big(sign, from, to, stacked), fence(open, close, parts), accent(base, mark), limits(base, under, over), grid(rows, lines), space(em).

export const M = "http://schemas.openxmlformats.org/officeDocument/2006/math";
const W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
const row = items => ({ k: "row", items }), sym = (text, look = "auto") => ({ k: "sym", text, look }), space = em => ({ k: "space", em });
const EMPTY = row([]), none = n => !n || n.k === "row" && !n.items.length, one = l => l.length === 1 ? l[0] : row(l), items = n => !n ? [] : n.k === "row" ? n.items : [n];
const script = (base, sub, sup) => ({ k: "script", base, sub, sup }), limits = (base, under, over) => ({ k: "limits", base, under, over }), accent = (base, mark) => ({ k: "accent", base, mark });
const big = (sign, from, to, stacked) => ({ k: "big", sign, from, to, stacked }), fence = (open, close, parts) => ({ k: "fence", open, close, parts }), grid = (rows, lines) => ({ k: "grid", rows, lines }), frac = (over, under, line) => ({ k: "frac", over, under, line });

// ---------------------------------------------------------------------------------------------- signs

const words = s => new Set(s.split(" ")), NAMES = new Map(), NAME_OF = new Map(), KIND = new Map();
const FUNCTIONS = words("sin cos tan cot sec csc arcsin arccos arctan sinh cosh tanh coth log ln lg exp lim max min sup inf limsup liminf det dim ker gcd deg arg hom Pr"), UNDER = words("lim max min sup inf limsup liminf det gcd Pr");
const BIG = "∑∏∐∫∬∭∮⋃⋂⨁⨂⋁⋀", STACKED = "∑∏∐⋃⋂⨁⨂⋁⋀";
const ACCENTS = new Map("hat^ widehat^ tilde~ widetilde~ bar‾ overline‾ underline_ vec→ overrightarrow→ dot. ddot.. checkˇ breve˘ overbrace⏞ underbrace⏟".split(" ").map(s => /^([a-z]+)(.+)$/.exec(s).slice(1)));
for (const [kind, list] of Object.entries({
  ord: "αalpha βbeta γgamma δdelta ϵepsilon εvarepsilon ζzeta ηeta θtheta ϑvartheta ιiota κkappa λlambda μmu νnu ξxi οomicron πpi ϖvarpi ρrho ϱvarrho σsigma ςvarsigma τtau υupsilon φvarphi ϕphi χchi ψpsi ωomega ΓGamma ΔDelta ΘTheta ΛLambda ΞXi ΠPi ΣSigma ΥUpsilon ΦPhi ΨPsi ΩOmega ∞infty ∂partial ∇nabla ℏhbar ℓell ℜRe ℑIm ℵaleph ∅emptyset,varnothing ∀forall ∃exists ∄nexists ¬neg,lnot ∠angle △triangle □square °degree ′prime …ldots,dots ⋯cdots ⋮vdots ⋱ddots ⊤top ⊥bot ♠spadesuit ♥heartsuit ♦diamondsuit ♣clubsuit ♯sharp ♭flat ♮natural †dagger ‡ddagger §S ¶P ©copyright £pounds ðeth ıimath ȷjmath ℘wp %% ## $$ && ‖|,Vert \\backslash |vert",
  big: "∑sum ∏prod ∐coprod ∫int ∬iint ∭iiint ∮oint ⋃bigcup ⋂bigcap ⨁bigoplus ⨂bigotimes ⋁bigvee ⋀bigwedge",
  bin: "+ − - ± ×times ÷div ·cdot ∗ast ⋆star ∘circ •bullet ±pm ∓mp ∪cup ∩cap ∨vee,lor ∧wedge,land ⊕oplus ⊖ominus ⊗otimes ⊘oslash ⊙odot ∖setminus ⋄diamond ⊎uplus ⊓sqcap ⊔sqcup ≀wr ⨯ ∔dotplus",
  rel: "= < > ≠neq,ne ≤leq,le ≥geq,ge ≪ll ≫gg ≡equiv ∼sim ≃simeq ≅cong ≈approx ≉ ∝propto ≐doteq ≺prec ≻succ ⪯preceq ⪰succeq ∈in ∉notin ∋ni ⊂subset ⊃supset ⊆subseteq ⊇supseteq ⊄ ⊈nsubseteq ⊊subsetneq ∣mid ∤nmid ∥parallel ∦nparallel ⟂perp ⊢vdash ⊨models ⊣dashv ≜triangleq ≔coloneqq ∴therefore ∵because ⋈bowtie ≍asymp ⌣smile ⌢frown →to,rightarrow ←leftarrow,gets ↔leftrightarrow ⇒Rightarrow ⇐Leftarrow ⇔Leftrightarrow ⟶longrightarrow ⟵longleftarrow ⟹Longrightarrow,implies ⟸Longleftarrow,impliedby ⟺Longleftrightarrow,iff ↦mapsto ⟼longmapsto ↑uparrow ↓downarrow ↕updownarrow ⇑Uparrow ⇓Downarrow ↗nearrow ↘searrow ↙swarrow ↖nwarrow ↪hookrightarrow ↩hookleftarrow ⇌rightleftharpoons ⇀rightharpoonup ↼leftharpoonup ↛ ⇏ :",
  open: "( [ {{,lbrace ⟨langle ⌊lfloor ⌈lceil", close: ") ] }},rbrace ⟩rangle ⌋rfloor ⌉rceil !", punct: ", ;",
})) for (const p of list.split(" ")) { const sign = String.fromCodePoint(p.codePointAt(0)); if (kind !== "ord") KIND.set(sign, kind); for (const n of p.slice(sign.length).split(",")) if (n) { NAMES.set(n, sign); if (!NAME_OF.has(sign)) NAME_OF.set(sign, n); } }
const kindOf = s => KIND.get(s ? String.fromCodePoint(s.codePointAt(0)) : "") || "ord";

// ℝ, 𝒜 and the like: each alphabet starts somewhere, with a few of its letters elsewhere
const PLAIN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz", HANDS = { mathbb: 0x1D538, mathcal: 0x1D49C, mathscr: 0x1D49C, mathfrak: 0x1D504 };
const ODD = new Map([[0x1D455, 0x210E], [0x1D49D, 0x212C], [0x1D4A0, 0x2130], [0x1D4A1, 0x2131], [0x1D4A3, 0x210B], [0x1D4A4, 0x2110], [0x1D4A7, 0x2112], [0x1D4A8, 0x2133], [0x1D4AD, 0x211B], [0x1D4BA, 0x212F], [0x1D4BC, 0x210A], [0x1D4C4, 0x2134], [0x1D506, 0x212D], [0x1D50B, 0x210C], [0x1D50C, 0x2111], [0x1D515, 0x211C], [0x1D51D, 0x2128], [0x1D53A, 0x2102], [0x1D53F, 0x210D], [0x1D545, 0x2115], [0x1D547, 0x2119], [0x1D548, 0x211A], [0x1D549, 0x211D], [0x1D551, 0x2124]]);
const hand = (base, c) => { const i = PLAIN.indexOf(c); return i < 0 ? c : String.fromCodePoint(ODD.get(base + i) ?? base + i); };
const HAND_OF = new Map(["mathbb", "mathcal", "mathfrak"].flatMap(h => [...PLAIN].map(c => [hand(HANDS[h], c), [h, c]])));
const upright = s => [...s].map(ch => { const c = ch.codePointAt(0); return c === 0x210E ? "h" : c >= 0x1D434 && c <= 0x1D467 ? PLAIN[c - 0x1D434] : c >= 0x1D6FC && c <= 0x1D714 ? String.fromCharCode(0x3B1 + c - 0x1D6FC) : c === 0x1D715 ? "∂" : c === 0x1D716 ? "ϵ" : c === 0x1D719 ? "ϕ" : ch; }).join("");

// ---------------------------------------------------------------------------------------------- reading LaTeX

/** Something that can't be read. `at` is where. */
export class Problem extends Error { constructor(message, at) { super(message); this.at = at; } }

const GRIDS = { matrix: ["", ""], smallmatrix: ["", ""], array: ["", ""], pmatrix: ["(", ")"], bmatrix: ["[", "]"], Bmatrix: ["{", "}"], vmatrix: ["|", "|"], Vmatrix: ["‖", "‖"], cases: ["{", ""] };
const LINES = words("cases aligned align align* gathered split gather gather* equation equation*"); for (const n of LINES) GRIDS[n] ||= ["", ""];
const NOTHING = words("displaystyle textstyle scriptstyle limits nolimits big Big bigg Bigg bigl bigr Bigl Bigr nonumber notag hline");
const SPACES = { quad: 1, qquad: 2, ",": .17, thinspace: .17, ":": .22, ">": .22, medspace: .22, ";": .28, thickspace: .28, " ": .33, "!": -.17 };
const L1 = /^\p{L}$/u, digit = c => c >= "0" && c <= "9", has = (o, k) => Object.prototype.hasOwnProperty.call(o, k);

class Reader {
  constructor(s) { this.s = s; this.at = 0; this.deep = 0; }
  no(m, at = Math.min(this.at, this.s.length)) { throw new Problem(m, at); }
  get c() { return this.s[this.at]; } get over() { return this.at >= this.s.length; }
  blanks() { for (; !this.over; this.at++) { if (this.c === "%") { while (!this.over && this.c !== "\n") this.at++; if (this.over) return; } else if (!/\s/.test(this.c)) return; } }
  /** The command here without its backslash, or null. Doesn't move. */
  peek() { return this.c !== "\\" ? null : (/^(?:[a-zA-Z]+|[^])/u.exec(this.s.slice(this.at + 1, this.at + 60)) || [""])[0]; }
  skip(c) { this.at += c.length + 1; }

  /** Everything up to a }, an &, a new line, or `stop`. */
  row(stop) {
    if (++this.deep > 120) this.no("There's too much inside one another"); const out = [];
    for (;;) {
      this.blanks(); if (this.over || this.c === "}" || this.c === "&" || stop && this.c === stop) break;
      const k = this.peek(); if (k !== null && ["\\", "cr", "end", "right", "middle"].includes(k)) break;
      const n = this.scripts(this.atom()); if (n) out.push(...items(n));
    }
    this.deep--; return one(out);
  }

  /** Takes in the ^, _ and ' that follow something. */
  scripts(base) {
    let sub = null, sup = null, primes = "", stacked = null;
    for (;;) {
      this.blanks(); if (this.over) break; const c = this.c, k = this.peek();
      if (k === "limits" || k === "nolimits") { this.skip(k); stacked = k === "limits"; }
      else if (c === "'" || c === "′") { this.at++; primes += "′"; }
      else if (c === "^" || c === "_") {
        const where = this.at++; if (c === "^" ? sup : sub) this.no(`Two ${c === "^" ? "raised" : "lowered"} parts in a row: put { } round them`, where);
        const a = this.argument(c === "^" ? "what's raised" : "what's lowered"); if (c === "^") sup = a; else sub = a;
      } else break;
    }
    if (primes) sup = one([sym(primes), ...items(sup)]);
    if (base?.k === "big") return big(base.sign, sub, sup, stacked ?? base.stacked);
    if (!sub && !sup) return base; base ||= EMPTY;
    if (base.k === "accent" && base.mark === "⏞" && !sub) return limits(base, null, sup); if (base.k === "accent" && base.mark === "⏟" && !sup) return limits(base, sub, null);
    return base.k === "sym" && base.look === "name" && UNDER.has(base.text) && !sup && stacked !== false || stacked ? limits(base, sub, sup) : script(base, sub, sup);
  }

  /** What a command is about: something in { }, or the one thing that follows. */
  argument(what) {
    this.blanks(); if (this.over || this.c === "}" || this.c === "&") this.no("Missing: " + what);
    if (this.c === "{") return this.group(); if (digit(this.c)) return sym(this.s[this.at++]); return this.atom() || EMPTY; // x^23 is x²3
  }
  group() { const from = this.at++, n = this.row(""); if (this.c !== "}") this.no("This { has no }", from); this.at++; return n; }

  /** The words in { }, just as they are. */
  words() {
    this.blanks(); if (this.c !== "{") this.no("Put the words in { }"); const from = this.at++; let b = "";
    for (let open = 1; !this.over; this.at++) { const c = this.c; if (c === "\\" && this.at + 1 < this.s.length && "{}%$#&_ \\".includes(this.s[this.at + 1])) { b += this.s[++this.at]; continue; } if (c === "{") open++; else if (c === "}") { if (--open === 0) { this.at++; return b; } } else b += c; }
    this.no("This { has no }", from);
  }

  /** A bracket after \left or \right: "." is none. */
  bracket() {
    this.blanks(); if (this.over) this.no("Missing: a bracket"); const k = this.peek(); if (k !== null) { if (!NAMES.has(k)) this.no("That isn't a bracket: \\" + k); this.skip(k); return NAMES.get(k); }
    const c = this.s[this.at++]; return c === "." ? "" : c === "<" ? "⟨" : c === ">" ? "⟩" : c;
  }

  atom() {
    this.blanks(); if (this.over) return null; const from = this.at, c = this.c, s = this.s;
    if (c === "{") return this.group(); if (c === "^" || c === "_" || c === "'") return null;
    if (digit(c)) { const n = /^\d+(?:[.,]\d+)*/.exec(s.slice(from))[0]; this.at += n.length; return sym(n); }
    if (c !== "\\") {
      const g = String.fromCodePoint(s.codePointAt(from)); this.at += g.length;
      if (c === "-") return sym("−"); if (c === "*") return sym("∗"); if (c === "~") return space(.33); if (c === "$") this.no("No $ needed: this is an equation already (for a dollar sign, write \\$)", from);
      return BIG.includes(g) ? big(g, null, null, STACKED.includes(g)) : sym(g);
    }
    const k = this.peek(); this.skip(k);
    switch (k) {
      case "frac": case "dfrac": case "tfrac": case "cfrac": { const o = this.argument("the top of the fraction"); return frac(o, this.argument("the bottom of the fraction"), true); }
      case "binom": case "dbinom": case "tbinom": case "choose": { const o = this.argument("the top"); return fence("(", ")", [frac(o, this.argument("the bottom"), false)]); }
      case "sqrt": { this.blanks(); let d = null; if (this.c === "[") { this.at++; d = this.row("]"); if (this.c === "]") this.at++; else this.no("This [ has no ]", from); } return { k: "root", body: this.argument("what the root is of"), degree: none(d) ? null : d }; }
      case "left": return this.fence(from); case "begin": return this.grid(from);
      case "text": case "textrm": case "textit": case "mbox": return sym(this.words(), "text");
      case "mathrm": case "operatorname": case "textnormal": { const back = this.at, w = this.words(); if (!/^[\p{L} -]*$/u.test(w)) { this.at = back; return up(this.argument("the letters")); } return sym(w, k === "operatorname" || FUNCTIONS.has(w) ? "name" : "upright"); }
      case "mathbf": case "boldsymbol": case "bm": case "textbf": return bold(this.argument("what's bold"));
      case "mathit": return this.argument("the letters");
      case "mathbb": case "mathcal": case "mathscr": case "mathfrak": { this.blanks(); const w = !this.over && this.c !== "{" ? s[this.at++] : this.words(); return one([...w].map(x => sym(hand(HANDS[k], x)))); }
      case "overset": case "stackrel": { const o = this.argument("what goes above"); return limits(this.argument("what it's above"), null, o); }
      case "underset": { const u = this.argument("what goes below"); return limits(this.argument("what it's below"), u, null); }
      case "not": { const n = this.atom(); return n?.k === "sym" ? sym((n.text + "\u0338").normalize("NFC"), n.look) : n; }
      case "pmod": return row([space(1), sym("("), sym("mod", "name"), this.argument("the number"), sym(")")]);
      case "bmod": case "mod": return sym("mod", "name"); case "": this.no("A \\ needs a name after it", from);
    }
    if (has(SPACES, k)) return space(SPACES[k]); if (NOTHING.has(k)) return null; if (ACCENTS.has(k)) return accent(this.argument("what goes under it"), ACCENTS.get(k)); if (FUNCTIONS.has(k)) return sym(k, "name");
    const g = NAMES.get(k); if (!g) this.no("EDX Quill doesn't know \\" + k, from); return BIG.includes(g) ? big(g, null, null, STACKED.includes(g)) : sym(g);
  }

  fence(from) {
    const open = this.bracket(), parts = [];
    for (;;) { parts.push(this.row("")); const k = this.peek(); if (k === "middle") { this.skip(k); this.bracket(); } else if (k === "right") { this.skip(k); return fence(open, this.bracket(), parts); } else this.no("This \\left has no \\right", from); }
  }

  grid(from) {
    const name = this.words(); if (!has(GRIDS, name)) this.no(`EDX Quill doesn't know \\begin{${name}}`, from); if (name === "array") this.words(); const rows = []; let now = [];
    for (;;) {
      now.push(this.row("")); const k = this.peek();
      if (this.c === "&") this.at++; else if (k === "\\" || k === "cr") { this.skip(k); rows.push(now); now = []; }
      else if (k === "end") { this.skip(k); const end = this.words(); if (end !== name) this.no(`\\begin{${name}} ends with \\end{${end}}`, from); break; } else this.no(`\\begin{${name}} has no \\end{${name}}`, from);
    }
    if (now.length > 1 || !none(now[0]) || !rows.length) rows.push(now); const g = grid(rows, LINES.has(name)), [a, z] = GRIDS[name]; return a || z ? fence(a, z, [g]) : g;
  }
}

const up = n => n.k === "sym" ? n.look === "auto" && L1.test(String.fromCodePoint(n.text.codePointAt(0))) ? sym(n.text, "upright") : n
  : n.k === "row" ? row(n.items.map(up).reduce((l, u) => { const t = l.at(-1); if (u.k === "sym" && u.look === "upright" && t?.k === "sym" && t.look === "upright") l[l.length - 1] = sym(t.text + u.text, "upright"); else l.push(u); return l; }, []))
  : n.k === "script" ? script(up(n.base), n.sub && up(n.sub), n.sup && up(n.sup)) : n.k === "frac" ? frac(up(n.over), up(n.under), n.line) : n;
const bold = n => n.k === "sym" ? sym(n.text, "bold") : n.k === "row" ? row(n.items.map(bold)) : n;

/** Reads LaTeX. Throws a Problem that says what's wrong with it. */
export function parse(tex) { const r = new Reader(tex), n = r.row(""); if (!r.over) r.no(r.c === "}" ? "There's a } without its {" : "This doesn't belong here: " + r.c); return n; }

// ---------------------------------------------------------------------------------------------- writing LaTeX

const letter = c => !!c && L1.test(c), single = s => [...s].length === 1;

/** The LaTeX for an equation. */
export function write(n) { const b = { s: "" }; put(b, n); return trim(b.s); }
/** Without the blanks round it, except for one that belongs to a command: "\\ " is a space. */
export function trim(t) { const s = t.trim(); return /(?:^|[^\\])(?:\\\\)*\\$/.test(s) && t.trimStart().length > s.length ? s + " " : s; }

function put(b, n) {
  if (!n) return;
  switch (n.k) {
    case "row": for (const i of n.items) if (i.k === "row") braces(b, i); else put(b, i); break;
    case "sym": putSym(b, n); break;
    case "frac": b.s += n.line ? "\\frac" : "\\binom"; braces(b, n.over); braces(b, n.under); break;
    case "script": base(b, n.base); if (n.base.k === "sym" && n.base.look === "name" && UNDER.has(n.base.text) && n.sub && !n.sup) b.s += "\\nolimits"; if (n.sub) scr(b, "_", n.sub); if (n.sup) scr(b, "^", n.sup); break;
    case "root": b.s += "\\sqrt"; if (!none(n.degree)) b.s += `[${write(n.degree)}]`; braces(b, n.body); break;
    case "big": name(b, NAME_OF.get(n.sign)); if (n.stacked !== STACKED.includes(n.sign) && (n.from || n.to)) b.s += n.stacked ? "\\limits" : "\\nolimits"; if (n.from) scr(b, "_", n.from); if (n.to) scr(b, "^", n.to); break;
    case "fence": {
      const [p] = n.parts; if (n.parts.length === 1 && p.k === "frac" && !p.line && n.open === "(" && n.close === ")") { put(b, p); break; }
      if (n.parts.length === 1 && p.k === "grid") { const k = ["pmatrix", "bmatrix", "Bmatrix", "vmatrix", "Vmatrix", "cases"].find(k => GRIDS[k][0] === n.open && GRIDS[k][1] === n.close && LINES.has(k) === p.lines); if (k) { putGrid(b, p, k); break; } }
      b.s += "\\left"; side(b, n.open); n.parts.forEach((x, i) => { if (i) b.s += "\\middle|"; put(b, x); }); b.s += "\\right"; side(b, n.close); break;
    }
    case "accent": { const o = n.base?.k === "sym" && single(n.base.text); b.s += "\\" + ({ "^": o ? "hat" : "widehat", "~": o ? "tilde" : "widetilde", "‾": o ? "bar" : "overline", "→": o ? "vec" : "overrightarrow" }[n.mark] || [...ACCENTS].find(e => e[1] === n.mark)?.[0] || "overline"); braces(b, n.base); break; }
    case "limits": {
      const a = n.base; if (a?.k === "sym" && a.look === "name" && UNDER.has(a.text) && !n.over || a?.k === "accent" && (a.mark === "⏞" && !n.under || a.mark === "⏟" && !n.over)) { put(b, a); scr(b, n.under ? "_" : "^", n.under || n.over); break; }
      if (n.over) { b.s += "\\overset"; braces(b, n.over); b.s += "{"; } if (n.under) { b.s += "\\underset"; braces(b, n.under); braces(b, a); } else put(b, a); if (n.over) b.s += "}"; break;
    }
    case "grid": putGrid(b, n, n.lines ? "aligned" : "matrix"); break;
    case "space": b.s += n.em < 0 ? "\\!" : n.em < .2 ? "\\," : n.em < .25 ? "\\:" : n.em < .3 ? "\\;" : n.em < .7 ? "\\ " : n.em < 1.5 ? "\\quad " : "\\qquad ";
  }
}
function side(b, c) { if (!c) b.s += "."; else if ("()[]|".includes(c)) b.s += c; else name(b, NAME_OF.get(c) || "vert"); if (letter(b.s.at(-1))) b.s += " "; }
function putGrid(b, g, n) { b.s += `\\begin{${n}}`; g.rows.forEach((r, y) => { if (y) b.s += " \\\\ "; r.forEach((c, x) => { if (x) b.s += " & "; put(b, c); }); }); if (g.rows.length > 1 && g.rows.at(-1).length === 1 && none(g.rows.at(-1)[0])) b.s += "\\\\ "; b.s += `\\end{${n}}`; }
function braces(b, n) { b.s += "{" + write(n || EMPTY) + "}"; }
function base(b, n) { if (n?.k === "sym" && (n.look !== "auto" || single(n.text) || digit(n.text[0])) || n?.k === "fence" || n?.k === "root" || n?.k === "accent" && !"⏞⏟".includes(n.mark)) put(b, n); else braces(b, n); }
function scr(b, mark, n) {
  if (b.s.length > 1 && b.s.at(-1) === " " && letter(b.s.at(-2))) b.s = b.s.slice(0, -1); const l = items(n);
  if (mark === "^" && l[0]?.k === "sym" && /^′+$/.test(l[0].text)) { b.s += "'".repeat(l[0].text.length); if (l.length === 1) return; n = one(l.slice(1)); }
  const w = write(n); b.s += mark + (w.length === 1 && w !== "\\" ? w : `{${w}}`);
}
function name(b, n) { b.s += "\\" + n; if (letter(n.at(-1))) b.s += " "; }
const safe = s => s.replaceAll("\\", "\\\\").replaceAll("{", "\\{").replaceAll("}", "\\}").replaceAll("$", "\\$");
function putSym(b, x) {
  if (x.look === "text") b.s += `\\text{${safe(x.text)}}`; else if (x.look === "upright") b.s += `\\mathrm{${safe(x.text)}}`;
  else if (x.look === "name") { if (FUNCTIONS.has(x.text)) name(b, x.text); else b.s += `\\operatorname{${safe(x.text)}}`; }
  else if (x.look === "bold") { b.s += "\\mathbf{"; putSym(b, sym(x.text)); b.s = b.s.replace(/ +$/, "") + "}"; }
  else for (const c of x.text) { const h = HAND_OF.get(c); if (c === "−") b.s += "-"; else if (c === "∗") b.s += "*"; else if ("|[](),;:!".includes(c)) b.s += c; else if (h) b.s += `\\${h[0]}{${h[1]}}`; else if (NAME_OF.has(c)) name(b, NAME_OF.get(c)); else b.s += "~^_".includes(c) ? `\\text{${c}}` : c; }
}

/** An equation as a line of plain text, as people type them: x², (a+b)/c, √x. */
export function plain(n) {
  if (!n) return "";
  switch (n.k) {
    case "row": { let b = ""; for (const i of n.items) { const p = plain(i); if (nameIn(i) !== null) b += (/[\p{L}\p{Nd}]$/u.test(b) ? " " : "") + p + " "; else b += i.k === "sym" && i.text !== ":" && kindOf(i.text) === "rel" ? ` ${p} ` : p; } return b.replaceAll("  ", " ").trim(); }
    case "sym": return n.text; case "frac": return wrap(n.over) + (n.line ? "/" : " over ") + wrap(n.under);
    case "script": { const s = n.sup && plain(n.sup); return plain(n.base) + (n.sub ? "_" + wrap(n.sub) : "") + (!n.sup ? "" : s.startsWith("′") ? s : s === "2" ? "²" : s === "3" ? "³" : "^" + wrap(n.sup)); }
    case "root": { const d = n.degree && plain(n.degree); return (!n.degree ? "√" : d === "3" ? "∛" : d === "4" ? "∜" : wrap(n.degree) + "√") + wrap(n.body); }
    case "big": return n.sign + (n.from ? "_" + wrap(n.from) : "") + (n.to ? "^" + wrap(n.to) : "") + " "; case "fence": return n.open + n.parts.map(plain).join("|") + n.close;
    case "accent": { const p = plain(n.base); return single(p) ? (p + ({ "^": "\u0302", "~": "\u0303", "‾": "\u0305", "→": "\u20D7", ".": "\u0307", "..": "\u0308", "_": "\u0332" }[n.mark] || "")).normalize("NFC") : p; }
    case "limits": return (n.base?.k === "accent" ? `(${plain(n.base)})` : plain(n.base)) + (n.under ? "_" + wrap(n.under) : "") + (n.over ? "^" + wrap(n.over) : "");
    case "grid": return n.rows.map(r => r.map(plain).join(n.lines ? " " : ", ").replaceAll("  ", " ")).join("; "); default: return n.em > .1 ? " " : "";
  }
}
const wrap = n => { const p = plain(n); return [...p].length <= 1 || /^[\p{L}\p{Nd}]*$/u.test(p) || n.k === "fence" ? p : `(${p})`; };

// ---------------------------------------------------------------------------------------------- Word's own kind

const child = (e, n) => e && [...e.children].find(c => c.localName === n), setting = (e, p, n) => { const v = child(child(e, p), n); return v ? [...v.attributes].find(a => a.localName === "val")?.value ?? "" : null; }, on = v => v !== null && !/^(0|off|false)$/.test(v);
const inside = e => { const out = []; if (e) for (const c of e.children) add(out, c); return out; }, part = (e, n) => one(inside(child(e, n))), some = n => none(n) ? null : n, side1 = c => ({ "∥": "‖", "〈": "⟨", "〉": "⟩" })[c] || c;
const MARKS = new Map([["\u0302^ˆ", "^"], ["\u0303~˜", "~"], ["\u0304\u0305‾¯", "‾"], ["\u20D7→\u20D1", "→"], ["\u0307˙", "."], ["\u0308¨", ".."], ["\u030Cˇ", "ˇ"], ["\u0306˘", "˘"]].flatMap(([l, m]) => [...l].map(c => [c, m])));
const named = n => n.k === "sym" && n.look !== "text" && /^\p{L}*$/u.test(n.text) ? sym(n.text, "name") : n.k === "script" ? script(named(n.base), n.sub, n.sup) : n.k === "limits" ? limits(named(n.base), n.under, n.over) : n;

/** The equation in an m:oMath element. */
export const read = e => one(inside(e));

function add(out, e) {
  switch (e.localName) {
    case "r": run(out, e); break;
    case "f": { const t = setting(e, "fPr", "type"), o = part(e, "num"), u = part(e, "den"); if (t === "lin") out.push(...items(o), sym("/"), ...items(u)); else out.push(frac(o, u, t !== "noBar")); break; }
    case "sSup": out.push(script(part(e, "e"), null, part(e, "sup"))); break; case "sSub": out.push(script(part(e, "e"), part(e, "sub"), null)); break; case "sSubSup": out.push(script(part(e, "e"), part(e, "sub"), part(e, "sup"))); break;
    case "sPre": out.push(script(EMPTY, part(e, "sub"), part(e, "sup")), ...inside(child(e, "e"))); break;
    case "rad": { const d = part(e, "deg"); out.push({ k: "root", body: part(e, "e"), degree: on(setting(e, "radPr", "degHide")) ? null : some(d) }); break; }
    case "nary": {
      const g = setting(e, "naryPr", "chr") || "∫", at = setting(e, "naryPr", "limLoc"), from = some(part(e, "sub")), to = some(part(e, "sup"));
      out.push(BIG.includes(g) ? big(g, on(setting(e, "naryPr", "subHide")) ? null : from, on(setting(e, "naryPr", "supHide")) ? null : to, at === null ? STACKED.includes(g) : at === "undOvr") : limits(sym(g), from, to), ...inside(child(e, "e"))); break;
    }
    case "d": { const a = setting(e, "dPr", "begChr"), z = setting(e, "dPr", "endChr"); out.push(fence(a === null ? "(" : side1(a), z === null ? ")" : side1(z), [...e.children].filter(c => c.localName === "e").map(read))); break; }
    case "acc": { const m = setting(e, "accPr", "chr"), b = part(e, "e"), k = m === null ? "^" : MARKS.get(m); out.push(k ? accent(b, k) : limits(b, null, sym(m))); break; }
    case "bar": out.push(accent(part(e, "e"), setting(e, "barPr", "pos") === "top" ? "‾" : "_")); break;
    case "groupChr": { const m = setting(e, "groupChrPr", "chr"), top = setting(e, "groupChrPr", "pos") === "top", b = part(e, "e"); out.push(m === null || m === "⏟" || m === "⏞" ? accent(b, top ? "⏞" : "⏟") : m === "→" && top ? accent(b, "→") : top ? limits(b, null, sym(m)) : limits(b, sym(m), null)); break; }
    case "limLow": { const b = part(e, "e"), l = part(e, "lim"); out.push(b.k === "limits" && !b.under ? limits(b.base, l, b.over) : limits(b, l, null)); break; }
    case "limUpp": { const b = part(e, "e"), l = part(e, "lim"); out.push(b.k === "limits" && !b.over ? limits(b.base, b.under, l) : limits(b, null, l)); break; }
    case "func": out.push(...inside(child(e, "fName")).map(named), ...inside(child(e, "e"))); break;
    case "m": out.push(grid([...e.children].filter(r => r.localName === "mr").map(r => [...r.children].filter(c => c.localName === "e").map(read)), false)); break;
    case "eqArr": out.push(grid([...e.children].filter(c => c.localName === "e").map(c => { const cells = [[]]; for (const n of inside(c)) if (n.k === "sym" && n.text === "&") cells.push([]); else cells.at(-1).push(n); return cells.map(one); }), true)); break; // Word lines them up at an & in the text
    case "phant": if (setting(e, "phantPr", "show") !== "0") out.push(...inside(child(e, "e"))); break;
    case "oMath": case "box": case "borderBox": case "ins": case "moveTo": case "hyperlink": case "smartTag": case "sdt": case "sdtContent": case "e": case "num": case "den": out.push(...inside(e));
  }
}

function run(out, e) {
  const t = [...e.children].filter(c => c.localName === "t").map(c => c.textContent).join(""); if (!t) return; let look = "auto";
  if (child(e, "rPr")) {
    const sty = setting(e, "rPr", "sty"); look = on(setting(e, "rPr", "nor")) ? "text" : sty === "p" ? "upright" : sty === "b" || sty === "bi" ? "bold" : "auto";
    const h = { "double-struck": "mathbb", script: "mathcal", fraktur: "mathfrak" }[setting(e, "rPr", "scr")]; if (h) { for (const c of t) out.push(sym(hand(HANDS[h], c))); return; }
  }
  letters(out, t, look);
}

/** Splits text into letters, whole numbers, and whole words where they belong together. */
function letters(out, t, look) {
  const s = upright(t); if (look === "text") { out.push(sym(s, look)); return; }
  for (const w of s.match(look === "upright" ? /\p{Nd}+(?:[.,]\p{Nd}+)*|\p{L}+|[^]/gu : /\p{Nd}+(?:[.,]\p{Nd}+)*|[^]/gu) || []) {
    const c = w.codePointAt(0), l = out.at(-1);
    if (/^\p{Nd}/u.test(w)) out.push(sym(w, look === "upright" ? "auto" : look)); else if (look === "upright" && /^\p{L}/u.test(w)) out.push(sym(w, FUNCTIONS.has(w) ? "name" : look));
    else if (/^[\s\p{Z}]/u.test(w)) out.push(space({ 0x2003: 1, 0x2009: .17, 0x205F: .22, 0x2005: .28 }[c] ?? .33));
    else if (c !== 0x2061 && c !== 0x2062 && c !== 0x200B) { const g = w === "-" || w === "–" ? "−" : w === "*" ? "∗" : w; if (BIG.includes(g)) out.push(big(g, null, null, STACKED.includes(g))); else if (g === "′" && l?.k === "sym" && l.text.startsWith("′")) out[out.length - 1] = sym(l.text + "′"); else out.push(sym(g, L1.test(g) || look === "bold" ? look : "auto")); }
  }
}

const esc = s => s.replace(/[\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]/g, "").replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]), gap = n => n.em <= 0 ? "" : n.em < .2 ? "\u2009" : n.em < .25 ? "\u205F" : n.em < .3 ? "\u2005" : n.em < .7 ? "\u00A0" : "\u2003".repeat(Math.max(1, Math.round(n.em)));
const nameIn = n => n?.k === "sym" ? n.look === "name" ? n.text : null : n?.k === "script" || n?.k === "limits" ? nameIn(n.base) : null;
const box = (n, x) => `<m:${n}>${list(items(x))}</m:${n}>`, rel = n => n.k === "sym" && n.look === "auto" && kindOf(n.text) === "rel";
const text = (s, look) => !s ? "" : "<m:r>" + ({ text: "<m:rPr><m:nor/></m:rPr>", upright: '<m:rPr><m:sty m:val="p"/></m:rPr>', name: '<m:rPr><m:sty m:val="p"/></m:rPr>', bold: '<m:rPr><m:sty m:val="b"/></m:rPr>' }[look] || "") + `<w:rPr><w:rFonts w:ascii="Cambria Math" w:hAnsi="Cambria Math"/></w:rPr><m:t xml:space="preserve">${esc(s)}</m:t></m:r>`;

/** The equation as an m:oMath element, in text. */
export const omml = n => `<m:oMath xmlns:m="${M}" xmlns:w="${W}">${list(items(n))}</m:oMath>`;

function list(l) {
  let b = "", t = "", look = "auto"; const flush = () => { b += text(t, look); t = ""; };
  for (let i = 0; i < l.length; i++) {
    const n = l[i], w = n.k === "space" ? gap(n) : n.k === "sym" && n.look !== "name" ? n.text : n.k === "big" && !n.from && !n.to && i === l.length - 1 ? n.sign : null;
    if (w !== null) { const now = n.k === "sym" ? n.look : t ? look : "auto"; if (now !== look && t) flush(); look = now; t += w; continue; }
    flush(); let to = i + 1;
    if (n.k === "big") { // what it's of: everything up to an = or the like
      while (to < l.length && !rel(l[to])) to++;
      b += `<m:nary><m:naryPr><m:chr m:val="${n.sign}"/><m:limLoc m:val="${n.stacked ? "undOvr" : "subSup"}"/>${n.from ? "" : '<m:subHide m:val="1"/>'}${n.to ? "" : '<m:supHide m:val="1"/>'}</m:naryPr>${box("sub", n.from)}${box("sup", n.to)}<m:e>${list(l.slice(i + 1, to))}</m:e></m:nary>`; i = to - 1;
    } else if (nameIn(n) !== null) {
      while (to < l.length && l[to].k === "space") to++; const o = l[to]; if (o && !(o.k === "sym" && o.look === "auto" && kindOf(o.text) !== "ord")) to++; else to = i + 1;
      b += `<m:func><m:fName>${single1(n)}</m:fName><m:e>${list(l.slice(i + 1, to))}</m:e></m:func>`; i = to - 1;
    } else b += single1(n);
  }
  flush(); return b;
}

function single1(n) {
  switch (n.k) {
    case "row": return list(n.items); case "sym": return text(n.text, n.look); case "space": return text(gap(n), "auto"); case "big": return list([n]);
    case "frac": return `<m:f>${n.line ? "" : '<m:fPr><m:type m:val="noBar"/></m:fPr>'}${box("num", n.over)}${box("den", n.under)}</m:f>`;
    case "script": { const k = !n.sub ? "sSup" : !n.sup ? "sSub" : "sSubSup"; return `<m:${k}><m:e>${n.base.k === "sym" ? single1(n.base) : list(items(n.base))}</m:e>${n.sub ? box("sub", n.sub) : ""}${n.sup ? box("sup", n.sup) : ""}</m:${k}>`; }
    case "root": return `<m:rad><m:radPr>${n.degree ? "" : '<m:degHide m:val="1"/>'}</m:radPr>${box("deg", n.degree)}${box("e", n.body)}</m:rad>`;
    case "fence": return `<m:d><m:dPr><m:begChr m:val="${esc(n.open)}"/><m:endChr m:val="${esc(n.close)}"/></m:dPr>${n.parts.map(p => box("e", p)).join("")}</m:d>`;
    case "accent": {
      if (n.mark === "‾" || n.mark === "_") return `<m:bar><m:barPr><m:pos m:val="${n.mark === "_" ? "bot" : "top"}"/></m:barPr>${box("e", n.base)}</m:bar>`;
      if (n.mark === "⏞" || n.mark === "⏟") { const top = n.mark === "⏞"; return `<m:groupChr><m:groupChrPr><m:chr m:val="${n.mark}"/><m:pos m:val="${top ? "top" : "bot"}"/>${top ? '<m:vertJc m:val="bot"/>' : ""}</m:groupChrPr>${box("e", n.base)}</m:groupChr>`; }
      return `<m:acc><m:accPr><m:chr m:val="${{ "~": "\u0303", "→": "\u20D7", ".": "\u0307", "..": "\u0308", "ˇ": "\u030C", "˘": "\u0306" }[n.mark] || "\u0302"}"/></m:accPr>${box("e", n.base)}</m:acc>`;
    }
    case "limits": { let b = n.base.k === "sym" ? single1(n.base) : list(items(n.base)); if (n.under) b = `<m:limLow><m:e>${b}</m:e>${box("lim", n.under)}</m:limLow>`; return n.over ? `<m:limUpp><m:e>${b}</m:e>${box("lim", n.over)}</m:limUpp>` : b; }
    case "grid": {
      if (n.lines) return `<m:eqArr>${n.rows.map(r => box("e", row(r.flatMap((c, i) => [...(i ? [sym("&")] : []), ...items(c)])))).join("")}</m:eqArr>`;
      const cols = Math.max(1, ...n.rows.map(r => r.length)); return `<m:m><m:mPr><m:mcs><m:mc><m:mcPr><m:count m:val="${cols}"/><m:mcJc m:val="center"/></m:mcPr></m:mc></m:mcs></m:mPr>${n.rows.map(r => `<m:mr>${Array.from({ length: cols }, (_, i) => box("e", r[i])).join("")}</m:mr>`).join("")}</m:m>`;
    }
  }
}

// ---------------------------------------------------------------------------------------------- MathML, which browsers draw and OpenDocument keeps

const TEX = "application/x-tex", greek = c => c >= "Α" && c <= "Ω", mo = (t, a = "") => `<mo${a}>${t}</mo>`;

/** Several equations under each other. */
export const stack = l => grid(l.map(n => [n]), true);
/** An equation as a math element, in text. With `tex`, it carries that for programs that would rather have it. */
export const mathml = (n, { tex, display } = {}) => `<math xmlns="http://www.w3.org/1998/Math/MathML"${display ? ' display="block"' : ""}>${tex === undefined ? `<mrow>${mAll(items(n))}</mrow>` : `<semantics><mrow>${mAll(items(n))}</mrow><annotation encoding="${TEX}">${esc(tex)}</annotation></semantics>`}</math>`;
const mRow = n => { const l = items(n); return l.length === 1 ? mPut(l[0]) : `<mrow>${mAll(l)}</mrow>`; };
const mAll = l => l.map((n, i) => mPut(n) + (nameIn(n) !== null && i < l.length - 1 && l[i + 1].k !== "space" && l[i + 1].k !== "fence" ? '<mspace width="0.17em"/>' : "")).join(""); // a function's name keeps off what follows it
/** Lines that start with a condition's value, not with one side of an equation. */
const conditions = g => { const r = g.rows.find(r => r.length > 1); if (!r) return false; const [a] = items(r[1]); return !(a?.k === "sym" && kindOf(a.text) === "rel"); };

function mPut(n) {
  const tag = (t, ...l) => `<${t}>${l.map(mRow).join("")}</${t.split(" ")[0]}>`, two = (t, b, ...l) => `<${t}>${b}${l.filter(Boolean).map(mRow).join("")}</${t}>`;
  switch (n.k) {
    case "row": return mRow(n); case "sym": return mSym(n); case "space": return `<mspace width="${n.em.toFixed(2)}em"/>`;
    case "frac": return tag(n.line ? "mfrac" : 'mfrac linethickness="0"', n.over, n.under);
    case "script": return two(!n.sub ? "msup" : !n.sup ? "msub" : "msubsup", mRow(n.base), n.sub, n.sup); case "root": return n.degree ? tag("mroot", n.body, n.degree) : tag("msqrt", n.body);
    case "big": { const g = mo(n.sign, n.stacked ? ' movablelimits="true"' : ""); return !n.from && !n.to ? g : two(n.stacked ? !n.from ? "mover" : !n.to ? "munder" : "munderover" : !n.from ? "msup" : !n.to ? "msub" : "msubsup", g, n.from, n.to); }
    case "fence": { const f = c => c ? mo(esc(c), ' fence="true" stretchy="true"') : ""; return `<mrow>${f(n.open)}${n.parts.map(mRow).join(mo("|", ' stretchy="true" separator="true"'))}${f(n.close)}</mrow>`; }
    case "accent": { const u = n.mark === "_" || n.mark === "⏟", t = u ? "munder" : "mover"; return `<${t} accent${u ? "under" : ""}="true">${mRow(n.base)}${mo({ ".": "˙", "..": "¨" }[n.mark] || n.mark, ` stretchy="${n.base.k !== "sym" || u}"`)}</${t}>`; }
    case "limits": return two(!n.under ? "mover" : !n.over ? "munder" : "munderover", mRow(n.base), n.under, n.over);
    case "grid": {
      const cols = Math.max(0, ...n.rows.map(r => r.length)), c = n.lines && conditions(n), side = i => cols > 1 && i % 2 === 0 && !c ? "right;direction:rtl" : "left"; // Chrome only lines a cell up on the right if it reads from there
      return `<mtable${n.lines ? ` columnalign="${Array(Math.max(1, cols + 1 >> 1)).fill("right left").join(" ")}" displaystyle="true"` : ""}>${n.rows.map(r => `<mtr>${Array.from({ length: cols }, (_, i) => n.lines ? `<mtd style="text-align:${side(i)};padding-left:0;padding-right:${c ? "1em" : "0"}"><mrow style="direction:ltr">${mRow(r[i] || EMPTY)}</mrow></mtd>` : `<mtd>${mRow(r[i] || EMPTY)}</mtd>`).join("")}</mtr>`).join("")}</mtable>`;
    }
  }
}
function mSym(n) {
  const t = esc(n.text), c = n.text ? String.fromCodePoint(n.text.codePointAt(0)) : " ";
  if (n.look === "text") return `<mtext>${/^ | $/.test(t) ? t.replaceAll(" ", "\u00A0") : t}</mtext>`; if (n.look === "name" || n.look === "upright") return `<mi mathvariant="normal">${t}</mi>`;
  if (n.look === "bold") return `<mi mathvariant="bold" style="font-weight:bold;text-transform:none">${t}</mi>`; if (/\p{Nd}/u.test(c)) return `<mn>${t}</mn>`;
  return L1.test(c) || c === "∞" || c === "∅" ? `<mi${greek(c) ? ' mathvariant="normal"' : ""}>${t}</mi>` : mo(t, "()[]{}|".includes(c) ? ' stretchy="false"' : "");
}

const OVER = new Map("^^ ˆ^ \u0302^ ~~ ˜~ \u0303~ ‾‾ ¯‾ ―‾ \u0304‾ →→ \u20D7→ ˙. ¨.. \u0307. \u0308.. ˇˇ ˘˘ ⏞⏞".split(" ").map(s => [s[0], s.slice(1)]));
const grows = e => e?.localName === "mo" && e.getAttribute("fence") === "true" && e.getAttribute("stretchy") === "true";
/** The LaTeX for a math element: what it carries with it, or what it amounts to. */
export function ofMath(e) { const a = [...e.getElementsByTagName("*")].find(x => x.localName === "annotation" && x.getAttribute("encoding") === TEX); if (a) return trim(a.textContent); const out = []; mAdd(out, e); return write(one(out)); }

function mAdd(out, e) {
  const k = [...e.children], n = e.localName, at = i => { const l = []; if (k[i]) mAdd(l, k[i]); return one(l); }, kids = x => { const l = []; for (const c of x.children) mAdd(l, c); return l; };
  switch (n) {
    case "mi": case "mn": {
      const t = e.textContent.trim(), v = e.getAttribute("mathvariant"), h = { "double-struck": "mathbb", script: "mathcal", fraktur: "mathfrak" }[v];
      const look = v === null ? [...t].length > 1 && /^\p{L}/u.test(t) ? "upright" : "auto" : v.startsWith("bold") ? "bold" : v === "normal" && !(t.length === 1 && greek(t)) ? "upright" : "auto";
      if (h) for (const c of t) out.push(sym(hand(HANDS[h], c))); else if (look === "upright" && FUNCTIONS.has(t)) out.push(sym(t, "name")); else letters(out, t, look); break;
    }
    case "mo": letters(out, e.textContent.trim(), "auto"); break; case "mtext": case "ms": if (e.textContent) out.push(sym(e.textContent.replaceAll("\u00A0", " "), "text")); break;
    case "mspace": { const w = /^(-?[\d.]+)em$/.exec(e.getAttribute("width") || ""); if (w && !(out.length && nameIn(out.at(-1)) !== null)) out.push(space(Math.max(-1, Math.min(4, +w[1] || 0)))); break; } // the gap after a function's name is drawn anyway
    case "mfrac": out.push(frac(at(0), at(1), !/^0(\D.*)?$/.test(e.getAttribute("linethickness") || ""))); break; case "msqrt": out.push({ k: "root", body: one(kids(e)), degree: null }); break; case "mroot": out.push({ k: "root", body: at(0), degree: at(1) }); break;
    case "msub": case "msup": case "msubsup": { const b = at(0), sub = n === "msup" ? null : at(1), sup = n === "msub" ? null : at(n === "msup" ? 1 : 2); out.push(b.k === "big" ? big(b.sign, sub, sup, false) : script(b, sub, sup)); break; }
    case "munder": case "mover": case "munderover": {
      const b = at(0), u = n === "mover" ? null : at(1), o = n === "munder" ? null : at(n === "mover" ? 1 : 2), m = o?.k === "sym" && OVER.get(o.text);
      out.push(b.k === "big" ? big(b.sign, u, o, true) : !u && m ? accent(b, m) : !o && u?.k === "sym" && "_‾¯⏟".includes(u.text) ? accent(b, u.text === "⏟" ? "⏟" : "_") : limits(b, u, o)); break;
    }
    case "mfenced": { const p = k.flatMap((c, i) => { const l = []; mAdd(l, c); return i ? [sym(","), ...l] : l; }); out.push(fence(e.getAttribute("open") ?? "(", e.getAttribute("close") ?? ")", [one(p)])); break; }
    case "mtable": out.push(grid(k.map(r => [...r.children].filter(c => c.localName === "mtd").map(c => one(kids(c)))), (e.getAttribute("columnalign") || "").includes("left"))); break;
    case "mrow": case "math": case "semantics": case "mstyle": case "mpadded": case "menclose": case "merror": case "maction": {
      const l = [], cuts = []; for (const c of k) if (c.localName === "mo" && c.getAttribute("separator") === "true" && c.getAttribute("stretchy") === "true") cuts.push(l.length); else mAdd(l, c);
      const a = grows(k[0]), z = grows(k.at(-1)); let from = a ? 1 : 0; const to = l.length - (z && k.length > 1 ? 1 : 0);
      if ((a || z) && l.length > 1 && from <= to) { const open = a && l[0].k === "sym" ? l[0].text : "", close = to < l.length && l.at(-1).k === "sym" ? l.at(-1).text : "", parts = []; for (const c of cuts) { parts.push(one(l.slice(from, c))); from = c; } parts.push(one(l.slice(from, to))); out.push(fence(open, close, parts)); }
      else if (n === "mrow" && !l.length && out.length) out.push(EMPTY); else out.push(...l);
    }
  }
}
