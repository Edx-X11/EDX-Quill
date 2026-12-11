package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.update.Install;
import io.github.edxx11.quill.update.Updater;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Updates for the whole app (every window shares one): checks, downloads in the background, asks or not
 * depending on {@link Updates.Mode}, and hands a ready update to the installer script as EDX Quill closes.
 */
final class UpdateManager {

    private static Updater.Ready ready;
    private static boolean restartAfter;
    private static boolean busy;
    private static String note;

    private UpdateManager() {
    }

    private static Path dir() {
        return Updater.folder(Settings.folder());
    }

    /** The update note for a new window's status bar, if there is one. */
    static String note() {
        return note;
    }

    private static void say(String text) {
        note = text;
        for (EditorWindow w : EditorWindow.OPEN) w.showUpdateNote(text);
    }

    /** At start: tells how the last update went, once. */
    static void reportLastUpdate() {
        Path log = dir().resolve("update.log");
        try {
            if (!Files.isRegularFile(log)) return;
            List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
            Files.move(log, dir().resolve("update.last.log"), StandardCopyOption.REPLACE_EXISTING);
            String last = lines.isEmpty() ? "" : lines.getLast().strip();
            if (last.equals("done")) note = "Updated to EDX Quill " + Main.VERSION + ".";
            else if (last.startsWith("failed:")) note = "The last update didn't install (" + last.substring(7).strip() + "). Help → Check for updates to try again.";
        } catch (IOException | RuntimeException ignored) {
            // nothing to report
        }
    }

