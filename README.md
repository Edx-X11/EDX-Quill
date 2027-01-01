<p align="center"><img src="docs/edx-quill-icon.png" alt="EDX Quill icon" width="96"></p>

<h1 align="center">EDX Quill</h1>

<p align="center">A document editor for Windows, Mac, Linux, Android and iPhone, themed with <a href="https://github.com/Edx-X11/E_DX-Rose">E_DX Rose</a>.<br>
Opens and saves Word (.docx) and OpenDocument (.odt) files, with pictures, footnotes, comments, spell check and cloud backup. Also opens old .doc files, Google Docs, web pages, text and JSON, and exports PDF, web pages, Markdown, zip and tar archives, and <a href="https://rbicrate.etworks.xyz/">RBI crates</a>.</p>

<p align="center">
<a href="https://github.com/Edx-X11/EDX-Quill/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Edx-X11/EDX-Quill?style=for-the-badge&labelColor=160c12&color=e7a3ad&label=download"></a>
<a href="https://github.com/Edx-X11/EDX-Quill/actions/workflows/ci.yml"><img alt="Build" src="https://img.shields.io/github/actions/workflow/status/Edx-X11/EDX-Quill/ci.yml?branch=main&style=for-the-badge&labelColor=160c12&color=8fd6a5&label=build"></a>
<a href="https://quill.etworks.xyz/"><img alt="Website" src="https://img.shields.io/badge/website-quill.etworks.xyz-e7a3ad?style=for-the-badge&labelColor=160c12"></a>
<a href="https://github.com/Edx-X11/EDX-Quill/wiki"><img alt="Wiki" src="https://img.shields.io/badge/wiki-read%20me-f3c1c9?style=for-the-badge&labelColor=160c12"></a>
</p>

<p align="center"><b><a href="https://quill.etworks.xyz/">quill.etworks.xyz</a></b></p>

![EDX Quill on Night paper](docs/screenshot-night-paper.png)

## Download

