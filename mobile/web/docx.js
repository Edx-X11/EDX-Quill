// Word documents. A paragraph, table row or cell that isn't changed goes back into the file exactly as it was read, so
// what this editor doesn't show (equations, charts, text boxes, whatever comes next) isn't lost by saving.
import { unzip, zip } from "./zip.js";
import * as Tex from "./tex.js";

export const W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main", R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
const XML = "http://www.w3.org/XML/1998/namespace", PR = "http://schemas.openxmlformats.org/package/2006/relationships", CT = "http://schemas.openxmlformats.org/package/2006/content-types";
const A = "http://schemas.openxmlformats.org/drawingml/2006/main", WP = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing", PIC = "http://schemas.openxmlformats.org/drawingml/2006/picture";
const dec = new TextDecoder(), esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
export const clean = s => String(s).replace(/[\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]/g, "");

export const parse = s => { const d = new DOMParser().parseFromString(typeof s === "string" ? s : dec.decode(s), "application/xml"); if (d.getElementsByTagName("parsererror").length) throw new Error("Part of the file is damaged."); return d; };
const text = d => { const s = new XMLSerializer().serializeToString(d); return s.startsWith("<?xml") ? s : '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n' + s; };
const kid = (e, n) => { if (e) for (let c = e.firstElementChild; c; c = c.nextElementSibling) if (c.localName === n) return c; return null; };
const kids = (e, n) => e ? [...e.children].filter(c => c.localName === n) : [];
const val = (e, n = "val") => e ? e.getAttributeNS(W, n) ?? e.getAttribute("w:" + n) : null;
const on = e => !!e && !["0", "false", "off", "none"].includes(val(e));
const num = (s, or = 0) => { const n = parseFloat(s); return isFinite(n) ? n : or; };

/** A picture's size as it was set, not as it happens to fit this screen. */
export const attr = (n, k) => parseInt(n.getAttribute(k)) || 0;

