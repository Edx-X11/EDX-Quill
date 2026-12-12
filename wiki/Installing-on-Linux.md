# Installing on Linux

EDX Quill runs on **64-bit (x86_64) Linux**. Java is built into every Linux download. Pick one:

| File | Best for |
|---|---|
| `EDX-Quill-…-x86_64.AppImage` | Any distribution. One file, nothing to install. |
| `edx-quill_…_amd64.deb` | Debian, Ubuntu, Linux Mint, Pop!_OS, Zorin and other Debian-based systems. Adds a menu entry and **Open with**. |
| `EDX-Quill-…-linux-x86_64.tar.gz` | Arch, Fedora, openSUSE and anything else, if you'd rather not use an AppImage. |
| `EDX-Quill-…-x86_64.flatpak` | Any distribution with Flatpak (Fedora, Mint, Pop!_OS, Steam Deck and more). Runs in Flatpak's sandbox. |
| `edx-quill_…_amd64.snap` | Ubuntu and any distribution with snapd. Runs in the snap sandbox. |
| `edx-quill-….jar` | Systems where you already have Java 21, including ARM boards like the Raspberry Pi. |

All are on the [latest release](https://github.com/Edx-X11/EDX-Quill/releases/latest).

## Flatpak

Every release has a `.flatpak` file, built the same way Flathub will build it and tested before the release goes out:

```bash
flatpak install --user EDX-Quill-…-x86_64.flatpak
flatpak run io.github.Edx_X11.EDX_Quill
```

Flatpak fetches the runtime it needs from Flathub by itself, so Flathub has to be set up (it is on most distributions; otherwise see [flathub.org/setup](https://flathub.org/setup)). A Flatpak installed from the file doesn't update by itself: install the next release's file the same way.

### From Flathub

*Coming soon: the Flathub listing is waiting for review.*

```bash
flatpak install flathub io.github.Edx_X11.EDX_Quill
flatpak run io.github.Edx_X11.EDX_Quill
```

Once listed, it'll be in GNOME Software, KDE Discover and any other app store with Flathub turned on. Flatpak keeps it up to date (`flatpak update`), so EDX Quill doesn't update itself there. It can open documents anywhere in your home folder, and it uses the network only to open Google Docs links and check for updates.

## Snap

Every release has a `.snap` file, tested before the release goes out:

```bash
sudo snap install --dangerous edx-quill_…_amd64.snap
```

`--dangerous` is needed for any snap that doesn't come from the Snap Store; it doesn't change what the snap can reach. A snap installed from the file doesn't update by itself, so EDX Quill tells you when there's a new version.

### From the Snap Store

*Coming soon: the snap goes on the Snap Store once the name is registered.*

```bash
sudo snap install edx-quill
```

The Snap Store keeps it up to date (`sudo snap refresh`). It can open documents in your home folder and on USB drives (`removable-media`); for a USB drive, run `sudo snap connect edx-quill:removable-media` once.

## Arch, Manjaro and EndeavourOS (AUR)

*Coming soon: the AUR has paused new accounts, so `edx-quill-bin` isn't listed yet. Until it is, use the AppImage or the `.tar.gz` below.*

```bash
yay -S edx-quill-bin      # or: paru -S edx-quill-bin
```

Once listed, this installs EDX Quill in `/opt/edx-quill`, with the `edx-quill` command, a menu entry and the icon. Your AUR helper keeps it up to date (`yay -Syu`), so EDX Quill doesn't update itself here; it tells you when there's a new version.

## AppImage

1. Make it executable: right-click → **Properties → Permissions → Allow executing file as program**, or

   ```bash
   chmod +x EDX-Quill-*-x86_64.AppImage
   ```

2. Double-click it, or run `./EDX-Quill-*-x86_64.AppImage`.

AppImages need **FUSE 2**, which some systems no longer include:

| Distribution | Command |
|---|---|
| Ubuntu 24.04 and later | `sudo apt install libfuse2t64` |
| Ubuntu 22.04, Debian, Mint | `sudo apt install libfuse2` |
| Arch, Manjaro, EndeavourOS | `sudo pacman -S fuse2` |
| Fedora | `sudo dnf install fuse-libs` |
| openSUSE | `sudo zypper install libfuse2` |

Or run it without FUSE: `./EDX-Quill-*.AppImage --appimage-extract-and-run`.

**Adding it to your app menu**: [Gear Lever](https://flathub.org/apps/it.mijorus.gearlever) (any desktop) or AppImageLauncher move the AppImage somewhere tidy and add a menu entry with the EDX Quill icon. **Updating** happens by itself: EDX Quill downloads the new AppImage and replaces its own file when you close it (see [Privacy and updates](Privacy-and-Updates)). If you'd rather manage it, choose **Help → Updates → Only tell me about updates** and let Gear Lever do it.

## Debian and Ubuntu (.deb)

```bash
sudo apt install ./edx-quill_*_amd64.deb
```

- EDX Quill appears under **Office** in your app menu, and on the command line as `/opt/edx-quill/bin/edx-quill`.
- **Open with** offers it for Word, RTF, text and JSON files. It never makes itself the default app.
- **Updating**: EDX Quill tells you when there's a new version, but can't install a `.deb` without your password. Download the new `.deb` and install it the same way; it replaces the old one.
- **Uninstalling**: `sudo apt remove edx-quill`.

## The .tar.gz (Arch and others)

```bash
tar -xzf EDX-Quill-*-linux-x86_64.tar.gz -C ~/.local/share
~/.local/share/edx-quill/bin/edx-quill
```

To add a menu entry, save this as `~/.local/share/applications/edx-quill.desktop` (change `you` to your user name):

```ini
[Desktop Entry]
Type=Application
Name=EDX Quill
Comment=Write and open Word documents
Exec=/home/you/.local/share/edx-quill/bin/edx-quill %F
Icon=/home/you/.local/share/edx-quill/lib/edx-quill.png
Categories=Office;WordProcessor;
MimeType=application/vnd.openxmlformats-officedocument.wordprocessingml.document;application/msword;application/rtf;text/plain;application/json;
Terminal=false
```

EDX Quill updates this folder by itself when you close it (if you can write to the folder it's in). To update by hand, delete the `edx-quill` folder and unpack the new version in its place. Your settings are elsewhere (`~/.config/edx-quill`) and stay either way.

## The .jar

```bash
java -jar edx-quill-*.jar
```

Needs Java 21 or newer: `sudo apt install openjdk-21-jre`, `sudo pacman -S jre21-openjdk` or `sudo dnf install java-21-openjdk`.

## Desktops and screens

- EDX Quill works on GNOME, KDE Plasma, Xfce, Cinnamon and others, under X11 or Wayland (through XWayland).
- **High-resolution screens**: EDX Quill follows whole-number scaling (`GDK_SCALE=2`). For fractional scaling, start it with a scale: `JAVA_TOOL_OPTIONS=-Dsun.java2d.uiScale=1.5 ./EDX-Quill-*.AppImage`.
- If text looks rough, check your desktop's font anti-aliasing is on; EDX Quill uses the same setting.

More in [Troubleshooting](Troubleshooting).
