# Release notes

Every change to `main` becomes a release: the full list, with downloads, is on the [releases page](https://github.com/Edx-X11/EDX-Quill/releases). These are the highlights.

## 1.0.2 and later

- **Flatpak and snap**: every release has a `.flatpak` and a `.snap` file, built and tested before the release goes out. The Flathub and Snap Store listings are coming soon; installed from a store, the store keeps it up to date.
- **Saving in more places**: saving works in folders that don't allow hidden files, such as a snap's home folder.
- **Export to PDF**: page for page as it prints, with searchable, copyable text, clickable links, bookmarks for headings, and the title and author.
- **Export to web page, Markdown, `.zip` and `.tar.gz`**: the archives hold the document as Word, PDF, EDX Quill JSON, Markdown and text. EDX Quill opens its own `.zip` again, and opens `.html` files.
- **Open Google Docs**: **File → Open Google Doc…** takes a link (documents shared with "Anyone with the link"); `.gdoc` files from Google Drive for desktop open too, and `--convert` takes a link.
- **Zoom like Word**: `Ctrl` + mouse wheel zooms around the pointer, and a zoom corner in the status bar has a slider, set sizes, **Page width** and **Whole page**.
- **Printing** now lays out pages itself: page breaks start new pages, lines and table rows are never cut, and pages are numbered, exactly matching the PDF.
- **EDX Quill updates itself.** It downloads new versions in the background, checks each against the release's SHA-256, and installs it when you close EDX Quill, then can restart straight into the new version. **Help → Updates** chooses between installing automatically, asking first (the start), only telling you, or never checking. Works for the Windows installer and portable version, both Mac downloads, the AppImage, the Linux `.tar.gz` and the `.jar`; for the `.deb` it shows the command.
- **Mac installers**: a `.dmg` for Macs with Apple silicon (M1 and later) and one for Intel Macs, with Java built in. Cmd+Q asks about unsaved work, **About EDX Quill** is in the app menu, and Finder's **Open With** offers EDX Quill for Word, RTF, text and JSON files without taking them over from Word or Pages. `.rbicrate` files get the EDX Quill icon.
- On a Mac, the status bar and tooltips say Cmd instead of Ctrl.
- The wiki has step-by-step install pages for each system, and new pages on working with Word documents, RBI crates, and printing.
- **Fonts and sizes**: font and size boxes on the toolbar, as in Word, with each font shown in itself; `Ctrl+]` and `Ctrl+[` make text bigger and smaller; `Ctrl+Shift+F` chooses a font. Kept in `.docx` and JSON, and read from old `.doc` files.
- **Links stop where they end**: typing after a link or pressing Enter at its end no longer carries the link on. With the cursor in a link, the status bar shows where it goes.
- Fixed: text after a line break inside a Word run lost its bold or italic; after formatting a selection, typing straight after it used the old formatting.
- **Check for updates**: once a day EDX Quill asks GitHub whether a new version is out and says so in the status bar. **Help → Check for updates** asks straight away; **Help → Check for updates automatically** switches it off.
- **Ctrl+click a link** to open it; pointing at a link shows its address.
- **Selection count**: the status bar shows how many words are selected.
- **The toolbar wraps** onto a second row in narrow windows instead of hiding buttons.
- **Command palette** matches the start of words, so `ex` finds Export without listing everything containing "ex".
- **Help → Report a problem** opens the issue form.
- Screen readers announce the toolbar buttons by name.
- Fixed: a recovered plain-JSON file could be saved as EDX Quill JSON; a file that failed to open left an empty window behind; opening an `.rtf` said it was a Word 97–2003 file.
- Reads Word's content controls, smart tags, custom XML and simple fields.
- A website at [edx-x11.github.io/EDX-Quill](https://edx-x11.github.io/EDX-Quill/).

## 1.0.1

The first release of EDX Quill, replacing the Note-Keeping program.

- Opens `.docx`, `.doc` (Word 97–2003, plus RTF and web pages saved as `.doc`), `.txt`, `.json` and `.rbicrate`.
- Saves `.docx`, `.txt` and `.json`; exports RBI crates.
- Title, headings, quotes, code, nested lists, tables, links, page breaks, alignment and character formatting.
- Word shortcuts, Markdown shortcuts, find and replace, outline, command palette, Night and White paper, zoom, printing.
- Safe saving and crash recovery.
- Windows `.msi` and portable `.zip`; Linux AppImage, `.deb` and `.tar.gz`; the `.jar`.
