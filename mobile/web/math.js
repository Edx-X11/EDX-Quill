// Word's equations (Office Math) as MathML, which the phone's browser draws itself. The equation in the file isn't touched.
const NS = "http://www.w3.org/1998/Math/MathML", el = (n, a = {}, ...c) => { const e = document.createElementNS(NS, n); for (const [k, v] of Object.entries(a)) if (v != null && v !== false) e.setAttribute(k, v); e.append(...c.flat().filter(x => x != null)); return e; };
const kid = (e, n) => e && [...e.children].find(c => c.localName === n), set = (e, p, n) => { const v = kid(kid(e, p), n); return v ? [...v.attributes].find(a => a.localName === "val")?.value ?? "" : null; }, on = v => v != null && !/^(0|off|false)$/.test(v);
const one = l => l.length === 1 ? l[0] : el("mrow", {}, l), part = (e, n) => one(inside(kid(e, n)));
const inside = e => e ? [...e.children].flatMap(node) : [];
const MARK = { "\u0302": "^", "\u0303": "~", "\u0304": "‾", "\u0305": "‾", "\u20D7": "→", "\u0307": "˙", "\u0308": "¨", "\u030C": "ˇ", "\u0306": "˘" }, STACKED = /[∑∏∐⋃⋂⨁⨂⋁⋀]/;
const SCRIPT = { "double-struck": ["ℂ:C ℍ:H ℕ:N ℙ:P ℚ:Q ℝ:R ℤ:Z", 0x1D538], script: ["ℬ:B ℰ:E ℱ:F ℋ:H ℐ:I ℒ:L ℳ:M ℛ:R", 0x1D49C], fraktur: ["ℭ:C ℌ:H ℑ:I ℜ:R ℨ:Z", 0x1D504] };
const hand = (s, k) => { const [odd, base] = SCRIPT[k] || []; return !base ? s : [...s].map(c => odd.split(" ").find(o => o.endsWith(":" + c))?.[0] || (/[A-Z]/.test(c) ? String.fromCodePoint(base + c.charCodeAt(0) - 65) : /[a-z]/.test(c) ? String.fromCodePoint(base + 26 + c.charCodeAt(0) - 97) : c)).join(""); };

function run(e) {
  let t = [...e.children].filter(c => c.localName === "t").map(c => c.textContent).join(""); if (!t) return [];
  if (on(set(e, "rPr", "nor"))) return [el("mtext", {}, t.replace(/^ | $/g, "\u00A0"))];
  const sty = set(e, "rPr", "sty"), scr = set(e, "rPr", "scr"), v = sty === "p" ? "normal" : sty === "b" || sty === "bi" ? "bold" : null; if (scr) t = hand(t, scr);
  return (t.match(/\d+(?:[.,]\d+)*|\p{L}\p{M}*|\s+|./gsu) || []).reduce((l, s) => {
    if (/^\s/.test(s)) l.push(el("mspace", { width: s === "\u2003" ? "1em" : s === "\u2009" ? ".17em" : ".3em" }));
    else if (/^\d/.test(s)) l.push(el("mn", v === "bold" ? { style: "font-weight:bold" } : {}, s));
    else if (/^\p{L}/u.test(s)) { const p = l[l.length - 1]; if (v === "normal" && p?.localName === "mi") p.textContent += s; else l.push(el("mi", v === "bold" ? { style: "font-weight:bold;text-transform:none" } : { mathvariant: v || (/[Α-Ω]/.test(s) ? "normal" : null) }, s)); }
    else if (s !== "&" && s !== "\u2061") l.push(el("mo", /[()[\]{}|]/.test(s) ? { stretchy: "false" } : {}, s === "-" ? "−" : s));
    return l;
  }, []);
}

