# Building and contributing

## Build

You need JDK 21 and Maven 3.8 or newer.

```bash
git clone https://github.com/Edx-X11/EDX-Quill.git
cd EDX-Quill
mvn verify                       # compile and run the tests
java -jar target/edx-quill.jar   # start EDX Quill
```

EDX Quill has no runtime dependencies: it uses only the JDK (Swing for the window, StAX for Word's XML, java.util.zip for packages). JUnit is used for the tests.

## How the code is laid out

| Package | What's in it |
|---|---|
| `io.github.edxx11.quill.model` | The document: `Doc`, `Block` (paragraph, table, page break), `Run`, `Style`, `Mark`, `Align`. Immutable records. |
| `io.github.edxx11.quill.io` | File formats: `DocxReader` and `DocxWriter`, `DocReader` (Word 97–2003 through `Cfb`, plus `RtfReader` and `HtmlText`), `TextIO`, `QuillJson`, `CrateExport`, and `Formats`, which picks the right one. |
| `io.github.edxx11.quill.ui` | The editor: `EditorWindow`, `EditorPane` (typing, shortcuts, undo, clipboard), `QuillDocument` (Swing's text model and the conversion to and from `Doc`), `QuillEditorKit` (list markers, quote bars, code panels), `Blocks` (tables and page breaks), `PageView`, `FindBar`, `OutlinePanel`, `CommandPalette`, `Theme` (E_DX Rose), `Recovery`, `Settings`. |

## Tests

`mvn verify` runs:

- round trips through every format, including a document with every feature;
- real files written by python-docx and LibreOffice (`.docx`, Word 97 `.doc`, RTF saved as `.doc`), which must read the same;
- 600 deliberately damaged files, which must fail with a clear message, never a crash or a hang;
- the editor itself: typing, Markdown shortcuts, lists, marks, links, tables, undo and paste.

## Releases

Every push to `main` that changes the app runs the **Release** workflow:

1. builds and tests the jar, with version `1.0.<build number>` (the `1.0` comes from `<revision>` in `pom.xml`);
2. makes the icons, then uses `jpackage` to build a Java-included app for Windows (`.msi` and portable `.zip`) and Linux (`.deb`, `.tar.gz` and, with `appimagetool`, the AppImage);
3. publishes them as a GitHub release with a `SHA256SUMS` file.

Pull requests and other branches build all the installers too (the **CI** workflow), and keep them as downloadable artifacts for two weeks, so you can try a change before it's released.

The wiki is the `wiki/` folder; the **Publish wiki** workflow copies it here when it changes on `main`.

## Contributing

Issues and pull requests are welcome. Please keep EDX Quill dependency-free, add a test for anything you fix, and match the existing style: plain words in the interface, and messages that say what happened and what to do.
