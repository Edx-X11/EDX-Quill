# File formats

| Format | Opens | Saves | Notes |
|---|---|---|---|
| Word document (`.docx`) | Yes | Yes | The main format. Opens in Word 2007 and later, LibreOffice, Google Docs and Pages. |
| Word 97–2003 (`.doc`) | Yes | No | **Save** makes a `.docx` copy; the `.doc` is never changed. |
| Rich Text (`.rtf`) | Yes | No | Also `.doc` files that are really RTF. |
| Plain text (`.txt`) | Yes | Yes | UTF-8. Opening also understands UTF-16 and older Windows text. |
| JSON (`.json`) | Yes | Yes | See below. |
| RBI crate (`.rbicrate`) | Yes | Export | See below. |

EDX Quill looks at what's inside a file, not just its name, so a `.doc` that is really a `.docx` (or RTF, or a web page) still opens.

## What survives

| | `.docx` | `.doc` | `.rtf` | `.txt` | Quill JSON |
|---|---|---|---|---|---|
| Text and paragraphs | ✓ | ✓ | ✓ | ✓ | ✓ |
| Title and headings | ✓ | ✓ | ✓ | | ✓ |
| Quote and code styles | ✓ | ✓ | ✓ | | ✓ |
| Bulleted and numbered lists, nesting | ✓ | ✓ | ✓ | | ✓ |
| Bold, italic, underline, strikethrough | ✓ | ✓ | ✓ | | ✓ |
| Inline code | ✓ | | | | ✓ |
| Alignment | ✓ | ✓ | ✓ | | ✓ |
| Links | ✓ | | | | ✓ |
| Tables | ✓ | ✓ | ✓ | as tab-separated lines | ✓ |
| Page breaks | ✓ | ✓ | ✓ | as a form feed | ✓ |
| Title and author | ✓ | title | | | ✓ |
| Page size (A4/Letter) and margins | ✓ | | | | ✓ |

**Not kept yet:** pictures (they show as `[image]`), headers and footers, footnotes and endnotes, comments, tracked changes (the document opens as it would look with changes accepted), text colours, fonts and sizes chosen by hand, columns, and text boxes. Field codes show their last result, so a table of contents shows as text.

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

  Styles: `Normal`, `Title`, `Heading1`–`Heading3`, `Quote`, `Code`, `ListBullet`, `ListNumber` (with `level` 0–8). Marks: `bold`, `italic`, `underline`, `strike`, `code`. Alignment: `left`, `center`, `right`, `justify`. Tables are `{"type": "table", "rows": [[[paragraph, …], …], …]}`.

- **Any other JSON file** opens as neatly indented text you can edit. Saving writes your text back as it is; if it isn't valid JSON any more, EDX Quill says where the mistake is and asks before saving.

## RBI crates

**File → Export → RBI crate** packs the document into an `.rbicrate`, the archive format of [rbi](https://github.com/Edx-X11/rbi). The crate holds the document three ways (`.docx`, EDX Quill JSON and `.txt`), and its manifest lists each file's SHA-256 so damage or tampering is caught.

- Opening a crate in EDX Quill checks every checksum, then opens the best copy inside.
- With rbi installed, `rbi crate open Report.rbicrate` shows what's inside, and double-clicking a crate does the same.
