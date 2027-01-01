# Questions

### Is EDX Quill free?

Yes, completely. It's open source under the MIT licence: no account, no adverts, no paid version, no time limit.

### Which computers does it run on?

- **Windows** 10 and 11, 64-bit.
- **macOS** 11 Big Sur or newer, with a download for Apple silicon Macs (M1 and later) and one for Intel Macs.
- **Linux**, 64-bit, on a PC (x86_64) or ARM (aarch64, such as a Raspberry Pi): AppImage for any distribution, `.deb` for Debian and Ubuntu, and a `.tar.gz`.

The `.jar` runs anywhere Java 21 does, including ARM Linux boards like the Raspberry Pi. Step-by-step help: [Windows](Installing-on-Windows), [Mac](Installing-on-a-Mac), [Linux](Installing-on-Linux).

### Which Mac download do I need?

**Apple menu → About This Mac.** If it says **Chip: Apple M1** (or M2, M3, M4…), get `mac-apple-silicon`. If it says **Processor: … Intel**, get `mac-intel`.

### Why does my Mac or Windows warn me before opening it?

Both trust apps signed with a paid developer certificate, which a free project like EDX Quill doesn't have yet. The warning only appears the first time. The install pages for [Windows](Installing-on-Windows#why-the-smartscreen-warning) and [Mac](Installing-on-a-Mac#3-open-it-the-first-time) show what to click, and how to check your download is genuine.

### Do I need Java?

No, unless you use the `.jar`. The Windows, Mac and Linux downloads carry their own copy of Java inside, so nothing else is installed on your computer and other programs aren't affected.

### Will my Word document look exactly the same?

The words, styles, lists, tables, links, fonts and colours, spacing, pictures, footnotes, comments, headers and footers come through, both ways. Line and page breaks can fall in slightly different places, as they do between Word and LibreOffice. [File formats](File-Formats) lists what isn't kept, such as charts.

### Can it open my old `.doc` files from Word 97, 2000, XP, 2003 or 2007?

Yes. EDX Quill reads the Word 97–2003 format itself, including headings, lists, tables, pictures, footnotes and comments, on a computer or a phone. It can't open files from Word 6 or Word 95 (from before 1997), or password-protected files. It never changes a `.doc`: **Save** makes a `.docx` next to it.

### Why can't it save `.doc`?

The old binary format is closed and fragile to write, and every version of Word since 2007 (and LibreOffice, Google Docs, Pages and WPS) opens `.docx`. Saving `.docx` is the safer choice.

### Can it open Google Docs?

Yes, ones shared with "Anyone with the link": **File → Open Google Doc…** and paste the link, or open a `.gdoc` file from Google Drive for desktop. For a private document, download it from Google Docs as Microsoft Word first. It can save to Google Docs too. See [File formats](File-Formats#google-docs).

### Can it make PDFs?

Yes: **File → Export → PDF**. It looks exactly as it prints, and its text can be searched and copied, with clickable links and bookmarks. **Export** also makes web pages, Markdown, and `.zip` or `.tar.gz` archives with the document in five formats.

### Does it spell-check?

Yes, as you type. English (British and American) is built in, and it uses other Hunspell dictionaries it finds on your computer. See [Writing in EDX Quill](Writing-in-EDX-Quill#spelling).

### Does it save to the cloud?

If you want it to. It finds your Google Drive, OneDrive, Dropbox and iCloud Drive folders, opens and saves there, and can put a dated copy there each time you save. See [Backup and cloud](Backup-and-Cloud).

### Can two people edit the same document?

Not at the same time. Send the `.docx` back and forth, or use an `.rbicrate` if you want to know a file arrived exactly as it was sent.

### Is my writing sent anywhere?

No. Documents stay on your computer. The only thing EDX Quill sends is a once-a-day question to GitHub, "is there a newer version?" (and then downloads it, if you let it), which you can switch off. See [Privacy and updates](Privacy-and-Updates).

### Where does it keep its settings?

See [Settings and files](Settings-and-Files).

### How do I update?

You don't need to: EDX Quill checks once a day, downloads a new version in the background, and installs it when you close EDX Quill. Out of the box it asks first; **Help → Updates** can make it fully automatic, only tell you, or never check. **Help → Check for updates** checks straight away. The `.deb` is the exception: it needs your password, so EDX Quill shows the command instead. [Privacy and updates](Privacy-and-Updates) explains it all.

### How do I uninstall it?

- **Windows:** Settings → Apps → Installed apps → EDX Quill → Uninstall. For the portable version, delete its folder.
- **Mac:** drag EDX Quill from Applications to the Bin.
- **Linux AppImage:** delete the file.
- **Debian/Ubuntu:** `sudo apt remove edx-quill`.

To remove your settings too, delete the folder listed in [Settings and files](Settings-and-Files).

### Why "Quill"?

It's a writing tool, and the icon is a rose quill in the E_DX Rose colours. It began life as Note-Keeping, a small Rust program for numbered notes.
