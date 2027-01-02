// The other kinds of file: OpenDocument, web pages, Markdown, plain text, RTF and EDX Quill's own JSON.
// Everything passes through the same page elements that docx.js makes.
import * as Tex from "./tex.js";
import { unzip, zip } from "./zip.js";
import { attr, Docx, parse, clean, hex, grid, sniff, family } from "./docx.js";

const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const dec = new TextDecoder(), el = (t, ...k) => { const e = document.createElement(t); e.append(...k); return e; };
export const plainType = n => /\.(txt|log|csv|ini|conf|yml|yaml|xml)$/i.test(n);
const r2 = n => Math.round(n * 100) / 100;

/** Makes a paragraph the way the page wants it. */
export function para(d, kind = "p", o = {}) {
  const s = d.styleFor(kind), p = document.createElement(/^h[1-6]$/.test(kind) ? kind : "p");
  p.dataset.s = s; p.className = "s-" + d.cls(s) + (/^(title|subtitle|quote|code)$/.test(kind) ? " k-" + kind : "");
  if (o.list) { p.dataset.l = o.list; p.dataset.v = Math.min(8, o.level || 0); p.dataset.num = o.num; if (o.checked) p.dataset.c = "1"; }
  if (o.align) p.style.textAlign = o.align;
  return p;
}
const fill = p => { if (!p.firstChild || p.lastChild.nodeName === "BR") p.append(el("br")); return p; };

// --------------------------------------------------------------------------------------- web pages, and pasting

const SKIP = /^(SCRIPT|STYLE|HEAD|META|LINK|TITLE|TEMPLATE|NOSCRIPT|IFRAME|OBJECT|EMBED|SVG|BUTTON|SELECT|TEXTAREA|INPUT|XML|O:P)$/i;
const BLOCK = /^(P|DIV|H[1-6]|UL|OL|LI|TABLE|BLOCKQUOTE|PRE|SECTION|ARTICLE|MAIN|HEADER|FOOTER|NAV|ASIDE|FIGURE|FIGCAPTION|DL|DT|DD|ADDRESS|FORM|FIELDSET|DETAILS|SUMMARY|HR|BODY|CENTER)$/;

/** Turns any HTML into paragraphs, keeping only what a document can hold. Nothing in it is run or fetched. */
export function fromHtml(d, html, pictures = new Map()) {
  const doc = new DOMParser().parseFromString(html, "text/html"), out = document.createDocumentFragment(); let cur = null, list = [];
  const start = (kind, o) => { end(); cur = para(d, kind, o); return cur; }, end = () => { if (cur) { trim(cur); if (cur.textContent.trim() || cur.querySelector("img,.fn") || cur.dataset.l) out.append(fill(cur)); } cur = null; };
  const trim = p => { const w = document.createTreeWalker(p, 4), l = []; while (w.nextNode()) l.push(w.currentNode); if (p.classList.contains("k-code")) return; if (l[0]) l[0].data = l[0].data.replace(/^ +/, ""); if (l.length) l.at(-1).data = l.at(-1).data.replace(/ +$/, ""); };
  const inline = (n, to, pre) => {
    if (n.nodeType === 3) { const s = pre ? n.data : n.data.replace(/[ \t\r\n\f]+/g, " "); if (s) { to.append(clean(s)); } return; }
    if (n.nodeType !== 1 || SKIP.test(n.nodeName)) return;
    const t = n.nodeName, s = n.style; let at = to; const into = e => { at.append(e); at = e; };
    if (s.display === "none") return;
    if (t === "BR") { to.append(el("br")); return; }
    if (n.localName === "math") { try { const x = Tex.ofMath(n); if (x) to.append(d.newEquation(x, n.getAttribute("display") === "block")); } catch { to.append(n.textContent); } return; }
    if (t === "IMG") { const m = /^data:(image\/(?:png|jpeg|gif));base64,([A-Za-z0-9+/=\s]+)$/.exec(n.src), p = pictures.get(n.getAttribute("src")); const b = p || (m && Uint8Array.from(atob(m[2].replace(/\s/g, "")), c => c.charCodeAt(0))); if (b && sniff(b) && sniff(b) !== "image/svg+xml") to.append(picture(d, b, n.getAttribute("width"), n.getAttribute("height"), n.alt)); else if (n.alt) to.append(n.alt); return; }
    if (t === "A" && /^(https?:|mailto:|tel:)/i.test(n.getAttribute("href") || "")) { const a = el("a"); a.setAttribute("href", n.getAttribute("href")); into(a); }
    if (/^(B|STRONG)$/.test(t) && s.fontWeight !== "normal" || +s.fontWeight >= 600 || s.fontWeight === "bold") into(el("b"));
    if (/^(I|EM|CITE|VAR|DFN)$/.test(t) || s.fontStyle === "italic") into(el("i")); if (/^(U|INS)$/.test(t) || /underline/.test(s.textDecoration) && t !== "A") into(el("u"));
    if (/^(S|STRIKE|DEL)$/.test(t) || /line-through/.test(s.textDecoration)) into(el("s")); if (t === "SUP" || s.verticalAlign === "super") into(el("sup")); if (t === "SUB" || s.verticalAlign === "sub") into(el("sub"));
    const c = hex(s.color), g = hex(s.backgroundColor) || (t === "MARK" ? "#ffff00" : null), code = /^(CODE|KBD|SAMP|TT)$/.test(t) && !pre;
    if (c && c !== "#000000" || g && g !== "#ffffff" || code || /pt$/.test(s.fontSize)) { const x = el("span"); if (c && c !== "#000000") x.style.color = c; if (g && g !== "#ffffff") x.style.backgroundColor = g; if (code) { x.dataset.f = "Consolas"; x.style.fontFamily = family("Consolas"); } if (/pt$/.test(s.fontSize)) x.style.fontSize = s.fontSize; into(x); }
    for (const k of n.childNodes) if (k.nodeType === 1 && BLOCK.test(k.nodeName)) block(k); else inline(k, at.isConnected || at !== to || cur === to ? at : (cur ||= start("p")), pre);
  };
  const block = (n, ctx = {}) => {
    if (n.nodeType === 3) { if (n.data.trim() || cur) inline(n, cur || start(ctx.kind || "p", ctx)); return; }
    if (n.nodeType !== 1 || SKIP.test(n.nodeName) || n.style?.display === "none") return;
    const t = n.nodeName;
    if (!BLOCK.test(t)) { if ([...n.children].some(c => BLOCK.test(c.nodeName) || c.querySelector?.("p,div,li,table,h1,h2,h3"))) for (const k of n.childNodes) block(k, ctx); else inline(n, cur || start(ctx.kind || "p", ctx)); return; }
    if (t === "UL" || t === "OL") { end(); const l = t === "OL" ? "n" : "b", up = list.at(-1), num = up && up.l === l ? up.num : d.listFor(l); list.push({ l, num }); for (const k of n.children) if (k.nodeName === "LI") item(k); else block(k); end(); list.pop(); return; }
    if (t === "LI") { item(n); return; }
    if (t === "TABLE") { end(); out.append(tableOf(d, n, pictures)); return; }
    if (t === "HR") { end(); return; }
    if (t === "PRE") { end(); for (const line of n.textContent.replace(/\n$/, "").split("\n")) { const p = para(d, "code"); p.append(clean(line)); out.append(fill(p)); } return; }
    const h = /^H([1-6])$/.exec(t), wh = /mso-outline|MsoTitle/i.test(n.className || "") ? "title" : null, align = ["center", "right", "justify"].includes(n.style.textAlign) ? n.style.textAlign : ctx.align, kind = h ? "h" + h[1] : wh || (t === "BLOCKQUOTE" ? "quote" : ctx.kind || "p");
    end(); for (const k of n.childNodes) if (k.nodeType === 1 && BLOCK.test(k.nodeName)) block(k, { ...ctx, kind, align }); else { if (!cur && (k.nodeType !== 3 || k.data.trim())) start(kind, { ...ctx, align }); if (cur) inline(k, cur); } end();
  };
  const item = n => {
    const box = n.querySelector(":scope > input[type=checkbox], :scope > p > input[type=checkbox], :scope > label > input[type=checkbox]"), l = list.at(-1) || { l: "b", num: d.listFor("b") };
    const o = box ? { list: "c", checked: box.hasAttribute("checked"), num: d.listFor("c", box.hasAttribute("checked")), level: list.length - 1 } : { list: l.l, num: l.num, level: Math.max(0, list.length - 1) };
    start("p", o); let first = true;
    for (const k of n.childNodes) if (k.nodeType === 1 && /^(P|DIV|H[1-6])$/.test(k.nodeName)) { if (first && !cur.textContent.trim()) for (const x of k.childNodes) inline(x, cur); else { start("p"); for (const x of k.childNodes) inline(x, cur); } first = false; } else if (k.nodeType === 1 && BLOCK.test(k.nodeName)) block(k); else if (cur) inline(k, cur); else if (k.textContent.trim()) inline(k, start("p"));
    end();
  };
  for (const k of doc.body.childNodes) block(k);
  end(); return out;
}
function tableOf(d, n, pictures) {
  const t = el("table"), b = el("tbody"); t.append(b);
  for (const r of n.rows) {
    const tr = el("tr"); if (r.parentNode.nodeName === "THEAD" || r.cells.length && [...r.cells].every(c => c.nodeName === "TH")) tr.className = "head";
    for (const c of r.cells) { const td = el("td"); if (c.colSpan > 1) td.colSpan = Math.min(60, c.colSpan); if (c.rowSpan > 1) td.rowSpan = Math.min(n.rows.length, c.rowSpan); const g = hex(c.style.backgroundColor); if (g) td.style.backgroundColor = g; td.append(fromHtml(d, c.innerHTML, pictures)); for (const x of td.querySelectorAll("table")) x.replaceWith(...[...x.querySelectorAll("p")]); if (!td.children.length) td.append(d.newPara()); tr.append(td); }
    if (tr.children.length) b.append(tr);
  }
  return b.children.length ? t : document.createDocumentFragment();
}
export function picture(d, bytes, w, h, alt = "") {
  const type = sniff(bytes), key = "new" + (d.newPics = (d.newPics || 0) + 1), i = el("img"); i.src = d.show(key, bytes, type); i.dataset.m = key; i.alt = alt || ""; i.contentEditable = "false";
  w = parseInt(w); h = parseInt(h); if (w > 0) i.width = Math.min(620, w); if (h > 0 && w > 0) i.height = Math.round(h * i.width / w);
  return i;
}

