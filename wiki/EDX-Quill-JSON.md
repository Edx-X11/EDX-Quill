# EDX Quill JSON

EDX Quill's own format is the document written out as JSON. Nothing is lost, it's easy to read and write from other programs, and it's one of the three copies inside an [RBI crate](File-Formats#rbi-crates). This page is the full description of version 1.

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
| `version` | `1`. EDX Quill refuses files with a higher number and says to update. |
| `meta.title`, `meta.author` | Saved as the `.docx` file's properties. |
| `meta.pageSize` | `"A4"` or `"LETTER"`. |
| `meta.marginTwips` | All four margins, in twentieths of a point: 1440 is one inch, 567 is one centimetre. |
| `body` | The blocks, in order. |

## Blocks

### Paragraph

```json
{ "type": "paragraph", "style": "ListNumber", "align": "center", "level": 1,
  "runs": [ { "text": "Hello " }, { "text": "world", "marks": ["bold", "italic"], "link": "https://example.com" } ] }
```

| Key | Values | Default |
|---|---|---|
| `style` | `Normal`, `Title`, `Heading1`, `Heading2`, `Heading3`, `Quote`, `Code`, `ListBullet`, `ListNumber` | `Normal` |
| `align` | `left`, `center`, `right`, `justify` | `left` |
| `level` | List nesting, `0` to `8` (only for list styles) | `0` |
| `runs` | Pieces of text with the same formatting | none (an empty paragraph) |

A run's `text` can hold tabs but no line breaks: each line is its own paragraph. `marks` can be `bold`, `italic`, `underline`, `strike` and `code`. `link` is a web or `mailto:` address. `font` is a font family name chosen by hand, and `size` a size in points (1 to 1638, in half points, like `10.5`); leave them out to use the paragraph style's font and size.

```json
{ "text": "Big Georgia", "font": "Georgia", "size": 20 }
```

### Table

```json
{ "type": "table", "rows": [
  [ [ { "type": "paragraph", "runs": [ { "text": "Name", "marks": ["bold"] } ] } ],
    [ { "type": "paragraph", "runs": [ { "text": "Score" } ] } ] ],
  [ [ { "type": "paragraph", "runs": [ { "text": "Baa" } ] } ],
    [ { "type": "paragraph", "runs": [ { "text": "3" } ] } ] ]
] }
```

`rows` is a list of rows; each row a list of cells; each cell a list of paragraphs (at least one).

### Page break

```json
{ "type": "pageBreak" }
```

## Reading and writing it elsewhere

- Unknown keys are ignored and unknown marks dropped, so newer files mostly still open in older versions.
- `edx-quill --json FILE` prints any document as EDX Quill JSON; `edx-quill --convert notes.json notes.docx` turns it back into Word.
