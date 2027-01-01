// Tracking what's typed and deleted. Phone keyboards rewrite whole words as they go, so nothing here follows single keys:
// a paragraph is compared with how it was before, and what differs is marked, once the keyboard has let go of the word.
import { Docx } from "./docx.js";

const own = (e, by) => e?.nodeName === "INS" && e.dataset.by === by;
const state = (n, b) => { const e = (n.nodeType === 1 ? n : n.parentElement).closest("ins,del"); return e && b.contains(e) ? e : null; };
const make = (kind, by) => { const e = document.createElement(kind); e.dataset.by = by; e.dataset.at = new Date().toISOString().slice(0, 16) + ":00Z"; return e; };

/** What a paragraph holds, piece by piece: its texts, and the things that count as one letter. */
function pieces(b) {
  const l = []; let n = 0;
  const walk = e => { for (const c of e.childNodes) {
    if (c.nodeType === 3) { if (c.data) { l.push({ n: c, from: n, size: c.data.length }); n += c.data.length; } continue; }
    if (c.nodeType !== 1 || c.classList.contains("end") || c.nodeName === "BR" && filler(b, c)) continue;
    if (c.nodeName === "BR" || c.nodeName === "IMG" || c.contentEditable === "false" || c.getAttribute("contenteditable") === "false") { l.push({ n: c, from: n, size: 1 }); n++; } else walk(c);
  } };
  walk(b); return { l, n };
}
/** The break that only holds an empty line open. */
function filler(b, br) { let n = br; while (n && n !== b) { let s = n.nextSibling; while (s && (s.nodeType === 3 ? !s.data : s.classList?.contains("end"))) s = s.nextSibling; if (s) return false; n = n.parentNode; } return true; }
const keys = (b, p) => { const k = []; for (const x of p.l) { const s = state(x.n, b), m = s ? s.nodeName === "INS" ? "+" : "-" : ""; if (x.n.nodeType === 3) for (const c of x.n.data.split("")) k.push(m + (c === "\u00a0" ? " " : c)); else k.push(m + "<" + x.n.nodeName + (x.n.dataset.x || x.n.dataset.m || x.n.dataset.fn || x.n.dataset.cm || x.n.dataset.cs || "")); } return k; };