// ------------------------------------------------------------------------------------------ text, Markdown, RTF

export function fromText(d, s) { const f = document.createDocumentFragment(); for (const l of s.replace(/^\ufeff/, "").replace(/\r\n?/g, "\n").replace(/\n$/, "").split("\n")) { const p = para(d); p.append(clean(l)); f.append(fill(p)); } return f; }

export function markdownHtml(s) {
  const lines = s.replace(/\r\n?/g, "\n").split("\n"), out = [];
  const inl = t => {
    const code = []; t = t.replace(/`([^`]+)`/g, (_, c) => { code.push(c); return `\u0000${code.length - 1}\u0000`; });
    t = esc(t).replace(/!\[([^\]]*)\]\(([^)\s]+)[^)]*\)/g, "$1").replace(/\[([^\]]+)\]\(([^)\s]+)[^)]*\)/g, '<a href="$2">$1</a>').replace(/(\*\*|__)(?=\S)([\s\S]*?\S)\1/g, "<b>$2</b>").replace(/(^|[^\w*])[*_](?=\S)([^*_]*?\S)[*_](?!\w)/g, "$1<i>$2</i>").replace(/~~(.+?)~~/g, "<s>$1</s>").replace(/\\([\\`*_{}[\]()#+.!-])/g, "$1");
    return t.replace(/\u0000(\d+)\u0000/g, (_, i) => `<code>${esc(code[i])}</code>`);
  };
  const list = (i, ind) => {
    const m0 = /^(\s*)([-*+]|\d+[.)])\s+/.exec(lines[i]), ord = /\d/.test(m0[2]); let h = ord ? "<ol>" : "<ul>";
    while (i < lines.length) {
      const m = /^(\s*)([-*+]|\d+[.)])\s+(.*)$/.exec(lines[i]); if (!m || m[1].length < ind) break;
      if (m[1].length > ind + 1) { const [x, j] = list(i, m[1].length); h = h.replace(/<\/li>$/, "") + x + "</li>"; i = j; continue; }
      if (/\d/.test(m[2]) !== ord) break;
      const c = /^\[([ xX])\]\s+/.exec(m[3]); h += "<li>" + (c ? `<input type="checkbox"${c[1] !== " " ? " checked" : ""}>` : "") + inl(c ? m[3].slice(c[0].length) : m[3]) + "</li>"; i++;
    }
    return [h + (ord ? "</ol>" : "</ul>"), i];
  };
  for (let i = 0; i < lines.length;) {
    const l = lines[i]; let m;
    if (!l.trim()) { i++; continue; }
    if ((m = /^\s*(```|~~~)/.exec(l))) { const c = []; i++; while (i < lines.length && !lines[i].trim().startsWith(m[1])) c.push(lines[i++]); i++; out.push("<pre>" + esc(c.join("\n")) + "</pre>"); continue; }
    if ((m = /^(#{1,6})\s+(.*?)\s*#*$/.exec(l))) { out.push(`<h${m[1].length}>${inl(m[2])}</h${m[1].length}>`); i++; continue; }
    if (/^\s*([-*_])(\s*\1){2,}\s*$/.test(l)) { i++; continue; }
    if (/^\s*([-*+]|\d+[.)])\s+/.test(l)) { const [h, j] = list(i, /^\s*/.exec(l)[0].length); out.push(h); i = Math.max(j, i + 1); continue; }
    if (/^\s*>/.test(l)) { const c = []; while (i < lines.length && /^\s*>/.test(lines[i])) c.push(lines[i++].replace(/^\s*>\s?/, "")); out.push("<blockquote>" + markdownHtml(c.join("\n")) + "</blockquote>"); continue; }
    if (/\|/.test(l) && /^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$/.test(lines[i + 1] || "")) { const row = (r, t) => "<tr>" + r.trim().replace(/^\||\|$/g, "").split(/(?<!\\)\|/).map(c => `<${t}>${inl(c.trim())}</${t}>`).join("") + "</tr>"; let h = "<table>" + row(l, "th"); i += 2; while (i < lines.length && /\|/.test(lines[i]) && lines[i].trim()) h += row(lines[i++], "td"); out.push(h + "</table>"); continue; }
    const c = [l]; i++; while (i < lines.length && lines[i].trim() && !/^\s*(#{1,6}\s|>|```|~~~|[-*+]\s|\d+[.)]\s)/.test(lines[i])) c.push(lines[i++]);
    out.push("<p>" + c.map((x, k) => inl(x.trim()) + (k < c.length - 1 ? / {2,}$|\\$/.test(x) ? "<br>" : " " : "")).join("") + "</p>");
  }
  return out.join("\n");
}

