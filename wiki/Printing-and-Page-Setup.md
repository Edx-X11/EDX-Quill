# Printing and page setup

## Page setup

**File → Document settings** sets, for this document:

| Setting | What it does |
|---|---|
| **Title** and **Author** | Saved as the `.docx` file's properties (Word shows them under **File → Info**). The title is also the label of an RBI crate. |
| **Paper** | A4 (21 × 29.7 cm, most of the world) or Letter (8.5 × 11 inches, the US and Canada). |
| **Margins** | In centimetres, the same on all four sides. 2.54 cm is one inch, Word's usual margin. |

The page on screen follows these settings, so text wraps at the same width it will on paper. They're saved in `.docx` and EDX Quill JSON files, so Word prints on the same paper with the same margins.

## Printing

**File → Print** (`Ctrl+P`) opens your system's print dialog, where you choose the printer, copies and pages.

- Printing always uses **white paper** with dark text, even when you're writing on Night paper.
- Pages are laid out on the document's paper size and margins. A page break (`Ctrl+Enter`) starts a new page, and pages break between lines and table rows, never through them.
- When there's more than one page, each has its number at the bottom.
- What prints is exactly what **Export → PDF** saves.

## Saving as PDF

**File → Export → PDF** saves a PDF directly, with searchable text, clickable links and bookmarks for the headings: see [File formats](File-Formats#pdf). Your system's "print to PDF" works too, but the export keeps the links and bookmarks.
