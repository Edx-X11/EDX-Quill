# Building and contributing

## Build

You need JDK 21 and Maven 3.8 or newer.

```bash
git clone https://github.com/Edx-X11/EDX-Quill.git
cd EDX-Quill
mvn verify                       # compile and run the tests
java -jar target/edx-quill.jar   # start EDX Quill
```

EDX Quill has no runtime dependencies: it uses only the JDK (Swing for the window, StAX for Word's XML, java.util.zip for packages). JUnit is used for the tests.

## How the code is laid out

| Package | What's in it |
|---|---|
| `io.github.edxx11.quill.model` | The document: `Doc`, `Block` (paragraph, table, page break), `Run`, `Style`, `Mark`, `Align`. Immutable records. |
| `io.github.edxx11.quill.io` | File formats: `DocxReader` and `DocxWriter`, `DocReader` (Word 97–2003 through `Cfb`, plus `RtfReader` and `HtmlText`), `TextIO`, `QuillJson`, `CrateExport`, and `Formats`, which picks the right one. |
| `io.github.edxx11.quill.ui` | The editor: `EditorWindow`, `EditorPane` (typing, shortcuts, undo, clipboard), `QuillDocument` (Swing's text model and the conversion to and from `Doc`), `QuillEditorKit` (list markers, quote bars, code panels), `Blocks` (tables and page breaks), `PageView`, `FindBar`, `OutlinePanel`, `CommandPalette`, `Theme` (E_DX Rose), `Recovery`, `Settings`. |

## Tests

`mvn verify` runs:

- round trips through every format, including a document with every feature;
- real files written by python-docx and LibreOffice (`.docx`, Word 97 `.doc`, RTF saved as `.doc`), which must read the same;
- 600 deliberately damaged files, which must fail with a clear message, never a crash or a hang;
- the editor itself: typing, Markdown shortcuts, lists, marks, links, tables, undo and paste.

## Releases

Every push to `main` that changes the app runs the **Release** workflow:

1. builds and tests the jar, with version `1.0.<build number>` (the `1.0` comes from `<revision>` in `pom.xml`);
2. makes the icons, then uses `jpackage` to build a Java-included app for Windows (`.msi` and portable `.zip`), macOS (a `.dmg` built on an Apple silicon Mac and one on an Intel Mac, each ad-hoc signed, with `packaging/mac/info_plist.py` adding the file types) and Linux (`.deb`, `.tar.gz` and, with `appimagetool`, the AppImage);
3. publishes them as a GitHub release with a `SHA256SUMS` file.

Pull requests and other branches build all the installers too (the **CI** workflow), and keep them as downloadable artifacts for two weeks, so you can try a change before it's released.

The wiki is the `wiki/` folder; the **Publish wiki** workflow copies it here when it changes on `main`.

## The website

The website is `site/`: `index.template.html`, `static/quill.css`, `static/quill.js`, fonts (Gelasio, Source Sans 3 and Anonymous Pro, all under the SIL Open Font License) and images. `site/build.py` fills in the newest release's downloads:

```bash
gh api repos/Edx-X11/EDX-Quill/releases/latest > release.json
python3 site/build.py --out _site --release release.json
python3 -m http.server -d _site 8000
```

The **Website** workflow publishes it to GitHub Pages when `site/` changes and after every release, so the download buttons always point at the newest version.

## Contributing

Issues and pull requests are welcome. Please keep EDX Quill dependency-free, add a test for anything you fix, and match the existing style: plain words in the interface, and messages that say what happened and what to do.

## Store listings

After each release, the **Stores** workflow updates EDX Quill in the app stores below. For each one, `packaging/stores/make.py` writes the listing from the release's files and checksums, and the workflow installs it on a real system and starts EDX Quill before publishing anything. Pull requests that change the listings are checked the same way, without publishing.

| Store | Listing | Install command | Secret it needs |
|---|---|---|---|
| winget (Windows) | `Edx-X11.EDXQuill` in [microsoft/winget-pkgs](https://github.com/microsoft/winget-pkgs) | `winget install Edx-X11.EDXQuill` | `WINGET_TOKEN` |
| Homebrew (Mac) | `Casks/edx-quill.rb` in [Edx-X11/homebrew-tap](https://github.com/Edx-X11/homebrew-tap) | `brew install --cask edx-x11/tap/edx-quill` | `HOMEBREW_TAP_TOKEN` |
| AUR (Arch Linux) | `edx-quill-bin` (not listed yet: AUR sign-ups are paused) | `yay -S edx-quill-bin` | `AUR_SSH_PRIVATE_KEY` |
| Snap Store (Linux) | `edx-quill`, uploaded by the Release workflow | `sudo snap install edx-quill` | `SNAPCRAFT_STORE_CREDENTIALS` |
| Flathub (Linux) | `io.github.Edx_X11.EDX_Quill` in Flathub's own repository | `flatpak install flathub io.github.Edx_X11.EDX_Quill` | none: Flathub builds it |

A store without its secret is skipped; the listing files are still kept with the workflow run. Secrets go in the repository's **Settings → Secrets and variables → Actions → New repository secret**. Setting each one up, once:

### winget

1. Create a **classic** personal access token at **GitHub → Settings → Developer settings → Personal access tokens → Tokens (classic)**, with only the `public_repo` scope, and save it as `WINGET_TOKEN`.
2. That's all: `wingetcreate` forks microsoft/winget-pkgs to your account and opens a pull request there for each release. Microsoft's checks and a moderator review the first one (this can take a few days); later versions usually go through by themselves.

### Homebrew

1. Create a public repository named exactly **`homebrew-tap`** under Edx-X11, with a README so it isn't empty.
2. Create a **fine-grained** token with access to only that repository and **Contents: Read and write**, and save it as `HOMEBREW_TAP_TOKEN`.

The cask installs the right `.dmg` for each Mac, removes the "downloaded from the internet" mark (EDX Quill has no paid Apple certificate), and is marked as updating itself, so EDX Quill's own updates and `brew upgrade` don't get in each other's way.

### AUR

1. Make an account at [aur.archlinux.org](https://aur.archlinux.org/register).
2. Make a key just for this: `ssh-keygen -t ed25519 -f aur-edx-quill -C "EDX Quill releases"`.
3. Paste the contents of `aur-edx-quill.pub` into **My Account → SSH Public Key** on the AUR, and the contents of `aur-edx-quill` (the private half) into the `AUR_SSH_PRIVATE_KEY` secret.

The first publish creates the `edx-quill-bin` package. It installs the Linux `.tar.gz` into `/opt/edx-quill`, with a menu entry, icon and the `edx-quill` command; pacman updates it, so EDX Quill doesn't update itself there and points to `yay -Syu` instead.

### Snap Store

1. Make an [Ubuntu One account](https://login.ubuntu.com/) and sign in at [snapcraft.io](https://snapcraft.io/).
2. Register the name: **snapcraft.io → My snaps → Register a snap name**, `edx-quill`.
3. On any Linux machine (a live USB or a virtual machine is fine), install snapcraft (`sudo snap install snapcraft --classic`) and run
   `snapcraft export-login --snaps=edx-quill --acls package_access,package_push,package_update,package_release login.txt`. Paste the contents of `login.txt` into the `SNAPCRAFT_STORE_CREDENTIALS` secret, then delete the file. On Windows, Ubuntu in WSL works for this (`wsl --install -d Ubuntu`).

CI builds the snap (`packaging/snap/snapcraft.yaml`) from the Linux `.tar.gz` for every change, installs it and opens a document with it. With the secret, each release is uploaded to the stable channel.

### Flathub

Flathub builds EDX Quill itself from a manifest kept in its own repository, `flathub/io.github.Edx_X11.EDX_Quill`. CI builds the same manifest (`packaging/flatpak/`) from the working copy for every change and runs Flathub's checks, and the Stores workflow makes Flathub's copy for each release (the `flathub/` folder in its `stores` files), pinned to the release tag.

To get it listed, once:

1. Fork [flathub/flathub](https://github.com/flathub/flathub) and make a branch from its **`new-pr`** branch.
2. Add `io.github.Edx_X11.EDX_Quill.yml` from the newest release's `stores` files, and open a pull request against **`new-pr`** titled `Add io.github.Edx_X11.EDX_Quill`.
3. In the pull request, ask for the `appid-url-not-reachable` exception: an app ID can't contain the dash in `EDX-Quill`, so it uses `EDX_Quill`, as Flathub's docs say to.

Reviewers usually reply within a few weeks. Once it's merged, Flathub gives you a repository for the app; new versions are pull requests there that update the tag and commit, and Flathub's bot can open them by itself.

To publish straight away rather than waiting for the next release, open **Actions → Stores → Run workflow**.

