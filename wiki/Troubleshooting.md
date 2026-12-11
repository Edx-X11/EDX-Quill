# Troubleshooting

## Windows says "Windows protected your PC"

EDX Quill isn't signed with a paid code-signing certificate yet, so SmartScreen warns about new downloads. Click **More info**, then **Run anyway**. You can check the download against `SHA256SUMS` from the release first:

```powershell
Get-FileHash .\EDX-Quill-*.msi -Algorithm SHA256
```

## The AppImage doesn't start

- Make sure it's executable: `chmod +x EDX-Quill-*.AppImage`.
- AppImages need FUSE 2. On Ubuntu 22.04 and later: `sudo apt install libfuse2t64` (or `libfuse2` on older versions). On Arch: `sudo pacman -S fuse2`. Or run it without FUSE: `./EDX-Quill-*.AppImage --appimage-extract-and-run`.
- Run it from a terminal to see any error message.

## Text looks blurry or tiny on a high-resolution screen

EDX Quill follows your system's scale setting. If it doesn't on Linux, start it with a scale: `GDK_SCALE=2 ./EDX-Quill-*.AppImage`. On Windows, right-click the shortcut → **Properties → Compatibility → Change high DPI settings** and tick **Override high DPI scaling behavior**, set to **System**, only if the default looks wrong.

## A Word document looks different

EDX Quill shows Word documents with its own fonts and spacing, so line and page breaks fall in slightly different places, the same as moving between Word and LibreOffice. Some things aren't kept at all: see [File formats](File-Formats#what-survives). Saving never touches the original `.doc` file, and **Save as** a new name keeps your original `.docx` safe while you check.

## "This document is password-protected"

EDX Quill can't open encrypted Word files. Open it in Word, remove the password (**File → Info → Protect Document → Encrypt with Password**, then clear it), save, and open it again.

## Where are my settings and recovered drafts?

See [Settings and files](Settings-and-Files). To reset EDX Quill, close it and delete `settings.json` there.

## Check for updates says GitHub couldn't be reached

The check needs internet access to `api.github.com`. Behind a strict firewall or offline it can't run; nothing else is affected. You can switch it off under **Help**.

## The toolbar is missing

**View → Show toolbar**. The same menu brings back the outline.

## Something else

Open an [issue](https://github.com/Edx-X11/EDX-Quill/issues) with what you did, what happened, your system, and the file if you can share it.
