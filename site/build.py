#!/usr/bin/env python3
"""Builds the EDX Quill website into a folder for GitHub Pages.

    python3 site/build.py --out _site [--release release.json] [--repo Edx-X11/EDX-Quill]

release.json is GitHub's answer for the latest release (gh api repos/OWNER/REPO/releases/latest). Without it the
download buttons point at the releases page. Every link inside the site is relative, so it works at any address.
"""
import argparse
import datetime
import html
import json
import shutil
from pathlib import Path

HERE = Path(__file__).resolve().parent


def size(n):
    return f"{n / 1_000_000:.0f} MB" if n >= 1_000_000 else f"{max(1, n // 1000)} KB"


# what each download is, by the end of its file name
KINDS = [
    ("windows-x64.msi", "windows", "Windows 10 and 11", "Installer (.msi). Installs for you only, no admin password."),
    ("windows-x64-portable.zip", "windows", "Windows, portable", "Unzip anywhere, even a USB stick, and run EDX Quill.exe."),
    ("mac-apple-silicon.dmg", "mac", "Mac with Apple silicon", "M1 and newer (most Macs from late 2020). Open it and drag EDX Quill to Applications."),
    ("mac-intel.dmg", "mac", "Mac with an Intel processor", "Older Macs. Open it and drag EDX Quill to Applications."),
    ("android.apk", "android", "Android 8 and later", "Open it on the phone. Android asks you to allow installs from your browser."),
    ("ios-unsigned.ipa", "ios", "iPhone and iPad", "Needs AltStore or Sideloadly. Or use the browser version: nothing to install."),
    ("x86_64.AppImage", "linux", "Linux, any distribution", "AppImage. Make it executable, then double-click it."),
    ("_amd64.deb", "linux", "Debian, Ubuntu, Mint", "sudo apt install ./ the file, then find it under Office."),
    ("linux-x86_64.tar.gz", "linux", "Linux, portable", "Unpack it and run edx-quill/bin/edx-quill."),
    ("aarch64.AppImage", "linux-arm", "Linux on ARM", "For a Raspberry Pi and others, 64-bit. Make it executable, then double-click it."),
    ("_arm64.deb", "linux-arm", "Raspberry Pi OS, Debian or Ubuntu on ARM", "sudo apt install ./ the file, then find it under Office."),
    ("linux-aarch64.tar.gz", "linux-arm", "Linux on ARM, portable", "Unpack it and run edx-quill/bin/edx-quill."),
    ("x86_64.flatpak", "linux", "Linux, as a Flatpak", "flatpak install --user the file. It fetches the runtime from Flathub by itself."),
    ("_amd64.snap", "linux", "Linux, as a snap", "sudo snap install --dangerous the file."),
    (".jar", "java", "Anything with Java 21", "java -jar the file. No Java bundled."),
]


def downloads(release, repo):
    page = f"https://github.com/{repo}/releases/latest"
    if not release or not release.get("assets"):
        return None, page, []
    files = []
    for suffix, os_, label, how in KINDS:
        for a in release["assets"]:
            if a["name"].endswith(suffix):
                files.append({"name": a["name"], "url": a["browser_download_url"], "size": size(a["size"]),
                              "os": os_, "label": label, "how": how})
                break
    sums = next((a["browser_download_url"] for a in release["assets"] if a["name"] == "SHA256SUMS"), None)
    version = release.get("tag_name", "").lstrip("v")
    return {"version": version, "sums": sums, "date": release.get("published_at", "")[:10]}, release.get("html_url", page), files


def esc(s):
    return html.escape(s, quote=True)


SITE = "https://quill.etworks.xyz/"


def jsonld(info, release_page):
    """What search engines read as "this is a free app, by this person", so a search can show it as software."""
    data = {
        "@context": "https://schema.org",
        "@type": "SoftwareApplication",
        "@id": SITE + "#app",
        "name": "EDX Quill",
        "alternateName": ["EDX-Quill", "E_DX Quill"],
        "description": "A free, open-source document editor for Windows, macOS and Linux that opens Word files "
                       "(.docx and .doc) and Google Docs, and exports PDF, HTML and Markdown.",
        "url": SITE,
        "applicationCategory": "BusinessApplication",
        "applicationSubCategory": "Word processor",
        "operatingSystem": "Windows 10, Windows 11, macOS 11+, Linux",
        "isAccessibleForFree": True,
        "offers": {"@type": "Offer", "price": "0", "priceCurrency": "GBP"},
        "license": "https://opensource.org/licenses/MIT",
        "downloadUrl": release_page,
        "screenshot": SITE + "static/img/night.jpg",
        "image": SITE + "static/img/icon-256.png",
        # one stable id per app and one shared person across every etworks.xyz site, so search engines tie
        # "EDX Quill" to its maker and keep it apart from similarly named products
        "author": {"@type": "Person", "@id": "https://maddie.etworks.xyz/#me", "name": "Maddie/Matta",
                   "alternateName": ["E_DX", "Edx-X11", "Maddie", "Matta"], "url": "https://maddie.etworks.xyz/",
                   "sameAs": ["https://github.com/Edx-X11", "https://etworks.xyz/"]},
        "creator": {"@id": "https://maddie.etworks.xyz/#me"},
        "publisher": {"@id": "https://maddie.etworks.xyz/#me"},
        "disambiguatingDescription": "EDX Quill is a desktop document editor for Windows, macOS and Linux, made by Maddie/Matta (E_DX) in Glasgow.",
        "sameAs": ["https://github.com/Edx-X11/EDX-Quill"],
    }
    if info:
        data["softwareVersion"] = info["version"]
        if info.get("date"):
            data["datePublished"] = info["date"]
    return '<script type="application/ld+json">' + json.dumps(data, ensure_ascii=False).replace("</", "<\\/") + "</script>"


