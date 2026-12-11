package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.io.Formats;
import io.github.edxx11.quill.io.Json;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.WindowConstants;
import javax.swing.event.CaretEvent;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FileDialog;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.print.PrinterException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** One document in one window: menus, toolbar, outline, the page, find and replace, and the status bar. */
public final class EditorWindow extends JFrame {

    static final List<EditorWindow> OPEN = new CopyOnWriteArrayList<>();

    private final Settings settings = Settings.get();
    private final QuillDocument doc;
    private final EditorPane editor;
    private final PageView page;
    private final JScrollPane scroll;
    private final OutlinePanel outline;
    private final FindBar findBar;
    private final JPanel toolbar = new JPanel(new WrapLayout(FlowLayout.LEFT, 2, 2));
    /** The automatic update check runs once per start, from the first window. */
    private static boolean updateChecked;
    private final JLabel status = new JLabel();
    private final JLabel state = new JLabel();
    private final Map<String, QAction> actions = new LinkedHashMap<>();
    private final Recovery recovery = new Recovery();
    private final Timer autosave;
    private final Timer layout;

    private Path file;
    private Formats.Kind kind = Formats.Kind.DOCX;
    /** True when the file is JSON that isn't an EDX Quill document: it's edited and saved as text. */
    private boolean rawJson;
    private Doc.Meta meta = Doc.Meta.DEFAULT;
    private boolean dirty;
    private boolean updatingToolbar;
    private JComboBox<Style> styleBox;
    private JComboBox<Object> fontBox;
    private JComboBox<String> sizeBox;

    /** The first entry of the font box: the paragraph style's own font. */
    private record StyleFont(String family) {
        @Override
        public String toString() {
            return family;
        }
    }
    private final Map<Object, JToggleButton> toggles = new LinkedHashMap<>();
    private JMenu recentMenu;

