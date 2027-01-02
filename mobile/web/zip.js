// Zip files, which .docx and .odt are. Unpacking is done here so that it works on older phones too.

const crcs = new Uint32Array(256).map((_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1; return n; });
const crc = b => { let c = ~0; for (let i = 0; i < b.length; i++) c = crcs[(c ^ b[i]) & 255] ^ (c >>> 8); return ~c >>> 0; };
const MOST = 300e6;

function codes(lens) {
  const count = new Uint16Array(16), at = new Uint16Array(16), out = new Uint16Array(lens.length);
  for (const l of lens) count[l]++;
  count[0] = 0;
  for (let i = 1; i < 16; i++) at[i] = at[i - 1] + count[i - 1];
  lens.forEach((l, i) => { if (l) out[at[l]++] = i; });
  return { count, out };
}
const LB = [3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258], LX = [0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0];
const DB = [1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577], DX = [0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13];
const ORDER = [16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15];
let fixed;

/** Unpacks one file. With {@code part}, whatever comes out before the damage is given back instead of an error. */
export function inflate(src, size, part) {
  if (part) size = Math.min(MOST, src.length * 40 + 65536);
  if (size > MOST) throw new Error("That file unpacks to something enormous, so it wasn't opened.");
  const out = new Uint8Array(size);
  let pos = 0, buf = 0, n = 0, o = 0, last;
  const bits = need => { while (n < need) { if (pos >= src.length) throw new Error("The file is cut short."); buf |= src[pos++] << n; n += 8; } const v = buf & ((1 << need) - 1); buf >>>= need; n -= need; return v; };
  const sym = h => {
    let code = 0, first = 0, index = 0;
    for (let l = 1; l < 16; l++) { code |= bits(1); const c = h.count[l]; if (code - c < first) return h.out[index + (code - first)]; index += c; first = (first + c) << 1; code <<= 1; }
    throw new Error("The file is damaged.");
  };
  const all = () => { do {
    last = bits(1);
    const type = bits(2);
    if (type === 0) {
      buf = n = 0; const len = src[pos] | src[pos + 1] << 8; pos += 4;
      if (pos + len > src.length || o + len > size) throw new Error("The file is damaged.");
      out.set(src.subarray(pos, pos + len), o); o += len; pos += len; continue;
    }
    let lit, dist;
    if (type === 1) {
      if (!fixed) { const l = []; for (let i = 0; i < 288; i++) l.push(i < 144 ? 8 : i < 256 ? 9 : i < 280 ? 7 : 8); fixed = [codes(l), codes(new Array(30).fill(5))]; }
      [lit, dist] = fixed;
    } else if (type === 2) {
      const nl = bits(5) + 257, nd = bits(5) + 1, nc = bits(4) + 4, cl = new Array(19).fill(0);
      for (let i = 0; i < nc; i++) cl[ORDER[i]] = bits(3);
      const ch = codes(cl), l = [];
      while (l.length < nl + nd) {
        const s = sym(ch);
        if (s < 16) l.push(s); else { const v = s === 16 ? l[l.length - 1] : 0; let r = s === 16 ? 3 + bits(2) : s === 17 ? 3 + bits(3) : 11 + bits(7); while (r--) l.push(v); }
      }
      lit = codes(l.slice(0, nl)); dist = codes(l.slice(nl, nl + nd));
    } else throw new Error("The file is damaged.");
    for (;;) {
      const s = sym(lit);
      if (s === 256) break;
      if (s < 256) { if (o >= size) throw new Error("The file is damaged."); out[o++] = s; continue; }
      let len = LB[s - 257] + bits(LX[s - 257]); const d = sym(dist), back = DB[d] + bits(DX[d]);
      if (back > o || o + len > size) throw new Error("The file is damaged.");
      while (len--) { out[o] = out[o - back]; o++; }
    }
  } while (!last); };
  if (!part) { all(); return out.subarray(0, o); }
  try { all(); part.used = pos; } catch { /* the rest is lost */ }
  return out.slice(0, o);
}

