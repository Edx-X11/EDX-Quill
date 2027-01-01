// Word 97–2003 files (.doc, [MS-DOC] inside [MS-CFB]). Reads them only: changes are saved as .docx.
// The text comes through the piece table, its looks from the formatting pages, and the pictures, notes and comments
// from their own tables. A damaged part loses itself, not the document.
import { clean, family } from "./docx.js";
import { para, picture } from "./other.js";

const BROKEN = "This Word document is damaged and couldn't be read.", el = t => document.createElement(t), ansi = new TextDecoder("windows-1252"), wide = new TextDecoder("utf-16le");
const view = b => new DataView(b.buffer, b.byteOffset, b.byteLength), safely = f => { try { return f(); } catch (e) { console.warn("doc:", e.message); return undefined; } };

/** The named streams in an old Office file. Every chain is checked, so a damaged file stops with an error. */
export function streams(b) {
  const v = view(b), size = 1 << v.getUint16(30, true), mini = 1 << v.getUint16(32, true), per = size / 4, no = () => { throw new Error(BROKEN); };
  if (size !== 512 && size !== 4096) no();
  const where = s => { const o = (s + 1) * size; if (s < 0 || o >= b.length) no(); return o; }, int = o => { if (o + 4 > b.length) no(); return v.getInt32(o, true); };
  const list = []; for (let i = 0; i < 109; i++) { const s = int(76 + i * 4); if (s >= 0) list.push(s); }
  for (let s = int(68), n = 0; s >= 0; n++) { if (n > b.length / size) no(); const o = where(s); for (let i = 0; i < per - 1; i++) { const x = int(o + i * 4); if (x >= 0) list.push(x); } s = int(o + (per - 1) * 4); }
  const fat = new Int32Array(list.length * per); list.forEach((s, i) => { const o = where(s); for (let j = 0; j < per; j++) fat[i * per + j] = o + j * 4 + 4 <= b.length ? int(o + j * 4) : -1; });
  const follow = (s, need, next, step, from) => {
    const most = need < 0 ? next.length * step : need, parts = []; let have = 0, n = 0;
    while (s >= 0 && have < most) { if (s >= next.length || n++ > next.length) no(); const p = from(s).subarray(0, Math.min(step, most - have)); parts.push(p); have += p.length; if (!p.length) no(); s = next[s]; }
    if (need >= 0 && have < need) no(); const out = new Uint8Array(have); let at = 0; for (const p of parts) { out.set(p, at); at += p.length; } return out;
  };
  const big = (s, n) => follow(s, n, fat, size, x => b.subarray(where(x))), dir = big(int(48), -1), dv = view(dir), mb = int(64) > 0 ? big(int(60), -1) : new Uint8Array(), mf = new Int32Array(mb.length >> 2), mv = view(mb);
  for (let i = 0; i < mf.length; i++) mf[i] = mv.getInt32(i * 4, true);
  const all = new Map(); let small = new Uint8Array();
  for (let o = 0; o + 128 <= dir.length; o += 128) { const n = dv.getUint16(o + 64, true), t = dir[o + 66], s = dv.getInt32(o + 116, true), z = dv.getUint32(o + 120, true); if (n < 2 || n > 64) continue; const name = wide.decode(dir.subarray(o, o + n - 2)); if (t === 5) small = z ? big(s, z) : small; else if (t === 2 && !all.has(name)) all.set(name, [s, z]); }
  const cut = int(56);
  return { has: n => all.has(n), get: n => { const e = all.get(n); return !e ? null : e[1] < cut ? follow(e[0], e[1], mf, mini, x => small.subarray(x * mini)) : big(e[0], e[1]); } };
}

const INK = [null, "#000000", "#0000ff", "#00ffff", "#00ff00", "#ff00ff", "#ff0000", "#ffff00", "#ffffff", "#000080", "#008080", "#008000", "#800080", "#800000", "#808000", "#808080", "#c0c0c0"];
const MONO = /courier|consol|mono|menlo|lucida console|source code/i;
const rgb = (v, o) => v.getUint8(o + 3) === 0xff ? null : "#" + [0, 1, 2].map(i => v.getUint8(o + i).toString(16).padStart(2, "0")).join("");