    public EditorWindow() {
        super(Main.NAME);
        setIconImages(Icons.appIcons());
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        doc = new QuillDocument(settings.paper, settings.zoom, 600);
        editor = new EditorPane(doc);
        page = new PageView(editor, settings.paper, settings.zoom, meta);
        doc.restyle(settings.paper, settings.zoom, page.contentWidthPx());
        doc.onBlockChange(this::edited);
        scroll = new JScrollPane(page);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(settings.paper.backdrop);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        outline = new OutlinePanel(editor);
        findBar = new FindBar(editor);

        buildActions();
        setJMenuBar(menus());
        buildToolbar();

        JPanel center = new JPanel(new BorderLayout());
        center.add(findBar, BorderLayout.NORTH);
        center.add(scroll, BorderLayout.CENTER);
        JPanel body = new JPanel(new BorderLayout());
        body.add(outline, BorderLayout.WEST);
        body.add(center, BorderLayout.CENTER);
        outline.setVisible(settings.outline);

        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(Theme.NIGHT0);
        top.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.NIGHT3));
        top.add(toolbar, BorderLayout.CENTER);
        toolbar.setVisible(settings.toolbar);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBackground(Theme.NIGHT0);
        bottom.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.NIGHT3),
                BorderFactory.createEmptyBorder(4, 12, 4, 12)));
        status.setFont(Theme.ui(Font.PLAIN, 12));
        status.setForeground(Theme.DIM);
        state.setFont(Theme.ui(Font.PLAIN, 12));
        bottom.add(status, BorderLayout.WEST);
        bottom.add(state, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout());
        root.add(top, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        setContentPane(root);

        editor.onEdit(this::edited);
        editor.onUndoChange(this::updateUndo);
        editor.addCaretListener(this::caretMoved);
        editor.onFilesDropped(files -> files.forEach(f -> openFile(f.toPath())));
        setTransferHandler(new FileDrop());

        autosave = new Timer(30_000, e -> {
            if (dirty) recovery.write(currentDoc(), file);
        });
        autosave.start();
        layout = new Timer(300, e -> {
            page.paginate();
            countWords();
            updateStatus();
        });
        layout.setRepeats(false);
        page.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                layout.restart();
            }
        });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }

            @Override
            public void windowOpened(WindowEvent e) {
                editor.requestFocusInWindow();
            }
        });
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if ((getExtendedState() & Frame.MAXIMIZED_BOTH) == 0) {
                    settings.width = getWidth();
                    settings.height = getHeight();
                }
            }
        });
        setSize(settings.width, settings.height);
        setMinimumSize(new Dimension(640, 420));
        setLocationByPlatform(true);
        if (settings.maximized) setExtendedState(Frame.MAXIMIZED_BOTH);
        OPEN.add(this);
        updateTitle();
        updateUndo();
        caretMoved(null);
        layout.restart();
        if (!updateChecked && settings.autoUpdateCheck && Updates.allowed() && Updates.due(settings)) {
            updateChecked = true;
            checkForUpdates(false);
        }
    }

    /** Asks GitHub for a newer version. Quietly (a note in the status bar) unless asked from the Help menu. */
    private void checkForUpdates(boolean asked) {
        if (asked && !Updates.allowed()) {
            JOptionPane.showMessageDialog(this, "This is a development build (" + Main.VERSION + "), so it doesn't check for updates.\n"
                    + "Released versions are at " + Updates.RELEASES, Main.NAME, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Updates.check().thenAccept(found -> SwingUtilities.invokeLater(() -> {
            if (found.isPresent()) {
                Updates.Release r = found.get();
                if (asked) {
                    Object[] options = {"Open the download page", "Later"};
                    int choice = JOptionPane.showOptionDialog(this, "EDX Quill " + r.version() + " is out (you have " + Main.VERSION + ").",
                            "Update available", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, options, options[0]);
                    if (choice == 0) Dialogs.browse(r.page());
                } else {
                    state.setText("EDX Quill " + r.version() + " is out: Help → Check for updates");
                    state.setForeground(Theme.MIST);
                }
            } else if (asked) {
                JOptionPane.showMessageDialog(this, "You have the newest EDX Quill (" + Main.VERSION + "), or GitHub couldn't be reached.",
                        Main.NAME, JOptionPane.INFORMATION_MESSAGE);
            }
        }));
    }

    // ------------------------------------------------------------------------------------------ actions

    private QAction add(String id, String name, KeyStroke key, Icon icon, String words, Runnable r) {
        QAction a = new QAction(id, name, key, icon, words, r);
        actions.put(id, a);
        return a;
    }

    private static KeyStroke key(int code, int mods) {
        return KeyStroke.getKeyStroke(code, mods);
    }

    private void buildActions() {
        int c = EditorPane.menuMask();
        int s = InputEvent.SHIFT_DOWN_MASK;
        int alt = InputEvent.ALT_DOWN_MASK;
        add("new", "New document", key(KeyEvent.VK_N, c), Icons.NEW, "blank create", QuillApp::newWindow);
        add("open", "Open…", key(KeyEvent.VK_O, c), Icons.OPEN, "file load docx doc txt json", this::open);
        add("save", "Save", key(KeyEvent.VK_S, c), Icons.SAVE, "write", this::save);
        add("saveAs", "Save as…", key(KeyEvent.VK_S, c | s), null, "rename copy", this::saveAs);
        add("exportDocx", "Export as Word document (.docx)…", null, null, "export docx word", () -> export(Formats.Kind.DOCX));
        add("exportTxt", "Export as plain text (.txt)…", null, null, "export text txt", () -> export(Formats.Kind.TXT));
        add("exportJson", "Export as EDX Quill JSON (.json)…", null, null, "export json", () -> export(Formats.Kind.JSON));
        add("exportCrate", "Export to RBI crate (.rbicrate)…", key(KeyEvent.VK_E, c | s), Icons.CRATE, "archive rbi crate rbicrate pack", () -> export(Formats.Kind.CRATE));
        add("print", "Print…", key(KeyEvent.VK_P, c), null, "printer pdf", this::print);
        add("settings", "Document settings…", null, null, "page size margins title author a4 letter", this::documentSettings);
        add("close", "Close window", key(KeyEvent.VK_W, c), null, "quit", this::close);
        add("exit", "Exit", key(KeyEvent.VK_Q, c), null, "quit leave", QuillApp::exitAll);

        add("undo", "Undo", key(KeyEvent.VK_Z, c), Icons.UNDO, "back", editor::undo);
        add("redo", "Redo", key(KeyEvent.VK_Y, c), Icons.REDO, "again", editor::redo);
        add("cut", "Cut", key(KeyEvent.VK_X, c), null, "", editor::cut);
        add("copy", "Copy", key(KeyEvent.VK_C, c), null, "", editor::copy);
        add("paste", "Paste", key(KeyEvent.VK_V, c), null, "", editor::paste);
        add("pastePlain", "Paste as plain text", key(KeyEvent.VK_V, c | s), null, "unformatted", editor::pastePlain);
        add("selectAll", "Select all", key(KeyEvent.VK_A, c), null, "", editor::selectAll);
        add("find", "Find…", key(KeyEvent.VK_F, c), Icons.FIND, "search", () -> findBar.open(false));
        add("replace", "Replace…", key(KeyEvent.VK_H, c), null, "search find substitute", () -> findBar.open(true));
        add("findNext", "Find next", key(KeyEvent.VK_F3, 0), null, "", () -> findBar.step(1));
        add("findPrev", "Find previous", key(KeyEvent.VK_F3, s), null, "", () -> findBar.step(-1));

        add("bold", "Bold", key(KeyEvent.VK_B, c), Icons.BOLD, "strong", () -> mark(Mark.BOLD));
        add("italic", "Italic", key(KeyEvent.VK_I, c), Icons.ITALIC, "emphasis", () -> mark(Mark.ITALIC));
        add("underline", "Underline", key(KeyEvent.VK_U, c), Icons.UNDERLINE, "", () -> mark(Mark.UNDERLINE));
        add("strike", "Strikethrough", key(KeyEvent.VK_5, alt | s), Icons.STRIKE, "strike", () -> mark(Mark.STRIKE));
        add("code", "Code", key(KeyEvent.VK_BACK_QUOTE, c), Icons.CODE, "monospace inline", () -> mark(Mark.CODE));
        add("clear", "Clear formatting", key(KeyEvent.VK_SPACE, c), null, "plain remove", editor::clearFormatting);
        add("link", "Link…", key(KeyEvent.VK_K, c), Icons.LINK, "url hyperlink web address", this::link);
        add("fontBigger", "Bigger text", key(KeyEvent.VK_CLOSE_BRACKET, c), null, "font size increase grow larger", () -> {
            editor.growFont(1);
            caretMoved(null);
        });
        add("fontSmaller", "Smaller text", key(KeyEvent.VK_OPEN_BRACKET, c), null, "font size decrease shrink", () -> {
            editor.growFont(-1);
            caretMoved(null);
        });
        add("fontChoose", "Font…", key(KeyEvent.VK_F, c | s), null, "typeface family change font", () -> {
            if (!toolbar.isVisible()) toggleToolbar();
            fontBox.requestFocusInWindow();
            fontBox.getEditor().selectAll();
        });
        add("sizeChoose", "Font size…", null, null, "points text size", () -> {
            if (!toolbar.isVisible()) toggleToolbar();
            sizeBox.requestFocusInWindow();
            sizeBox.getEditor().selectAll();
        });
        add("fontReset", "Use the style's font and size", null, null, "font default reset typeface size", () -> {
            editor.setFontFamily(null);
            editor.setFontSize(0);
            caretMoved(null);
        });

        add("normal", "Body text", key(KeyEvent.VK_N, c | s), null, "normal paragraph style", () -> style(Style.NORMAL));
        add("title", "Title", null, null, "style", () -> style(Style.TITLE));
        add("h1", "Heading 1", key(KeyEvent.VK_1, c | alt), null, "style h1", () -> style(Style.HEADING1));
        add("h2", "Heading 2", key(KeyEvent.VK_2, c | alt), null, "style h2", () -> style(Style.HEADING2));
        add("h3", "Heading 3", key(KeyEvent.VK_3, c | alt), null, "style h3", () -> style(Style.HEADING3));
        add("quote", "Quote", key(KeyEvent.VK_Q, c | s), null, "style blockquote", () -> style(Style.QUOTE));
        add("codeBlock", "Code block", null, null, "style monospace preformatted", () -> style(Style.CODE));
        add("bullets", "Bulleted list", key(KeyEvent.VK_L, c | s), Icons.BULLETS, "list unordered", () -> list(Style.BULLET));
        add("numbers", "Numbered list", key(KeyEvent.VK_7, c | s), Icons.NUMBERS, "list ordered", () -> list(Style.NUMBERED));
        add("indent", "Indent list item", null, null, "level deeper", () -> editor.indent(1));
        add("outdent", "Outdent list item", null, null, "level", () -> editor.indent(-1));
        add("left", "Align left", key(KeyEvent.VK_L, c), Icons.ALIGN_LEFT, "alignment", () -> align(Align.LEFT));
        add("center", "Centre", key(KeyEvent.VK_E, c), Icons.ALIGN_CENTER, "center alignment middle", () -> align(Align.CENTER));
        add("right", "Align right", key(KeyEvent.VK_R, c), Icons.ALIGN_RIGHT, "alignment", () -> align(Align.RIGHT));
        add("justify", "Justify", key(KeyEvent.VK_J, c), Icons.ALIGN_JUSTIFY, "alignment both", () -> align(Align.JUSTIFY));

        add("table", "Table…", null, Icons.TABLE, "insert grid", this::insertTable);
        add("pageBreak", "Page break", key(KeyEvent.VK_ENTER, c), Icons.PAGE_BREAK, "insert new page", this::insertPageBreak);
        add("date", "Today's date", key(KeyEvent.VK_D, c | s), null, "insert time", () ->
                editor.replaceSelection(LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))));

        add("outline", "Show outline", null, Icons.OUTLINE, "navigation headings panel sidebar", this::toggleOutline);
        add("toolbar", "Show toolbar", null, null, "ribbon", this::toggleToolbar);
        add("paper", "Switch paper (Night / White)", key(KeyEvent.VK_T, c | s), Icons.PAPER, "theme dark light night white mode", this::switchPaper);
        add("zoomIn", "Zoom in", key(KeyEvent.VK_EQUALS, c), null, "bigger larger", () -> zoom(settings.zoom + 0.1f));
        add("zoomOut", "Zoom out", key(KeyEvent.VK_MINUS, c), null, "smaller", () -> zoom(settings.zoom - 0.1f));
        add("zoomReset", "Actual size (100%)", key(KeyEvent.VK_0, c), null, "zoom reset", () -> zoom(1f));
        add("palette", "Command palette…", key(KeyEvent.VK_P, c | s), Icons.PALETTE, "commands search actions", this::palette);

        add("shortcuts", "Keyboard shortcuts", key(KeyEvent.VK_F1, 0), null, "help keys", () -> Dialogs.shortcuts(this, List.copyOf(actions.values())));
        add("wiki", "EDX Quill wiki", null, null, "help manual guide documentation", () -> Dialogs.browse(Dialogs.WIKI));
        add("about", "About EDX Quill", null, null, "version", () -> Dialogs.about(this));
        add("updates", "Check for updates…", null, null, "new version download upgrade", () -> checkForUpdates(true));
        add("report", "Report a problem…", null, null, "bug issue feedback help", () -> Dialogs.browse(Dialogs.HOME + "/issues/new/choose"));

        // keys work from anywhere in the window, not just the menus
        JComponent root = getRootPane();
        for (QAction a : actions.values()) {
            if (a.key() == null) continue;
            root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(a.key(), a.id);
            root.getActionMap().put(a.id, a);
            // the text area's own bindings for these keys would win otherwise
            editor.getInputMap().put(a.key(), a.id);
            editor.getActionMap().put(a.id, a);
        }
        // a second way to the headings and the palette
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key(KeyEvent.VK_SLASH, c), "palette");
        editor.getInputMap().put(key(KeyEvent.VK_SLASH, c), "palette");
        editor.getActionMap().put("palette", actions.get("palette"));
    }

    private JMenuBar menus() {
        JMenuBar bar = new JMenuBar();
        JMenu file = menu("File", KeyEvent.VK_F, "new", "open");
        recentMenu = new JMenu("Open recent");
        file.add(recentMenu);
        file.addMenuListener(new javax.swing.event.MenuListener() {
            @Override
            public void menuSelected(javax.swing.event.MenuEvent e) {
                fillRecent();
            }

            @Override
            public void menuDeselected(javax.swing.event.MenuEvent e) {
            }

            @Override
            public void menuCanceled(javax.swing.event.MenuEvent e) {
            }
        });
        file.addSeparator();
        items(file, "save", "saveAs");
        JMenu export = new JMenu("Export");
        items(export, "exportDocx", "exportTxt", "exportJson", null, "exportCrate");
        file.add(export);
        file.addSeparator();
        items(file, "settings", "print", null, "close", "exit");
        bar.add(file);
        bar.add(menu("Edit", KeyEvent.VK_E, "undo", "redo", null, "cut", "copy", "paste", "pastePlain", "selectAll", null,
                "find", "replace", "findNext", "findPrev"));
        JMenu format = menu("Format", KeyEvent.VK_O, "bold", "italic", "underline", "strike", "code", "clear", null,
                "fontChoose", "sizeChoose", "fontBigger", "fontSmaller", "fontReset", null, "link", null);
        JMenu styles = menu("Paragraph style", 0, "normal", "title", "h1", "h2", "h3", "quote", "codeBlock");
        format.add(styles);
        items(format, "bullets", "numbers", "indent", "outdent", null, "left", "center", "right", "justify");
        bar.add(format);
        bar.add(menu("Insert", KeyEvent.VK_I, "table", "pageBreak", "date", "link"));
        JMenu view = new JMenu("View");
        view.setMnemonic(KeyEvent.VK_V);
        JCheckBoxMenuItem showOutline = new JCheckBoxMenuItem(actions.get("outline"));
        showOutline.setSelected(settings.outline);
        view.add(showOutline);
        JCheckBoxMenuItem showToolbar = new JCheckBoxMenuItem(actions.get("toolbar"));
        showToolbar.setSelected(settings.toolbar);
        view.add(showToolbar);
        view.addSeparator();
        ButtonGroup papers = new ButtonGroup();
        for (Theme.Paper p : Theme.Paper.values()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(p.label, p == settings.paper);
            item.addActionListener(e -> setPaper(p));
            papers.add(item);
            view.add(item);
        }
        view.addSeparator();
        items(view, "zoomIn", "zoomOut", "zoomReset", null, "palette");
        bar.add(view);
        JMenu help = menu("Help", KeyEvent.VK_H, "shortcuts", "wiki", null, "updates");
        JCheckBoxMenuItem auto = new JCheckBoxMenuItem("Check for updates automatically", settings.autoUpdateCheck);
        auto.setToolTipText("Once a day, EDX Quill asks GitHub whether a newer version is out. Nothing else is sent.");
        auto.addActionListener(e -> {
            settings.autoUpdateCheck = auto.isSelected();
            settings.save();
        });
        help.add(auto);
        items(help, "report", null, "about");
        bar.add(help);
        return bar;
    }

    private JMenu menu(String name, int mnemonic, String... ids) {
        JMenu m = new JMenu(name);
        if (mnemonic != 0) m.setMnemonic(mnemonic);
        items(m, ids);
        return m;
    }

    private void items(JMenu m, String... ids) {
        for (String id : ids) {
            if (id == null) {
                m.addSeparator();
                continue;
            }
            JMenuItem item = new JMenuItem(actions.get(id));
            item.setToolTipText(null);
            m.add(item);
        }
    }

    private void fillRecent() {
        recentMenu.removeAll();
        List<String> recent = new ArrayList<>(settings.recent);
        if (recent.isEmpty()) {
            JMenuItem none = new JMenuItem("No recent documents");
            none.setEnabled(false);
            recentMenu.add(none);
            return;
        }
        for (String p : recent) {
            Path path = Path.of(p);
            JMenuItem item = new JMenuItem(path.getFileName() + "   " + (path.getParent() == null ? "" : path.getParent()));
            item.setEnabled(Files.isRegularFile(path));
            item.addActionListener(e -> openFile(path));
            recentMenu.add(item);
        }
        recentMenu.addSeparator();
        JMenuItem clear = new JMenuItem("Clear the list");
        clear.addActionListener(e -> {
            settings.recent.clear();
            settings.save();
        });
        recentMenu.add(clear);
    }

    private void buildToolbar() {
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        for (String id : new String[]{"new", "open", "save"}) toolbar.add(button(id));
        toolbar.add(gap());
        toolbar.add(button("undo"));
        toolbar.add(button("redo"));
        toolbar.add(gap());
        styleBox = new JComboBox<>(Style.values());
        styleBox.setFocusable(false);
        styleBox.setMaximumRowCount(Style.values().length);
        styleBox.setPreferredSize(new Dimension(150, 28));
        styleBox.setToolTipText("Paragraph style");
        styleBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                Style st = (Style) value;
                setText(st == null ? "" : st.label);
                setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
                if (index >= 0 && st != null) {
                    setFont(new Font(st.isHeading() && st != Style.HEADING3 ? Theme.HEADING_FONT : st == Style.CODE ? Theme.MONO_FONT : Theme.UI_FONT,
                            st.isHeading() ? Font.BOLD : st == Style.QUOTE ? Font.ITALIC : Font.PLAIN,
                            switch (st) {
                                case TITLE -> 18;
                                case HEADING1 -> 16;
                                case HEADING2 -> 14;
                                default -> 13;
                            }));
                    setForeground(st.isHeading() && !selected ? Theme.ROSE : selected ? Theme.BRIGHT : Theme.INK);
                }
                return this;
            }
        });
        styleBox.addActionListener(e -> {
            if (!updatingToolbar && styleBox.getSelectedItem() instanceof Style st) {
                style(st);
                editor.requestFocusInWindow();
            }
        });
        toolbar.add(styleBox);
        toolbar.add(fontControls());
        toolbar.add(gap());
        for (String id : new String[]{"bold", "italic", "underline", "strike", "code"}) toolbar.add(toggle(id));
        toolbar.add(gap());
        for (String id : new String[]{"bullets", "numbers"}) toolbar.add(toggle(id));
        toolbar.add(gap());
        for (String id : new String[]{"left", "center", "right", "justify"}) toolbar.add(toggle(id));
        toolbar.add(gap());
        for (String id : new String[]{"link", "table", "pageBreak"}) toolbar.add(button(id));
        toolbar.add(gap());
        for (String id : new String[]{"find", "outline", "paper", "exportCrate", "palette"}) toolbar.add(button(id));
    }

    private static Component gap() {
        JSeparator s = new JSeparator(SwingConstants.VERTICAL);
        s.setPreferredSize(new Dimension(9, 22));
        s.setForeground(Theme.NIGHT3);
        return s;
    }

    private JButton button(String id) {
        JButton b = new JButton(actions.get(id));
        b.setHideActionText(true);
        b.getAccessibleContext().setAccessibleName(actions.get(id).name().replace("…", ""));
        styleToolButton(b);
        return b;
    }

    private JToggleButton toggle(String id) {
        JToggleButton b = new JToggleButton();
        b.setAction(actions.get(id));
        b.setHideActionText(true);
        b.getAccessibleContext().setAccessibleName(actions.get(id).name().replace("…", ""));
        styleToolButton(b);
        b.setModel(new javax.swing.JToggleButton.ToggleButtonModel() {
            @Override
            public void setSelected(boolean sel) {
                // clicking runs the action; the state comes from the text, see updateToolbar
                if (updatingToolbar) super.setSelected(sel);
            }
        });
        toggles.put(id, b);
        return b;
    }

    private static void styleToolButton(javax.swing.AbstractButton b) {
        b.setFocusable(false);
        b.setBorderPainted(false);
        b.setContentAreaFilled(false);
        b.setOpaque(true);
        b.setBackground(Theme.NIGHT0);
        b.setForeground(Theme.INK);
        b.setPreferredSize(new Dimension(30, 28));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (b.isEnabled()) b.setBackground(Theme.NIGHT3);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                b.setBackground(b.isSelected() ? Theme.NIGHT4 : Theme.NIGHT0);
            }
        });
        b.addChangeListener(e -> {
            if (!b.getModel().isRollover()) b.setBackground(b.isSelected() ? Theme.NIGHT4 : Theme.NIGHT0);
            b.setForeground(b.isSelected() ? Theme.BRIGHT : Theme.INK);
        });
    }

    // ------------------------------------------------------------------------------------ formatting

    private void mark(Mark m) {
        editor.toggle(m);
        caretMoved(null);
    }

    private void style(Style s) {
        editor.setStyle(s);
        outline.changed();
        caretMoved(null);
    }

    private void list(Style s) {
        editor.toggleList(s);
        caretMoved(null);
    }

    private void align(Align a) {
        editor.setAlign(a);
        caretMoved(null);
    }

    private void link() {
        String url = Dialogs.link(this, editor.currentLink());
        if (url == null) return;
        editor.setLink(url.isEmpty() ? null : url);
        editor.requestFocusInWindow();
    }

    private void insertTable() {
        int[] size = Dialogs.tableSize(this);
        if (size == null) return;
        List<List<List<Block.Para>>> rows = new ArrayList<>();
        for (int r = 0; r < size[0]; r++) {
            List<List<Block.Para>> row = new ArrayList<>();
            for (int c = 0; c < size[1]; c++) row.add(List.of());
            rows.add(row);
        }
        editor.insertBlock(new Blocks.Table(new Block.Table(rows), doc.paper(), doc.zoom(), doc.contentWidth(), this::edited));
        layout.restart();
    }

    /** The font and size boxes, like Word's: pick from the list or type a name or size and press Enter. */
    private JPanel fontControls() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        p.setOpaque(false);
        fontBox = new JComboBox<>();
        fontBox.addItem(new StyleFont(Theme.BODY_FONT));
        for (String f : Theme.families()) fontBox.addItem(f);
        fontBox.setUI(new TypeInBoxUI());
        fontBox.setEditable(true);
        fontBox.setMaximumRowCount(18);
        fontBox.setPreferredSize(new Dimension(170, 28));
        fontBox.setToolTipText("Font (" + EditorPane.modKey() + "+Shift+F)");
        fontBox.getAccessibleContext().setAccessibleName("Font");
        fontBox.setPrototypeDisplayValue("Source Sans 3 Semibold");
        java.util.Map<String, Font> previews = new java.util.HashMap<>();
        fontBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
                if (value instanceof StyleFont sf) {
                    setText(index >= 0 ? "Style's font (" + sf.family() + ")" : sf.family());
                    setFont(new Font(Theme.UI_FONT, Font.ITALIC, 13));
                } else if (value instanceof String f && index >= 0) {
                    // each name in its own font, as in Word; symbol fonts that can't show their name use the UI font
                    Font own = previews.computeIfAbsent(f, k -> {
                        Font ff = new Font(k, Font.PLAIN, 14);
                        return ff.canDisplayUpTo(k) == -1 ? ff : new Font(Theme.UI_FONT, Font.PLAIN, 13);
                    });
                    setFont(own);
                }
                return this;
            }
        });
        fontBox.addActionListener(e -> {
            if (updatingToolbar || !"comboBoxEdited".equals(e.getActionCommand()) && fontBox.isPopupVisible()) return;
            Object v = fontBox.getSelectedItem();
            String family;
            if (v instanceof StyleFont || v == null) {
                family = null;
            } else {
                String typed = String.valueOf(v).strip();
                if (typed.isEmpty() || typed.startsWith("Style's font")) family = null;
                else {
                    String known = Theme.installed(typed);
                    family = known != null ? known : typed;
                }
            }
            if (java.util.Objects.equals(family, editor.currentFont())) return;
            editor.setFontFamily(family);
            caretMoved(null);
            editor.requestFocusInWindow();
        });
        p.add(fontBox);

        sizeBox = new JComboBox<>();
        for (float f : EditorPane.SIZES) sizeBox.addItem(sizeText(f));
        sizeBox.setUI(new TypeInBoxUI());
        sizeBox.setEditable(true);
        sizeBox.setMaximumRowCount(EditorPane.SIZES.length);
        sizeBox.setPreferredSize(new Dimension(64, 28));
        String m = EditorPane.modKey();
        sizeBox.setToolTipText("Font size in points (" + m + "+[ smaller, " + m + "+] bigger)");
        sizeBox.getAccessibleContext().setAccessibleName("Font size");
        sizeBox.addActionListener(e -> {
            if (updatingToolbar || !"comboBoxEdited".equals(e.getActionCommand()) && sizeBox.isPopupVisible()) return;
            String typed = String.valueOf(sizeBox.getSelectedItem()).strip().replace(',', '.').replaceAll("(?i)\\s*pt$", "");
            float pt;
            try {
                pt = Float.parseFloat(typed);
            } catch (NumberFormatException ex) {
                pt = -1;
            }
            if (!(pt >= Run.MIN_SIZE && pt <= Run.MAX_SIZE)) {
                Toolkit.getDefaultToolkit().beep();
                caretMoved(null);
                return;
            }
            if (Math.abs(pt - editor.currentSize()) < 0.01f) return;
            editor.setFontSize(pt);
            caretMoved(null);
            editor.requestFocusInWindow();
        });
        p.add(sizeBox);
        return p;
    }

    /** Metal draws no arrow on editable boxes in this theme: a plain chevron like the style box's. */
    private static final class TypeInBoxUI extends javax.swing.plaf.metal.MetalComboBoxUI {
        @Override
        protected javax.swing.JButton createArrowButton() {
            javax.swing.JButton b = new javax.swing.JButton(new javax.swing.Icon() {
                @Override
                public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
                    java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(c.isEnabled() ? Theme.INK : Theme.DIM);
                    g2.setStroke(new java.awt.BasicStroke(1.6f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    g2.drawPolyline(new int[]{x + 1, x + 5, x + 9}, new int[]{y + 2, y + 6, y + 2}, 3);
                    g2.dispose();
                }

                @Override
                public int getIconWidth() {
                    return 10;
                }

                @Override
                public int getIconHeight() {
                    return 8;
                }
            });
            b.setName("ComboBox.arrowButton");
            b.setFocusable(false);
            b.setContentAreaFilled(false);
            b.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            return b;
        }
    }

    private static String sizeText(float pt) {
        return pt == Math.rint(pt) ? String.valueOf((int) pt) : String.valueOf(pt);
    }

    private void insertPageBreak() {
        editor.insertBlock(new Blocks.PageBreak(doc.paper(), doc.zoom(), doc.contentWidth()));
        layout.restart();
    }

    private void caretMoved(CaretEvent e) {
        updatingToolbar = true;
        try {
            Style s = editor.currentStyle();
            if (styleBox != null) styleBox.setSelectedItem(s);
            if (fontBox != null && !fontBox.isPopupVisible() && !fontBox.getEditor().getEditorComponent().hasFocus()) {
                String f = editor.currentFont();
                fontBox.setSelectedItem(f == null ? new StyleFont(Look.styleFont(s)) : f);
            }
            if (sizeBox != null && !sizeBox.getEditor().getEditorComponent().hasFocus()) sizeBox.setSelectedItem(sizeText(editor.currentSize()));
            setToggle("bold", editor.hasMark(Mark.BOLD));
            setToggle("italic", editor.hasMark(Mark.ITALIC));
            setToggle("underline", editor.hasMark(Mark.UNDERLINE));
            setToggle("strike", editor.hasMark(Mark.STRIKE));
            setToggle("code", editor.hasMark(Mark.CODE));
            setToggle("bullets", s == Style.BULLET);
            setToggle("numbers", s == Style.NUMBERED);
            Align a = editor.currentAlign();
            setToggle("left", a == Align.LEFT);
            setToggle("center", a == Align.CENTER);
            setToggle("right", a == Align.RIGHT);
            setToggle("justify", a == Align.JUSTIFY);
        } finally {
            updatingToolbar = false;
        }
        updateStatus();
    }

    private void setToggle(String id, boolean on) {
        JToggleButton b = toggles.get(id);
        if (b != null) b.setSelected(on);
    }

    // ------------------------------------------------------------------------------------------- view

    private void toggleOutline() {
        settings.outline = !outline.isVisible();
        outline.setVisible(settings.outline);
        settings.save();
        revalidate();
    }

    private void toggleToolbar() {
        settings.toolbar = !toolbar.isVisible();
        toolbar.setVisible(settings.toolbar);
        settings.save();
        revalidate();
    }

    private void switchPaper() {
        setPaper(settings.paper == Theme.Paper.NIGHT ? Theme.Paper.WHITE : Theme.Paper.NIGHT);
    }

    private void setPaper(Theme.Paper p) {
        settings.paper = p;
        settings.save();
        for (EditorWindow w : OPEN) w.restyle();
    }

    private void zoom(float z) {
        settings.zoom = Settings.clampZoom(Math.round(z * 10) / 10f);
        settings.save();
        restyle();
    }

    /** Applies paper, zoom and page size to this window. */
    void restyle() {
        int caret = editor.getCaretPosition();
        page.configure(settings.paper, settings.zoom, meta);
        scroll.getViewport().setBackground(settings.paper.backdrop);
        editor.quietly(() -> doc.restyle(settings.paper, settings.zoom, page.contentWidthPx()));
        page.revalidate();
        page.repaint();
        SwingUtilities.invokeLater(() -> {
            editor.setCaretPosition(Math.min(caret, doc.getLength()));
            layout.restart();
        });
        updateStatus();
    }

    private void palette() {
        CommandPalette.show(this, List.copyOf(actions.values()));
    }

    // ---------------------------------------------------------------------------------------- state

    private void edited() {
        if (!dirty) {
            dirty = true;
            updateTitle();
        }
        outline.changed();
        layout.restart();
    }

    private void updateUndo() {
        actions.get("undo").setEnabled(editor.canUndo());
        actions.get("redo").setEnabled(editor.canRedo());
    }

    private String displayName() {
        if (file != null) return file.getFileName().toString();
        if (!meta.title().isBlank()) return meta.title();
        return "Untitled";
    }

    private void updateTitle() {
        setTitle((dirty ? "• " : "") + displayName() + " — " + Main.NAME);
        getRootPane().putClientProperty("Window.documentModified", dirty);
        state.setText(dirty ? "Edited" : file == null ? "Not saved yet" : "Saved");
        state.setForeground(dirty ? Theme.SUNSET : file == null ? Theme.FOG : Theme.CLEAR);
    }

    private int words;
    private int characters;

    /** Counts words and characters; runs shortly after typing stops, not on every key. */
    private void countWords() {
        String text;
        try {
            text = doc.getText(0, doc.getLength());
        } catch (javax.swing.text.BadLocationException e) {
            text = "";
        }
        int w = 0;
        int chars = 0;
        boolean inWord = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch != '\n') chars++;
            boolean letter = !Character.isWhitespace(ch);
            if (letter && !inWord) w++;
            inWord = letter;
        }
        var root = doc.getDefaultRootElement();
        for (int i = 0; i < root.getElementCount(); i++) {
            if (QuillDocument.blockOf(root.getElement(i)) instanceof Blocks.Table t) {
                String cells = t.plainText();
                for (String word : cells.split("\\s+")) if (!word.isBlank()) w++;
                chars += cells.replace("\n", "").replace("\t", "").length() - 1;
            }
        }
        words = w;
        characters = Math.max(0, chars);
    }

    private void updateStatus() {
        NumberFormat nf = NumberFormat.getIntegerInstance();
        int pageNo = 1;
        try {
            var r = editor.modelToView2D(editor.getCaretPosition());
            if (r != null) pageNo = page.pageAt((int) r.getY());
        } catch (javax.swing.text.BadLocationException | RuntimeException ignored) {
            // layout not ready
        }
        String type = rawJson ? "JSON (as text)" : kind.label;
        String counts = nf.format(words) + " words    " + nf.format(characters) + " characters";
        int s = editor.getSelectionStart();
        int e = editor.getSelectionEnd();
        if (e > s) {
            try {
                String sel = doc.getText(s, e - s);
                int w = 0;
                boolean in = false;
                for (int i = 0; i < sel.length(); i++) {
                    boolean letter = !Character.isWhitespace(sel.charAt(i));
                    if (letter && !in) w++;
                    in = letter;
                }
                counts = nf.format(w) + " of " + nf.format(words) + " words selected    " + nf.format(sel.replace("\n", "").length()) + " characters";
            } catch (javax.swing.text.BadLocationException ignored) {
                // selection changed
            }
        }
        String link = editor.currentLink();
        String linkNote = link == null ? "" : "    " + EditorPane.modKey() + "+click to open " + (link.length() > 48 ? link.substring(0, 47) + "…" : link);
        status.setText("Page " + pageNo + " of " + page.pages() + "    " + counts + "    " + type + "    " + Math.round(settings.zoom * 100) + "%" + linkNote);
    }

    // ---------------------------------------------------------------------------------------- files

    /** True if this window holds nothing and nothing was typed: opening a file can reuse it. */
    boolean isPristine() {
        return file == null && !dirty && doc.getLength() <= 1;
    }

    Doc currentDoc() {
        return doc.toDoc(meta);
    }

    /** Puts a document into this window. */
    void show(Doc d, Path from, Formats.Kind as, boolean raw) {
        meta = d.meta();
        file = from;
        kind = as;
        rawJson = raw;
        page.configure(settings.paper, settings.zoom, meta);
        editor.quietly(() -> doc.restyle(settings.paper, settings.zoom, page.contentWidthPx()));
        editor.load(d);
        dirty = false;
        recovery.clear();
        outline.rebuild();
        updateTitle();
        caretMoved(null);
        layout.restart();
        SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
    }

    /** Shows a recovered draft: its contents, marked as edited. */
    void showDraft(Recovery.Draft draft) {
        Path original = draft.original() == null ? null : Path.of(draft.original());
        Formats.Kind k = original == null ? Formats.Kind.DOCX : Formats.Kind.byName(original.getFileName().toString());
        // a plain JSON file was being edited as text: keep saving it as text
        boolean raw = k == Formats.Kind.JSON && original != null && Files.isRegularFile(original) && !isQuillJson(original);
        show(draft.doc(), original, k, raw);
        dirty = true;
        updateTitle();
        state.setText("Recovered draft: save it to keep it");
    }

    private void open() {
        Path p = chooseFile(true, null);
        if (p != null) openFile(p);
    }

    /** Opens a file here if this window is empty, else in a new window. */
    void openFile(Path p) {
        for (EditorWindow w : OPEN) {
            if (w.file != null && sameFile(w.file, p)) {
                w.toFront();
                w.requestFocus();
                return;
            }
        }
        EditorWindow target = isPristine() ? this : QuillApp.newWindow();
        target.load(p);
    }

    private static boolean sameFile(Path a, Path b) {
        try {
            return Files.isSameFile(a, b);
        } catch (IOException e) {
            return a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
        }
    }

    void load(Path p) {
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        try {
            Formats.Opened o = Formats.open(p);
            boolean raw = o.kind() == Formats.Kind.JSON && !isQuillJson(p);
            Path keep = o.kind().writable ? p : null;
            show(o.doc(), keep == null ? null : p, o.kind(), raw);
            if (keep == null) {
                file = null;
                meta = meta.title().isBlank() ? meta.withTitle(stripExtension(p.getFileName().toString())) : meta;
                updateTitle();
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                state.setText(o.kind() == Formats.Kind.CRATE ? "Opened from a crate: Save makes a new .docx"
                        : n.endsWith(".rtf") ? "Opened an RTF file: Save makes a .docx copy"
                        : "Opened a Word 97–2003 file: Save makes a .docx copy");
                state.setForeground(Theme.MIST);
                suggested = p.resolveSibling(stripExtension(p.getFileName().toString()) + ".docx");
            }
            settings.addRecent(p);
        } catch (IOException | RuntimeException e) {
            error("Couldn't open " + p.getFileName(), e);
            if (isPristine() && OPEN.size() > 1) {
                // this window was opened just for that file: close it again
                autosave.stop();
                OPEN.remove(this);
                dispose();
            }
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }

    /** Where Save As suggests saving, for documents opened from formats EDX Quill can't write. */
    private Path suggested;

    private static boolean isQuillJson(Path p) {
        try {
            return io.github.edxx11.quill.io.QuillJson.isQuill(Json.parse(Files.readString(p)));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Saves; returns true if the document is now safely on disk. */
    boolean save() {
        if (file == null || !kind.writable) return saveAs();
        if (kind == Formats.Kind.TXT && !rawJson && !warnedPlain && hasFormatting(currentDoc())) {
            Object[] options = {"Keep plain text", "Save as .docx instead", "Cancel"};
            int r = JOptionPane.showOptionDialog(this,
                    "This is a plain text file, so the headings, bold, lists and tables you added won't be kept.",
                    "Formatting won't be saved", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
            if (r == 1) {
                Path docx = file.resolveSibling(stripExtension(file.getFileName().toString()) + ".docx");
                suggested = docx;
                Path keep = file;
                file = null;
                boolean ok = saveAs();
                if (!ok) file = keep;
                return ok;
            }
            if (r != 0) return false;
            warnedPlain = true;
        }
        return writeTo(file, kind);
    }

    boolean saveAs() {
        String base = file != null ? stripExtension(file.getFileName().toString())
                : suggested != null ? stripExtension(suggested.getFileName().toString()) : suggestName();
        Path dir = file != null ? file.toAbsolutePath().getParent() : suggested != null ? suggested.getParent() : null;
        String ext = rawJson ? ".json" : kind.writable ? kind.extension : ".docx";
        Path p = chooseFile(false, dir == null ? Path.of(base + ext) : dir.resolve(base + ext));
        if (p == null) return false;
        Formats.Kind k = kindFor(p);
        if (k == null) return false;
        boolean raw = k == Formats.Kind.JSON && rawJson;
        if (!confirmPlainText(k)) return false;
        boolean wasRaw = rawJson;
        rawJson = raw;
        if (writeTo(p, k)) {
            file = p;
            kind = k;
            suggested = null;
            settings.addRecent(p);
            updateTitle();
            updateStatus();
            return true;
        }
        rawJson = wasRaw;
        return false;
    }

    /** The type to save as, from the chosen name. Names without a known extension get .docx. */
    private Formats.Kind kindFor(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        if (n.endsWith(".docx") || n.endsWith(".txt") || n.endsWith(".json")) return Formats.Kind.byName(n);
        if (n.endsWith(".doc")) {
            JOptionPane.showMessageDialog(this, "EDX Quill can't write the old .doc format.\nSave as .docx instead: every version of Word since 2007 opens it.",
                    Main.NAME, JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        return Formats.Kind.DOCX;
    }

    private String suggestName() {
        if (!meta.title().isBlank()) return safe(meta.title());
        try {
            String text = doc.getText(0, Math.min(doc.getLength(), 200)).strip();
            int nl = text.indexOf('\n');
            String line = nl > 0 ? text.substring(0, nl) : text;
            if (!line.isBlank()) return safe(line.length() > 40 ? line.substring(0, 40) : line);
        } catch (javax.swing.text.BadLocationException ignored) {
            // empty document
        }
        return "Document";
    }

    private static String safe(String s) {
        String n = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip();
        return n.isEmpty() ? "Document" : n;
    }

    /** Plain text drops formatting: say so before it happens. */
    private boolean confirmPlainText(Formats.Kind k) {
        if (k != Formats.Kind.TXT || rawJson) return true;
        if (!hasFormatting(currentDoc())) return true;
        Object[] options = {"Save as plain text", "Cancel"};
        int r = JOptionPane.showOptionDialog(this,
                "Plain text keeps your words but not headings, bold, lists or tables.\nTo keep the formatting, save as .docx.",
                "Save as plain text?", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        return r == 0;
    }

    static boolean hasFormatting(Doc d) {
        for (Block b : d.body()) {
            if (!(b instanceof Block.Para p)) return true;
            if (p.style() != Style.NORMAL || p.align() != Align.LEFT) return true;
            for (var r : p.runs()) if (!r.marks().isEmpty() || r.link() != null) return true;
        }
        return false;
    }

    private boolean writeTo(Path p, Formats.Kind k) {
        Doc d = currentDoc();
        try {
            if (rawJson && k == Formats.Kind.JSON) {
                String text = d.plainText();
                if (text.endsWith("\n")) text = text.substring(0, text.length() - 1);
                try {
                    Json.parse(text);
                } catch (Json.JsonException e) {
                    Object[] options = {"Save anyway", "Cancel"};
                    int r = JOptionPane.showOptionDialog(this, "This isn't valid JSON any more:\n" + e.getMessage() + "\n\nSave it anyway?",
                            "Invalid JSON", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
                    if (r != 0) return false;
                }
                Formats.saveText(text, p);
            } else {
                Formats.save(d, p, k);
            }
            dirty = false;
            recovery.clear();
            updateTitle();
            return true;
        } catch (IOException | RuntimeException e) {
            error("Couldn't save " + p.getFileName(), e);
            return false;
        }
    }

    private boolean warnedPlain;

    private void export(Formats.Kind k) {
        String base = file != null ? stripExtension(file.getFileName().toString()) : suggestName();
        Path dir = file != null ? file.toAbsolutePath().getParent() : null;
        Path p = chooseFile(false, dir == null ? Path.of(base + k.extension) : dir.resolve(base + k.extension));
        if (p == null) return;
        if (!p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(k.extension)) p = p.resolveSibling(p.getFileName() + k.extension);
        if (k == Formats.Kind.TXT && hasFormatting(currentDoc())) {
            state.setText("Exported plain text: formatting isn't kept in .txt");
        }
        try {
            Formats.save(currentDoc(), p, k);
            state.setText("Exported " + p.getFileName());
            state.setForeground(Theme.CLEAR);
        } catch (IOException | RuntimeException e) {
            error("Couldn't export " + p.getFileName(), e);
        }
    }

    private void print() {
        Theme.Paper was = settings.paper;
        try {
            if (was != Theme.Paper.WHITE) {
                editor.quietly(() -> doc.restyle(Theme.Paper.WHITE, settings.zoom, page.contentWidthPx()));
            }
            java.awt.Color caret = editor.getCaretColor();
            editor.setCaretColor(new java.awt.Color(0, 0, 0, 0));
            String title = displayName();
            editor.print(new MessageFormat(""), new MessageFormat(title.replace("'", "''").replace("{", "'{'") + "    {0}"), true, null, null, true);
            editor.setCaretColor(caret);
        } catch (PrinterException e) {
            error("Couldn't print", e);
        } finally {
            if (was != Theme.Paper.WHITE) editor.quietly(() -> doc.restyle(was, settings.zoom, page.contentWidthPx()));
        }
    }

    private void documentSettings() {
        Doc.Meta m = Dialogs.documentSettings(this, meta);
        if (m == null || m.equals(meta)) return;
        meta = m;
        dirty = true;
        updateTitle();
        restyle();
    }

    /** Asks about unsaved changes. True means go ahead (saved or discarded), false means stay. */
    boolean confirmClose() {
        if (!dirty) return true;
        toFront();
        Object[] options = {"Save", "Don't save", "Cancel"};
        int r = JOptionPane.showOptionDialog(this, "Save the changes to \"" + displayName() + "\"?", Main.NAME,
                JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        if (r == 0) return save();
        return r == 1;
    }

    void close() {
        if (!confirmClose()) return;
        settings.maximized = (getExtendedState() & Frame.MAXIMIZED_BOTH) != 0;
        settings.save();
        autosave.stop();
        recovery.clear();
        OPEN.remove(this);
        dispose();
        if (OPEN.isEmpty()) QuillApp.lastWindowClosed();
    }

    private void error(String what, Exception e) {
        String msg = e.getMessage() == null ? e.toString() : e.getMessage();
        JOptionPane.showMessageDialog(this, what + ".\n\n" + msg, Main.NAME, JOptionPane.ERROR_MESSAGE);
    }

    /** The system's own file dialog (Explorer on Windows, GTK on Linux). */
    private Path chooseFile(boolean open, Path suggestion) {
        FileDialog fd = new FileDialog(this, open ? "Open a document" : "Save as", open ? FileDialog.LOAD : FileDialog.SAVE);
        if (open) {
            // Windows uses this as the file type filter; other systems use the filter below
            if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
                fd.setFile("*.docx;*.doc;*.dot;*.rtf;*.txt;*.json;*.rbicrate");
            }
            fd.setFilenameFilter((dir, name) -> {
                String n = name.toLowerCase(Locale.ROOT);
                return n.endsWith(".docx") || n.endsWith(".doc") || n.endsWith(".dot") || n.endsWith(".rtf") || n.endsWith(".txt")
                        || n.endsWith(".json") || n.endsWith(".rbicrate") || n.endsWith(".md") || n.endsWith(".log");
            });
            if (file != null && file.getParent() != null) fd.setDirectory(file.getParent().toString());
        } else if (suggestion != null) {
            if (suggestion.getParent() != null) fd.setDirectory(suggestion.getParent().toString());
            fd.setFile(suggestion.getFileName().toString());
        }
        fd.setVisible(true);
        if (fd.getFile() == null) return null;
        Path p = new File(fd.getDirectory(), fd.getFile()).toPath();
        if (!open && !p.getFileName().toString().contains(".")) p = p.resolveSibling(p.getFileName() + ".docx");
        return p;
    }

    /** Dropping files on the window (outside the page) opens them. */
    private final class FileDrop extends TransferHandler {
        @Override
        public boolean canImport(TransferSupport s) {
            return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean importData(TransferSupport s) {
            try {
                for (File f : (List<File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)) openFile(f.toPath());
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }
}
