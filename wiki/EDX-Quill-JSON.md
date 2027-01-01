# EDX Quill JSON

EDX Quill's own format is the document written out as JSON. Nothing is lost, it's easy to read and write from other programs, and it's one of the three copies inside an [RBI crate](File-Formats#rbi-crates). This page describes versions 1 and 2. EDX Quill writes version 1 whenever a document uses nothing newer, so older copies can still open it.

## The file

```json
{
  "format": "edx-quill",
  "version": 1,
  "meta": { "title": "Notes", "author": "E_DX", "pageSize": "A4", "marginTwips": 1440 },
  "body": [ … blocks … ]
}
```

| Key | Meaning |
|---|---|
| `format` | Always `"edx-quill"`. Files without it open as plain JSON text instead. |
| `version` | `1`, or `2` when the document uses anything marked *2* below. EDX Quill refuses files with a higher number and says to update. |
| `meta.title`, `meta.author` | Saved as the `.docx` file's properties. |
| `meta.pageSize` | `"A4"` or `"LETTER"`; in *2* also `"A3"`, `"A5"`, `"B5"`, `"LEGAL"`, `"TABLOID"` and `"EXECUTIVE"`. |
| `meta.marginTwips` | All four margins, in twentieths of a point: 1440 is one inch, 567 is one centimetre. |
| `meta.page` | *2.* `landscape`, `topTwips`, `rightTwips`, `bottomTwips`, `header` and `footer`. Tabs split a header or footer into left, centre and right; `{page}`, `{pages}`, `{title}` and `{date}` are filled in. Without it, pages are numbered at the foot. |
| `body` | The blocks, in order. |

## Blocks

### Paragraph

```json
{ "type": "paragraph", "style": "ListNumber", "align": "center", "level": 1,
  "runs": [ { "text": "Hello " }, { "text": "world", "marks": ["bold", "italic"], "link": "https://example.com" } ] }
```

| Key | Values | Default |
|---|---|---|
| `style` | `Normal`, `Title`, `Heading1`, `Heading2`, `Heading3`, `Quote`, `Code`, `ListBullet`, `ListNumber`, and in *2* `Checklist` | `Normal` |
| `align` | `left`, `center`, `right`, `justify` | `left` |
| `level` | List nesting, `0` to `8` (only for list styles) | `0` |
| `lineSpacing` | *2.* A multiple, like `1.5` | the style's |
| `spaceBefore`, `spaceAfter` | *2.* Points | the style's |
| `indent`, `firstLineIndent` | *2.* Points; a first line below zero hangs out | `0` |
| `checked` | *2.* `true` for a ticked checklist item | `false` |
| `runs` | Pieces of text with the same formatting | none (an empty paragraph) |

A run's `text` can hold tabs but no line breaks: each line is its own paragraph, or a `lineBreak` run. `marks` can be `bold`, `italic`, `underline`, `strike` and `code`. `link` is a web or `mailto:` address. `font` is a font family name chosen by hand, and `size` a size in points (1 to 1638, in half points, like `10.5`); leave them out to use the paragraph style's font and size.

```json
{ "text": "Big Georgia", "font": "Georgia", "size": 20 }
```

Version 2 adds to runs:

| Key | Meaning |
|---|---|
| `marks` | Also `superscript` and `subscript` |
| `color`, `highlight` | Six hex digits, like `"C46B78"` |
| `comment` | `{ "author": "…", "text": "…" }` |
| `footnote` | The footnote's text; the run's `text` is then empty |
| `change` | A tracked change: `{ "kind": "added" or "deleted", "author": "…", "date": "2027-01-01T13:30:00Z" }`. A paragraph's `endChange` is the same, for its end. `meta.trackChanges` is `true` while changes are being tracked |
| `lineBreak` | `true` for a new line in the same paragraph; the run's `text` is then a space |
| `picture` | `{ "type": "image/png", "width": 240, "height": 120, "alt": "…", "data": "base64…" }`, sizes in points |

### Table

```json
{ "type": "table", "rows": [
  [ [ { "type": "paragraph", "runs": [ { "text": "Name", "marks": ["bold"] } ] } ],
    [ { "type": "paragraph", "runs": [ { "text": "Score" } ] } ] ],
  [ [ { "type": "paragraph", "runs": [ { "text": "Baa" } ] } ],
    [ { "type": "paragraph", "runs": [ { "text": "3" } ] } ] ]
] }
```

`rows` is a list of rows; each row a list of cells; each cell a list of paragraphs (at least one). Version 2 adds `headerRow` (`true`), `widths` (each column's share, adding up to 1), `fills` (a grid of cell colours, `""` for none) and `merged` (joined cells, each `[row, column, rows, columns]` counting from 0; the cells they cover stay in `rows`, empty).

### Page break

```json
{ "type": "pageBreak" }
```

### Columns

Version 2. Everything after it is in this many columns, until the next one. `count` is 1 to 4, `gap` is the space between them in points, and `line` is `true` for a line down the middle. `columnBreak` moves on to the next column.

```json
{ "type": "columns", "count": 2, "gap": 24, "line": true }
{ "type": "columnBreak" }
```

### Line and table of contents

Version 2. The contents are made from the headings wherever the document is shown.

```json
{ "type": "rule" }
{ "type": "contents" }
```

## Reading and writing it elsewhere

- Unknown keys are ignored and unknown marks dropped, so newer files mostly still open in older versions.
- `edx-quill --json FILE` prints any document as EDX Quill JSON; `edx-quill --convert notes.json notes.docx` turns it back into Word.
