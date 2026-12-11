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
- Each page has the document's name and the page number at the bottom.
- Printing from EDX Quill fills each page in turn; a page break (`Ctrl+Enter`) shows as its dashed line. Page breaks do start new pages when the `.docx` is printed from Word or LibreOffice, and in PDFs made from them.

## Saving as PDF

Print, and choose the PDF printer:

| System | Printer |
|---|---|
| Windows | **Microsoft Print to PDF** |
| macOS | the **PDF** button at the bottom left of the print dialog → **Save as PDF** |
| Linux | **Print to File** (choose PDF), or your desktop's PDF printer |

A PDF export without the print dialog is on the [roadmap](Roadmap).