/** The words of an RTF file with their bold, italic, underline, size and colour. */
export function rtfHtml(s) {
  if (!s.startsWith("{\\rtf")) throw new Error("That isn't an RTF file.");
  let i = 0, out = "", par = "", st = { b: 0, i: 0, ul: 0, strike: 0, skip: 0, uc: 1, al: "", fs: 24, cf: 0 }; const stack = [], colors = []; const cp = new TextDecoder("windows-1252"), dead = /^(fonttbl|stylesheet|info|pict|object|header|footer|headerl|headerr|footerl|footerr|generator|themedata|colorschememapping|datastore|latentstyles|listtable|listoverridetable|rsidtbl|xmlnstbl|fldinst|bkmkstart|bkmkend|listtext|pntext|mmathPr|nonshppict)$/;
  const put = t => { if (st.skip || !t) return; let h = esc(t); if (st.cf && colors[st.cf]) h = `<span style="color:${colors[st.cf]}">${h}</span>`; if (st.fs !== 24 && st.fs !== 22) h = `<span style="font-size:${st.fs / 2}pt">${h}</span>`; if (st.b) h = `<b>${h}</b>`; if (st.i) h = `<i>${h}</i>`; if (st.ul) h = `<u>${h}</u>`; if (st.strike) h = `<s>${h}</s>`; par += h; };
  const done = () => { out += `<p${st.al ? ` style="text-align:${st.al}"` : ""}>${par || "&nbsp;"}</p>`; par = ""; };
  let buf = ""; const flush = () => { put(buf); buf = ""; };
  while (i < s.length) {
    const c = s[i];
    if (c === "{") { flush(); stack.push({ ...st }); i++; } else if (c === "}") { flush(); const al = st.al; st = stack.pop() || st; if (!st.skip) st.al = al; i++; } else if (c === "\r" || c === "\n") i++;
    else if (c === "\\") {
      const m = /^\\([a-zA-Z]+)(-?\d+)? ?|^\\'([0-9a-fA-F]{2})|^\\([^a-zA-Z])/.exec(s.slice(i, i + 60)); if (!m) { i++; continue; } i += m[0].length;
      if (m[3]) { if (!st.skip) buf += cp.decode(new Uint8Array([parseInt(m[3], 16)])); continue; }
      if (m[4]) { if (m[4] === "*") { flush(); st.skip = 1; } else if (m[4] === "~") buf += "\u00a0"; else if (m[4] === "_") buf += "\u2011"; else if ("\\{}".includes(m[4])) buf += m[4]; continue; }
      const w = m[1], n = m[2] === undefined ? null : +m[2];
      if (w === "u") { if (!st.skip) buf += String.fromCharCode(n < 0 ? n + 65536 : n); for (let k = 0; k < st.uc && i < s.length; k++) { if (s[i] === "\\" && s[i + 1] === "'") i += 4; else if (s[i] === "\\" || s[i] === "{" || s[i] === "}") break; else i++; } continue; }
      flush();
      if (w === "colortbl") { const e = s.indexOf("}", i), t = s.slice(i, e).split(";"); t.forEach((x, k) => { const v = k => +(new RegExp("\\\\" + k + "(\\d+)").exec(x)?.[1] || 0); if (/red/.test(x)) colors[k] = "#" + ["red", "green", "blue"].map(q => v(q).toString(16).padStart(2, "0")).join(""); }); i = e; }
      else if (dead.test(w)) st.skip = 1; else if (w === "par" || w === "sect" || w === "row") { if (!st.skip) done(); } else if (w === "line") { if (!st.skip) par += "<br>"; } else if (w === "tab" || w === "cell") put("\t");
      else if (w === "pard") st.al = ""; else if (w === "plain") Object.assign(st, { b: 0, i: 0, ul: 0, strike: 0, fs: 24, cf: 0 }); else if (w === "b" || w === "i" || w === "strike") st[w] = n !== 0; else if (w === "ul") st.ul = n !== 0; else if (w === "ulnone") st.ul = 0; else if (w === "fs") st.fs = n || 24; else if (w === "cf") st.cf = n; else if (w === "uc") st.uc = n ?? 1; else if (w === "qc") st.al = "center"; else if (w === "qr") st.al = "right"; else if (w === "qj") st.al = "justify"; else if (w === "ql") st.al = "";
      else if (w === "bin") i += n || 0; else { const q = { emdash: "—", endash: "–", lquote: "‘", rquote: "’", ldblquote: "“", rdblquote: "”", bullet: "•" }[w]; if (q) put(q); }
    } else { if (!st.skip) buf += c; i++; }
  }
  flush(); if (par) done(); return out;
}

// -------------------------------------------------------------------------------------------------- OpenDocument

const O = "urn:oasis:names:tc:opendocument:xmlns:", NS = { office: O + "office:1.0", text: O + "text:1.0", table: O + "table:1.0", style: O + "style:1.0", fo: O + "xsl-fo-compatible:1.0", draw: O + "drawing:1.0", svg: O + "svg-compatible:1.0", xlink: "http://www.w3.org/1999/xlink", dc: "http://purl.org/dc/elements/1.1/", meta: O + "meta:1.0", manifest: O + "manifest:1.0" };
const at = (e, p, n) => e?.getAttributeNS(NS[p], n) || null, kid = (e, n) => e && [...e.children].find(c => c.localName === n), kids = (e, n) => e ? [...e.children].filter(c => c.localName === n) : [];
const pt = s => { const n = parseFloat(s); return !isFinite(n) ? 0 : /cm$/.test(s) ? n * 28.3465 : /mm$/.test(s) ? n * 2.83465 : /in$/.test(s) ? n * 72 : /px$/.test(s) ? n * 0.75 : n; };

