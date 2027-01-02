// Gets what can be had out of a damaged Word or OpenDocument file. io.github.edxx11.quill.io.Repair does the same on computers.
import { inflate } from "./zip.js";

const odf = "urn:oasis:names:tc:opendocument:xmlns:", ooxml = "http://schemas.openxmlformats.org/";
const SPACES = { ...Object.fromEntries(["office", "text", "style", "table", "meta"].map(p => [p, `${odf}${p}:1.0`])), draw: odf + "drawing:1.0", fo: odf + "xsl-fo-compatible:1.0", svg: odf + "svg-compatible:1.0", xlink: "http://www.w3.org/1999/xlink", dc: "http://purl.org/dc/elements/1.1/",
  w: ooxml + "wordprocessingml/2006/main", r: ooxml + "officeDocument/2006/relationships", wp: ooxml + "drawingml/2006/wordprocessingDrawing", a: ooxml + "drawingml/2006/main", pic: ooxml + "drawingml/2006/picture", m: ooxml + "officeDocument/2006/math", cp: ooxml + "package/2006/metadata/core-properties" };
/** Things that can't be straight inside another of their kind, and what makes it all right again. */
const ALONE = { "w:p": ["w:tc", "w:txbxContent", "w:body"], "w:r": ["w:p", "w:tc", "w:txbxContent"], "w:t": ["w:r"], "w:tc": ["w:tbl"], "w:tr": ["w:tbl"], "text:p": ["table:table-cell", "draw:text-box", "text:note-body", "office:annotation"], "text:h": ["table:table-cell", "draw:text-box"] };
const WORDS = new Set(["w:t", "w:delText", "w:instrText", "w:delInstrText", "m:t", "a:t", "dc:title", "dc:creator", "cp:keywords", "wp:align", "wp:posOffset"]), OUTER = new Set(["w:document", "w:body", "office:document-content", "office:body", "office:text"]);
const DEEPEST = 300, space = c => /[\t-\r \x1c-\x1f\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]/.test(c);

/** Every file in a zip that can be got out, even in part: the list at its end isn't needed. */
export function salvage(d) {
  const out = new Map(), two = i => d[i] | d[i + 1] << 8, sign = (i, a, b) => d[i] === 0x50 && d[i + 1] === 0x4b && d[i + 2] === a && d[i + 3] === b;
  for (let i = 0; i + 30 < d.length; i++) {
    if (!sign(i, 3, 4)) continue;
    const how = two(i + 8), packed = two(i + 18) | two(i + 20) << 16, nl = two(i + 26), start = i + 30 + nl + two(i + 28); let file, end = i + 4;
    if (!nl || nl > 1000 || start >= d.length) continue;
    const name = new TextDecoder().decode(d.subarray(i + 30, i + 30 + nl));
    if (how === 0) { end = packed > 0 && packed <= d.length - start ? start + packed : start; if (end === start) while (end < d.length && !sign(end, 3, 4) && !sign(end, 1, 2)) end++; file = d.subarray(start, end); }
    else if (how === 8) { const r = {}; file = inflate(d.subarray(start), 0, r); if (r.used) end = start + r.used; }
    if (file?.length && !(out.get(name)?.length >= file.length)) out.set(name, file);
    // on past it only if something starts there: junk can unpack too, and run on over the files after it
    if (d[end] === 0x50 && d[end + 1] === 0x4b) i = Math.max(i, end - 1);
  }
  return out;
}

