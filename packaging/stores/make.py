#!/usr/bin/env python3
"""Makes EDX Quill's store listings for one release: winget (Windows), a Homebrew cask (Mac), an AUR
package (Arch Linux) and the Flathub manifest (Linux).

Usage: make.py --release release.json --sums SHA256SUMS --out DIR [--commit SHA]
  release.json  GitHub's answer for the release (gh api repos/Edx-X11/EDX-Quill/releases/latest)
  SHA256SUMS    the checksums file from that release

Writes:
  DIR/winget/manifests/e/Edx-X11/EDXQuill/VERSION/*.yaml
  DIR/homebrew/Casks/edx-quill.rb
  DIR/aur/edx-quill-bin/PKGBUILD and edx-quill.desktop
  DIR/flathub/io.github.Edx_X11.EDX_Quill.yml (with --commit, the release tag's commit)
"""
import argparse
import json
import re
from pathlib import Path

REPO = "Edx-X11/EDX-Quill"
SITE = "https://edx-x11.github.io/EDX-Quill/"
SHORT = "A free document editor that opens Word files old and new (.docx and .doc), text and JSON."
LONG = ("EDX Quill is a free, open-source document editor themed with E_DX Rose. It opens Word documents "
        "(.docx and Word 97-2003 .doc), RTF, plain text and JSON, saves files Word opens without a fuss, "
        "and exports RBI crates. Headings, lists, tables, links, fonts, find and replace, an outline, "
        "a command palette, Night and White paper, and crash recovery. Java is built in.")
WINGET_ID = "Edx-X11.EDXQuill"
MANIFEST = "1.6.0"


def sums_by_name(text):
    out = {}
    for line in text.splitlines():
        parts = line.strip().split(None, 1)
        if len(parts) == 2 and re.fullmatch(r"[0-9a-fA-F]{64}", parts[0]):
            out[parts[1].lstrip("*").strip()] = parts[0].lower()
    return out


def need(sums, name):
    if name not in sums:
        raise SystemExit(f"SHA256SUMS has no {name}: is the release complete?")
    return sums[name]


def winget(out, v, sums):
    msi = f"EDX-Quill-{v}-windows-x64.msi"
    d = out / "winget" / "manifests" / "e" / "Edx-X11" / "EDXQuill" / v
    d.mkdir(parents=True, exist_ok=True)
    head = lambda kind: f"# yaml-language-server: $schema=https://aka.ms/winget-manifest.{kind}.{MANIFEST}.schema.json\n\n"
    (d / f"{WINGET_ID}.yaml").write_text(head("version") + f"""PackageIdentifier: {WINGET_ID}
PackageVersion: {v}
DefaultLocale: en-US
ManifestType: version
ManifestVersion: {MANIFEST}
""", encoding="utf-8")
    (d / f"{WINGET_ID}.installer.yaml").write_text(head("installer") + f"""PackageIdentifier: {WINGET_ID}
PackageVersion: {v}
InstallerType: wix
Scope: user
InstallModes:
- interactive
- silent
- silentWithProgress
UpgradeBehavior: install
FileExtensions:
- docx
- doc
- rtf
- txt
- json
- rbicrate
Installers:
- Architecture: x64
  InstallerUrl: https://github.com/{REPO}/releases/download/v{v}/{msi}
  InstallerSha256: {need(sums, msi).upper()}
ManifestType: installer
ManifestVersion: {MANIFEST}
""", encoding="utf-8")
    (d / f"{WINGET_ID}.locale.en-US.yaml").write_text(head("defaultLocale") + f"""PackageIdentifier: {WINGET_ID}
PackageVersion: {v}
PackageLocale: en-US
Publisher: EDX (Edx-X11)
PublisherUrl: https://github.com/Edx-X11
PublisherSupportUrl: https://github.com/{REPO}/issues
PackageName: EDX Quill
PackageUrl: {SITE}
License: MIT
LicenseUrl: https://github.com/{REPO}/blob/main/LICENSE
ShortDescription: {SHORT}
Description: {LONG}
Moniker: edx-quill
Tags:
- docx
- doc
- document-editor
- word-processor
- rich-text
- writing
ReleaseNotesUrl: https://github.com/{REPO}/releases/tag/v{v}
Documentations:
- DocumentLabel: Wiki
  DocumentUrl: https://github.com/{REPO}/wiki
ManifestType: defaultLocale
ManifestVersion: {MANIFEST}
""", encoding="utf-8")
    return d


def cask(out, v, sums):
    arm = need(sums, f"EDX-Quill-{v}-mac-apple-silicon.dmg")
    intel = need(sums, f"EDX-Quill-{v}-mac-intel.dmg")
    d = out / "homebrew" / "Casks"
    d.mkdir(parents=True, exist_ok=True)
    f = d / "edx-quill.rb"
    f.write_text(f'''# EDX Quill: made by packaging/stores/make.py in {REPO} after each release. Edit there, not here.
cask "edx-quill" do
  arch arm: "apple-silicon", intel: "intel"

  version "{v}"
  sha256 arm:   "{arm}",
         intel: "{intel}"

  url "https://github.com/{REPO}/releases/download/v#{{version}}/EDX-Quill-#{{version}}-mac-#{{arch}}.dmg"
  name "EDX Quill"
  desc "Document editor for Word files old and new, text and JSON"
  homepage "{SITE}"

  livecheck do
    url :url
    strategy :github_latest
  end

  auto_updates true
  depends_on macos: :big_sur

  app "EDX Quill.app"

  # EDX Quill isn't signed with a paid Apple Developer ID, so without this macOS asks before its first start
  postflight do
    system_command "/usr/bin/xattr",
                   args: ["-dr", "com.apple.quarantine", "#{{appdir}}/EDX Quill.app"]
  end

  zap trash: "~/Library/Application Support/EDX Quill"
end
''', encoding="utf-8")
    return f


