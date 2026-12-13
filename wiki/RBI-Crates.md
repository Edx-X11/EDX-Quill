# RBI crates

An **RBI crate** (`.rbicrate`) is a packed, checked bundle of files in the shared [.rbicrate format](https://rbicrate.etworks.xyz/), used by EDX Quill, the [RBI Crate app](https://rbicrate.etworks.xyz/) and [rbi](https://rbi.etworks.xyz/). EDX Quill exports a document as a crate holding three copies of it, so whoever receives it can open it however suits them, and can tell it arrived exactly as it was sent.

## Making one

**File → Export to RBI crate** (`Ctrl+Shift+E`), or the command palette: type `crate`. Pick a name and folder. The document you're editing doesn't change; the crate is a copy.

From the command line: `edx-quill --convert notes.docx notes.rbicrate`.

## What's inside

A crate is a zip file with a fixed layout ([the full specification](https://github.com/Edx-X11/rbicrate/blob/main/spec/SPEC.md)):

| Entry | What it is |
|---|---|
| `mimetype` | First, uncompressed: `application/x-rbicrate`, so programs can recognise a crate from its first bytes. |
| `rbi-crate.json` | The title, who made it and when, and for every file its size and SHA-256 checksum. |
| `files/NAME.docx` | The document for Word, LibreOffice, Google Docs and Pages. |
| `files/NAME.quill.json` | The document in [EDX Quill JSON](EDX-Quill-JSON), with nothing lost. |
| `files/NAME.txt` | The plain text, for anything else. |

`rbi-crate.json` looks like this:

```json
{
  "specVersion": "1.0",
  "kind": "quill-doc",
  "id": "1b59a24f-7e4b-4a87-a525-25e5100a26cd",
  "name": "this is a title",
  "created": "2026-12-13T15:29:17Z",
  "createdBy": { "tool": "EDX Quill", "version": "1.0.40" },
  "tags": ["document", "edx-quill"],
  "meta": { "primaryFile": "files/this is a title.quill.json" },
  "entries": [
    { "path": "files/this is a title.docx", "size": 4608, "sha256": "…", "mediaType": "application/vnd.openxmlformats-officedocument.wordprocessingml.document" }
  ]
}
```

The crate is written to a temporary file, checked, and only then put in place, so a half-written crate never replaces a good one.

## Opening one

- **In EDX Quill**: **File → Open**, choose the crate. EDX Quill checks the whole crate first (every file's checksum and size, and nothing missing or added), then opens the JSON copy (or the `.docx` if there's no JSON). If anything doesn't match, it says the crate was damaged or changed and doesn't open it.
- **In the [RBI Crate app](https://rbicrate.etworks.xyz/#download)**: shows VERIFIED or TAMPERED, the word and heading count, previews of each copy, and an **Open in EDX Quill** button.
- **In a browser**: drop it on [rbicrate.etworks.xyz](https://rbicrate.etworks.xyz/#verify) to check it without installing anything.
- **With rbi**: `rbi crate open FILE.rbicrate` shows what's inside and offers to unpack it, checking every file.
- **With anything else**: rename it to `.zip`, or open it with 7-Zip, The Unarchiver, Ark or File Roller. The three files are in `files/`.

A crate is never changed by editing what came out of it: the status bar says *Opened from a crate*, and **Save** makes a new `.docx` instead.

## Why three copies?

Because people open documents in different places. The `.docx` covers word processors, the JSON keeps every detail for EDX Quill and for scripts, and the `.txt` opens on anything, including a phone. The checksums mean a crate that was cut short or changed on the way never opens silently wrong.

## Crates from earlier versions

EDX Quill versions before this one wrote crates in rbi's earlier format (`application/vnd.rbi.crate`, with a `"format": "rbi-crate"` manifest). They still open in EDX Quill, the RBI Crate app and rbi, checked the same way. Re-sealing one in the RBI Crate app upgrades it.
