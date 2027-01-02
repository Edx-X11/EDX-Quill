# Release notes

Every change to `main` becomes a release: the full list, with downloads, is on the [releases page](https://github.com/Edx-X11/EDX-Quill/releases). These are the highlights.

## 1.1

- **Undo** goes back 1,000 steps instead of 100.
- **Damaged files are repaired**: a Word or OpenDocument file that was cut short or has a bad patch in it opens with everything that can still be read, on computers and phones. It opens as a new document, so the damaged one is left as it was.
- Invisible characters that made a saved Word file impossible to open again are left out.
- **Long tables** are quick to work in: leaving a cell, undo and adding rows no longer wait for the whole table to be measured again.
- **Tables** sort numbers however they're written (`1,5`, `1.234,50 €`, `12%`), and lists, headings and quotes inside cells are kept in web pages.
- **OpenDocument files** keep the kind of paragraph and the comments in deletions that are still tracked, so turning one down brings a heading back as a heading.
- **Copy, cut and paste work again**, from the menu and the keyboard. They did nothing in earlier versions.
- **Pictures**: insert, paste or drop them, drag to resize, and give them descriptions. Kept in Word, OpenDocument, JSON, PDF, web page and Markdown files.
- **OpenDocument**: opens and saves `.odt`, the format LibreOffice uses.
- **Backup and cloud**: a dated copy in your Google Drive, OneDrive, Dropbox or iCloud Drive folder each time you save, and direct sign-in for the first three with an app key. **Version history** brings back any earlier version.
- **Android, iPhone and the browser**: a phone version that opens, edits and saves the same files, and sends them to any app. See [Phones](Phones).
- **Your own drive**: backups can go to an EDX Drive, a NAS or Nextcloud over WebDAV.
- **Equations**: **Insert → Equation** writes them with buttons or LaTeX and shows them as you go. Kept in Word, OpenDocument, web page, Markdown, JSON and PDF files, and shown on phones.
- **Save to Google Docs**: **File → Save to Google Docs** makes a Google Doc of your document, and updates the same one each time after that. Open it again from **File → Open Google Doc**. See [File formats](File-Formats#google-docs).
- **Backups over 4 MB** straight to Google Drive are sent the way Google asks for big files.
- **Equations on phones**: write new ones and change the ones in a document, with buttons or LaTeX. They're kept in Word, OpenDocument and web page files, and text files say `1/2` for a fraction instead of `12`.
- **Columns**: **Format → Columns** sets a few paragraphs or the whole document in two, three or four columns, kept in Word, OpenDocument, web page, JSON and PDF files. There's a **Newsletter** template to start from.
- **Page preview** (`Ctrl+F2`) shows the pages exactly as they print, in a window you can leave open while you write.
- **Tidier page ends**: a paragraph never leaves a single line alone at the foot of a page or the top of the next, and headings stay with their text.
- **Tabs** for several documents in one window. Drag one out to give it a window of its own. A file you open while EDX Quill is running becomes a tab there.
- **Your original is safe**: EDX Quill says when a Word or OpenDocument file holds something it can't keep, and offers to keep the original before the first save.
- **Tracked changes** stay in the file. Accept or reject them one at a time or all together, and track your own: **Review → Track changes** on a computer, **⋮ → Track my changes** on a phone.
- **Footnotes, comments, a table of contents, headers and footers**, all kept in Word files both ways.
- **Text colour, highlight, superscript, subscript, line spacing, indents, checklists**, a format painter and changing case.
- **Tables** hold formatted text and pictures in every cell, with merged cells, heading rows, cell colours, sorting and columns you drag to size. Undo now covers tables.
- **New lines inside a paragraph** with `Shift+Enter`, as in an address. Word files that have them no longer open with each line as a paragraph of its own.
- **Old `.doc` files** come across far more completely: pictures, footnotes, comments, links, colours, spacing, merged cells, paper, headers and footers. Phones open them too.
- On phones, a file EDX Quill can't save without losing something is never written over: your work goes in a new document beside it.
- On phones, the open document stays open, at the same place, when Android rebuilds or closes the app behind your back.
- **Spelling** checked as you type, British and American.
- **Page setup**: eight paper sizes, portrait or landscape, and each margin on its own.
- **Pasting** from the web, Word and Google Docs keeps the formatting, and copying to them does too.
- **Templates**, special characters, word count, tidy typing and saving by itself.
- Page numbers are now a footer you can change or remove. Word documents made elsewhere print with their own header and footer instead of EDX Quill's page number.

## 1.0.2 and later

- **Flatpak and snap**: every release has a `.flatpak` and a `.snap` file, built and tested before the release goes out. Installed from those files, EDX Quill tells you when there's a new version.
- **Saving in more places**: saving works in folders that don't allow hidden files, such as the home folder inside a snap.
- **Export to PDF**: page for page as it prints, with real text in your fonts (sharp at any size, and small files), clickable links and contents, bookmarks for headings, and the title and author.
- **Evener text**: letters are measured at their true widths, so words are evenly spaced, right-aligned text ends in a straight line, and 11 points is 11 points.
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
