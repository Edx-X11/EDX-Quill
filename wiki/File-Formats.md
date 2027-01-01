# File formats

| Format | Opens | Saves | Notes |
|---|---|---|---|
| Word document (`.docx`) | Yes | Yes | The main format. Opens in Word 2007 and later, LibreOffice, Google Docs and Pages. |
| OpenDocument (`.odt`) | Yes | Yes | LibreOffice's and OpenOffice's own format. `.ott` templates and flat `.fodt` files open too. |
| Word 97–2003 (`.doc`) | Yes | No | **Save** makes a `.docx` copy; the `.doc` is never changed. |
| Rich Text (`.rtf`) | Yes | No | Also `.doc` files that are really RTF. |
| Plain text (`.txt`) | Yes | Yes | UTF-8. Opening also understands UTF-16 and older Windows text. |
| JSON (`.json`) | Yes | Yes | See below. |
| RBI crate (`.rbicrate`) | Yes | Export | See below. |
| Google Docs (link or `.gdoc`) | Yes | Yes | **File → Open Google Doc** and **Save to Google Docs**. See [Google Docs](#google-docs) below. |
| PDF (`.pdf`) | No | Export | Page for page as it prints, with searchable text, links and bookmarks. See below. |
| Web page (`.html`) | Yes | Export | One self-contained page, styled like EDX Quill's White paper. |
| Markdown (`.md`) | as text | Export | GitHub-style Markdown. Opening a `.md` edits it as the text it is. |
| Zip archive (`.zip`) | Its own | Export | The document as Word, PDF, EDX Quill JSON, Markdown and text, in a folder. |
| Tar archive (`.tar.gz`) | No | Export | The same five files, for Linux and macOS habits. |

EDX Quill looks at what's inside a file, not just its name, so a `.doc` that is really a `.docx` (or RTF, or a web page) still opens.

## What survives

| | `.docx` and `.odt` | `.doc` | `.rtf` | `.txt` | Quill JSON | PDF | `.html` | `.md` |
|---|---|---|---|---|---|---|---|---|
| Text and paragraphs | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Title and headings | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ |
| Quote and code styles | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ |
| Bulleted and numbered lists, nesting | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ |
| Bold, italic, strikethrough | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ |
| Underline | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | as HTML |
| Inline code | ✓ | ✓ | | | ✓ | ✓ | ✓ | ✓ |
| Fonts and sizes chosen by hand | ✓ | ✓ | sizes | | ✓ | ✓ | ✓ | |
| Alignment | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | |
| Text colour and highlight | ✓ | ✓ | | | ✓ | ✓ | ✓ | highlight |
| Superscript and subscript | ✓ | ✓ | | | ✓ | ✓ | ✓ | as HTML |
| Line spacing, space around paragraphs, indents | ✓ | ✓ | | | ✓ | ✓ | ✓ | |
| Checklists | ✓ | | | | ✓ | ✓ | ✓ | ✓ |
| Pictures | ✓ | ✓ | | description | ✓ | ✓ | inside the file | inside the file |
| Footnotes | ✓ | ✓ | | listed at the end | ✓ | foot of the page | ✓ | ✓ |
| Comments | ✓ | ✓ | | | ✓ | | | |
| Table of contents | ✓ | | | as text | ✓ | ✓ | links | links |
| Links | ✓ | ✓ | | | ✓ | clickable | ✓ | ✓ |
| Tables | ✓ | ✓ | ✓ | as tab-separated lines | ✓ | ✓ | ✓ | ✓ |
| Page breaks | ✓ | ✓ | ✓ | as a form feed | ✓ | new pages | when printed | as `---` |
| Columns and column breaks | ✓ | | | | ✓ | side by side | ✓ | |
| Title and author | ✓ | title | | | ✓ | ✓ | ✓ | |
| Table heading row, column widths, cell colours | ✓ | ✓ | | | ✓ | ✓ | ✓ | |
| Paper size, direction and margins | ✓ | ✓ | | | ✓ | ✓ | | |
| Header and footer | ✓ | ✓ | | | ✓ | ✓ | | |

**Not kept yet:** text boxes (their words are kept), charts, equations made with the old Equation Editor or kept in `.doc` files, and tables inside tables. Merged table cells are kept in Word, OpenDocument, JSON, web page and PDF files. Columns are kept up to four, all the same width. Endnotes become footnotes. A different header on the first page, or in each section, becomes one header for the whole document. Pictures in formats EDX Quill can't draw (EMF, WMF, SVG) show as a labelled box and are saved again untouched. Footnotes inside table cells are kept in the file but don't print at the foot of the page.

Tracked changes are kept in Word, OpenDocument and JSON files, and read from old `.doc` files. Everything else gets the text with them accepted. The words in a `.doc` file's text boxes come across as ordinary paragraphs; drawings don't.

Saving to `.txt` warns you first if the document has formatting that plain text can't hold.

## JSON

- **EDX Quill JSON** is EDX Quill's own format: the whole document written out, so nothing is lost. A file starts with `"format": "edx-quill"`. Other programs can read and write it; here's a small one:

  ```json
  {
    "format": "edx-quill",
    "version": 1,
    "meta": { "title": "Notes", "author": "E_DX", "pageSize": "A4", "marginTwips": 1440 },
    "body": [
      { "type": "paragraph", "style": "Heading1", "runs": [ { "text": "Hello" } ] },
      { "type": "paragraph", "style": "Normal", "runs": [ { "text": "bold", "marks": ["bold"] }, { "text": " and a " }, { "text": "link", "link": "https://example.com" } ] },
      { "type": "pageBreak" }
    ]
  }
  ```

  The [EDX Quill JSON](EDX-Quill-JSON) page describes every key.

- **Any other JSON file** opens as neatly indented text you can edit. Saving writes your text back as it is; if it isn't valid JSON any more, EDX Quill says where the mistake is and asks before saving.

## PDF

**File → Export → PDF** saves the document exactly as it prints: the paper size and margins from **File → Page setup**, white paper, page breaks starting new pages, and page numbers. Inside:

- The text is real text in the document's own fonts, so it's sharp at any zoom and in print, and you can search, select and copy it, in any alphabet. It looks the same whichever fonts the reader has. Only the letters a document uses go in, which keeps the file small.
- Photos go in exactly as they are in the document. Other pictures go in without losing quality (very big ones at up to 3200 pixels), and see-through parts stay see-through.
- The lines of a table of contents lead to their headings, and the bookmarks are nested like the headings.
- Links are clickable, headings become bookmarks in the PDF's sidebar, and the document's title and author are set.

Pages break between lines and between table rows, never through them.

## Web page and Markdown

- **Web page** (`.html`): one file, with its look built in, that opens in any browser. Printing it from a browser starts a new page at each page break.
- **Markdown** (`.md`): GitHub-flavoured, for READMEs, wikis, Discord and notes apps. Markdown has no alignment, fonts or sizes, so those are left out; underline is kept as `<u>…</u>`.

## Zip and tar archives

**File → Export → Zip archive** or **Tar archive** packs the document five ways in a folder of its name: `.docx`, `.pdf`, `.quill.json`, `.md` and `.txt`. Any archive program opens them. EDX Quill also opens its own `.zip` again (from the JSON copy, so nothing is lost); for a `.tar.gz`, unpack it first. For a bundle that checks itself, use an [RBI crate](RBI-Crates).

## Google Docs

### Opening

**File → Open Google Doc…** takes a link to a Google Doc (if you've just copied one, it's already filled in). EDX Quill downloads it from Google as a Word document and opens it, unsaved: **Save** makes a `.docx` on your computer. It also opens:

- `.gdoc` files from Google Drive for desktop: open them like any file. They hold the document's link.
- Links to Word files kept in Google Drive (`drive.google.com/file/d/…`).
- From the command line: `edx-quill --convert "https://docs.google.com/document/d/…/edit" notes.docx`.

Google only lets apps download documents shared with **Anyone with the link**, unless it's one EDX Quill saved there itself (below). For another private document, either share it that way (**Share → General access**), or in Google Docs choose **File → Download → Microsoft Word (.docx)** and open the file. Google Sheets, Slides and "Publish to the web" links aren't documents EDX Quill can open, and it says so.

### Saving

**File → Save to Google Docs** works in one of two ways:

- **Connected to Google Drive** (see [Connecting directly](Backup-and-Cloud#connecting-directly); it needs a free app key). EDX Quill makes a new Google Doc of your document. The next time, it updates that same Google Doc, which keeps its link, its name and the people it's shared with. **File → Open Google Doc** lists the ones EDX Quill saved; open one from there, and **Save** puts it back.
- **Not connected**: EDX Quill copies the whole document and opens a new Google Doc in your browser for you to paste it into. Headers, footers, footnotes and page setup don't come along, and pictures may not.

Updating a Google Doc puts your version in place of everything in it. If someone changed it in Google Docs since EDX Quill last saw it, EDX Quill says so first and offers to save yours as a new Google Doc instead. It can only see and change the Google Docs it made, never the others in your account.

Without either, upload the `.docx` to Google Drive: Google Docs opens it.

## RBI crates

**File → Export → RBI crate** packs the document into an `.rbicrate`, the self-checking archive format of [RBI Crate](https://rbicrate.etworks.xyz/), shared with [rbi](https://github.com/Edx-X11/rbi). The crate holds the document three ways (`.docx`, EDX Quill JSON and `.txt`), and its manifest lists each file's SHA-256 so damage or tampering is caught.

- Opening a crate in EDX Quill checks every checksum, then opens the best copy inside.
- The [RBI crates](RBI-Crates) page shows the layout inside a crate and its `rbi-crate.json`.
- The [RBI Crate app](https://rbicrate.etworks.xyz/) shows what's inside and whether it checks out, and can open it back in EDX Quill; with rbi installed, `rbi crate open Report.rbicrate` does the same in a terminal.
