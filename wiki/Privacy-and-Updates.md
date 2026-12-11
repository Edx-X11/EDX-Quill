# Privacy and updates

## What EDX Quill sends

Nothing about you or your documents. There's no account, no analytics and no crash reporting.

The one network request is the **update check**: once a day at most, when you open a window, EDX Quill asks GitHub for the newest release of EDX Quill (`api.github.com/repos/Edx-X11/EDX-Quill/releases/latest`). GitHub sees what any web request shows (your IP address and that it's EDX Quill asking), the same as visiting the releases page.

If a newer version is out, the status bar says so. Nothing is downloaded or installed: **Help → Check for updates** opens the download page when you want it.

## Switching it off

- **Help → Check for updates automatically**: untick it.
- Or set the environment variable `EDX_QUILL_NO_UPDATE_CHECK=1`.

Development builds (version `dev` or `0.0.x`) never check.

## What stays on your computer

- Your documents, wherever you save them.
- Settings and recent files: see [Settings and files](Settings-and-Files).
- Recovery copies of unsaved work, deleted as soon as you save or close on purpose.