/** How many letters of a paragraph are before a place in it. */
function count(b, p, n, o) {
  const r = document.createRange(); r.setStart(b, 0); try { r.setEnd(n, o); } catch { return p.n; }
  let c = 0; for (const x of p.l) { if (x.n === n) return x.from + Math.min(o, x.size); const at = x.n.nodeType === 3 ? [x.n, x.size] : [x.n.parentNode, [...x.n.parentNode.childNodes].indexOf(x.n) + 1]; if (r.comparePoint(...at) <= 0) c = x.from + x.size; else break; } return c;
}
/** Cuts a paragraph in two at a letter, through any bold or links there. Gives the piece after the cut, or null at the end. */
function cut(b, i) {
  const p = pieces(b); let x = p.l.find(q => i >= q.from && i < q.from + q.size), n, o;
  if (x) { n = x.n.nodeType === 3 ? x.n : x.n.parentNode; o = x.n.nodeType === 3 ? i - x.from : [...n.childNodes].indexOf(x.n); } else { x = p.l.at(-1); if (!x) return b.firstChild; let t = x.n; while (t.parentNode !== b) t = t.parentNode; return t.nextSibling; }
  if (n === b) return b.childNodes[o] || null; let top = n; while (top.parentNode !== b) top = top.parentNode;
  const r = document.createRange(); r.setStart(b, [...b.childNodes].indexOf(top)); r.setEnd(n, o); if (!r.toString() && !pieces(r.cloneContents()).n) return top;
  const t = document.createRange(); t.setStart(n, o); t.setEndAfter(top); const f = t.extractContents(), first = f.firstChild; top.after(f); return first;
}
/** Neighbouring marks of the same kind by the same person become one, and empty ones go. */
function neaten(b, by) {
  for (const e of [...b.querySelectorAll("ins,del,b,i,u,s,sup,sub,a,font,span")]) if (e.isConnected && !e.classList.contains("end") && e.contentEditable !== "false" && e.getAttribute("contenteditable") !== "false" && !e.textContent && !e.querySelector("img,br,[contenteditable=false]")) e.remove();
  for (const n of [...b.childNodes]) if (n.nodeType === 3 && !n.data) n.remove();
  for (const e of [...b.children]) { const q = e.previousSibling; if (q && q.nodeType === 1 && /^(INS|DEL)$/.test(e.nodeName) && q.nodeName === e.nodeName && e.dataset.by === by && q.dataset.by === by && !q.classList.contains("end") && !e.classList.contains("end")) { q.append(...e.childNodes); e.remove(); } }
}
const caretIn = (n, end) => { let x = n; while (x && x.nodeType === 1 && x.contentEditable !== "false" && x.nodeName !== "IMG" && x.nodeName !== "BR" && x.firstChild) x = end ? x.lastChild : x.firstChild; if (!x) return; if (x.nodeType === 3) getSelection().collapse(x, end ? x.data.length : 0); else getSelection().collapse(x.parentNode, [...x.parentNode.childNodes].indexOf(x) + (end ? 1 : 0)); };
/** Puts the caret at a cut: after what's before it, so that what's typed next goes outside the mark that follows. */
function between(b, ref) {
  if (ref && ref.parentNode !== b) ref = null;
  const q = ref ? ref.previousSibling : b.lastChild; if (q && q.nodeType === 3) { getSelection().collapse(q, q.data.length); return; }
  if (q && q.nodeType === 1 && !/^(INS|DEL|IMG|BR|A)$/.test(q.nodeName) && q.contentEditable !== "false") { caretIn(q, true); return; } getSelection().collapse(b, ref ? [...b.childNodes].indexOf(ref) : b.childNodes.length);
}