Get the newest version from **[Releases](https://github.com/Edx-X11/EDX-Quill/releases/latest)**. Java is built in, so there's nothing else to install.

| System | File | How |
|---|---|---|
| Windows 10 and 11 | `EDX-Quill-…-windows-x64.msi` | Double-click it. No admin password needed. EDX Quill appears in the Start menu. |
| Windows, no install | `EDX-Quill-…-windows-x64-portable.zip` | Unzip anywhere and run `EDX Quill.exe`. |
| Mac with Apple silicon (M1 and later) | `EDX-Quill-…-mac-apple-silicon.dmg` | Open it and drag EDX Quill to Applications. |
| Mac with an Intel processor | `EDX-Quill-…-mac-intel.dmg` | Open it and drag EDX Quill to Applications. |
| Android 8 and later | `EDX-Quill-…-android.apk` | Open it on the phone. |
| iPhone and iPad | `EDX-Quill-…-ios-unsigned.ipa`, or [in the browser](https://quill.etworks.xyz/app/) | The file needs AltStore or Sideloadly. The browser version needs nothing. See [Phones](https://github.com/Edx-X11/EDX-Quill/wiki/Phones). |
| Linux, any distribution | `EDX-Quill-…-x86_64.AppImage` | Make it executable (`chmod +x`, or Properties → Allow executing), then double-click it. |
| Debian, Ubuntu, Mint | `edx-quill_…_amd64.deb` | `sudo apt install ./edx-quill_…_amd64.deb` |
| Linux on ARM, 64-bit (Raspberry Pi and others) | `EDX-Quill-…-aarch64.AppImage` or `edx-quill_…_arm64.deb` | The same as the two above. |
| Linux, as a Flatpak | `EDX-Quill-…-x86_64.flatpak` | `flatpak install --user EDX-Quill-…-x86_64.flatpak` |
| Linux, as a snap | `edx-quill_…_amd64.snap` | `sudo snap install --dangerous edx-quill_…_amd64.snap` |
| Anything with Java 21 | `edx-quill-….jar` | `java -jar edx-quill-….jar` |

On a Mac you can also use Homebrew: `brew install --cask edx-x11/tap/edx-quill`. The winget listing for Windows (`Edx-X11.EDXQuill`) is waiting for Microsoft's review.

Every release lists a `SHA256SUMS` file to check downloads with. Windows and macOS ask once before opening an app that isn't signed with a paid certificate; the wiki's install pages for [Windows](https://github.com/Edx-X11/EDX-Quill/wiki/Installing-on-Windows), [Mac](https://github.com/Edx-X11/EDX-Quill/wiki/Installing-on-a-Mac) and [Linux](https://github.com/Edx-X11/EDX-Quill/wiki/Installing-on-Linux) show what to click.

## What it does

- **Opens** `.docx`, `.odt`, `.doc` (Word 97–2003, plus RTF and web pages saved with a `.doc` name), `.rtf`, `.html`, `.txt`, `.md` and `.json`, the documents inside `.rbicrate` files and its own `.zip` archives, and **Google Docs** from a shared link or a `.gdoc` file.
- **Saves** `.docx` (opens in Word, LibreOffice and Google Docs), `.odt` (LibreOffice's own format), `.txt` and `.json`. It tells you before plain text would drop formatting.
- **Exports** a **PDF** laid out as it prints (searchable text, clickable links, heading bookmarks), a **web page**, **Markdown**, and **`.zip`** or **`.tar.gz`** archives holding the document five ways.
- **Exports** to an [RBI crate](https://rbicrate.etworks.xyz/): the document as `.docx`, EDX Quill JSON and `.txt`, each with a SHA-256 checksum. The RBI Crate app, its in-browser verifier and `rbi crate open` all check and open it.
- **Holds pictures**: insert, paste or drop PNG, JPEG, GIF, BMP and TIFF files, drag a corner to resize them, and give them a description.
- **Does the paperwork**: footnotes, comments, a table of contents with page numbers, headers and footers, checklists, line spacing and indents, text colour and highlighting, portrait or landscape on eight paper sizes, and templates to start from.
- **Has real tables**: formatted text and pictures in every cell, heading rows, cell colours, sorting, and columns you drag to size.
- **Checks your spelling** as you type, British or American, and uses any Hunspell dictionaries already on your computer.
- **Saves to Google Docs**: makes a Google Doc of your document and keeps the same one up to date, once it's connected to your Google Drive.
- **Backs up to the cloud**: each save can put a dated copy in your Google Drive, OneDrive, Dropbox or iCloud Drive folder, or on your own EDX Drive, NAS or Nextcloud, and **File → Version history** brings back any earlier version. See [Backup and cloud](https://github.com/Edx-X11/EDX-Quill/wiki/Backup-and-Cloud).
- **Zooms like Word**: `Ctrl` + mouse wheel, or the zoom corner's slider, set sizes and page fitting.
- **Writes** with title, three heading levels, quotes, code blocks, bulleted and numbered lists (nested, with Tab), bold, italic, underline, strikethrough, inline code, fonts and sizes, links, tables, page breaks, and four alignments.
- **Sets text in columns**, two to four, with a page preview that shows every page as it will print.
- **Helps you find your way**: an outline of your headings, find and replace (match case, whole words, regex), a command palette (`Ctrl+Shift+P`) and Word's keyboard shortcuts.
- **Keeps your work safe**: saves never half-write a file, and unsaved work is kept every 30 seconds and offered back if EDX Quill or the computer stops unexpectedly.
- **Keeps itself up to date**: new versions download in the background, are checked against their SHA-256, and install when you close EDX Quill. It asks first, or not, as you choose in **Help → Updates**.
- **Respects your privacy**: no account needed, no tracking. EDX Quill goes online for the once-a-day update check and update downloads, which you can switch off, and for a cloud account only if you connect one yourself.
- **Looks after your eyes**: dark (E_DX Rose) or light (Rose Dawn), matching your computer's setting unless you pick one in **View → Theme**; Night paper or White paper (`Ctrl+Shift+T`); zoom from 50% to 300%, and pages the real size of A4 or Letter with markers where each printed page starts.

Typing `#`, `##`, `###`, `-`, `1.` or `>` and a space at the start of a line makes a heading, list or quote, like Markdown. Ctrl+click opens a link.

![EDX Quill on White paper](docs/screenshot-white-paper.png)

## Command line

```bash
edx-quill report.docx                       # open files in the editor
edx-quill --convert old.doc new.docx        # convert: .docx, .txt, .json or .rbicrate, from the name
edx-quill --text notes.docx                 # print the text
edx-quill --json notes.docx                 # print the document as EDX Quill JSON
```

The [Command line](https://github.com/Edx-X11/EDX-Quill/wiki/Command-Line) page has more, including batch conversion.

## How well does it handle Word files?

Text, styles, lists, fonts, sizes and colours, spacing and indents, pictures, equations, footnotes, comments, links, tables, page breaks, headers and footers come through both ways. Tracked changes stay tracked, and you can accept, reject and make your own; merged table cells stay merged and columns stay columns; text boxes and charts aren't kept, and EDX Quill offers to keep the original before saving over a file that has them. The [File formats](https://github.com/Edx-X11/EDX-Quill/wiki/File-Formats) page has the details for every format.

## Building it yourself

You need JDK 21 and Maven:

```bash
mvn verify                      # build and run the tests
java -jar target/edx-quill.jar  # start it
```

The release workflow builds the installers with `jpackage` (and `appimagetool` for the AppImage) on every change to `main`. See [Building and contributing](https://github.com/Edx-X11/EDX-Quill/wiki/Building-and-Contributing).

## Website

The website lives in `site/` and is published to GitHub Pages by the **Website** workflow, after every release so the download buttons follow. What's new in each version is in the [release notes](https://github.com/Edx-X11/EDX-Quill/wiki/Release-Notes).

## History

This repository started as **Note-Keeping**, a small Rust program that collected numbered notes and wrote them to `notes.txt`. That code is still in the git history. EDX Quill replaces it as a full desktop app.

## Licence

MIT. See [LICENSE](LICENSE). Made by EDX ([Edx-X11](https://github.com/Edx-X11)).
