# RBI crates

An **RBI crate** (`.rbicrate`) is a packed, checked bundle of files from the [RBIndustries tools](https://edx-x11.github.io/rbi/). EDX Quill exports a document as a crate holding three copies of it, so whoever receives it can open it however suits them, and can tell it arrived exactly as it was sent.

## Making one

**File → Export to RBI crate** (`Ctrl+Shift+E`), or the command palette: type `crate`. Pick a name and folder. The document you're editing doesn't change; the crate is a copy.

From the command line: `edx-quill --convert notes.docx notes.rbicrate`.

## What's inside

A crate is a zip file with a fixed layout:

| Entry | What it is |
|---|---|
| `mimetype` | First, uncompressed: `application/vnd.rbi.crate`, so programs can recognise a crate from its first bytes. |
| `files/NAME.docx` | The document for Word, LibreOffice, Google Docs and Pages. |
| `files/NAME.quill.json` | The document in [EDX Quill JSON](EDX-Quill-JSON), with nothing lost. |
| `files/NAME.txt` | The plain text, for anything else. |
| `rbi-crate.json` | The label, who packed it and when, and for every file its size and SHA-256 checksum. |

`rbi-crate.json` looks like this:

```json
{
  "format": "rbi-crate",
  "formatVersion": 2,
  "label": "this is a title",
  "packedBy": "EDX Quill",
  "packedAt": "2026-12-11T15:29:17Z",
  "files": [
    { "path": "files/this is a title.docx", "sha256": "…", "bytes": 4608, "tags": ["document", "edx-quill"] }
  ]
}
```

## Opening one

- **In EDX Quill**: **File → Open**, choose the crate. EDX Quill checks every file against its checksum first, then opens the JSON copy (or the `.docx` if there's no JSON). If anything doesn't match, it says the crate was damaged or changed and doesn't open it.
- **With rbi**: `rbi crate open FILE.rbicrate` shows what's inside and offers to unpack it, checking every file.
- **With anything else**: rename it to `.zip`, or open it with 7-Zip, The Unarchiver, Ark or File Roller. The three files are in `files/`.

A crate is never changed by editing what came out of it: the status bar says *Opened from a crate*, and **Save** makes a new `.docx` instead.

## Why three copies?

Because people open documents in different places. The `.docx` covers word processors, the JSON keeps every detail for EDX Quill and for scripts, and the `.txt` opens on anything, including a phone. The checksums mean a crate that was cut short or changed on the way never opens silently wrong.