function node(e) {
  switch (e.localName) {
    case "r": return run(e);
    case "f": { const t = set(e, "fPr", "type"); if (t === "lin") return [...inside(kid(e, "num")), el("mo", {}, "/"), ...inside(kid(e, "den"))]; return [el("mfrac", { linethickness: t === "noBar" ? "0" : null }, part(e, "num"), part(e, "den"))]; }
    case "sSup": return [el("msup", {}, part(e, "e"), part(e, "sup"))];
    case "sSub": return [el("msub", {}, part(e, "e"), part(e, "sub"))];
    case "sSubSup": return [el("msubsup", {}, part(e, "e"), part(e, "sub"), part(e, "sup"))];
    case "sPre": return [el("msubsup", {}, el("mrow"), part(e, "sub"), part(e, "sup")), ...inside(kid(e, "e"))];
    case "rad": return [on(set(e, "radPr", "degHide")) || !inside(kid(e, "deg")).length ? el("msqrt", {}, inside(kid(e, "e"))) : el("mroot", {}, part(e, "e"), part(e, "deg"))];
    case "nary": {
      const c = set(e, "naryPr", "chr") || "∫", up = set(e, "naryPr", "limLoc"), st = up ? up === "undOvr" : STACKED.test(c), lo = !on(set(e, "naryPr", "subHide")) && inside(kid(e, "sub")).length, hi = !on(set(e, "naryPr", "supHide")) && inside(kid(e, "sup")).length;
      const o = el("mo", { largeop: "true", movablelimits: st ? "true" : null }, c), n = lo && hi ? st ? "munderover" : "msubsup" : lo ? st ? "munder" : "msub" : hi ? st ? "mover" : "msup" : null;
      return [n ? el(n, {}, o, lo ? part(e, "sub") : null, hi ? part(e, "sup") : null) : o, ...inside(kid(e, "e"))];
    }
    case "d": {
      const b = set(e, "dPr", "begChr") ?? "(", z = set(e, "dPr", "endChr") ?? ")", s = set(e, "dPr", "sepChr") || "|", f = (c, k) => c ? el("mo", { fence: "true", stretchy: "true", form: k }, c) : null;
      return [el("mrow", {}, f(b, "prefix"), [...e.children].filter(c => c.localName === "e").flatMap((c, i) => [i ? el("mo", { stretchy: "true" }, s) : null, one(inside(c))]), f(z, "postfix"))];
    }
    case "acc": return [el("mover", { accent: "true" }, part(e, "e"), el("mo", { stretchy: "false" }, MARK[set(e, "accPr", "chr") || "\u0302"] || set(e, "accPr", "chr")))];
    case "bar": return [set(e, "barPr", "pos") === "top" ? el("mover", {}, part(e, "e"), el("mo", { stretchy: "true" }, "‾")) : el("munder", {}, part(e, "e"), el("mo", { stretchy: "true" }, "_"))];
    case "groupChr": { const c = set(e, "groupChrPr", "chr") || "⏟"; return [el(set(e, "groupChrPr", "pos") === "top" ? "mover" : "munder", {}, part(e, "e"), el("mo", { stretchy: "true" }, c))]; }
    case "limLow": return [el("munder", {}, part(e, "e"), part(e, "lim"))];
    case "limUpp": return [el("mover", {}, part(e, "e"), part(e, "lim"))];
    case "func": return [...inside(kid(e, "fName")), el("mspace", { width: ".17em" }), ...inside(kid(e, "e"))];
    case "m": return [el("mtable", {}, [...e.children].filter(c => c.localName === "mr").map(r => el("mtr", {}, [...r.children].filter(c => c.localName === "e").map(c => el("mtd", {}, inside(c))))))];
    case "eqArr": return [el("mtable", { displaystyle: "true" }, [...e.children].filter(c => c.localName === "e").map(c => {
      // the lines line up at an & in the text
      const cells = [[]]; // (Chrome only lines a cell up on the right if it reads from there)
      for (const k of c.children) { const t = k.localName === "r" ? [...k.children].filter(x => x.localName === "t").map(x => x.textContent).join("") : ""; if (!t.includes("&")) { cells.at(-1).push(...node(k)); continue; }
        t.split("&").forEach((s, i) => { if (i) cells.push([]); if (s) { const r = k.cloneNode(true), ts = [...r.children].filter(x => x.localName === "t"); ts.slice(1).forEach(x => x.remove()); ts[0].textContent = s; cells.at(-1).push(...run(r)); } }); }
      const cond = cells.length > 1 && cells[1][0]?.localName !== "mo"; // a value and when it holds, not two sides
      return el("mtr", {}, cells.map((x, i) => el("mtd", { style: "padding-left:0;padding-right:" + (cond ? "1em" : ".15em") + ";text-align:" + (cells.length > 1 && i % 2 === 0 && !cond ? "right;direction:rtl" : "left") }, el("mrow", { style: "direction:ltr" }, x))));
    }))];
    case "phant": return set(e, "phantPr", "show") === "0" ? [] : inside(kid(e, "e"));
    case "del": case "moveFrom": return [];
    case "oMath": case "oMathPara": case "box": case "borderBox": case "ins": case "moveTo": case "sdt": case "sdtContent": case "e": case "hyperlink": case "smartTag": return inside(e);
    default: return [];
  }
}

/** A math element for an m:oMath or m:oMathPara, or null if there's nothing in it that can be shown. */
export function mathml(e) {
  const all = e.localName === "oMathPara" ? [...e.children].filter(c => c.localName === "oMath") : [e], show = all.map(inside).filter(l => l.length); if (!show.length) return null;
  const big = e.localName === "oMathPara", m = el("math", { display: big ? "block" : null }); m.append(...(show.length === 1 ? show[0] : [el("mtable", { displaystyle: "true" }, show.map(l => el("mtr", {}, el("mtd", {}, l))))])); return m;
}
