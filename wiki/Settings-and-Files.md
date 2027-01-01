# Settings and files

EDX Quill keeps a small folder of its own:

| System | Folder |
|---|---|
| Windows | `%APPDATA%\EDX Quill` (usually `C:\Users\you\AppData\Roaming\EDX Quill`) |
| Linux | `~/.config/edx-quill` (or `$XDG_CONFIG_HOME/edx-quill`) |
| macOS | `~/Library/Application Support/EDX Quill` |

## settings.json

| Setting | What it is |
|---|---|
| `recent` | The last twelve files you opened or saved |
| `paper` | `NIGHT` or `WHITE` |
| `zoom` | `0.5` to `3.0` |
| `outline`, `toolbar` | Whether those are showing |
| `tabs` | Whether documents open in tabs, or in a window each |
| `width`, `height`, `maximized` | The window's size |
| `updateMode` | `AUTO`, `ASK`, `NOTIFY` or `OFF`: the choice under **Help → Updates** |
| `lastUpdateCheck` | When the daily check last ran |
| `skippedVersion` | A version you said **Not now** to |

To start fresh, close EDX Quill and delete `settings.json`. A damaged file is ignored, never a reason not to start.

## history/

Earlier versions of your documents, for **File → Version history**: the newest 60 of each, as EDX Quill JSON. Delete the folder to clear them.

## personal-dictionary.txt and dictionaries/

Words you've added to the spelling dictionary, one on each line, and a place for your own Hunspell dictionaries (a `.dic` and `.aff` pair).

## cloud-accounts.json

Only if you connected a cloud service directly: what lets EDX Quill stay signed in. Only your account can read it. **Disconnect** in **File → Backup and cloud** empties it.

## recovery/

While a document has unsaved changes, EDX Quill writes a copy here every 30 seconds. Saving, or closing on purpose (including **Don't save**), deletes it. If EDX Quill or your computer stops unexpectedly, the next start finds the copy and asks whether to recover it. Recovered documents open as unsaved, with their original name, so **Save** puts them back where they came from.

## open.lock and open.sock

Here while EDX Quill is running, so that a file you open goes to the one that's already open. Nothing in them goes over the network.

## updates/

The downloaded update, while it waits to be installed, and:

- `update.log`: what the last install did. Its last line is `done`, or `failed:` and why. EDX Quill reads it at the next start, tells you, and renames it `update.last.log`.
- `update.sh` or `update.ps1`: the script that installs the update after EDX Quill closes.
- `update.msi.txt` (Windows installer only): the installer's own log.

Everything here can be deleted safely.

## Your documents

EDX Quill never changes a file you didn't save. Saving writes a complete new copy next to the old file, then swaps it in, so a power cut mid-save can't leave half a file. It never writes `.doc` files: those are only read.
