# Troubleshooting

## Windows says "Windows protected your PC"

EDX Quill isn't signed with a paid code-signing certificate yet, so SmartScreen warns about new downloads. Click **More info**, then **Run anyway**. You can check the download against `SHA256SUMS` from the release first:

```powershell
Get-FileHash .\EDX-Quill-*.msi -Algorithm SHA256
```

## A Mac says EDX Quill "Not Opened", can't be checked, or is "damaged"

These are all macOS's first-start check for apps from outside the App Store; EDX Quill isn't damaged. On macOS 15 and later, go to **System Settings → Privacy & Security** and click **Open Anyway** by the EDX Quill line. On macOS 11 to 14, Control-click the app and choose **Open**. Or, in Terminal:

```bash
xattr -dr com.apple.quarantine "/Applications/EDX Quill.app"
```

[Installing on a Mac](Installing-on-a-Mac#3-open-it-the-first-time) has the details.

## A Mac says it "isn't supported on this type of Mac"

That's the Apple silicon download on an Intel Mac. Get `EDX-Quill-…-mac-intel.dmg` instead (**Apple menu → About This Mac** says which Mac you have).

## The AppImage doesn't start

- Make sure it's executable: `chmod +x EDX-Quill-*.AppImage`.
- AppImages need FUSE 2. On Ubuntu 22.04 and later: `sudo apt install libfuse2t64` (or `libfuse2` on older versions). On Arch: `sudo pacman -S fuse2`. Or run it without FUSE: `./EDX-Quill-*.AppImage --appimage-extract-and-run`.
- Run it from a terminal to see any error message.

## Text looks blurry or tiny on a high-resolution screen

Macs with Retina screens are sharp by default.


EDX Quill follows your system's scale setting. If it doesn't on Linux, start it with a scale: `GDK_SCALE=2 ./EDX-Quill-*.AppImage`. On Windows, right-click the shortcut → **Properties → Compatibility → Change high DPI settings** and tick **Override high DPI scaling behavior**, set to **System**, only if the default looks wrong.

## A Word document looks different

EDX Quill shows Word documents with its own fonts and spacing, so line and page breaks fall in slightly different places, the same as moving between Word and LibreOffice. Some things aren't kept at all: see [File formats](File-Formats#what-survives). Saving never touches the original `.doc` file, and **Save as** a new name keeps your original `.docx` safe while you check.

## "This document is password-protected"

EDX Quill can't open encrypted Word files. Open it in Word, remove the password (**File → Info → Protect Document → Encrypt with Password**, then clear it), save, and open it again.

## Where are my settings and recovered drafts?

See [Settings and files](Settings-and-Files). To reset EDX Quill, close it and delete `settings.json` there.

## An update didn't install

The status bar says why at the next start. The details are in `update.last.log` in the `updates` folder (see [Settings and files](Settings-and-Files#updates)). Common causes:

- **Another copy of EDX Quill was still open**, so its files were in use. Close every EDX Quill window and choose **Help → Check for updates** again.
- **EDX Quill can't write to where it's installed**, like a folder only an administrator can change. Install the new version by hand, or move EDX Quill somewhere you own.
- **The download didn't match its checksum**: it was cut short or changed on the way, so it was thrown away. Checking again downloads it afresh.

Your old version stays in place whenever an update fails.

## Check for updates says GitHub couldn't be reached

The check needs internet access to `api.github.com`. Behind a strict firewall or offline it can't run; nothing else is affected. You can switch it off under **Help**.

## The toolbar is missing

**View → Show toolbar**. The same menu brings back the outline.

## Something else

Open an [issue](https://github.com/Edx-X11/EDX-Quill/issues) with what you did, what happened, your system, and the file if you can share it.