export function fromOdt(d, bytes) {
  const z = bytes instanceof Map ? bytes : unzip(bytes), content = z.get("content.xml"); if (!content) throw new Error("That isn't an OpenDocument text."); if (/spreadsheet|presentation/.test(dec.decode(z.get("mimetype") || new Uint8Array()))) throw new Error("That's a spreadsheet or a presentation. EDX Quill opens text documents.");
  const doc = parse(content), sty = z.has("styles.xml") ? parse(z.get("styles.xml")) : null, styles = new Map(), lists = new Map(), lost = new Set();
  for (const x of [sty, doc]) if (x) { for (const s of x.getElementsByTagNameNS(NS.style, "style")) styles.set(at(s, "style", "family") + ":" + at(s, "style", "name"), s); for (const l of x.getElementsByTagNameNS(NS.text, "list-style")) lists.set(at(l, "style", "name"), l); }
  const chain = (f, n) => { const l = []; for (let s = styles.get(f + ":" + n), k = 0; s && k < 20; s = styles.get(f + ":" + at(s, "style", "parent-style-name")), k++) l.unshift(s); return l; };
  const kind = n => { for (const s of chain("paragraph", n).reverse()) { const x = (at(s, "style", "display-name") || at(s, "style", "name") || "").replace(/_20_/g, " ").toLowerCase(); if (x === "title") return "title"; if (x === "subtitle") return "subtitle"; if (/^quot/.test(x)) return "quote"; if (/preformatted|^code/.test(x)) return "code"; const h = /^heading ([1-6])$/.exec(x); if (h) return "h" + h[1]; } return "p"; };
  const look = (f, n, auto) => { const o = {}; for (const s of chain(f, n)) if (!auto || s.parentNode.localName === "automatic-styles") { const t = kid(s, "text-properties"), p = kid(s, "paragraph-properties"); for (const [e, ks] of [[t, ["font-weight", "font-style", "color", "background-color", "font-size"]], [p, ["text-align", "margin-left", "margin-top", "margin-bottom", "text-indent", "line-height", "break-before"]]]) for (const k of ks) { const v = at(e, "fo", k); if (v) o[k] = v; } if (t) { const u = at(t, "style", "text-underline-style"), l = at(t, "style", "text-line-through-style"), v = at(t, "style", "text-position"), ff = at(t, "style", "font-name") || at(t, "fo", "font-family"); if (u) o.u = u !== "none"; if (l) o.s = l !== "none"; if (v) o.v = /^super|^[1-9]/.test(v) ? "sup" : /^sub|^-/.test(v) ? "sub" : null; if (ff) o.f = ff.replace(/['"]/g, ""); } } return o; };
  const inline = (n, to) => {
    for (const c of n.childNodes) {
      if (c.nodeType === 3) { to.append(clean(c.data.replace(/[ \t\r\n]+/g, " "))); continue; } if (c.nodeType !== 1) continue;
      switch (c.localName) {
        case "span": { const o = look("text", at(c, "text", "style-name")); let x = to; const into = e => { x.append(e); x = e; }; if (o["font-weight"] === "bold" || +o["font-weight"] >= 600) into(el("b")); if (o["font-style"] === "italic") into(el("i")); if (o.u) into(el("u")); if (o.s) into(el("s")); if (o.v) into(el(o.v)); if (hex(o.color) || hex(o["background-color"]) || /pt$/.test(o["font-size"] || "") || o.f) { const s = el("span"); if (hex(o.color)) s.style.color = o.color; if (hex(o["background-color"])) s.style.backgroundColor = o["background-color"]; if (/pt$/.test(o["font-size"] || "")) s.style.fontSize = o["font-size"]; if (o.f) { s.dataset.f = o.f; s.style.fontFamily = family(o.f); } into(s); } inline(c, x); break; }
        case "a": { const h = at(c, "xlink", "href"), a = el(/^(https?:|mailto:)/i.test(h || "") ? "a" : "span"); if (a.nodeName === "A") a.setAttribute("href", h); inline(c, a); to.append(a); break; }
        case "s": to.append(" ".repeat(Math.min(200, +(at(c, "text", "c") || 1)))); break; case "tab": to.append("\t"); break; case "line-break": to.append(el("br")); break;
        case "note": { const b = kid(c, "note-body"), s = el("span"); s.className = "fn"; s.contentEditable = "false"; s.dataset.fn = d.addNote([...b?.children || []].map(p => p.textContent).join("\n")); to.append(s); break; }
        case "frame": { const im = kid(c, "image"), h = im && at(im, "xlink", "href"), b = h && z.get(h.replace(/^\.\//, "")), t = b && sniff(b), box = kid(c, "text-box"); if (t && t !== "image/svg+xml") { const i = picture(d, b, null, null, kid(c, "desc")?.textContent || kid(c, "title")?.textContent); i.width = Math.round(pt(at(c, "svg", "width")) / 0.75) || 300; i.height = Math.round(pt(at(c, "svg", "height")) / 0.75) || 200; to.append(i); } else if (box) { lost.add("text boxes"); to.append(box.textContent); } else { const o = kid(c, "object"), f = o && at(o, "xlink", "href"), x = kid(o, "math") || f && z.has(f.replace(/^\.\//, "") + "/content.xml") && parse(z.get(f.replace(/^\.\//, "") + "/content.xml")).documentElement; try { if (x?.localName !== "math") throw 0; to.append(d.newEquation(Tex.ofMath(x), x.getAttribute("display") === "block")); } catch { lost.add("charts and other objects"); } } break; }
        case "change": case "change-start": case "change-end": lost.add("tracked changes"); break; case "annotation": case "annotation-end": lost.add("comments"); break; case "bookmark": case "bookmark-start": case "bookmark-end": case "soft-page-break": break;
        default: inline(c, to);
      }
    }
  };
  const paraOf = (e, o = {}) => {
    const sn = at(e, "text", "style-name"), lv = +at(e, "text", "outline-level") || 0, p = para(d, e.localName === "h" && lv ? "h" + Math.min(6, lv) : kind(sn), o), k = look("paragraph", sn, true);
    const al = { center: "center", end: "right", right: "right", justify: "justify" }[k["text-align"]]; if (al) p.style.textAlign = al; if (!o.list && pt(k["margin-left"])) p.style.marginLeft = r2(pt(k["margin-left"])) + "pt"; if (!o.list && pt(k["text-indent"])) p.style.textIndent = r2(pt(k["text-indent"])) + "pt"; if (/%$/.test(k["line-height"] || "")) p.style.lineHeight = String(r2(parseFloat(k["line-height"]) / 100 * 1.2)); if (k["break-before"] === "page") p.classList.add("newpage");
    inline(e, p); return fill(p);
  };
  let nums = new Map();
  const blocks = (e, to, l = null) => {
    for (const c of e.children) switch (c.localName) {
      case "p": case "h": to.append(paraOf(c)); break;
      case "list": { const name = at(c, "text", "style-name") || l?.name, lv = l ? l.level + 1 : 0, ls = lists.get(name), def = ls && [...ls.children].find(x => +at(x, "text", "level") === lv + 1), ch = def && at(def, "text", "bullet-char"), k = def?.localName === "list-level-style-number" ? "n" : "b", cont = at(c, "text", "continue-numbering") === "true"; let num = l && l.k === k ? l.num : cont && nums.get(name) || d.listFor(k); if (k === "n") nums.set(name, num);
        for (const it of kids(c, "list-item").concat(kids(c, "list-header"))) { let first = true; for (const x of it.children) if (x.localName === "p" || x.localName === "h") { const box = /^[\u2610\u2611\u2612]/.exec(ch || ""), o = !first ? {} : box ? { list: "c", num: d.listFor("c", ch !== "\u2610"), checked: ch !== "\u2610", level: lv } : { list: k, num, level: lv }; const p = paraOf(x, o); if (!first) p.style.marginLeft = 36 * (lv + 1) + "pt"; to.append(p); first = false; } else if (x.localName === "list") { const w = el("div"); w.append(x.cloneNode(true)); const tmp = document.createDocumentFragment(); blocks({ children: [x] }, tmp, { name, level: lv, k, num }); to.append(tmp); } } break; }
      case "table": {
        const t = el("table"), b = el("tbody"); t.append(b); const row = (r, head) => { const tr = el("tr"); if (head) tr.className = "head"; for (const x of r.children) if (x.localName === "table-cell") { const td = el("td"), cs = +at(x, "table", "number-columns-spanned") || 1, rs = +at(x, "table", "number-rows-spanned") || 1; if (cs > 1) td.colSpan = cs; if (rs > 1) td.rowSpan = rs; const s = styles.get("table-cell:" + at(x, "table", "style-name")), g = hex(at(kid(s, "table-cell-properties"), "fo", "background-color")); if (g) td.style.backgroundColor = g; blocks(x, td); if (!td.children.length) td.append(d.newPara()); tr.append(td); } if (tr.children.length) b.append(tr); };
        const rows = (e, h) => { for (const r of e.children) if (r.localName === "table-row") row(r, h); else if (r.localName === "table-header-rows") rows(r, true); else if (/^table-row/.test(r.localName)) rows(r, h); }; rows(c, false); if (b.children.length) to.append(t); break;
      }
      case "section": case "index-body": case "table-of-content": blocks(c, to); break; case "tracked-changes": lost.add("tracked changes"); break; case "sequence-decls": case "table-of-content-source": case "forms": break;
      default: if (c.children.length) blocks(c, to);
    }
  };
  const f = document.createDocumentFragment(); blocks(kid(kid(doc.documentElement, "body"), "text"), f);
  const m = z.has("meta.xml") ? parse(z.get("meta.xml")) : null; return { body: f, title: m?.getElementsByTagNameNS(NS.dc, "title")[0]?.textContent || "", lost: [...lost] };
}

export async function toOdt(d, page, meta) {
  const auto = new Map(), files = new Map(), pics = [], esa = s => esc(clean(s)); d.number(page); let tables = 0, cells = new Map(), eqs = 0;
  const style = (fam, body, parent = "") => { const k = fam + parent + body; if (!auto.has(k)) auto.set(k, { n: (fam === "text" ? "T" : "P") + (auto.size + 1), fam, body, parent }); return auto.get(k).n; };
  const text = s => clean(s).replace(/\u200b/g, "").split(/(\t|\n| {2,})/).map(x => x === "\t" ? "<text:tab/>" : x === "\n" ? " " : / {2,}/.test(x) ? ` <text:s text:c="${x.length - 1}"/>` : esc(x)).join("");
  const run = (n, f) => {
    if (n.nodeType === 3) { let p = ""; if (f.b) p += ' fo:font-weight="bold"'; if (f.i) p += ' fo:font-style="italic"'; if (f.u) p += ' style:text-underline-style="solid" style:text-underline-width="auto" style:text-underline-color="font-color"'; if (f.s) p += ' style:text-line-through-style="solid"'; if (f.v) p += ` style:text-position="${f.v} 58%"`; if (f.c) p += ` fo:color="${f.c}"`; if (f.g) p += ` fo:background-color="${f.g}"`; if (f.z) p += ` fo:font-size="${f.z}pt"`; if (f.f) p += ` fo:font-family="${esa(f.f)}"`; return p && n.data ? `<text:span text:style-name="${style("text", `<style:text-properties${p}/>`)}">${text(n.data)}</text:span>` : text(n.data); }
    if (n.nodeType !== 1) return ""; const t = n.nodeName, s = n.style, k = n.dataset;
    if (t === "BR") return "<text:line-break/>"; if (t === "DEL") return "";
    if (t === "IMG") { const m = d.media.get(k.m); if (!m) return ""; const name = `Pictures/${k.m.replace(/[^a-z0-9.]/gi, "_")}${/\.\w+$/.test(k.m) ? "" : "." + (m.type.split("/")[1] || "png")}`; files.set(name, m.bytes); pics.push([name, m.type]); return `<draw:frame draw:name="Picture ${pics.length}" text:anchor-type="as-char" svg:width="${r2((attr(n, "width") || 300) * 0.75)}pt" svg:height="${r2((attr(n, "height") || 200) * 0.75)}pt"><draw:image xlink:href="${name}" xlink:type="simple" xlink:show="embed" xlink:actuate="onLoad"/><svg:desc>${esa(n.alt)}</svg:desc></draw:frame>`; }
    if (n.classList.contains("fn")) { const w = k.fn !== undefined ? d.notes.get(k.fn) : d.ends.get(k.en); return `<text:note text:id="n${run.n = (run.n || 0) + 1}" text:note-class="${k.en !== undefined ? "endnote" : "footnote"}"><text:note-citation>${run.n}</text:note-citation><text:note-body>${(w || "").split("\n").map(l => `<text:p text:style-name="Footnote">${text(l)}</text:p>`).join("")}</text:note-body></text:note>`; }
    if (n.classList.contains("eq")) { // LibreOffice keeps an equation as a small document of its own
      const q = d.equation(n), i = ++eqs, box = n.getBoundingClientRect(), z1 = page.offsetWidth ? page.getBoundingClientRect().width / page.offsetWidth : 1, w = Math.max(6, box.width / (z1 || 1) * .75 + 1), h = Math.max(11, box.height / (z1 || 1) * .75);
      files.set(`Object ${i}/content.xml`, '<?xml version="1.0" encoding="UTF-8"?>' + Tex.mathml(q.trees.length === 1 ? q.trees[0] : Tex.stack(q.trees), { tex: q.tex, display: q.display }));
      return `<draw:frame draw:name="Equation ${i}" text:anchor-type="as-char" draw:style-name="Equation" svg:width="${r2(w)}pt" svg:height="${r2(h)}pt" svg:y="${r2(-h / 2 - 3)}pt"><draw:object xlink:href="./Object ${i}" xlink:type="simple" xlink:show="embed" xlink:actuate="onLoad"/><svg:desc>${esa(q.plain)}</svg:desc></draw:frame>`;
    }
    if (/\b(m|cm|pb)\b/.test(n.className)) return "";
    const g = { ...f }, w = s.fontWeight; if (/^(B|STRONG)$/.test(t) || +w >= 600 || w === "bold") g.b = 1; if (/^(I|EM)$/.test(t) || s.fontStyle === "italic") g.i = 1; const dl = s.textDecorationLine || ""; if (t === "U" || /underline/.test(dl)) g.u = 1; if (/^(S|STRIKE)$/.test(t) || /through/.test(dl)) g.s = 1; if (t === "SUP") g.v = "super"; if (t === "SUB") g.v = "sub"; if (hex(s.color)) g.c = hex(s.color); if (t === "FONT" && hex(n.color)) g.c = hex(n.color); if (hex(s.backgroundColor)) g.g = hex(s.backgroundColor); if (/pt$/.test(s.fontSize)) g.z = parseFloat(s.fontSize); if (k.f || t === "FONT" && n.face) g.f = k.f || n.face;
    const x = [...n.childNodes].map(c => run(c, g)).join(""), h = n.getAttribute("href"); return t === "A" && /^(https?:|mailto:)/i.test(h || "") ? `<text:a xlink:type="simple" xlink:href="${esa(h)}">${x}</text:a>` : x;
  };
  const NAMES = { title: "Title", subtitle: "Subtitle", quote: "Quotations", code: "Preformatted_20_Text", h1: "Heading_20_1", h2: "Heading_20_2", h3: "Heading_20_3", h4: "Heading_20_4", h5: "Heading_20_5", h6: "Heading_20_6", p: "Standard" };
  const paraX = e => {
    const kind = d.styles.get(e.dataset.s)?.kind || "p", s = e.style; let p = ""; const P = v => r2(pt(v)) + "pt"; if (s.textAlign && s.textAlign !== "left") p += ` fo:text-align="${{ right: "end", center: "center", justify: "justify" }[s.textAlign] || "start"}"`; if (s.marginLeft && !e.dataset.l) p += ` fo:margin-left="${P(s.marginLeft)}"`; if (s.textIndent && !e.dataset.l) p += ` fo:text-indent="${P(s.textIndent)}"`; if (s.marginTop) p += ` fo:margin-top="${P(s.marginTop)}"`; if (s.marginBottom) p += ` fo:margin-bottom="${P(s.marginBottom)}"`; if (parseFloat(s.lineHeight)) p += ` fo:line-height="${Math.round(parseFloat(s.lineHeight) / 1.2 * 100)}%"`; if (e.classList.contains("newpage") || e.previousElementSibling?.querySelector(".pb:last-child")) p += ' fo:break-before="page"';
    const name = p ? style("paragraph", `<style:paragraph-properties${p}/>`, NAMES[kind]) : NAMES[kind], c = [...e.childNodes], drop = d.lastIsBr(e); let x = c.map(n => run(n, {})).join(""); if (drop) x = x.replace(/<text:line-break\/>((?:<\/text:[a-z]+>)*)$/, "$1"); const h = /^h([1-6])$/.exec(kind); return h ? `<text:h text:style-name="${name}" text:outline-level="${h[1]}">${x}</text:h>` : `<text:p text:style-name="${name}">${x}</text:p>`;
  };
  const blocksX = root => {
    let o = "", open = []; const shut = n => { while (open.length > n) { o += "</text:list-item></text:list>"; open.pop(); } };
    const walk = r => { for (const e of r.children) {
      if (e.classList.contains("x") && e.nodeName === "DIV") { shut(0); for (const l of e.children) o += `<text:p text:style-name="Standard">${text(l.textContent)}</text:p>`; continue; } if (e.nodeName === "DIV") { walk(e); continue; }
      if (e.nodeName === "TABLE") { shut(0); o += tableX(e); continue; }
      const l = e.dataset.l; if (!l) { shut(0); o += paraX(e); continue; }
      const lv = +e.dataset.v || 0, key = l + (e.dataset.c || "") + (l === "n" ? e.dataset.num : ""), ls = l === "n" ? "Numbers" : l === "b" ? "Bullets" : e.dataset.c ? "Ticked" : "Boxes"; if (open.length && open[0] !== key && lv === 0) shut(0);
      if (open.length > lv + 1) shut(lv + 1); if (open.length === lv + 1) o += "</text:list-item><text:list-item>"; while (open.length < lv + 1) { o += `<text:list text:style-name="${ls}"><text:list-item>`; open.push(open[0] || key); }
      o += paraX(e);
    } }; walk(root); shut(0); return o;
  };
  const tableX = t => {
    const g = grid(t), n = Math.max(1, ...g.map(r => r.length)), rows = [...t.rows]; let o = `<table:table table:name="Table${++tables}" table:style-name="Tbl"><table:table-column table:number-columns-repeated="${n}"/>`, inHead = false;
    rows.forEach((r, y) => { const h = r.classList.contains("head"); if (h && !inHead && y === 0) { o += "<table:table-header-rows>"; inHead = true; } if (!h && inHead) { o += "</table:table-header-rows>"; inHead = false; } o += "<table:table-row>"; for (let x = 0; x < n; x++) { const m = g[y][x]; if (!m) { o += '<table:table-cell table:style-name="Cell"><text:p/></table:table-cell>'; continue; } if (m.x !== x || m.y !== y) { o += "<table:covered-table-cell/>"; continue; } const c = hex(m.td.style.backgroundColor); if (c) cells.set(c, "Cell" + c.slice(1)); o += `<table:table-cell table:style-name="${c ? "Cell" + c.slice(1) : "Cell"}"${m.td.colSpan > 1 ? ` table:number-columns-spanned="${m.td.colSpan}"` : ""}${m.td.rowSpan > 1 ? ` table:number-rows-spanned="${m.td.rowSpan}"` : ""} office:value-type="string">${blocksX(m.td)}</table:table-cell>`; } o += "</table:table-row>"; });
    return o + (inHead ? "</table:table-header-rows>" : "") + "</table:table>";
  };
  const body = blocksX(page), s = d.setup(), P = n => r2(n / 20) + "pt", ns = Object.entries(NS).filter(([k]) => k !== "manifest").map(([k, v]) => `xmlns:${k}="${v}"`).join(" "), border = "0.5pt solid #808080", cell = (n, c) => `<style:style style:name="${n}" style:family="table-cell"><style:table-cell-properties fo:padding="4pt" fo:border="${border}"${c ? ` fo:background-color="${c}"` : ""}/></style:style>`;
  const lst = (n, f) => `<text:list-style style:name="${n}">` + Array.from({ length: 9 }, (_, i) => f(i)).join("") + "</text:list-style>", lvl = i => `<style:list-level-properties text:list-level-position-and-space-mode="label-alignment"><style:list-level-label-alignment text:label-followed-by="listtab" fo:text-indent="-18pt" fo:margin-left="${36 * (i + 1)}pt"/></style:list-level-properties>`, bul = c => i => `<text:list-level-style-bullet text:level="${i + 1}" text:bullet-char="${typeof c === "string" ? c : c[i % 3]}">${lvl(i)}</text:list-level-style-bullet>`;
  files.set("mimetype", "application/vnd.oasis.opendocument.text");
  files.set("content.xml", `<?xml version="1.0" encoding="UTF-8"?><office:document-content ${ns} office:version="1.3"><office:automatic-styles>${[...auto.values()].map(a => `<style:style style:name="${a.n}" style:family="${a.fam}"${a.parent ? ` style:parent-style-name="${a.parent}"` : ""}>${a.body}</style:style>`).join("")}<style:style style:name="Equation" style:family="graphic"><style:graphic-properties style:vertical-pos="from-top" style:vertical-rel="baseline" draw:ole-draw-aspect="1"/></style:style><style:style style:name="Tbl" style:family="table"><style:table-properties style:rel-width="100%" table:align="margins"/></style:style>${cell("Cell")}${[...cells].map(([c, n]) => cell(n, c)).join("")}${lst("Bullets", bul(["•", "◦", "▪"]))}${lst("Boxes", bul("\u2610"))}${lst("Ticked", bul("\u2611"))}${lst("Numbers", i => `<text:list-level-style-number text:level="${i + 1}" style:num-suffix="." style:num-format="${"1ai"[i % 3]}">${lvl(i)}</text:list-level-style-number>`)}</office:automatic-styles><office:body><office:text>${body}</office:text></office:body></office:document-content>`);
  const st = (n, dn, p, t, lv) => `<style:style style:name="${n}" style:display-name="${dn}" style:family="paragraph" style:parent-style-name="Standard"${lv ? ` style:default-outline-level="${lv}"` : ""} style:class="text"><style:paragraph-properties ${p}/><style:text-properties ${t}/></style:style>`, H = (i, z) => st("Heading_20_" + i, "Heading " + i, 'fo:margin-top="14pt" fo:margin-bottom="5pt" fo:keep-with-next="always"', `fo:font-family="Cambria" fo:font-size="${z}pt" fo:font-weight="bold" fo:color="#a8475b"`, i);
  const strip = (tag, w) => { const v = s[w]; return v ? `<style:${tag}><text:p text:style-name="${/\t/.test(v) ? "Standard" : "Strip"}">${esc(v).replace(/\{page\}/g, '<text:page-number text:select-page="current">1</text:page-number>').replace(/\{pages\}/g, "<text:page-count>1</text:page-count>").replace(/\t/g, "<text:tab/>")}</text:p></style:${tag}>` : ""; };
  files.set("styles.xml", `<?xml version="1.0" encoding="UTF-8"?><office:document-styles ${ns} office:version="1.3"><office:styles><style:default-style style:family="paragraph"><style:text-properties fo:font-family="Calibri" fo:font-size="11pt" fo:language="en" fo:country="GB"/></style:default-style><style:style style:name="Standard" style:family="paragraph" style:class="text"><style:paragraph-properties fo:margin-bottom="8pt" fo:line-height="115%"/></style:style><style:style style:name="Strip" style:family="paragraph" style:parent-style-name="Standard"><style:paragraph-properties fo:text-align="center"/><style:text-properties fo:font-size="9pt"/></style:style><style:style style:name="Footnote" style:family="paragraph" style:parent-style-name="Standard"><style:text-properties fo:font-size="9pt"/></style:style>${st("Title", "Title", 'fo:margin-bottom="12pt"', 'fo:font-family="Cambria" fo:font-size="26pt" fo:color="#a8475b"')}${st("Subtitle", "Subtitle", 'fo:margin-bottom="10pt"', 'fo:font-size="14pt" fo:color="#725a68"')}${st("Quotations", "Quotations", 'fo:margin-left="18pt"', 'fo:font-style="italic"')}${st("Preformatted_20_Text", "Preformatted Text", 'fo:margin-bottom="0pt"', 'fo:font-family="Consolas" fo:font-size="10pt"')}${[18, 15, 13, 12, 11, 11].map((z, i) => H(i + 1, z)).join("")}</office:styles><office:automatic-styles><style:page-layout style:name="pm1"><style:page-layout-properties fo:page-width="${P(s.w)}" fo:page-height="${P(s.h)}" style:print-orientation="${s.w > s.h ? "landscape" : "portrait"}" fo:margin-top="${P(s.top)}" fo:margin-bottom="${P(s.bottom)}" fo:margin-left="${P(s.left)}" fo:margin-right="${P(s.right)}"/></style:page-layout></office:automatic-styles><office:master-styles><style:master-page style:name="Standard" style:page-layout-name="pm1">${strip("header", "header")}${strip("footer", "footer")}</style:master-page></office:master-styles></office:document-styles>`);
  files.set("meta.xml", `<?xml version="1.0" encoding="UTF-8"?><office:document-meta ${ns} office:version="1.3"><office:meta><meta:generator>EDX Quill</meta:generator><dc:title>${esa(meta?.title || "")}</dc:title></office:meta></office:document-meta>`);
  files.set("META-INF/manifest.xml", `<?xml version="1.0" encoding="UTF-8"?><manifest:manifest xmlns:manifest="${NS.manifest}" manifest:version="1.3"><manifest:file-entry manifest:full-path="/" manifest:media-type="application/vnd.oasis.opendocument.text"/>${["content.xml", "styles.xml", "meta.xml"].map(f => `<manifest:file-entry manifest:full-path="${f}" manifest:media-type="text/xml"/>`).join("")}${Array.from({ length: eqs }, (_, i) => `<manifest:file-entry manifest:full-path="Object ${i + 1}/content.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="Object ${i + 1}/" manifest:media-type="application/vnd.oasis.opendocument.formula"/>`).join("")}${pics.map(([n, t]) => `<manifest:file-entry manifest:full-path="${n}" manifest:media-type="${t}"/>`).join("")}</manifest:manifest>`);
  return zip(files, "mimetype");
}

// -------------------------------------------------------------------------------------- out as text of some kind

const lineText = (e, d) => { const c = e.cloneNode(true); for (const x of c.querySelectorAll(".m,.cm,.pb,del")) x.remove(); for (const x of c.querySelectorAll(".eq")) x.textContent = d.equation(x).plain; let n = 0; for (const f of c.querySelectorAll(".fn")) f.textContent = `[${++n}]`; for (const i of c.querySelectorAll("img")) i.replaceWith(i.alt ? `[${i.alt}]` : ""); const br = d.lastIsBr(c); for (const b of c.querySelectorAll("br")) b.replaceWith("\n"); return br ? c.textContent.replace(/\n$/, "") : c.textContent; };
const each = (root, f) => { for (const e of root.children) if (e.nodeName === "DIV") { if (e.classList.contains("x")) { for (const l of e.children) f(l, "p"); } else each(e, f); } else f(e); };

export function toText(d, page) { const o = []; d.number(page); each(page, e => { if (e.nodeName === "TABLE") { for (const r of e.rows) o.push([...r.cells].map(c => [...c.children].map(p => lineText(p, d)).join(" ")).join("\t")); return; } const l = e.dataset?.l, ind = "  ".repeat(+(e.dataset?.v || 0)); o.push((l ? ind + (l === "c" ? e.dataset.c ? "[x] " : "[ ] " : l === "b" ? "- " : (e.dataset.n || "1.") + " ") : "") + lineText(e, d)); }); return o.join("\n") + "\n"; }

export function toMarkdown(d, page) {
  const o = [], notes = []; d.number(page);
  const md = n => { if (n.nodeType === 3) return n.data.replace(/([\\`*_[\]<>])/g, "\\$1"); if (n.nodeType !== 1) return ""; if (n.nodeName === "BR") return "  \n"; if (n.nodeName === "DEL" || /\b(m|cm|pb)\b/.test(n.className)) return ""; if (n.nodeName === "IMG") return n.alt ? `[${n.alt}]` : ""; if (n.classList.contains("eq")) { const q = d.equation(n); return q.display ? `$$${q.tex}$$` : `$${q.tex}$`; } if (n.classList.contains("fn")) { notes.push(d.notes.get(n.dataset.fn) || d.ends.get(n.dataset.en) || ""); return `[^${notes.length}]`; } const x = [...n.childNodes].map(md).join(""), w = (a, b = a) => x.trim() ? x.replace(/^(\s*)([\s\S]*?)(\s*)$/, `$1${a}$2${b}$3`) : x; switch (n.nodeName) { case "B": case "STRONG": return w("**"); case "I": case "EM": return w("*"); case "S": case "STRIKE": return w("~~"); case "A": { const h = n.getAttribute("href"); return h && !h.startsWith("#") ? `[${x}](${h})` : x; } } return x; };
  const line = e => { let s = [...e.childNodes].map(md).join(""); return s.replace(/( {2}\n)$/, ""); };
  each(page, e => { if (e.nodeName === "TABLE") { const rows = [...e.rows].map(r => "| " + [...r.cells].map(c => [...c.children].map(line).join("<br>").replace(/\|/g, "\\|").replace(/ {2}\n/g, "<br>")).join(" | ") + " |"); if (rows.length) { rows.splice(1, 0, "|" + " --- |".repeat(e.rows[0].cells.length)); o.push(rows.join("\n"), ""); } return; } const kind = d.styles.get(e.dataset?.s)?.kind || "p", l = e.dataset?.l; if (kind === "code") { const last = o.at(-1); if (last?.endsWith("\n```")) o[o.length - 1] = last.slice(0, -3) + lineText(e, d) + "\n```"; else o.push("```\n" + lineText(e, d) + "\n```"); return; } const t = line(e); if (l) { if (o.length && o.at(-1) !== "" && !/^\s*([-*]|\d+\.) /.test(o.at(-1))) o.push(""); o.push("    ".repeat(+e.dataset.v || 0) + (l === "n" ? "1. " : l === "c" ? e.dataset.c ? "- [x] " : "- [ ] " : "- ") + t); return; } if (!t.trim()) return; if (o.length && o.at(-1) !== "") o.push(""); const h = kind === "title" ? 1 : +(/^h(\d)$/.exec(kind)?.[1] || 0); o.push((h ? "#".repeat(h) + " " : kind === "quote" ? "> " : "") + t, ""); });
  if (notes.length) o.push("", ...notes.map((n, i) => `[^${i + 1}]: ${n.replace(/\n/g, " ")}`)); return o.join("\n").replace(/\n{3,}/g, "\n\n").trim() + "\n";
}

export async function toHtml(d, page, title) {
  const c = page.cloneNode(true); for (const x of c.querySelectorAll(".m,.cm")) x.remove(); for (const x of c.querySelectorAll(".eq")) { const q = d.equation(x); x.outerHTML = q.trees.map(t => Tex.mathml(t, { tex: Tex.write(t), display: q.display })).join(""); } let n = 0; const notes = []; for (const f of c.querySelectorAll(".fn")) { notes.push(d.notes.get(f.dataset.fn) || d.ends.get(f.dataset.en) || ""); const s = el("sup"); s.textContent = String(++n); f.replaceWith(s); }
  for (const i of c.querySelectorAll("img")) { const m = d.media.get(i.dataset.m); if (m) i.src = await new Promise(ok => { const r = new FileReader(); r.onload = () => ok(r.result); r.readAsDataURL(new Blob([m.bytes], { type: m.type })); }); }
  for (const p of c.querySelectorAll("[data-l]")) { const s = el("span"); s.className = "mark"; s.textContent = p.dataset.l === "c" ? p.dataset.c ? "☑" : "☐" : p.dataset.n || "•"; p.prepend(s); p.style.marginLeft = 36 * (+(p.dataset.v || 0) + 1) + "pt"; p.style.textIndent = "-18pt"; }
  for (const e of c.querySelectorAll("*")) for (const a of [...e.attributes]) if (/^data-|^contenteditable$/.test(a.name)) e.removeAttribute(a.name);
  return `<!DOCTYPE html>\n<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${esc(title || "Document")}</title><style>body{margin:0;background:#fff;color:#2b1a22}#page{max-width:46em;margin:2em auto;padding:0 1.2em;white-space:pre-wrap;tab-size:4;overflow-wrap:anywhere}#page p,#page h1,#page h2,#page h3,#page h4,#page h5,#page h6{margin:0}img{max-width:100%;height:auto}table{border-collapse:collapse;width:100%}td{border:1px solid #999;padding:4pt;vertical-align:top}.mark{display:inline-block;width:18pt;text-indent:0}.k-code{white-space:pre-wrap}\n${d.css}</style></head><body><div id="page">${c.innerHTML}${notes.length ? "<hr>" + notes.map((t, i) => `<p><sup>${i + 1}</sup> ${esc(t)}</p>`).join("") : ""}</div></body></html>`;
}

// ------------------------------------------------------------------------------------------------ opening any file

/** Opens a file of any kind that's known. Gives { d, kind, note } with the page filled. */
export async function openAny(name, bytes, page) {
  try { return await openSound(name, bytes, page); } catch (e) {
    // damaged: bring back what can be read of it
    if (bytes[0] !== 0x50 && !/\.(docx|odt)$/i.test(name)) throw e;
    const { repair, justWords } = await import("./repair.js"), r = repair(bytes, unzip(Docx.blank)); if (!r) throw e;
    const s = dec.decode(r.files.get(r.main)), all = justWords(s, r.word), title = ""; let d;
    const show = async files => { if (r.word) { d = new Docx(files); d.render(page); } else { d = new Docx(Docx.blank); await fresh(d, page, fromOdt(d, files).body); } };
    try { await show(r.files); } catch { try { await show(r.word ? new Map(unzip(Docx.blank)).set(r.main, r.files.get(r.main)) : new Map([[r.main, r.files.get(r.main)]])); } catch { d = null; } }
    // the damage can leave everything after it inside something that isn't shown: then the words alone are better
    const bare = x => x.replace(/\s+/g, "").length; if (!d || bare(all) > 2 * bare(page.textContent)) { d = new Docx(Docx.blank); await fresh(d, page, fromText(d, all)); }
    if (!page.textContent.trim()) throw e; return { d, kind: r.word ? "docx" : "odt", title, repaired: true };
  }
}
async function openSound(name, bytes, page) {
  const n = name.toLowerCase(), z = bytes[0] === 0x50 && bytes[1] === 0x4b, head = dec.decode(bytes.subarray(0, 600)).replace(/^\ufeff/, "").trimStart();
  if (bytes[0] === 0xd0 && bytes[1] === 0xcf) { const d = new Docx(Docx.blank), { fromDoc } = await import("./doc.js"), r = fromDoc(d, bytes); await fresh(d, page, r.body); if (r.setup) d.setSetup(r.setup); return { d, kind: "doc", title: r.title, lost: r.lost }; }
  if (z) {
    const files = unzip(bytes);
    if (!files.has("content.xml")) { if (files.has("ppt/presentation.xml") || files.has("xl/workbook.xml")) throw new Error("That's a presentation or a spreadsheet. EDX Quill opens text documents."); const d = new Docx(bytes); d.render(page); return { d, kind: "docx", title: "" }; }
    const d = new Docx(Docx.blank), r = fromOdt(d, bytes); await fresh(d, page, r.body); return { d, kind: "odt", title: r.title, lost: r.lost };
  }
  const d = new Docx(Docx.blank); let kind = "txt", body;
  let s; try { s = new TextDecoder(bytes[0] === 0xff && bytes[1] === 0xfe ? "utf-16le" : "utf-8", { fatal: true }).decode(bytes); } catch { s = new TextDecoder("windows-1252").decode(bytes); }
  if (/\u0000/.test(s.slice(0, 4000))) throw new Error("EDX Quill can't read that kind of file.");
  if (head.startsWith("{\\rtf")) { body = fromHtml(d, rtfHtml(s.trimStart())); kind = "rtf"; } else if (/\.(md|markdown)$/.test(n)) { body = fromHtml(d, markdownHtml(s)); kind = "md"; } else if (/\.x?html?$/.test(n) || /^<!doctype html|^<html/i.test(head)) { body = fromHtml(d, s); kind = "html"; } else body = fromText(d, s);
  await fresh(d, page, body); return { d, kind, title: "" };
}
async function fresh(d, page, body) { d.render(page); page.replaceChildren(body); if (!page.children.length || page.lastElementChild.nodeName === "TABLE") page.append(d.newPara()); d.number(page); }
