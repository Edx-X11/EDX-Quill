// What try.sh runs inside the real app: makes a document, saves it every way there is, and reads it back.
import { Docx, drawn } from "./docx.js";
import { openAny } from "./other.js";

export default async function (phone) {
  const said = [], log = s => said.push(s), is = (what, ok) => { log((ok ? "ok " : "NOT ") + what); }, page = document.getElementById("page"), wait = ms => new Promise(r => setTimeout(r, ms));
  try {
    for (const x of (await phone.list()).docs) await phone.remove({ id: x.id });
    const click = async (sel, words) => { const e = [...document.querySelectorAll(sel)].find(x => !words || x.textContent.includes(words)); if (!e) throw new Error("no " + sel + " " + (words || "")); e.click(); await wait(350); };
    for (const b of document.querySelectorAll("#home button")) b.remove();
    // the home screen isn't drawn in this mode, so go back to it once
    document.querySelector("#work").hidden = false; await click("[data-do=home]"); await wait(300);
    await click(".starts button", "Notes"); is("a template opened", /Meeting notes/.test(page.textContent));
    const ed = window.quill.ed, p = [...page.querySelectorAll("p")].at(-1); ed.caretEnd(p); ed.edit(() => ed.insertText("Typed on a phone: café 🐑"));
    ed.table(2, 2); ed.insertText("cell"); const c = document.createElement("canvas"); c.width = 300; c.height = 200; const x = c.getContext("2d"); x.fillStyle = "#c46b78"; x.fillRect(0, 0, 300, 200);
    ed.caretEnd([...page.querySelectorAll(":scope > p")].at(-1)); await ed.addPicture(await drawn(c), "A pink box"); ed.note("A footnote"); ed.pageBreak(); ed.insertText("Page two");
    is("undo and redo", (() => { const h = page.innerHTML; ed.undo(); const u = page.innerHTML !== h; ed.redo(); return u && page.innerHTML === h; })());
    is("tracked changes one at a time", (() => { const q = document.createElement("div"); q.innerHTML = '<p>a<ins data-by="A">b</ins><ins data-by="A"><b>c</b></ins><del data-by="A">d</del><ins data-by="B">e</ins></p><p>f<ins data-by="A" class="end"></ins></p><p>g</p>'; const all = Docx.changes(q); if (all.length !== 4) return false; Docx.settleOne(all[3], false); if (q.children.length !== 2) return false; Docx.settleOne(all[0], true); Docx.settleOne(all[1], false); Docx.settleOne(all[2], false); return q.textContent === "abcdfg" && !q.querySelector("ins,del"); })());
    is("tracking: " + (() => { ed.by = "Me"; const b = page.querySelector("h2, h3") || page.querySelector("p"), was = b.textContent; ed.caretEnd(b); ed.within(b, () => ed.insertText(" more")); const n = Docx.changes(page).length; getSelection().setBaseAndExtent(b.firstChild, 0, b.firstChild, 2); ed.edit(() => ed.erase(true)); const c = page.cloneNode(true), q = page.cloneNode(true); Docx.settle(c, false); Docx.settle(q, true); const ok = n === 1 && Docx.changes(page).length === 2 && [...c.querySelectorAll("*")].some(x => x.textContent === was) && [...q.querySelectorAll("*")].some(x => x.textContent === was.slice(2) + " more"); Docx.settle(page, false); ed.by = null; window.tracked = ok; return ok ? "fine" : b.outerHTML; })(), window.tracked && !Docx.changes(page).length);
    ed.caretEnd([...page.querySelectorAll(":scope > p")].at(-1)); ed.equation(window.quill.cur.d.newEquation("x=\\frac{-b\\pm\\sqrt{b^2-4ac}}{2a}", true)); is("an equation", window.quill.cur.d.equation(page.querySelector(".eq")).tex === "x=\\frac{-b\\pm \\sqrt{b^2-4ac}}{2a}");
    await wait(2200); let l = (await phone.list()).docs; is("kept by itself: " + l.map(d => d.name).join(), l.length === 1 && l[0].name === "Notes.docx" && l[0].size > 3000);
    const f = await phone.read({ id: l[0].id }), again = document.createElement("div"), d = new Docx(f.bytes); d.render(again);
    is("the file has everything", /café 🐑/.test(again.textContent) && again.querySelectorAll("table").length === 1 && again.querySelectorAll("img").length === 1 && again.querySelectorAll(".fn").length === 1 && again.querySelectorAll(".eq math[display=block] mfrac").length === 1 && !!again.querySelector(".newpage"));
    for (const k of ["odt", "html", "md", "txt"]) { const b = await window.quill.bytesAs(k), q = document.createElement("div"), o = await openAny("a." + k, b, q).catch(e => ({ e })); is(k + " made and opened", !o.e && b.length > 60 && (/odt|html/.test(k) ? !!q.querySelector(".eq mfrac") : /4ac/.test(q.textContent))); await phone.write({ name: "Try." + k }, b); }
    const r = await phone.rename({ id: l[0].id, name: "Renamed.docx" }); l = (await phone.list()).docs; is("renamed", l.some(q => q.name === "Renamed.docx") && !l.some(q => q.name === "Notes.docx")); 
    const two = await phone.write({ name: "Renamed.docx" }, f.bytes); is("a name that's taken gets a number: " + two.name, two.name === "Renamed (2).docx" && two.id !== r.id); await phone.remove({ id: two.id });
    const big = new Uint8Array(6e6).map((_, i) => i * 7), bg = await phone.write({ name: ".big.docx" }, big), bb = (await phone.read({ id: bg.id })).bytes; is("six megabytes there and back", bb.length === big.length && bb[5999999] === big[5999999] && bb[1234567] === big[1234567]); await phone.remove({ id: bg.id });
    is("other places are closed", await phone.read({ id: "own:../../secret" }).then(() => false, () => true) && await phone.readUri({ uri: "file:///etc/hosts" }).then(() => false, () => true));
    const old = new Uint8Array(await (await fetch("rich.doc")).arrayBuffer()), op = document.createElement("div"), od = await openAny("rich.doc", old, op); is("an old Word file", od.kind === "doc" && op.querySelectorAll("img").length === 2 && !!op.querySelector("td[rowspan='3']") && /日本 🐑/.test(op.textContent) && od.d.setup().header === "Loch notes" && od.d.comments.size === 1);
    const kept = await phone.write({ name: "Old.doc" }, old); await click("[data-do=home]"); await click(".docs button", "Old"); await wait(600); ed.caretEnd(page.querySelector("p")); ed.edit(() => ed.insertText(" changed")); await wait(2600);
    const both = (await phone.list()).docs.filter(q => /^Old\./.test(q.name)), was = (await phone.read({ id: kept.id })).bytes; is("its changes go in a new document: " + both.map(q => q.name).join(), both.length === 2 && was.length === old.length && was[0] === 0xd0);
    for (const q of both) await phone.remove({ id: q.id });
    const s = d.setup(), pdf = (await phone.pdf({ quiet: true, name: "Try.pdf", title: "Try", ...s, header: "Top", footer: "{page} of {pages}" })).bytes; is("a PDF: " + pdf?.length, !!pdf && String.fromCharCode(...pdf.slice(0, 5)) === "%PDF-" && pdf.length > 5000); if (pdf) await phone.write({ name: "Try.pdf.txt" }, pdf);
  } catch (e) { log("NOT finished: " + e.message + " " + (e.stack || "").split("\n").slice(0, 3).join(" ")); }
  await phone.write({ name: "result.txt" }, new TextEncoder().encode(said.join("\n") + "\n")); window.tried = said;
  document.querySelector(".scroll").scrollTop = 0;
}
