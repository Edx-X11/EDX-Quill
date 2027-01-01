// Editing: the page is one contenteditable element. The browser does the typing; what it would do badly to a document
// (splitting and joining paragraphs, lists, tables, pasting, undo) is done here.
import { Docx, drawn, grid, hex, family } from "./docx.js";
import { add, between, compare, ending, mark, neaten, place, size, strike } from "./track.js";
import { fromHtml, fromText, para, picture, toText } from "./other.js";

const BLOCKS = "p,h1,h2,h3,h4,h5,h6";
const el = (t, ...k) => { const e = document.createElement(t); e.append(...k); return e; };

export class Editor {
  constructor(page, changed) {
    this.page = page; this.changed = changed; this.d = null; this.undos = []; this.redos = []; this.saved = null;
    this.by = null; this.was = null; this.busy = false; // whose changes are tracked, the paragraph as it was before the keyboard started on it, and whether it's still at it
    page.addEventListener("compositionstart", () => { this.busy = true; if (!this.by) return; const r = this.range(); if (r && !r.collapsed && this.spans(r)) { this.flush(); this.hold(); this.erase(); } this.base(); }); page.addEventListener("compositionend", () => { this.busy = false; setTimeout(() => { if (!this.busy && this.was) { this.flush(); this.done(); } }); });
    page.contentEditable = "true"; page.spellcheck = true; page.setAttribute("autocapitalize", "sentences");
    page.addEventListener("beforeinput", e => this.before(e)); page.addEventListener("input", e => this.after(e));
    page.addEventListener("keydown", e => this.key(e)); page.addEventListener("paste", e => { e.preventDefault(); this.paste(e.clipboardData); });
    page.addEventListener("copy", e => this.copy(e)); page.addEventListener("cut", e => { if (this.copy(e)) this.edit(() => this.erase(true)); });
    page.addEventListener("drop", e => { e.preventDefault(); if (e.dataTransfer) this.paste(e.dataTransfer); });
    page.addEventListener("click", e => this.click(e));
  }

  start(d) {
    this.d = d; this.was = null; this.by = null; this.undos = []; this.redos = []; this.last = this.snap(); this.typing = 0;
    try { document.execCommand("defaultParagraphSeparator", false, "p"); document.execCommand("styleWithCSS", false, false); } catch { /* old browsers */ }
  }

  // ------------------------------------------------------------------------------------------------- undo

  path(n, o) { const l = [o]; while (n && n !== this.page) { l.unshift([...n.parentNode.childNodes].indexOf(n)); n = n.parentNode; } return n ? l : null; }
  at(l) { let n = this.page; for (const i of l.slice(0, -1)) { if (!n.childNodes[i]) break; n = n.childNodes[i]; } const most = n.nodeType === 3 ? n.data.length : n.childNodes.length; return [n, Math.min(l.at(-1), most)]; }
  where() { const s = getSelection(); return s.rangeCount && this.page.contains(s.anchorNode) ? [this.path(s.anchorNode, s.anchorOffset), this.path(s.focusNode, s.focusOffset)] : null; }
  go(w) { if (!w || !w[0] || !w[1]) return; try { getSelection().setBaseAndExtent(...this.at(w[0]), ...this.at(w[1])); } catch { /* it has gone */ } }
  snap() { return { html: this.page.innerHTML, sel: this.where() }; }
  /** Remembers how things were before a change. Typing without a pause is one change. */
  hold(typing) {
    const now = Date.now(); if (typing && now - this.typing < 900 && this.undos.length) { this.typing = now; return; }
    this.typing = typing ? now : 0; const s = this.snap(), top = this.undos.at(-1); if (!top || top.html !== s.html) this.undos.push(s); this.redos = [];
    let size = this.undos.reduce((n, x) => n + x.html.length, 0); while (this.undos.length > 1 && (size > 30e6 || this.undos.length > 200)) size -= this.undos.shift().html.length;
  }
  back(from, to) { this.was = null; const s = from.pop(); if (!s) return; const now = this.snap(); if (s.html === now.html) return this.back(from, to); to.push(now); this.page.innerHTML = s.html; this.page.focus(); this.go(s.sel); this.typing = 0; this.done(); }
  undo() { this.back(this.undos, this.redos); } redo() { this.back(this.redos, this.undos); }
  edit(f) { this.flush(); this.restore(); this.hold(); f(); this.tidy(); this.done(); }
  done() { this.d.number(this.page); this.changed(); }
  /** Keeps the place while a sheet has the keyboard. */
  keep() { const w = this.where(); if (w) this.saved = w; }
  restore() { if (!this.where() && this.saved) { this.page.focus({ preventScroll: true }); this.go(this.saved); } else if (!this.where()) { this.page.focus(); const l = this.page.querySelector(BLOCKS); if (l) this.caret(l, 0); } this.saved = null; }

  // ------------------------------------------------------------------------------------------ tracking

