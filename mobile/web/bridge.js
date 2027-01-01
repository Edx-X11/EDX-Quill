// The phone's side of things: files, the share sheet, printing. In a plain browser the same jobs are done with what
// browsers have, so this also works as a web page.

const droid = window.QuillNative, ios = window.webkit?.messageHandlers?.quill;
export const native = droid ? "android" : ios ? "ios" : null;
const waiting = new Map(); let next = 1;
const b64 = b => { let s = ""; for (let i = 0; i < b.length; i += 32766) s += btoa(String.fromCharCode.apply(null, b.subarray(i, i + 32766))); return s; };
window.quillReply = (id, ok, a) => { const w = waiting.get(id); waiting.delete(id); if (w) ok ? w[0](a) : w[1](new Error(a || "That didn't work.")); };

async function ask(op, args = {}, bytes) {
  const id = next++, done = new Promise((ok, no) => waiting.set(id, [ok, no]));
  if (bytes) for (let i = 0; i < bytes.length || i === 0; i += 786432) { const c = b64(bytes.subarray(i, i + 786432)); if (droid) droid.chunk(id, c); else ios.postMessage({ id, chunk: c }); }
  if (droid) droid.call(id, op, JSON.stringify(args)); else ios.postMessage({ id, op, args });
  const a = await done; if (a?.blob) { const r = await fetch(a.blob); if (!r.ok) throw new Error("That file couldn't be read."); a.bytes = new Uint8Array(await r.arrayBuffer()); }
  return a;
}

// ------------------------------------------------------------------------------------------------- browsers

const db = () => new Promise((ok, no) => { const r = indexedDB.open("edx-quill", 1); r.onupgradeneeded = () => r.result.createObjectStore("docs", { keyPath: "id" }); r.onsuccess = () => ok(r.result); r.onerror = () => no(new Error("This browser won't let EDX Quill keep documents. Is it a private window?")); });
const tx = async (mode, f) => { const d = await db(); return new Promise((ok, no) => { const t = d.transaction("docs", mode), r = f(t.objectStore("docs")); t.oncomplete = () => { d.close(); ok(r?.result); }; t.onerror = t.onabort = () => { d.close(); no(new Error("There's no room left to keep that.")); }; }); };
const pick = accept => new Promise(ok => { const i = document.createElement("input"); i.type = "file"; if (accept) i.accept = accept; i.onchange = async () => { const f = i.files[0]; ok(f ? { name: f.name, bytes: new Uint8Array(await f.arrayBuffer()) } : null); }; i.oncancel = () => ok(null); i.click(); });
const download = (name, type, bytes) => { const a = document.createElement("a"); a.href = URL.createObjectURL(new Blob([bytes], { type })); a.download = name; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 60000); };

const web = {
  list: async () => (await tx("readonly", s => s.getAll())).map(({ bytes, ...x }) => x), read: async ({ id }) => { const x = await tx("readonly", s => s.get(id)); if (!x) throw new Error("That document isn't here any more."); return x; },
  write: async ({ id, name }, bytes) => { id ||= crypto.randomUUID?.() || String(Date.now()) + Math.random(); await tx("readwrite", s => s.put({ id, name, bytes, size: bytes.length, when: Date.now() })); navigator.storage?.persist?.(); return { id, name }; },
  rename: async ({ id, name }) => { const x = await web.read({ id }); await tx("readwrite", s => s.put({ ...x, name })); return { id, name }; }, remove: async ({ id }) => { await tx("readwrite", s => s.delete(id)); return {}; },
  open: async () => pick(".docx,.doc,.odt,.txt,.md,.rtf,.html,.htm,.markdown"), image: async () => pick("image/*"), saveAs: async ({ name, type }, bytes) => { download(name, type, bytes); return { name }; },
  share: async ({ name, type }, bytes) => { const f = new File([bytes], name, { type }); if (navigator.canShare?.({ files: [f] })) try { await navigator.share({ files: [f] }); } catch (e) { if (e.name !== "AbortError") download(name, type, bytes); } else download(name, type, bytes); return {}; },
  pdf: async () => { window.print(); return {}; }, print: async () => { window.print(); return {}; }, pending: async () => ({}), look: async () => ({}), tree: async () => ({}), untree: async () => ({}), link: async ({ href }) => { window.open(href, "_blank", "noopener"); return {}; },
};
const go = op => async (args, bytes) => native ? ask(op, args, bytes) : web[op](args || {}, bytes);

/** Everything the app asks of the phone. Documents the app keeps go by id; ones from elsewhere go by uri. */
export const phone = Object.fromEntries(["list", "read", "write", "rename", "remove", "open", "image", "saveAs", "share", "pdf", "print", "pending", "look", "link", "tree", "untree", "readUri", "writeUri"].map(k => [k, go(k)]));
