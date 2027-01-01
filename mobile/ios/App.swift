import PhotosUI
import UIKit
import UniformTypeIdentifiers
import WebKit

// The same editor as on Android and the web, with the iPhone's files, share sheet and printing joined on.

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ app: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.rootViewController = Page()
        w.makeKeyAndVisible()
        window = w
        return true
    }

    func application(_ app: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        guard url.isFileURL else { return false }
        (window?.rootViewController as? Page)?.take(url)
        return true
    }

    func applicationDidEnterBackground(_ app: UIApplication) {
        // a moment to finish writing what was being typed
        let t = app.beginBackgroundTask()
        (window?.rootViewController as? Page)?.keep()
        DispatchQueue.main.asyncAfter(deadline: .now() + 4) { app.endBackgroundTask(t) }
    }
}

struct Said: Error { let text: String }

final class Page: UIViewController, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler, WKURLSchemeHandler, UIDocumentPickerDelegate, PHPickerViewControllerDelegate {
    private var web: WKWebView!
    private var coming: [Int: Data] = [:]
    private var going: [String: Data] = [:]
    private var count = 0
    private var asking: (id: Int, op: String)?
    private var saving: URL?
    private var waiting: URL?
    private var up = false
    private var night = true
    private let files = Shelf()

    override var preferredStatusBarStyle: UIStatusBarStyle { night ? .lightContent : .darkContent }

    override func viewDidLoad() {
        super.viewDidLoad()
        let c = WKWebViewConfiguration()
        c.setURLSchemeHandler(self, forURLScheme: "quill")
        c.userContentController.add(self, name: "quill")
        web = WKWebView(frame: view.bounds, configuration: c)
        web.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        web.navigationDelegate = self
        web.uiDelegate = self
        web.isOpaque = false
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.scrollView.isScrollEnabled = false
        view.addSubview(web)
        look(traitCollection.userInterfaceStyle == .dark)
        load()
    }

    private func load() {
        up = false
        let trying = CommandLine.arguments.contains("--try") ? "?try" : ""
        web.load(URLRequest(url: URL(string: "quill://app/index.html" + trying)!))
    }

    func webViewWebContentProcessDidTerminate(_ v: WKWebView) { load() } // what was being written comes back as a draft

    func webView(_ v: WKWebView, decidePolicyFor a: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let u = a.request.url else { return decisionHandler(.cancel) }
        if u.scheme == "quill" || u.scheme == "about" { return decisionHandler(.allow) }
        decisionHandler(.cancel)
        link(u)
    }

    // ---------------------------------------------------------------------------------------- the app's own pages

    func webView(_ v: WKWebView, start task: WKURLSchemeTask) {
        let u = task.request.url!, p = u.path
        var d: Data?
        if p.hasPrefix("/blob/") { d = going.removeValue(forKey: String(p.dropFirst(6))) } else if !p.contains("..") { d = try? Data(contentsOf: Bundle.main.bundleURL.appendingPathComponent("web" + p)) }
        let types = ["html": "text/html", "js": "text/javascript", "css": "text/css", "png": "image/png", "webmanifest": "application/manifest+json"]
        let r = HTTPURLResponse(url: u, statusCode: d == nil ? 404 : 200, httpVersion: "HTTP/1.1", headerFields: ["Content-Type": types[u.pathExtension] ?? "application/octet-stream", "Content-Length": String(d?.count ?? 0), "Cache-Control": "no-store"])!
        task.didReceive(r)
        if let d { task.didReceive(d) }
        task.didFinish()
    }

    func webView(_ v: WKWebView, stop task: WKURLSchemeTask) {}

    // ------------------------------------------------------------------------------------------------ answers

    private func js(_ s: String) { DispatchQueue.main.async { self.web.evaluateJavaScript(s) } }
    private func json(_ o: Any) -> String { (try? JSONSerialization.data(withJSONObject: o, options: .fragmentsAllowed)).flatMap { String(data: $0, encoding: .utf8) } ?? "null" }

    private func answer(_ id: Int, _ o: [String: Any] = [:], _ d: Data? = nil) {
        DispatchQueue.main.async {
            var o = o
            if let d {
                self.count += 1
                self.going[String(self.count)] = d
                o["blob"] = "quill://app/blob/\(self.count)"
            }
            self.js("window.quillReply(\(id),true,\(self.json(o)))")
        }
    }