  /** Remembers the paragraph at the caret as it is before the keyboard changes it. */
  base() { const b = this.block(); if (this.was && this.was.b !== b) this.flush(); if (!this.was && b) this.was = { b, old: b.cloneNode(true) }; }
  /** Marks what the keyboard has done since. */
  flush() { const w = this.was; this.was = null; if (w && this.by && w.b.isConnected) compare(w.b, w.old, this.by, w.forward); }
  /** Does something inside one paragraph, and marks what it did. */
  within(b, f) { if (!this.by || !b) return f(); const old = b.cloneNode(true), x = f(); if (b.isConnected) compare(b, old, this.by); return x; }
  /** Erasing while tracking: everything stays, marked. The caret goes after it, or before it. */
  strike(before) {
    const r = this.range(), l = this.chosen(), a = this.blockOf(r.startContainer), z = this.blockOf(r.endContainer); if (!a || !l.length) return; const last = z && l.includes(z) ? z : l.at(-1), from = place(a, r.startContainer, r.startOffset), to = z === last ? place(z, r.endContainer, r.endOffset) : 0, over = z && !l.includes(z), cells = a.closest("td") !== (z || last).closest("td");
    for (const t of this.page.querySelectorAll("table")) if (r.comparePoint(t.parentNode, [...t.parentNode.childNodes].indexOf(t)) === 0 && !t.contains(a) && !(z && t.contains(z))) t.remove();
    let at = before ? [a, from] : [last, z === last ? to : size(last)]; const ends = [], now = new Map();
    for (const b of l) { const was = size(b); strike(b, b === a ? from : 0, b === last && z === last ? to : was, this.by); if (b === last && !before) at[1] -= was - size(b); if (!cells && (b !== last || over)) ends.push(b); }
    for (const x of ends) { const b = now.get(x) || x, e = ending(b), n = this.next(b); if (!e) mark(b, "del", this.by); else if (e.nodeName === "INS" && n?.matches(BLOCKS) && n.closest("td") === b.closest("td")) { if (at[0] === n) at = [b, size(b) + at[1]]; now.set(n, b); this.fuse(b, n); } }
    for (const b of l) if (b.isConnected) { neaten(b, this.by); this.full(b); } this.sit(...at);
  }
  /** Puts the caret at a letter of a paragraph. */
  sit(b, i) {
    const w = document.createTreeWalker(b, 4); while (w.nextNode()) {
      const t = w.currentNode, z = t.data.length; if (!z || t.parentElement.closest("[contenteditable=false]")) continue; const from = place(b, t, 0); if (i > from + z) continue; if (i < from) break;
      let top = t; while (top.parentNode !== b) top = top.parentNode; if (top.nodeName === "DEL" && i === from + z) between(b, top.nextSibling); else getSelection().collapse(t, i - from); return;
    }
    const e = ending(b); let o = e ? [...b.childNodes].indexOf(e) : b.childNodes.length; if (o && b.childNodes[o - 1].nodeName === "BR") o--; getSelection().collapse(b, i || e ? o : 0);
  }
  /** Two paragraphs really become one; the end that stays is the second's. */
  fuse(a, b) { ending(a)?.remove(); if (a.lastChild?.nodeName === "BR") a.lastChild.remove(); if (size(b) || ending(b)) a.append(...[...b.childNodes].filter(x => x.nodeName !== "BR" || size(b))); b.remove(); this.full(a); }

  // ------------------------------------------------------------------------------------------- finding out