    /** The daily check from a new window, or the Help menu's check ({@code asked}). */
    static void check(EditorWindow from, boolean asked) {
        Settings settings = Settings.get();
        io.github.edxx11.quill.update.Install here = io.github.edxx11.quill.update.Install.detect();
        if (asked && here.storeManaged()) {
            JOptionPane.showMessageDialog(from, here.whyNot(), Main.NAME, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (asked && !Updates.allowed()) {
            JOptionPane.showMessageDialog(from, "This is a development build (" + Main.VERSION + "), so it doesn't check for updates.\n"
                    + "Released versions are at " + Updates.RELEASES, Main.NAME, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (busy) {
            if (asked) JOptionPane.showMessageDialog(from, "EDX Quill is already downloading an update; the status bar shows how far it is.", Main.NAME, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (ready != null && asked) {
            offer(from, ready, true);
            return;
        }
        Updates.check().thenAccept(found -> SwingUtilities.invokeLater(() -> {
            if (found.isEmpty()) {
                if (asked) JOptionPane.showMessageDialog(from, "You have the newest EDX Quill (" + Main.VERSION + "), or GitHub couldn't be reached.",
                        Main.NAME, JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            found(from, found.get(), asked);
        }));
    }

    private static void found(EditorWindow from, Updates.Release r, boolean asked) {
        Settings settings = Settings.get();
        Install install = Install.detect();
        Updater.Asset asset = Updater.pick(r.assets(), install);
        boolean can = asset != null && r.sums() != null && install.canUpdateItself();
        String have = "EDX Quill " + r.version() + " is out (you have " + Main.VERSION + ").";
        if (!asked && (settings.updateMode == Updates.Mode.NOTIFY || !can
                || settings.updateMode == Updates.Mode.ASK && r.version().equals(settings.skippedVersion))) {
            say("EDX Quill " + r.version() + " is out: Help → Check for updates");
            return;
        }
        if (asked && (!can || settings.updateMode == Updates.Mode.NOTIFY)) {
            boolean managed = install.kind() == Install.Kind.AUR;
            String why = can ? "" : "\n\n" + (managed ? install.whyNot() : asset == null ? "This release has no download for your " + install.kind().label + "."
                    : r.sums() == null ? "This release has no checksums, so EDX Quill won't install it by itself." : install.whyNot());
            if (install.kind() == Install.Kind.DEB && asset != null) why += "\nDownload the .deb, then run: sudo apt install ./" + asset.name();
            Object[] options = can ? new Object[]{"Download and install", "Open the download page", "Later"} : new Object[]{"Open the download page", "Later"};
            int c = JOptionPane.showOptionDialog(from, have + why, "Update available", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.INFORMATION_MESSAGE, null, options, options[0]);
            if (can && c == 0) download(from, r, asset, install, true);
            else if (c == (can ? 1 : 0)) Dialogs.browse(r.page());
            return;
        }
        download(from, r, asset, install, asked || settings.updateMode == Updates.Mode.ASK);
    }

    private static void download(EditorWindow from, Updates.Release r, Updater.Asset asset, Install install, boolean thenAsk) {
        busy = true;
        say("Downloading EDX Quill " + r.version() + "…");
        Thread t = new Thread(() -> {
            try {
                int[] shown = {-1};
                Path file = Updater.download(asset, r.sums(), dir(), f -> {
                    int pct = (int) Math.floor(f * 100);
                    if (pct / 5 != shown[0] / 5) {
                        shown[0] = pct;
                        SwingUtilities.invokeLater(() -> say("Downloading EDX Quill " + r.version() + "… " + pct + "%"));
                    }
                });
                Updater.tidy(dir(), file);
                Updater.Ready done = new Updater.Ready(r.version(), file, install);
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    ready = done;
                    if (thenAsk) offer(liveWindow(from), done, false);
                    else say("EDX Quill " + done.version() + " will be installed when you close EDX Quill.");
                });
            } catch (Exception | LinkageError e) {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    say("Couldn't download the update: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
                    if (thenAsk) JOptionPane.showMessageDialog(liveWindow(from), "Couldn't download EDX Quill " + r.version() + ":\n" + e.getMessage()
                            + "\n\nYou can download it yourself from " + r.page(), Main.NAME, JOptionPane.WARNING_MESSAGE);
                });
            }
        }, "EDX Quill update");
        t.setDaemon(true);
        t.start();
    }

    private static Component liveWindow(EditorWindow from) {
        if (from != null && from.isDisplayable()) return from;
        return EditorWindow.OPEN.isEmpty() ? null : EditorWindow.OPEN.getLast();
    }

    /** "Restart and update now", "Update when I close" or "Not now". */
    private static void offer(Component parent, Updater.Ready r, boolean asked) {
        Object[] options = {"Restart and update now", "Update when I close", "What's new", "Not now"};
        while (true) {
            int c = JOptionPane.showOptionDialog(parent,
                    "EDX Quill " + r.version() + " is downloaded and checked (you have " + Main.VERSION + ").\n\n"
                            + "Installing takes a few seconds once EDX Quill closes. You'll be asked to save any unsaved work first.",
                    "Update ready", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
            if (c == 2) {
                Dialogs.browse("https://github.com/Edx-X11/EDX-Quill/releases/tag/v" + r.version());
                continue;
            }
            if (c == 0) {
                restartAfter = true;
                say("Installing EDX Quill " + r.version() + "…");
                QuillApp.exitAll();
                if (!EditorWindow.OPEN.isEmpty()) {   // someone pressed Cancel on a save question
                    restartAfter = false;
                    say("EDX Quill " + r.version() + " will be installed when you close EDX Quill.");
                }
            } else if (c == 1) {
                say("EDX Quill " + r.version() + " will be installed when you close EDX Quill.");
            } else {
                ready = null;
                if (!asked) {
                    Settings.get().skippedVersion = r.version();
                    Settings.get().save();
                }
                say("EDX Quill " + r.version() + " is out: Help → Check for updates");
            }
            return;
        }
    }

    /** Called as the last window closes: starts the installer if an update is ready. */
    static void atExit() {
        if (ready == null || Settings.get().updateMode == Updates.Mode.OFF && !restartAfter) return;
        try {
            Updater.startInstaller(ready, ProcessHandle.current().pid(), restartAfter, dir());
        } catch (IOException | RuntimeException | LinkageError e) {
            try {
                Files.writeString(dir().resolve("update.log"), "failed: couldn't start the installer: " + e.getMessage() + "\n", StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                // nowhere to say it
            }
        }
    }
}