/** Where the name that starts at i ends. */
function name(s, i) {
  const from = i; let colon = false;
  for (; i < s.length; i++) { const c = s[i], first = i === from || s[i - 1] === ":"; if (c === ":" && !first && !colon) colon = true; else if (!/[A-Za-z_]/.test(c) && (first || !/[0-9.-]/.test(c))) break; }
  return i > from && s[i - 1] === ":" ? from : i;
}
const storable = s => s.replace(/[\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]|[\ud800-\udbff](?![\udc00-\udfff])|(?<![\ud800-\udbff])[\udc00-\udfff]/g, "");
/** Text or an attribute's value, with what's wrong in it put right. */
const words = s => storable(s.replace(/&([^;&]{0,10};)?|[<>"]/g, (x, e) => {
  if (x[0] !== "&") return { "<": "&lt;", ">": "&gt;", '"': "&quot;" }[x]; if (!e) return "&amp;"; e = e.slice(0, -1); if (/^(amp|lt|gt|quot|apos)$/.test(e)) return x;
  const n = /^#x([0-9a-f]+)$/i.exec(e), m = /^#([0-9]+)$/.exec(e); if (!n && !m) return /^#x?[0-9a-fA-F]+$/.test(e) ? "" : "&amp;" + e.replace(/[<>"]/g, c => ({ "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]) + ";";
  const c = n ? parseInt(n[1], 16) : +m[1]; return c > 0x10ffff || c >= 0xd800 && c < 0xe000 || !storable(String.fromCodePoint(c)) ? "" : `&#${c};`;
}));
function attributes(s, i) {
  const out = new Map();
  while (i < s.length) {
    const to = name(s, i); if (to === i || i > 0 && !space(s[i - 1])) { i++; continue; }
    const n = s.slice(i, to); i = to; while (i < s.length && (space(s[i]) || s[i] === "=")) i++;
    if (i >= s.length || s[i] !== '"' && s[i] !== "'") continue;
    const end = s.indexOf(s[i], i + 1); if (end < 0) break; if (!out.has(n)) out.set(n, s.slice(i + 1, end)); i = end + 1;
  }
  return out;
}
/** The outer tags missing around an element at the top of a document's main part. */
function above(n, open) {
  const o = /^(office|text|table|draw):/.test(n); if (!o && !n.startsWith("w:")) return [];
  const path = o ? ["office:document-content", "office:body", "office:text"] : ["w:document", "w:body"]; if (open.length >= path.length || open.some((x, i) => x !== path[i])) return [];
  let to = path.indexOf(n); if (to < 0) to = o ? n.startsWith("office:") || n.startsWith("text:list-style") ? 1 : 3 : n === "w:background" ? 1 : 2;
  return to <= open.length ? [] : path.slice(open.length, to);
}

