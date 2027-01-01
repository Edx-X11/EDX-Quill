# Writing in EDX Quill

## The window

- **Toolbar** across the top: new, open, save, undo and redo, the paragraph style, character formatting, lists, alignment, links, tables, page breaks, find, the outline, paper, crate export and the command palette. Hover over a button to see its name and shortcut. **View → Show toolbar** hides it.
- **Outline** on the left: every title and heading. Click one to jump there. **View → Show outline** hides it.
- **The page** in the middle: the real size of A4 or Letter at 100% zoom, with your margins. Small numbers in the right margin show where each printed page will start.
- **Status bar** at the bottom: the page you're on, words and characters (or how many are selected), the file type, the zoom, and whether your work is saved.

In a narrow window the toolbar wraps onto a second row, so every button stays reachable.

## Several documents at once

Open or start another document and it gets a tab at the top of the window. Opening a file from your file manager puts it there too.

- **Switch** with a click, or `Ctrl+Tab`. An orange dot marks a document with unsaved changes.
- **Reorder** by dragging a tab along the row.
- **Side by side**: drag a tab out of the row, or choose **View → Move to a window of its own**. Drag it onto another window's tabs to put it back, or choose **View → Bring every window's documents here**.
- **Close** with the ×, the middle mouse button or `Ctrl+W`.

Rather have a window for each document? Turn off **View → Open documents in tabs**.

## Paragraph styles

Pick a style from the toolbar's style box or **Format → Paragraph style**:

| Style | Shortcut | Markdown shortcut |
|---|---|---|
| Body text | `Ctrl+Shift+N` | |
| Title | | |
| Heading 1, 2, 3 | `Ctrl+Alt+1`, `2`, `3` | `#`, `##`, `###` then space |
| Quote | `Ctrl+Shift+Q` | `>` then space |
| Code block | | |
| Bulleted list | `Ctrl+Shift+L` | `-` or `*` then space |
| Numbered list | `Ctrl+Shift+7` | `1.` then space |
| Checklist | `Ctrl+Shift+9` | `[]` then space |

Markdown shortcuts work at the start of a body text paragraph. Pressing Enter at the end of a heading or quote starts a body text paragraph. `Shift+Enter` starts a new line in the same paragraph, for an address or a poem.

## Lists

- **Tab** and **Shift+Tab** move a list item in and out. Nested items use ◦ and ▪ bullets, or a. b. c. and i. ii. iii. numbering.
- **Enter on an empty item** ends the list (or moves it out a level first).
- **Backspace at the start of an item** turns it back into body text.
- Numbers restart at 1 after anything that isn't part of the list.

## Character formatting

Select text, then use the toolbar or:

| | Shortcut |
|---|---|
| Bold | `Ctrl+B` |
| Italic | `Ctrl+I` |
| Underline | `Ctrl+U` |
| Strikethrough | `Alt+Shift+5` |
| Inline code | ``Ctrl+` `` |
| Superscript, subscript | `Ctrl+.`, `Ctrl+,` |
| Highlight | `Ctrl+Alt+H` |
| Copy formatting, paste formatting | `Ctrl+Alt+C`, `Ctrl+Alt+V` |
| Clear formatting | `Ctrl+Space` |

With nothing selected, the formatting applies to what you type next.

## Pictures

**Insert → Picture** (`Ctrl+Shift+I`), paste one, or drop image files on the page. PNG, JPEG, GIF, BMP and TIFF work; photos a phone stored sideways are turned upright.

- **Click** a picture to select it, and drag a corner to resize it (corners keep its shape, sides don't).
- **Double-click** it for its exact size and its description, which screen readers read aloud.
- A picture sits in the text like a letter. Centre the paragraph to centre the picture.

## Equations

**Insert → Equation** (`Ctrl+Alt+E`) opens a window with the equation at the top, as it will look. Build it with the buttons (fractions, roots, sums, matrices, signs, Greek letters), or type LaTeX:

| Type | For |
|---|---|
| `\frac{a}{b}` | a fraction |
| `x^2`, `x_1`, `x^{10}` | raised and lowered |
| `\sqrt{x}`, `\sqrt[3]{x}` | roots |
| `\sum_{i=1}^{n}`, `\int_a^b` | sums and integrals |
| `\alpha`, `\leq`, `\to` | letters and signs |
| `\text{if }` | ordinary words |

If something can't be read, the window says what. Turn on **On a line of its own** for a bigger one in the middle of the page. Double-click an equation to change it.

Equations are real equations in Word and LibreOffice, real text in PDFs, and `$…$` in Markdown. The letters use your computer's mathematics font: Cambria Math on Windows, STIX Two Math on a Mac.

## Footnotes, comments and contents

- **Insert → Footnote** (`Ctrl+Alt+F`) numbers itself and prints at the foot of its page. Point at the number to read it, double-click to change it.
- **Insert → Comment** (`Ctrl+Alt+M`) puts a remark on the selected words. Comments travel to Word and back and never print. **Tools → Next comment** goes through them.
- **Insert → Table of contents** lists your headings with their page numbers and keeps itself up to date. Click a line to go there.
- **Insert → Header, footer and page numbers** opens the page setup. `{page}`, `{pages}`, `{title}` and `{date}` fill themselves in.

## Tables

Click a cell and type; everything on the toolbar works inside it. **Tab** goes to the next cell and makes a new row at the end, and **Escape** goes back to the page. Drag across cells to format or colour several at once, drag a column's edge to resize it, and right-click for rows, columns, a heading row, cell colours and sorting. To join cells, drag across them, right-click and choose **Merge cells**; **Split cell** undoes it. A table is one object on the page: put the cursor just after it and press Backspace to delete all of it. **Undo** covers all of it.

## Spacing and indents

**Format → Line spacing** has single (`Ctrl+1`), 1.5 (`Ctrl+5`) and double (`Ctrl+2`). **Paragraph spacing** on the toolbar sets the space before and after, the left indent and the first line, including hanging indents. `Ctrl+M` and `Ctrl+Shift+M` indent more and less.

## Spelling

Mistakes get a wavy line. Right-click one for corrections, or to add the word to your dictionary; **F7** goes to the next. English comes with EDX Quill and accepts British and American spellings. **Tools → Spelling language** also lists dictionaries that LibreOffice or your system installed, and any `.dic` and `.aff` pair you put in the `dictionaries` folder next to your [settings](Settings-and-Files). Languages that join words freely, like German, will have some long words questioned.

As you type, straight quotes turn curly, `--` makes a dash and `(c)` makes ©. One undo gives back what you typed, and **Tools → Tidy typing** switches it off.

## Fonts and sizes

The two boxes after the paragraph style set the font and its size, as in Word:

- **Font**: pick from the list (each font is shown in itself) or type a name and press Enter. `Ctrl+Shift+F` jumps to the box. The first entry, *Style's font*, goes back to the paragraph style's own font.
- **Size**: pick a size in points or type one, like `13` or `10.5`, and press Enter.
- `Ctrl+]` makes the selection one size bigger, `Ctrl+[` one size smaller.
- **Format → Use the style's font and size** undoes both for the selection. **Clear formatting** (`Ctrl+Space`) also removes them, with bold and the rest.

Fonts and sizes are saved in `.docx` and EDX Quill JSON, and read from `.doc` (sizes from `.rtf` too). If a document asks for a font your computer doesn't have, the box still shows its name and the text is drawn in a similar font; the name is kept when you save, so it looks right again on a computer that has it.

Inline code always shows in the code font; switching code off brings back the font you chose.

## Links

Select text and press `Ctrl+K` (or **Insert → Link**). Type an address: `example.com` becomes `https://example.com` and `name@example.com` becomes an email link. With nothing selected, the word at the cursor gets the link. To remove a link, open the same box and clear the address.

Point at a link to see its address. **Ctrl+click** it to open it in your browser (a plain click just puts the cursor there, so you can edit the text). With the cursor in a link, the status bar shows where it goes.

Like Word, typing straight after a link, or pressing Enter at its end, carries on in plain text; typing inside a link keeps it linked.

## Page breaks

`Ctrl+Enter` (or **Insert → Page break**) starts a new page when printed or opened in Word. It shows as a dashed line labelled *Page break*; delete it like a character.

## Columns

Select the paragraphs you want side by side and choose **Format → Columns**: two, three or four columns, the gap between them, and a line down the middle if you like. With nothing selected, it changes the whole part the cursor is in.

On the page you write on, the text stays in one long column as wide as it will print, with a mark where the columns start and end. **File → Page preview** (`Ctrl+F2`) shows them side by side, as the printer and the PDF will. Double-click a mark to change its columns.

- **Insert → Column break** (`Ctrl+Shift+Enter`) moves on to the next column.
- When something follows the columns, they end level with each other. At the end of a document they fill up one after another, as in Word.
- A picture wider than its column is narrowed to fit it.

## Find and replace

- `Ctrl+F` finds, `Ctrl+H` finds and replaces. Every match is highlighted and the bar counts them.
- **Match case**, **Whole words** and **Regex** (Java regular expressions; use `$1` in the replacement for groups).
- `Enter` or `F3` goes to the next match, `Shift+Enter` or `Shift+F3` to the previous one.
- **Replace all** is one step to undo.

## The command palette

`Ctrl+Shift+P` (or `Ctrl+/`) opens a search box over everything EDX Quill can do. Type the start of a word or two, like `head 2`, `crate` or `zoom`, then use the arrow keys and Enter. Each word you type has to start a word of the command's name or description.

## Paper and zoom

- **Theme**: **View → Theme**. *Match the system* (the default) uses Rose Dawn, the light theme, when your computer is set to light, and E_DX Rose, the dark one, otherwise. Or pick one to always use it. The change shows the next time EDX Quill opens.
- **Night paper** and **White paper**: `Ctrl+Shift+T`, or **View**. With Rose Dawn, Night paper becomes **Blush paper**. White paper is closer to how a printed page looks. Printing always uses white.
- **Zoom** from 50% to 300%, like Word:
  - hold `Ctrl` and turn the mouse wheel (or scroll on a trackpad); the text under the pointer stays where it is;
  - the zoom corner at the bottom right: `−` and `+`, the slider, and the percentage, which offers set sizes, **Page width** and **Whole page**;
  - `Ctrl+=` and `Ctrl+-`, and `Ctrl+0` for 100%;
  - **View → Fit page width** and **Fit whole page**.

  Zoom only changes what you see: the document, its fonts and its printing stay the same.
- **File → Page setup**: title, author, paper size and direction, margins in centimetres, and the header and footer.

## Undo

`Ctrl+Z` undoes a word of typing at a time, and a whole change (a style, a paste, Replace all) in one step. `Ctrl+Y` or `Ctrl+Shift+Z` redoes.

## Copy and paste

Copying inside EDX Quill keeps formatting, tables and page breaks, including between windows. Copying to another app gives plain text. `Ctrl+Shift+V` pastes without formatting.