    private func refuse(_ id: Int, _ e: Error) {
        NSLog("EDXQuill refused: %@", String(describing: e))
        js("window.quillReply(\(id),false,\(json((e as? Said)?.text ?? "That didn't work.")))")
    }

    func userContentController(_ c: WKUserContentController, didReceive m: WKScriptMessage) {
        guard let b = m.body as? [String: Any], let id = b["id"] as? Int else { return }
        if let s = b["chunk"] as? String { coming[id, default: Data()].append(Data(base64Encoded: s) ?? Data()); return }
        guard let op = b["op"] as? String else { return }
        let a = b["args"] as? [String: Any] ?? [:], d = coming.removeValue(forKey: id), s = { (k: String) in a[k] as? String ?? "" }
        let off = { (f: @escaping () throws -> Void) in self.files.queue.async { do { try f() } catch { self.refuse(id, error) } } }
        let need = { () throws -> Data in if let d { return d }; throw Said(text: "There was nothing to save.") }
        switch op {
        case "list": off { self.answer(id, self.files.list()) }
        case "read": off { let (x, t) = try self.files.read(s("id")); self.answer(id, ["when": t], x) }
        case "write": off { self.answer(id, try self.files.write(a["id"] as? String, s("name"), a["seen"] as? Double ?? 0, need())) }
        case "rename": off { self.answer(id, try self.files.rename(s("id"), s("name"))) }
        case "remove": off { try self.files.remove(s("id")); self.answer(id) }
        case "readUri": off { self.answer(id, ["locked": false], try self.files.outside(s("uri")) { try Data(contentsOf: $0) }) }
        case "writeUri": off { let x = try need(); try self.files.outside(s("uri")) { try x.write(to: $0) }; self.answer(id) }
        case "untree": files.leave(); answer(id)
        case "look": look(a["night"] as? Bool ?? true); answer(id)
        case "link": if let u = URL(string: s("href")) { link(u) }; answer(id)
        case "pending": pending(id)
        case "share": do { let u = try files.place(s("name")); try need().write(to: u); send(u); answer(id) } catch { refuse(id, error) }
        case "pdf": do {
            let u = try files.place(s("name")), x = Paper(web, a, fixed: true).file()
            if a["quiet"] as? Bool == true { answer(id, [:], x) } else { try x.write(to: u); send(u); answer(id) }
        } catch { refuse(id, error) }
        case "print":
            let p = UIPrintInteractionController.shared, i = UIPrintInfo(dictionary: nil)
            i.jobName = s("title")
            p.printInfo = i
            p.printPageRenderer = Paper(web, a, fixed: false)
            p.present(animated: true)
            answer(id)
        case "open":
            let t = ["docx", "doc", "odt", "rtf", "md", "markdown", "html", "htm", "txt"].compactMap { UTType(filenameExtension: $0) } + [.plainText, .text]
            show(id, op, UIDocumentPickerViewController(forOpeningContentTypes: t))
        case "tree": show(id, op, UIDocumentPickerViewController(forOpeningContentTypes: [.folder]))
        case "saveAs": do { let u = try files.place(s("name")); try need().write(to: u); saving = u; show(id, op, UIDocumentPickerViewController(forExporting: [u], asCopy: true)) } catch { refuse(id, error) }
        case "image":
            var c = PHPickerConfiguration()
            c.filter = .images
            let p = PHPickerViewController(configuration: c)
            p.delegate = self
            asking = (id, op)
            present(p, animated: true)
        default: refuse(id, Said(text: "This version can't do that."))
        }
    }

    // ------------------------------------------------------------------------------------- the phone's screens

    private func show(_ id: Int, _ op: String, _ p: UIDocumentPickerViewController) {
        if let a = asking { answer(a.id) }
        asking = (id, op)
        p.delegate = self
        present(p, animated: true)
    }

    func documentPickerWasCancelled(_ p: UIDocumentPickerViewController) { if let a = asking { asking = nil; answer(a.id) } }

    func documentPicker(_ p: UIDocumentPickerViewController, didPickDocumentsAt l: [URL]) {
        guard let a = asking else { return }
        asking = nil
        guard let u = l.first else { return answer(a.id) }
        files.queue.async {
            do {
                switch a.op {
                case "tree": self.answer(a.id, ["name": try self.files.use(u)])
                case "saveAs": self.answer(a.id, ["name": u.lastPathComponent, "uri": self.files.mark(u) as Any? ?? NSNull()])
                default: let (o, d) = try self.files.open(u); self.answer(a.id, o, d)
                }
            } catch { self.refuse(a.id, error) }
        }
    }

    func picker(_ p: PHPickerViewController, didFinishPicking l: [PHPickerResult]) {
        p.dismiss(animated: true)
        guard let a = asking else { return }
        asking = nil
        guard let x = l.first?.itemProvider else { return answer(a.id) }
        x.loadDataRepresentation(forTypeIdentifier: UTType.image.identifier) { d, e in
            guard let d, d.count > 12 else { return self.refuse(a.id, Said(text: "That picture can't be read.")) }
            // iPhones take photos in a kind that Word can't show
            if [0x89, 0xff, 0x47].contains(d[d.startIndex]) { return self.answer(a.id, ["name": x.suggestedName ?? "Picture"], d) }
            guard let j = UIImage(data: d)?.jpegData(compressionQuality: 0.9) else { return self.refuse(a.id, Said(text: "That picture can't be read.")) }
            self.answer(a.id, ["name": x.suggestedName ?? "Picture"], j)
        }
    }

    private func send(_ u: URL) {
        let s = UIActivityViewController(activityItems: [u], applicationActivities: nil)
        s.popoverPresentationController?.sourceView = view
        s.popoverPresentationController?.sourceRect = CGRect(x: view.bounds.maxX - 60, y: 60, width: 1, height: 1)
        present(s, animated: true)
    }

    private func link(_ u: URL) { if ["https", "http", "mailto", "tel"].contains(u.scheme ?? "") { UIApplication.shared.open(u) } }

    private func look(_ dark: Bool) {
        night = dark
        view.backgroundColor = dark ? UIColor(red: 0x16 / 255, green: 0x0c / 255, blue: 0x12 / 255, alpha: 1) : UIColor(red: 0xfb / 255, green: 0xf4 / 255, blue: 0xf5 / 255, alpha: 1)
        web.backgroundColor = view.backgroundColor
        setNeedsStatusBarAppearanceUpdate()
    }

    // ------------------------------------------------------------------------------------- from other apps

    func take(_ u: URL) { waiting = u; if up { js("window.quillPending()") } }
    func keep() { js("window.quillKeep&&window.quillKeep()") }

    private func pending(_ id: Int) {
        up = true
        guard let u = waiting else { return answer(id) }
        waiting = nil
        files.queue.async { do { let (o, d) = try self.files.open(u); self.answer(id, o, d) } catch { self.refuse(id, error) } }
    }
}

/// The document as pages, with its own margins, header and footer.
final class Paper: UIPrintPageRenderer {
    private let fixed: CGRect?
    private let edge: UIEdgeInsets
    private let top: String, foot: String

