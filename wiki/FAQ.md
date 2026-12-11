# Questions

### Is EDX Quill free?

Yes, completely. It's open source under the MIT licence: no account, no adverts, no paid version, no time limit.

### Which computers does it run on?

Windows 10 and 11 (64-bit) and 64-bit Linux, with installers for both. The `.jar` runs anywhere Java 21 does, Macs included, but there's no Mac installer yet.

### Do I need Java?

No, unless you use the `.jar`. The Windows and Linux downloads carry their own copy of Java inside, so nothing else is installed on your computer and other programs aren't affected.

### Will my Word document look exactly the same?

The words, paragraphs, headings, lists, tables, links, alignment, fonts and sizes, and bold/italic/underline/strikethrough come through, both ways. Line and page breaks can fall in slightly different places, as they do between Word and LibreOffice. Pictures, headers and footers, footnotes, comments and text colours aren't kept yet: see [File formats](File-Formats#what-survives). The first time, **Save as** a new name so your original stays as it was.

### Can it open my old `.doc` files from Word 97, 2000, XP, 2003 or 2007?

Yes. EDX Quill reads the Word 97–2003 format itself, including headings, lists, tables and character formatting. It can't open files from Word 6 or Word 95 (from before 1997), or password-protected files. It never changes a `.doc`: **Save** makes a `.docx` next to it.

### Why can't it save `.doc`?

The old binary format is closed and fragile to write, and every version of Word since 2007 (and LibreOffice, Google Docs, Pages and WPS) opens `.docx`. Saving `.docx` is the safer choice.

### Does it spell-check?

Not yet. It's on the [roadmap](Roadmap).

### Can two people edit the same document?

Not at the same time. Send the `.docx` back and forth, or use an `.rbicrate` if you want to know a file arrived exactly as it was sent.

### Is my writing sent anywhere?

No. Documents stay on your computer. The only thing EDX Quill sends is a once-a-day question to GitHub, "is there a newer version?", which you can switch off. See [Privacy and updates](Privacy-and-Updates).

### Where does it keep its settings?

See [Settings and files](Settings-and-Files).

### How do I update?

**Help → Check for updates** tells you if there's a new version and opens the download page. Install the new version over the old one; your settings and recent files stay.

### How do I uninstall it?

- **Windows:** Settings → Apps → Installed apps → EDX Quill → Uninstall. For the portable version, delete its folder.
- **Linux AppImage:** delete the file.
- **Debian/Ubuntu:** `sudo apt remove edx-quill`.

To remove your settings too, delete the folder listed in [Settings and files](Settings-and-Files).

### Why "Quill"?

It's a writing tool, and the icon is a rose quill in the E_DX Rose colours. It began life as Note-Keeping, a small Rust program for numbered notes.
