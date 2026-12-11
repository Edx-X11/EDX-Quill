# Settings and files

EDX Quill keeps a small folder of its own:

| System | Folder |
|---|---|
| Windows | `%APPDATA%\EDX Quill` (usually `C:\Users\you\AppData\Roaming\EDX Quill`) |
| Linux | `~/.config/edx-quill` (or `$XDG_CONFIG_HOME/edx-quill`) |
| macOS (with the .jar) | `~/Library/Application Support/EDX Quill` |

## settings.json

| Setting | What it is |
|---|---|
| `recent` | The last twelve files you opened or saved |
| `paper` | `NIGHT` or `WHITE` |
| `zoom` | `0.5` to `3.0` |
| `outline`, `toolbar` | Whether those are showing |
| `width`, `height`, `maximized` | The window's size |
| `autoUpdateCheck`, `lastUpdateCheck` | The daily update check, and when it last ran |

To start fresh, close EDX Quill and delete `settings.json`. A damaged file is ignored, never a reason not to start.

## recovery/

While a document has unsaved changes, EDX Quill writes a copy here every 30 seconds. Saving, or closing on purpose (including **Don't save**), deletes it. If EDX Quill or your computer stops unexpectedly, the next start finds the copy and asks whether to recover it. Recovered documents open as unsaved, with their original name, so **Save** puts them back where they came from.

## Your documents

EDX Quill never changes a file you didn't save. Saving writes a complete new copy next to the old file, then swaps it in, so a power cut mid-save can't leave half a file. It never writes `.doc` files: those are only read.
