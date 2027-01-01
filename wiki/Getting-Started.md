# Getting started

This page takes you from download to a saved, formatted document in about ten minutes. On a Mac, press `Cmd` wherever it says `Ctrl`.

## 1. Install

Get the download for your computer from the [latest release](https://github.com/Edx-X11/EDX-Quill/releases/latest) or the [website](https://quill.etworks.xyz/#download). Java is built into all of them except the `.jar`, so there's nothing else to install.

| System | File | Step by step |
|---|---|---|
| Windows 10 and 11 | `EDX-Quill-…-windows-x64.msi`, or the portable `.zip` | [Installing on Windows](Installing-on-Windows) |
| Mac with Apple silicon (M1 and later) | `EDX-Quill-…-mac-apple-silicon.dmg` | [Installing on a Mac](Installing-on-a-Mac) |
| Mac with an Intel processor | `EDX-Quill-…-mac-intel.dmg` | [Installing on a Mac](Installing-on-a-Mac) |
| Linux, any distribution | `EDX-Quill-…-x86_64.AppImage` | [Installing on Linux](Installing-on-Linux) |
| Debian, Ubuntu, Linux Mint | `edx-quill_…_amd64.deb` | [Installing on Linux](Installing-on-Linux#debian-and-ubuntu-deb) |
| Anything with Java 21 | `edx-quill-….jar` | `java -jar edx-quill-*.jar` |

Windows and macOS each ask once before starting an app from outside their stores; the install pages show what to click.

## 2. Find your way around

![The EDX Quill window](https://raw.githubusercontent.com/Edx-X11/EDX-Quill/main/docs/screenshot-night-paper.png)

- **The toolbar**, left to right: new, open, save; undo, redo; the **paragraph style** box; the **font** and **size** boxes; bold, italic, underline, strikethrough and code; lists; alignment; link, table and page break; then find, outline, paper, export to RBI crate, and the command palette.
- **The outline** on the left lists your headings. Click one to jump there. **View → Show outline** hides it.
- **The page** in the middle is the width it'll be on paper.
- **The status bar** at the bottom shows the page you're on, the word count (or how many words are selected), the file type, the zoom, and **Edited** or **Saved**.

Can't find something? Press `Ctrl+Shift+P` and type what you want, like `table` or `zoom`.

## 3. Write your first document

Try this to see the main features:

1. Press `Ctrl+Alt+1` and type a heading, like `Trip notes`. Press `Enter`: the next line goes back to body text by itself.
2. Type `- ` (dash, space) at the start of a line: it becomes a bulleted list. Type a few items, pressing `Enter` after each. Press `Tab` to indent one, and `Enter` on an empty item to finish the list.
3. Type `1. ` at the start of a line for a numbered list.
4. Select a word and press `Ctrl+B` for bold, or `Ctrl+]` a few times to make it bigger.
5. Select a word, press `Ctrl+K`, type `example.com` and press `Enter`. It's now a link: `Ctrl+click` it to open it.
6. **Insert → Table**, choose 3 columns and 2 rows. Click a cell and type; `Tab` moves to the next cell.

[Writing in EDX Quill](Writing-in-EDX-Quill) covers all of this in more detail.

## 4. Save

- `Ctrl+S` saves. The first time, choose a name and folder; the file type is a Word document (`.docx`) unless you type `.txt` or `.json` at the end of the name.
- `Ctrl+Shift+S` (**Save as**) saves under a new name and keeps working on that one.
- **File → Export** saves a *copy* in another format, and leaves you working on the same file: PDF, web page, Markdown, plain text, EDX Quill JSON, a `.zip` or `.tar.gz` with all of them, or an [RBI crate](RBI-Crates).

The title bar shows a dot (•) while there are unsaved changes. Closing a window with unsaved changes asks first.

Every 30 seconds while there are unsaved changes, EDX Quill also keeps a recovery copy. If it or your computer stops unexpectedly, the next start offers to bring your work back.

## 5. Open a document someone sent you

- `Ctrl+O`, **File → Open recent**, or drag the file onto the window.
- EDX Quill opens `.docx`, old `.doc` files from Word 97 to 2003, `.rtf`, `.html`, `.txt`, `.md`, `.json` and `.rbicrate`.
- **File → Open Google Doc…** opens a Google Doc from its link, and **File → Save to Google Docs…** makes one.
- An old `.doc` is never changed: **Save** makes a new `.docx` next to it.

[Working with Word documents](Working-with-Word) explains what comes through, what doesn't yet, and how to send documents back to Word users safely.

## 6. Make it yours

- **Dark or light**: EDX Quill matches your computer's light or dark setting. To pick one, use **View → Theme**: E_DX Rose (dark) or Rose Dawn (light). It switches the next time EDX Quill opens.
- **Night or White paper**: `Ctrl+Shift+T`. Printing always uses white.
- **Zoom**: hold `Ctrl` and turn the mouse wheel, or use the zoom corner at the bottom right (it can also fit the page width).
- **Paper size and margins**: **File → Page setup** (see [Printing and page setup](Printing-and-Page-Setup)).

EDX Quill remembers these, your window size and your recent files between sessions.

## 7. Stay up to date

EDX Quill keeps itself up to date. Once a day it checks GitHub for a new version and downloads it in the background; then it asks whether to **Restart and update now** or **Update when I close**. Installing takes a few seconds, and your settings and recent files stay.

**Help → Updates** changes how this works: install automatically without asking, only tell you, or never check. **Help → Check for updates** checks straight away. [Privacy and updates](Privacy-and-Updates) explains what's sent and how each kind of install is updated.
