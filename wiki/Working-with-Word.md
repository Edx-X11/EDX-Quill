# Working with Word documents

EDX Quill is made to sit alongside Word, LibreOffice and Google Docs: you can open what other people send you, edit it, and send back a `.docx` they can open without anything looking broken. This page explains what happens to a document along the way.

## Opening a .docx

Word's styles map to EDX Quill's:

| In Word | In EDX Quill |
|---|---|
| Title | Title |
| Heading 1, Heading 2 | Heading 1, Heading 2 |
| Heading 3 to Heading 9 | Heading 3 (EDX Quill has three levels) |
| Your own heading styles (ones with an outline level) | the heading of that level |
| Quote, Intense Quote | Quote |
| HTML Preformatted, Plain Text, styles named "Code" | Code block |
| Bulleted and numbered lists, any depth | Bulleted and numbered lists, nine levels |
| Every other style (Normal, Body Text, No Spacing, your own) | Body text |

Bold, italic, underline, strikethrough, fonts, sizes, alignment, links, tables, tabs, line breaks and page breaks all come through. Text in content controls, smart tags and fields (dates, page references) shows as its last result.

Pictures, equations, footnotes, comments, text colours, highlighting, headers and footers come across and go back. So do merged table cells and columns. Charts are left out. [File formats](File-Formats) has the full list.

## Tracked changes

Tracked changes from Word and LibreOffice open as tracked changes: what was added is green and underlined, what was taken out is red and struck through, and a ¶ sign shows where the end of a paragraph was added or taken out. Point at one to see who made it and when. They stay in the file when you save, for the next person to decide on.

- **Deciding**: right-click a change and choose **Accept change** or **Reject change**, or use **Next** in the strip above the page (or **Review → Next change**) to go through them in order, tables included. **Accept all** and **Reject all** settle everything. Undo takes any of it back.
- **Tracking your own**: turn on **Review → Track changes** (`Ctrl+Shift+R`). The document remembers it, so whoever opens it next, in Word too, has their changes tracked as well. **Review → Your name** sets the name that goes on them.
- **Sending it out**: PDFs, printed pages, web pages, Markdown and plain text show the document with every change accepted, and nobody's name.

Typing, deleting, pictures and the ends of paragraphs are tracked. Formatting, and adding or removing tables and their rows, happen straight away. Changes to formatting that were tracked in Word come across as accepted, and EDX Quill says so before the first save.

## Opening an old .doc (Word 97 to 2003)

EDX Quill reads the old binary format itself, with no Word or LibreOffice needed: styles, lists, tables with merged cells, pictures, footnotes, comments, links, colours, fonts, spacing, paper and headers. Drawings are left out. It can't open files from Word 6 or Word 95 (from before 1997), or password-protected ones.

A `.doc` is never changed. The status bar says **Word 97–2003**, and **Save** asks for a name for a new `.docx` next to it. Some files called `.doc` are really web pages or RTF (many websites and older programs saved them that way); EDX Quill notices and opens those too.

To convert a whole folder of old documents at once, use the [command line](Command-Line):

```bash
for f in *.doc; do edx-quill --convert "$f" "${f%.doc}.docx"; done
```

## Saving a .docx

EDX Quill writes a standard Office Open XML document, the format every version of Word since 2007 uses. It opens in Word on Windows and Mac, Word on the web, LibreOffice, Google Docs, Apple Pages, WPS Office and OnlyOffice.

Your headings become Word's real **Heading 1–3** styles, so in Word:

- they show in the **Navigation pane**,
- **References → Table of Contents** builds a contents list from them,
- and they keep working with Word's style gallery: change the Heading 1 style in Word, and every heading changes.

Lists become real Word lists, so Word keeps numbering them as you add items. The body font is Calibri at 11 pt and headings are Cambria, so the document looks familiar in Word. Fonts you chose by hand are kept by name: if the other computer doesn't have the font, Word uses a similar one, and the name stays for next time.

Paper size and direction, margins, header, footer, the title and the author from **File → Page setup** are saved too, so Word prints it on the right paper.

## Going back and forth

You can open the same `.docx` in EDX Quill and Word as often as you like. Each time EDX Quill saves, it writes the document as it sees it, which means **anything EDX Quill doesn't keep yet is dropped from that file** (such as charts). 

EDX Quill tells you when it opens such a file, and asks before the first save over it:

- **Save and keep the original too** copies the untouched file beside it first, as `Report (original).docx`.
- **Save as a new file** leaves the original alone.

**Save by itself** waits until you've chosen; your work is kept as a recovery draft meanwhile.

Line and page breaks fall in slightly different places in each program, because each draws text its own way. It's the same as moving a document between Word and LibreOffice.

## Sharing with someone who doesn't use Word

- **Google Docs**: **File → Save to Google Docs**, or upload the `.docx` to Drive and open it; Google converts it. Going the other way, **File → Open Google Doc** opens a shared Google Doc in EDX Quill (see [File formats](File-Formats#google-docs)).
- **Apple Pages**: double-click the `.docx`.
- **No word processor at all**: **File → Export → PDF** (it looks the same everywhere, and its text can still be searched and copied), or a web page.
- **Exactly as sent, with checksums**: an [RBI crate](RBI-Crates).