def build(out, release, repo):
    info, page, files = downloads(release, repo)
    by_os = {}
    for f in files:
        by_os.setdefault(f["os"], f)
    gh = f"https://github.com/{repo}"
    wiki = f"{gh}/wiki"
    version_line = (f'Version {esc(info["version"])}, released {esc(info["date"])}' if info else "See the releases page for the newest version")

    def mac_buttons():
        out = []
        for kind, text in (("arm", "Download for Mac (Apple silicon)"), ("intel", "Download for Mac (Intel)")):
            f = next((x for x in files if x["name"].endswith("mac-apple-silicon.dmg" if kind == "arm" else "mac-intel.dmg")), None)
            href = f["url"] if f else page
            meta = f' <span class="btn-meta">{esc(f["size"])}</span>' if f else ""
            cls = "btn btn-primary" if kind == "arm" else "btn btn-secondary"
            out.append(f'<a class="{cls}" data-os="mac" data-arch="{kind}" href="{esc(href)}">{text}{meta}</a>')
        return "".join(out)

    def primary(os_, text):
        f = by_os.get(os_)
        href = f["url"] if f else page
        meta = f' <span class="btn-meta">{esc(f["size"])}</span>' if f else ""
        return f'<a class="btn btn-primary" data-os="{os_}" href="{esc(href)}">{text}{meta}</a>'

    rows = "\n".join(
        f'<tr data-os="{f["os"]}"><th scope="row">{esc(f["label"])}</th>'
        f'<td><a href="{esc(f["url"])}">{esc(f["name"])}</a><span class="how">{esc(f["how"])}</span></td>'
        f'<td class="num">{esc(f["size"])}</td></tr>' for f in files)
    if not rows:
        rows = f'<tr><td colspan="3">The downloads are on the <a href="{esc(page)}">releases page</a>.</td></tr>'
    sums = f'<a href="{esc(info["sums"])}">SHA256SUMS</a>' if info and info["sums"] else "SHA256SUMS on the releases page"

    html_out = (HERE / "index.template.html").read_text(encoding="utf-8")
    html_out = html_out.replace("{{JSONLD}}", jsonld(info, page))
    for k, v in {
        "{{PRIMARY_WINDOWS}}": primary("windows", "Download for Windows"),
        "{{PRIMARY_LINUX}}": primary("linux", "Download for Linux"),
        "{{PRIMARY_LINUX_ARM}}": primary("linux-arm", "Download for Linux on ARM"),
        "{{PRIMARY_ANDROID}}": primary("android", "Download for Android"),
        "{{PRIMARY_MAC}}": mac_buttons(),
        "{{VERSION_LINE}}": version_line,
        "{{DOWNLOAD_ROWS}}": rows,
        "{{SUMS}}": sums,
        "{{RELEASES}}": esc(page),
        "{{GITHUB}}": esc(gh),
        "{{WIKI}}": esc(wiki),
        "{{ISSUES}}": esc(gh + "/issues"),
    }.items():
        html_out = html_out.replace(k, v)
    assert "{{" not in html_out, "a placeholder was left in the page"

    if out.exists():
        shutil.rmtree(out)
    shutil.copytree(HERE / "static", out / "static")
    shutil.copytree(HERE.parent / "mobile" / "web", out / "app")  # the phone version, in the browser
    (out / "index.html").write_text(html_out, encoding="utf-8")
    nf = (HERE / "404.template.html").read_text(encoding="utf-8").replace("{{GITHUB}}", esc(gh))
    (out / "404.html").write_text(nf, encoding="utf-8")
    (out / ".nojekyll").write_text("")
    # for search engines and link checkers: everything may be read, and here's the one page
    (out / "robots.txt").write_text(f"User-agent: *\nAllow: /\nSitemap: {SITE}sitemap.xml\n", encoding="utf-8")
    (out / "sitemap.xml").write_text('<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
                                     f"  <url><loc>{SITE}</loc><lastmod>{(info or {}).get('date') or datetime.date.today().isoformat()}</lastmod></url>\n</urlset>\n", encoding="utf-8")
    print(f"Built {out} ({len(files)} downloads, {'version ' + info['version'] if info else 'no release yet'})")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="_site")
    ap.add_argument("--release")
    ap.add_argument("--repo", default="Edx-X11/EDX-Quill")
    a = ap.parse_args()
    release = None
    if a.release and Path(a.release).is_file():
        try:
            release = json.loads(Path(a.release).read_text(encoding="utf-8"))
            if "assets" not in release:
                release = None
        except json.JSONDecodeError:
            release = None
    build(Path(a.out), release, a.repo)


if __name__ == "__main__":
    main()
