# Printing and page setup

## Page setup

**File → Page setup** sets, for this document:

| Setting | What it does |
|---|---|
| **Title** and **Author** | Saved as the `.docx` file's properties (Word shows them under **File → Info**). The title is also the label of an RBI crate. |
| **Paper** | A4 (21 × 29.7 cm, most of the world) or Letter (8.5 × 11 inches, the US and Canada). |
| **Margins** | In centimetres, the same on all four sides. 2.54 cm is one inch, Word's usual margin. |

The page on screen follows these settings, so text wraps at the same width it will on paper. They're saved in `.docx` and EDX Quill JSON files, so Word prints on the same paper with the same margins.

## Page preview

**File → Page preview** (`Ctrl+F2`) opens a window with the pages as they will print: columns side by side, footnotes at the foot, headers and footers in place. You can keep it open while you write; **Refresh** brings it up to date. It can save the PDF and print too.

## Printing

**File → Print** (`Ctrl+P`) opens your system's print dialog, where you choose the printer, copies and pages.

- Printing always uses **white paper** with dark text, even when you're writing on Night paper.
- Pages are laid out on the document's paper size and margins. A page break (`Ctrl+Enter`) starts a new page, and pages break between lines and table rows, never through them. A paragraph never leaves one line alone on a page, and a heading stays with the text under it.
- When there's more than one page, each has its number at the bottom.
- What prints is exactly what **Export → PDF** saves.

## Saving as PDF

**File → Export → PDF** saves a PDF directly, with searchable text, clickable links and bookmarks for the headings: see [File formats](File-Formats#pdf). Your system's "print to PDF" works too, but the export keeps the links and bookmarks.
