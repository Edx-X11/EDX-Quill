# Command line

EDX Quill can convert and read documents without opening a window, which is handy in scripts.

| Where | Command |
|---|---|
| Linux AppImage | `./EDX-Quill-*.AppImage` (or `--appimage-extract-and-run` without FUSE) |
| Linux .deb | `/opt/edx-quill/bin/edx-quill` |
| Linux .tar.gz | `edx-quill/bin/edx-quill` |
| Any system with Java 21 | `java -jar edx-quill-*.jar` |
| macOS | `"/Applications/EDX Quill.app/Contents/MacOS/EDX Quill"` |
| Windows (installed) | `java -jar` with the `.jar`, or the bundled Java: `"%LOCALAPPDATA%\EDX Quill\runtime\bin\java.exe" -cp "%LOCALAPPDATA%\EDX Quill\app\edx-quill.jar" io.github.edxx11.quill.Main` |

The examples below use `edx-quill`.

## Open files

```bash
edx-quill report.docx notes.txt
```

Each file opens in a tab of its own. If EDX Quill is already running, the files open there. With no files, a new document opens.

## Convert

```bash
edx-quill --convert IN OUT
```

The format of `OUT` comes from its name: `.docx`, `.pdf`, `.html`, `.md`, `.txt`, `.json` (EDX Quill JSON), `.zip`, `.tar.gz` or `.rbicrate`. `IN` can be anything EDX Quill opens, or a link to a Google Doc shared with "Anyone with the link". It won't overwrite `IN` with itself.

```bash
edx-quill --convert report.docx report.pdf                 # a PDF, laid out as it prints
edx-quill --convert "https://docs.google.com/document/d/…/edit" plan.docx
```

PDF export works without a screen too (servers, CI), as long as fonts are installed.

```bash
# every old Word file in a folder to .docx
for f in *.doc; do edx-quill --convert "$f" "${f%.doc}.docx"; done
```

```powershell
# the same in PowerShell
Get-ChildItem *.doc | ForEach-Object { java -jar edx-quill.jar --convert $_.FullName ($_.FullName -replace '\.doc$', '.docx') }
```

## Read

```bash
edx-quill --text notes.docx      # the text, one paragraph per line, table cells separated by tabs
edx-quill --json notes.docx      # the whole document as EDX Quill JSON
```

`--json` pairs well with `jq`, for example to list the headings:

```bash
edx-quill --json report.docx | jq -r '.body[] | select((.style // "") | test("Heading")) | [.runs[].text] | join("")'
```

## Other options

| Option | What it does |
|---|---|
| `--version` | Prints the version |
| `--help` | Lists the options |

Exit codes: `0` worked, `1` couldn't read or write a file (the message says why), `2` the command was written wrongly.