  range() { const s = getSelection(); return s.rangeCount && this.page.contains(s.anchorNode) ? s.getRangeAt(0) : null; }
  blockOf(n) { const e = n?.nodeType === 1 ? n : n?.parentElement, b = e?.closest(BLOCKS); return b && this.page.contains(b) ? b : null; }
  block() { const r = this.range(); if (!r) return null; const b = this.blockOf(r.startContainer); if (b) return b; const n = r.startContainer.childNodes?.[r.startOffset]; return n?.nodeType === 1 ? n.matches(BLOCKS) ? n : n.querySelector(BLOCKS) : null; }
  chosen() { const r = this.range(); if (!r) return []; const one = this.block(); if (r.collapsed) return one ? [one] : []; const l = [...this.page.querySelectorAll(BLOCKS)].filter(b => r.intersectsNode(b)); const end = this.blockOf(r.endContainer); if (l.length > 1 && end === l.at(-1) && this.atStart(end, r.endContainer, r.endOffset)) l.pop(); return l.length ? l : one ? [one] : []; }
  cell() { const r = this.range(), e = r && (r.startContainer.nodeType === 1 ? r.startContainer : r.startContainer.parentElement); const c = e?.closest("td"); return c && this.page.contains(c) ? c : null; }
  atStart(b, n, o) { const r = document.createRange(); r.setStart(b, 0); r.setEnd(n, o); return !r.toString().replace(/\u200b/g, "") && !r.cloneContents().querySelector("img,.fn,.x,.pb,br"); }
  atEnd(b, n, o) { const r = document.createRange(); r.setStart(n, o); r.setEnd(b, b.childNodes.length); return !r.toString().replace(/\u200b/g, "") && !r.cloneContents().querySelector("img,.fn,.x,.pb"); }
  caret(n, o = 0) { if (o === 0 && n.nodeType === 1) while (n.firstChild && n.firstChild.nodeType === 1 && n.firstChild.contentEditable !== "false" && n.firstChild.nodeName !== "BR") n = n.firstChild; getSelection().collapse(n, o); }
  caretEnd(b) { const s = getSelection(); s.selectAllChildren(b); s.collapseToEnd(); if (b.lastChild?.nodeName === "BR" && b.childNodes.length > 0) s.collapse(b, b.childNodes.length - 1); }
  state() {
    const b = this.block(), q = c => { try { return document.queryCommandState(c); } catch { return false; } }; if (!b) return {};
    const r = this.range(), e = r.startContainer.nodeType === 1 ? r.startContainer : r.startContainer.parentElement, c = getComputedStyle(e);
    return { b: q("bold"), i: q("italic"), u: q("underline"), s: q("strikeThrough"), sup: q("superscript"), sub: q("subscript"), list: b.dataset.l || "", align: getComputedStyle(b).textAlign.replace("start", "left"), style: b.dataset.s, size: Math.round(parseFloat(c.fontSize) * 0.75 * 2) / 2, font: e.closest("[data-f]")?.dataset.f || c.fontFamily.split(",")[0].replace(/['"]/g, ""), color: hex(c.color), link: e.closest("a")?.getAttribute("href") || "", cell: !!this.cell(), line: b.style.lineHeight, some: !r.collapsed };
  }

  // ----------------------------------------------------------------------------------------------- typing

  before(e) {
    const t = e.inputType; if (t === "historyUndo") { e.preventDefault(); this.undo(); return; } if (t === "historyRedo") { e.preventDefault(); this.redo(); return; }
    this.hold(/^(insertText|insertCompositionText|deleteContent)/.test(t));
    if (t === "insertParagraph") { e.preventDefault(); this.flush(); this.split(); this.tidy(); this.done(); return; }
    if (t === "insertLineBreak") { e.preventDefault(); this.flush(); if (!this.range()?.collapsed) this.erase(); this.within(this.block(), () => this.lineBreak()); this.done(); return; }
    if (/^format(Bold|Italic|Underline|StrikeThrough)$/.test(t)) { e.preventDefault(); this.inline({ formatBold: "bold", formatItalic: "italic", formatUnderline: "underline", formatStrikeThrough: "strikeThrough" }[t], null, true); return; }
    const r = this.range(); if (!r) return; if (this.by) { this.base(); if (this.was) this.was.forward = /Forward/.test(t); }
    if (/^delete/.test(t)) {
      const back = /Backward/.test(t), b = this.block();
      if (!r.collapsed) { if (this.spans(r)) { if (e.cancelable) { e.preventDefault(); this.erase(true); this.tidy(); this.done(); } } return; }
      if (b && back && this.atStart(b, r.startContainer, r.startOffset)) { if (e.cancelable) { e.preventDefault(); this.joinBack(b); this.tidy(); this.done(); } return; }
      if (b && !back && this.atEnd(b, r.startContainer, r.startOffset)) { e.preventDefault(); const n = this.next(b); if (n) { const w = this.where(); this.moved = false; this.joinBack(n, true); if (!this.moved) this.go(w); } this.tidy(); this.done(); return; }
      const near = back && this.beside(r); if (near) { e.preventDefault(); this.was = null; this.within(b, () => { const p = near.parentNode, i = [...p.childNodes].indexOf(near); near.remove(); getSelection().collapse(p, i); }); this.tidy(); this.done(); }
    } else if (!r.collapsed && this.spans(r) && /^insert(Text|FromPaste|ReplacementText)/.test(t) && e.cancelable) { e.preventDefault(); this.erase(); if (e.data) this.within(this.block(), () => this.insertText(e.data)); this.tidy(); this.done(); }
  }
  after() {
    for (const f of this.page.querySelectorAll("font[size]")) { if (f.size === "7" && this.size) { const s = el("span"); s.style.fontSize = this.size + "pt"; s.append(...f.childNodes); const w = getSelection().anchorNode; const o = getSelection().anchorOffset, had = s.contains(w); f.replaceWith(s); if (had) getSelection().collapse(w, o); } }
    if (this.page.querySelector(":scope > br") || [...this.page.childNodes].some(n => n.nodeType === 3 && n.data.trim()) || !this.page.querySelector(BLOCKS)) this.tidy();
    if (this.was && !this.busy) this.flush(); this.shortcuts(); this.done();
  }
  /** "- ", "1. ", "[] " and "# " at the start of a line make a list or a heading. */
  shortcuts() {
    const r = this.range(), b = this.block(); if (!r?.collapsed || !b || b.dataset.l || b.nodeName !== "P" || b.classList.contains("k-code")) return;
    const s = document.createRange(); s.setStart(b, 0); s.setEnd(r.startContainer, r.startOffset); const m = /^(?:([-*])|(1[.)])|(\[ ?\])|(#{1,3}))[ \u00a0]$/.exec(s.toString()); if (!m) return;
    this.hold(); s.deleteContents(); this.was = null; if (this.by) neaten(b, this.by); if (!b.firstChild || !b.textContent && !b.querySelector("img")) b.replaceChildren(el("br")); this.caret(b);
    if (m[4]) this.setStyle(this.d.styleFor("h" + m[4].length)); else this.toList([b], m[1] ? "b" : m[2] ? "n" : "c"); this.tidy();
  }
  spans(r) { return this.blockOf(r.startContainer) !== this.blockOf(r.endContainer) || !this.blockOf(r.startContainer); }
  beside(r) { let n = r.startContainer, o = r.startOffset; if (n.nodeType === 3) { if (o > 0) return null; while (n && !n.previousSibling && !n.parentElement.matches(BLOCKS)) n = n.parentElement; n = n?.previousSibling; } else n = n.childNodes[o - 1]; while (n && n.nodeType === 1 && n.contentEditable !== "false" && n.lastChild) n = n.lastChild; return n?.nodeType === 1 && n.contentEditable === "false" && !n.classList.contains("m") ? n : null; }
  prev(b) { const l = [...this.page.querySelectorAll(BLOCKS + ",div.x")]; return l[l.indexOf(b) - 1]; } next(b) { const l = [...this.page.querySelectorAll(BLOCKS + ",div.x")]; return l[l.indexOf(b) + 1]; }

  split() {
    if (!this.range()) return; if (!this.range().collapsed) this.erase(); const r = this.range(), b = this.block(); if (!b) return;
    const empty = !b.textContent.replace(/\u200b/g, "") && !b.querySelector("img,.x,.fn");
    if (empty && b.dataset.l) { if (+b.dataset.v > 0) this.level(b, -1); else this.unlist(b); this.caret(b); return; }
    const end = this.atEnd(b, r.startContainer, r.startOffset), kind = this.d.styles.get(b.dataset.s)?.kind || "p"; let n = b.cloneNode(false);
    if (end && /^(h\d|title|subtitle)$/.test(kind)) n = this.d.newPara();
    else { const x = document.createRange(); x.setStart(r.startContainer, r.startOffset); x.setEnd(b, b.childNodes.length); n.append(x.extractContents()); }
    if (this.by) { const e = ending(b); if (e && !ending(n)) n.append(e); mark(b, "ins", this.by); }
    n.classList.remove("newpage"); if (n.dataset.c) { delete n.dataset.c; n.dataset.num = this.d.listFor("c"); }
    b.after(n); this.full(b); this.full(n); this.caret(n); this.show();
  }
  lineBreak() { if (!this.range().collapsed) this.erase(); const r = this.range(), br = el("br"), b = this.block(); const end = b && this.atEnd(b, r.startContainer, r.startOffset) && !this.d.lastIsBr(b); r.insertNode(br); if (end) br.after(el("br")); getSelection().collapse(br.parentNode, [...br.parentNode.childNodes].indexOf(br) + 1); }
  joinBack(b, forced) {
    if (!forced && b.dataset.l) { this.unlist(b); this.caret(b); return; }
    if (!forced && parseFloat(b.style.marginLeft) > 0) { b.style.marginLeft = Math.max(0, parseFloat(b.style.marginLeft) - 36) + "pt"; if (!parseFloat(b.style.marginLeft)) b.style.marginLeft = ""; this.caret(b); return; }
    if (b.classList.contains("newpage")) { b.classList.remove("newpage"); this.caret(b); return; }
    const p = this.prev(b), c = b.closest("td"); if (!p) return;
    if (p.matches("div.x")) { if (!c) { this.hold(); p.remove(); } return; }
    if (p.closest("td") !== c) { if (!c && !b.textContent && !b.querySelector("img") && b.nextElementSibling) b.remove(); this.caretEnd(p); return; }
    if (this.by) { this.was = null; const e = ending(p); if (e?.nodeName === "INS") { const at = size(p), own = !at && e; if (own && !at) { p.remove(); this.caret(b); return; } this.fuse(p, b); this.sit(p, at); return; } if (!e) { mark(p, "del", this.by); this.full(p); if (forced) { this.caret(b); this.moved = true; } else this.sit(p, size(p)); } else if (forced) { this.caret(b); this.moved = true; } else this.sit(p, size(p)); return; }
    if (!p.textContent && !p.querySelector("img,.x,.fn")) { const k = b; p.remove(); this.caret(k); return; } // the one with words in keeps its looks
    if (p.lastChild?.nodeName === "BR") p.lastChild.remove(); this.caretEnd(p); const w = this.where(); for (const x of [...b.childNodes]) if (!(x.nodeName === "BR" && !b.textContent)) p.append(x); b.remove(); this.full(p); this.go(w);
  }
  erase(before) {
    const r = this.range(); if (!r || r.collapsed) return; if (this.by) { this.was = null; this.strike(before); return; } const a = this.blockOf(r.startContainer), z = this.blockOf(r.endContainer), ca = a?.closest("td"), cz = z?.closest("td");
    if (a && z && a !== z && ca !== cz) { for (const b of this.chosen()) { const x = document.createRange(); x.selectNodeContents(b); if (b === a) x.setStart(r.startContainer, r.startOffset); if (b === z) x.setEnd(r.endContainer, r.endOffset); x.deleteContents(); this.full(b); } for (const t of this.page.querySelectorAll("table")) if (r.comparePoint(t.parentNode, [...t.parentNode.childNodes].indexOf(t)) === 0 && !t.contains(a) && !t.contains(z)) t.remove(); this.caretEnd(a); return; }
    const w = a && this.path(r.startContainer, r.startOffset); r.deleteContents();
    if (a && z && a !== z && a.isConnected && z.isConnected) { if (a.lastChild?.nodeName === "BR") a.lastChild.remove(); const at = a.childNodes.length; for (const x of [...z.childNodes]) a.append(x); const box = z.parentNode; z.remove(); if (box !== this.page && box.nodeName === "DIV" && !box.children.length) box.remove(); this.full(a); getSelection().collapse(a, Math.min(at, a.childNodes.length)); if (w) this.go([w, w]); }
    this.tidy();
  }
  insertText(s) { const r = this.range(), t = document.createTextNode(s); r.insertNode(t); getSelection().collapse(t, s.length); }
  full(b) { for (const e of [...b.querySelectorAll("b,i,u,s,sup,sub,span:not([data-x]):not(.fn):not(.cm),a,font")]) if (!e.childNodes.length && !e.dataset.cs) e.remove(); if (!b.textContent.replace(/\u200b/g, "") && !b.querySelector("img,br,.x,.fn,.cm,.pb,.end")) b.append(el("br")); }
  /** Puts right anything a browser left that isn't a paragraph, and makes sure there's somewhere to type. */
  tidy() {
    const boxes = [this.page, ...this.page.querySelectorAll("td,div.w")];
    for (const box of boxes) {
      for (const n of [...box.childNodes]) {
        if (n.nodeType === 3) { if (n.data.trim()) { const w = this.where(), p = this.d.newPara(); n.replaceWith(p); p.replaceChildren(n); this.go(w && null); getSelection().collapse(n, n.data.length); } else n.remove(); } else if (n.nodeType === 1 && !n.matches(BLOCKS + ",table,div.x,div.w,colgroup")) { if (n.nodeName === "BR") { n.remove(); continue; } const p = this.d.newPara(); n.replaceWith(p); if (n.nodeName === "DIV") p.replaceChildren(...n.childNodes); else p.replaceChildren(n); this.full(p); }
      }
      if (!box.querySelector(BLOCKS) || box === this.page && box.lastElementChild.matches("table,div.x")) { const p = this.d.newPara(); box.append(p); if (!this.range() || this.range().startContainer === box) this.caret(p); }
    }
    for (const b of this.page.querySelectorAll(BLOCKS)) { if (!b.dataset.s) { b.dataset.s = this.d.normal; b.className = "s-" + this.d.cls(this.d.normal); } if (!b.firstChild) b.append(el("br")); }
  }
  show() { const r = this.range(); if (!r) return; let q = r.getBoundingClientRect(); if (!q.height) { const b = this.block(); if (!b) return; q = b.getBoundingClientRect(); } const v = this.page.closest(".scroll")?.getBoundingClientRect(); if (v && (q.bottom > v.bottom - 12 || q.top < v.top + 8)) this.page.closest(".scroll").scrollBy({ top: q.bottom > v.bottom - 12 ? q.bottom - v.bottom + 60 : q.top - v.top - 40 }); }

  key(e) {
    const m = e.ctrlKey || e.metaKey, k = e.key.toLowerCase();
    if (e.key === "Tab" && !m) { e.preventDefault(); if (this.cell()) this.tab(e.shiftKey ? -1 : 1); else if (this.block()?.dataset.l) this.indent(e.shiftKey ? -1 : 1); else if (!e.shiftKey) this.edit(() => { if (!this.range().collapsed) this.erase(); this.within(this.block(), () => this.insertText("\t")); }); return; }
    if (!m) return; const hit = f => { e.preventDefault(); f(); };
    if (k === "z") hit(() => e.shiftKey ? this.redo() : this.undo()); else if (k === "y") hit(() => this.redo()); else if (k === "b") hit(() => this.inline("bold")); else if (k === "i") hit(() => this.inline("italic")); else if (k === "u") hit(() => this.inline("underline")); else if (e.key === "Enter") hit(() => this.pageBreak());
  }

  // ------------------------------------------------------------------------------------------- formatting

  inline(cmd, value = null, held) { if (!held) { this.restore(); this.hold(); } document.execCommand("styleWithCSS", false, cmd === "hiliteColor"); document.execCommand(cmd, false, value); document.execCommand("styleWithCSS", false, false); this.done(); }
  colour(c) { this.inline("foreColor", c || "#000000"); if (!c) this.strip(s => { if (s.style.color === "rgb(0, 0, 0)" || s.color === "#000000") { s.style.color = ""; s.removeAttribute("color"); } }); }
  highlight(c) { this.inline("hiliteColor", c || "transparent"); }
  strip(f) { const r = this.range(); if (r) for (const s of this.page.querySelectorAll("span,font")) if (r.intersectsNode(s)) f(s); this.done(); }
  sizeTo(n) { this.size = n; this.inline("fontSize", "7"); this.after(); }
  fontTo(n) { this.inline("fontName", family(n)); for (const f of this.page.querySelectorAll("font[face]")) { const s = el("span"); s.dataset.f = n; s.style.fontFamily = family(n); const w = this.where(); s.append(...f.childNodes); f.replaceWith(s); this.go(w); } this.done(); }
  plain() { this.edit(() => { document.execCommand("removeFormat"); for (const b of this.chosen()) { for (const s of b.querySelectorAll("span[style],span[data-p]")) if (this.range().intersectsNode(s) && s.dataset.x === undefined) s.replaceWith(...s.childNodes); if (this.chosen().length > 1 || !this.range().collapsed) for (const k of ["textAlign", "lineHeight", "marginTop", "marginBottom", "textIndent"]) b.style[k] = ""; } }); }
  setStyle(id) {
    const w = this.where(); for (const b of this.chosen()) {
      const s = this.d.styles.get(id), kind = s?.kind || "p", n = document.createElement(/^h[1-6]$/.test(kind) ? kind : "p"); for (const a of b.attributes) n.setAttribute(a.name, a.value);
      const keep = b.classList.contains("newpage"); n.dataset.s = id; n.className = "s-" + this.d.cls(id) + (/^(title|subtitle|quote|code)$/.test(kind) ? " k-" + kind : "") + (keep ? " newpage" : "");
      if (kind !== "p" && n.dataset.l && !s.num) for (const k of ["l", "v", "num", "c", "n", "by"]) delete n.dataset[k]; n.append(...b.childNodes); b.replaceWith(n);
    } this.go(w);
  }
  align(a) { this.edit(() => { for (const b of this.chosen()) { b.style.textAlign = ""; if (getComputedStyle(b).textAlign.replace("start", "left") !== a) b.style.textAlign = a; } }); }
  spacing(o) { this.edit(() => { for (const b of this.chosen()) for (const k in o) b.style[k] = o[k]; }); }

  // ------------------------------------------------------------------------------------------------ lists

  unlist(b) { for (const k of ["l", "v", "num", "c", "n", "by"]) delete b.dataset[k]; }
  toList(l, kind) {
    const near = (b, s) => { let e = b[s]; return e?.dataset?.l === kind && (kind !== "c" || !!e.dataset.c === !!b.dataset.c) ? e.dataset.num : null; };
    let num = kind === "c" ? null : near(l[0], "previousElementSibling") || near(l.at(-1), "nextElementSibling") || this.d.listFor(kind);
    for (const b of l) { if (/^H\d$/.test(b.nodeName) && kind !== "n") continue; const v = b.dataset.v || 0; this.unlist(b); b.dataset.l = kind; b.dataset.v = v; b.dataset.num = num || this.d.listFor("c", false); b.style.marginLeft = ""; b.style.textIndent = ""; }
  }
  list(kind) { this.edit(() => { const l = this.chosen(); if (l.every(b => b.dataset.l === kind)) l.forEach(b => this.unlist(b)); else this.toList(l, kind); }); }
  level(b, by) { b.dataset.v = Math.max(0, Math.min(8, +(b.dataset.v || 0) + by)); delete b.dataset.by; }
  indent(by) { this.edit(() => { for (const b of this.chosen()) if (b.dataset.l) this.level(b, by); else { const n = Math.max(0, (parseFloat(b.style.marginLeft) || 0) + by * 36); b.style.marginLeft = n ? n + "pt" : ""; } }); }
  tick(b) { this.hold(); const on = !b.dataset.c; if (on) b.dataset.c = "1"; else delete b.dataset.c; b.dataset.num = this.d.listFor("c", on); this.done(); }
  click(e) {
    const b = e.target.closest?.("[data-l=c]"); if (b && this.page.contains(b)) { const r = b.getBoundingClientRect(), pad = parseFloat(getComputedStyle(b).paddingLeft) * (this.scale || 1); if (e.clientX - r.left < pad && e.clientX - r.left > pad - 40) { e.preventDefault(); this.tick(b); return; } }
    const t = e.target.closest?.("img,.fn,.cm,a[href],.x,ins,del"); this.page.querySelectorAll("img.on").forEach(i => i.classList.remove("on")); this.tapped?.(t && this.page.contains(t) ? t : null);
  }

  // ---------------------------------------------------------------------------------- putting things in

  insert(frag) {
    for (const e of [...frag.querySelectorAll("ins,del")].reverse()) if (e.nodeName === "DEL" || e.classList.contains("end")) e.remove(); else e.replaceWith(...e.childNodes); // what's copied comes without its changes
    if (!this.range().collapsed) this.erase(); const l = [...frag.childNodes].filter(n => n.nodeType === 1 || n.data?.trim()), b = this.block(); if (!l.length || !b) return;
    if (l.length === 1 && l[0].matches?.("p:not([data-l])")) { const p = l[0]; if (p.lastChild?.nodeName === "BR") p.lastChild.remove(); const last = p.lastChild; if (!last) return; this.within(b, () => { const r = this.range(); if (b.lastChild?.nodeName === "BR" && !b.textContent) b.lastChild.remove(); r.insertNode((() => { const f = document.createDocumentFragment(); f.append(...p.childNodes); return f; })()); getSelection().collapse(last.parentNode, [...last.parentNode.childNodes].indexOf(last) + 1); }); return; }
    const inCell = !!b.closest("td"), nodes = inCell ? l.flatMap(n => n.nodeName === "TABLE" ? [...n.querySelectorAll(BLOCKS)] : [n]) : l; const r = this.range(), start = this.atStart(b, r.startContainer, r.startOffset); let after = b, tail = null;
    if (!start) { this.split(); tail = this.block(); after = tail.previousElementSibling; } else { tail = b; after = null; }
    if (this.by) for (const n of nodes) for (const p of n.matches(BLOCKS) ? [n] : n.querySelectorAll(BLOCKS)) { add(p, this.by); if (p === n) mark(p, "ins", this.by); }
    for (const n of nodes) { if (after) after.after(n); else tail.before(n); after = n; }
    if (tail && !tail.textContent && !tail.querySelector("img") && nodes.at(-1).nodeName !== "TABLE" && !tail.dataset.keep) { if (this.by && nodes.at(-1).matches(BLOCKS)) { ending(nodes.at(-1))?.remove(); const e = ending(tail); if (e) nodes.at(-1).append(e); } tail.remove(); } const end = nodes.at(-1); if (end.matches(BLOCKS)) this.caretEnd(end); else if (tail?.isConnected) this.caret(tail);
  }
  copy(e) { const r = this.range(); if (!r || r.collapsed) return false; e.preventDefault(); const f = r.cloneContents(), box = el("div", f); const t = this.token = Math.random().toString(36).slice(2); const a = this.blockOf(r.startContainer), one = a && a === this.blockOf(r.endContainer); if (one) { const p = a.cloneNode(false); this.unlist(p); p.append(...box.childNodes); box.append(p); } this.clip = box.innerHTML; const pub = box.cloneNode(true); for (const x of pub.querySelectorAll(".m,.cm")) x.remove(); e.clipboardData.setData("text/html", `<meta charset="utf-8"><!--quill:${t}-->` + pub.innerHTML); e.clipboardData.setData("text/plain", box.querySelector(".eq") ? toText(this.d, box.cloneNode(true)).replace(/\n$/, "") : getSelection().toString()); return true; }
  async paste(c) {
    const html = c.getData("text/html"), text = c.getData("text/plain"), pics = [...c.files || []].filter(f => /^image\//.test(f.type));
    if (!html && !text && pics.length) { for (const f of pics) await this.addPicture(new Uint8Array(await f.arrayBuffer())); return; }
    if (!html && !text) return;
    this.edit(() => { const mine = html && this.clip && html.includes("quill:" + this.token); let f; if (mine) { f = document.createElement("template"); f.innerHTML = this.clip; f = f.content; for (const x of f.querySelectorAll("[data-i]")) delete x.dataset.i; } else f = html ? fromHtml(this.d, html) : fromText(this.d, text); this.insert(f); }); this.show();
  }
  async addPicture(bytes, alt = "") {
    const type = await import("./docx.js").then(m => m.sniff(bytes)); let b = bytes; if (!type || type === "image/svg+xml") throw new Error("That isn't a picture EDX Quill can use.");
    const url = URL.createObjectURL(new Blob([bytes], { type })), i = new Image(); i.src = url; await i.decode(); let w = i.naturalWidth, h = i.naturalHeight;
    if (!/png|jpeg|gif/.test(type) || turned(bytes) || w * h > 12e6) { const k = Math.min(1, 3000 / Math.max(w, h)), c = el("canvas"); c.width = w * k; c.height = h * k; c.getContext("2d").drawImage(i, 0, 0, c.width, c.height); b = await drawn(c, type === "image/jpeg" ? "image/jpeg" : "image/png"); } URL.revokeObjectURL(url);
    const s = this.d.setup(), most = Math.max(100, (s.w - s.left - s.right) / 15), k = Math.min(1, most / w); w = Math.round(w * k); h = Math.round(h * k);
    this.edit(() => { if (!this.range().collapsed) this.erase(); const p = picture(this.d, b, w, h, alt); const at = this.block(); this.within(at, () => { if (at && !at.textContent && at.lastChild?.nodeName === "BR") at.lastChild.remove(); this.range().insertNode(p); getSelection().collapse(p.parentNode, [...p.parentNode.childNodes].indexOf(p) + 1); }); });
  }
  pageBreak() { this.edit(() => { this.split(); this.block()?.classList.add("newpage"); }); }
  link(href, text) { this.edit(() => { const r = this.range(), e = r.startContainer.nodeType === 1 ? r.startContainer : r.startContainer.parentElement, old = e.closest("a"); if (old) { if (href) { old.setAttribute("href", href); if (text && text !== old.textContent) old.textContent = text; } else old.replaceWith(...old.childNodes); return; } if (!href) return; if (r.collapsed || text && text !== r.toString()) { if (!r.collapsed) this.erase(); const a = el("a", text || href); a.setAttribute("href", href); this.range().insertNode(a); getSelection().collapse(a.parentNode, [...a.parentNode.childNodes].indexOf(a) + 1); } else document.execCommand("createLink", false, href); }); }
  /** Puts in an equation, or a new one where `old` was. */
  equation(mark, old) {
    this.edit(() => {
      if (!old && !this.range().collapsed) this.erase(); const at = old ? old.closest(BLOCKS) : this.block();
      this.within(at, () => { if (old) old.replaceWith(mark); else { if (at && !at.textContent && at.lastChild?.nodeName === "BR") at.lastChild.remove(); this.range().insertNode(mark); } getSelection().collapse(mark.parentNode, [...mark.parentNode.childNodes].indexOf(mark) + 1); });
    });
  }
  note(s) { this.edit(() => { const r = this.range(); r.collapse(false); const e = el("span"); e.className = "fn"; e.contentEditable = "false"; e.dataset.fn = this.d.addNote(s); const b = this.block(); this.within(b, () => { if (b?.lastChild?.nodeName === "BR" && !b.textContent) b.lastChild.remove(); r.insertNode(e); getSelection().collapse(e.parentNode, [...e.parentNode.childNodes].indexOf(e) + 1); }); }); }
  comment(s, by) { this.edit(() => { let r = this.range(); if (r.collapsed || this.spans(r)) { const b = this.block(); r = document.createRange(); r.selectNodeContents(b); if (b.lastChild?.nodeName === "BR") r.setEndBefore(b.lastChild); } const id = this.d.addComment(s, by), a = el("span"), z = el("span", "💬"); a.className = "m"; a.dataset.cs = id; z.className = "cm"; z.dataset.cm = id; a.contentEditable = z.contentEditable = "false"; const e = r.cloneRange(); e.collapse(false); e.insertNode(z); r.collapse(true); r.insertNode(a); }); }
  contents() { const h = [...this.page.querySelectorAll(BLOCKS)].map(b => ({ level: +(/^h([1-3])$/.exec(this.d.styles.get(b.dataset.s)?.kind || "")?.[1] || 0), text: b.textContent.trim() })).filter(x => x.level && x.text); if (!h.length) return false; this.edit(() => { const b = this.block(), c = this.d.contents(h); (b.closest("table") || b).before(c); }); return true; }

  // ----------------------------------------------------------------------------------------------- tables

  table(rows, cols) { this.edit(() => { if (!this.range().collapsed) getSelection().collapseToEnd(); if (this.cell()) getSelection().collapse(this.cell().closest("table").nextElementSibling || this.page.lastElementChild, 0); const t = el("table"), b = el("tbody"); t.append(b); for (let y = 0; y < rows; y++) { const r = el("tr"); if (!y) r.className = "head"; for (let x = 0; x < cols; x++) { const c = el("td", this.d.newPara()); if (!y) c.style.backgroundColor = "#f6ecee"; r.append(c); } b.append(r); } const at = this.block(); if (at.textContent || at.querySelector("img")) at.after(t); else at.before(t); if (t.nextElementSibling === null) t.after(this.d.newPara()); this.caret(t.querySelector("p")); }); this.show(); }
  tab(by) { const c = [...this.cell().closest("table").querySelectorAll("td")], i = c.indexOf(this.cell()) + by; if (i < 0) return; if (i >= c.length) { this.row(1); return; } this.caretEnd([...c[i].querySelectorAll(BLOCKS)].at(-1)); this.show(); }
  fresh(like) { const c = el("td", this.d.newPara()); if (like?.style.backgroundColor) c.style.backgroundColor = like.style.backgroundColor; return c; }
  row(where) { this.edit(() => { const c = this.cell(), t = c.closest("table"), g = grid(t), y0 = c.parentNode.rowIndex, y = where > 0 ? y0 + c.rowSpan - 1 : y0, r = el("tr"), n = Math.max(...g.map(x => x.length)); for (let x = 0; x < n; x++) { const m = g[y][x], o = g[y + where]?.[x]; if (m && o && m.td === o.td) { if (x === m.x) m.td.rowSpan++; continue; } if (m && m.x !== x) { r.lastChild && (r.lastChild.colSpan = r.lastChild.colSpan); } r.append(this.fresh(m?.td)); } const at = t.rows[y]; if (where > 0) at.after(r); else at.before(r); if (r.cells[0]) this.caret(r.cells[Math.min(c.cellIndex, r.cells.length - 1)].firstChild); }); this.show(); }
  column(where) { this.edit(() => { const c = this.cell(), t = c.closest("table"), g = grid(t), m = g[c.parentNode.rowIndex].find(q => q?.td === c), x = where > 0 ? m.x + c.colSpan : m.x; for (let y = 0; y < g.length; y++) { const l = g[y][x - 1], r = g[y][x]; if (l && r && l.td === r.td) { if (l.y === y) l.td.colSpan++; continue; } const n = this.fresh(null); if (t.rows[y].classList.contains("head") && l) n.style.backgroundColor = l.td.style.backgroundColor; let after = null; for (const q of t.rows[y].cells) { const p = g[y].findIndex(k => k?.td === q); if (p < x) after = q; } if (after) after.after(n); else t.rows[y].prepend(n); } t.querySelector("colgroup")?.remove(); }); }
  dropRow() { this.edit(() => { const c = this.cell(), t = c.closest("table"), g = grid(t), y = c.parentNode.rowIndex, r = t.rows[y]; if (t.rows.length < 2) { this.dropTable(true); return; } for (const m of new Set(g[y].filter(Boolean).map(q => q.td))) if (m.rowSpan > 1) { m.rowSpan--; if (m.parentNode === r && t.rows[y + 1]) { const x = g[y].findIndex(q => q?.td === m); let after = null; for (const q of t.rows[y + 1].cells) if (g[y + 1].findIndex(k => k?.td === q) < x) after = q; if (after) after.after(m); else t.rows[y + 1].prepend(m); } } r.remove(); this.caret(t.rows[Math.min(y, t.rows.length - 1)].querySelector(BLOCKS) || t.querySelector(BLOCKS)); }); }
  dropColumn() { this.edit(() => { const c = this.cell(), t = c.closest("table"), g = grid(t), x = g[c.parentNode.rowIndex].findIndex(q => q?.td === c); if (Math.max(...g.map(r => r.length)) < 2) { this.dropTable(true); return; } for (const m of new Set(g.map(r => r[x]?.td).filter(Boolean))) if (m.colSpan > 1) m.colSpan--; else m.remove(); for (const r of [...t.rows]) if (!r.cells.length) r.remove(); t.querySelector("colgroup")?.remove(); this.caret(t.querySelector(BLOCKS)); }); }
  dropTable(held) { const go = () => { const t = this.cell().closest("table"), n = t.nextElementSibling || this.d.newPara(); if (!n.isConnected) t.after(n); t.remove(); this.caret(n.matches(BLOCKS) ? n : n.querySelector(BLOCKS)); }; if (held) go(); else this.edit(go); }
  header() { this.edit(() => { const r = this.cell().closest("table").rows[0], on = r.classList.toggle("head"); for (const c of r.cells) if (on ? !c.style.backgroundColor : hex(c.style.backgroundColor) === "#f6ecee") c.style.backgroundColor = on ? "#f6ecee" : ""; }); }
  shade(c) { this.edit(() => { const r = this.range(), l = [...this.cell().closest("table").querySelectorAll("td")].filter(x => r.intersectsNode(x)); for (const x of l.length ? l : [this.cell()]) x.style.backgroundColor = c || ""; }); }
  merge() { this.edit(() => { const c = this.cell(), t = c.closest("table"), g = grid(t), y = c.parentNode.rowIndex, x = g[y].findIndex(q => q?.td === c), r = this.range(), e = (r.endContainer.nodeType === 1 ? r.endContainer : r.endContainer.parentElement).closest("td"); let x2 = x + c.colSpan, y2 = y + c.rowSpan - 1; if (e && e !== c && t.contains(e)) { const ey = e.parentNode.rowIndex, ex = g[ey].findIndex(q => q?.td === e); x2 = Math.max(ex + e.colSpan - 1, x); y2 = Math.max(ey + e.rowSpan - 1, y); } if (!g[y][x2]) return; const all = new Set(); for (let j = y; j <= y2; j++) for (let i = x; i <= x2; i++) if (g[j]?.[i]) all.add(g[j][i].td); for (const m of all) { const q = g.flat().find(k => k?.td === m); if (q.x < x || q.y < y || q.x + m.colSpan - 1 > x2 || q.y + m.rowSpan - 1 > y2) { this.trouble?.("Those cells don't make a rectangle, so they can't be merged."); return; } } for (const m of all) if (m !== c) { if (m.textContent.trim() || m.querySelector("img")) c.append(...m.childNodes); m.remove(); } c.colSpan = x2 - x + 1; c.rowSpan = y2 - y + 1; if (!c.firstElementChild.textContent && c.children.length > 1 && !c.firstElementChild.querySelector("img")) c.firstElementChild.remove(); this.caretEnd(c.lastElementChild); }); }
  unmerge() { this.edit(() => { const c = this.cell(), t = c.closest("table"), g = grid(t), y = c.parentNode.rowIndex, x = g[y].findIndex(q => q?.td === c), w = c.colSpan, h = c.rowSpan; c.colSpan = 1; c.rowSpan = 1; for (let j = y; j < y + h; j++) { let after = j === y ? c : null; if (!after) for (const q of t.rows[j].cells) if (g[j].findIndex(k => k?.td === q) < x) after = q; for (let i = 0; i < w; i++) { if (j === y && i === 0) continue; const n = this.fresh(c); if (after) after.after(n); else t.rows[j].prepend(n); after = n; } } }); }

  // ------------------------------------------------------------------------------------------------- find

  find(q, exact) {
    this.hits = []; if (!q) return 0; const fold = s => exact ? s : s.toLowerCase(), want = fold(q);
    for (const b of this.page.querySelectorAll(BLOCKS)) { const w = document.createTreeWalker(b, 4, n => n.parentElement.closest("[contenteditable=false],del") ? 2 : 1), l = []; let s = ""; while (w.nextNode()) { l.push([w.currentNode, s.length]); s += w.currentNode.data; } const f = fold(s); if (f.length !== s.length) continue; for (let i = f.indexOf(want); i >= 0; i = f.indexOf(want, i + want.length)) { const at = o => { for (let k = l.length - 1; k >= 0; k--) if (l[k][1] < o || l[k][1] === 0 || l[k][1] === o && o === i) return [l[k][0], o - l[k][1]]; }; const r = document.createRange(), a = at(i), z = (() => { for (let k = 0; k < l.length; k++) if (i + q.length <= l[k][1] + l[k][0].data.length) return [l[k][0], i + q.length - l[k][1]]; })(); if (!a || !z) continue; r.setStart(...a); r.setEnd(...z); if (a[0] !== z[0] && r.cloneContents().querySelector("img,.x,.fn,.pb,br")) continue; this.hits.push(r); } }
    if (window.Highlight && CSS.highlights) CSS.highlights.set("find", new Highlight(...this.hits)); return this.hits.length;
  }
  hit(i) { const r = this.hits[i]; if (!r) return; if (window.Highlight && CSS.highlights) CSS.highlights.set("here", new Highlight(r)); else { const s = getSelection(); s.removeAllRanges(); s.addRange(r); } const q = r.getBoundingClientRect(), v = this.page.closest(".scroll").getBoundingClientRect(); this.page.closest(".scroll").scrollBy({ top: q.top - v.top - v.height / 3, behavior: "smooth" }); }
  unfind() { if (window.CSS?.highlights) { CSS.highlights.delete("find"); CSS.highlights.delete("here"); } }
  /** Puts other words where a find was. */
  swap(r, s) { const b = this.by && this.blockOf(r.startContainer); if (!b) { r.deleteContents(); r.insertNode(document.createTextNode(s)); return; } const t = place(b, r.startContainer, r.startOffset), z = place(b, r.endContainer, r.endOffset), after = strike(b, t, z, this.by), n = el("ins", s); n.dataset.by = this.by; n.dataset.at = new Date().toISOString().slice(0, 16) + ":00Z"; if (s) b.insertBefore(n, after); neaten(b, this.by); }
  replace(i, s) { const r = this.hits[i]; if (!r) return; this.flush(); this.hold(); const n = r.startContainer; this.swap(r, s); n.parentElement?.closest(BLOCKS)?.normalize(); this.tidy(); this.done(); }
  replaceAll(s) { this.flush(); this.hold(); const n = this.hits.length; for (const r of [...this.hits].reverse()) this.swap(r, s); this.page.normalize(); this.tidy(); this.done(); return n; }

  count() { const c = this.page.cloneNode(true); for (const x of c.querySelectorAll(".m,.cm,.pb,.fn,del")) x.remove(); let words = 0, chars = 0; for (const b of c.querySelectorAll(BLOCKS)) { for (const br of b.querySelectorAll("br")) br.replaceWith(" "); const t = b.textContent.trim(); chars += t.length; words += (t.match(/[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]|[^\s\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]+/gu) || []).length; } return { words, chars }; }
  heads() { return [...this.page.querySelectorAll(BLOCKS)].filter(b => /^(h\d|title)$/.test(this.d.styles.get(b.dataset.s)?.kind || "") && b.textContent.trim()); }
}
/** Whether a camera held on its side took it. Word doesn't look, so it's turned before it goes in. */
function turned(b) {
  if (b[0] !== 0xff || b[1] !== 0xd8) return false; const v = new DataView(b.buffer, b.byteOffset, b.byteLength);
  try { for (let i = 2; b[i] === 0xff && b[i + 1] !== 0xda; i += 2 + v.getUint16(i + 2)) if (b[i + 1] === 0xe1 && v.getUint32(i + 4) === 0x45786966) { const t = i + 10, le = b[t] === 0x49, at = t + v.getUint32(t + 4, le); for (let k = 0; k < v.getUint16(at, le); k++) if (v.getUint16(at + 2 + k * 12, le) === 0x112) return v.getUint16(at + 10 + k * 12, le) > 1; } } catch { /* cut short */ } return false;
}
export { BLOCKS };
