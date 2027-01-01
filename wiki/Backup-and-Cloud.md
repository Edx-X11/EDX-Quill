# Backup and cloud

**File → Backup and cloud** decides where copies of your documents go. Each time you save, EDX Quill puts a dated copy in every place that's ticked. Nothing is uploaded until you tick something.

## Synced folders: the easy way

If the Google Drive, OneDrive, Dropbox or iCloud Drive app is on your computer, EDX Quill finds its folder and lists it. Tick it and you're done: there's nothing to sign in to, because the service's own app does the uploading.

| Service | Windows | Mac | Linux |
|---|---|---|---|
| OneDrive | built in | OneDrive app | a sync tool that makes a `OneDrive` folder |
| Google Drive | Google Drive for desktop | Google Drive for desktop | a sync tool that makes a `Google Drive` folder |
| Dropbox | Dropbox app | Dropbox app | Dropbox app |
| iCloud Drive | iCloud for Windows | built in | not available |

**Another folder** takes any folder you like, such as a USB drive or a network drive.

Copies go in a folder called `EDX Quill Backups`, with a folder for each document:

```
EDX Quill Backups/
  report/
    report 2026-12-29 20.46.10.docx
    report 2026-12-29 21.15.02.docx
```

EDX Quill keeps the newest 30 of each document (you can change that) and makes no copy when nothing changed. They're ordinary files, so you can open them without EDX Quill.

**File → Google Drive, OneDrive and more** opens from, and saves to, those same folders directly.

## Your own drive: EDX Drive, a NAS or Nextcloud

Backups can go straight to a drive of your own, with no cloud company involved. In **File → Backup and cloud**, choose **Connect** beside *EDX Drive, NAS or Nextcloud* and give its WebDAV address, your name and password.

| Drive | Address |
|---|---|
| [EDX Drive](https://edx-x11.github.io/edx-cloud/) | **Settings → On your other devices** there, such as `https://192.168.1.20:8443/dav/` |
| Nextcloud | `https://cloud.example.com/remote.php/dav/files/NAME/` |
| A NAS | its WebDAV address, from its own settings |

- With two-step sign-in, make an **app password** on the drive for EDX Quill.
- A drive at home usually makes its own certificate. EDX Quill shows its fingerprint once so you can compare it, remembers it, and refuses if it changes.
- The address has to be `https://`, so your password and documents are encrypted on the way.
- The password is kept in `webdav.json` in EDX Quill's settings folder, readable only by you. **Disconnect** deletes it.

## Version history

**File → Version history** lists every version kept of a document: on this computer (the last 60, whether or not you use a cloud), and in each place you back up to. Open one and it comes up as a copy, so nothing you have now is replaced.

**File → Save by itself while you work** saves twice a minute once a document has a file.

## Connecting directly

Without the service's app, EDX Quill can sign in to Google Drive, OneDrive or Dropbox over the web. Those services want to know which app is asking, so this needs an app key. If your copy of EDX Quill came with one, the button says **Connect**. If it says **Set up**, make your own key once; it's free:

**OneDrive**
1. Go to the [Microsoft Entra app registrations](https://entra.microsoft.com/) page and choose **New registration**.
2. Name it anything. Under account types choose the one that includes **personal Microsoft accounts**.
3. Under redirect address choose **Public client/native** and enter `http://localhost`.
4. Copy the **Application (client) ID** into EDX Quill.

**Google Drive**
1. In the [Google Cloud console](https://console.cloud.google.com/), make a project and switch on the **Google Drive API**.
2. Set up the consent screen, and add yourself as a test user.
3. Under **Credentials**, create an **OAuth client ID** of the type **Desktop app**.
4. Copy the client ID and client secret into EDX Quill. While Google lists the app as "testing", it asks you to connect again every seven days; **Publish app** on the consent screen page ends that.

The same connection is used by **File → Save to Google Docs**.

**Dropbox**
1. In the [Dropbox app console](https://www.dropbox.com/developers/apps), create an app with **Scoped access** and **App folder**.
2. Under permissions, tick `files.content.write` and `files.content.read`.
3. Add the redirect address `http://localhost:53683/`.
4. Copy the **App key** into EDX Quill.

Then press **Connect** and sign in on the page that opens. EDX Quill can only reach what it puts there itself: not the rest of your files. **Disconnect** forgets the sign-in.

iCloud Drive has no way in for other makers' apps on Windows and Linux, so it works through its synced folder.

*For whoever builds EDX Quill: keys put in `src/main/resources/cloud.properties` come with every copy, and people then only see **Connect**.*
