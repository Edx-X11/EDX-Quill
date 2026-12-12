# Installing on Windows

EDX Quill runs on **64-bit Windows 10 and 11**. Java is built in, so nothing else is installed and other programs aren't affected.

There are two downloads on the [latest release](https://github.com/Edx-X11/EDX-Quill/releases/latest):

| File | What it is |
|---|---|
| `EDX-Quill-…-windows-x64.msi` | The installer. Adds EDX Quill to the Start menu and to **Installed apps**. |
| `EDX-Quill-…-windows-x64-portable.zip` | No installing: unzip and run. Good for a USB stick or a computer where you can't install things. |

## With winget

*Not available yet: the listing is waiting for Microsoft's review. Until then, use the installer below.*

Once it's listed, if you use the Windows Package Manager:

```powershell
winget install Edx-X11.EDXQuill
```

It installs the same `.msi` as below, for your account. EDX Quill keeps itself up to date either way, and `winget upgrade` works too.

## The installer (.msi)

1. Double-click the `.msi`.
2. If Windows shows **"Windows protected your PC"**, click **More info**, then **Run anyway** (see below for why).
3. Choose where to install (the suggested folder is fine), and whether you want a desktop shortcut.
4. Click **Install**. There's no admin password to type: EDX Quill installs for your Windows account only, in `%LOCALAPPDATA%\EDX Quill`.

EDX Quill is then under **Start → EDX → EDX Quill**.

### Why the SmartScreen warning?

Windows trusts programs signed with a paid code-signing certificate, which EDX Quill doesn't have yet. SmartScreen warns about any unsigned download it hasn't seen many times. To check you've got the real file, compare its checksum with the `SHA256SUMS` file from the same release:

```powershell
Get-FileHash .\EDX-Quill-*-windows-x64.msi -Algorithm SHA256
```

### Opening files with EDX Quill

EDX Quill doesn't register itself for any file type, so Word stays the default. To open a file with it:

- Drag the file onto the EDX Quill window, or use **File → Open** (`Ctrl+O`).
- Or right-click the file → **Open with → Choose another app**. The first time, EDX Quill isn't in the list: scroll down to **Choose an app on your PC** and pick `EDX Quill.exe` in `%LOCALAPPDATA%\EDX Quill`, or wherever you installed it (paste the folder into the address bar). After that it's listed. Choose **Always** to make it the default for that kind of file, or **Just once** to keep Word as the default.

### Updating

EDX Quill updates itself: when a new version is out it downloads it, asks (or not, as you choose under **Help → Updates**), and installs it when you close EDX Quill, into the same folder with the same Start menu entry. Your settings and recent files stay. [Privacy and updates](Privacy-and-Updates) has the details.

To update by hand, run the new `.msi`; it replaces the old version the same way. The portable version updates itself too, by replacing its folder.

### Installing silently, for several computers

```powershell
msiexec /i EDX-Quill-1.0.5-windows-x64.msi /qn
```

This installs for the account that runs it.

### Uninstalling

**Settings → Apps → Installed apps → EDX Quill → ⋯ → Uninstall**. Your settings stay in `%APPDATA%\EDX Quill` in case you reinstall; delete that folder to remove them too.

## The portable version (.zip)

1. Right-click the `.zip` → **Extract All…** and choose a folder (a USB stick works).
2. Open the `EDX Quill` folder and double-click **EDX Quill.exe**.

To uninstall, delete the folder. The portable version still keeps its settings and recovery copies in `%APPDATA%\EDX Quill` on each computer you use it on, not on the stick.

If Windows blocks the `.exe`, right-click the downloaded `.zip` **before extracting** → **Properties** → tick **Unblock** → **OK**, then extract again.

## Something wrong?

See [Troubleshooting](Troubleshooting), or [report a problem](https://github.com/Edx-X11/EDX-Quill/issues/new/choose): **Help → About EDX Quill** shows the version and Windows details to include.
