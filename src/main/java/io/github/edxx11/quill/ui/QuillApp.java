package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import java.awt.Desktop;
import java.awt.Taskbar;
import java.awt.desktop.OpenFilesEvent;
import java.nio.file.Path;
import java.util.List;

/** Starts the editor: theme, windows for the files asked for, and any drafts left from a crash. */
public final class QuillApp {

    private QuillApp() {
    }

    public static void launch(List<Path> files) {
        System.setProperty("awt.useSystemAAFontSettings", "lcd");
        System.setProperty("swing.aatext", "true");
        System.setProperty("sun.java2d.uiScale.enabled", "true");
        Handoff.Start s = Handoff.begin(Settings.folder(), files);
        if (s.given()) return;
        handoff = s.listening();
        SwingUtilities.invokeLater(() -> start(files));
        if (handoff != null) handoff.listen(QuillApp::taken);
    }

    /** Listens for files opened while this is running, or null if that didn't work out. */
    private static Handoff handoff;
    private static boolean started;
    private static boolean ending;
    private static final List<List<Path>> EARLY = new java.util.ArrayList<>();

    /** EDX Quill was started again, with these files or none: they're opened here. False if this one is just closing. */
    private static boolean taken(List<Path> files) {
        boolean[] yes = {false};
        try {
            SwingUtilities.invokeAndWait(() -> {
                yes[0] = !ending;
                if (ending) return;
                if (started) SwingUtilities.invokeLater(() -> openHere(files));
                else EARLY.add(files);
            });
        } catch (InterruptedException | java.lang.reflect.InvocationTargetException e) {
            return false;
        }
        return yes[0];
    }

    private static void openHere(List<Path> files) {
        if (files.isEmpty()) newWindow();
        else files.forEach(QuillApp::openAnywhere);
        EditorWindow w = EditorWindow.latest();
        if (w == null) return;
        if ((w.getExtendedState() & java.awt.Frame.ICONIFIED) != 0) w.setExtendedState(w.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        // some systems don't let a program come forward by itself, but do let it be on top for a moment
        w.setAlwaysOnTop(true);
        w.toFront();
        w.setAlwaysOnTop(false);
        w.requestFocus();
    }

    private static void start(List<Path> files) {
        // dark or Rose Dawn, before any window is made
        Theme.use(Settings.get().theme.isLight());
        Theme.install();
        ToolTipManager.sharedInstance().setInitialDelay(500);
        EditorPane.smartTyping = Settings.get().smartTyping;
        try {
            if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
                Taskbar.getTaskbar().setIconImage(Icons.appIcon(256));
            }
        } catch (RuntimeException | Error ignored) {
            // not every desktop has a taskbar API
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_FILE)) {
                Desktop.getDesktop().setOpenFileHandler((OpenFilesEvent e) ->
                        SwingUtilities.invokeLater(() -> e.getFiles().forEach(f -> openAnywhere(f.toPath()))));
            }
        } catch (RuntimeException ignored) {
            // file-open events are a macOS nicety
        }
        try {
            Desktop d = Desktop.isDesktopSupported() ? Desktop.getDesktop() : null;
            // macOS: Quit in the app menu (Cmd+Q, or logging out) asks about unsaved work like closing each window does
            if (d != null && d.isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
                d.setQuitHandler((e, response) -> SwingUtilities.invokeLater(() -> {
                    exitAll();
                    if (DocTab.OPEN.isEmpty()) response.performQuit();
                    else response.cancelQuit();
                }));
            }
            if (d != null && d.isSupported(Desktop.Action.APP_ABOUT)) {
                d.setAboutHandler(e -> SwingUtilities.invokeLater(() ->
                        Dialogs.about(EditorWindow.latest())));
            }
        } catch (RuntimeException ignored) {
            // only macOS has an app menu
        }
        UpdateManager.reportLastUpdate();
        List<Recovery.Draft> drafts = Recovery.leftOver();
        boolean any = false;
        if (!drafts.isEmpty()) {
            Object[] options = {"Recover", "Discard"};
            int r = JOptionPane.showOptionDialog(null,
                    "EDX Quill closed without saving last time.\nRecover " + (drafts.size() == 1 ? "the unsaved document" : "the " + drafts.size() + " unsaved documents") + "?",
                    Main.NAME, JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
            for (Recovery.Draft d : drafts) {
                if (r == 0) {
                    DocTab w = newDocument(null);
                    w.showDraft(d);
                    any = true;
                }
                Recovery.discard(d);
            }
        }
        for (Path f : files) {
            openAnywhere(f.toAbsolutePath());
            any = true;
        }
        if (!any) newWindow();
        started = true;
        EARLY.forEach(QuillApp::openHere);
        EARLY.clear();
    }

    private static void openAnywhere(Path p) {
        EditorWindow w = EditorWindow.latest();
        if (w != null) {
            w.front().openFile(p);
            return;
        }
        newWindow().load(p);
    }

    /** An empty document in a window of its own. */
    public static DocTab newWindow() {
        EditorWindow w = new EditorWindow();
        DocTab t = new DocTab();
        w.add(t);
        w.setVisible(true);
        t.bring();
        return t;
    }

    /** An empty document: a tab in this window (or the one used last), or a new window if that's how the person likes it. */
    static DocTab newDocument(EditorWindow in) {
        EditorWindow w = in != null ? in : EditorWindow.latest();
        if (w == null || !Settings.get().tabs) return newWindow();
        DocTab t = new DocTab();
        w.add(t);
        return t;
    }

    /** Closes every window. Asks about unsaved work first; if one of those is cancelled, everything stays open. */
    public static void exitAll() {
        List<EditorWindow> all = List.copyOf(EditorWindow.WINDOWS);
        for (EditorWindow w : all) if (!w.agreed()) return;
        for (EditorWindow w : all) w.tabs().forEach(DocTab::discard);
    }

    static void lastWindowClosed() {
        ending = true;
        if (handoff != null) handoff.close();
        Settings.get().save();
        // away from the event thread: making a last backup needs it free
        Thread t = new Thread(() -> {
            Cloud.get().finish();
            SwingUtilities.invokeLater(() -> {
                UpdateManager.atExit();
                System.exit(0);
            });
        }, "EDX Quill closing");
        t.start();
    }
}
