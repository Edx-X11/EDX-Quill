# Privacy and updates

## What EDX Quill sends

Nothing, unless you ask it to. There's no account to make, no analytics and no crash reporting.

**Backups** go only where you tick a place in **File → Backup and cloud**. Copies in a synced folder are uploaded by that service's own app. If you connect Google Drive, OneDrive or Dropbox directly, EDX Quill talks to that service alone, can only reach what it put there itself, and keeps the sign-in in a file on your computer that only your account can read. It never sees your password.

Opening a Google Docs link downloads that document from Google. **File → Save to Google Docs** sends the document to your own Google account, only when you choose it.

The other network traffic is for updates:

- **The check**: once a day at most, when you open a window, EDX Quill asks GitHub for the newest EDX Quill release (`api.github.com/repos/Edx-X11/EDX-Quill/releases/latest`). GitHub sees what any web request shows (your IP address, and that it's EDX Quill asking), the same as visiting the releases page.
- **The download**, if you've chosen to have updates installed: the one file for your kind of install, and the release's `SHA256SUMS`, both from GitHub.

## Choosing what happens

**Help → Updates** has four choices:

| Choice | What happens when there's a new version |
|---|---|
| **Install updates automatically** | It downloads in the background and installs when you next close EDX Quill. The status bar says so. |
| **Ask before installing updates** *(the start)* | It downloads in the background, then asks: **Restart and update now**, **Update when I close**, or **Not now**. |
| **Only tell me about updates** | The status bar says a new version is out. **Help → Check for updates** offers to download and install it. |
| **Don't check for updates** | EDX Quill never contacts GitHub. |

**Help → Check for updates** checks straight away, whichever you've chosen.

"Not now" skips that version: EDX Quill won't ask again until a newer one comes out (you can still install it from **Help → Check for updates**).

The environment variable `EDX_QUILL_NO_UPDATE_CHECK=1` also switches checking off, which suits shared or managed computers. Development builds (version `dev` or `0.0.x`) never check.

## How an update is installed

1. The download goes into the `updates` folder next to your settings (see [Settings and files](Settings-and-Files)).
2. It's checked against the SHA-256 checksum published with the release. If it doesn't match, it's thrown away and nothing is installed. EDX Quill only downloads from `github.com` and GitHub's download servers.
3. When EDX Quill closes (after asking about unsaved work, as always), a small script waits for it to finish, puts the new version in place of the old one, and, if you chose **Restart and update now**, starts EDX Quill again. The old version is only removed once the new one is in place; if anything goes wrong, the old one is put back.
4. Next time EDX Quill starts, the status bar says **Updated to EDX Quill …**, or why the update didn't install.

What "in place" means depends on how you installed EDX Quill:

| Install | Update |
|---|---|
| Windows installer (`.msi`) | Runs the new installer silently, into the same folder. No administrator needed. |
| Windows portable (`.zip`) | Replaces the folder. |
| Mac (`.dmg`) | Replaces EDX Quill in Applications (or wherever you put it) with the one for your kind of Mac. |
| Linux AppImage | Replaces the AppImage file. |
| Linux `.tar.gz` | Replaces the folder. |
| Debian package (`.deb`) | Needs your password, so EDX Quill tells you instead and shows the `sudo apt install` command. |
| `.jar` | Replaces the `.jar`. |

If EDX Quill can't write to where it's installed (for example, an IT department put it somewhere read-only), it tells you about new versions instead of installing them.

## What stays on your computer

- Your documents, wherever you save them.
- Settings and recent files.
- Recovery copies of unsaved work, deleted as soon as you save or close on purpose.
- The latest update download, until it's installed, and `update.log` about the last install.

[Settings and files](Settings-and-Files) says where each of these lives.