/** The same XML with every tag closed and nothing in it that XML doesn't allow. */
export function mend(bytes, main) {
  const s = new TextDecoder(bytes[0] === 0xff && bytes[1] === 0xfe ? "utf-16le" : bytes[0] === 0xfe && bytes[1] === 0xff ? "utf-16be" : "utf-8").decode(bytes);
  const open = [], known = []; let b = "", i = 0, done = false; const last = Math.max(...["<w:p>", "<w:p ", "<text:p", "<text:h"].map(x => s.lastIndexOf(x)));
  const close = down => { while (open.length > down) { b += `</${open.pop()}>`; known.pop(); } }, top = () => new Set(known.length ? known[known.length - 1] : ["xml", "xmlns"]);
  while (i < s.length && !done) {
    if (s[i] !== "<") { let to = s.indexOf("<", i); if (to < 0) to = s.length; if (open.length) b += words(s.slice(i, to)); i = to; continue; }
    if (s.startsWith("<![CDATA[", i)) { const to = s.indexOf("]]>", i); if (open.length) b += storable(s.slice(i + 9, to < 0 ? s.length : to)).replace(/[&<>]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;" })[c]); i = to < 0 ? s.length : to + 3; continue; }
    if (s.startsWith("<!--", i) && s.indexOf("-->", i) > 0) { i = s.indexOf("-->", i) + 3; continue; }
    // a tag ends at its >, unless another starts first
    let to = i + 1, quote = "";
    for (; to < s.length; to++) { const q = s[to]; if (q === "<" || !quote && q === ">") break; if (quote ? q === quote : q === '"' || q === "'") quote = quote ? "" : q; }
    if ((to >= s.length || s[to] === "<") && quote) { const gt = s.indexOf(">", i); if (gt > 0 && gt < to) to = gt; }
    const whole = s[to] === ">", tag = s.slice(i + 1, to); i = whole ? to + 1 : to;
    if (!whole || tag[0] === "?" || tag[0] === "!") continue;
    if (tag[0] === "/") { const n = tag.slice(1).trim(), at = open.lastIndexOf(n); if (at < 0 || OUTER.has(n) && i <= last) continue; close(at); done = !open.length; continue; }
    const empty = tag.endsWith("/"), p = name(tag, 0), n = tag.slice(0, p); if (!p) continue;
    if (WORDS.has(open[open.length - 1])) close(open.length - 1);
    if (main) for (const o of above(n, open)) { const h = top(), k = o.slice(0, o.indexOf(":")); b += `<${o}` + (h.has(k) ? ">" : ` xmlns:${k}="${SPACES[k]}">`); h.add(k); open.push(o); known.push(h); }
    const ends = Object.hasOwn(ALONE, n) && ALONE[n]; if (ends) { const at = open.lastIndexOf(n); if (at >= 0 && !open.slice(at + 1).some(x => ends.includes(x))) close(at); }
    if (open.length >= DEEPEST) continue;
    const attrs = attributes(tag, p), here = top();
    for (const [k, v] of [...attrs]) if (k.startsWith("xmlns:")) { const q = k.slice(6), x = Object.hasOwn(SPACES, q) ? SPACES[q] : v; if (x.trim()) { attrs.set(k, x); here.add(q); } else attrs.delete(k); }
    for (const k of [...attrs.keys(), n]) { const c = k.indexOf(":"), q = k.slice(0, c); if (c > 0 && !here.has(q)) { here.add(q); attrs.set("xmlns:" + q, Object.hasOwn(SPACES, q) ? SPACES[q] : "urn:lost:" + q); } }
    b += "<" + n; for (const [k, v] of attrs) b += ` ${k}="${words(v)}"`;
    if (empty) { b += "/>"; if (!open.length) break; } else { b += ">"; open.push(n); known.push(here); }
  }
  if (!done) close(0);
  return b.includes("<") ? '<?xml version="1.0" encoding="UTF-8"?>\n' + b : "";
}

/** A damaged file's parts, mended, over the parts of a blank document for what's lost altogether. Null if its text is gone. */
export function repair(bytes, blank) {
  const got = salvage(bytes), isIn = (b, s) => new TextDecoder().decode(b).includes(s);
  // the text, by what's in it, if its name was what got damaged
  if (!got.has("word/document.xml") && !got.has("content.xml")) for (const [, v] of [...got]) { if (isIn(v, "<w:body")) got.set("word/document.xml", v); else if (isIn(v, "<office:text")) got.set("content.xml", v); }
  const word = got.has("word/document.xml"), main = word ? "word/document.xml" : "content.xml", enc = new TextEncoder(); if (!got.has(main)) return null;
  const list = got.get("META-INF/manifest.xml"); if (list && isIn(list, "encryption-data")) return null;
  for (const [k, v] of got) if (/\.(xml|rels)$/.test(k)) { const s = mend(v, k === main); if (s) got.set(k, enc.encode(s)); else got.delete(k); }
  if (!got.has(main)) return null;
  if (word) for (const [k, v] of blank) if (!got.has(k)) got.set(k, k !== "[Content_Types].xml" ? v : enc.encode(new TextDecoder().decode(v).replace(/<Default /, '<Default Extension="png" ContentType="image/png"/><Default Extension="jpg" ContentType="image/jpeg"/><Default Extension="jpeg" ContentType="image/jpeg"/><Default Extension="gif" ContentType="image/gif"/>$&')));
  return { files: got, word, main };
}

/** Just the words, a paragraph on each line. */
export function justWords(s, word) {
  const out = [], un = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'" }; let b = "", on = false; const end = () => { const t = b.replace(/&(?:#(\d+)|(\w+));/g, (x, n, e) => n ? String.fromCodePoint(+n) : un[e] ?? x).replace(/\s+/g, " ").trim(); if (t) out.push(t); b = ""; };
  for (const [, tag, t] of s.matchAll(/<([^>]*)>([^<]*)/g)) { const n = (/^\/?[\w:.-]+/.exec(tag) || [""])[0]; if (word ? /^\/?w:p$/.test(n) : /^\/?text:[ph]$/.test(n)) { end(); on = !word && n[0] !== "/"; } else if (word) on = n === "w:t"; else if (n === "text:s" || n === "text:tab") b += " "; if (on) b += t; }
  end(); return out.join("\n");
}