def aur(out, v, sums):
    tgz = f"EDX-Quill-{v}-linux-x86_64.tar.gz"
    d = out / "aur" / "edx-quill-bin"
    d.mkdir(parents=True, exist_ok=True)
    desktop = """[Desktop Entry]
Type=Application
Name=EDX Quill
GenericName=Document editor
Comment=Write and open Word documents, text and JSON
Exec=edx-quill %F
Icon=edx-quill
Terminal=false
Categories=Office;WordProcessor;
Keywords=word;docx;doc;document;writer;text;
MimeType=application/vnd.openxmlformats-officedocument.wordprocessingml.document;application/msword;application/rtf;text/plain;application/json;application/vnd.rbi.crate;
StartupWMClass=io-github-edxx11-quill-Main
"""
    (d / "edx-quill.desktop").write_text(desktop, encoding="utf-8")
    import hashlib
    desktop_sum = hashlib.sha256(desktop.encode()).hexdigest()
    (d / "PKGBUILD").write_text(f"""# Maintainer: EDX <edx-x11 at users dot noreply dot github dot com>
# Made by packaging/stores/make.py in {REPO} after each release.
pkgname=edx-quill-bin
pkgver={v}
pkgrel=1
pkgdesc="Document editor for Word files old and new (.docx, .doc), text and JSON, themed with E_DX Rose"
arch=('x86_64')
url="{SITE}"
license=('MIT')
depends=('alsa-lib' 'fontconfig' 'freetype2' 'gcc-libs' 'glibc' 'hicolor-icon-theme' 'libx11' 'libxext' 'libxi' 'libxrender' 'libxtst' 'zlib')
provides=('edx-quill')
conflicts=('edx-quill')
options=('!strip' '!debug')
source=("https://github.com/{REPO}/releases/download/v$pkgver/EDX-Quill-$pkgver-linux-x86_64.tar.gz"
        "LICENSE-$pkgver::https://raw.githubusercontent.com/{REPO}/v$pkgver/LICENSE"
        "edx-quill.desktop")
sha256sums=('{need(sums, tgz)}'
            'SKIP'
            '{desktop_sum}')

package() {{
  install -d "$pkgdir/opt"
  cp -a edx-quill "$pkgdir/opt/edx-quill"
  # pacman updates this copy, so it isn't the self-updating portable one
  rm -f "$pkgdir/opt/edx-quill/lib/app/portable.txt"
  install -d "$pkgdir/usr/bin"
  ln -s /opt/edx-quill/bin/edx-quill "$pkgdir/usr/bin/edx-quill"
  install -Dm644 edx-quill.desktop "$pkgdir/usr/share/applications/edx-quill.desktop"
  install -Dm644 edx-quill/lib/edx-quill.png "$pkgdir/usr/share/icons/hicolor/256x256/apps/edx-quill.png"
  install -Dm644 "LICENSE-$pkgver" "$pkgdir/usr/share/licenses/$pkgname/LICENSE"
}}
""", encoding="utf-8")
    return d


FLATPAK_ID = "io.github.Edx_X11.EDX_Quill"


def flathub(out, v, commit, date):
    """Flathub's copy of packaging/flatpak's manifest: the same build, from the release tag instead of a folder."""
    src = Path(__file__).resolve().parent.parent / "flatpak" / f"{FLATPAK_ID}.yml"
    text = src.read_text(encoding="utf-8")
    old = re.search(r"(?m)^    sources:\n(?:      .*\n|        .*\n)+", text)
    if not old:
        raise SystemExit("Couldn't find the sources in the Flatpak manifest")
    text = text.replace(old.group(0), (
        "    sources:\n"
        "      - type: git\n"
        f"        url: https://github.com/{REPO}.git\n"
        f"        tag: v{v}\n"
        f"        commit: {commit}\n"
        "        x-checker-data:\n"
        "          type: git\n"
        "          tag-pattern: ^v([\\d.]+)$\n"), 1)
    text = re.sub(r"(?m)^(\s*EDX_QUILL_VERSION:).*$", rf"\g<1> '{v}'", text)
    text = re.sub(r"(?m)^(\s*EDX_QUILL_DATE:).*$", rf"\g<1> '{date}'", text)
    d = out / "flathub"
    d.mkdir(parents=True, exist_ok=True)
    (d / f"{FLATPAK_ID}.yml").write_text(text, encoding="utf-8")
    return d


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--release", required=True)
    ap.add_argument("--sums", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--commit", help="the release tag's commit, for the Flathub manifest")
    a = ap.parse_args()
    rel = json.loads(Path(a.release).read_text(encoding="utf-8"))
    v = rel["tag_name"].lstrip("v")
    if not re.fullmatch(r"\d+(\.\d+){1,3}", v):
        raise SystemExit(f"Odd version {v!r}")
    sums = sums_by_name(Path(a.sums).read_text(encoding="utf-8"))
    out = Path(a.out)
    print("winget:", winget(out, v, sums))
    print("homebrew:", cask(out, v, sums))
    print("aur:", aur(out, v, sums))
    if a.commit:
        if not re.fullmatch(r"[0-9a-f]{40}", a.commit):
            raise SystemExit(f"Odd commit {a.commit!r}")
        print("flathub:", flathub(out, v, a.commit, (rel.get("published_at") or "")[:10] or "1970-01-01"))
    (out / "version.txt").write_text(v + "\n")


if __name__ == "__main__":
    main()
