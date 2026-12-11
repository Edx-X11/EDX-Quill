# Writing in EDX Quill

## The window

- **Toolbar** across the top: new, open, save, undo and redo, the paragraph style, character formatting, lists, alignment, links, tables, page breaks, find, the outline, paper, crate export and the command palette. Hover over a button to see its name and shortcut. **View → Show toolbar** hides it.
- **Outline** on the left: every title and heading. Click one to jump there. **View → Show outline** hides it.
- **The page** in the middle: the real size of A4 or Letter at 100% zoom, with your margins. Small numbers in the right margin show where each printed page will start.
- **Status bar** at the bottom: the page you're on, words, characters, the file type, the zoom, and whether your work is saved.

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

Markdown shortcuts work at the start of a body text paragraph. Pressing Enter at the end of a heading or quote starts a body text paragraph.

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
| Clear formatting | `Ctrl+Space` |

With nothing selected, the formatting applies to what you type next.

## Links

Select text and press `Ctrl+K` (or **Insert → Link**). Type an address: `example.com` becomes `https://example.com` and `name@example.com` becomes an email link. With nothing selected, the word at the cursor gets the link. To remove a link, open the same box and clear the address.

## Tables

**Insert → Table** asks for rows and columns.

- **Click** a cell to type in it. **Tab** moves to the next cell, and adds a row at the end. **Enter** finishes the cell; **Shift+Enter** starts a new line inside it. **Esc** goes back to the page.
- **Right-click** a cell to insert or delete rows and columns.
- A table is one object on the page: put the cursor just after it and press Backspace to delete the whole table.

Cells you don't change keep their original formatting when you save. Cells you type in are saved as plain text.

## Page breaks

`Ctrl+Enter` (or **Insert → Page break**) starts a new page when printed or opened in Word. It shows as a dashed line labelled *Page break*; delete it like a character.

## Find and replace

- `Ctrl+F` finds, `Ctrl+H` finds and replaces. Every match is highlighted and the bar counts them.
- **Match case**, **Whole words** and **Regex** (Java regular expressions; use `$1` in the replacement for groups).
- `Enter` or `F3` goes to the next match, `Shift+Enter` or `Shift+F3` to the previous one.
- **Replace all** is one step to undo.

## The command palette

`Ctrl+Shift+P` (or `Ctrl+/`) opens a search box over everything EDX Quill can do. Type a few letters, like `head 2` or `crate`, and press Enter.

## Paper and zoom

- **Night paper** and **White paper**: `Ctrl+Shift+T`, or **View**. White paper is closer to how a printed page looks. Printing always uses white.
- **Zoom**: `Ctrl+=` and `Ctrl+-` from 50% to 300%; `Ctrl+0` for 100%.
- **File → Document settings**: title, author, A4 or Letter, and margins in centimetres.

## Undo

`Ctrl+Z` undoes a word of typing at a time, and a whole change (a style, a paste, Replace all) in one step. `Ctrl+Y` or `Ctrl+Shift+Z` redoes.

## Copy and paste

Copying inside EDX Quill keeps formatting, tables and page breaks, including between windows. Copying to another app gives plain text. `Ctrl+Shift+V` pastes without formatting.
