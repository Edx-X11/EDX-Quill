import { Docx, attr } from "./docx.js";
import * as Tex from "./tex.js";
import { openAny, toOdt, toText, toMarkdown, toHtml, fromHtml, plainType } from "./other.js";
import { Editor, BLOCKS } from "./editor.js";
import { phone, native } from "./bridge.js";

const $ = id => document.getElementById(id), root = document.documentElement;
const P = { back: "M15 5l-7 7 7 7", undo: "M9 7L4 12l5 5M4 12h10a6 6 0 0 1 6 6", redo: "M15 7l5 5-5 5M20 12H10a6 6 0 0 0-6 6", share: "M12 15V4M8 7.5L12 3.5l4 4M6 11H5v9h14v-9h-1", more: "M12 5.5v.01M12 12v.01M12 18.5v.01", plus: "M12 5v14M5 12h14", folder: "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", doc: "M7 3h7l5 5v13H7zM14 3v5h5M10 13h6M10 17h6", gear: "M4 7h9M17 7h3M4 17h3M11 17h9M15 4.5v5M9 14.5v5", bullet: "M9 6h11M9 12h11M9 18h11M4.5 6v.01M4.5 12v.01M4.5 18v.01", number: "M10 6h10M10 12h10M10 18h10M4 4.5l1.5-1v5M3.8 13.2c1-1.4 2.8-.6 2.2.7L3.8 16.500h2.600", check: "M4 5h5v5H4zM4 14h5v5H4zM5 16.500l1.200 1.200L8.500 15M13 7.500h7M13 16.500h7", left: "M4 6h16M4 10h10M4 14h16M4 18h10", center: "M4 6h16M7 10h10M4 14h16M7 18h10", right: "M4 6h16M10 10h10M4 14h16M10 18h10", justify: "M4 6h16M4 10h16M4 14h16M4 18h16", inn: "M4 6h16M11 12h9M11 16h9M4 10l3.500 3.500L4 17M11 20h9", out: "M4 6h16M11 12h9M11 16h9M8 10l-3.500 3.500L8 17M11 20h9", image: "M4 5h16v14H4zM4 16l5-5 4 4 2.500-2.500L20 17M15.500 9v.01", table: "M4 5h16v14H4zM4 10h16M4 14.500h16M12 5v14", link: "M10 14a4 4 0 0 0 5.700 0l3-3a4 4 0 0 0-5.700-5.700L12 6.500M14 10a4 4 0 0 0-5.700 0l-3 3a4 4 0 0 0 5.700 5.700l1-1.200", page: "M7 3h10v7M7 3v7M4 13h2M9 13h2M13 13h2M18 13h2M7 16v5h10v-5", note: "M5 5h14v10H9l-4 4zM9 9h6", foot: "M4 7h9M4 12h7M4 17h16M17 5l1.500-1v6", find: "M10.500 4a6.500 6.500 0 1 0 0 13 6.500 6.500 0 0 0 0-13M15.500 15.500L20 20", trash: "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13", copy: "M9 9h11v11H9zM5 15H4V4h11v1", pen: "M4 20l1-4L16 5l3 3L8 19zM14 7l3 3", print: "M7 9V4h10v5M7 17H4V9h16v8h-3M7 14h10v6H7z", words: "M4 6h16M4 11h16M4 16h9", list: "M5 6h14M8 11h11M11 16h8", eye: "M3 12s3.500-6 9-6 9 6 9 6-3.500 6-9 6-9-6-9-6M12 9.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5", moon: "M19 14.500A7.500 7.500 0 0 1 9.500 5a7.500 7.500 0 1 0 9.500 9.500", save: "M12 4v11M8 11.500l4 4 4-4M5 19h14", x: "M6 6l12 12M18 6L6 18", up: "M6 15l6-6 6 6", down: "M6 9l6 6 6-6", row: "M4 5h16v5H4zM12 14v6M9 17h6", col: "M5 4v16h5V4zM14 12h6M17 9v6", merge: "M4 5h16v14H4zM8 12h3M16 12h-3M9.500 10.500L11 12l-1.500 1.500M14.500 10.500L13 12l1.500 1.500", clear: "M6 5h12M12 5l-2 9M4 20h9M16 15l4 4M20 15l-4 4", setup: "M6 3h12v18H6zM9 6.500h6M9 17.500h6", contents: "M4 6h10M4 11h10M4 16h10M18 6v.01M18 11v.01M18 16v.01", mail: "M4 6h16v12H4zM4 7l8 6 8-6" };
P.sigma = "M17 7V5H6l6.500 7L6 19h11v-2";
const icon = n => { const i = document.createElement("i"); i.dataset.i = n; i.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${P[n]}"/></svg>`; return i; };
/** Makes an element: h("button.main", { onclick }, "Go"). */
const h = (t, a, ...k) => { const [n, ...c] = t.split("."), e = document.createElement(n || "div"); if (c.length) e.className = c.join(" "); if (a && (a.nodeType || typeof a !== "object" || Array.isArray(a))) { k.unshift(a); a = null; } for (const x in a || {}) if (x in e && x !== "list") e[x] = a[x]; else if (a[x] !== undefined && a[x] !== false) e.setAttribute(x, a[x]); e.append(...k.flat(3).filter(x => x !== null && x !== undefined && x !== false)); return e; };
const kept = (k, v) => { try { if (v === undefined) return JSON.parse(localStorage.getItem("quill-" + k)); localStorage.setItem("quill-" + k, JSON.stringify(v)); } catch { return null; } };
const stem = n => n.replace(/\.(docx?|odt|txt|md|markdown|html?|rtf|xhtml)$/i, ""), safe = n => n.replace(/[\\/:*?"<>|\x00-\x1f]/g, " ").replace(/\s+/g, " ").replace(/^[. ]+|[. ]+$/g, "").slice(0, 120) || "Document";
const size = n => n > 1e6 ? (n / 1e6).toFixed(1) + " MB" : Math.max(1, Math.round(n / 1000)) + " KB";
const when = t => { const d = new Date(t), days = (new Date().setHours(0, 0, 0, 0) - new Date(t).setHours(0, 0, 0, 0)) / 864e5, at = d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }); return days <= 0 ? at : days === 1 ? "Yesterday" : d.toLocaleDateString([], { day: "numeric", month: "short", ...(days > 300 ? { year: "numeric" } : {}) }); };
const TYPES = { docx: ["Word document", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"], odt: ["OpenDocument (LibreOffice)", "application/vnd.oasis.opendocument.text"], txt: ["Plain text", "text/plain"], md: ["Markdown", "text/markdown"], html: ["Web page", "text/html"] };

let folder = "", ed, cur = null, busy = null, timer = 0, sheet = null, settings = { theme: "auto", paper: "auto", zoom: 1.1, laid: false, by: "", ...kept("settings") };
let toastTimer; const toast = s => { const t = $("toast"); t.textContent = s; t.hidden = false; clearTimeout(toastTimer); toastTimer = setTimeout(() => t.hidden = true, 3200); };
const oops = e => { console.warn(e); toast(e?.message || "That didn't work."); }, tried = f => async (...a) => { try { return await f(...a); } catch (e) { oops(e); } };

// ------------------------------------------------------------------------------------------------ sheets

function open(title, body, { onclose, tall } = {}) {
  shut(); ed?.keep(); const card = h("div.card", { role: "dialog", "aria-modal": "true", "aria-label": title }, title && h("h3", title), body), o = h("div.over", card);
  o.addEventListener("pointerdown", e => { if (e.target === o) { e.preventDefault(); shut(); } }); document.body.append(o); sheet = { o, onclose }; if (tall) card.style.minHeight = "50%"; return card;
}
function shut() { const s = sheet; sheet = null; if (s) { s.o.remove(); s.onclose?.(); } }
const row = (ic, label, f, note, on) => h("button" + (on ? ".on" : ""), { onclick: () => { shut(); tried(f)(); } }, icon(ic), h("span", label, note && h("small", note)));
/** Asks something. Gives what was typed, or null. */
function ask(title, fields, ok = "OK", { no = "Cancel", bad, extra } = {}) {
  return new Promise(done => {
    let out = null; const f = h("form", { onsubmit: e => { e.preventDefault(); out = Object.fromEntries([...f.elements].filter(x => x.name).map(x => [x.name, x.type === "checkbox" ? x.checked : x.value])); shut(); } }, fields, h("div.row.end", extra, no && h("button", { type: "button", onclick: () => shut() }, no), h("button.main" + (bad ? ".bad" : ""), { type: "submit" }, ok)));
    open(title, f, { onclose: () => done(out) }); f.querySelector("input:not([type=checkbox]),textarea")?.focus(); f.querySelector("input[type=text],input:not([type])")?.select?.();
  });
}
const field = (label, name, a = {}) => h("label", label, h(a.long ? "textarea" : "input", { name, autocomplete: "off", ...a, long: undefined }));
const choose = (title, text, opts) => new Promise(done => { let out = null; open(title, [h("p", text), h("div.list", opts.map(([k, l, i, n]) => h("button", { onclick: () => { out = k; shut(); } }, icon(i), h("span", l, n && h("small", n)))))], { onclose: () => done(out) }); });

// -------------------------------------------------------------------------------------------- appearance

const dark = () => matchMedia("(prefers-color-scheme: dark)").matches;
function dress() {
  const night = settings.theme === "auto" ? dark() : settings.theme === "dark"; root.classList.toggle("light", !night); root.classList.toggle("night", settings.paper === "auto" ? night : settings.paper === "night"); root.classList.toggle("laid", settings.laid);
  document.querySelector("meta[name=theme-color]").content = night ? "#160c12" : "#fbf4f5"; root.style.setProperty("--zoom", settings.zoom); phone.look({ night }).catch(() => {}); if (cur) lay();
}
function lay() {
  const s = cur.d.setup(), px = n => n / 15 + "px"; root.style.setProperty("--w", px(s.w)); root.style.setProperty("--h", px(s.h)); root.style.setProperty("--pad", [s.top, s.right, s.bottom, s.left].map(px).join(" "));
  root.style.setProperty("--fit", String(Math.min(1.4, (innerWidth - 16) / (s.w / 15)))); ed.scale = settings.laid ? Math.min(1.4, (innerWidth - 16) / (s.w / 15)) : settings.zoom;
  const box = t => t.split(/(\{pages?\})/).filter(Boolean).map(x => x === "{page}" ? "counter(page)" : x === "{pages}" ? "counter(pages)" : JSON.stringify(x.replace(/\t/g, "    "))).join(" ") || '""';
  $("paper").textContent = `@page{size:${s.w / 20}pt ${s.h / 20}pt;margin:${[s.top, s.right, s.bottom, s.left].map(n => n / 20 + "pt").join(" ")};${s.header ? `@top-center{content:${box(s.header)};font:9pt Calibri,sans-serif;color:#555}` : ""}${s.footer ? `@bottom-center{content:${box(s.footer)};font:9pt Calibri,sans-serif;color:#555}` : ""}}`;
}
matchMedia("(prefers-color-scheme: dark)").addEventListener?.("change", dress);
const fit = () => { const v = visualViewport; if (v && v.scale < 1.05) { root.style.setProperty("--high", v.height + "px"); root.style.setProperty("--from", v.offsetTop + "px"); document.body.classList.toggle("typing", innerHeight - v.height > 120); if (document.activeElement === $("page")) ed.show(); } if (cur) lay(); };
visualViewport?.addEventListener("resize", fit); visualViewport?.addEventListener("scroll", () => { root.style.setProperty("--from", visualViewport.offsetTop + "px"); }); addEventListener("resize", fit);

// -------------------------------------------------------------------------------------------------- home

const TEMPLATES = {
  "Blank": "", "Letter": "<p style='text-align:right'>Your name<br>Your address</p><p>{date}</p><p>Dear …,</p><p>Start here.</p><p>Yours sincerely,</p><p>Your name</p>",
  "Notes": "<h1>Meeting notes</h1><p><b>Date:</b> {date}</p><p><b>There:</b> </p><h2>What was said</h2><ul><li> </li></ul><h2>To do</h2><ul><li><input type=checkbox>First thing</li></ul>",
  "CV": "<h1>Your name</h1><p>Town · email · phone</p><h2>About me</h2><p>Two or three lines on what you do well.</p><h2>Work</h2><p><b>Job, company</b> · 2024 to now</p><ul><li>What you did, and what came of it</li></ul><h2>Education</h2><p><b>Course, school</b> · 2020 to 2023</p><h2>Skills</h2><ul><li>One</li></ul>",
  "Report": "<h1>Report title</h1><p><i>Your name, {date}</i></p><h2>Summary</h2><p>What the reader needs to know.</p><h2>What was found</h2><p> </p><table><tr><th>Item</th><th>Result</th></tr><tr><td> </td><td> </td></tr></table><h2>What to do next</h2><ol><li> </li></ol>",
};
async function home() {
  let l = []; try { const a = await phone.list(); folder = a.folder || ""; l = (a.docs || a).filter(x => !x.name.startsWith(".")); } catch (e) { oops(e); } l.sort((a, b) => b.when - a.when);
  const away = kept("away") || [];
  $("home").replaceChildren(h("div.brand", h("img", { src: "icon.png", alt: "" }), h("h1", "EDX Quill"), h("button", { "aria-label": "Settings", onclick: options }, icon("gear"))),
    h("h2", "New document"), h("div.starts", Object.keys(TEMPLATES).map(t => h("button", { onclick: tried(() => fresh(t)) }, h("div.sheet" + (t === "Blank" ? ".blank" : ""), t === "Blank" ? icon("plus") : [h("u.t"), ...[90, 80, 86, 60].map(w => { const u = h("u"); u.style.width = w + "%"; return u; })]), h("small", t)))),
    h("div.row", h("button.main", { onclick: tried(openFile) }, "Open a file")),
    h("h2", folder ? `Your documents · ${folder}` : "Your documents"), l.length || away.length ? h("ul.docs", [...l.map(x => ({ ...x, at: x.when })), ...away.map(x => ({ ...x, at: x.when }))].sort((a, b) => b.at - a.at).map(x => h("li", h("button.go", { onclick: tried(() => x.uri ? openAway(x) : openOwn(x)) }, h("i.ic", icon(x.uri ? "folder" : "doc")), h("span", h("b", stem(x.name)), h("small", (x.uri ? "From your files · " : "") + (/\.docx$/i.test(x.name) ? "" : ext(x.name).slice(1).toUpperCase() + " · ") + when(x.at) + (x.size ? " · " + size(x.size) : "")))), h("button", { "aria-label": "More for " + x.name, onclick: () => docMenu(x) }, icon("more"))))) : h("p.none", "Nothing here yet. Start something new, or open a Word, LibreOffice, text or Markdown file."));
  $("work").hidden = true; $("home").hidden = false;
}
function docMenu(x) {
  open(stem(x.name), h("div.list", x.uri ? row("x", "Take off this list", () => { kept("away", (kept("away") || []).filter(a => a.uri !== x.uri)); home(); }, "The file itself stays where it is") : [
    row("share", "Share", async () => { const f = await phone.read({ id: x.id }); await phone.share({ name: x.name, type: typeOf(x.name) }, f.bytes); }), row("save", "Save to files", async () => { const f = await phone.read({ id: x.id }), r = await phone.saveAs({ name: x.name, type: typeOf(x.name) }, f.bytes); if (r?.name) toast("Saved."); }, "Your phone's folders, or a cloud app"),
    row("pen", "Rename", async () => { const f = await ask("Rename", field("Name", "name", { value: stem(x.name), maxLength: 120, required: true }), "Rename"); if (f) { await phone.rename({ id: x.id, name: safe(f.name) + ext(x.name) }); home(); } }),
    row("copy", "Make a copy", async () => { const f = await phone.read({ id: x.id }); await phone.write({ name: stem(x.name) + " copy" + ext(x.name) }, f.bytes); home(); }),
    row("trash", "Delete", async () => { if (await ask("Delete “" + stem(x.name) + "”?", h("p", "It can't be got back."), "Delete", { bad: true })) { await phone.remove({ id: x.id }); home(); } })]));
}
const ext = n => /\.[a-z]+$/i.exec(n)?.[0] || ".docx", typeOf = n => (TYPES[ext(n).slice(1).toLowerCase()] || ["", "application/octet-stream"])[1];
function options() {
  const seg = (k, l) => { const d = h("div.seg", l.map(([v, t]) => h("button" + (settings[k] === v ? ".on" : ""), { onclick: e => { settings[k] = v; kept("settings", settings); dress(); for (const b of d.children) b.classList.toggle("on", b === e.currentTarget); } }, t))); return d; };
  open("Settings", [h("b", "Theme"), seg("theme", [["auto", "Same as phone"], ["dark", "Dark"], ["light", "Light"]]), h("b", "Paper"), seg("paper", [["auto", "Same as theme"], ["white", "White"], ["night", "Dark"]]), h("label", "Your name, for comments and tracked changes", h("input", { value: settings.by, maxLength: 60, onchange: e => { settings.by = e.target.value.trim(); kept("settings", settings); if (ed?.by && settings.by) ed.by = settings.by; } })),
    native && h("div", h("b", "Synced folder"), h("p", folder ? `Documents are kept in “${folder}”. Keep that folder in step with your computer using EDX Drive, or choose one in a cloud app.` : "Keep documents in a folder of your choice, so EDX Drive or another app can keep it in step with your computer."), h("div.row", h("button.line", { onclick: tried(async () => { const r = await phone.tree(); if (r?.name) { shut(); toast(`Documents are kept in “${r.name}” now.`); await home(); } }) }, folder ? "Choose another" : "Choose a folder"), folder && h("button", { onclick: tried(async () => { await phone.untree(); shut(); await home(); }) }, "Stop using it"))),
    h("p", "EDX Quill has no account and tracks nothing."), h("div.list", row("link", "Help and updates", () => phone.link({ href: "https://github.com/Edx-X11/EDX-Quill" })))]);
}

// ---------------------------------------------------------------------------------- opening and starting

async function fresh(t) {
  const d = new Docx(Docx.blank), page = $("page"); d.render(page); const html = TEMPLATES[t].replace("{date}", new Date().toLocaleDateString([], { day: "numeric", month: "long", year: "numeric" }));
  if (html) { page.replaceChildren(fromHtml(d, html)); page.querySelector("h1") && t !== "Blank" && (() => { const x = page.querySelector("h1"), n = document.createElement("p"), s = d.styleFor("title"); n.dataset.s = s; n.className = "s-" + d.cls(s) + " k-title"; n.append(...x.childNodes); x.replaceWith(n); })(); }
  await show({ d, name: t === "Blank" ? "Document" : t, kind: "docx", id: null, dirty: false, fresh: true }); page.focus(); ed.caret(page.querySelector(BLOCKS));
}
async function openOwn(x) { const f = await phone.read({ id: x.id }); const o = await openAny(x.name, f.bytes, $("page")); if (o.repaired) return await showRepaired(o, x.name); await show({ ...o, name: x.name, id: x.id, seen: f.when, dirty: false }); }
/** A damaged file, as far as it could be read: a new document, so what's left of the old one stays as it was. */
async function showRepaired(o, name) { await show({ ...o, name: stem(name) + " (repaired)" + (o.kind === "odt" ? ".odt" : ".docx"), id: null, dirty: false }); changed(); }
async function openAway(x) { let f; try { f = await phone.readUri({ uri: x.uri }); } catch { kept("away", (kept("away") || []).filter(a => a.uri !== x.uri)); home(); throw new Error("That file has moved, or EDX Quill isn't allowed to open it any more. Open it again from your files."); } await take({ ...f, uri: x.uri, name: x.name }); }
async function openFile() { const f = await phone.open(); if (f?.bytes) await take(f); }
/** A file from outside: the phone's folders, a cloud app, or another app's share sheet. */
async function take(f) {
  if (cur && !await leave()) return; const o = await openAny(f.name, f.bytes, $("page"));
  if (o.repaired) return await showRepaired(o, f.name);
  await show({ ...o, name: f.name, uri: f.uri || null, locked: !!f.locked || !f.uri, id: null, dirty: false });
  if (f.uri && !f.locked && !f.lent) kept("away", [{ uri: f.uri, name: f.name, when: Date.now() }, ...(kept("away") || []).filter(a => a.uri !== f.uri)].slice(0, 20));
}
async function show(c) {
  cur?.d.close(); cur = c; ed.start(c.d); if (c.d.tracking) { ed.by = settings.by || "Me"; } $("styles").textContent = c.d.css; styled = c.d.css; $("home").hidden = true; $("work").hidden = false; $("finder").hidden = true; ed.unfind(); document.querySelector(".scroll").scrollTop = 0; lay(); title(); tools(); notice(); document.activeElement?.blur?.();
}
let styled = "";
function title() {
  $("name").children[0].textContent = stem(cur.name); const own = !cur.uri && !cur.locked; $("name").children[1].textContent = cur.dirty ? own ? "Saving…" : "Not saved yet" : cur.fresh ? "New" : cur.uri ? "Saved to your files" : cur.locked && !cur.id ? "Opened from another app" : "Saved"; $("save").hidden = own || !cur.dirty;
}
let marks = 0;
/** Starts or stops tracking what's typed and deleted. */
async function track(yes) {
  if (yes && !settings.by) { const f = await ask("Track my changes", [h("p", "Your name goes on each change, so whoever reads it next can see whose it was."), field("Your name", "by", { maxLength: 60, required: true })], "Start"); if (!f?.by.trim()) return; settings.by = f.by.trim(); kept("settings", settings); }
  ed.flush(); ed.d.tracking = !!yes; ed.by = yes ? settings.by : null; cur.calm = !!yes; notice(); changed(); toast(yes ? "Changes are tracked from now on." : "Changes aren't tracked any more.");
}
/** One tracked change: who made it, what it was, and what to do with it. Then the next one. */
function change(i) {
  const all = Docx.changes($("page")), c = all[i = Math.max(0, Math.min(i, all.length - 1))]; if (!c) { shut(); return; }
  const e = c[0], d = e.dataset, on = d.at && !isNaN(new Date(d.at)) ? new Date(d.at).toLocaleString([], { dateStyle: "medium", timeStyle: "short" }) : "", added = e.nodeName === "INS", words = c.map(x => x.textContent).join(""), only = c.every(x => x.classList.contains("end")) ? "The end of a paragraph" : "A picture, or something else without words";
  const settle = take => () => { shut(); ed.edit(() => { const p = e.closest(BLOCKS); Docx.settleOne(c, take); if (p?.isConnected) { p.normalize(); ed.full(p); ed.caretEnd(p); } }); const left = Docx.changes($("page")).length; if (left) change(i < left ? i : 0); else toast("That was the last change."); };
  open((added ? "Added" : "Deleted") + (d.by ? " by " + d.by : ""), [h("p", [all.length > 1 ? `${i + 1} of ${all.length}` : "", on].filter(Boolean).join(" · ")), h(added ? "ins.was" : "del.was", words.length > 300 ? words.slice(0, 300) + "…" : words.trim() ? words : only),
    h("div.row.end", all.length > 1 && h("button", { onclick: () => change((i + 1) % all.length) }, "Next"), h("button", { onclick: settle(false) }, "Reject"), h("button.main", { onclick: settle(true) }, "Accept"))], { onclose: () => c.forEach(x => x.classList.remove("on")) });
  c.forEach(x => x.classList.add("on")); e.scrollIntoView({ block: "center" });
}
function notice() {
  const n = $("notice"), ch = Docx.changes($("page")), by = [...new Set(ch.map(c => c[0].dataset.by).filter(Boolean))]; marks = ch.length; n.hidden = !cur.repaired && (cur.calm || !ch.length && !cur.lost?.length); if (n.hidden) return;
  const calm = () => { cur.calm = true; n.hidden = true; };
  if (cur.repaired) { n.replaceChildren(h("div", "This file is damaged, and EDX Quill put back what it could read: some of it may be missing or out of place. This is a new document, and the damaged file is left as it was.", h("div.row", h("button", { onclick: () => { cur.repaired = false; notice(); } }, "OK")))); return; }
  const settle = take => () => { ed.edit(() => Docx.settle($("page"), take)); notice(); toast(take ? "Changes accepted." : "Changes rejected."); };
  n.replaceChildren(ch.length ? h("div", `${ch.length} tracked change${ch.length > 1 ? "s" : ""}${by.length ? " by " + by.slice(0, 2).join(" and ") + (by.length > 2 ? " and others" : "") : ""}.`, h("div.row", h("button", { onclick: settle(true) }, "Accept all"), h("button", { onclick: settle(false) }, "Reject all"), h("button", { onclick: () => change(0) }, "One by one"), h("button", { onclick: calm }, "Keep"))) : h("div", cur.kind === "doc" ? `This old Word file has ${cur.lost.join(" and ")}, which EDX Quill can't show fully. Saving makes a new Word document, and the original stays as it is.` : `This file's ${cur.lost.join(" and ")} can't be kept in an OpenDocument file. The original is safe until you save.`, h("div.row", h("button", { onclick: calm }, "OK"))));
}

// ------------------------------------------------------------------------------------------------ saving

/** The page with its changes accepted: for files that can't hold them, and for people who needn't see them. */
const plain = () => { const p = $("page"); if (!Docx.changes(p).length) return p; const c = p.cloneNode(true); Docx.settle(c, true); return c; };
const OLD = /^(rtf|doc)$/, KINDS = { docx: d => d.save($("page"), {}), odt: d => toOdt(d, plain(), { title: stem(cur.name) }), txt: d => new TextEncoder().encode(toText(d, plain())), md: d => new TextEncoder().encode(toMarkdown(d, plain())), html: async d => new TextEncoder().encode(await toHtml(d, plain(), stem(cur.name))) };
const bytesAs = async k => { ed.flush(); const b = await KINDS[k](cur.d); return b; };
function changed() { if (!cur) return; cur.dirty = true; cur.fresh = false; cur.turn = (cur.turn || 0) + 1; if (cur.d.css !== styled) { $("styles").textContent = cur.d.css; styled = cur.d.css; } title(); if (Docx.changes($("page")).length !== marks) notice(); clearTimeout(timer); timer = setTimeout(() => keep().catch(oops), 1200); }
/** Saving by itself over this file would change what it is or lose part of it, so the work goes in a new Word document beside it. */
const marked = k => k !== "docx" && (ed.by || Docx.changes($("page")).length), apart = c => c.id && (marked(c.kind) || OLD.test(c.kind) || c.kind === "html" || c.kind === "odt" && c.lost?.length || c.kind === "txt" && rich());
/** Keeps the work: in the app's own place for its own documents, or as a draft for one that lives elsewhere. */
async function keep() {
  if (busy) { await busy; } if (!cur?.dirty) return; const c = cur, turn = c.turn;
  busy = (async () => {
    if (!c.uri && !c.locked) { const away = apart(c), k = away || OLD.test(c.kind) ? "docx" : c.kind, name = safe(stem(c.name)) + "." + k, r = await phone.write({ id: away ? null : c.id, name, seen: away ? 0 : c.seen }, await bytesAs(k)); if (away) { toast("Kept as a new Word document. The original stays as it was."); c.lost = null; c.calm = false; notice(); } if (r.copy) toast("It was changed on another device meanwhile, so yours is kept beside it."); c.seen = r.when; c.id = r.id; c.name = r.name || name; c.kind = k; if (c.turn === turn) c.dirty = false; if (cur === c) title(); } else { const b = await c.d.save($("page"), {}); const r = await phone.write({ id: c.draft, name: ".draft.docx" }, b); c.draft = r.id; kept("draft", { id: r.id, uri: c.uri, name: c.name, kind: c.kind, locked: c.locked }); }
  })(); try { await busy; } finally { busy = null; }
}
const dropDraft = async c => { kept("draft", null); if (c.draft) { const id = c.draft; c.draft = null; await phone.remove({ id }).catch(() => {}); } };
async function save() {
  clearTimeout(timer); if (busy) await busy; if (!cur.uri && !cur.locked) return keep().then(() => true); let k = cur.kind;
  if (cur.locked || !cur.uri) return saveCopy();
  if (marked(k)) { const a = await choose("Keep the tracked changes?", "Only Word documents can hold them here.", [["docx", "Save as a new Word document", "doc", "The original stays as it was"], [k, "Accept them all and save", "save"]]); if (!a) return false; if (a === "docx") return saveCopy("docx"); track(false); ed.edit(() => Docx.settle($("page"), true)); }
  if (OLD.test(k) || k === "html" || k === "txt" && !cur.plainOk && rich()) { const a = k === "txt" ? await choose("Keep the formatting?", "This is a plain text file, which can't hold bold, headings, lists or pictures.", [["docx", "Save as a Word document", "doc", "In a new file"], ["txt", "Keep plain text", "words", "The formatting goes"]]) : "docx"; if (!a) return false; if (a === "docx") return saveCopy("docx"); cur.plainOk = true; }
  if (k === "odt" && cur.lost?.length) { const a = await choose("Some of this can't be kept", `This file has ${cur.lost.join(" and ")}, which would be lost.`, [["docx", "Save as a new Word document", "doc", "The original stays as it was"], ["odt", "Save over it anyway", "save"]]); if (!a) return false; if (a === "docx") return saveCopy("docx"); cur.lost = null; }
  const c = cur, turn = c.turn; try { await phone.writeUri({ uri: c.uri }, await bytesAs(k)); } catch (e) { console.warn(e); toast("That place won't let EDX Quill save, so choose another."); return saveCopy(); }
  if (c.turn === turn) c.dirty = false; await dropDraft(c); title(); toast("Saved."); return true;
}
async function saveCopy(k) {
  if (!k) { const a = await choose("Save where?", "This came from another app, so your changes go in a file of your own.", [["own", "In EDX Quill", "doc", "With your other documents"], ["out", "In your files", "folder", "Your phone's folders, or a cloud app"]]); if (!a) return false; if (a === "own") { cur.uri = null; cur.locked = false; cur.lost = null; cur.kind = cur.kind === "odt" || cur.kind === "md" ? cur.kind : "docx"; cur.id = null; cur.dirty = true; await keep(); await dropDraft(cur); toast("Saved in EDX Quill."); return true; } }
  k ||= TYPES[cur.kind] ? cur.kind : "docx"; const name = safe(stem(cur.name)) + "." + k, r = await phone.saveAs({ name, type: TYPES[k][1] }, await bytesAs(k)); if (!r?.name) return false;
  await dropDraft(cur); cur.dirty = false; cur.kind = k; cur.name = r.name; if (r.uri) { cur.uri = r.uri; cur.locked = false; kept("away", [{ uri: r.uri, name: r.name, when: Date.now() }, ...(kept("away") || []).filter(a => a.uri !== r.uri)].slice(0, 20)); } title(); toast("Saved."); return true;
}
const rich = () => !!$("page").querySelector("b,i,u,s,img,table,h1,h2,h3,.k-title,.k-quote,[data-l],a,.fn,span[style]");
/** Before leaving a document. True if it's all right to go. */
async function leave() {
  if (!cur) return true; clearTimeout(timer); if (busy) await busy; shut();
  if (cur.dirty) { if (!cur.uri && !cur.locked) await keep(); else { const a = await choose("Save your changes?", `“${stem(cur.name)}” has changes that aren't in the file yet.`, [["yes", "Save", "save"], ["no", "Throw them away", "trash"]]); if (!a || a === "yes" && !await save()) return false; await dropDraft(cur); } }
  cur.d.close(); cur = null; $("page").textContent = ""; return true;
}

// ----------------------------------------------------------------------------------------------- sharing

function shareMenu() {
  const out = k => async () => { toast("Getting it ready…"); const name = safe(stem(cur.name)) + "." + k, b = await bytesAs(k); $("toast").hidden = true; await phone.share({ name, type: TYPES[k][1] }, b); };
  const into = async () => { const k = await choose("Save as", "Then choose where: your phone's folders, or a cloud app such as Google Drive or OneDrive.", Object.entries(TYPES).map(([k, [l]]) => [k, l, k === "docx" ? "doc" : k === "odt" ? "copy" : "words"])); if (!k) return; const r = await phone.saveAs({ name: safe(stem(cur.name)) + "." + k, type: TYPES[k][1] }, await bytesAs(k)); if (r?.name) toast("Saved " + r.name + "."); };
  open("Share or save", h("div.list", row("share", "Send as a Word document", out("docx"), "WhatsApp, Teams, email or any app"), row("page", "Send as a PDF", () => paper("pdf"), "Looks the same everywhere"), row("save", "Save to your files", into, "Folders on this phone, or a cloud app"), row("print", "Print", () => paper("print")), row("copy", "Send as OpenDocument", out("odt"), "For LibreOffice and OpenOffice"), row("words", "Send as plain text", out("txt")), row("list", "Send as Markdown", out("md")), row("link", "Send as a web page", out("html"))));
}
async function paper(op) {
  const p = $("page"), old = document.getElementById("notes"); old?.remove(); const l = [...p.querySelectorAll(".fn")]; if (l.length) $("sheet").append(h("div", { id: "notes" }, l.map((f, i) => h("div", h("sup", String(i + 1)), " ", cur.d.notes.get(f.dataset.fn) || cur.d.ends.get(f.dataset.en) || "")))); document.activeElement?.blur?.(); lay(); const s = cur.d.setup();
  try { await new Promise(ok => setTimeout(ok, 150)); await phone[op]({ name: safe(stem(cur.name)) + ".pdf", title: stem(cur.name), ...s }); } finally { if (native) document.getElementById("notes")?.remove(); else setTimeout(() => document.getElementById("notes")?.remove(), 1500); }
}

// ------------------------------------------------------------------------------------------------ the bars

const INK = ["", "#c00000", "#e36c0a", "#b8860b", "#2e7d32", "#1565c0", "#6a1b9a", "#c46b78", "#7f7f7f", "#5d4037", "#ff0000", "#ff9900", "#00897b", "#0097a7", "#d81b60", "#ffffff"], MARK = ["", "#ffff00", "#00ff00", "#00ffff", "#ff00ff", "#ffd9a0", "#f6c1cb", "#c8e6c9", "#bbdefb", "#e1bee7", "#d9d9d9"];
const colours = (l, on, f) => h("div.grid", l.map(c => { const b = h("button" + (c === on ? ".on" : ""), { "aria-label": c || "None", onclick: () => { shut(); f(c); } }, c ? "" : icon("x")); if (c) b.style.background = c; return b; }));
function tools() {
  const t = $("tools"), s = ed.state(), b = (ic, label, f, on, txt) => { const x = h("button" + (on ? ".on" : ""), { "aria-label": label, "aria-pressed": on === undefined ? undefined : String(!!on), onclick: tried(f) }, txt ? h("span.t", txt) : icon(ic)); return x; }, bar = () => h("span.bar"), look = (t, css) => { const e = h("span.t", t); e.style.cssText += css; return e; };
  const fmt = (l, k, c, css) => { const x = b("", l, () => ed.inline(c), s[k], " "); x.replaceChildren(look(l[0], css)); return x; };
  const st = cur.d.styles.get(s.style), left = t.scrollLeft;
  t.replaceChildren(...[b("", "Text style and size", styleSheet, undefined, (st?.name || "Text").replace(/^heading/i, "Heading").slice(0, 14) + " ▾"), bar(), fmt("Bold", "b", "bold", "font-weight:800"), fmt("Italic", "i", "italic", "font-style:italic;font-family:serif"), fmt("Underline", "u", "underline", "text-decoration:underline"), fmt("Strikethrough", "s", "strikeThrough", "text-decoration:line-through"),
    (() => { const x = b("", "Text colour", () => open("Text colour", colours(INK, "", c => ed.colour(c))), undefined, "A"), w = h("span.sw"); w.style.background = s.color || "currentColor"; x.append(w); return x; })(), (() => { const x = b("pen", "Highlight", () => open("Highlight", colours(MARK, "", c => ed.highlight(c)))); return x; })(), bar(),
    s.cell ? [b("table", "Table", tableSheet, true), bar()] : null, b("bullet", "Bullets", () => ed.list("b"), s.list === "b"), b("number", "Numbers", () => ed.list("n"), s.list === "n"), b("check", "Checklist", () => ed.list("c"), s.list === "c"), b("out", "Less indent", () => ed.indent(-1)), b("inn", "More indent", () => ed.indent(1)), bar(),
    b(["left", "center", "right", "justify"].includes(s.align) ? s.align : "left", "Alignment and spacing", alignSheet), b("plus", "Insert", insertSheet), b("image", "Picture", addImage), b("link", "Link", linkSheet, !!s.link), b("clear", "Clear formatting", () => ed.plain()), b("find", "Find", finder)].flat().filter(Boolean));
  t.scrollLeft = left; for (const x of t.querySelectorAll("button")) x.addEventListener("pointerdown", e => e.preventDefault());
}
const SIZES = [8, 9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 32, 36, 48, 60, 72], FACES = ["Calibri", "Cambria", "Arial", "Times New Roman", "Georgia", "Verdana", "Courier New", "Consolas"];
function styleSheet() {
  const s = ed.state(), have = cur.d.choices(), kinds = ["p", "title", "h1", "h2", "h3", "quote", "code"], names = { p: "Normal text", title: "Title", h1: "Heading 1", h2: "Heading 2", h3: "Heading 3", quote: "Quote", code: "Code" };
  const usual = kinds.map(k => ({ k, id: [...cur.d.styles.values()].find(x => x.type === "paragraph" && (k === "p" ? x.id === cur.d.normal : x.kind === k))?.id })), rest = have.filter(x => !usual.some(u => u.id === x.id)).slice(0, 40), pick = f => () => { shut(); ed.edit(() => ed.setStyle(f())); };
  const faces = [...new Set([s.font, ...FACES].filter(Boolean))];
  open("Text style", [h("div.row", h("label", "Size", h("select", { onchange: e => { const v = +e.target.value; shut(); ed.restore(); ed.sizeTo(v); } }, [...new Set([s.size, ...SIZES])].filter(Boolean).sort((a, b) => a - b).map(n => h("option", { value: String(n), selected: n === s.size }, String(n))))), h("label", "Font", h("select", { onchange: e => { const v = e.target.value; shut(); ed.restore(); ed.fontTo(v); } }, faces.map(f => h("option", { value: f, selected: f === s.font }, f))))),
    h("div.row", h("button.line", { onclick: () => { shut(); ed.inline("superscript"); } }, "x²"), h("button.line", { onclick: () => { shut(); ed.inline("subscript"); } }, "x₂")), h("div.list", usual.map(u => { const x = h("button" + (u.id === s.style ? ".on" : ""), { onclick: pick(() => cur.d.styleFor(u.k)) }, h("span", names[u.k])); const l = { title: "font-size:1.5rem;font-family:serif", h1: "font-size:1.3rem;font-family:serif", h2: "font-size:1.15rem;font-family:serif", h3: "font-size:1.05rem;font-family:serif", quote: "font-style:italic", code: "font-family:monospace" }[u.k]; if (l) x.firstChild.style.cssText = l; return x; }), rest.map(r => h("button" + (r.id === s.style ? ".on" : ""), { onclick: pick(() => r.id) }, h("span", r.name))))], { tall: true });
}
function alignSheet() {
  const s = ed.state(), l = [["1.2", "Single"], ["1.38", "1.15"], ["1.8", "1.5"], ["2.4", "Double"]];
  open("Paragraph", [h("div.seg", ["left", "center", "right", "justify"].map(a => h("button" + (s.align === a ? ".on" : ""), { "aria-label": a, onclick: () => { shut(); ed.align(a); } }, icon(a)))), h("b", "Between lines"), h("div.seg", l.map(([v, t]) => h("button" + (s.line === v ? ".on" : ""), { onclick: () => { shut(); ed.spacing({ lineHeight: v }); } }, t))), h("b", "After the paragraph"), h("div.seg", [["0pt", "None"], ["6pt", "Small"], ["12pt", "Medium"], ["24pt", "Large"]].map(([v, t]) => h("button", { onclick: () => { shut(); ed.spacing({ marginBottom: v }); } }, t)))]);
}
function insertSheet() {
  open("Insert", h("div.list", row("image", "Picture", addImage), row("table", "Table", tableNew), row("link", "Link", linkSheet), row("sigma", "Equation", () => equationSheet()), row("page", "Page break", () => ed.pageBreak()), row("foot", "Footnote", async () => { const f = await ask("Footnote", field("What it says", "t", { long: true, rows: 3, required: true }), "Add"); if (f?.t.trim()) ed.note(f.t.trim()); }), row("note", "Comment", addComment), row("contents", "Table of contents", () => { if (!ed.contents()) toast("Give some text a heading style first."); else toast("Added. Word fills in the page numbers when it opens the file."); }), row("check", "Checklist", () => ed.list("c")), row("words", "Today's date", () => ed.edit(() => ed.insertText(new Date().toLocaleDateString([], { day: "numeric", month: "long", year: "numeric" }))))));
}
async function addImage() { ed.keep(); const f = await phone.image(); if (f?.bytes) await ed.addPicture(f.bytes); }
async function addComment() { const f = await ask("Comment", [field("What you want to say", "t", { long: true, rows: 3, required: true }), !settings.by && field("Your name", "by", { maxLength: 60 })], "Add"); if (!f?.t.trim()) return; if (f.by) { settings.by = f.by.trim(); kept("settings", settings); } ed.comment(f.t.trim(), settings.by || "Me"); }
async function linkSheet() {
  const s = ed.state(), f = await ask("Link", [field("Address", "href", { value: s.link, placeholder: "example.com", inputMode: "url", autocapitalize: "none" }), !s.link && field("Words to show", "t", { value: ed.range()?.toString() || "", placeholder: "The same as the address" })], s.link ? "Change" : "Add", { extra: s.link && h("button", { type: "button", onclick: () => { shut(); ed.link(null); } }, "Remove") });
  if (!f?.href.trim()) return; let u = f.href.trim(); if (/^[^\s@/]+@[^\s@]+\.[^\s@]+$/.test(u)) u = "mailto:" + u; else if (!/^(https?:|mailto:|tel:|#)/i.test(u)) { if (/^[a-z][a-z0-9+.-]*:/i.test(u) && !/^[^:]+\.[^:]+:\d/.test(u)) throw new Error("Only web, email and phone links can be used."); u = "https://" + u; } ed.link(u, f.t?.trim());
}
// Buttons for equations: what each shows, and what it types if that's something else. # is where the selected text goes.
const PIECES = {
  Build: [["\\frac{a}{b}", "\\frac{#}{}"], ["x^2", "^{#}"], ["x_n", "_{#}"], ["\\sqrt{x}", "\\sqrt{#}"], ["\\sqrt[n]{x}", "\\sqrt[#]{}"], ["(x)", "\\left(#\\right)"], ["|x|", "\\left|#\\right|"], ["\\sum_i^n", "\\sum_{#}^{}"], ["\\int_a^b", "\\int_{#}^{}"], ["\\lim_x", "\\lim_{#}"], ["\\sin", "\\sin #"], ["\\cos", "\\cos #"], ["\\tan", "\\tan #"], ["\\log", "\\log_{#}"], ["\\ln", "\\ln #"], ["\\prod_i^n", "\\prod_{#}^{}"], ["\\binom{n}{k}", "\\binom{#}{}"], ["\\begin{pmatrix}a&b\\\\c&d\\end{pmatrix}", "\\begin{pmatrix} # & \\\\  &  \\end{pmatrix}"], ["\\begin{cases}a\\\\b\\end{cases}", "\\begin{cases} # & \\text{if } \\\\  & \\text{otherwise} \\end{cases}"], ["\\begin{aligned}a&=b\\\\&=c\\end{aligned}", "\\begin{aligned} # &=  \\\\  &=  \\end{aligned}"], ["\\vec{a}", "\\vec{#}"], ["\\hat{a}", "\\hat{#}"], ["\\overline{a}", "\\overline{#}"], ["\\text{abc}", "\\text{#}"]],
  Signs: "+ - = \\times \\div \\cdot \\pm \\neq \\approx \\leq \\geq < > \\infty \\degree \\equiv \\propto \\sim \\ll \\gg \\in \\notin \\subset \\subseteq \\cup \\cap \\emptyset \\forall \\exists \\neg \\land \\lor \\therefore \\partial \\nabla \\angle \\perp \\parallel \\ldots \\hbar \\mathbb{R} \\mathbb{N} \\mathbb{Z} \\mathbb{Q} \\mathbb{C}".split(" ").map(s => [s]),
  Greek: "\\alpha \\beta \\gamma \\delta \\varepsilon \\zeta \\eta \\theta \\iota \\kappa \\lambda \\mu \\nu \\xi \\pi \\rho \\sigma \\tau \\phi \\varphi \\chi \\psi \\omega \\Gamma \\Delta \\Theta \\Lambda \\Xi \\Pi \\Sigma \\Phi \\Psi \\Omega".split(" ").map(s => [s]),
  Arrows: "\\to \\leftarrow \\leftrightarrow \\Rightarrow \\Leftarrow \\Leftrightarrow \\mapsto \\uparrow \\downarrow \\implies \\iff \\rightleftharpoons".split(" ").map(s => [s]),
};
/** An equation as the browser draws it, with a box in each part that's still empty. */
function drawEquation(tex, display) {
  const m = new DOMParser().parseFromString(Tex.mathml(Tex.parse(tex), { display }), "text/xml").documentElement;
  for (const r of m.querySelectorAll("mrow")) if (!r.childNodes.length && r.parentNode !== m) { const b = m.ownerDocument.createElementNS(m.namespaceURI, "mi"); b.textContent = "▢"; b.setAttribute("class", "gap"); r.append(b); } return document.importNode(m, true);
}
/** Writing an equation: with the buttons or as LaTeX, seeing it as it will look. */
function equationSheet(old) {
  const d = cur.d, was = old ? d.equation(old) : null; if (was?.many) { toast("These equations belong together in one block. They can be changed on a computer."); return; }
  const see = h("div.eqsee", { "aria-live": "polite" }), wrong = h("p.eqwrong"), t = h("textarea", { rows: 2, value: was?.tex || "", placeholder: "x^2 + \\frac{1}{2}", autocomplete: "off", autocapitalize: "none", spellcheck: false, "aria-label": "Equation, as LaTeX", enterKeyHint: "done" }), own = h("input", { type: "checkbox", checked: !!was?.display });
  const text = () => Tex.trim(t.value.replace(/[\r\n]+/g, " ")), check = () => {
    const s = text(); wrong.textContent = ""; ok.disabled = !s; if (!s) { see.replaceChildren(h("span", "It shows here as you build it")); return; }
    try { see.replaceChildren(drawEquation(s, own.checked)); ok.disabled = false; } catch (e) { if (!(e instanceof Tex.Problem)) throw e; wrong.textContent = e.message; ok.disabled = true; }
  };
  const type = s => {
    const a = t.selectionStart, z = t.selectionEnd, sel = t.value.slice(a, z), hole = s.indexOf("#"); let x = hole < 0 ? s : s.slice(0, hole) + sel + s.slice(hole + 1); if (hole < 0 && /[a-zA-Z]$/.test(x)) x += " ";
    t.setRangeText(x, a, z, "end"); if (hole >= 0) { const next = x.indexOf("{}", hole), at = !sel ? a + hole : next >= 0 ? a + next + 1 : a + x.length; t.setSelectionRange(at, at); } t.focus(); check();
  };
  /** To the next part: an empty one if there is one, or out of this one. */
  const next = () => { const v = t.value, from = t.selectionEnd, e = v.indexOf("{}", from), c = v.indexOf("}", from), at = e >= 0 ? e + 1 : c >= 0 ? c + 1 : v.length; t.focus(); t.setSelectionRange(at, at); };
  const shelf = h("div.eqkeys"), show = k => { for (const b of tabs.children) b.classList.toggle("on", b.textContent === k); shelf.replaceChildren(...PIECES[k].map(([s, w = s]) => { const b = h("button", { type: "button", "aria-label": w.replace("#", ""), onclick: () => type(w) }); b.append(drawEquation(s)); b.addEventListener("pointerdown", e => e.preventDefault()); return b; })); shelf.scrollLeft = 0; };
  const tabs = h("div.seg", Object.keys(PIECES).map(k => h("button", { type: "button", onclick: () => show(k) }, k))), key = (s, label, f) => { const b = h("button.line", { type: "button", "aria-label": label, onclick: f }, s); b.addEventListener("pointerdown", e => e.preventDefault()); return b; };
  const ok = h("button.main", { type: "submit" }, old ? "Change" : "Add");
  const f = h("form", { onsubmit: e => { e.preventDefault(); const s = text(); if (!s || ok.disabled) return; if (was && s === was.tex && own.checked === was.display) { shut(); return; } const m = was && s === was.tex ? d.setDisplay(old, own.checked) : d.newEquation(s, own.checked); shut(); ed.equation(m, old); } },
    see, tabs, shelf, t, wrong, h("div.row", key("{ }", "Keep together", () => type("{#}")), key("\\", "Backslash", () => type("\\")), key("Next part", "Next part", next)), h("label.tick", own, "On a line of its own, set larger"),
    h("div.row.end", old && h("button", { type: "button", onclick: () => { shut(); ed.edit(() => { const p = old.closest(BLOCKS); old.remove(); if (p) { ed.full(p); ed.caret(p); } }); } }, "Delete"), h("button", { type: "button", onclick: shut }, "Cancel"), ok));
  for (const b of tabs.children) b.addEventListener("pointerdown", e => e.preventDefault()); t.addEventListener("input", check); t.addEventListener("keydown", e => { if (e.key === "Enter" && !e.isComposing) { e.preventDefault(); f.requestSubmit(); } }); own.addEventListener("change", check);
  open(old ? "Equation" : "New equation", f); show("Build"); check(); t.focus(); t.setSelectionRange(t.value.length, t.value.length);
}
function tableNew() {
  const g = h("div.cells"), say = h("p", "Tap the size"), pickAt = n => { const c = n % 6 + 1, r = Math.floor(n / 6) + 1; [...g.children].forEach((x, i) => x.classList.toggle("on", i % 6 < c && Math.floor(i / 6) < r)); say.textContent = `${r} × ${c}`; return [r, c]; };
  for (let i = 0; i < 48; i++) g.append(h("b")); const at = e => [...g.children].indexOf(document.elementFromPoint(e.clientX, e.clientY)); g.addEventListener("pointerdown", e => { const n = at(e); if (n >= 0) pickAt(n); }); g.addEventListener("pointermove", e => { const n = at(e); if (e.buttons && n >= 0) pickAt(n); }); g.addEventListener("pointerup", e => { const n = at(e); if (n >= 0) { const [r, c] = pickAt(n); shut(); ed.table(r, c); } });
  open("Table", [say, g]);
}
function tableSheet() {
  open("Table", [h("div.list", row("row", "Add a row below", () => ed.row(1)), row("row", "Add a row above", () => ed.row(-1)), row("col", "Add a column after", () => ed.column(1)), row("col", "Add a column before", () => ed.column(-1)), row("merge", "Merge cells", () => ed.merge(), "With the selected cells, or the next one"), ed.cell()?.colSpan > 1 || ed.cell()?.rowSpan > 1 ? row("table", "Split this cell", () => ed.unmerge()) : null, row("table", "Heading row on or off", () => ed.header(), "Repeats at the top of each page"), row("trash", "Delete this row", () => ed.dropRow()), row("trash", "Delete this column", () => ed.dropColumn()), row("trash", "Delete the table", () => ed.dropTable())), h("b", "Cell colour"), colours(["", "#f6ecee", "#fff2cc", "#e2efda", "#ddebf7", "#ead1dc", "#d9d9d9", "#fce4d6"], "", c => ed.shade(c))]);
}
function tapped(t) {
  if (!t) return; const d = cur.d;
  if (t.nodeName === "IMG") {
    t.classList.add("on"); const s = d.setup(), most = Math.round((s.w - s.left - s.right) / 15), r0 = (t.naturalHeight / t.naturalWidth) || t.height / t.width, w0 = attr(t, "width") || t.width; let held = false; const set = w => { if (!held) { ed.hold(); held = true; } t.width = w; t.height = Math.round(w * r0); };
    open("Picture", [h("label", "Size", h("input", { type: "range", min: 24, max: most, value: Math.min(most, w0), oninput: e => set(+e.target.value) })), h("label", "Description, for people who can't see it", h("input", { value: t.alt, maxLength: 300, onchange: e => { if (!held) { ed.hold(); held = true; } t.alt = e.target.value; } })), h("div.list", row("trash", "Delete the picture", () => ed.edit(() => { const p = t.closest(BLOCKS); t.remove(); if (p) { ed.full(p); ed.caret(p); } })))], { onclose: () => { t.classList.remove("on"); if (held) ed.done(); } });
  } else if (t.classList.contains("fn")) { const id = t.dataset.fn ?? null, was = id !== null ? d.notes.get(id) : d.ends.get(t.dataset.en); ask(id !== null ? "Footnote" : "Endnote", id !== null ? field("What it says", "t", { long: true, rows: 4, value: was || "" }) : h("p", was || ""), id !== null ? "Change" : "OK", { extra: h("button", { type: "button", onclick: () => { shut(); ed.edit(() => t.remove()); } }, "Delete") }).then(f => { if (f?.t !== undefined && f.t.trim() !== was) { d.setNote(id, f.t.trim()); ed.done(); } }); }
  else if (t.classList.contains("cm")) { const c = d.comments.get(t.dataset.cm) || {}; open(c.by || "Comment", [h("p", c.when ? new Date(c.when).toLocaleString([], { dateStyle: "medium", timeStyle: "short" }) : ""), h("div", c.text || ""), h("div.list", row("trash", "Delete the comment", () => ed.edit(() => { const id = t.dataset.cm; for (const m of [...$("page").querySelectorAll(".m")]) if (m.dataset.cs === id || m.dataset.x !== undefined && /^commentRange/.test(d.src[+m.dataset.x]?.localName) && d.src[+m.dataset.x].getAttribute("w:id") === id) m.remove(); t.remove(); })))]); }
  else if (/^(INS|DEL)$/.test(t.nodeName)) { if (!cur.calm && !(ed.by && t.dataset.by === ed.by)) change(Docx.changes($("page")).findIndex(c => c.includes(t))); }
  else if (t.nodeName === "A") { const u = t.getAttribute("href"); if (/^(https?:|mailto:|tel:)/i.test(u)) { const x = h("button", { onclick: () => { $("toast").hidden = true; phone.link({ href: u }).catch(oops); } }, "Open " + (u.length > 40 ? u.slice(0, 39) + "…" : u)); $("toast").replaceChildren(x); $("toast").hidden = false; clearTimeout(toastTimer); toastTimer = setTimeout(() => $("toast").hidden = true, 5000); } }
  else if (t.classList.contains("eq")) equationSheet(t);
  else if (t.classList.contains("x")) toast("This part can't be changed here. It's kept just as it is.");
}

// ---------------------------------------------------------------------------------------------- the menu

function menu() {
  open(null, h("div.list", row("find", "Find and replace", finder), row("list", "Go to a heading", outline), Docx.changes($("page")).length ? row("pen", "Tracked changes", () => { cur.calm = false; notice(); change(0); }, "Accept or reject them one by one") : null, row("pen", ed.by ? "Stop tracking my changes" : "Track my changes", () => track(!ed.by), ed.by ? null : "Everything you add or take out is marked", !!ed.by), row("words", "Word count", () => { const c = ed.count(), n = x => x.toLocaleString(); open("Word count", h("p", `${n(c.words)} words, ${n(c.chars)} characters. About ${Math.max(1, Math.round(c.words / 230))} min to read.`)); }), row("eye", settings.laid ? "Phone view" : "Page view", () => { settings.laid = !settings.laid; kept("settings", settings); dress(); }, settings.laid ? "Text fits the screen" : "See it as it prints"), row("plus", "Text size on screen", () => { open("Text size on screen", h("input", { type: "range", min: 0.8, max: 2, step: 0.05, value: settings.zoom, oninput: e => { settings.zoom = +e.target.value; settings.laid = false; kept("settings", settings); dress(); } })); }), row("setup", "Page set-up", setup, "Paper, margins, header and footer"), row("moon", root.classList.contains("night") ? "White paper" : "Dark paper", () => { settings.paper = root.classList.contains("night") ? "white" : "night"; kept("settings", settings); dress(); }), row("pen", "Rename", rename)));
}
const outline = () => { const l = ed.heads(); open("Headings", l.length ? h("div.list", l.map(b => { const x = h("button", { onclick: () => { shut(); b.scrollIntoView({ block: "start", behavior: "smooth" }); } }, h("span", b.textContent)); x.style.paddingLeft = 6 + 16 * Math.max(0, +(b.nodeName[1] || 1) - 1) + "px"; return x; })) : h("p", "Headings show here. Give some text a heading style to make one.")); };
async function rename() { const f = await ask("Rename", field("Name", "name", { value: stem(cur.name), maxLength: 120, required: true }), "Rename"); if (!f) return; const n = safe(f.name); if (cur.uri || cur.locked) { toast("Files that live elsewhere are renamed in your files app. Share → Save to your files makes one with a new name."); return; } cur.name = n + ext(cur.name); if (cur.id) { const r = await phone.rename({ id: cur.id, name: cur.name }); cur.id = r?.id || cur.id; cur.name = r?.name || cur.name; } title(); }
async function setup() {
  const s = cur.d.setup(), sizes = { A4: [11906, 16838], Letter: [12240, 15840], Legal: [12240, 20160], A5: [8391, 11906], A3: [16838, 23811] }, land = s.w > s.h, now = Object.entries(sizes).find(([, [a, b]]) => Math.abs(Math.min(s.w, s.h) - a) < 60 && Math.abs(Math.max(s.w, s.h) - b) < 60)?.[0], ms = { Normal: 1440, Narrow: 720, Wide: 2160 }, m = Object.entries(ms).find(([, v]) => v === s.left && v === s.top)?.[0];
  const sel = (l, n, o, v) => h("label", l, h("select", { name: n }, o.map(x => h("option", { value: x, selected: x === v }, x))));
  const f = await ask("Page set-up", [sel("Paper", "p", [...(now ? [] : ["As it is"]), ...Object.keys(sizes)], now || "As it is"), sel("Direction", "d", ["Portrait", "Landscape"], land ? "Landscape" : "Portrait"), sel("Margins", "m", [...(m ? [] : ["As they are"]), ...Object.keys(ms)], m || "As they are"), field("Header", "header", { value: s.header, maxLength: 200 }), field("Footer", "footer", { value: s.footer, maxLength: 200 }), h("p", "{page} and {pages} become the page number and how many there are.")], "Save"); if (!f) return;
  let [a, b] = sizes[f.p] || [Math.min(s.w, s.h), Math.max(s.w, s.h)]; if (f.d === "Landscape") [a, b] = [b, a]; const o = { w: a, h: b, header: f.header.trim(), footer: f.footer.trim() }; if (ms[f.m]) for (const k of ["top", "right", "bottom", "left"]) o[k] = ms[f.m]; cur.d.setSetup(o); lay(); changed();
}
function finder() {
  const f = $("finder"); f.hidden = false; let i = 0; const q = h("input", { placeholder: "Find", type: "search", enterKeyHint: "search", autocapitalize: "none", oninput: () => { i = 0; look(); }, onkeydown: e => { if (e.key === "Enter") { e.preventDefault(); step(1); } } }), w = h("input", { placeholder: "Replace with", autocapitalize: "none" }), n = h("small"), say = c => n.textContent = c ? `${i + 1} of ${c}` : q.value ? "None" : "";
  const look = () => { const c = ed.find(q.value); if (i >= c) i = 0; say(c); if (c) ed.hit(i); }, step = d => { const c = ed.hits?.length; if (!c) return; i = (i + d + c) % c; say(c); ed.hit(i); };
  f.replaceChildren(q, n, h("button", { "aria-label": "Previous", onclick: () => step(-1) }, icon("up")), h("button", { "aria-label": "Next", onclick: () => step(1) }, icon("down")), h("button", { "aria-label": "Close", onclick: () => { f.hidden = true; ed.unfind(); } }, icon("x")), w, h("button.line", { onclick: () => { ed.replace(i, w.value); look(); } }, "Replace"), h("button.line", { onclick: () => { const c = ed.replaceAll(w.value); look(); toast(`${c} replaced.`); } }, "All")); q.focus();
}

// ------------------------------------------------------------------------------------------------- start

const DO = { home: async () => { if (await leave()) await home(); }, undo: () => ed.undo(), redo: () => ed.redo(), save, share: shareMenu, menu, rename };
/** The phone's back button. False if there's nothing to go back from. */
window.quillBack = () => { if (sheet) { shut(); return true; } if (!$("finder").hidden) { $("finder").hidden = true; ed.unfind(); return true; } if (cur) { tried(DO.home)(); return true; } return false; };
window.quillPending = tried(async () => { const f = await phone.pending(); if (f?.bytes) await take(f); });
/** The app is going out of sight, or (moving) is about to be built again by the phone: then everything open goes to the next one as it is. */
window.quillKeep = async moving => {
  if (cur) ed.flush();
  if (!moving) { try { if (cur?.dirty) { clearTimeout(timer); await keep(); } } catch (e) { oops(e); } kept("here", cur?.id && !cur.uri ? { id: cur.id, name: cur.name, top: document.querySelector(".scroll").scrollTop } : null); return; }
  if (!cur) { kept("moving", null); return; }
  clearTimeout(timer); kept("moving", { since: Date.now() });
  try {
    if (busy) await busy; clearTimeout(timer); const c = cur, { d, ...rest } = c, top = document.querySelector(".scroll").scrollTop, r = await phone.write({ name: ".moving.docx" }, await d.save($("page"), {}));
    cur = null; kept("moving", { file: r.id, top, doc: rest });
  } catch (e) { console.warn(e); kept("moving", null); }
};
/** What was open when the phone stopped or rebuilt the app. */
async function back() {
  let m = kept("moving"); while (m && !m.file && Date.now() - m.since < 4500) { await new Promise(ok => setTimeout(ok, 80)); m = kept("moving"); } kept("moving", null);
  const to = top => requestAnimationFrame(() => document.querySelector(".scroll").scrollTop = top || 0);
  if (m?.file) { const f = await phone.read({ id: m.file }), o = await openAny("x.docx", f.bytes, $("page")); await show({ ...o, ...m.doc }); to(m.top); phone.remove({ id: m.file }).catch(() => {}); if (cur.dirty) { const c = cur; clearTimeout(timer); timer = setTimeout(() => { if (cur === c) keep().catch(oops); }, 1200); } return true; }
  const h = kept("here"); if (h && !kept("draft")) { await openOwn(h); to(h.top); return true; } return false;
}
document.addEventListener("visibilitychange", () => { if (document.hidden) window.quillKeep(); });
addEventListener("error", e => toast("Something went wrong: " + e.message)); addEventListener("unhandledrejection", e => oops(e.reason));

async function start() {
  for (const i of document.querySelectorAll("i[data-i]")) i.replaceWith(icon(i.dataset.i)); for (const b of document.querySelectorAll("[data-do]")) { b.addEventListener("pointerdown", e => { if (/undo|redo/.test(b.dataset.do)) e.preventDefault(); }); b.addEventListener("click", tried(() => DO[b.dataset.do]())); }
  Docx.blank = new Uint8Array(await (await fetch("new.docx")).arrayBuffer()); Docx.model = new Docx(Docx.blank);
  ed = new Editor($("page"), changed); ed.tapped = tapped; ed.trouble = toast; window.quill = { ed, get cur() { return cur; }, take, keep, bytesAs }; dress();
  let t; document.addEventListener("selectionchange", () => { if (!cur || $("work").hidden) return; clearTimeout(t); t = setTimeout(() => { if (cur && ed.range()) tools(); }, 90); });
  if (location.search === "?try") { (await import("./try.js")).default(phone); return; }
  await home(); if (location.search === "?back" && await back().catch(e => { console.warn(e); return false; })) return; const dr = kept("draft");
  if (dr) { try { const f = await phone.read({ id: dr.id }), a = await choose("Carry on where you left off?", `EDX Quill closed before your changes to “${stem(dr.name)}” were saved.`, [["yes", "Carry on", "doc"], ["no", "Throw them away", "trash"]]); if (a === "yes") { const o = await openAny("x.docx", f.bytes, $("page")); await show({ ...o, kind: dr.kind, name: dr.name, uri: dr.uri, locked: dr.locked, draft: dr.id, id: null }); cur.dirty = true; title(); return; } if (a === "no") await dropDraft({ draft: dr.id }); } catch { kept("draft", null); } }
  await window.quillPending();
  if (!native && "serviceWorker" in navigator && location.protocol === "https:") navigator.serviceWorker.register("sw.js").catch(() => {});
}
start().catch(oops);
