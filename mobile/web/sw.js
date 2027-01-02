// Keeps the web version working without a connection. The newest version is fetched whenever there is one.
const NAME = "quill-1";
self.addEventListener("install", e => { self.skipWaiting(); e.waitUntil(caches.open(NAME).then(c => c.addAll(["./", "app.css", "app.js", "bridge.js", "doc.js", "docx.js", "editor.js", "other.js", "repair.js", "track.js", "tex.js", "zip.js", "new.docx", "icon.png", "app.webmanifest"]))); });
self.addEventListener("activate", e => e.waitUntil(self.clients.claim()));
self.addEventListener("fetch", e => { if (e.request.method !== "GET" || new URL(e.request.url).origin !== location.origin) return; e.respondWith(fetch(e.request).then(r => { if (r.ok) { const c = r.clone(); e.waitUntil(caches.open(NAME).then(x => x.put(e.request, c))); } return r; }).catch(() => caches.match(e.request, { ignoreSearch: true }))); });