/** A zip's files, by name. */
export function unzip(b) {
  try { return sound(b); } catch (e) { throw e instanceof RangeError ? new Error("The file is damaged.") : e; }
}
function sound(b) {
  const v = new DataView(b.buffer, b.byteOffset, b.byteLength), files = new Map();
  let e = b.length - 22;
  while (e >= 0 && v.getUint32(e, true) !== 0x06054b50) e--;
  if (e < 0) throw new Error("That isn't a file EDX Quill can read, or it's damaged.");
  let p = v.getUint32(e + 16, true), total = 0;
  for (let i = v.getUint16(e + 10, true); i > 0; i--) {
    if (v.getUint32(p, true) !== 0x02014b50) throw new Error("The file is damaged.");
    const flags = v.getUint16(p + 8, true), how = v.getUint16(p + 10, true), packed = v.getUint32(p + 20, true), size = v.getUint32(p + 24, true), nl = v.getUint16(p + 28, true), at = v.getUint32(p + 42, true);
    const name = new TextDecoder().decode(b.subarray(p + 46, p + 46 + nl));
    if (flags & 1) throw new Error("That file has a password. Take it off on a computer first.");
    if ((total += size) > MOST) throw new Error("That file unpacks to something enormous, so it wasn't opened.");
    if (!name.endsWith("/")) {
      const from = at + 30 + v.getUint16(at + 26, true) + v.getUint16(at + 28, true), raw = b.subarray(from, from + packed);
      files.set(name, how === 0 ? raw : how === 8 ? inflate(raw, size) : (() => { throw new Error("That file is packed in a way EDX Quill doesn't know."); })());
    }
    p += 46 + nl + v.getUint16(p + 30, true) + v.getUint16(p + 32, true);
  }
  return files;
}

async function pack(b) {
  if (b.length < 200 || typeof CompressionStream === "undefined") return null;
  try {
    const out = new Uint8Array(await new Response(new Blob([b]).stream().pipeThrough(new CompressionStream("deflate-raw"))).arrayBuffer());
    return out.length < b.length ? out : null;
  } catch { return null; }
}

/** Makes a zip. Names in `plain` go in unpacked, and `first` goes first, as OpenDocument wants. */
export async function zip(files, first) {
  const parts = [], dir = [], enc = new TextEncoder(), now = new Date();
  const time = now.getHours() << 11 | now.getMinutes() << 5 | now.getSeconds() >> 1, date = (now.getFullYear() - 1980) << 9 | (now.getMonth() + 1) << 5 | now.getDate();
  let at = 0;
  const names = [...files.keys()].sort((a, b) => (b === first) - (a === first) || (b === "[Content_Types].xml") - (a === "[Content_Types].xml"));
  for (const k of names) {
    let b = files.get(k); if (typeof b === "string") b = enc.encode(b);
    const name = enc.encode(k), small = k === first ? null : await pack(b), data = small || b, h = new DataView(new ArrayBuffer(30)), c = new DataView(new ArrayBuffer(46)), sum = crc(b);
    h.setUint32(0, 0x04034b50, true); c.setUint32(0, 0x02014b50, true); c.setUint16(4, 20, true);
    for (const [d, o] of [[h, 4], [c, 6]]) { d.setUint16(o, 20, true); d.setUint16(o + 2, 0x800, true); d.setUint16(o + 4, small ? 8 : 0, true); d.setUint16(o + 6, time, true); d.setUint16(o + 8, date, true); d.setUint32(o + 10, sum, true); d.setUint32(o + 14, data.length, true); d.setUint32(o + 18, b.length, true); d.setUint16(o + 22, name.length, true); }
    c.setUint32(42, at, true);
    parts.push(h, name, data); dir.push(c, name); at += 30 + name.length + data.length;
  }
  const size = dir.reduce((n, x) => n + x.byteLength, 0), e = new DataView(new ArrayBuffer(22));
  e.setUint32(0, 0x06054b50, true); e.setUint16(8, names.length, true); e.setUint16(10, names.length, true); e.setUint32(12, size, true); e.setUint32(16, at, true);
  return new Uint8Array(await new Blob([...parts, ...dir, e]).arrayBuffer());
}
