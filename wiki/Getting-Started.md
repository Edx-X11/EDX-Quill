# Getting started

## 1. Download

Open the [latest release](https://github.com/Edx-X11/EDX-Quill/releases/latest) and pick the file for your computer. Java is built into every download except the `.jar`, so there's nothing else to install.

| System | File |
|---|---|
| Windows 10 and 11 | `EDX-Quill-…-windows-x64.msi` (installer) or `EDX-Quill-…-windows-x64-portable.zip` (no install) |
| Linux, any distribution | `EDX-Quill-…-x86_64.AppImage` |
| Debian, Ubuntu, Linux Mint | `edx-quill_…_amd64.deb` |
| Any system with Java 21 | `edx-quill-….jar` |

## 2. Install

### Windows

Double-click the `.msi`. It installs for your account only, so it doesn't ask for an admin password, and it adds **EDX Quill** to the Start menu (in the **EDX** folder) and, if you tick the box, the desktop.

EDX Quill isn't signed with a paid certificate yet, so Windows may show **"Windows protected your PC"**. Click **More info**, then **Run anyway**.

To remove it, use **Settings → Apps → Installed apps → EDX Quill → Uninstall**.

The portable `.zip` needs no installing: unzip it anywhere (a USB stick works) and run `EDX Quill.exe` inside.

### Linux (AppImage)

1. Make the file executable: right-click it, **Properties → Permissions → Allow executing file as program**, or run `chmod +x EDX-Quill-*.AppImage`.
2. Double-click it.

If nothing happens, see [Troubleshooting](Troubleshooting#the-appimage-doesnt-start). To have it in your app menu, use a tool like [Gear Lever](https://flathub.org/apps/it.mijorus.gearlever) or AppImageLauncher.

### Debian, Ubuntu and Mint (.deb)

```bash
sudo apt install ./edx-quill_*_amd64.deb
```

EDX Quill then appears in the **Office** section of your app menu, and **Open with** offers it for Word, text and JSON files. It never makes itself the default app for anything.

### The .jar

```bash
java -jar edx-quill-*.jar
```

You need Java 21 or newer (`winget install EclipseAdoptium.Temurin.21.JDK` on Windows, `sudo pacman -S jdk21-openjdk` on Arch).

## 3. Open a document

- **File → Open** (`Ctrl+O`), or drag files onto the window.
- **File → Open recent** lists your last twelve documents.
- From a terminal: `edx-quill report.docx`.

EDX Quill opens `.docx`, `.doc`, `.rtf`, `.txt` and `.json` files, and the document inside an `.rbicrate`. Opening an old `.doc` file never changes it: **Save** makes a new `.docx` next to it.

## 4. Save

- **File → Save** (`Ctrl+S`) saves in the file's own format.
- **File → Save as** (`Ctrl+Shift+S`) picks a new name. The ending you type decides the format: `.docx`, `.txt` or `.json`. No ending means `.docx`.
- **File → Export** saves a copy in another format, including an **RBI crate**, without changing which file you're editing.

The title bar shows a dot (•) while there are unsaved changes, and the bottom-right corner says **Edited** or **Saved**.

If EDX Quill or your computer stops unexpectedly, the next start offers to recover what you hadn't saved. It keeps a copy every 30 seconds.

## 5. Stay up to date

Once a day EDX Quill checks for a new version and says so in the status bar. **Help → Check for updates** checks now and opens the download page. Install the new version over the old one; settings and recent files stay. ([What the check sends](Privacy-and-Updates).)