    init(_ web: WKWebView, _ a: [String: Any], fixed: Bool) {
        let n = { (k: String, or: Double) in CGFloat((a[k] as? Double ?? or) / 20) }
        self.fixed = fixed ? CGRect(x: 0, y: 0, width: n("w", 11906), height: n("h", 16838)) : nil
        edge = UIEdgeInsets(top: n("top", 1440), left: n("left", 1440), bottom: n("bottom", 1440), right: n("right", 1440))
        top = a["header"] as? String ?? ""
        foot = a["footer"] as? String ?? ""
        super.init()
        let f = web.viewPrintFormatter()
        f.perPageContentInsets = fixed ? .zero : edge
        addPrintFormatter(f, startingAtPageAt: 0)
    }

    override var paperRect: CGRect { fixed ?? super.paperRect }
    override var printableRect: CGRect { fixed?.inset(by: edge) ?? super.printableRect }

    override func drawPage(at i: Int, in r: CGRect) {
        super.drawPage(at: i, in: r)
        let p = NSMutableParagraphStyle()
        p.alignment = .center
        for (s, y) in [(top, paperRect.minY + 28), (foot, paperRect.maxY - 42)] where !s.isEmpty {
            let t = s.replacingOccurrences(of: "{pages}", with: String(numberOfPages)).replacingOccurrences(of: "{page}", with: String(i + 1)).replacingOccurrences(of: "\t", with: "    ")
            (t as NSString).draw(in: CGRect(x: paperRect.minX + edge.left, y: y, width: paperRect.width - edge.left - edge.right, height: 16), withAttributes: [.font: UIFont.systemFont(ofSize: 9), .foregroundColor: UIColor.darkGray, .paragraphStyle: p])
        }
    }

