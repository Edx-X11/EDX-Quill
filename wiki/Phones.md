# Phones and browser

The phone version of EDX Quill opens, edits and saves Word (`.docx`) and OpenDocument (`.odt`) files, and Markdown, plain text, web pages and RTF.

## Installing

### Android

Android 8 or later. Download `EDX-Quill-…-android.apk` from the [releases page](https://github.com/Edx-X11/EDX-Quill/releases/latest) on the phone and open it. Android asks you to allow installs from your browser the first time.

The app has no internet permission, so it can't look for updates itself. Get new versions from the releases page, or let [Obtainium](https://github.com/ImranR98/Obtainium) do it.

### iPhone and iPad

There are two ways:

- **In Safari, with nothing to install:** open **[quill.etworks.xyz/app](https://quill.etworks.xyz/app/)**, then **Share → Add to Home Screen**. It works without a connection after the first time. Documents are kept in Safari's storage, which iOS can clear if you don't use it for a while, so save anything important to Files.
- **As an app** (iOS 15 or later): `EDX-Quill-…-ios-unsigned.ipa`, with [AltStore](https://altstore.io/) or [Sideloadly](https://sideloadly.io/). Apple only lets apps in without them from its own store.

### Any browser

[quill.etworks.xyz/app](https://quill.etworks.xyz/app/) works on computers too. Nothing you write leaves your browser.

## Opening and sending

- **Open a file** shows the phone's own chooser: its folders, and any cloud app you have, such as Google Drive, OneDrive or Dropbox. **Save** puts changes back in the same file, if the app allows it.
- **From another app**, such as a document someone sent in WhatsApp: choose **Open with → EDX Quill**. Those are only lent, so Save asks where to keep yours.
- **Share** sends it to any app: WhatsApp, Teams, email, whatever is on the phone. As a Word document, PDF, OpenDocument, text, Markdown or web page.
- **Share → Save to your files** puts a copy in a folder or cloud app of your choice.

## In step with your computer

Settings → **Synced folder** keeps your documents in a folder you choose. Then:

1. On the phone, make a folder such as `Documents/EDX Quill` and choose it.
2. In [EDX Drive](https://github.com/Edx-X11/edx-cloud) on the phone, go to **Sync and backup → Sync this phone**. Choose **Documents**, your computer, and **Two-way sync**.
3. On the computer, open the documents from that folder with EDX Quill.

If a document changed on the computer while you had it open on the phone, both are kept: yours is saved beside it as `Name (from this phone).docx`.

On an iPhone, choose a folder in iCloud Drive instead. iCloud for Windows and Macs keep it the same.

## What's kept in a Word file

Whatever you don't change goes back exactly as it was. In a paragraph you do change, charts, text boxes, comments, tracked changes and content controls stay in place. They're shown, but can't all be edited on a phone.

**Equations** are drawn properly. Tap one to change it, or use **Insert → Equation** to write a new one: with the buttons, or as LaTeX. It shows as you build it, with a box in each part that's still empty; **Next part** moves on to it. They stay real equations in Word and OpenDocument files.

Tracked changes are marked. Tap one to see who made it and when, and accept or reject it; **One by one** in the strip goes through them in order, and **Accept all** or **Reject all** settles the lot. What you leave stays tracked in Word.

To track your own, choose **⋮ → Track my changes**. What you add is underlined in green, what you take out is struck through in red, and each change carries your name. The document remembers that it's on, so the next person's changes are tracked too, in Word or in EDX Quill on a computer. Formatting, and adding or removing tables and their rows, happen straight away. Only Word documents can hold tracked changes, so for any other kind EDX Quill asks whether to save a new Word document or accept them all. PDFs, prints and plain text show the finished text.

Old `.doc` files (Word 97 to 2003) and `.rtf` files open too. They're never changed: your work is kept in a new `.docx`. The same goes for an OpenDocument file that holds something EDX Quill can't keep, and for a text file you add formatting to.

An OpenDocument file is written afresh, so its text boxes, charts, comments and tracked changes aren't kept. EDX Quill says so and leaves the original alone until you save.

## What the phone version can't do yet

- Open files with a password.
- Show pages exactly as they'll print. **Page view** and PDFs come close.

## For whoever makes the releases

Android only accepts an update signed with the same key as the app it replaces. Add a repository secret called `ANDROID_KEY_PASSWORD` with at least 20 random characters (**Settings → Secrets and variables → Actions**). The next release makes a key and keeps it in the repository, encrypted with that password. Without it, each release has a throwaway key: people have to remove the app before updating, and **that deletes the documents kept in it**.
