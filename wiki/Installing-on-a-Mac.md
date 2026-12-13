# Installing on a Mac

EDX Quill runs on **macOS 11 Big Sur or newer**. There are two downloads, one for each kind of Mac, and Java is built into both.

## 1. Which Mac do you have?

Open the **Apple menu → About This Mac**.

| It says | You have | Download |
|---|---|---|
| **Chip**: Apple M1, M2, M3, M4… | Apple silicon (most Macs from late 2020 on) | `EDX-Quill-…-mac-apple-silicon.dmg` |
| **Processor**: … Intel Core … | an Intel Mac | `EDX-Quill-…-mac-intel.dmg` |

The Intel version also runs on Apple silicon through Rosetta, but more slowly. The Apple silicon version doesn't run on Intel Macs at all: macOS says the app "isn't supported on this Mac".

Both are on the [latest release](https://github.com/Edx-X11/EDX-Quill/releases/latest) and the [website](https://quill.etworks.xyz/#download).

## 2. Install

### With Homebrew

```bash
brew install --cask edx-x11/tap/edx-quill
```

Homebrew picks the right download for your Mac, and macOS doesn't ask before the first start. Skip to [Using EDX Quill on a Mac](#using-edx-quill-on-a-mac).

### From the .dmg


1. Double-click the `.dmg` you downloaded. A window opens with **EDX Quill** and your **Applications** folder.
2. Drag **EDX Quill** onto **Applications**.
3. Eject the disk image (the ⏏ next to it in Finder's sidebar) and delete the `.dmg` if you like.

## 3. Open it the first time

EDX Quill is free and isn't sold through the App Store, so it isn't signed with a paid Apple Developer certificate. macOS checks every app from the internet, and asks you once before opening one like this. After that it opens normally.

### macOS 15 Sequoia and newer

1. Double-click **EDX Quill** in Applications. macOS says *"EDX Quill" Not Opened* (or that Apple could not verify it). Click **Done**.
2. Open **System Settings → Privacy & Security** and scroll down to **Security**. There's a line about EDX Quill: click **Open Anyway**.
3. Enter your password or use Touch ID, then click **Open Anyway** once more.

### macOS 11 to 14

**Control-click** (or right-click) **EDX Quill** in Applications, choose **Open**, then click **Open** in the message.

### From Terminal (any version)

This removes the "downloaded from the internet" mark, so macOS stops asking:

```bash
xattr -dr com.apple.quarantine "/Applications/EDX Quill.app"
```

### Checking the download first

Each release has a `SHA256SUMS` file. In Terminal, in your Downloads folder:

```bash
shasum -a 256 EDX-Quill-*-mac-*.dmg
```

The long number should match the line for that file in `SHA256SUMS`.

## Using EDX Quill on a Mac

- **Shortcuts use Cmd where Windows and Linux use Ctrl**: Cmd+S saves, Cmd+B is bold, Cmd+Shift+P opens the command palette, and **Cmd+click** opens a link. Everything on the [shortcuts page](Keyboard-Shortcuts) works the same way with Cmd in place of Ctrl.
- **Quit** (Cmd+Q, or **EDX Quill → Quit** in the menu bar) asks about unsaved documents first, just like closing each window does.
- The menus (**File**, **Edit**, **Format**…) are inside each EDX Quill window, in the Rose theme, rather than in the bar at the top of the screen.
- **Open With**: right-click a `.docx`, `.doc`, `.rtf`, `.txt` or `.json` file in Finder and choose **Open With → EDX Quill**. EDX Quill never makes itself the default app for those, so Word and Pages stay as they were. To make it the default for a type, choose **Get Info** on a file, pick EDX Quill under **Open with**, and click **Change All**.
- **`.rbicrate` files** can be opened in EDX Quill (right-click → **Open With**). If the [RBI Crate app](https://rbicrate.etworks.xyz/) is installed, double-clicking a crate opens it there.
- Settings and recovery copies live in `~/Library/Application Support/EDX Quill` (see [Settings and files](Settings-and-Files)).

## Updating

EDX Quill updates itself: when a new version is out it downloads the one for your kind of Mac, asks (or not, as you choose under **Help → Updates**), and replaces itself when you close it. Settings and recent files stay, and macOS doesn't ask again about the new version. [Privacy and updates](Privacy-and-Updates) has the details.

To update by hand, download the new `.dmg` and drag EDX Quill onto Applications again, choosing **Replace**. macOS may ask once more the first time you open a version updated this way.

## Uninstalling

Drag **EDX Quill** from Applications to the Bin. To remove its settings too, in Finder choose **Go → Go to Folder…**, type `~/Library/Application Support/EDX Quill` and delete that folder.

## Something wrong?

- *"EDX Quill is damaged and can't be opened"*: this is macOS's quarantine check, not real damage. Use the Terminal command above, then open it again.
- *"You can't open the application because it isn't supported on this type of Mac"*: you have the Apple silicon version on an Intel Mac. Download the Intel one.
- Nothing happens when you double-click it: run `"/Applications/EDX Quill.app/Contents/MacOS/EDX Quill"` in Terminal to see any message, and [report it](https://github.com/Edx-X11/EDX-Quill/issues/new/choose).