/** Marks what's different in a paragraph from how it was. forward: the caret was deleting to its right. */
export function compare(b, was, by, forward) {
  const s = getSelection(), A = pieces(was), B = pieces(b), a = keys(was, A), z = keys(b, B), here = s.rangeCount && b.contains(s.anchorNode) ? count(b, B, s.anchorNode, s.anchorOffset) : null;
  let tail = 0; const most = Math.min(a.length, here === null ? z.length : z.length - here); while (tail < most && tail < z.length && a[a.length - 1 - tail] === z[z.length - 1 - tail]) tail++;
  let head = 0; while (head < a.length - tail && head < z.length - tail && a[head] === z[head]) head++;
  // browsers swap spaces for ones that don't break, next to where something went: those go back to what they were
  const text = (P, i) => { const x = P.l.find(q => i >= q.from && i < q.from + q.size); return x?.n.nodeType === 3 ? [x.n, i - x.from] : null; }, spot = s.rangeCount ? [s.anchorNode, s.anchorOffset] : null; let put = false;
  for (let i = 0; i < z.length; i++) { const j = i < head ? i : i >= z.length - tail ? i - z.length + a.length : -1; if (j < 0 || !/ $/.test(z[i])) continue; const q = text(B, i), o = text(A, j); if (q && o && q[0].data[q[1]] !== o[0].data[o[1]]) { q[0].replaceData(q[1], 1, o[0].data[o[1]]); put = true; } }
  if (put && here !== null) s.collapse(...spot);
  const gone = [a.length - tail, z.length - tail]; if (head === gone[0] && head === gone[1]) return false;
  // what went, as it was: words that were only an addition really go, and ones already marked come back as they were
  const back = []; for (const x of A.l) {
    const from = Math.max(head, x.from), to = Math.min(gone[0], x.from + x.size); if (to <= from) continue; const st = state(x.n, was); if (st?.nodeName === "INS") continue;
    let n = x.n.nodeType === 3 ? document.createTextNode(x.n.data.slice(from - x.from, to - x.from)) : x.n.cloneNode(true);
    for (let e = x.n.parentNode; e !== was; e = e.parentNode) if (!/^(INS|DEL)$/.test(e.nodeName)) { const c = e.cloneNode(false); c.append(n); n = c; }
    const d = st ? st.cloneNode(false) : make("del", by), q = back.at(-1); if (q && q.dataset.by === d.dataset.by && (!st || q.dataset.at === d.dataset.at)) q.append(n); else { d.append(n); back.push(d); }
  }
  const fresh = gone[1] === head ? [] : B.l.filter(x => x.from < gone[1] && x.from + x.size > head); if (!back.length && fresh.every(x => own(state(x.n, b), by))) { const w = s.rangeCount ? [s.anchorNode, s.anchorOffset] : null; neaten(b, by); if (w?.[0].isConnected && b.contains(w[0])) s.collapse(...w); else if (!fresh.length && here !== null) between(b, cut(b, head)); return true; }
  let end = cut(b, gone[1]), ins = null; if (fresh.length) {
    const first = cut(b, head), l = []; for (let n = first; n && n !== end; n = n.nextSibling) l.push(n);
    ins = make("ins", by); b.insertBefore(ins, end); ins.append(...l); for (const m of ins.querySelectorAll("ins,del")) m.replaceWith(...m.childNodes);
  }
  for (const d of back) b.insertBefore(d, ins || end); const mark = document.createTextNode(""), at = ins ? null : forward ? end : back[0] || end;
  if (here !== null) { if (ins) caretIn(ins, true); else between(b, at); }
  const w = here !== null ? [s.anchorNode, s.anchorOffset] : null, kids = w && w[0] === b ? b.childNodes[w[1]] : null, k = w && w[0] === b && !kids; neaten(b, by); mark.remove();
  if (w) { if (w[0] === b) { if (kids?.isConnected) between(b, kids); else if (k) between(b, null); else between(b, back[0]?.isConnected ? back[0] : end); } else if (w[0].isConnected) s.collapse(...w); } return true;
}

/** Marks part of a paragraph as taken out. Gives what comes after it. */
export function strike(b, from, to, by) {
  if (to <= from) return cut(b, to); const end = cut(b, to), first = cut(b, from), l = []; for (let n = first; n && n !== end; n = n.nextSibling) l.push(n); let d = null;
  for (const n of l) { if (n.nodeType === 1 && n.classList.contains("end")) continue; if (n.nodeName === "INS") { n.remove(); d = null; } else if (n.nodeName === "DEL") d = null; else { if (!d) { d = make("del", by); n.before(d); } d.append(n); for (const i of d.querySelectorAll("ins")) i.remove(); for (const i of d.querySelectorAll("del")) i.replaceWith(...i.childNodes); } } return end;
}
export const size = b => pieces(b).n, place = (b, n, o) => count(b, pieces(b), n, o);
export const ending = b => [...b.children].findLast?.(e => e.classList.contains("end")) || [...b.querySelectorAll(":scope > .end")].at(-1) || null;
/** Marks the end of a paragraph as added or taken out. */
export function mark(b, kind, by) { ending(b)?.remove(); const e = make(kind, by); e.className = "end"; e.contentEditable = "false"; if (b.lastChild?.nodeName === "BR" && filler(b, b.lastChild) && size(b)) b.lastChild.remove(); b.append(e); }
/** Everything in a paragraph as one addition: for what's pasted. */
export function add(b, by) { const l = [...b.childNodes].filter(n => !(n.nodeName === "BR" && filler(b, n)) && !n.classList?.contains("end")); if (!l.length) return; const i = make("ins", by); l[0].before(i); i.append(...l); }
export { between, neaten };