    func file() -> Data {
        let d = NSMutableData()
        UIGraphicsBeginPDFContextToData(d, paperRect, nil)
        prepare(forDrawingPages: NSRange(location: 0, length: numberOfPages))
        for i in 0..<max(1, numberOfPages) {
            UIGraphicsBeginPDFPage()
            drawPage(at: i, in: UIGraphicsGetPDFContextBounds())
        }
        UIGraphicsEndPDFContext()
        return d as Data
    }
}

/// The app's documents: in its own folder, which the Files app shows, or in one the person chose for syncing.
final class Shelf {
    let queue = DispatchQueue(label: "files")
    private let fm = FileManager.default
    private var own: URL { fm.urls(for: .documentDirectory, in: .userDomainMask)[0] }
    private var inside: URL { let u = fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]; try? fm.createDirectory(at: u, withIntermediateDirectories: true); return u }

    static func clean(_ n: String) -> String {
        var s = String(n.map { "/\\:*?\"<>|".contains($0) || $0.isNewline ? " " : $0 }).trimmingCharacters(in: .whitespacesAndNewlines.union(.controlCharacters))
        if s.count > 150 { s = String(s.suffix(150)) }
        return s.isEmpty || s == "." || s == ".." ? "Document.docx" : s
    }

    /// Somewhere for a file on its way to another app. iOS clears it by itself.
    func place(_ name: String) throws -> URL {
        let d = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try fm.createDirectory(at: d, withIntermediateDirectories: true)
        return d.appendingPathComponent(Shelf.clean(name))
    }

    private func when(_ u: URL) -> Double { ((try? fm.attributesOfItem(atPath: u.path)[.modificationDate] as? Date)?.timeIntervalSince1970 ?? 0).rounded(.down) * 1000 }

    // ------------------------------------------------------------------------------------- the synced folder

    func use(_ u: URL) throws -> String {
        guard let m = mark(u) else { throw Said(text: "That folder can't be used.") }
        UserDefaults.standard.set(m, forKey: "tree")
        return u.lastPathComponent
    }

    func leave() { UserDefaults.standard.removeObject(forKey: "tree") }

    /// Does something in the synced folder, if there is one and it can be reached.
    private func tree<T>(_ f: (URL) throws -> T) throws -> T? {
        guard let m = UserDefaults.standard.string(forKey: "tree") else { return nil }
        return try outside(m, f)
    }

    func mark(_ u: URL) -> String? {
        let open = u.startAccessingSecurityScopedResource()
        defer { if open { u.stopAccessingSecurityScopedResource() } }
        return (try? u.bookmarkData(options: .minimalBookmark))?.base64EncodedString()
    }

    /// Does something with a file or folder the person chose earlier.
    func outside<T>(_ mark: String, _ f: (URL) throws -> T) throws -> T {
        var old = false
        guard let d = Data(base64Encoded: mark), let u = try? URL(resolvingBookmarkData: d, bookmarkDataIsStale: &old) else { throw Said(text: "That has moved, or iOS won't let EDX Quill open it any more. Choose it again.") }
        let open = u.startAccessingSecurityScopedResource()
        defer { if open { u.stopAccessingSecurityScopedResource() } }
        // iCloud Drive and other apps are told, so nobody reads half a file
        var e: NSError?, r: Result<T, Error> = .failure(Said(text: "That can't be reached just now."))
        NSFileCoordinator().coordinate(writingItemAt: u, options: .forMerging, error: &e) { x in r = Result { try f(x) } }
        return try r.get()
    }

    func open(_ u: URL) throws -> ([String: Any], Data) {
        let on = u.startAccessingSecurityScopedResource()
        defer { if on { u.stopAccessingSecurityScopedResource() } }
        var e: NSError?, d: Data?
        NSFileCoordinator().coordinate(readingItemAt: u, options: [], error: &e) { d = try? Data(contentsOf: $0) }
        guard let d else { throw Said(text: "That file can't be opened.") }
        if d.count > 200_000_000 { throw Said(text: "That file is too big to open on a phone.") }
        let w = fm.isWritableFile(atPath: u.path) && !u.path.contains("/Inbox/") // the inbox is for copies from other apps
        var o: [String: Any] = ["name": u.lastPathComponent, "locked": !w]
        if w, let m = mark(u) { o["uri"] = m }
        return (o, d)
    }