/** Fills a document with what an old Word file holds. Gives { body, title, lost }. */
export function fromDoc(d, bytes) {
  const z = streams(bytes), wd = z.get("WordDocument"); if (!wd) throw new Error(z.has("EncryptedPackage") ? "That document has a password. Take it off on a computer first." : z.has("Workbook") || z.has("Book") || z.has("PowerPoint Document") ? "That's a presentation or a spreadsheet. EDX Quill opens text documents." : "That isn't a Word document.");
  const w = view(wd); if (wd.length < 512 || w.getUint16(0, true) !== 0xa5ec) throw new Error("This file is from Word 95 or before, which EDX Quill can't read. Open it in Word or LibreOffice and save it again.");
  const flags = w.getUint16(10, true); if (flags & 0x100) throw new Error("That document has a password. Take it off on a computer first.");
  const tb = z.get(flags & 0x200 ? "1Table" : "0Table"); if (!tb) throw new Error(BROKEN);
  const t = view(tb), data = safely(() => z.get("Data")) || new Uint8Array(), dv = view(data), lost = new Set();
  const lw = 34 + w.getUint16(32, true) * 2 + 2, nl = w.getUint16(lw - 2, true), ft = lw + nl * 4 + 2, nf = w.getUint16(ft - 2, true), count = i => Math.max(0, w.getInt32(lw + i * 4, true));
  if (nf < 34) throw new Error("This file is from Word 95 or before, which EDX Quill can't read. Open it in Word or LibreOffice and save it again.");
  /** Where a table of the file is: [start, length], or nothing. */
  const part = i => { if (i >= nf) return null; const o = w.getInt32(ft + i * 8, true), n = w.getInt32(ft + i * 8 + 4, true); return n > 0 && o >= 0 && o + n <= tb.length ? [o, n] : null; };
  const near = n => Math.max(0, Math.min(chars.length, n));   // a damaged position stays inside the text
  /** A list of positions, each with something of a fixed size. */
  const plc = (i, size) => { const p = part(i); if (!p) return []; const n = Math.floor((p[1] - 4) / (4 + size)), out = []; for (let k = 0; k < n; k++) out.push({ cp: near(t.getInt32(p[0] + k * 4, true)), to: near(t.getInt32(p[0] + k * 4 + 4, true)), at: p[0] + (n + 1) * 4 + k * size }); return out; };

  // ---- the text, and where in the file each character is
  const clx = part(33); if (!clx) throw new Error(BROKEN);
  const total = [3, 4, 5, 6, 7, 8, 9, 10].reduce((n, i) => n + (i < nl ? count(i) : 0), 0) + 1, chars = [], where = [];
  for (let p = clx[0], end = clx[0] + clx[1]; ;) {
    if (p >= end) throw new Error(BROKEN); if (tb[p] === 1) { p += 3 + t.getUint16(p + 1, true); continue; } if (tb[p] !== 2) throw new Error(BROKEN);
    const n = Math.floor((t.getInt32(p + 1, true) - 4) / 12), a = p + 5; if (n < 1 || a + n * 12 + 4 > tb.length) throw new Error(BROKEN);
    for (let i = 0; i < n; i++) {
      const from = t.getInt32(a + i * 4, true), to = Math.min(t.getInt32(a + i * 4 + 4, true), total), raw = t.getInt32(a + (n + 1) * 4 + i * 8 + 2, true), thin = raw & 0x40000000, fc = thin ? (raw & 0x3fffffff) >> 1 : raw & 0x3fffffff; if (from !== chars.length) { if (from < chars.length || from - chars.length > wd.length) break; while (chars.length < from && from < total) { chars.push("\0"); where.push(-1); } }
      const many = Math.min(to - from, thin ? wd.length - fc : wd.length - fc >> 1); if (many <= 0) continue;
      const s = thin ? ansi.decode(wd.subarray(fc, fc + many)) : null; for (let k = 0; k < many; k++) { chars.push(thin ? s[k] : String.fromCharCode(w.getUint16(fc + k * 2, true))); where.push(thin ? fc + k : fc + k * 2); }
    }
    break;
  }
  const main = Math.min(count(3), chars.length), notesAt = count(3), headAt = notesAt + count(4), remarksAt = headAt + count(5) + count(6), endAt = remarksAt + count(7), boxAt = endAt + count(8);

  // ---- property lists
  const props = (v, b, at, end, f) => {
    while (at + 2 <= end) {
      const op = v.getUint16(at, true), kind = op >> 13; at += 2; if (at >= end) break; let n = [1, 1, 2, 4, 2, 2, 0, 3][kind];
      if (kind === 6) { if (op === 0xd608) n = v.getUint16(at, true) + 1; else if (op === 0xc615 && b[at] === 255) { const del = b[at + 1]; n = 2 + del * 4 + 1 + b[at + 2 + del * 4] * 3; } else n = b[at] + 1; }
      if (at + n > end) break; f(op, at, v, b); at += n;
    }
  };
  const paraProps = (v, b, at, end, o, deep) => props(v, b, at, end, (op, a, v, b) => {
    switch (op) {
      case 0x2403: case 0x2461: o.jc = b[a]; break; case 0x2416: o.cell = b[a]; break; case 0x2417: case 0x244c: o.row = b[a]; break; case 0x460b: o.list = v.getUint16(a, true); break; case 0x260a: o.level = b[a]; break; case 0x2407: o.page = b[a]; break;
      case 0x840f: case 0x845e: o.left = v.getInt16(a, true); break; case 0x8411: case 0x8460: o.first = v.getInt16(a, true); break; case 0xa413: o.before = v.getUint16(a, true); break; case 0xa414: o.after = v.getUint16(a, true); break; case 0x6412: if (v.getInt16(a + 2, true)) o.line = v.getInt16(a, true) / 240; break;
      case 0x3404: o.head = b[a]; break;
      case 0xd608: { const n = b[a + 2], e = [], f = []; for (let i = 0; i <= n; i++) e.push(v.getInt16(a + 3 + i * 2, true)); for (let i = 0; i < n; i++) { const q = a + 3 + (n + 1) * 2 + i * 20; f.push(q + 2 <= a + v.getUint16(a, true) + 1 ? v.getUint16(q, true) : 0); } o.edges = e; o.cells = f; break; }
      case 0xd62b: (o.down ||= {})[b[a + 1]] = b[a + 2]; break;
      case 0xd609: o.fill ||= []; for (let i = 0; i < b[a] >> 1; i++) { const s = v.getUint16(a + 1 + i * 2, true), pat = s >> 10; o.fill[i] ??= (pat === 1 ? INK[s & 31] : INK[s >> 5 & 31]) || null; } break;
      case 0xd612: case 0xd616: case 0xd60c: { o.fill ||= []; const from = op === 0xd612 ? 0 : op === 0xd616 ? 22 : 44; for (let i = 0; i < Math.floor(b[a] / 10); i++) { const s = a + 1 + i * 10, pat = v.getUint16(s + 8, true), c = rgb(v, pat === 1 ? s : s + 4); o.fill[from + i] = c; } break; }
      case 0x6645: case 0x6646: if (!deep) { const q = v.getInt32(a, true); if (q >= 0 && q + 2 <= data.length) paraProps(dv, data, q + 2, Math.min(data.length, q + 2 + dv.getUint16(q, true)), o, true); } break;
    }
  });
  const charProps = (at, end, o) => props(w, wd, at, end, (op, a) => {
    const on = wd[a] === 1 || wd[a] === 0x81;
    switch (op) {
      case 0x0835: o.b = on; break; case 0x0836: o.i = on; break; case 0x0837: case 0x2a53: o.s = on; break; case 0x2a3e: o.u = wd[a] > 0; break; case 0x083c: o.hide = on; break; case 0x0800: o.del = on; break; case 0x0801: o.ins = on; break;
      case 0x4804: o.by = w.getUint16(a, true); break; case 0x6805: o.when = w.getUint32(a, true); break; case 0x4863: o.delBy = w.getUint16(a, true); break; case 0x6864: o.delWhen = w.getUint32(a, true); break;
      case 0x4a4f: o.f = w.getUint16(a, true); break; case 0x4a43: o.z = w.getUint16(a, true); break; case 0x2a48: o.v = wd[a] === 1 ? "sup" : wd[a] === 2 ? "sub" : null; break; case 0x2a42: o.c ??= INK[wd[a]] || null; break; case 0x6870: o.c = rgb(w, a); break; case 0x2a0c: o.h = INK[wd[a]] || null; break;
      case 0xca71: { const pat = w.getUint16(a + 9, true); if (!o.h) o.h = rgb(w, pat === 1 ? a + 1 : a + 5); break; }
      case 0x6a03: o.pic = w.getInt32(a, true); break; case 0x0806: o.data = on; break;
    }
  });
  const pages = (i, each) => { const out = [], p = part(i); if (!p) return out; const n = Math.floor((p[1] - 4) / 8); for (let k = 0; k < n; k++) safely(() => { const g = (t.getInt32(p[0] + (n + 1) * 4 + k * 4, true) & 0x3fffff) * 512, m = wd[g + 511]; if (g + 512 > wd.length) return; for (let r = 0; r < m; r++) out.push({ from: w.getInt32(g + r * 4, true), to: w.getInt32(g + r * 4 + 4, true), ...each(g, m, r) }); }); return out.sort((a, b) => a.from - b.from); };
  const looks = pages(12, (g, m, r) => { const o = {}, q = wd[g + (m + 1) * 4 + r] * 2; if (q) charProps(g + q + 1, g + q + 1 + wd[g + q], o); o.key = JSON.stringify(o); return o; });
  const paras = pages(13, (g, m, r) => { const o = { st: 0 }, q = wd[g + (m + 1) * 4 + r * 13] * 2; if (q) { let a = g + q, n = wd[a] * 2 - 1; a++; if (n < 0) { n = wd[a] * 2; a++; } o.st = w.getUint16(a, true); paraProps(w, wd, a + 2, a + n, o); } return o; });
  const find = (l, fc) => { let lo = 0, hi = l.length - 1; while (lo <= hi) { const m = lo + hi >> 1, r = l[m]; if (fc < r.from) hi = m - 1; else if (fc >= r.to) lo = m + 1; else return r; } return null; };

  // ---- styles, fonts, lists, and who changed what
  const kinds = new Map(), fonts = [], lists = new Map(), people = strings(51);
  function strings(i) { const p = part(i), out = []; if (p) safely(() => { let a = p[0]; if (t.getUint16(a, true) !== 0xffff) return; const n = t.getUint16(a + 2, true); a += 6; for (let k = 0; k < n; k++) { const c = t.getUint16(a, true); out.push(wide.decode(tb.subarray(a + 2, a + 2 + c * 2))); a += 2 + c * 2; } }); return out; }
  { const p = part(1); if (p) safely(() => {
    const head = p[0] + 2, n = t.getUint16(head, true), base = t.getUint16(head + 2, true); let a = head + t.getUint16(p[0], true);
    for (let i = 0; i < n && a + 2 <= p[0] + p[1]; i++) {
      const size = t.getUint16(a, true), s = a + 2; a = s + size; if (!size) continue; const id = t.getUint16(s, true) & 0xfff, c = s + base + 2 <= a ? t.getUint16(s + base, true) : 0, name = wide.decode(tb.subarray(s + base + 2, Math.min(a, s + base + 2 + c * 2))).toLowerCase().replace(/ /g, "");
      const k = id >= 1 && id <= 9 ? "h" + Math.min(6, id) : id === 62 || name === "title" ? "title" : id === 74 || name === "subtitle" ? "subtitle" : /^(intense)?quot/.test(name) ? "quote" : /^(code|htmlpreformatted|sourcecode|plaintext|preformattedtext)$/.test(name) ? "code" : /^heading([1-6])$/.test(name) ? "h" + name.slice(7) : /^list(bullet|number)/.test(name) ? "-" + name[4] + (+(/\d$/.exec(name)?.[0] || 1) - 1) : null; if (k) kinds.set(i, k[0] === "h" && d.styleFor(k) === d.normal ? "h3" : k);
    }
  }); }
  { const p = part(15); if (p) safely(() => { const n = t.getUint16(p[0], true); let a = p[0] + 4; for (let i = 0; i < n && a < p[0] + p[1]; i++) { const size = tb[a] + 1, s = wide.decode(tb.subarray(a + 40, a + size)); fonts.push(s.split("\0")[0]); a += size; } }); }
  { const a = part(73), b = part(74); if (a && b) safely(() => {
    const n = t.getUint16(a[0], true), ids = [], how = new Map(); let q = a[0] + 2 + n * 28;
    for (let i = 0; i < n; i++) { const o = a[0] + 2 + i * 28; ids.push([t.getInt32(o, true), tb[o + 26] & 1 ? 1 : 9]); }
    for (const [id, levels] of ids) { const l = []; for (let k = 0; k < levels; k++) { const nfc = tb[q + 4]; l.push(nfc !== 23 && nfc !== 255 ? "n" : "b"); q += 28 + tb[q + 24] + tb[q + 25]; q += 2 + t.getUint16(q, true) * 2; } how.set(id, l); }
    for (let i = 0, m = Math.min(1e4, t.getInt32(b[0], true)); i < m; i++) { const o = b[0] + 4 + i * 16, id = t.getInt32(o, true); lists.set(i + 1, { l: how.get(id), key: tb[o + 12] ? "o" + i : "l" + id }); };
  }); }

  // ---- pictures: in the line from the Data stream, and floating ones from the drawing table
  const blip = (b, v, o) => { if (o < 0 || o + 8 > b.length) return null; const type = v.getUint16(o + 2, true), n = v.getUint32(o + 4, true), end = Math.min(b.length, o + 8 + n); if (type < 0xf01a || type > 0xf117) return null; for (let k = o + 8 + 16; k < Math.min(end, o + 60); k++) if (b[k] === 0x89 && b[k + 1] === 0x50 && b[k + 2] === 0x4e || b[k] === 0xff && b[k + 1] === 0xd8 && b[k + 2] === 0xff || b[k] === 0x47 && b[k + 1] === 0x49 && b[k + 2] === 0x46 && b[k + 3] === 0x38) return b.slice(k, end); return null; };
  const entry = (b, v, o) => { const inside = blip(b, v, o + 8 + 36 + b[o + 8 + 33]); if (inside) return inside; const q = v.getInt32(o + 8 + 28, true); return q > 0 ? blip(wd, w, q) : null; };
  const inlinePic = o => safely(() => {
    if (o < 0 || o + 68 > data.length) return null; const end = Math.min(data.length, o + dv.getInt32(o, true)), mm = dv.getInt16(o + 6, true), wide = dv.getInt16(o + 28, true) * dv.getUint16(o + 32, true) / 1000, high = dv.getInt16(o + 30, true) * dv.getUint16(o + 34, true) / 1000; let a = o + dv.getUint16(o + 4, true), pic = null; if (mm === 0x66) a += 1 + data[a];
    while (a + 8 <= end && !pic) { const type = dv.getUint16(a + 2, true); pic = type === 0xf007 ? entry(data, dv, a) : type >= 0xf01a && type <= 0xf117 ? blip(data, dv, a) : null; a += 8 + dv.getUint32(a + 4, true); }
    if (!pic) { lost.add("drawings"); return null; } return picture(d, pic, wide / 15, high / 15);
  });
  const shapes = new Map(), store = [];
  { const p = part(50); if (p) safely(() => {
    const walk = (a, end, sp) => { while (a + 8 <= end) { const inst = t.getUint16(a, true), type = t.getUint16(a + 2, true), n = t.getUint32(a + 4, true), q = a + 8, e = Math.min(end, q + n); if (type === 0xf007) store.push(a); else if (type === 0xf004) { const s = {}; walk(q, e, s); if (s.id) shapes.set(s.id, s); } else if (type === 0xf00a && sp) sp.id = t.getInt32(q, true); else if (type === 0xf00b && sp) { for (let k = 0; k < inst >> 4; k++) if ((t.getUint16(q + k * 6, true) & 0x3fff) === 0x104) sp.pic = t.getInt32(q + k * 6 + 2, true); } else if ((inst & 15) === 15) walk(q, e, sp); a = q + n; } };
    const end = p[0] + p[1]; let a = p[0]; const first = a + 8 + t.getUint32(a + 4, true); walk(a, first); for (a = first; a + 9 <= end;) { const e = a + 9 + t.getUint32(a + 5, true); walk(a + 1, Math.min(end, e)); a = e; }
  }); }
  const anchors = new Map(); for (const a of plc(40, 26)) safely(() => anchors.set(a.cp, { id: t.getInt32(a.at, true), w: (t.getInt32(a.at + 12, true) - t.getInt32(a.at + 4, true)) / 15, h: (t.getInt32(a.at + 16, true) - t.getInt32(a.at + 8, true)) / 15 }));
  const boxes = new Map(); for (const a of plc(56, 22)) safely(() => { const id = t.getInt32(a.at + 14, true); if (id && a.to > a.cp) boxes.set(id, [boxAt + a.cp, boxAt + a.to]); });

  // ---- notes and comments, by where they're mentioned
  const words = (a, b) => { let s = "", depth = []; for (let i = a; i < Math.min(b, chars.length); i++) { const c = chars[i]; if (c === "\x13") depth.push(1); else if (c === "\x14") depth[depth.length - 1] = 0; else if (c === "\x15") depth.pop(); else if (depth.some(Boolean)) continue; else if (c === "\r" || c === "\v") s += "\n"; else if (c === "\t" || c >= " ") s += c === "\x1e" ? "-" : c; } return s.replace(/^\s+|\s+$/g, ""); };
  const mention = new Map();
  for (const [r, x, size, base] of [[2, 3, 2, notesAt], [46, 47, 2, endAt]]) { const txt = plc(x, 0); plc(r, size).forEach((a, i) => { if (txt[i]) mention.set(a.cp, () => { const s = el("span"); s.className = "fn"; s.contentEditable = "false"; s.dataset.fn = d.addNote(words(base + txt[i].cp, base + txt[i].to)); return s; }); }); }
  { const txt = plc(5, 0), who = []; const p = part(36); if (p) safely(() => { for (let a = p[0]; a + 2 <= p[0] + p[1];) { const n = t.getUint16(a, true); who.push(wide.decode(tb.subarray(a + 2, a + 2 + n * 2))); a += 2 + n * 2; } });
    plc(4, 30).forEach((a, i) => { if (txt[i]) mention.set(a.cp, p => { const id = d.addComment(words(remarksAt + txt[i].cp, remarksAt + txt[i].to), who[t.getInt16(a.at + 20, true)] || ""), m = el("span"), s = el("span"); m.className = "m"; m.dataset.cs = id; s.className = "cm"; s.dataset.cm = id; s.textContent = "💬"; m.contentEditable = s.contentEditable = "false"; p.prepend(m); return s; }); }); }

  // ---- the page
  const day = n => { if (!n) return ""; const p = x => String(x).padStart(2, "0"); return `${1900 + (n >>> 20 & 511)}-${p(n >>> 16 & 15)}-${p(n >>> 11 & 31)}T${p(n >>> 6 & 31)}:${p(n & 63)}:00Z`; };
  const nums = new Map(), story = (from, to) => {
    const out = document.createDocumentFragment(), fields = []; let rows = [], row = [], cell = [], inl = document.createDocumentFragment(), buf = "", look = null, link = null, page = false, after = [];
    const wrap = (n, o, head) => {
      let top = null, at = null; const into = e => { if (at) at.append(e); else top = e; at = e; };
      if (o?.del || o?.ins) { const e = el(o.del ? "del" : "ins"); e.dataset.by = people[o.del ? o.delBy ?? o.by : o.by] || ""; e.dataset.at = day(o.del ? o.delWhen ?? o.when : o.when); into(e); }
      if (link) { const a = el("a"); a.setAttribute("href", link); into(a); } if (o?.b && !head) into(el("b")); if (o?.i) into(el("i")); if (o?.u && !link) into(el("u")); if (o?.s) into(el("s")); if (o?.v) into(el(o.v));
      const f = o?.f === undefined ? "" : fonts[o.f] || "", c = link ? null : o?.c; if (o && (c || o.h || o.z || f)) { const s = el("span"); if (c && c !== "#000000") s.style.color = c; if (o.h) s.style.backgroundColor = o.h; if (o.z) s.style.fontSize = o.z / 2 + "pt"; if (f) { s.dataset.f = f; s.style.fontFamily = family(f); } if (s.getAttribute("style")) into(s); }
      if (at) at.append(n); return top || n;
    };
    const flush = () => { if (buf) inl.append(wrap(document.createTextNode(clean(buf)), look)); buf = ""; };
    const table = () => {
      if (row.length) rows.push({ cells: row, o: {} }); row = []; if (!rows.length) return; const e = el("table"), b = el("tbody"), edges = []; e.append(b);
      for (const r of rows) for (const x of r.o.edges || []) if (!edges.some(q => Math.abs(q - x) < 30)) edges.push(x); edges.sort((p, q) => p - q);
      const col = x => edges.findIndex(q => Math.abs(q - x) < 30), open = new Map();
      for (const r of rows) {
        const tr = el("tr"); if (r.o.head) tr.className = "head"; let last = null;
        r.cells.forEach((c, i) => {
          const a = r.o.edges && i + 1 < r.o.edges.length ? col(r.o.edges[i]) : -1, z = a < 0 ? -1 : col(r.o.edges[i + 1]), f = r.o.cells?.[i] || 0, span = a < 0 ? 1 : Math.max(1, z - a), down = r.o.down?.[i] ?? (f & 0x40 ? 3 : f & 0x20 ? 1 : 0);
          if ((f & 3) === 2 && last && !c.some(p => p.textContent)) { last.colSpan += span; return; }
          const up = open.get(a); if (down === 1 && up && up.colSpan === span && !c.some(p => p.textContent.trim())) { up.rowSpan++; last = null; return; }
          const td = el("td"); if (span > 1) td.colSpan = span; if (r.o.fill?.[i]) td.style.backgroundColor = r.o.fill[i]; td.append(...c); if (!td.children.length) td.append(d.newPara()); tr.append(td); last = td; if (a >= 0) { open.delete(a); if (down === 3) open.set(a, td); }
        });
        for (let k = tr.cells.length ? 0 : 1; k < 1; k++) b.append(tr);
      }
      if (edges.length > 2) { const g = el("colgroup"), all = edges.at(-1) - edges[0]; for (let i = 1; i < edges.length; i++) { const c = el("col"); c.style.width = Math.round((edges[i] - edges[i - 1]) / all * 1e4) / 100 + "%"; g.append(c); } e.prepend(g); }
      rows = []; if (b.children.length) out.append(e);
    };
    const finish = o => {
      flush(); let k = kinds.get(o.st) || "p", list = null; const sl = k[0] === "-" ? k[1] : null, sv = sl ? +k[2] : 0; if (sl) k = "p";
      if (k[0] !== "h" && (sl || o.list > 0 && o.list < 0x7ff)) { const lv = Math.min(8, o.level || sv), q = lists.get(o.list), kind = q?.l?.[Math.min(o.level || 0, q.l.length - 1)] || sl || "b", key = (q?.key || sl) + kind; if (!nums.has(key)) nums.set(key, d.listFor(kind)); list = { list: kind, level: lv, num: nums.get(key) }; }
      const p = para(d, k, { ...list, align: [null, "center", "right", "justify", "justify", "justify"][o.jc] || null }), pt = x => Math.round(x / 2) / 10 + "pt"; if (k[0] === "h") for (const b of [...inl.querySelectorAll("b")]) b.replaceWith(...b.childNodes);
      if (!list && !o.cell) { if (o.left) p.style.marginLeft = pt(o.left); if (o.first) p.style.textIndent = pt(o.first); } if (o.before !== undefined) p.style.marginTop = pt(o.before); if (o.after !== undefined) p.style.marginBottom = pt(o.after); if (o.line > 0.4 && o.line < 10 && o.line !== 1) p.style.lineHeight = String(Math.round(o.line * 120) / 100);
      if (page || o.page) p.classList.add("newpage"); page = false; p.append(inl); inl = document.createDocumentFragment(); for (const m of [...p.querySelectorAll("[data-ask]")]) m.replaceWith(mention.get(+m.dataset.ask)(p)); if (!p.firstChild || p.lastChild.nodeName === "BR") p.append(el("br")); return p;
    };
    const extras = to => { for (const id of after) { const b = boxes.get(id); boxes.delete(id); if (b) { lost.add("text boxes"); to(story(...b)); } } after = []; };
    for (let i = from; i < to; i++) {
      const c = chars[i], fc = where[i];
      if (c === "\x13") { flush(); fields.push({ say: "", hide: true, was: link }); continue; }
      if (c === "\x14") { flush(); const f = fields.at(-1); if (f) { f.hide = false; const m = /HYPERLINK\s+(?:\\[a-z]\s+)*"([^"]+)"/i.exec(f.say); if (m && /^(https?:|mailto:|tel:)/i.test(m[1])) link = m[1]; } continue; }
      if (c === "\x15") { flush(); const f = fields.pop(); if (f) link = f.was; continue; }
      const hidden = fields.some(f => f.hide); if (hidden && c !== "\r" && c !== "\x07") { fields.at(-1).say += c; continue; }
      if (c === "\r" || c === "\x07" || c === "\f") {
        const o = find(paras, fc) || { st: 0 }, inside = c === "\x07" || o.cell;
        if (inside) {
          if (c === "\x07" && (o.row || !find(paras, fc) && !cell.length && !inl.childNodes.length && !buf && row.length)) { flush(); inl = document.createDocumentFragment(); if (row.length) rows.push({ cells: row, o }); row = []; cell = []; continue; }
          cell.push(finish(o)); extras(f => cell.push(...f.children)); if (c === "\x07") { row.push(cell); cell = []; } continue;
        }
        table(); const empty = c === "\f" && !buf && !inl.childNodes.length; if (!empty || i + 1 >= to) out.append(finish(o)); extras(f => out.append(f)); if (c === "\f" && i + 1 < to) page = true; continue;
      }
      const o = find(looks, fc), key = o?.key || "{}"; if (key !== (look?.key || "{}")) { flush(); look = o; }
      if (mention.has(i) && from === 0) { flush(); const s = el("span"); s.dataset.ask = i; inl.append(s); if (c < " ") continue; }
      if (o?.hide) { lost.add("hidden text"); continue; }
      if (c === "\v") { flush(); inl.append(el("br")); continue; }
      if (c === "\x01") { if (o?.pic !== undefined && !o.data) { const p = inlinePic(o.pic); if (p) { flush(); inl.append(wrap(p, { ins: o.ins, del: o.del, by: o.by, delBy: o.delBy, when: o.when, delWhen: o.delWhen })); } } continue; }
      if (c === "\b") { const a = from === 0 && anchors.get(i), s = a && shapes.get(a.id); if (a && boxes.has(a.id)) after.push(a.id); else if (s?.pic && store[s.pic - 1] !== undefined) { const b = safely(() => entry(tb, t, store[s.pic - 1])); if (b) { flush(); inl.append(picture(d, b, a.w, a.h)); } else lost.add("drawings"); } else if (a) lost.add("drawings"); continue; }
      buf += c === "\x1e" ? "\u2011" : c === "\x1f" ? "\u00ad" : c === "\t" || c >= " " ? c : "";
    }
    flush(); if (inl.childNodes.length) { const p = finish({ st: 0 }); if (cell.length || row.length) cell.push(p); else out.append(p); } if (cell.length) row.push(cell); table(); return out;
  };
  const body = story(0, main); while (body.children.length > 1 && body.lastElementChild.nodeName === "P" && !body.lastElementChild.textContent && !body.lastElementChild.querySelector("img,.fn,.cm")) body.lastElementChild.remove();

  // ---- paper, margins, header and footer
  let setup = null; safely(() => {
    const s = plc(6, 12)[0], o = {}; if (s) { const a = t.getInt32(s.at + 2, true); if (a > 0) props(w, wd, a + 2, a + 2 + w.getUint16(a, true), (op, q) => { const k = { 0xb01f: "w", 0xb020: "h", 0xb021: "left", 0xb022: "right", 0x9023: "top", 0x9024: "bottom" }[op]; if (k) o[k] = Math.abs(w.getInt16(q, true)); }); } if (!(o.w > 1000 && o.h > 1000)) { delete o.w; delete o.h; }
    const h = plc(11, 0), edge = i => { const x = h[i]; if (!x) return ""; let s = "", f = null; for (let k = headAt + x.cp; k < Math.min(headAt + x.to, chars.length); k++) { const c = chars[k]; if (c === "\x13") f = ""; else if (c === "\x14" && f !== null) { s += /NUMPAGES/i.test(f) ? "{pages}" : /\bPAGE\b/i.test(f) ? "{page}" : ""; f = /PAGE/i.test(f) ? "\x01" : null; } else if (c === "\x15") { if (f && f !== "\x01") s += /NUMPAGES/i.test(f) ? "{pages}" : /\bPAGE\b/i.test(f) ? "{page}" : ""; f = null; } else if (f !== null) { if (f !== "\x01") f += c; } else if (c === "\t" || c >= " ") s += c; else if (c === "\r" || c === "\v" || c === "\x07") s += " "; } return s.trim().slice(0, 200); };
    setup = { ...o, header: edge(7), footer: edge(9) };
  });
  return { body, title: safely(() => titleOf(z.get("\x05SummaryInformation"))) || "", lost: [...lost], setup };
}

function titleOf(b) {
  if (!b) return ""; const v = view(b), s = v.getInt32(44, true), n = Math.min(64, v.getInt32(s + 4, true)); let code = 1252, at = 0;
  for (let i = 0; i < n; i++) { const id = v.getInt32(s + 8 + i * 8, true), o = s + v.getInt32(s + 12 + i * 8, true); if (id === 1) code = v.getUint16(o + 4, true); else if (id === 2 && v.getInt32(o, true) === 30) at = o; }
  if (!at) return ""; const x = b.subarray(at + 8, at + 8 + Math.min(1024, v.getInt32(at + 4, true))); return new TextDecoder(code === 65001 ? "utf-8" : "windows-1252").decode(x).split("\0")[0].trim();
}
