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
        SwingUtilities.invokeLater(() -> start(files));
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
                    if (EditorWindow.OPEN.isEmpty()) response.performQuit();
                    else response.cancelQuit();
                }));
            }
            if (d != null && d.isSupported(Desktop.Action.APP_ABOUT)) {
                d.setAboutHandler(e -> SwingUtilities.invokeLater(() ->
                        Dialogs.about(EditorWindow.OPEN.isEmpty() ? null : EditorWindow.OPEN.getLast())));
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
                    EditorWindow w = newWindow();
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
    }

    private static void openAnywhere(Path p) {
        for (EditorWindow w : EditorWindow.OPEN) {
            if (w.isPristine()) {
                w.openFile(p);
                return;
            }
        }
        newWindow().load(p);
    }

    public static EditorWindow newWindow() {
        EditorWindow w = new EditorWindow();
        w.setVisible(true);
        return w;
    }

    /** Closes every window (asking about unsaved work); stops if one is cancelled. */
    public static void exitAll() {
        for (EditorWindow w : List.copyOf(EditorWindow.OPEN)) {
            w.close();
            if (EditorWindow.OPEN.contains(w)) return;
        }
    }

    static void lastWindowClosed() {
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