    // ----------------------------------------------------------------------------------------- the documents

    private func at<T>(_ id: String, _ f: (URL) throws -> T) throws -> T {
        let n = String(id.dropFirst(id.hasPrefix("tree:") ? 5 : 4))
        guard !n.isEmpty, !n.contains("/"), n != ".." else { throw Said(text: "That document isn't here.") }
        if id.hasPrefix("tree:") {
            guard let r = try tree({ try f($0.appendingPathComponent(n)) }) else { throw Said(text: "EDX Quill can't reach the synced folder any more. Choose it again in Settings.") }
            return r
        }
        return try f((n.hasPrefix(".") ? inside : own).appendingPathComponent(n))
    }

    private func inFolder(_ d: URL, _ pre: String) -> [[String: Any]] {
        let kinds = ["docx", "doc", "odt", "txt", "md", "markdown", "rtf", "html", "htm"]
        return ((try? fm.contentsOfDirectory(at: d, includingPropertiesForKeys: [.fileSizeKey, .isRegularFileKey], options: .skipsHiddenFiles)) ?? []).filter { kinds.contains($0.pathExtension.lowercased()) && !$0.lastPathComponent.hasPrefix("~$") }
            .map { ["id": pre + $0.lastPathComponent, "name": $0.lastPathComponent, "size": (try? $0.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0, "when": when($0)] }
    }

    func list() -> [String: Any] {
        var o: [String: Any] = [:], l = inFolder(own, "own:")
        if let t = try? tree({ ($0.lastPathComponent, self.inFolder($0, "tree:")) }) { o["folder"] = t.0; l += t.1 }
        o["docs"] = l
        return o
    }

    func read(_ id: String) throws -> (Data, Double) { try at(id) { u in guard let d = try? Data(contentsOf: u) else { throw Said(text: "That document isn't here any more.") }; return (d, self.when(u)) } }

    private func free(_ d: URL, _ name: String) -> URL {
        var u = d.appendingPathComponent(name), i = 2
        let e = u.pathExtension, stem = u.deletingPathExtension().lastPathComponent
        while fm.fileExists(atPath: u.path) && !name.hasPrefix(".") { u = d.appendingPathComponent("\(stem) (\(i))" + (e.isEmpty ? "" : "." + e)); i += 1 }
        return u
    }

    func write(_ id: String?, _ name: String, _ seen: Double, _ b: Data) throws -> [String: Any] {
        let n = Shelf.clean(name), said = { (pre: String, u: URL) -> [String: Any] in ["id": pre + u.lastPathComponent, "name": u.lastPathComponent, "when": self.when(u)] }
        if let id {
            return try at(id) { u in
                let now = self.when(u), pre = id.hasPrefix("tree:") ? "tree:" : "own:"
                if pre == "tree:", seen > 0, now > 0, now != seen { // it was changed elsewhere meanwhile: both are kept
                    let e = u.pathExtension, c = self.free(u.deletingLastPathComponent(), u.deletingPathExtension().lastPathComponent + " (from this phone)." + e)
                    try b.write(to: c, options: .atomic)
                    return said(pre, c).merging(["copy": true]) { $1 }
                }
                try b.write(to: u, options: .atomic)
                return said(pre, u)
            }
        }
        if !n.hasPrefix("."), let r = try tree({ d -> [String: Any] in let u = self.free(d, n); try b.write(to: u, options: .atomic); return said("tree:", u) }) { return r }
        let u = free(n.hasPrefix(".") ? inside : own, n)
        try b.write(to: u, options: .atomic)
        return said("own:", u)
    }

    func rename(_ id: String, _ name: String) throws -> [String: Any] {
        try at(id) { u in
            let n = Shelf.clean(name), to = u.lastPathComponent == n ? u : self.free(u.deletingLastPathComponent(), n)
            if to != u { try self.fm.moveItem(at: u, to: to) }
            return ["id": (id.hasPrefix("tree:") ? "tree:" : "own:") + to.lastPathComponent, "name": to.lastPathComponent]
        }
    }

    func remove(_ id: String) throws { try at(id) { try self.fm.removeItem(at: $0) } }
}