const P_ORDER = "pStyle keepNext keepLines pageBreakBefore framePr widowControl numPr suppressLineNumbers pBdr shd tabs suppressAutoHyphens kinsoku wordWrap overflowPunct topLinePunct autoSpaceDE autoSpaceDN bidi adjustRightInd snapToGrid spacing ind contextualSpacing mirrorIndents suppressOverlap jc textDirection textAlignment textboxTightWrap outlineLvl divId cnfStyle rPr sectPr pPrChange".split(" ");
const R_ORDER = "rStyle rFonts b bCs i iCs caps smallCaps strike dstrike outline shadow emboss imprint noProof snapToGrid vanish webHidden color spacing w kern position sz szCs highlight u effect bdr shd fitText vertAlign rtl cs em lang eastAsianLayout specVanish oMath rPrChange".split(" ");
const C_ORDER = "cnfStyle tcW gridSpan hMerge vMerge tcBorders shd noWrap tcMar textDirection tcFitText vAlign hideMark".split(" ");
const HIGH = { yellow: "#ffff00", green: "#00ff00", cyan: "#00ffff", magenta: "#ff00ff", blue: "#0000ff", red: "#ff0000", darkBlue: "#000080", darkCyan: "#008080", darkGreen: "#008000", darkMagenta: "#800080", darkRed: "#800000", darkYellow: "#808000", darkGray: "#808080", lightGray: "#c0c0c0", black: "#000000", white: "#ffffff" };
const ALIGN = { center: "center", right: "right", end: "right", both: "justify", distribute: "justify", left: "left", start: "left" };
export const hex = c => { if (!c) return null; c = c.trim(); if (/^#[0-9a-f]{6}$/i.test(c)) return c.toLowerCase(); if (/^#[0-9a-f]{3}$/i.test(c)) return "#" + [...c.slice(1)].map(x => x + x).join("").toLowerCase(); const m = /^rgba?\((\d+)[, ]+(\d+)[, ]+(\d+)(?:[,/ ]+([\d.]+))?/.exec(c); if (!m || m[4] === "0") return null; return "#" + [1, 2, 3].map(i => (+m[i]).toString(16).padStart(2, "0")).join(""); };
const pts = s => { const n = num(s); return !s ? 0 : /px$/.test(s) ? n * 0.75 : /em$/.test(s) ? n * 11 : /in$/.test(s) ? n * 72 : /cm$/.test(s) ? n * 28.35 : /mm$/.test(s) ? n * 2.835 : n; };
const r2 = n => Math.round(n * 100) / 100;

const FONTS = { calibri: "Calibri, Carlito, Roboto, system-ui, sans-serif", cambria: "Cambria, Caladea, Georgia, 'Noto Serif', serif", "times new roman": "'Times New Roman', Tinos, 'Noto Serif', serif", "courier new": "'Courier New', Cousine, monospace", consolas: "Consolas, 'Roboto Mono', Menlo, monospace" };
export const family = f => FONTS[f.toLowerCase()] || `'${f.replace(/['\\;{}]/g, "")}', ${/mono|code|courier|consol/i.test(f) ? "monospace" : /serif|times|georgia|garamond|roman|cambria|book/i.test(f) && !/sans/i.test(f) ? "serif" : "system-ui, sans-serif"}`;

export function kindOf(name, id) {
  const n = (name || id || "").toLowerCase().replace(/\s+/g, " "), h = /^heading ?([1-6])$/.exec(n);
  if (h) return "h" + h[1];
  if (n === "title") return "title"; if (n === "subtitle") return "subtitle";
  if (/^(intense )?quote$/.test(n)) return "quote";
  if (n === "code" || n.includes("html preformatted") || n === "plain text" || n === "macro text" || n === "source code") return "code";
  return "p";
}
const TAG = { h1: "h1", h2: "h2", h3: "h3", h4: "h4", h5: "h5", h6: "h6" };

const roman = n => { let s = ""; for (const [v, t] of [[1000, "m"], [900, "cm"], [500, "d"], [400, "cd"], [100, "c"], [90, "xc"], [50, "l"], [40, "xl"], [10, "x"], [9, "ix"], [5, "v"], [4, "iv"], [1, "i"]]) while (n >= v) { s += t; n -= v; } return s; };
const alpha = n => { let s = ""; for (; n > 0; n = Math.floor((n - 1) / 26)) s = String.fromCharCode(97 + (n - 1) % 26) + s; return s; };
const FMT = { decimal: String, lowerLetter: alpha, upperLetter: n => alpha(n).toUpperCase(), lowerRoman: roman, upperRoman: n => roman(n).toUpperCase(), decimalZero: n => String(n).padStart(2, "0"), none: () => "" };

const kids2 = (e, n) => [...e.children].filter(c => c.localName === n), drawn2 = x => document.importNode(new DOMParser().parseFromString(x, "text/xml").documentElement, true);
export class Docx {
  constructor(bytes) {
    this.files = bytes instanceof Map ? bytes : unzip(bytes);
    const root = this.rels("");
    const main = [...root.values()].find(r => r.type.endsWith("/officeDocument"));
    this.main = main ? main.target.replace(/^\//, "") : "word/document.xml";
    if (!this.files.has(this.main)) throw new Error("That isn't a Word document.");
    this.dir = this.main.slice(0, this.main.lastIndexOf("/") + 1);
    this.doc = parse(this.files.get(this.main));
    this.body = kid(this.doc.documentElement, "body");
    this.rel = this.rels(this.main);
    this.src = [];          // XML nodes that the page's elements point back to
    this.media = new Map(); // pictures: key to { bytes, type, url }
    this.parts = {};
    const part = t => { const r = [...this.rel.values()].find(x => x.type.endsWith("/" + t) && !x.external); const p = r && this.path(r.target); return p && this.files.has(p) ? p : null; };
    for (const t of ["styles", "numbering", "footnotes", "endnotes", "comments", "theme", "settings"]) { const p = part(t); if (p) try { this.parts[t] = { path: p, doc: parse(this.files.get(p)) }; } catch { /* go on without it */ } }
    this.readStyles(); this.readNumbering();
    this.notes = this.readNotes("footnotes", "footnote"); this.ends = this.readNotes("endnotes", "endnote"); this.comments = this.readComments();
    this.fresh = new Map(); // lists begun here: key to numId
  }
  path(t) { if (t.startsWith("/")) return t.slice(1); const l = (this.dir + t).split("/"), o = []; for (const s of l) if (s === "..") o.pop(); else if (s !== ".") o.push(s); return o.join("/"); }
  relPath(of) { const i = of.lastIndexOf("/") + 1; return of.slice(0, i) + "_rels/" + of.slice(i) + ".rels"; }
  rels(of) {
    const f = this.files.get(this.relPath(of)), m = new Map();
    if (f) for (const e of parse(f).documentElement.children) m.set(e.getAttribute("Id"), { type: e.getAttribute("Type") || "", target: e.getAttribute("Target") || "", external: e.getAttribute("TargetMode") === "External" });
    return m;
  }

  // ------------------------------------------------------------------------------------------------ styles

  readStyles() {
    this.styles = new Map(); this.css = ""; this.normal = "Normal";
    const d = this.parts.styles?.doc, theme = this.parts.theme?.doc;
    const face = t => { const e = theme && [...theme.getElementsByTagNameNS(A, t)][0]; return kid(e, "latin")?.getAttribute("typeface"); };
    this.major = face("majorFont") || "Cambria"; this.minor = face("minorFont") || "Calibri";
    if (!d) return;
    const defs = kid(d.documentElement, "docDefaults"), out = [];
    const base = { ...this.runCss(kid(kid(defs, "rPrDefault"), "rPr"), true), ...this.paraCss(kid(kid(defs, "pPrDefault"), "pPr")) };
    for (const s of kids(d.documentElement, "style")) {
      const id = val(s, "styleId"), type = val(s, "type");
      this.styles.set(id, { id, type, el: s, name: val(kid(s, "name")) || id, base: val(kid(s, "basedOn")), hidden: !!kid(s, "semiHidden") });
      if (type === "paragraph" && val(s, "default") === "1") this.normal = id;
    }
    const chain = id => { const l = [], seen = new Set(); for (let s = this.styles.get(id); s && !seen.has(s.id); s = this.styles.get(s.base)) { seen.add(s.id); l.unshift(s); } return l; };
    const decl = o => Object.entries(o).map(([k, v]) => `${k}:${v}`).join(";");
    for (const s of this.styles.values()) {
      if (s.type !== "paragraph" && s.type !== "character") continue;
      const c = s.type === "paragraph" ? { ...base } : {};
      let num = null, outline = null;
      for (const x of chain(s.id)) {
        Object.assign(c, this.runCss(kid(x.el, "rPr"), true), this.paraCss(kid(x.el, "pPr")));
        const n = kid(kid(x.el, "pPr"), "numPr"); if (n) num = { id: val(kid(n, "numId")) ?? num?.id, level: num?.level || +(val(kid(n, "ilvl")) || 0) };
        const o = kid(kid(x.el, "pPr"), "outlineLvl"); if (o) outline = +val(o);
      }
      s.num = num; s.kind = kindOf(s.name, s.id); s.look = c;
      if (s.kind === "p" && outline !== null && outline < 6) s.kind = "h" + (outline + 1);
      out.push(`#page .s-${this.cls(s.id)}{${decl(c)}}`);
    }
    this.css = out.join("\n");
  }
  cls(id) { return String(id).replace(/[^A-Za-z0-9_-]/g, c => "_" + c.codePointAt(0).toString(16)); }
  /** The styles a person can choose from. */
  choices() { const l = [...this.styles.values()].filter(s => s.type === "paragraph" && !s.hidden && !/^(header|footer|toc|footnote|endnote|annotation|caption|list (bullet|number)|checklist|balloon|table of)/i.test(s.name)); const rank = s => ["p", "title", "subtitle", "h1", "h2", "h3", "h4", "h5", "h6", "quote", "code"].indexOf(s.kind) + (s.kind === "p" && s.id !== this.normal ? 50 : 0); return l.sort((a, b) => rank(a) - rank(b) || a.name.localeCompare(b.name)); }
  /** A style of a kind, such as "h2", taken from the model document if this one hasn't got it. */
  styleFor(kind) {
    if (kind === "p") return this.normal;
    const have = [...this.styles.values()].find(s => s.type === "paragraph" && s.kind === kind); if (have) return have.id;
    const from = Docx.model && [...Docx.model.styles.values()].find(s => s.type === "paragraph" && s.kind === kind);
    if (!from) return this.normal;
    this.needStyles();
    this.parts.styles.doc.documentElement.append(this.parts.styles.doc.importNode(from.el, true)); this.parts.styles.changed = true;
    this.readStyles(); return from.id;
  }
  needStyles() { if (!this.parts.styles) { this.parts.styles = { path: this.dir + "styles.xml", doc: parse(text(Docx.model.parts.styles.doc)), changed: true }; this.addPart("styles", "styles.xml", "application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"); this.readStyles(); } }

  runCss(p, inStyle) {
    const o = {}; if (!p) return o;
    for (const e of p.children) switch (e.localName) {
      case "b": o["font-weight"] = on(e) ? "700" : "400"; break;
      case "i": o["font-style"] = on(e) ? "italic" : "normal"; break;
      case "strike": case "dstrike": case "u": if (on(e)) o["text-decoration"] = ((o["text-decoration"] || "") + (e.localName === "u" ? " underline" : " line-through")).trim(); else if (inStyle) o["text-decoration"] = "none"; break;
      case "caps": if (on(e)) o["text-transform"] = "uppercase"; break;
      case "smallCaps": if (on(e)) o["font-variant"] = "small-caps"; break;
      case "color": { const v = val(e); if (/^[0-9a-f]{6}$/i.test(v || "")) o[inStyle ? "--c" : "color"] = "#" + v.toLowerCase(); break; }
      case "sz": if (num(val(e)) > 0) o["font-size"] = num(val(e)) / 2 + "pt"; break;
      case "highlight": if (HIGH[val(e)]) o["background-color"] = HIGH[val(e)]; break;
      case "shd": { const f = val(e, "fill"); if (/^[0-9a-f]{6}$/i.test(f || "")) o["background-color"] = "#" + f.toLowerCase(); break; }
      case "rFonts": { const t = val(e, "asciiTheme"), f = val(e, "ascii") || val(e, "hAnsi") || (t ? /major/.test(t) ? this.major : this.minor : null); if (f) o["font-family"] = family(f); break; }
      case "vertAlign": if (val(e) === "superscript") o["vertical-align"] = "super"; else if (val(e) === "subscript") o["vertical-align"] = "sub"; break;
      case "vanish": if (on(e)) o.display = "none"; break;
    }
    if (o["--c"]) o.color = "var(--ink-as, " + o["--c"] + ")";
    delete o["--c"];
    return o;
  }
  paraCss(p) {
    const o = {}; if (!p) return o;
    for (const e of p.children) switch (e.localName) {
      case "jc": if (ALIGN[val(e)]) o["text-align"] = ALIGN[val(e)]; break;
      case "spacing": {
        const b = val(e, "before"), a = val(e, "after"), l = num(val(e, "line")), rule = val(e, "lineRule");
        if (b !== null) o["margin-top"] = r2(num(b) / 20) + "pt"; if (a !== null) o["margin-bottom"] = r2(num(a) / 20) + "pt";
        if (l > 0 && (!rule || rule === "auto")) o["line-height"] = String(r2(l / 240 * 1.2)); break;
      }
      case "ind": {
        const l = val(e, "left") ?? val(e, "start"), h = num(val(e, "hanging")), f = num(val(e, "firstLine")), r = val(e, "right") ?? val(e, "end");
        if (l !== null) o["margin-left"] = r2(num(l) / 20) + "pt"; if (r !== null) o["margin-right"] = r2(num(r) / 20) + "pt";
        if (h || f || val(e, "firstLine") !== null) o["text-indent"] = r2((h ? -h : f) / 20) + "pt"; break;
      }
      case "shd": { const f = val(e, "fill"); if (/^[0-9a-f]{6}$/i.test(f || "")) o["background-color"] = "#" + f.toLowerCase(); break; }
    }
    return o;
  }

  // ------------------------------------------------------------------------------------------------- lists

  readNumbering() {
    this.nums = new Map(); this.abs = new Map(); const d = this.parts.numbering?.doc; if (!d) return;
    const level = l => ({ fmt: val(kid(l, "numFmt")) || "decimal", text: val(kid(l, "lvlText")) ?? "", start: num(val(kid(l, "start")), 1), left: num(val(kid(kid(l, "pPr"), "ind"), "left") ?? val(kid(kid(l, "pPr"), "ind"), "start"), 0) / 20, sym: /symbol|wingdings|webdings/i.test(val(kid(kid(l, "rPr"), "rFonts"), "ascii") || "") });
    for (const a of kids(d.documentElement, "abstractNum")) { const m = []; for (const l of kids(a, "lvl")) m[+val(l, "ilvl")] = level(l); this.abs.set(val(a, "abstractNumId"), m); }
    for (const n of kids(d.documentElement, "num")) {
      const a = val(kid(n, "abstractNumId")), lv = (this.abs.get(a) || []).map(x => x && { ...x }), over = {};
      for (const o of kids(n, "lvlOverride")) { const i = +val(o, "ilvl"), l = kid(o, "lvl"), s = kid(o, "startOverride"); if (l) lv[i] = level(l); if (s) { over[i] = num(val(s), 1); if (lv[i]) lv[i].start = over[i]; } }
      this.nums.set(val(n, "numId"), { abs: a, levels: lv, over });
    }
  }
  /** What a list paragraph is: b(ullet), n(umbered) or c(hecklist), and whether it's ticked. */
  listKind(id, level) {
    const l = this.nums.get(id)?.levels[level] || this.nums.get(id)?.levels[0]; if (!l) return null;
    if (l.fmt !== "bullet") return { l: "n" };
    if (/[\u2610\u2611\u2612]/.test(l.text) || l.sym && /[\uf06f\uf0a8\uf0fe\uf078]/.test(l.text)) return { l: "c", c: /[\u2611\u2612\uf0fe\uf078]/.test(l.text) };
    return { l: "b" };
  }
  bullet(id, level) { const l = this.nums.get(id)?.levels[level], t = l?.text || ""; return l?.sym || !t || /[\uf000-\uf0ff]/.test(t) ? "•◦▪"[level % 3] : t; }
  /** Writes each numbered paragraph's number on it. */
  number(root) {
    const count = new Map(), seen = new Set();
    for (const p of root.querySelectorAll("[data-l]")) {
      const lv = +(p.dataset.v || 0), id = p.dataset.num || "", n = this.nums.get(id);
      if (p.dataset.l !== "n") { const b = p.dataset.l === "b" ? this.bullet(id, lv) : ""; if (p.dataset.n !== b) p.dataset.n = b; continue; }
      const key = n ? "a" + n.abs : id, levels = n?.levels || [];
      if (!count.has(key)) count.set(key, []);
      const c = count.get(key), info = levels[lv] || { fmt: ["decimal", "lowerLetter", "lowerRoman"][lv % 3], text: `%${lv + 1}.`, start: 1 };
      if (n && !seen.has(id)) { seen.add(id); for (const i in n.over) c[i] = undefined; }
      c[lv] = (c[lv] ?? info.start - 1) + 1; c.length = lv + 1;
      const s = info.text.replace(/%(\d)/g, (_, d) => { const i = d - 1, f = levels[i] || info; return (FMT[f.fmt] || String)(c[i] ?? f.start ?? 1); });
      if (p.dataset.n !== s) p.dataset.n = s;
    }
  }
  needNumbering() {
    if (this.parts.numbering) return;
    this.parts.numbering = { path: this.dir + "numbering.xml", doc: parse(`<w:numbering xmlns:w="${W}"/>`), changed: true };
    this.addPart("numbering", "numbering.xml", "application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml");
  }
  /** The list to use for a kind of list, made from the model document's if there's none. A numbered one is always new. */
  listFor(l, checked) {
    const want = n => { const k = this.listKind(n, 0); return k && k.l === l && !!k.c === !!checked; };
    if (l !== "n") for (const id of this.nums.keys()) if (want(id)) return id;
    this.needNumbering();
    const d = this.parts.numbering.doc, root = d.documentElement, m = Docx.model, mk = [...m.nums.keys()].find(id => { const k = m.listKind(id, 0); return k && k.l === l && !!k.c === !!checked; });
    const free = (map) => { let i = 1; while (map.has(String(i))) i++; return String(i); };
    let abs = this.made?.[l + !!checked];
    if (!abs) {
      abs = free(this.abs);
      const from = kids(m.parts.numbering.doc.documentElement, "abstractNum").find(a => val(a, "abstractNumId") === m.nums.get(mk).abs), a = d.importNode(from, true);
      a.setAttributeNS(W, "w:abstractNumId", abs); for (const x of [...a.children]) if (["nsid", "tmpl"].includes(x.localName)) x.remove();
      root.insertBefore(a, kids(root, "num")[0] || null);
      (this.made ||= {})[l + !!checked] = abs;
    }
    const id = free(this.nums), n = d.createElementNS(W, "w:num"); n.setAttributeNS(W, "w:numId", id);
    const a = d.createElementNS(W, "w:abstractNumId"); a.setAttributeNS(W, "w:val", abs); n.append(a);
    if (l === "n") for (let i = 0; i < 9; i++) { const o = d.createElementNS(W, "w:lvlOverride"), s = d.createElementNS(W, "w:startOverride"); o.setAttributeNS(W, "w:ilvl", String(i)); s.setAttributeNS(W, "w:val", "1"); o.append(s); n.append(o); }
    const after = kids(root, "num").at(-1); root.insertBefore(n, after ? after.nextSibling : null);
    this.parts.numbering.changed = true; this.readNumbering();
    return id;
  }

  // ---------------------------------------------------------------------------------- notes and comments

  readNotes(part, tag) {
    const m = new Map(); for (const n of kids(this.parts[part]?.doc.documentElement, tag)) if (!val(n, "type") || val(n, "type") === "normal") m.set(val(n, "id"), [...n.getElementsByTagNameNS(W, "p")].map(p => [...p.getElementsByTagNameNS(W, "t")].map(t => t.textContent).join("")).join("\n").trim());
    return m;
  }
  readComments() {
    const m = new Map(); for (const n of kids(this.parts.comments?.doc.documentElement, "comment")) m.set(val(n, "id"), { by: val(n, "author") || "", when: val(n, "date") || "", text: [...n.getElementsByTagNameNS(W, "p")].map(p => [...p.getElementsByTagNameNS(W, "t")].map(t => t.textContent).join("")).join("\n").trim() });
    return m;
  }
  addNote(s) {
    if (!this.parts.footnotes) { this.parts.footnotes = { path: this.dir + "footnotes.xml", doc: parse(`<w:footnotes xmlns:w="${W}"><w:footnote w:type="separator" w:id="-1"><w:p><w:r><w:separator/></w:r></w:p></w:footnote><w:footnote w:type="continuationSeparator" w:id="0"><w:p><w:r><w:continuationSeparator/></w:r></w:p></w:footnote></w:footnotes>`) }; this.addPart("footnotes", "footnotes.xml", "application/vnd.openxmlformats-officedocument.wordprocessingml.footnotes+xml"); }
    const ids = kids(this.parts.footnotes.doc.documentElement, "footnote").map(n => +val(n, "id")), id = String(Math.max(0, ...ids) + 1);
    this.setNote(id, s); return id;
  }
  setNote(id, s) {
    const p = this.parts.footnotes, d = p.doc, old = kids(d.documentElement, "footnote").find(n => val(n, "id") === id);
    const st = this.styles.has("FootnoteText") ? '<w:pPr><w:pStyle w:val="FootnoteText"/></w:pPr>' : "";
    const n = d.importNode(parse(`<w:footnote xmlns:w="${W}" w:id="${id}">` + clean(s).split("\n").map((l, i) => `<w:p>${st}${i ? "" : '<w:r><w:rPr><w:vertAlign w:val="superscript"/></w:rPr><w:footnoteRef/></w:r><w:r><w:t xml:space="preserve"> </w:t></w:r>'}<w:r><w:t xml:space="preserve">${esc(l)}</w:t></w:r></w:p>`).join("") + "</w:footnote>").documentElement, true);
    if (old) old.replaceWith(n); else d.documentElement.append(n);
    p.changed = true; this.notes.set(id, s);
  }
  addComment(s, by) {
    if (!this.parts.comments) { this.parts.comments = { path: this.dir + "comments.xml", doc: parse(`<w:comments xmlns:w="${W}"/>`) }; this.addPart("comments", "comments.xml", "application/vnd.openxmlformats-officedocument.wordprocessingml.comments+xml"); }
    const d = this.parts.comments.doc, id = String(Math.max(-1, ...kids(d.documentElement, "comment").map(n => +val(n, "id"))) + 1), when = new Date().toISOString().slice(0, 19) + "Z";
    d.documentElement.append(d.importNode(parse(`<w:comment xmlns:w="${W}" w:id="${id}" w:author="${esc(clean(by))}" w:date="${when}" w:initials="${esc(clean(by).slice(0, 1))}">` + clean(s).split("\n").map(l => `<w:p><w:r><w:t xml:space="preserve">${esc(l)}</w:t></w:r></w:p>`).join("") + "</w:comment>").documentElement, true));
    this.parts.comments.changed = true; this.comments.set(id, { by, when, text: s }); return id;
  }

  // ------------------------------------------------------------------------------------ to the page (HTML)

  keep(n) { this.src.push(n); return this.src.length - 1; }

  /** Fills an element with the document. */
  render(page) {
    page.textContent = ""; this.page = page; this.inField = 0;
    this.blocks(this.body, page);
    if (!page.children.length || page.lastElementChild.matches("table,.x")) page.append(this.newPara());
    this.number(page);
    for (const e of page.querySelectorAll("[data-i]")) this.mark(e);
    this.was = new Set(page.querySelectorAll("[data-i]"));
  }
  /** What an element was like when it was read. */
  mark(e) { this.prints ||= []; this.prints[+e.dataset.i] = this.print(e); }
  print(e) { const c = e.cloneNode(true); for (const x of [c, ...c.querySelectorAll("*")]) for (const a of ["data-n", "data-i", "contenteditable", "src", "class"]) if (a !== "class" || x.classList.contains("on") || !x.className) x.removeAttribute(a); return c.outerHTML; }

  newPara(like) { const p = document.createElement("p"); p.dataset.s = like?.dataset.s || this.normal; p.className = "s-" + this.cls(p.dataset.s); p.append(document.createElement("br")); return p; }

  blocks(from, to) {
    for (const e of from.children) {
      if (e.localName === "p" && e.namespaceURI === W) to.append(this.para(e));
      else if (e.localName === "tbl") to.append(this.table(e));
      else if (e.localName === "sdt" && !this.isToc(e) && kid(e, "sdtContent")) {
        const d = document.createElement("div"); d.className = "w"; d.dataset.w = this.keep(e); this.blocks(kid(e, "sdtContent"), d); to.append(d);
      } else if (e.localName === "sectPr" && from === this.body) this.sect = e;
      else if (e.localName === "tcPr") continue;
      else {
        const d = document.createElement("div"); d.className = "x"; d.contentEditable = "false"; d.dataset.x = this.keep(e);
        if (e.localName === "sdt" || e.localName === "customXml" || e.localName === "altChunk" || e.localName === "oMathPara") { d.classList.add("shown"); for (const p of e.getElementsByTagNameNS(W, "p")) { const l = document.createElement("div"); l.textContent = [...p.getElementsByTagName("*")].filter(t => t.localName === "t" || t.localName === "tab").map(t => t.localName === "tab" ? "\t" : t.textContent).join(""); d.append(l); } if (!d.textContent) d.textContent = "Part of the document that's kept as it is"; }
        to.append(d);
      }
    }
  }
  isToc(e) { return [...e.getElementsByTagNameNS(W, "docPartGallery")].some(g => /table of contents/i.test(val(g))); }

  para(e) {
    const pr = kid(e, "pPr"), id = val(kid(pr, "pStyle")) || this.normal, st = this.styles.get(id), kind = st?.kind || "p";
    const p = document.createElement(TAG[kind] || "p"); p.dataset.s = id; p.className = "s-" + this.cls(id) + (kind === "p" || TAG[kind] ? "" : " k-" + kind); p.dataset.i = this.keep(e);
    const np = kid(pr, "numPr"), nid = np ? val(kid(np, "numId")) : st?.num?.id, lv = +((np && val(kid(np, "ilvl"))) ?? st?.num?.level ?? 0);
    const lk = nid && nid !== "0" && this.listKind(nid, lv);
    Object.assign(p.style, {}); for (const [k, v] of Object.entries(this.paraCss(pr))) if (!lk || !/^(margin-left|text-indent)$/.test(k)) p.style.setProperty(k, v);
    if (lk) { p.dataset.l = lk.l; p.dataset.v = lv; p.dataset.num = nid; if (lk.c) p.dataset.c = "1"; if (np === null) p.dataset.by = "style"; }
    if (on(kid(pr, "pageBreakBefore")) && kid(pr, "pageBreakBefore")) p.classList.add("newpage");
    this.inline(e, p);
    const ends = [...kid(pr, "rPr")?.children || []].filter(c => /^(ins|del|moveFrom|moveTo)$/.test(c.localName)), end = ends.find(c => /^(del|moveFrom)$/.test(c.localName)) || ends[0]; // its end was added or taken out
    if (end) { const t = document.createElement(/^(ins|moveTo)$/.test(end.localName) ? "ins" : "del"); t.className = "end"; t.contentEditable = "false"; t.dataset.by = val(end, "author") || ""; t.dataset.at = val(end, "date") || ""; p.append(t); }
    if (!p.firstChild || p.lastChild.nodeName === "BR") p.append(document.createElement("br"));
    return p;
  }

  hiddenMark(e, cls = "m") { const s = document.createElement("span"); s.className = cls; s.contentEditable = "false"; s.dataset.x = this.keep(e); return s; }

  // equations: each is drawn by the browser from what's in the file, which stays as it is until someone changes it
  /** The equations in an m:oMath or m:oMathPara. */
  maths(e) { return e.localName === "oMathPara" ? kids2(e, "oMath") : [e]; }
  equationMark(e) {
    const s = this.hiddenMark(e, "x eq"), display = e.localName === "oMathPara", l = this.maths(e).map(Tex.read).filter(n => n.k !== "row" || n.items.length);
    if (l.length) s.append(...l.map(n => drawn2(Tex.mathml(n, { display })))); else s.textContent = [...e.getElementsByTagName("*")].filter(t => t.localName === "t").map(t => t.textContent).join("") || "equation"; return s;
  }
  /** A new equation from LaTeX. Throws a Problem if it can't be read. */
  newEquation(tex, display) { const x = Tex.omml(Tex.parse(tex)), m = new DOMParser().parseFromString(display ? `<m:oMathPara xmlns:m="${Tex.M}">${x}</m:oMathPara>` : x, "text/xml").documentElement; return this.equationMark(m); }
  /** What an equation on the page says: { tex, display, many }. */
  equation(s) { const e = this.src[+s.dataset.x], l = this.maths(e).map(Tex.read); return { tex: l.map(Tex.write).join(" \\\\ "), plain: l.map(Tex.plain).join("; "), trees: l, display: e.localName === "oMathPara", many: l.length > 1 }; }
  /** The same equation, on a line of its own or in the text. */
  setDisplay(s, display) { const o = this.maths(this.src[+s.dataset.x])[0].cloneNode(true); if (!display) return this.equationMark(o); const p = o.ownerDocument.createElementNS(Tex.M, "m:oMathPara"); p.append(o); return this.equationMark(p); }

  inline(from, to) {
    for (const e of from.children) {
      const n = e.localName;
      if (e.namespaceURI === W) switch (n) {
        case "pPr": case "proofErr": case "bookmarkStart": case "bookmarkEnd": case "permStart": case "permEnd": continue;
        case "r": this.run(e, to); continue;
        case "ins": case "moveTo": case "del": case "moveFrom": {
          const t = document.createElement(n === "ins" || n === "moveTo" ? "ins" : "del"); t.dataset.by = val(e, "author") || ""; t.dataset.at = val(e, "date") || ""; this.inline(e, t); if (t.childNodes.length) to.append(t); continue;
        }
        case "hyperlink": {
          const a = document.createElement("a"), r = this.rel.get(e.getAttributeNS(R, "id")), an = val(e, "anchor"); const h = r?.external ? r.target : an ? "#" + an : null;
          if (h && /^(https?:|mailto:|tel:|#)/i.test(h)) a.setAttribute("href", h); a.dataset.w = this.keep(e); this.inline(e, a); to.append(a); continue;
        }
        case "sdt": case "smartTag": case "customXml": case "fldSimple": {
          const s = document.createElement("span"); s.className = "w"; s.dataset.w = this.keep(e); this.inline(n === "sdt" ? kid(e, "sdtContent") || e : e, s); to.append(s); continue;
        }
        case "commentRangeStart": to.append(this.hiddenMark(e)); continue;
        case "commentRangeEnd": to.append(this.hiddenMark(e)); continue;
      }
      if (n === "oMath" || n === "oMathPara") { to.append(this.equationMark(e)); continue; }
      to.append(this.hiddenMark(e));
    }
  }

  run(e, to) {
    const pr = kid(e, "rPr"), css = this.runCss(pr); let at = to;
    const into = (tag, set) => { const s = document.createElement(tag); if (set) set(s); at.append(s); at = s; };
    const rest = pr && [...pr.children].some(c => !"b bCs i iCs u strike color sz szCs highlight vertAlign noProof lang rPrChange".split(" ").includes(c.localName) && !(c.localName === "rFonts" && val(c, "ascii") && !val(c, "asciiTheme")));
    const has = [...e.children].some(c => c.localName !== "rPr"); if (!has) return;
    const special = [...e.children].find(c => ["footnoteReference", "endnoteReference", "commentReference"].includes(c.localName));
    if (special) {
      const s = this.hiddenMark(e, special.localName === "commentReference" ? "cm" : "fn"), id = val(special, "id");
      if (special.localName === "commentReference") { s.dataset.cm = id; s.textContent = "💬"; } else { s.dataset[special.localName === "footnoteReference" ? "fn" : "en"] = id; }
      to.append(s); return;
    }
    if (rest) into("span", s => s.dataset.p = this.keep(pr));
    if (css["font-weight"] === "700") into("b"); if (css["font-style"] === "italic") into("i");
    if (/underline/.test(css["text-decoration"] || "")) into("u"); if (/line-through/.test(css["text-decoration"] || "")) into("s");
    if (css["vertical-align"]) into(css["vertical-align"] === "super" ? "sup" : "sub");
    const st = {}; for (const k of ["color", "background-color", "font-size", "font-family", "text-transform", "font-variant", "display"]) if (css[k]) st[k] = css[k];
    if (css["font-weight"] === "400") st["font-weight"] = "400"; if (css["font-style"] === "normal") st["font-style"] = "normal";
    const rs = val(kid(pr, "rStyle")); if (rs && this.styles.has(rs)) into("span", s => { s.className = "s-" + this.cls(rs); });
    if (Object.keys(st).length) into("span", s => { for (const k in st) s.style.setProperty(k, st[k]); const f = kid(pr, "rFonts"); if (st["font-family"] && f) s.dataset.f = val(f, "ascii") || val(f, "hAnsi") || (/major/.test(val(f, "asciiTheme") || "") ? this.major : this.minor); });
    const add = s => { if (at.lastChild?.nodeType === 3) at.lastChild.data += s; else at.append(s); };
    for (const c of e.children) switch (c.localName) {
      case "rPr": case "lastRenderedPageBreak": break;
      case "t": case "delText": add(c.textContent); break;
      case "tab": case "ptab": add("\t"); break;
      case "noBreakHyphen": add("\u2011"); break;
      case "softHyphen": add("\u00ad"); break;
      case "cr": at.append(document.createElement("br")); break;
      case "br": if (!val(c, "type") || val(c, "type") === "textWrapping") at.append(document.createElement("br")); else { const s = this.hiddenMark(this.alone(e, c), "pb"); s.textContent = val(c, "type") === "column" ? "column break" : "page break"; at.append(s); } break;
      case "drawing": case "pict": case "object": case "AlternateContent": at.append(this.drawing(e, c)); break;
      default: at.append(this.hiddenMark(this.alone(e, c)));
    }
  }
  /** One thing out of a run, in a run of its own. */
  alone(run, c) { const r = run.cloneNode(false), pr = kid(run, "rPr"); if (pr) r.append(pr.cloneNode(true)); r.append(c.cloneNode(true)); return r; }

  drawing(run, c) {
    const pick = c.localName === "AlternateContent" ? kid(c, "Choice") || c : c, all = [...pick.getElementsByTagName("*")], blip = all.find(x => x.localName === "blip"), old = all.find(x => x.localName === "imagedata");
    const words = all.filter(x => x.localName === "txbxContent")[0], rid = blip?.getAttributeNS(R, "embed") || old?.getAttributeNS(R, "id"), r = this.rel.get(rid), one = this.alone(run, c);
    if (r && !words && all.filter(x => x.localName === "blip").length <= 1) {
      const path = this.path(r.target), b = this.files.get(path), type = b && sniff(b);
      if (b && type) {
        const ex = all.find(x => x.localName === "extent"), doc = all.find(x => x.localName === "docPr"), i = document.createElement("img");
        let w = num(ex?.getAttribute("cx")) / 9525, h = num(ex?.getAttribute("cy")) / 9525;
        const st = all.find(x => x.localName === "shape")?.getAttribute("style") || ""; if (!w) { w = pts(/(?:^|;)width:([^;]+)/.exec(st)?.[1]) / 0.75; h = pts(/(?:^|;)height:([^;]+)/.exec(st)?.[1]) / 0.75; }
        i.src = this.show(path, b, type); i.dataset.m = path; i.dataset.x = this.keep(one); if (w) { i.width = Math.round(w); i.height = Math.round(h); } i.alt = doc?.getAttribute("descr") || ""; i.contentEditable = "false";
        return i;
      }
    }
    const s = this.hiddenMark(one, "x obj");
    s.textContent = words ? [...words.getElementsByTagNameNS(W, "t")].map(t => t.textContent).join("") || "Text box" : all.some(x => x.localName === "chart") ? "Chart" : all.some(x => x.localName === "relIds") ? "Diagram" : all.some(x => x.localName === "OLEObject") ? "Embedded file" : blip || old ? "Picture" : "Drawing";
    return s;
  }
  show(key, bytes, type) { let m = this.media.get(key); if (!m) { m = { bytes, type, url: URL.createObjectURL(new Blob([bytes], { type })) }; this.media.set(key, m); } return m.url; }

  table(e) {
    const t = document.createElement("table"), b = document.createElement("tbody"); t.dataset.i = this.keep(e); t.append(b);
    const grid = kids(kid(e, "tblGrid"), "gridCol").map(g => num(val(g, "w"))), all = grid.reduce((x, y) => x + y, 0);
    if (all) { const cg = document.createElement("colgroup"); for (const g of grid) { const c = document.createElement("col"); c.style.width = r2(g / all * 100) + "%"; cg.append(c); } t.prepend(cg); }
    const open = [];
    for (const r of e.children) {
      if (r.localName !== "tr") continue;
      const tr = document.createElement("tr"), pr = kid(r, "trPr"); tr.dataset.i = this.keep(r); if (kid(pr, "tblHeader") && on(kid(pr, "tblHeader"))) tr.className = "head";
      let col = num(val(kid(pr, "gridBefore")));
      const cells = [...r.children].flatMap(c => c.localName === "sdt" ? kids(kid(c, "sdtContent"), "tc") : c.localName === "tc" ? [c] : []);
      for (const c of cells) {
        const cp = kid(c, "tcPr"), span = Math.max(1, num(val(kid(cp, "gridSpan")), 1)), vm = kid(cp, "vMerge");
        if (vm && val(vm) !== "restart" && open[col]) { open[col].rowSpan++; col += span; continue; }
        const td = document.createElement("td"); td.dataset.i = this.keep(c); if (span > 1) td.colSpan = span;
        const f = val(kid(cp, "shd"), "fill"); if (/^[0-9a-f]{6}$/i.test(f || "")) td.style.backgroundColor = "#" + f.toLowerCase();
        const va = val(kid(cp, "vAlign")); if (va) td.style.verticalAlign = va === "center" ? "middle" : va;
        this.blocks(c, td); if (!td.children.length) td.append(this.newPara());
        open[col] = vm ? td : null; tr.append(td); col += span;
      }
      b.append(tr);
    }
    return t;
  }

  // -------------------------------------------------------------------------------------- back into the file

  el(n, attrs = {}) { const e = this.doc.createElementNS(W, "w:" + n); for (const k in attrs) e.setAttributeNS(W, "w:" + k, String(attrs[k])); return e; }
  put(pr, order, name, e) {
    const old = kid(pr, name); if (!e) { old?.remove(); return; }
    if (old) { old.replaceWith(e); return; }
    const at = order.indexOf(name); let before = null; for (const c of pr.children) if (order.indexOf(c.localName) > at) { before = c; break; }
    pr.insertBefore(e, before);
  }

  /** Writes the page into the document and gives the file's bytes. */
  async save(page, meta) {
    this.used = new Set(); this.number(page);
    const out = this.out(page), body = this.body;
    if (this.sect && !this.sect.parentNode) body.append(this.sect);
    const keep = this.sect; while (body.firstChild) body.firstChild.remove();
    body.append(...out); if (keep) body.append(keep);
    this.files.set(this.main, text(this.doc));
    for (const k in this.parts) if (this.parts[k].changed) this.files.set(this.parts[k].path, text(this.parts[k].doc));
    this.setCore(meta);
    return zip(this.files);
  }
  same(e) { const i = +e.dataset.i; return e.dataset.i !== undefined && this.prints?.[i] !== undefined && this.prints[i] === this.print(e); }
  /** The original, or a copy of it with its own identity if it's used more than once. */
  again(i) {
    const n = this.src[i].cloneNode(true);
    if (this.used.has(i)) for (const x of [n, ...n.getElementsByTagName("*")]) { for (const a of [...x.attributes]) if (/paraId$|textId$/.test(a.name)) x.removeAttributeNode(a); if (/^(bookmark|sectPr$)/.test(x.localName)) x.remove(); }
    this.used.add(i); return n;
  }

  out(root) {
    const o = [];
    for (const e of root.childNodes) {
      if (e.nodeType === 3) { if (e.data.trim()) { const p = this.el("p"); this.runs(e, p, {}); o.push(p); } continue; }
      if (e.nodeType !== 1) continue;
      if (e.dataset.x !== undefined) { o.push(this.again(+e.dataset.x)); continue; }
      if (e.nodeName === "TABLE") { o.push(this.same(e) ? this.again(+e.dataset.i) : this.tableOut(e)); continue; }
      if (e.nodeName === "DIV") {
        if (e.dataset.w !== undefined) { const s = this.src[+e.dataset.w].cloneNode(true), c = kid(s, "sdtContent"); while (c.firstChild) c.firstChild.remove(); c.append(...this.out(e)); if (!c.children.length) continue; o.push(s); continue; }
        if ([...e.children].some(c => /^(P|DIV|H[1-6]|TABLE)$/.test(c.nodeName))) { o.push(...this.out(e)); continue; }
      }
      o.push(this.same(e) ? this.again(+e.dataset.i) : this.paraOut(e));
    }
    return o;
  }

  paraOut(e) {
    const src = e.dataset.i !== undefined ? this.src[+e.dataset.i] : null, p = this.el("p"), old = src?.localName === "p" ? kid(src, "pPr") : null, pr = old ? old.cloneNode(true) : this.el("pPr"), first = src && !this.used.has(+e.dataset.i);
    if (src) this.used.add(+e.dataset.i);
    if (!first) kid(pr, "sectPr")?.remove(); // the section ends where it ended, once
    kid(pr, "pPrChange")?.remove(); const mark = kid(pr, "rPr"); if (mark) for (const c of [...mark.children]) if (/^(ins|del|moveFrom|moveTo|rPrChange)$/.test(c.localName)) c.remove();
    const sign = [...e.querySelectorAll(":scope > .end")].at(-1); // one in the middle is from a paragraph that has joined on since
    if (sign && !sign.nextSibling) { let m = kid(pr, "rPr"); if (!m) { m = this.el("rPr"); this.put(pr, P_ORDER, "rPr", m); } const w = this.el(sign.nodeName.toLowerCase(), { id: 90000 + (this.rev = (this.rev || 0) + 1), author: clean(sign.dataset.by || "Unknown") }); if (sign.dataset.at) w.setAttributeNS(W, "w:date", sign.dataset.at); m.prepend(w); }
    const id = e.dataset.s && this.styles.has(e.dataset.s) ? e.dataset.s : this.normal;
    this.put(pr, P_ORDER, "pStyle", id === this.normal ? null : this.el("pStyle", { val: id }));
    const was = this.paraCss(old), css = {}; for (const k of ["text-align", "margin-top", "margin-bottom", "margin-left", "margin-right", "text-indent", "line-height"]) css[k] = e.style.getPropertyValue(k);
    const differs = (...k) => k.some(x => (css[x] || "") !== (was[x] || ""));
    if (differs("text-align")) this.put(pr, P_ORDER, "jc", css["text-align"] ? this.el("jc", { val: { justify: "both", start: "left", end: "right" }[css["text-align"]] || css["text-align"] }) : null);
    if (differs("margin-top", "margin-bottom", "line-height")) {
      const s = kid(pr, "spacing")?.cloneNode(true) || this.el("spacing"), set = (k, v) => v === null ? s.removeAttributeNS(W, k) : s.setAttributeNS(W, "w:" + k, String(v));
      if (differs("margin-top")) set("before", css["margin-top"] ? Math.round(pts(css["margin-top"]) * 20) : null); if (differs("margin-bottom")) set("after", css["margin-bottom"] ? Math.round(pts(css["margin-bottom"]) * 20) : null);
      if (differs("line-height")) { set("line", css["line-height"] ? Math.round(num(css["line-height"]) / 1.2 * 240) : null); set("lineRule", css["line-height"] ? "auto" : null); }
      this.put(pr, P_ORDER, "spacing", s.attributes.length ? s : null);
    }
    const lst = e.dataset.l; let hadList = kid(pr, "numPr") && val(kid(kid(pr, "numPr"), "numId")) !== "0" || !!e.dataset.by;
    if (!lst && differs("margin-left", "margin-right", "text-indent")) {
      const s = this.el("ind"), l = css["margin-left"], r = css["margin-right"], t = pts(css["text-indent"]);
      if (l) s.setAttributeNS(W, "w:left", Math.round(pts(l) * 20)); if (r) s.setAttributeNS(W, "w:right", Math.round(pts(r) * 20)); if (t) s.setAttributeNS(W, t < 0 ? "w:hanging" : "w:firstLine", Math.round(Math.abs(t) * 20));
      this.put(pr, P_ORDER, "ind", s.attributes.length ? s : null);
    }
    if (lst) {
      const was = kid(pr, "numPr"), same = was && val(kid(was, "numId")) === e.dataset.num && (val(kid(was, "ilvl")) || "0") === (e.dataset.v || "0");
      if (!same && !(e.dataset.by && !was && e.dataset.num === this.styles.get(id)?.num?.id && +e.dataset.v === this.styles.get(id).num.level)) { const n = this.el("numPr"); n.append(this.el("ilvl", { val: e.dataset.v || 0 }), this.el("numId", { val: e.dataset.num })); this.put(pr, P_ORDER, "numPr", n); if (was) this.put(pr, P_ORDER, "ind", null); }
    } else if (hadList || this.styles.get(id)?.num) {
      if (this.styles.get(id)?.num) { const n = this.el("numPr"); n.append(this.el("numId", { val: 0 })); this.put(pr, P_ORDER, "numPr", n); } else { this.put(pr, P_ORDER, "numPr", null); if (!css["margin-left"] && hadList) this.put(pr, P_ORDER, "ind", null); }
    }
    const nb = e.classList.contains("newpage"); if (nb !== !!(kid(pr, "pageBreakBefore") && on(kid(pr, "pageBreakBefore")))) this.put(pr, P_ORDER, "pageBreakBefore", nb ? this.el("pageBreakBefore") : null);
    if (pr.children.length) p.append(pr);
    if (first) for (const b of kids(src, "bookmarkStart")) p.append(b.cloneNode(true));
    for (const c of e.childNodes) this.runs(c, p, {});
    if (first) for (const b of kids(src, "bookmarkEnd")) p.append(b.cloneNode(true));
    const last = p.lastElementChild; if (last?.localName === "r" && last.dataset?.never) last.remove();
    // the line break that holds an empty line open isn't in the document
    const rs = [...p.getElementsByTagNameNS(W, "r")], end = rs.at(-1); if (e.lastChild && this.lastIsBr(e) && end && end.lastElementChild?.localName === "br" && !val(end.lastElementChild, "type")) { end.lastElementChild.remove(); if (![...end.children].some(c => c.localName !== "rPr")) end.remove(); }
    return p;
  }
  lastIsBr(e) { let l = e.lastChild; while (l && l.nodeType === 1 && l.nodeName !== "BR" && l.lastChild) l = l.lastChild; return l?.nodeName === "BR"; }

  /** Writes what's in a paragraph. f is the formatting so far. */
  runs(n, to, f) {
    if (n.nodeType === 3) { if (n.data) this.words(n.data, to, f); return; }
    if (n.nodeType !== 1) return;
    const t = n.nodeName, d = n.dataset;
    if (t === "BR") { const r = this.runOut(f); r.append(this.el("br")); to.append(r); return; }
    if (t === "IMG") { const r = this.imgOut(n); if (r) to.append(r); return; }
    if (d.x !== undefined) { to.append(this.again(+d.x)); return; }
    if (d.fn !== undefined || d.cm !== undefined) { const r = this.el("r"); if (d.fn !== undefined) { const p = this.el("rPr"); p.append(this.styles.has("FootnoteReference") ? this.el("rStyle", { val: "FootnoteReference" }) : this.el("vertAlign", { val: "superscript" })); r.append(p, this.el("footnoteReference", { id: d.fn })); } else r.append(this.el("commentReference", { id: d.cm })); if (d.cm !== undefined) to.append(this.el("commentRangeEnd", { id: d.cm })); to.append(r); return; }
    if (d.cs !== undefined) { to.append(this.el("commentRangeStart", { id: d.cs })); return; }
    if (d.pb !== undefined) { const r = this.el("r"); r.append(this.el("br", { type: "page" })); to.append(r); return; }
    const g = { ...f }, inner = to2 => { for (const c of n.childNodes) this.runs(c, to2, g); };
    if (n.classList?.contains("end")) return;
    if (t === "INS" || t === "DEL") { const w = this.el(t.toLowerCase(), { id: 90000 + (this.rev = (this.rev || 0) + 1), author: clean(d.by || "Unknown") }); if (d.at) w.setAttributeNS(W, "w:date", d.at); if (t === "DEL") g.del = true; inner(w); if (w.children.length) to.append(w); return; }
    if (t === "A") {
      const h = n.getAttribute("href") || "", old = d.w !== undefined ? this.src[+d.w] : null; let a;
      const was = old && (this.rel.get(old.getAttributeNS(R, "id"))?.target ?? "#" + val(old, "anchor"));
      if (old && (was === h || !h)) a = old.cloneNode(false); else if (h.startsWith("#")) a = this.el("hyperlink", { anchor: h.slice(1) }); else if (h) { a = this.el("hyperlink", { history: 1 }); a.setAttributeNS(R, "r:id", this.addRel("hyperlink", h, true)); } else { inner(to); return; }
      if (!old && this.styles.has("Hyperlink")) g.rstyle = "Hyperlink"; inner(a); if (a.childNodes.length) to.append(a); return;
    }
    if (d.w !== undefined) { const s = this.src[+d.w].cloneNode(false), o = this.src[+d.w]; let c = s; for (const k of o.children) { if (/Pr$/.test(k.localName)) s.append(k.cloneNode(true)); if (k.localName === "sdtContent") { c = k.cloneNode(false); s.append(c); } } inner(c); if (c.childNodes.length) to.append(s); return; }
    if (d.p !== undefined) g.pr = this.src[+d.p];
    const s = n.style, w = s.fontWeight;
    if (t === "B" || t === "STRONG" || w === "bold" || +w >= 600) g.b = true; else if (w === "normal" || w && +w < 600) g.b = false;
    if (t === "I" || t === "EM" || s.fontStyle === "italic") g.i = true; else if (s.fontStyle === "normal") g.i = false;
    const dl = s.textDecorationLine || s.textDecoration || ""; if (t === "U" || /underline/.test(dl)) g.u = true; if (/^(S|STRIKE|DEL)$/.test(t) || /line-through/.test(dl)) g.s = true;
    if (t === "SUP" || s.verticalAlign === "super") g.v = "superscript"; if (t === "SUB" || s.verticalAlign === "sub") g.v = "subscript";
    const col = t === "FONT" && n.color ? hex(n.color) || n.color : s.color.startsWith("var") ? null : hex(s.color); if (col) g.color = col; if (hex(s.backgroundColor)) g.bg = hex(s.backgroundColor); else if (/^(transparent|rgba\(0, 0, 0, 0\))$/.test(s.backgroundColor)) g.bg = null;
    if (/pt$|px$/.test(s.fontSize)) g.size = pts(s.fontSize); const ff = d.f || (t === "FONT" && n.face) || (s.fontFamily ? s.fontFamily.split(",")[0].replace(/["']/g, "").trim() : ""); if (ff) g.font = ff;
    if (t === "CODE" || t === "KBD" || t === "TT") g.font = "Consolas";
    if (/^(P|DIV|LI|H[1-6])$/.test(t) && to.localName === "p" && [...to.children].some(c => c.localName === "r")) { const r = this.runOut(f); r.append(this.el("br")); to.append(r); }
    inner(to);
  }
  words(s, to, f) {
    s = clean(s).replace(/\u200b/g, ""); if (!s) return; const r = this.runOut(f);
    for (const x of s.split(/(\t|\n|\u00ad|\u2011)/)) {
      if (x === "\t") r.append(this.el("tab")); else if (x === "\u00ad") r.append(this.el("softHyphen")); else if (x === "\u2011") r.append(this.el("noBreakHyphen"));
      else if (x) { const t = this.el(f.del ? "delText" : "t"); t.textContent = x === "\n" ? " " : x; t.setAttributeNS(XML, "xml:space", "preserve"); r.append(t); }
    }
    to.append(r);
  }
  runOut(f) {
    const r = this.el("r"), pr = f.pr ? f.pr.cloneNode(true) : this.el("rPr"), was = f.pr ? this.runCss(f.pr) : {}, put = (n, e) => this.put(pr, R_ORDER, n, e); kid(pr, "rPrChange")?.remove();
    const tog = (n, v) => { if (v === undefined) put(n, null); else put(n, v ? this.el(n) : this.el(n, { val: 0 })); };
    if (f.rstyle && !kid(pr, "rStyle")) put("rStyle", this.el("rStyle", { val: f.rstyle }));
    tog("b", f.b); if (f.b === undefined) put("bCs", null); tog("i", f.i); if (f.i === undefined) put("iCs", null);
    if (f.u) { if (!kid(pr, "u") || !on(kid(pr, "u"))) put("u", this.el("u", { val: "single" })); } else if (kid(pr, "u") && on(kid(pr, "u"))) put("u", null);
    if (f.s) { if (!kid(pr, "strike") && !kid(pr, "dstrike")) put("strike", this.el("strike")); } else { put("strike", null); put("dstrike", null); }
    put("vertAlign", f.v ? this.el("vertAlign", { val: f.v }) : null);
    if ((was.color || null) !== (f.color || null)) put("color", f.color ? this.el("color", { val: f.color.replace("#", "").toUpperCase() }) : null);
    if ((was["background-color"] || null) !== (f.bg || null)) { put("highlight", null); put("shd", null); if (f.bg) { const h = Object.entries(HIGH).find(x => x[1] === f.bg); if (h) put("highlight", this.el("highlight", { val: h[0] })); else put("shd", this.el("shd", { val: "clear", color: "auto", fill: f.bg.slice(1).toUpperCase() })); } }
    if ((was["font-size"] ? pts(was["font-size"]) : null) !== (f.size || null)) { put("sz", f.size ? this.el("sz", { val: Math.round(f.size * 2) }) : null); put("szCs", f.size ? this.el("szCs", { val: Math.round(f.size * 2) }) : null); }
    const rf = kid(pr, "rFonts"), wf = rf && (val(rf, "ascii") || val(rf, "hAnsi") || (val(rf, "asciiTheme") ? /major/.test(val(rf, "asciiTheme")) ? this.major : this.minor : null)); if (f.font && f.font !== wf) put("rFonts", this.el("rFonts", { ascii: f.font, hAnsi: f.font, cs: f.font })); else if (!f.font && wf) put("rFonts", null);
    if (pr.children.length) r.append(pr); return r;
  }
  imgOut(n) {
    const cx = Math.max(1, Math.round((attr(n, "width") || 300) * 9525)), cy = Math.max(1, Math.round((attr(n, "height") || 200) * 9525));
    if (n.dataset.x !== undefined) {
      const r = this.again(+n.dataset.x), all = [...r.getElementsByTagName("*")], ex = all.find(x => x.localName === "extent");
      if (ex && (Math.abs(ex.getAttribute("cx") - cx) > 9525 || Math.abs(ex.getAttribute("cy") - cy) > 9525)) { for (const e of [ex, ...all.filter(x => x.localName === "ext" && x.hasAttribute("cx"))]) { e.setAttribute("cx", cx); e.setAttribute("cy", cy); } }
      const dp = all.find(x => x.localName === "docPr"); if (dp && (dp.getAttribute("descr") || "") !== n.alt) dp.setAttribute("descr", clean(n.alt));
      return r;
    }
    const m = this.media.get(n.dataset.m); if (!m) return null;
    const ext = { "image/png": "png", "image/jpeg": "jpeg", "image/gif": "gif" }[m.type] || "png";
    if (!m.rid) { let i = 1; while (this.files.has(`${this.dir}media/quill${i}.${ext}`)) i++; const name = `media/quill${i}.${ext}`; this.files.set(this.dir + name, m.bytes); m.rid = this.addRel("image", name); this.type(ext, m.type); }
    const id = this.pic = (this.pic || 5000) + 1, r = this.el("r");
    r.append(this.doc.importNode(parse(`<w:drawing xmlns:w="${W}"><wp:inline xmlns:wp="${WP}" distT="0" distB="0" distL="0" distR="0"><wp:extent cx="${cx}" cy="${cy}"/><wp:docPr id="${id}" name="Picture ${id}" descr="${esc(clean(n.alt))}"/><wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a="${A}" noChangeAspect="1"/></wp:cNvGraphicFramePr><a:graphic xmlns:a="${A}"><a:graphicData uri="${PIC}"><pic:pic xmlns:pic="${PIC}"><pic:nvPicPr><pic:cNvPr id="${id}" name="Picture ${id}"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip xmlns:r="${R}" r:embed="${m.rid}"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${cx}" cy="${cy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing>`).documentElement, true));
    return r;
  }

  tableOut(t) {
    const src = t.dataset.i !== undefined ? this.src[+t.dataset.i] : null, out = this.el("tbl"), rows = [...t.rows], cols = Math.max(1, ...grid(t).map(r => r.length));
    if (src) this.used.add(+t.dataset.i);
    let pr = src && kid(src, "tblPr")?.cloneNode(true);
    if (!pr) { pr = this.el("tblPr"); if (this.styles.has("TableGrid")) pr.append(this.el("tblStyle", { val: "TableGrid" })); pr.append(this.el("tblW", { w: 5000, type: "pct" })); if (!this.styles.has("TableGrid")) { const b = this.el("tblBorders"); for (const s of ["top", "left", "bottom", "right", "insideH", "insideV"]) b.append(this.el(s, { val: "single", sz: 4, space: 0, color: "auto" })); pr.append(b); } pr.append(this.el("tblLook", { val: "04A0" })); }
    let g = src && kid(src, "tblGrid"), widths = kids(g, "gridCol").map(c => num(val(c, "w")));
    const total = widths.reduce((a, b) => a + b, 0) || 9026;
    if (widths.length !== cols) { const cs = [...t.querySelectorAll(":scope > colgroup > col")].map(c => num(c.style.width)); widths = Array.from({ length: cols }, (_, i) => Math.round(cs.length === cols && cs.every(x => x > 0) ? total * cs[i] / cs.reduce((a, b) => a + b, 0) : total / cols)); g = this.el("tblGrid"); for (const w of widths) g.append(this.el("gridCol", { w })); var resized = true; } else g = g.cloneNode(true);
    out.append(pr, g);
    const map = grid(t);
    rows.forEach((tr, y) => {
      const i = tr.dataset.i, rs = i !== undefined ? this.src[+i] : null, twice = i !== undefined && this.used.has(+i), row = this.el("tr"); if (i !== undefined) this.used.add(+i);
      if (rs) for (const c of rs.children) if (/^(tblPrEx|trPr)$/.test(c.localName)) row.append(c.cloneNode(true));
      const tp0 = kid(row, "trPr"), head = tr.classList.contains("head"); if (tp0) for (const c of [...tp0.children]) if (/^(ins|del|trPrChange)$/.test(c.localName)) c.remove();
      if (head !== !!(tp0 && kid(tp0, "tblHeader"))) { let tp = tp0; if (!tp) { tp = this.el("trPr"); row.append(tp); } if (head) tp.append(this.el("tblHeader")); else kid(tp, "tblHeader").remove(); }
      for (let x = 0; x < map[y].length;) {
        const m = map[y][x]; if (!m) { const c = this.el("tc"), p = this.el("tcPr"); p.append(this.el("tcW", { w: widths[x], type: "dxa" })); c.append(p, this.el("p")); row.append(c); x++; continue; }
        const td = m.td, top = m.y === y, span = td.colSpan, ts = td.dataset.i !== undefined ? this.src[+td.dataset.i] : null, c = this.el("tc"), p = ts && kid(ts, "tcPr") ? kid(ts, "tcPr").cloneNode(true) : this.el("tcPr"), put = (n, e) => this.put(p, C_ORDER, n, e);
        if (resized || !kid(p, "tcW") || span !== num(val(kid(p, "gridSpan")), 1)) put("tcW", this.el("tcW", { w: widths.slice(x, x + span).reduce((a, b) => a + b, 0), type: "dxa" }));
        put("gridSpan", span > 1 ? this.el("gridSpan", { val: span }) : null); put("vMerge", td.rowSpan > 1 ? top ? this.el("vMerge", { val: "restart" }) : this.el("vMerge") : null);
        const f = hex(td.style.backgroundColor), was = val(kid(p, "shd"), "fill"); if ((f || "") !== (/^[0-9a-f]{6}$/i.test(was || "") ? "#" + was.toLowerCase() : "")) put("shd", f ? this.el("shd", { val: "clear", color: "auto", fill: f.slice(1).toUpperCase() }) : null);
        c.append(p); if (top) c.append(...this.out(td)); if (!c.lastElementChild || c.lastElementChild.localName !== "p") c.append(this.el("p"));
        row.append(c); x += span;
      }
      if (row.getElementsByTagNameNS(W, "tc").length) out.append(row);
    });
    return out;
  }

  // ------------------------------------------------------------------------------------------ the package

  addRel(type, target, external) {
    for (const [id, r] of this.rel) if (r.target === target && r.type.endsWith("/" + type)) return id;
    let i = 1; while (this.rel.has("rIdQ" + i)) i++;
    const id = "rIdQ" + i; this.rel.set(id, { type: R + "/" + type, target, external });
    const p = this.relPath(this.main), d = this.files.has(p) ? parse(this.files.get(p)) : parse(`<Relationships xmlns="${PR}"/>`), e = d.createElementNS(PR, "Relationship");
    e.setAttribute("Id", id); e.setAttribute("Type", R + "/" + type); e.setAttribute("Target", target); if (external) e.setAttribute("TargetMode", "External"); d.documentElement.append(e); this.files.set(p, text(d));
    return id;
  }
  type(ext, type) { const d = parse(this.files.get("[Content_Types].xml")); if ([...d.documentElement.children].some(e => e.localName === "Default" && e.getAttribute("Extension").toLowerCase() === ext)) return; const e = d.createElementNS(CT, "Default"); e.setAttribute("Extension", ext); e.setAttribute("ContentType", type); d.documentElement.prepend(e); this.files.set("[Content_Types].xml", text(d)); }
  addPart(rel, target, type) {
    const id = this.addRel(rel, target), d = parse(this.files.get("[Content_Types].xml")), name = "/" + this.path(target);
    if (![...d.documentElement.children].some(e => e.getAttribute("PartName") === name)) { const e = d.createElementNS(CT, "Override"); e.setAttribute("PartName", name); e.setAttribute("ContentType", type); d.documentElement.append(e); this.files.set("[Content_Types].xml", text(d)); }
    return id;
  }
  setCore(meta) {
    const r = [...this.rels("").values()].find(x => x.type.endsWith("/core-properties")), p = r?.target.replace(/^\//, ""); if (!p || !this.files.has(p)) return;
    try {
      const d = parse(this.files.get(p)), find = n => [...d.documentElement.children].find(e => e.localName === n), m = find("modified"); if (m) m.textContent = new Date().toISOString().slice(0, 19) + "Z";
      const t = find("title"); if (meta?.title !== undefined && t) t.textContent = clean(meta.title); this.files.set(p, text(d));
    } catch { /* it isn't worth failing for */ }
  }

  // ---------------------------------------------------------------------------------------- page set-up

  setup() {
    const z = kid(this.sect, "pgSz"), m = kid(this.sect, "pgMar"), n = k => num(val(m, k), 1440);
    return { w: num(val(z, "w"), 11906), h: num(val(z, "h"), 16838), top: Math.abs(n("top")), right: n("right"), bottom: Math.abs(n("bottom")), left: n("left"), header: this.margin("header"), footer: this.margin("footer") };
  }
  margin(which) {
    const e = kids(this.sect, which + "Reference").find(x => val(x, "type") === "default"), r = e && this.rel.get(e.getAttributeNS(R, "id")), p = r && this.path(r.target); if (!p || !this.files.has(p)) return "";
    let d; try { d = parse(this.files.get(p)); } catch { return ""; }
    let s = "", ins = "", mode = 0;
    for (const x of d.getElementsByTagName("*")) switch (x.localName) {
      case "fldSimple": { const c = val(x, "instr") || ""; s += /NUMPAGES/.test(c) ? "{pages}" : /PAGE/.test(c) ? "{page}" : ""; if (/PAGE/.test(c)) for (const t of x.getElementsByTagNameNS(W, "t")) t.textContent = ""; break; }
      case "fldChar": { const t = val(x, "fldCharType"); if (t === "begin") { mode = 1; ins = ""; } else if (t === "separate") { mode = 2; } else { s += /NUMPAGES/.test(ins) ? "{pages}" : /PAGE/.test(ins) ? "{page}" : ""; mode = 0; } break; }
      case "instrText": ins += x.textContent; break;
      case "t": if (!(mode && /PAGE/.test(ins))) s += x.textContent; break;
      case "tab": if (x.parentNode.localName === "r") s += "\t"; break;
    }
    return s.trim();
  }
  setSetup(o) {
    if (!this.sect) this.sect = this.el("sectPr");
    const get = (n, before) => { let e = kid(this.sect, n); if (!e) { e = this.el(n); const b = before.map(x => kid(this.sect, x)).find(Boolean); this.sect.insertBefore(e, b || null); } return e; }, was = this.setup();
    const set = (e, k, v) => e.setAttributeNS(W, "w:" + k, String(Math.round(v)));
    const z = get("pgSz", ["pgMar", "cols", "titlePg", "docGrid"]); if (o.w) { set(z, "w", o.w); set(z, "h", o.h); if (o.w > o.h) z.setAttributeNS(W, "w:orient", "landscape"); else z.removeAttributeNS(W, "orient"); }
    const m = get("pgMar", ["cols", "titlePg", "docGrid"]); for (const k of ["top", "right", "bottom", "left"]) if (o[k] !== undefined) set(m, k, o[k]); for (const [k, v] of [["header", 708], ["footer", 708], ["gutter", 0]]) if (val(m, k) === null) set(m, k, v);
    for (const w of ["header", "footer"]) if (o[w] !== undefined && o[w] !== was[w]) this.setMargin(w, o[w]);
  }
  setMargin(which, s) {
    for (const e of kids(this.sect, which + "Reference")) if (val(e, "type") === "default") e.remove();
    if (!s) return;
    let i = 1; while (this.files.has(`${this.dir}${which}Q${i}.xml`)) i++;
    const name = `${which}Q${i}.xml`, st = which === "header" ? "Header" : "Footer", tag = which === "header" ? "hdr" : "ftr";
    const runs = clean(s).split(/(\{pages?\}|\t)/).filter(Boolean).map(x => x === "{page}" || x === "{pages}" ? `<w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText xml:space="preserve"> ${x === "{page}" ? "PAGE" : "NUMPAGES"} </w:instrText></w:r><w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t>1</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r>` : x === "\t" ? "<w:r><w:tab/></w:r>" : `<w:r><w:t xml:space="preserve">${esc(x)}</w:t></w:r>`).join("");
    this.files.set(this.dir + name, `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<w:${tag} xmlns:w="${W}"><w:p><w:pPr>${this.styles.has(st) ? `<w:pStyle w:val="${st}"/>` : ""}${/\t/.test(s) ? "" : '<w:jc w:val="center"/>'}</w:pPr>${runs}</w:p></w:${tag}>`);
    const id = this.addPart(which, name, `application/vnd.openxmlformats-officedocument.wordprocessingml.${which}+xml`), e = this.el(which + "Reference", { type: "default" }); e.setAttributeNS(R, "r:id", id); this.sect.prepend(e);
  }

  /** A table of contents from the headings. Word puts the page numbers in when it opens the file. */
  contents(heads) {
    const f = t => `<w:r><w:fldChar w:fldCharType="${t}"${t === "begin" ? ' w:dirty="true"' : ""}/></w:r>`, st = n => this.styles.has("TOC" + n) ? `<w:pStyle w:val="TOC${n}"/>` : `<w:ind w:left="${(n - 1) * 280}"/>`;
    const line = (h, i) => `<w:p><w:pPr>${st(Math.min(3, h.level))}</w:pPr>${i === 0 ? f("begin") + '<w:r><w:instrText xml:space="preserve"> TOC \\o "1-3" \\h \\z \\u </w:instrText></w:r>' + f("separate") : ""}<w:r><w:t xml:space="preserve">${esc(clean(h.text))}</w:t></w:r>${i === heads.length - 1 ? f("end") : ""}</w:p>`;
    const n = this.doc.importNode(parse(`<w:sdt xmlns:w="${W}"><w:sdtPr><w:docPartObj><w:docPartGallery w:val="Table of Contents"/><w:docPartUnique/></w:docPartObj></w:sdtPr><w:sdtContent>${heads.map(line).join("")}</w:sdtContent></w:sdt>`).documentElement, true);
    const hold = this.doc.createElementNS(W, "w:body"), to = document.createElement("div"); hold.append(n); this.blocks(hold, to); return to.firstChild;
  }

  /** Every tracked change is taken in, or taken back. */
  /** Whether the document asks for changes to be tracked. */
  get tracking() { const e = kid(this.parts.settings?.doc.documentElement, "trackRevisions"); return !!e && on(e); }
  set tracking(yes) {
    if (yes === this.tracking) return;
    if (!this.parts.settings) { this.parts.settings = { path: this.dir + "settings.xml", doc: parse(`<w:settings xmlns:w="${W}"/>`) }; this.addPart("settings", "settings.xml", "application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml"); }
    const p = this.parts.settings, r = p.doc.documentElement; kid(r, "trackRevisions")?.remove(); p.changed = true; if (!yes) return;
    const before = /^(writeProtection|view|zoom|removePersonalInformation|removeDateAndTime|doNotDisplayPageBoundaries|displayBackgroundShape|printPostScriptOverText|printFractionalCharacterWidth|printFormsData|embedTrueTypeFonts|embedSystemFonts|saveSubsetFonts|saveFormsData|mirrorMargins|alignBordersAndEdges|bordersDoNotSurroundHeader|bordersDoNotSurroundFooter|gutterAtTop|hideSpellingErrors|hideGrammaticalErrors|activeWritingStyle|proofState|formsDesign|attachedTemplate|linkStyles|stylePaneFormatFilter|stylePaneSortMethod|documentType|mailMerge|revisionView)$/;
    r.insertBefore(p.doc.createElementNS(W, "w:trackRevisions"), [...r.children].find(c => !before.test(c.localName)) || null);
  }
  /** The tracked changes, in order, each as its pieces: one change can be cut up by formatting. */
  static changes(page) {
    const out = [];
    for (const e of page.querySelectorAll("ins,del")) {
      const last = out.at(-1), b = last?.at(-1);
      if (b && b.nextSibling === e && b.nodeName === e.nodeName && b.dataset.by === e.dataset.by && b.dataset.at === e.dataset.at) last.push(e); else out.push([e]);
    }
    return out;
  }
  /** One change taken in, or taken back. */
  static settleOne(pieces, take) {
    for (const e of [...pieces].reverse()) {
      const goes = (e.nodeName === "INS") !== take, p = e.parentNode; if (!goes) { e.replaceWith(...e.childNodes); continue; } const end = e.classList.contains("end") && !e.nextSibling; e.remove(); if (!end) continue;
      const next = p.nextElementSibling; if (!next || !/^(P|H[1-6])$/.test(next.nodeName)) continue; // the next paragraph joins on
      if (!p.textContent && !p.querySelector("img,.fn")) { p.remove(); continue; } if (p.lastChild.nodeName === "BR") p.lastChild.remove(); if (next.textContent || next.querySelector("img,.fn,.end")) p.append(...next.childNodes); next.remove();
    }
  }
  static settle(page, take) { Docx.settleOne([...page.querySelectorAll("ins,del")], take); page.normalize(); }
  close() { for (const m of this.media.values()) URL.revokeObjectURL(m.url); }
}

/** Where each cell of a table is, with merged ones in every place they cover. */
export function grid(t) {
  const g = [...t.rows].map(() => []);
  [...t.rows].forEach((r, y) => { let x = 0; for (const td of r.cells) { while (g[y][x]) x++; for (let j = 0; j < td.rowSpan && y + j < g.length; j++) for (let i = 0; i < td.colSpan; i++) g[y + j][x + i] = { td, x, y }; x += td.colSpan; } });
  return g;
}

/** A drawn picture's file. iPhones sometimes hand back nothing the first time, so this asks again, then asks another way. */
export async function drawn(c, type = "image/png") {
  for (let i = 0; i < 3; i++) { const b = await new Promise(ok => c.toBlob(ok, type, 0.9)); if (b?.size) return new Uint8Array(await b.arrayBuffer()); await new Promise(ok => setTimeout(ok, 150)); }
  const s = c.toDataURL(type, 0.9), at = s.indexOf(";base64,"); if (at < 0) throw new Error("That picture couldn't be used. It may be too big for this phone.");
  return Uint8Array.from(atob(s.slice(at + 8)), x => x.charCodeAt(0));
}
export function sniff(b) {
  const s = String.fromCharCode(...b.subarray(0, 12));
  if (s.startsWith("\x89PNG")) return "image/png"; if (b[0] === 0xff && b[1] === 0xd8) return "image/jpeg"; if (s.startsWith("GIF8")) return "image/gif"; if (s.startsWith("RIFF") && s.slice(8) === "WEBP") return "image/webp"; if (s.startsWith("BM")) return "image/bmp";
  const t = dec.decode(b.subarray(0, 300)); return /<svg[\s>]/.test(t) ? "image/svg+xml" : null;
}
