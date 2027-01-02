package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.io.Formats;
import io.github.edxx11.quill.io.Json;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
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

/**
 * One open document: its menus, toolbar, outline, page, find and replace, and status bar. An {@link EditorWindow} holds
 * one or more of these, and shows one at a time.
 */
public final class DocTab extends JPanel {

    /** Every open document, in any window. */
    static final List<DocTab> OPEN = new CopyOnWriteArrayList<>();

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
    private final java.util.Map<Updates.Mode, javax.swing.JRadioButtonMenuItem> updateModeItems = new java.util.EnumMap<>(Updates.Mode.class);

    /** Another window changed the update choice: tick the same one here. */
    void syncUpdateMenu() {
        javax.swing.JRadioButtonMenuItem item = updateModeItems.get(settings.updateMode);
        if (item != null) item.setSelected(true);
    }
    private final JLabel status = new JLabel();
    private final JLabel state = new JLabel();
    private final Map<String, QAction> actions = new LinkedHashMap<>();
    private final Recovery recovery = new Recovery();
    private final Timer autosave;
    private final Timer layout;

    /** A strip over the page about the file that was opened. */
    private final Notice notice = new Notice();
    /** What saving over the file would lose, until the person has said what to do about it. */
    private io.github.edxx11.quill.io.WordExtras extras = io.github.edxx11.quill.io.WordExtras.NONE;
    private Path file;
    /** The Google Doc this was sent to or came from, or null. */
    private GoogleLinks.Link google;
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

    // -------------------------------------------------------------------------------- where formatting goes

    /** The table the person is working in, or null when it's the page itself. */
    private Blocks.Table table;
    private final java.util.Set<EditorPane> adopted = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private final List<SpellMarks> marks = new ArrayList<>();
    private SpellMarks pageMarks;
    private final java.beans.PropertyChangeListener focus = e -> focusMoved(e.getNewValue());

    /** The text the caret is in: a table cell being typed in, or the page. */
    private EditorPane view() {
        return table != null && table.editing() != null ? table.typingPane() : editor;
    }

    /** Formats the text being worked on, or every selected table cell. */
    private void format(java.util.function.Consumer<EditorPane> op) {
        if (table != null && table.editing() == null && table.hasSelection() && table.isDisplayable()) table.formatSelected(op);
        else op.accept(view());
        caretMoved(null);
    }

    private void focusMoved(Object to) {
        if (to == editor) {
            if (table != null) table.stopEditing();
            table = null;
            caretMoved(null);
        } else if (to instanceof Component c && SwingUtilities.isDescendingFrom(c, editor)) {
            Blocks.Table was = table;
            table = (Blocks.Table) SwingUtilities.getAncestorOfClass(Blocks.Table.class, c);
            if (was != null && was != table) was.stopEditing();
            if (c instanceof EditorPane cell && adopted.add(cell)) {
                equip(cell);
                cell.addCaretListener(this::caretMoved);
                cell.onUndoChange(this::updateUndo);
                marks.add(new SpellMarks(cell));
            }
            caretMoved(null);
            updateUndo();
        }
        // anywhere else (the font box, a menu): still working on the same text
    }

    /** Gives a text area the window's shortcuts, menu and double-clicks. */
    private void equip(EditorPane e) {
        for (QAction a : actions.values()) {
            if (a.key() == null) continue;
            // the text area's own bindings for these keys would win otherwise
            e.getInputMap().put(a.key(), a.id);
            e.getActionMap().put(a.id, a);
        }
        e.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent m) {
                popup(m, e);
            }

            @Override
            public void mouseReleased(MouseEvent m) {
                popup(m, e);
            }

            @Override
            public void mouseClicked(MouseEvent m) {
                if (m.getClickCount() != 2 || !SwingUtilities.isLeftMouseButton(m)) return;
                int at = e.viewToModel2D(m.getPoint());
                if (e == editor && QuillDocument.blockOf(doc.getParagraphElement(at)) instanceof Blocks.Columns) {
                    e.setCaretPosition(Math.min(doc.getLength(), doc.getParagraphElement(at).getEndOffset()));
                    columns();
                    return;
                }
                for (int p = Math.max(0, at - 1); p <= at; p++) {
                    if (e.inline(p) instanceof io.github.edxx11.quill.model.Formula) {
                        e.select(p, p + 1);
                        equation();
                        return;
                    }
                    if (e.inline(p) instanceof Note n) {
                        editNote(e, p, n);
                        return;
                    }
                }
                int pic = e.inlineAt(Picture.class);
                if (pic >= 0 && e.getSelectionEnd() - e.getSelectionStart() == 1) pictureSettings();
            }
        });
    }

    private void popup(MouseEvent m, EditorPane e) {
        if (!m.isPopupTrigger()) return;
        int at = Math.max(0, e.viewToModel2D(m.getPoint()));
        if (at < e.getSelectionStart() || at > e.getSelectionEnd()) e.setCaretPosition(at);
        for (int p = Math.max(0, at - 1); p <= at; p++) {
            java.awt.Rectangle r = e.inline(p) instanceof io.github.edxx11.quill.model.Formula ? e.boxOf(p) : null;
            if (r != null && r.contains(m.getPoint())) e.select(p, p + 1);
        }
        e.requestFocusInWindow();
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        SpellMarks sm = e == editor ? pageMarks : null;
        io.github.edxx11.quill.spell.Spelling.Mistake wrong = null;
        if (sm != null) wrong = sm.at(at);
        else if (settings.spelling) for (SpellMarks other : marks) if (wrong == null && other.watches(e)) wrong = other.at(at);
        if (wrong != null) spellingItems(menu, e, wrong);
        if (e.changeHere() != null) {
            menu.add(new JMenuItem(actions.get("acceptChange")));
            menu.add(new JMenuItem(actions.get("rejectChange")));
            menu.addSeparator();
        }
        if (e.getSelectionEnd() - e.getSelectionStart() == 1 && e.inlineAt(io.github.edxx11.quill.model.Formula.class) >= 0) {
            JMenuItem change = new JMenuItem("Change equation…");
            change.addActionListener(a -> equation());
            menu.add(change);
            menu.addSeparator();
        }
        if (e.inlineAt(Picture.class) >= 0) {
            menu.add(new JMenuItem(actions.get("picture")));
            menu.addSeparator();
        }
        for (String id : new String[]{"cut", "copy", "paste", "pastePlain", null, "link", "comment", "footnote", null, "spacing", "clear"}) {
            if (id == null) menu.addSeparator();
            else menu.add(new JMenuItem(actions.get(id)));
        }
        menu.show(e, m.getX(), m.getY());
    }

    private void spellingItems(javax.swing.JPopupMenu menu, EditorPane e, io.github.edxx11.quill.spell.Spelling.Mistake wrong) {
        List<String> ideas = SpellMarks.spelling().suggest(wrong.word());
        for (String s : ideas) {
            JMenuItem i = new JMenuItem(s);
            i.setFont(i.getFont().deriveFont(Font.BOLD));
            i.addActionListener(a -> correct(e, wrong, s));
            menu.add(i);
        }
        if (ideas.isEmpty()) {
            JMenuItem none = new JMenuItem("No suggestions");
            none.setEnabled(false);
            menu.add(none);
        }
        JMenuItem add = new JMenuItem("Add \"" + wrong.word() + "\" to the dictionary");
        add.addActionListener(a -> {
            SpellMarks.spelling().add(wrong.word());
            SpellMarks.everywhere();
        });
        JMenuItem ignore = new JMenuItem("Ignore it for now");
        ignore.addActionListener(a -> {
            SpellMarks.spelling().ignore(wrong.word());
            SpellMarks.everywhere();
        });
        menu.add(add);
        menu.add(ignore);
        menu.addSeparator();
    }

    /** Swaps a misspelled word, keeping its formatting. */
    private static void correct(EditorPane e, io.github.edxx11.quill.spell.Spelling.Mistake m, String with) {
        try {
            if (!e.getDocument().getText(m.start(), m.end() - m.start()).equals(m.word())) return;
            e.beginGroup();
            try {
                var a = e.quillDocument().getCharacterElement(m.start()).getAttributes().copyAttributes();
                e.getDocument().insertString(m.end(), with, a);
                e.getDocument().remove(m.start(), m.end() - m.start());
            } finally {
                e.endGroup();
            }
        } catch (javax.swing.text.BadLocationException ex) {
            Toolkit.getDefaultToolkit().beep();
        }
    }

    /** F7: goes to the next mistake and offers corrections beside it. */
    private void nextMistake() {
        if (!settings.spelling) toggleSpelling();
        List<io.github.edxx11.quill.spell.Spelling.Mistake> all = pageMarks.mistakes(false);
        if (all.isEmpty()) {
            note(SpellMarks.spelling().ready() ? "No spelling mistakes found" : "The dictionary is still loading");
            return;
        }
        int from = editor.getSelectionEnd();
        var next = all.stream().filter(m -> m.start() >= from).findFirst().orElse(all.getFirst());
        editor.requestFocusInWindow();
        editor.select(next.start(), next.end());
        SwingUtilities.invokeLater(() -> {
            java.awt.Rectangle r = SpellMarks.place(editor, next.start());
            if (r == null) return;
            javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
            spellingItems(menu, editor, next);
            JMenuItem more = new JMenuItem("Next mistake");
            more.addActionListener(a -> nextMistake());
            menu.add(more);
            menu.show(editor, r.x, r.y + r.height + 4);
        });
    }

    private void toggleSpelling() {
        settings.spelling = !settings.spelling;
        settings.save();
        SpellMarks.everywhere();
        note(settings.spelling ? "Spelling is checked as you type" : "Spelling isn't checked");
    }

    private void note(String s) {
        state.setText(s);
        state.setForeground(Theme.MIST);
    }

    // ------------------------------------------------------------------------- pictures, notes, comments

    private void insertPictures() {
        FileDialog fd = new FileDialog(window(), "Choose a picture", FileDialog.LOAD);
        fd.setMultipleMode(true);
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) fd.setFile("*.png;*.jpg;*.jpeg;*.gif;*.bmp;*.tif;*.tiff");
        fd.setFilenameFilter((dir, name) -> EditorPane.isPicture(name));
        EditorPane to = view();
        fd.setVisible(true);
        for (File f : fd.getFiles()) to.insertPicture(f.toPath());
        to.requestFocusInWindow();
        layout.restart();
    }

    private void pictureSettings() {
        EditorPane e = view();
        int at = e.inlineAt(Picture.class);
        if (at < 0) {
            note("Click a picture first");
            return;
        }
        Picture p = Dialogs.picture(this, (Picture) e.inline(at));
        if (p != null) e.replaceInline(at, p);
    }

    private void footnote() {
        if (view() != editor) {
            note("Footnotes go in the text, not in tables");
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        int at = editor.inlineAt(Note.class);
        if (at >= 0 && editor.getSelectionStart() != editor.getSelectionEnd()) {
            editNote(editor, at, (Note) editor.inline(at));
            return;
        }
        String s = Dialogs.words(this, "Footnote", "Prints at the foot of the page. The number is worked out for you.", "", "Add footnote");
        if (s != null && !s.isEmpty()) editor.insertInline(new Note(s));
    }

    /** A new equation at the caret, or changes the one that's selected. */
    private void equation() {
        EditorPane e = view();
        int at = e.getSelectionEnd() - e.getSelectionStart() == 1 ? e.inlineAt(io.github.edxx11.quill.model.Formula.class) : -1;
        if (at >= 0) {
            var was = (io.github.edxx11.quill.model.Formula) e.inline(at);
            var f = FormulaDialog.ask(this, was, was.display());
            if (f != null && !f.equals(was)) e.replaceInline(at, f);
            return;
        }
        String line = e.paragraphText();
        var f = FormulaDialog.ask(this, null, line.isBlank());
        if (f != null) e.insertFormula(f);
        e.requestFocusInWindow();
    }

    private void editNote(EditorPane e, int at, Note n) {
        String s = Dialogs.words(this, "Footnote", "Change what the footnote says.", n.text(), "Save footnote");
        if (s != null && !s.isEmpty() && !s.equals(n.text())) e.replaceInline(at, new Note(s));
    }

    private void comment() {
        EditorPane e = view();
        Comment now = e.currentComment();
        me();
        String s = Dialogs.words(this, now == null ? "Add a comment" : "Comment by " + (now.author().isEmpty() ? "someone" : now.author()),
                "Shows in EDX Quill and Word when you point at the text. It doesn't print. Empty it to delete it.", now == null ? "" : now.text(), "Save comment");
        if (s == null || now == null && s.isEmpty()) return;
        e.setComment(s.isEmpty() ? null : new Comment(now == null ? settings.author : now.author(), s));
    }

    /** The name that goes on comments and tracked changes. */
    private String me() {
        if (settings.author.isEmpty()) settings.author = meta.author().isBlank() ? System.getProperty("user.name", "") : meta.author();
        return settings.author;
    }

    private void yourName() {
        Object s = JOptionPane.showInputDialog(this, "The name that goes on your comments and tracked changes:", "Your name", JOptionPane.PLAIN_MESSAGE, null, null, me());
        if (s == null || s.toString().isBlank()) return;
        settings.author = s.toString().strip();
        settings.save();
        applyTracking();
        note("Your changes and comments are by " + settings.author);
    }

    // --------------------------------------------------------------------------------- tracked changes

    private JCheckBoxMenuItem trackItem;

    private void toggleTracking() {
        meta = meta.withTracking(!meta.tracking());
        applyTracking();
        dirty = true;
        updateTitle();
        caretMoved(null);
        note(meta.tracking() ? "Changes are tracked from now on, as " + me() : "Changes aren't tracked any more");
    }

    private void applyTracking() {
        String who = meta.tracking() ? me() : null;
        editor.track(who);
        if (view() != editor) view().track(who);
        if (trackItem != null) trackItem.setSelected(who != null);
    }

    /** Selects the next tracked change, in the text or in a table, going round to the start. */
    private void nextChange() {
        EditorPane v = view();
        if (v != editor) {
            for (QuillDocument.Found f : v.quillDocument().changes()) {
                if (f.from() >= v.getSelectionEnd() && f.to() > v.getSelectionEnd()) {
                    v.select(f.from(), Math.min(f.to(), v.getDocument().getLength()));
                    return;
                }
            }
        }
        List<QuillDocument.Found> all = doc.changes();
        if (all.isEmpty()) {
            note("There are no tracked changes");
            return;
        }
        int next = -1;
        for (int i = 0; i < all.size() && next < 0; i++) {
            QuillDocument.Found f = all.get(i);
            if (v != editor) {
                if (f.table() == table && (f.row() > table.editingRow() || f.row() == table.editingRow() && f.col() > table.editingColumn())
                        || table != null && f.from() > table.place()) next = i;
            } else if (f.from() >= editor.getSelectionEnd()) next = i;
        }
        QuillDocument.Found f = all.get(Math.max(0, next));
        if (f.table() == null) {
            if (table != null) table.stopEditing();
            editor.requestFocusInWindow();
            editor.select(f.from(), Math.min(f.to(), doc.getLength()));
            return;
        }
        editor.setCaretPosition(f.from());
        f.table().edit(f.row(), f.col(), null);
        table = f.table();
        EditorPane cell = f.table().typingPane();
        for (QuillDocument.Found in : cell.quillDocument().changes()) {
            cell.select(in.from(), Math.min(in.to(), cell.getDocument().getLength()));
            break;
        }
    }

    private void settleChange(boolean accept) {
        if (view().settleHere(accept)) {
            aboutChanges();
            if (!doc.changes().isEmpty()) nextChange();
        } else {
            nextChange();
        }
    }

    private void settleChanges(boolean accept) {
        if (table != null) table.stopEditing();
        if (doc.changes().isEmpty()) {
            note("There are no tracked changes");
            return;
        }
        editor.settleAll(accept);
        aboutChanges();
        note(accept ? "Every change was accepted" : "Every change was rejected");
    }

    /** The strip over the page: how many tracked changes there are, and what the file holds that can't be kept. */
    private boolean repaired;

    private void aboutChanges() {
        List<io.github.edxx11.quill.model.Change> l = currentDoc().changes();
        StringBuilder b = new StringBuilder();
        List<Notice.Choice> choices = new ArrayList<>();
        if (repaired) {
            b.append("This file is damaged, and EDX Quill put back what it could read: some of it may be missing or out of place. Check it through and save it under a new name. The damaged file is left as it was. ");
            repaired = false;
        }
        if (!l.isEmpty()) {
            List<String> people = l.stream().map(io.github.edxx11.quill.model.Change::by).filter(n -> !n.isEmpty()).distinct().toList();
            String by = people.isEmpty() ? "" : " by " + (people.size() > 2 ? people.getFirst() + " and " + (people.size() - 1) + " others" : String.join(" and ", people));
            b.append(l.size()).append(l.size() == 1 ? " tracked change" : " tracked changes").append(by).append(". ");
            choices.add(new Notice.Choice("Next", this::nextChange));
            choices.add(new Notice.Choice("Accept all", () -> settleChanges(true)));
            choices.add(new Notice.Choice("Reject all", () -> settleChanges(false)));
        }
        if (extras.any()) {
            b.append("EDX Quill can't keep this file's ").append(extras.list()).append(". Your original is safe until you save.");
            choices.add(new Notice.Choice("More", () -> Dialogs.browse(Dialogs.WIKI + "/Working-with-Word")));
        }
        if (b.isEmpty()) notice.setVisible(false);
        else notice.say(b.toString().strip(), choices);
    }

    private void insert(Block b) {
        if (view() != editor) {
            note("That goes on the page, not inside a table");
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        editor.insertBlock(b);
        layout.restart();
    }

    private void color(boolean behind) {
        String now = behind ? view().currentHighlight() : view().currentTextColor();
        String c = ColorPicker.ask(this, behind ? "Highlight" : "Text colour", now, behind);
        if (c == null) return;
        String hex = c.isEmpty() ? null : c;
        format(e -> {
            if (behind) e.setHighlight(hex);
            else e.setTextColor(hex);
        });
        view().requestFocusInWindow();
    }

    private void lineSpacing(float line) {
        format(e -> e.setFormat(f -> f.withLine(line)));
    }

    private void spacing() {
        ParaFormat f = Dialogs.spacing(this, view().currentFormat());
        if (f != null) format(e -> e.setFormat(old -> f.withChecked(old.checked())));
    }

    private static String titleCase(String s) {
        StringBuilder b = new StringBuilder();
        boolean start = true;
        for (char c : s.toCharArray()) {
            b.append(start ? Character.toUpperCase(c) : Character.toLowerCase(c));
            start = !Character.isLetterOrDigit(c) && c != '\'' && c != '\u2019';
        }
        return b.toString();
    }

    /** Copied formatting, shared by every window. */
    private static EditorPane.Brush brush;

    private void symbols() {
        String all = "©®™€£¥¢§¶†‡•·…–—«»“”‘’¿¡°±×÷≈≠≤≥∞√∑∏∫∂∆πµΩαβγδθλσφψ½¼¾⅓⅔¹²³←→↑↓↔⇒⇔✓✗★☆♥♦♣♠♪☐☑ñçåæøßÆØÅœłđ";
        JPanel p = new JPanel(new java.awt.GridLayout(0, 14, 2, 2));
        EditorPane to = view();
        all.codePoints().mapToObj(Character::toString).forEach(c -> {
            JButton b = new JButton(c);
            b.setMargin(new java.awt.Insets(2, 2, 2, 2));
            b.setPreferredSize(new Dimension(34, 32));
            b.setToolTipText(Character.getName(c.codePointAt(0)).toLowerCase(Locale.ROOT));
            b.addActionListener(e -> to.replaceSelection(c));
            p.add(b);
        });
        Dialogs.ask(this, "Special characters", p, "Done");
        to.requestFocusInWindow();
    }

    private void wordCount() {
        Doc d = currentDoc();
        String text = d.plainText();
        int notes = 0;
        for (Block.Para p : d.paragraphs()) for (Run r : p.runs()) if (r.inline() instanceof Note n) for (String w : n.text().split("\\s+")) if (!w.isBlank()) notes++;
        long paras = d.paragraphs().stream().filter(p -> !p.text().isBlank()).count();
        int chars = text.replace("\n", "").length();
        int bare = text.replaceAll("\\s", "").length();
        NumberFormat nf = NumberFormat.getIntegerInstance();
        int w = d.wordCount();
        JOptionPane.showMessageDialog(this, "Pages: " + nf.format(page.pages()) + "\nWords: " + nf.format(w) + (notes > 0 ? " (and " + nf.format(notes) + " in footnotes)" : "") + "\nCharacters: " + nf.format(chars)
                + "\nCharacters without spaces: " + nf.format(bare) + "\nParagraphs: " + nf.format(paras) + "\nReading time: about " + Math.max(1, Math.round(w / 230f)) + " min", "Word count", JOptionPane.PLAIN_MESSAGE);
    }

    // --------------------------------------------------------------------------------- cloud and versions

    /** File → Backup and cloud → Back up now. */
    void backUpNow() {
        if (file == null || dirty) {
            if (!save()) return;
        }
        Cloud.get().saved(file, currentDoc(), s -> SwingUtilities.invokeLater(() -> note(s)));
    }

    private void versionHistory() {
        if (file == null) {
            JOptionPane.showMessageDialog(this, "Save the document first. From then on, EDX Quill keeps a version each time you save.", "Version history", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        CloudDialog.history(this, file);
    }

    private void fillCloud(JMenu m) {
        m.removeAll();
        Cloud.get().refresh();
        for (var s : Cloud.get().synced()) {
            JMenu one = new JMenu(s.label());
            JMenuItem open = new JMenuItem("Open from " + s.label() + "…");
            open.addActionListener(e -> {
                Path p = chooseFile(true, s.path().resolve("x"));
                if (p != null) openFile(p);
            });
            JMenuItem save = new JMenuItem("Save to " + s.label() + "…");
            save.addActionListener(e -> saveIn(s.path()));
            one.add(open);
            one.add(save);
            m.add(one);
        }
        if (m.getItemCount() == 0) {
            JMenuItem none = new JMenuItem("No synced folders found on this computer");
            none.setEnabled(false);
            m.add(none);
        }
        m.addSeparator();
        m.add(new JMenuItem(actions.get("backup")));
    }

    /** Save as, starting in a cloud folder. */
    private void saveIn(Path folder) {
        String base = file != null ? stripExtension(file.getFileName().toString()) : suggestName();
        String ext = kind.writable && !rawJson ? kind.extension : ".docx";
        saveTo(chooseFile(false, folder.resolve(base + ext)));
    }

    public DocTab() {
        super(new BorderLayout());
        doc = new QuillDocument(settings.paper, settings.zoom, 600);
        editor = new EditorPane(doc);
        page = new PageView(editor, settings.paper, settings.zoom, meta);
        doc.restyle(settings.paper, settings.zoom, page.contentWidthPx());
        drawnPaper = settings.paper;
        drawnZoom = settings.zoom;
        doc.onBlockChange(this::edited);
        scroll = new JScrollPane(page);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(settings.paper.backdrop);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        outline = new OutlinePanel(editor);
        findBar = new FindBar(editor);

        buildActions();
        menuBar = menus();
        buildToolbar();

        JPanel center = new JPanel(new BorderLayout());
        JPanel bars = new JPanel(new BorderLayout());
        bars.setOpaque(false);
        bars.add(notice, BorderLayout.NORTH);
        bars.add(findBar, BorderLayout.CENTER);
        center.add(bars, BorderLayout.NORTH);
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
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(state);
        right.add(zoomControl());
        bottom.add(right, BorderLayout.EAST);
        installWheelZoom();

        add(top, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        pageMarks = new SpellMarks(editor);
        if (!SpellMarks.spelling().ready()) SpellMarks.load();
        java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("permanentFocusOwner", focus);
        editor.onEdit(this::edited);
        editor.onUndoChange(this::updateUndo);
        editor.addCaretListener(this::caretMoved);
        editor.onFilesDropped(files -> files.forEach(f -> openFile(f.toPath())));
        setTransferHandler(new FileDrop());

        autosave = new Timer(30_000, e -> {
            if (!dirty) return;
            if (settings.autoSave && file != null && kind.writable && !rawJson && kind != Formats.Kind.TXT && !extras.any()) writeTo(file, kind);
            else recovery.write(currentDoc(), file);
        });
        autosave.start();
        layout = new Timer(300, e -> {
            page.paginate();
            doc.refreshContents();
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

        OPEN.add(this);
        updateTitle();
        updateUndo();
        caretMoved(null);
        layout.restart();
        showUpdateNote(UpdateManager.note());
        if (!updateChecked && settings.updateMode != Updates.Mode.OFF && Updates.allowed() && Updates.due(settings)) {
            updateChecked = true;
            checkForUpdates(false);
        }
    }

    /** Asks GitHub for a newer version: quietly (the status bar) unless asked from the Help menu. */
    private void checkForUpdates(boolean asked) {
        try {
            UpdateManager.check(this, asked);
        } catch (RuntimeException | LinkageError e) {
            // never let an update problem stop a window opening
            if (asked) JOptionPane.showMessageDialog(this, "Couldn't check for updates: " + e, Main.NAME, JOptionPane.WARNING_MESSAGE);
        }
    }

    /** Shows an update message in the status bar. */
    void showUpdateNote(String text) {
        if (text == null) return;
        state.setText(text);
        state.setToolTipText(text);
        state.setForeground(Theme.MIST);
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
        add("new", "New document", key(KeyEvent.VK_N, c), Icons.NEW, "blank create tab", () -> QuillApp.newDocument(window()));
        add("toGoogle", "Save to Google Docs…", null, null, "google docs drive upload send share online export", this::toGoogle);
        add("openGoogle", "Open Google Doc…", null, null, "google docs drive link url gdoc download", this::openGoogleDialog);
        add("open", "Open…", key(KeyEvent.VK_O, c), Icons.OPEN, "file load docx doc txt json", this::open);
        add("save", "Save", key(KeyEvent.VK_S, c), Icons.SAVE, "write", this::save);
        add("saveAs", "Save as…", key(KeyEvent.VK_S, c | s), null, "rename copy", this::saveAs);
        add("exportDocx", "Export as Word document (.docx)…", null, null, "export docx word", () -> export(Formats.Kind.DOCX));
        add("exportTxt", "Export as plain text (.txt)…", null, null, "export text txt", () -> export(Formats.Kind.TXT));
        add("exportJson", "Export as EDX Quill JSON (.json)…", null, null, "export json", () -> export(Formats.Kind.JSON));
        add("exportPdf", "Export as PDF (.pdf)…", null, null, "export pdf print portable document", () -> export(Formats.Kind.PDF));
        add("exportHtml", "Export as web page (.html)…", null, null, "export html web page website", () -> export(Formats.Kind.HTML));
        add("exportMd", "Export as Markdown (.md)…", null, null, "export markdown md github readme", () -> export(Formats.Kind.MARKDOWN));
        add("exportZip", "Export to zip archive (.zip)…", null, null, "export zip archive compress all formats", () -> export(Formats.Kind.ZIP));
        add("exportTar", "Export to tar archive (.tar.gz)…", null, null, "export tar gz tgz archive compress all formats", () -> export(Formats.Kind.TAR_GZ));
        add("exportCrate", "Export to RBI crate (.rbicrate)…", key(KeyEvent.VK_E, c | s), Icons.CRATE, "archive rbi crate rbicrate pack", () -> export(Formats.Kind.CRATE));
        add("print", "Print…", key(KeyEvent.VK_P, c), null, "printer pdf", this::print);
        add("settings", "Page setup…", null, null, "document settings page size margins title author a4 letter landscape header footer", this::documentSettings);
        add("newWindow", "New window", key(KeyEvent.VK_N, c | alt), null, "blank create separate", QuillApp::newWindow);
        add("ownWindow", "Move to a window of its own", null, null, "tab separate detach side by side", () -> window().detach(this, null));
        add("nextTab", "Next document", key(KeyEvent.VK_PAGE_DOWN, c), null, "tab switch right", () -> window().step(1));
        add("prevTab", "Previous document", key(KeyEvent.VK_PAGE_UP, c), null, "tab switch left back", () -> window().step(-1));
        add("gather", "Bring every window's documents here", null, null, "tabs merge join windows", () -> window().gather());
        add("closeOthers", "Close other documents", null, null, "tabs", () -> window().closeOthers(this));
        add("close", "Close document", key(KeyEvent.VK_W, c), null, "quit tab window", this::close);
        add("closeWindow", "Close window", key(KeyEvent.VK_W, c | s), null, "quit tabs all", () -> window().close());
        add("exit", "Exit", key(KeyEvent.VK_Q, c), null, "quit leave", QuillApp::exitAll);

        add("undo", "Undo", key(KeyEvent.VK_Z, c), Icons.UNDO, "back", () -> undo(true));
        add("redo", "Redo", key(KeyEvent.VK_Y, c), Icons.REDO, "again", () -> undo(false));
        add("cut", "Cut", key(KeyEvent.VK_X, c), null, "", () -> view().cut());
        add("copy", "Copy", key(KeyEvent.VK_C, c), null, "", () -> view().copy());
        add("paste", "Paste", key(KeyEvent.VK_V, c), null, "", () -> view().paste());
        add("pastePlain", "Paste as plain text", key(KeyEvent.VK_V, c | s), null, "unformatted", () -> view().pastePlain());
        add("selectAll", "Select all", key(KeyEvent.VK_A, c), null, "", () -> view().selectAll());
        add("find", "Find…", key(KeyEvent.VK_F, c), Icons.FIND, "search", () -> findBar.open(false));
        add("replace", "Replace…", key(KeyEvent.VK_H, c), null, "search find substitute", () -> findBar.open(true));
        add("findNext", "Find next", key(KeyEvent.VK_F3, 0), null, "", () -> findBar.step(1));
        add("findPrev", "Find previous", key(KeyEvent.VK_F3, s), null, "", () -> findBar.step(-1));

        add("bold", "Bold", key(KeyEvent.VK_B, c), Icons.BOLD, "strong", () -> mark(Mark.BOLD));
        add("italic", "Italic", key(KeyEvent.VK_I, c), Icons.ITALIC, "emphasis", () -> mark(Mark.ITALIC));
        add("underline", "Underline", key(KeyEvent.VK_U, c), Icons.UNDERLINE, "", () -> mark(Mark.UNDERLINE));
        add("strike", "Strikethrough", key(KeyEvent.VK_5, alt | s), Icons.STRIKE, "strike", () -> mark(Mark.STRIKE));
        add("code", "Code", key(KeyEvent.VK_BACK_QUOTE, c), Icons.CODE, "monospace inline", () -> mark(Mark.CODE));
        add("clear", "Clear formatting", key(KeyEvent.VK_SPACE, c), null, "plain remove", () -> format(EditorPane::clearFormatting));
        add("link", "Link…", key(KeyEvent.VK_K, c), Icons.LINK, "url hyperlink web address", this::link);
        add("fontBigger", "Bigger text", key(KeyEvent.VK_CLOSE_BRACKET, c), null, "font size increase grow larger", () -> {
            format(e -> e.growFont(1));
        });
        add("fontSmaller", "Smaller text", key(KeyEvent.VK_OPEN_BRACKET, c), null, "font size decrease shrink", () -> {
            format(e -> e.growFont(-1));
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
            format(e -> {
                e.setFontFamily(null);
                e.setFontSize(0);
            });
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
        add("indent", "Indent more", key(KeyEvent.VK_M, c), null, "level deeper list item", () -> format(e -> e.indentAny(1)));
        add("outdent", "Indent less", key(KeyEvent.VK_M, c | s), null, "level list item outdent", () -> format(e -> e.indentAny(-1)));
        add("checks", "Checklist", key(KeyEvent.VK_9, c | s), Icons.CHECKS, "list tick box todo task", () -> list(Style.CHECKLIST));
        add("super", "Superscript", key(KeyEvent.VK_PERIOD, c), Icons.SUPERSCRIPT, "raised power", () -> mark(Mark.SUPERSCRIPT));
        add("sub", "Subscript", key(KeyEvent.VK_COMMA, c), Icons.SUBSCRIPT, "lowered chemical", () -> mark(Mark.SUBSCRIPT));
        add("textColor", "Text colour…", null, Icons.TEXT_COLOR, "font color red", () -> color(false));
        add("highlight", "Highlight…", key(KeyEvent.VK_H, c | alt), Icons.HIGHLIGHT, "marker background colour color yellow", () -> color(true));
        add("copyFormat", "Copy formatting", key(KeyEvent.VK_C, c | alt), null, "format painter brush style", () -> {
            brush = view().pickFormatting();
            note("Formatting copied: select text, then Paste formatting");
        });
        add("pasteFormat", "Paste formatting", key(KeyEvent.VK_V, c | alt), null, "format painter brush apply style", () -> {
            if (brush != null) format(e -> e.applyFormatting(brush));
        });
        add("upper", "UPPER CASE", null, null, "capitals change case", () -> format(e -> e.changeCase(t -> t.toUpperCase(Locale.ROOT))));
        add("lower", "lower case", null, null, "small change case", () -> format(e -> e.changeCase(t -> t.toLowerCase(Locale.ROOT))));
        add("titleCase", "Title Case", null, null, "capitalise words change case", () -> format(e -> e.changeCase(DocTab::titleCase)));
        add("line1", "Single", key(KeyEvent.VK_1, c), null, "line spacing", () -> lineSpacing(1f));
        add("line115", "1.15", null, null, "line spacing", () -> lineSpacing(1.15f));
        add("line15", "1.5", key(KeyEvent.VK_5, c), null, "line spacing one and a half", () -> lineSpacing(1.5f));
        add("line2", "Double", key(KeyEvent.VK_2, c), null, "line spacing", () -> lineSpacing(2f));
        add("spacing", "Paragraph spacing…", null, Icons.SPACING, "line space before after indent first line hanging", this::spacing);
        add("left", "Align left", key(KeyEvent.VK_L, c), Icons.ALIGN_LEFT, "alignment", () -> align(Align.LEFT));
        add("center", "Centre", key(KeyEvent.VK_E, c), Icons.ALIGN_CENTER, "center alignment middle", () -> align(Align.CENTER));
        add("right", "Align right", key(KeyEvent.VK_R, c), Icons.ALIGN_RIGHT, "alignment", () -> align(Align.RIGHT));
        add("justify", "Justify", key(KeyEvent.VK_J, c), Icons.ALIGN_JUSTIFY, "alignment both", () -> align(Align.JUSTIFY));

        add("image", "Picture…", key(KeyEvent.VK_I, c | s), Icons.IMAGE, "image photo insert embed png jpg", this::insertPictures);
        add("picture", "Picture size and description…", null, null, "image resize alt text", this::pictureSettings);
        add("equation", "Equation…", key(KeyEvent.VK_E, c | alt), null, "formula maths mathematics latex fraction root sum integral insert", this::equation);
        add("footnote", "Footnote…", key(KeyEvent.VK_F, c | alt), null, "note reference citation source", this::footnote);
        add("comment", "Comment…", key(KeyEvent.VK_M, c | alt), Icons.COMMENT, "remark note review annotate", this::comment);
        add("nextComment", "Next comment", null, null, "review", () -> {
            if (!editor.nextComment()) note("There are no comments");
        });
        add("track", "Track changes", key(KeyEvent.VK_R, c | s), null, "review edit suggest revisions markup", this::toggleTracking);
        add("yourName", "Your name…", null, null, "review author user comments changes identity", this::yourName);
        add("nextChange", "Next change", null, null, "review tracked revision", this::nextChange);
        add("acceptChange", "Accept change", null, null, "review tracked revision approve", () -> settleChange(true));
        add("rejectChange", "Reject change", null, null, "review tracked revision refuse undo", () -> settleChange(false));
        add("acceptAll", "Accept all changes", null, null, "review tracked revisions approve", () -> settleChanges(true));
        add("rejectAll", "Reject all changes", null, null, "review tracked revisions refuse", () -> settleChanges(false));
        add("contents", "Table of contents", null, null, "toc index headings", () -> insert(new Block.Contents()));
        add("rule", "Horizontal line", null, null, "rule divider separator", () -> insert(new Block.Rule()));
        add("headerFooter", "Header, footer and page numbers…", null, null, "page setup number top bottom", this::documentSettings);
        add("symbols", "Special characters…", null, null, "symbol unicode insert arrow euro", this::symbols);
        add("spellNext", "Next spelling mistake", key(KeyEvent.VK_F7, 0), null, "spell check proof", this::nextMistake);
        add("spelling", "Check spelling as you type", null, null, "spell checker proofing on off", this::toggleSpelling);
        add("wordCount", "Word count…", null, null, "statistics pages characters", this::wordCount);
        add("backup", "Backup and cloud…", null, Icons.CLOUD, "google drive onedrive dropbox icloud upload sync save", () -> new CloudDialog(this).setVisible(true));
        add("history", "Version history…", null, null, "restore earlier previous old backup", this::versionHistory);
        add("exportOdt", "Export as OpenDocument (.odt)…", null, null, "export odt libreoffice openoffice", () -> export(Formats.Kind.ODT));
        add("table", "Table…", null, Icons.TABLE, "insert grid", this::insertTable);
        add("pageBreak", "Page break", key(KeyEvent.VK_ENTER, c), Icons.PAGE_BREAK, "insert new page", this::insertPageBreak);
        add("columnBreak", "Column break", key(KeyEvent.VK_ENTER, c | s), null, "insert next column", () -> insert(new Block.ColumnBreak()));
        add("columns1", "One", null, null, "columns single", () -> columns(1));
        add("columns2", "Two", null, null, "columns newspaper newsletter", () -> columns(2));
        add("columns3", "Three", null, null, "columns leaflet", () -> columns(3));
        add("columns", "Columns\u2026", null, null, "columns gap line between newspaper", this::columns);
        add("preview", "Page preview\u2026", key(KeyEvent.VK_F2, c), null, "print layout pages whole side by side", this::preview);
        add("date", "Today's date", key(KeyEvent.VK_D, c | s), null, "insert time", () ->
                view().replaceSelection(LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))));

        add("outline", "Show outline", null, Icons.OUTLINE, "navigation headings panel sidebar", this::toggleOutline);
        add("toolbar", "Show toolbar", null, null, "ribbon", this::toggleToolbar);
        add("paper", "Switch paper (Night / White)", key(KeyEvent.VK_T, c | s), Icons.PAPER, "theme dark light night white mode", this::switchPaper);
        add("zoomIn", "Zoom in", key(KeyEvent.VK_EQUALS, c), null, "bigger larger", () -> zoom(settings.zoom + 0.1f));
        add("zoomOut", "Zoom out", key(KeyEvent.VK_MINUS, c), null, "smaller", () -> zoom(settings.zoom - 0.1f));
        add("zoomReset", "Actual size (100%)", key(KeyEvent.VK_0, c), null, "zoom reset", () -> zoom(1f));
        add("zoomWidth", "Fit page width", null, null, "zoom fit width", () -> zoom(fitWidthZoom()));
        add("zoomPage", "Fit whole page", null, null, "zoom fit page one", () -> zoom(fitPageZoom()));
        add("palette", "Command palette…", key(KeyEvent.VK_P, c | s), Icons.PALETTE, "commands search actions", this::palette);

        add("shortcuts", "Keyboard shortcuts", key(KeyEvent.VK_F1, 0), null, "help keys", () -> Dialogs.shortcuts(this, List.copyOf(actions.values())));
        add("wiki", "EDX Quill wiki", null, null, "help manual guide documentation", () -> Dialogs.browse(Dialogs.WIKI));
        add("about", "About EDX Quill", null, null, "version", () -> Dialogs.about(this));
        add("updates", "Check for updates…", null, null, "new version download upgrade", () -> checkForUpdates(true));
        add("report", "Report a problem…", null, null, "bug issue feedback help", () -> Dialogs.browse(Dialogs.HOME + "/issues/new/choose"));

        // keys work from anywhere in the window, not just the menus
        for (QAction a : actions.values()) {
            if (a.key() == null) continue;
            getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(a.key(), a.id);
            getActionMap().put(a.id, a);
        }
        equip(editor);
        // a second way to the headings and the palette
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key(KeyEvent.VK_SLASH, c), "palette");
        editor.getInputMap().put(key(KeyEvent.VK_SLASH, c), "palette");
        editor.getActionMap().put("palette", actions.get("palette"));
    }

    private JMenuBar menus() {
        JMenuBar bar = new JMenuBar();
        JMenu file = menu("File", KeyEvent.VK_F, "new");
        JMenu templates = new JMenu("New from template");
        Templates.ALL.forEach((name, make) -> {
            JMenuItem i = new JMenuItem(name);
            i.addActionListener(e -> {
                DocTab w = isPristine() ? this : QuillApp.newDocument(window());
                w.show(make.get(), null, Formats.Kind.DOCX, false);
            });
            templates.add(i);
        });
        file.add(templates);
        items(file, "open", "openGoogle");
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
        JMenu cloud = new JMenu("Google Drive, OneDrive and more");
        file.add(cloud);
        cloud.addMenuListener(new javax.swing.event.MenuListener() {
            @Override
            public void menuSelected(javax.swing.event.MenuEvent e) {
                fillCloud(cloud);
            }

            @Override
            public void menuDeselected(javax.swing.event.MenuEvent e) {
            }

            @Override
            public void menuCanceled(javax.swing.event.MenuEvent e) {
            }
        });
        file.addSeparator();
        items(file, "save", "saveAs", "toGoogle");
        JCheckBoxMenuItem auto = new JCheckBoxMenuItem("Save by itself while you work", settings.autoSave);
        auto.setToolTipText("Saves twice a minute once the document has a file. Version history keeps what was there before.");
        auto.addActionListener(e -> {
            settings.autoSave = auto.isSelected();
            settings.save();
        });
        file.add(auto);
        items(file, "history", "backup");
        JMenu export = new JMenu("Export");
        items(export, "exportDocx", "exportOdt", "exportPdf", "exportHtml", "exportMd", "exportTxt", "exportJson", null, "exportZip", "exportTar", "exportCrate");
        file.add(export);
        file.addSeparator();
        items(file, "settings", "preview", "print", null, "close", "closeWindow", "exit");
        bar.add(file);
        bar.add(menu("Edit", KeyEvent.VK_E, "undo", "redo", null, "cut", "copy", "paste", "pastePlain", "selectAll", null,
                "find", "replace", "findNext", "findPrev"));
        JMenu format = menu("Format", KeyEvent.VK_O, "bold", "italic", "underline", "strike", "super", "sub", "code", null, "textColor", "highlight", null, "copyFormat", "pasteFormat", "clear", null,
                "fontChoose", "sizeChoose", "fontBigger", "fontSmaller", "fontReset", null, "link", null);
        JMenu styles = menu("Paragraph style", 0, "normal", "title", "h1", "h2", "h3", "quote", "codeBlock");
        format.add(styles);
        format.add(menu("Line spacing", 0, "line1", "line115", "line15", "line2", null, "spacing"));
        format.add(menu("Columns", 0, "columns1", "columns2", "columns3", null, "columns", "columnBreak"));
        format.add(menu("Change case", 0, "upper", "lower", "titleCase"));
        items(format, "bullets", "numbers", "checks", "indent", "outdent", null, "left", "center", "right", "justify");
        bar.add(format);
        bar.add(menu("Insert", KeyEvent.VK_I, "image", "table", "equation", "link", null, "footnote", "comment", null, "contents", "headerFooter", "pageBreak", "columnBreak", "rule", null, "symbols", "date"));
        JMenu review = menu("Review", KeyEvent.VK_R);
        trackItem = new JCheckBoxMenuItem(actions.get("track"));
        review.add(trackItem);
        review.addSeparator();
        items(review, "nextChange", "acceptChange", "rejectChange", null, "acceptAll", "rejectAll", null, "comment", "nextComment", null, "yourName");
        bar.add(review);
        bar.add(toolsMenu());
        JMenu view = new JMenu("View");
        view.setMnemonic(KeyEvent.VK_V);
        JCheckBoxMenuItem showOutline = new JCheckBoxMenuItem(actions.get("outline"));
        showOutline.setSelected(settings.outline);
        outlineItem = showOutline;
        view.add(showOutline);
        JCheckBoxMenuItem showToolbar = new JCheckBoxMenuItem(actions.get("toolbar"));
        showToolbar.setSelected(settings.toolbar);
        toolbarItem = showToolbar;
        view.add(showToolbar);
        view.addSeparator();
        ButtonGroup papers = new ButtonGroup();
        for (Theme.Paper p : Theme.Paper.values()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(p.label, p == settings.paper);
            item.addActionListener(e -> setPaper(p));
            papers.add(item);
            paperItems.put(p, item);
            view.add(item);
        }
        JMenu themes = new JMenu("Theme");
        ButtonGroup themeGroup = new ButtonGroup();
        for (Theme.Mode m : Theme.Mode.values()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(m.label, m == settings.theme);
            item.addActionListener(e -> setTheme(m));
            themeGroup.add(item);
            themes.add(item);
        }
        view.add(themes);
        view.addSeparator();
        items(view, "preview", null, "zoomIn", "zoomOut", "zoomReset", "zoomWidth", "zoomPage", null, "nextTab", "prevTab", "ownWindow", "gather", "closeOthers");
        JCheckBoxMenuItem tabs = new JCheckBoxMenuItem("Open documents in tabs");
        tabs.addActionListener(e -> {
            settings.tabs = tabs.isSelected();
            settings.save();
        });
        view.add(tabs);
        view.addSeparator();
        items(view, "palette");
        view.addMenuListener(new javax.swing.event.MenuListener() {
            @Override
            public void menuSelected(javax.swing.event.MenuEvent e) {
                tabs.setSelected(settings.tabs);
                boolean several = window() != null && window().tabs().size() > 1;
                for (String id : new String[]{"nextTab", "prevTab", "ownWindow", "closeOthers"}) actions.get(id).setEnabled(several);
                actions.get("gather").setEnabled(EditorWindow.WINDOWS.size() > 1);
            }

            @Override
            public void menuDeselected(javax.swing.event.MenuEvent e) {
                // the keys go on working
                for (String id : new String[]{"nextTab", "prevTab", "ownWindow", "closeOthers"}) actions.get(id).setEnabled(true);
                actions.get("gather").setEnabled(true);
            }

            @Override
            public void menuCanceled(javax.swing.event.MenuEvent e) {
            }
        });
        bar.add(view);
        JMenu help = menu("Help", KeyEvent.VK_H, "shortcuts", "wiki", null, "updates");
        JMenu modes = new JMenu("Updates");
        javax.swing.ButtonGroup modeGroup = new javax.swing.ButtonGroup();
        for (Updates.Mode m : Updates.Mode.values()) {
            javax.swing.JRadioButtonMenuItem item = new javax.swing.JRadioButtonMenuItem(m.label, settings.updateMode == m);
            item.setToolTipText(m.help + (m == Updates.Mode.OFF ? "" : " Checks once a day; nothing about you or your documents is sent."));
            item.addActionListener(e -> {
                settings.updateMode = m;
                settings.save();
                for (DocTab w : OPEN) w.syncUpdateMenu();
            });
            modeGroup.add(item);
            modes.add(item);
            updateModeItems.put(m, item);
        }
        help.add(modes);
        items(help, "report", null, "about");
        bar.add(help);
        return bar;
    }

    private JMenu toolsMenu() {
        JMenu tools = menu("Tools", KeyEvent.VK_T, "spellNext");
        JCheckBoxMenuItem check = new JCheckBoxMenuItem(actions.get("spelling"));
        JCheckBoxMenuItem smart = new JCheckBoxMenuItem("Tidy typing (curly quotes, dashes, ©)");
        smart.addActionListener(e -> {
            settings.smartTyping = smart.isSelected();
            EditorPane.smartTyping = settings.smartTyping;
            settings.save();
        });
        JMenu languages = new JMenu("Spelling language");
        tools.add(check);
        tools.add(languages);
        tools.add(smart);
        items(tools, null, "picture", "nextComment", "wordCount");
        tools.addMenuListener(new javax.swing.event.MenuListener() {
            @Override
            public void menuSelected(javax.swing.event.MenuEvent e) {
                check.setSelected(settings.spelling);
                smart.setSelected(settings.smartTyping);
                languages.removeAll();
                ButtonGroup g = new ButtonGroup();
                for (String name : SpellMarks.spelling().available().keySet()) {
                    JRadioButtonMenuItem i = new JRadioButtonMenuItem(name, name.equals(settings.dictionary));
                    i.addActionListener(a -> {
                        settings.dictionary = name;
                        settings.save();
                        SpellMarks.load();
                    });
                    g.add(i);
                    languages.add(i);
                }
            }

            @Override
            public void menuDeselected(javax.swing.event.MenuEvent e) {
            }

            @Override
            public void menuCanceled(javax.swing.event.MenuEvent e) {
            }
        });
        return tools;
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
        for (String id : new String[]{"bold", "italic", "underline", "strike", "super", "sub", "code"}) toolbar.add(toggle(id));
        for (String id : new String[]{"textColor", "highlight"}) toolbar.add(button(id));
        toolbar.add(gap());
        for (String id : new String[]{"bullets", "numbers", "checks"}) toolbar.add(toggle(id));
        toolbar.add(gap());
        for (String id : new String[]{"left", "center", "right", "justify"}) toolbar.add(toggle(id));
        toolbar.add(button("spacing"));
        toolbar.add(gap());
        for (String id : new String[]{"image", "table", "link", "comment", "pageBreak"}) toolbar.add(button(id));
        toolbar.add(gap());
        for (String id : new String[]{"find", "outline", "paper", "backup", "exportCrate", "palette"}) toolbar.add(button(id));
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
        format(e -> e.toggle(m));
    }

    private void style(Style s) {
        editor.setStyle(s);
        outline.changed();
        caretMoved(null);
    }

    private void list(Style s) {
        format(e -> e.toggleList(s));
    }

    private void align(Align a) {
        format(e -> e.setAlign(a));
    }

    private void link() {
        String url = Dialogs.link(this, view().currentLink());
        if (url == null) return;
        format(e -> e.setLink(url.isEmpty() ? null : url));
        view().requestFocusInWindow();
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
        insert(new Block.Table(rows, size[2] == 1, List.of(), List.of()));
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
            if (table == null && java.util.Objects.equals(family, editor.currentFont())) return;
            format(x -> x.setFontFamily(family));
            view().requestFocusInWindow();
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
            if (table == null && Math.abs(pt - editor.currentSize()) < 0.01f) return;
            float size = pt;
            format(x -> x.setFontSize(size));
            view().requestFocusInWindow();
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

    private void columns(int n) {
        setColumns(new Block.Columns(n, doc.columnsAt(editor.getCaretPosition()).count() > 1 ? doc.columnsAt(editor.getCaretPosition()).gap() : Block.Columns.GAP, n > 1 && doc.columnsAt(editor.getCaretPosition()).line()));
    }

    private void columns() {
        boolean some = doc.getParagraphElement(editor.getSelectionStart()) != doc.getParagraphElement(Math.max(editor.getSelectionStart(), editor.getSelectionEnd() - 1));
        Block.Columns now = doc.columnsAt(editor.getSelectionStart() + (QuillDocument.blockOf(doc.getParagraphElement(editor.getSelectionStart())) instanceof Blocks.Columns ? 1 : 0));
        Block.Columns c = Dialogs.columns(this, now, some);
        if (c != null) setColumns(c);
    }

    private void setColumns(Block.Columns c) {
        if (view() != editor) {
            note("Columns are for the page, not for tables");
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        editor.setColumns(c);
        editor.requestFocusInWindow();
        layout.restart();
        note(c.count() > 1 ? "Shown one under another here: Page preview shows them side by side" : "One column");
    }

    private void preview() {
        PagePreview.open(window(), displayName(), this::currentDoc, this::print, () -> export(Formats.Kind.PDF));
    }

    private void insertPageBreak() {
        insert(new Block.PageBreak());
    }

    private void caretMoved(CaretEvent e) {
        updatingToolbar = true;
        try {
            EditorPane editor = view();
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
            setToggle("super", editor.hasMark(Mark.SUPERSCRIPT));
            setToggle("sub", editor.hasMark(Mark.SUBSCRIPT));
            setToggle("checks", s == Style.CHECKLIST);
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

    /** Saves the theme choice. Colours are set when EDX Quill starts, so it shows from the next time it opens. */
    private void setTheme(Theme.Mode m) {
        if (m == settings.theme) return;
        settings.theme = m;
        settings.save();
        if (m.isLight() != Theme.light) {
            JOptionPane.showMessageDialog(this, (m.isLight() ? "Rose Dawn, the light theme," : "E_DX Rose, the dark theme,")
                    + " will be used the next time you open EDX Quill.", "Theme", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void setPaper(Theme.Paper p) {
        settings.paper = p;
        settings.save();
        for (DocTab w : OPEN) w.restyle();
    }

    private void zoom(float z) {
        float to = Settings.clampZoom(Math.round(z * 20) / 20f);
        if (Math.abs(to - settings.zoom) < 0.001f) return;
        settings.zoom = to;
        settings.save();
        restyle();
    }

    // ------------------------------------------------------------------------------------------ zoom

    private javax.swing.JSlider zoomSlider;
    private javax.swing.JButton zoomLabel;
    private boolean syncingZoom;
    private double wheelZoom;

    /** Ctrl+mouse wheel (Cmd on a Mac) zooms, keeping the text under the pointer where it is. */
    private void installWheelZoom() {
        java.awt.event.MouseWheelListener[] usual = scroll.getMouseWheelListeners();
        for (java.awt.event.MouseWheelListener l : usual) scroll.removeMouseWheelListener(l);
        scroll.addMouseWheelListener(e -> {
            if ((e.getModifiersEx() & EditorPane.menuMask()) == 0) {
                for (java.awt.event.MouseWheelListener l : usual) l.mouseWheelMoved(e);
                return;
            }
            e.consume();
            // trackpads send small steps: add them up, 10% per full notch
            wheelZoom -= e.getPreciseWheelRotation();
            int steps = (int) wheelZoom;
            if (steps == 0) return;
            wheelZoom -= steps;
            zoomAround(settings.zoom + steps * 0.1f, SwingUtilities.convertPoint(scroll, e.getPoint(), scroll.getViewport()));
        });
    }

    /** Zooms so the text at {@code at} (in the visible area) stays at the same place on screen. */
    private void zoomAround(float z, java.awt.Point at) {
        javax.swing.JViewport vp = scroll.getViewport();
        java.awt.Point inEditor = SwingUtilities.convertPoint(vp, at, editor);
        int pos = editor.viewToModel2D(inEditor);
        zoom(z);
        SwingUtilities.invokeLater(() -> {
            try {
                java.awt.geom.Rectangle2D r = editor.modelToView2D(Math.max(0, Math.min(pos, doc.getLength())));
                if (r == null) return;
                java.awt.Point now = SwingUtilities.convertPoint(editor, (int) r.getX(), (int) r.getY(), page);
                java.awt.Point view = vp.getViewPosition();
                int y = Math.max(0, Math.min(now.y - at.y, page.getHeight() - vp.getHeight()));
                int x = Math.max(0, Math.min(now.x - at.x, Math.max(0, page.getWidth() - vp.getWidth())));
                vp.setViewPosition(new java.awt.Point(page.getWidth() > vp.getWidth() ? x : view.x, y));
            } catch (javax.swing.text.BadLocationException ignored) {
                // stay where the zoom left it
            }
        });
    }

    /** The zoom at which the page fills the window's width. */
    private float fitWidthZoom() {
        float page100 = meta.widthTwips() / 1440f * 96f;
        return Settings.clampZoom((scroll.getViewport().getWidth() - 48) / page100);
    }

    /** The zoom at which a whole page fits in the window. */
    private float fitPageZoom() {
        float w = meta.widthTwips() / 1440f * 96f;
        float h = meta.heightTwips() / 1440f * 96f;
        return Settings.clampZoom(Math.min((scroll.getViewport().getWidth() - 48) / w, (scroll.getViewport().getHeight() - 32) / h));
    }

    /** Word's zoom corner: −, a slider, +, and the percentage (click it for set sizes and fitting the page). */
    private JPanel zoomControl() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        p.setOpaque(false);
        javax.swing.JButton minus = flatButton("\u2212", "Zoom out (" + EditorPane.modKey() + "+-)", () -> zoom(settings.zoom - 0.1f));
        javax.swing.JButton plus = flatButton("+", "Zoom in (" + EditorPane.modKey() + "+=)", () -> zoom(settings.zoom + 0.1f));
        zoomSlider = new javax.swing.JSlider(50, 300, Math.round(settings.zoom * 100));
        zoomSlider.setOpaque(false);
        zoomSlider.setFocusable(false);
        zoomSlider.setPreferredSize(new Dimension(110, 18));
        zoomSlider.setToolTipText("Zoom (or " + EditorPane.modKey() + "+mouse wheel)");
        zoomSlider.getAccessibleContext().setAccessibleName("Zoom");
        zoomSlider.addChangeListener(e -> {
            if (syncingZoom) return;
            int v = zoomSlider.getValue();
            if (Math.abs(v - 100) <= 4) v = 100;   // a little stickiness at 100%
            if (!zoomSlider.getValueIsAdjusting() || Math.abs(v / 100f - settings.zoom) >= 0.05f) zoom(v / 100f);
        });
        zoomLabel = flatButton("100%", "Zoom: choose a size, or fit the page", null);
        zoomLabel.setPreferredSize(new Dimension(52, 20));
        zoomLabel.addActionListener(e -> {
            javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
            for (int z : new int[]{50, 75, 100, 125, 150, 200, 300}) {
                javax.swing.JMenuItem it = new javax.swing.JMenuItem(z + "%");
                it.addActionListener(a -> zoom(z / 100f));
                m.add(it);
            }
            m.addSeparator();
            javax.swing.JMenuItem fw = new javax.swing.JMenuItem("Page width");
            fw.addActionListener(a -> zoom(fitWidthZoom()));
            javax.swing.JMenuItem fp = new javax.swing.JMenuItem("Whole page");
            fp.addActionListener(a -> zoom(fitPageZoom()));
            m.add(fw);
            m.add(fp);
            m.show(zoomLabel, 0, -m.getPreferredSize().height);
        });
        p.add(minus);
        p.add(zoomSlider);
        p.add(plus);
        p.add(zoomLabel);
        return p;
    }

    private void syncZoomControl() {
        if (zoomSlider == null) return;
        syncingZoom = true;
        try {
            if (!zoomSlider.getValueIsAdjusting()) zoomSlider.setValue(Math.round(settings.zoom * 100));
            zoomLabel.setText(Math.round(settings.zoom * 100) + "%");
        } finally {
            syncingZoom = false;
        }
    }

    private static javax.swing.JButton flatButton(String text, String tip, Runnable r) {
        javax.swing.JButton b = new javax.swing.JButton(text);
        b.setFont(Theme.ui(Font.PLAIN, 12));
        b.setForeground(Theme.DIM);
        b.setContentAreaFilled(false);
        b.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
        b.setFocusable(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setToolTipText(tip);
        b.getAccessibleContext().setAccessibleName(tip);
        if (r != null) b.addActionListener(e -> r.run());
        b.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                b.setForeground(Theme.BRIGHT);
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                b.setForeground(Theme.DIM);
            }
        });
        return b;
    }

    /** Applies paper, zoom and page size to this window. */
    void restyle() {
        int caret = editor.getCaretPosition();
        drawnPaper = settings.paper;
        drawnZoom = settings.zoom;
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
        CommandPalette.show(window(), List.copyOf(actions.values()));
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
        actions.get("undo").setEnabled(editor.canUndo() || view().canUndo());
        actions.get("redo").setEnabled(editor.canRedo() || view().canRedo());
    }

    /** Undoes typing in the cell being edited first, then changes to the page and whole tables. */
    private void undo(boolean back) {
        EditorPane v = view();
        if (v != editor && (back ? v.canUndo() : v.canRedo())) {
            if (back) v.undo();
            else v.redo();
            return;
        }
        if (table != null) table.stopEditing();
        if (back) editor.undo();
        else editor.redo();
    }

    String displayName() {
        if (file != null) return file.getFileName().toString();
        if (google != null) return google.name();
        if (!meta.title().isBlank()) return meta.title();
        return "Untitled";
    }

    private void updateTitle() {
        if (window() != null) window().renamed(this);
        boolean kept = file != null || google != null;
        state.setText(dirty ? "Edited" : !kept ? "Not saved yet" : file == null ? "Saved in Google Docs" : "Saved");
        state.setForeground(dirty ? Theme.SUNSET : !kept ? Theme.FOG : Theme.CLEAR);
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
            if (ch == '\uFFFC') continue;   // a picture or footnote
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
        status.setText("Page " + pageNo + " of " + page.pages() + "    " + counts + "    " + type + (meta.tracking() ? "    Tracking changes" : "") + linkNote);
        syncZoomControl();
    }

    // ---------------------------------------------------------------------------------------- files

    /** True if this holds nothing and nothing was typed: opening a file can reuse it. */
    boolean isPristine() {
        return file == null && google == null && !dirty && doc.getLength() <= 1;
    }

    Doc currentDoc() {
        return doc.toDoc(meta);
    }

    /** Puts a document into this tab. */
    void show(Doc d, Path from, Formats.Kind as, boolean raw) {
        meta = d.meta();
        file = from;
        google = from == null ? null : GoogleLinks.get(from);
        kind = as;
        rawJson = raw;
        drawnPaper = settings.paper;
        drawnZoom = settings.zoom;
        page.configure(settings.paper, settings.zoom, meta);
        editor.quietly(() -> doc.restyle(settings.paper, settings.zoom, page.contentWidthPx()));
        table = null;
        marks.forEach(SpellMarks::close);
        marks.clear();
        editor.load(d);
        applyTracking();
        dirty = false;
        extras = io.github.edxx11.quill.io.WordExtras.NONE;
        notice.setVisible(false);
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
        for (Path p : chooseFiles(true, null)) openFile(p);
    }

    /** File → Open Google Doc: asks for the link (offering one that's been copied). */
    private void openGoogleDialog() {
        String copied = "";
        try {
            Object c = Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor);
            if (c instanceof String s && io.github.edxx11.quill.io.GoogleDocs.looksLike(s) && s.length() < 2000) copied = s.strip();
        } catch (Exception ignored) {
            // nothing usable copied
        }
        GoogleDialog.Choice c = GoogleDialog.choose(this, copied);
        if (c == null) return;
        if (c.mine() != null) openMine(c.mine());
        else openGoogle(c.link(), null);
    }

    /** Opens one of the Google Docs that EDX Quill may change. Saving puts it back. */
    private void openMine(io.github.edxx11.quill.cloud.OnlineStore.Google.Document d) {
        for (DocTab w : OPEN) {
            if (w.google != null && w.google.id().equals(d.id())) {
                w.bring();
                return;
            }
        }
        var account = Cloud.get().google();
        if (account == null) return;
        try {
            byte[] data = GoogleDialog.wait(this, "Opening \u201c" + d.name() + "\u201d\u2026", () -> account.word(d.id()));
            if (data == null) return;
            Doc got = Formats.read(data, Formats.Kind.DOCX);
            DocTab t = isPristine() ? this : QuillApp.newDocument(window());
            t.show(got, null, Formats.Kind.DOCX, false);
            t.google = GoogleLinks.Link.of(d);
            t.extras = io.github.edxx11.quill.io.WordExtras.of(data, Formats.Kind.DOCX);
            t.suggested = Path.of(System.getProperty("user.home"), safe(d.name()) + ".docx");
            t.updateTitle();
            t.aboutChanges();
            t.note("Opened from Google Docs: Save puts it back there");
        } catch (Exception e) {
            error("Couldn't open \u201c" + d.name() + "\u201d", e);
        }
    }

    /**
     * File → Save to Google Docs: makes a Google Doc of this document, or brings the one it made before up to date.
     * True if it's there now.
     */
    private boolean toGoogle() {
        if (table != null) table.stopEditing();
        var account = Cloud.get().google();
        if (account == null) {
            GoogleDialog.Way way = GoogleDialog.connect(this);
            if (way == GoogleDialog.Way.COPY) copyToGoogle();
            account = way == GoogleDialog.Way.CONNECTED ? Cloud.get().google() : null;
            if (account == null) return false;
        }
        var to = account;
        GoogleLinks.Link old = google;
        try {
            Doc d = currentDoc();
            if (old != null) {
                var now = GoogleDialog.wait(this, "Looking at it in Google Docs\u2026", () -> java.util.Optional.ofNullable(to.document(old.id())));
                if (now == null) return false;
                String why = now.isEmpty() ? null
                        : old.changed(now.get()) ? "\u201c" + now.get().name() + "\u201d was changed in Google Docs" + (now.get().by().isEmpty() ? "" : " by " + now.get().by()) + " since EDX Quill last saw it. Replacing it puts this version over those changes."
                        : file == null && extras.any() ? "In Google Docs, this document holds " + extras.list() + ", which EDX Quill can\u2019t keep. Replacing it drops them there."
                        : null;
                if (now.isEmpty()) google = null;   // deleted there, so make it again
                if (why != null) {
                    Object[] options = {"Save as a new Google Doc", "Replace it", "Cancel"};
                    int r = JOptionPane.showOptionDialog(this, "<html><div style='width:400px'>" + why.replace("&", "&amp;").replace("<", "&lt;") + "</div></html>", "Save to Google Docs",
                            JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
                    if (r == 0) google = null;
                    else if (r != 1) return false;
                }
            }
            String id = google == null ? null : google.id();
            String name = file != null ? stripExtension(file.getFileName().toString()) : old != null ? old.name() : suggestName();
            var sent = GoogleDialog.wait(this, "Saving to Google Docs\u2026", () -> {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                io.github.edxx11.quill.io.DocxWriter.write(d, out);
                return id == null ? to.make(name, out.toByteArray()) : to.replace(id, out.toByteArray());
            });
            if (sent == null) {
                google = old;
                return false;
            }
            google = GoogleLinks.Link.of(sent);
            if (file != null) GoogleLinks.put(file, google);
            else {
                dirty = false;
                extras = io.github.edxx11.quill.io.WordExtras.NONE;
                recovery.clear();
                updateTitle();
            }
            notice.say((id == null ? "Saved as a new Google Doc, \u201c" : "Updated the Google Doc \u201c") + sent.name() + "\u201d.", List.of(new Notice.Choice("Open it in the browser", () -> Dialogs.browse(sent.link()))));
            return true;
        } catch (Exception e) {
            google = old;
            error("Couldn't save to Google Docs", e);
            return false;
        }
    }

    /** Without an account connected: the whole document on the clipboard, and a new Google Doc to paste it into. */
    private void copyToGoogle() {
        int from = editor.getSelectionStart();
        int to = editor.getSelectionEnd();
        editor.selectAll();
        editor.copy();
        editor.select(from, to);
        Dialogs.browse("https://docs.google.com/document/create");
        notice.say("The whole document is copied. Click in the new Google Doc and press " + EditorPane.modKey() + "+V.", List.of());
    }

    /** Downloads a Google Doc in the background, then shows it here (if this tab is empty) or in a new one. */
    void openGoogle(String linkOrGdoc, String fallbackName) {
        var account = Cloud.get().google();
        if (account != null) {
            // one that EDX Quill made can be saved back, and needn't be shared with anyone
            try {
                var t = io.github.edxx11.quill.io.GoogleDocs.parse(linkOrGdoc);
                var mine = !t.document() ? null : GoogleDialog.wait(this, "Looking in Google Docs\u2026", () -> java.util.Optional.ofNullable(account.document(t.id())));
                if (t.document() && mine == null) return;
                if (mine != null && mine.isPresent()) {
                    openMine(mine.get());
                    return;
                }
            } catch (Exception e) {
                // the public way says what's wrong, if it's wrong there too
            }
        }
        state.setText("Downloading from Google Docs…");
        state.setForeground(Theme.MIST);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        Thread t = new Thread(() -> {
            try {
                io.github.edxx11.quill.io.GoogleDocs.Fetched f = io.github.edxx11.quill.io.GoogleDocs.fetch(linkOrGdoc);
                SwingUtilities.invokeLater(() -> {
                    setCursor(Cursor.getDefaultCursor());
                    DocTab target = OPEN.contains(this) && isPristine() ? this : QuillApp.newDocument(window());
                    String name = f.name().equals("Google Doc") && fallbackName != null ? fallbackName : f.name();
                    target.showDownloaded(f.doc(), name, "Opened from Google Docs: Save makes a .docx copy");
                    if (target != this) updateStatus();
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    setCursor(Cursor.getDefaultCursor());
                    updateStatus();
                    state.setText("Couldn't open the Google Doc");
                    JOptionPane.showMessageDialog(this, e.getMessage() == null ? e.toString() : e.getMessage(),
                            "Couldn't open the Google Doc", JOptionPane.WARNING_MESSAGE);
                });
            }
        }, "Google Docs download");
        t.setDaemon(true);
        t.start();
    }

    /** Shows a document that came from elsewhere (Google Docs): unsaved, named, saving makes a .docx. */
    void showDownloaded(Doc d, String name, String note) {
        show(d, null, Formats.Kind.DOCX, false);
        file = null;
        meta = meta.title().isBlank() ? meta.withTitle(name) : meta;
        suggested = Path.of(System.getProperty("user.home"), name + ".docx");
        dirty = true;
        updateTitle();
        state.setText(note);
        state.setForeground(Theme.MIST);
    }

    /** Opens a file here if this tab is empty, else in a new one. A file that's open already is brought to the front. */
    void openFile(Path p) {
        for (DocTab w : OPEN) {
            if (w.file != null && sameFile(w.file, p)) {
                w.bring();
                return;
            }
        }
        DocTab target = isPristine() ? this : QuillApp.newDocument(window());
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
        if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gdoc")) {
            // Google Drive for desktop's stand-in for a Google Doc: it holds the link, so download from Google
            try {
                openGoogle(Files.readString(p, java.nio.charset.StandardCharsets.UTF_8), p.getFileName().toString().replaceFirst("(?i)\\.gdoc$", ""));
                settings.addRecent(p);
            } catch (IOException | RuntimeException e) {
                error("Couldn't open " + p.getFileName(), e);
            }
            return;
        }
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        try {
            Formats.Opened o = Formats.open(p);
            boolean raw = o.kind() == Formats.Kind.JSON && !isQuillJson(p);
            Path keep = o.kind().writable && !o.repaired() ? p : null;
            show(o.doc(), keep == null ? null : p, o.kind(), raw);
            if (keep != null) extras = o.extras();
            repaired = o.repaired();
            aboutChanges();
            if (keep == null) {
                file = null;
                meta = meta.title().isBlank() ? meta.withTitle(stripExtension(p.getFileName().toString())) : meta;
                updateTitle();
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                state.setText(o.repaired() ? "Repaired: the damaged file is left as it was" : switch (o.kind()) {
                    case CRATE -> "Opened from a crate: Save makes a new .docx";
                    case ZIP -> "Opened from a zip archive: Save makes a new .docx";
                    case HTML -> "Opened a web page: Save makes a .docx copy";
                    default -> n.endsWith(".rtf") ? "Opened an RTF file: Save makes a .docx copy"
                            : "Opened a Word 97–2003 file: Save makes a .docx copy";
                });
                state.setForeground(Theme.MIST);
                suggested = p.resolveSibling(stripExtension(p.getFileName().toString()) + (o.repaired() ? " (repaired)" : "") + ".docx");
            }
            if (o.repaired()) dirty = true;   // it exists nowhere else yet
            settings.addRecent(p);
        } catch (IOException | RuntimeException e) {
            error("Couldn't open " + p.getFileName(), e);
            if (isPristine() && OPEN.size() > 1) {
                // this tab was opened just for that file: close it again
                discard();
            }
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }

    /** Before the first save over a file that holds more than EDX Quill can keep. True if it's all right to go on. */
    private boolean minded() {
        if (!extras.any() || file == null || !Files.isRegularFile(file)) return true;
        Object[] options = {"Save and keep the original too", "Save as a new file…", "Cancel"};
        int r = JOptionPane.showOptionDialog(this,
                "<html><div style='width:380px'>This file holds " + extras.list() + ", which EDX Quill can't keep.<br><br>It can put a copy of the original beside it first, named \u201c"
                        + stripExtension(file.getFileName().toString()).replace("&", "&amp;").replace("<", "&lt;") + " (original)\u201d.</div></html>",
                "Keep the original?", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        if (r == 1) {
            saveTo(chooseFile(false, file.resolveSibling(stripExtension(file.getFileName().toString()) + " (edited)" + kind.extension)));
            return false;
        }
        if (r != 0) return false;
        try {
            Path to = Formats.keepOriginal(file);
            SwingUtilities.invokeLater(() -> note("The original is kept as " + to.getFileName()));
        } catch (IOException e) {
            error("Couldn't copy the original, so nothing was saved", e);
            return false;
        }
        extras = io.github.edxx11.quill.io.WordExtras.NONE;
        notice.setVisible(false);
        return true;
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
        if (file == null && google != null) return toGoogle();   // it lives there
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
        if (extras.any()) {
            if (!minded()) return !dirty && !extras.any();   // true if it was saved under another name instead
        }
        return writeTo(file, kind);
    }

    boolean saveAs() {
        String base = file != null ? stripExtension(file.getFileName().toString())
                : suggested != null ? stripExtension(suggested.getFileName().toString()) : suggestName();
        Path dir = file != null ? file.toAbsolutePath().getParent() : suggested != null ? suggested.getParent() : null;
        String ext = rawJson ? ".json" : kind.writable ? kind.extension : ".docx";
        return saveTo(chooseFile(false, dir == null ? Path.of(base + ext) : dir.resolve(base + ext)));
    }

    /** Saves under a chosen name, which becomes the document's file. */
    private boolean saveTo(Path p) {
        if (p == null) return false;
        Formats.Kind k = kindFor(p);
        if (k == null) return false;
        boolean raw = k == Formats.Kind.JSON && rawJson;
        if (!confirmPlainText(k)) return false;
        if (file != null && extras.any() && sameFile(p, file) && !minded()) return false;
        boolean wasRaw = rawJson;
        rawJson = raw;
        if (writeTo(p, k)) {
            file = p;
            kind = k;
            if (google != null) GoogleLinks.put(p, google);
            extras = io.github.edxx11.quill.io.WordExtras.NONE;   // the file they were in is untouched
            notice.setVisible(false);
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
        if (n.endsWith(".docx") || n.endsWith(".odt") || n.endsWith(".txt") || n.endsWith(".json")) return Formats.Kind.byName(n);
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
            if (p.style() != Style.NORMAL || p.align() != Align.LEFT || !p.format().isDefault()) return true;
            for (var r : p.runs()) if (!r.marks().isEmpty() || r.link() != null || r.inline() != null || r.color() != null || r.highlight() != null || r.comment() != null) return true;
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
            Cloud.get().version(p, d);
            Cloud.get().saved(p, d, s -> SwingUtilities.invokeLater(() -> note(s)));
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
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        try {
            Formats.save(currentDoc(), p, k);
            state.setText("Exported " + p.getFileName());
            state.setForeground(Theme.CLEAR);
        } catch (IOException | RuntimeException e) {
            error("Couldn't export " + p.getFileName(), e);
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }

    /** Prints page for page as the PDF looks: the document's paper size and margins, page breaks, page numbers. */
    private void print() {
        java.awt.print.PrinterJob job = java.awt.print.PrinterJob.getPrinterJob();
        job.setJobName(displayName());
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        PageLayout pages;
        try {
            pages = PageLayout.of(currentDoc());
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
        java.awt.print.PageFormat pf = pages.pageFormat(job.defaultPage());
        java.awt.print.Book book = new java.awt.print.Book();
        book.append(pages.printable(), pf, pages.pageCount());
        job.setPageable(book);
        try {
            if (!job.printDialog()) return;
            job.print();
            state.setText("Sent " + pages.pageCount() + (pages.pageCount() == 1 ? " page" : " pages") + " to the printer");
            state.setForeground(Theme.CLEAR);
        } catch (PrinterException e) {
            error("Couldn't print", e);
        }
    }

    private void documentSettings() {
        Doc.Meta m = Dialogs.documentSettings(this, meta);
        if (m != null) m = m.withTracking(meta.tracking());
        if (m == null || m.equals(meta)) return;
        meta = m;
        dirty = true;
        updateTitle();
        restyle();
    }

    /** Asks about unsaved changes. True means go ahead (saved or discarded), false means stay. */
    boolean confirmClose() {
        if (!dirty) return true;
        bring();
        Object[] options = {"Save", "Don't save", "Cancel"};
        int r = JOptionPane.showOptionDialog(this, "Save the changes to \"" + displayName() + "\"?", Main.NAME,
                JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        if (r == 0) return save();
        return r == 1;
    }

    /** Closes this document, asking about unsaved work first. */
    void close() {
        if (confirmClose()) discard();
    }

    /** Closes this document without asking. */
    void discard() {
        EditorWindow w = window();
        if (w != null) w.remember();
        autosave.stop();
        layout.stop();
        java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("permanentFocusOwner", focus);
        pageMarks.close();
        marks.forEach(SpellMarks::close);
        recovery.clear();
        OPEN.remove(this);
        if (w != null) w.removed(this);
        if (OPEN.isEmpty()) QuillApp.lastWindowClosed();
    }

    // ------------------------------------------------------------------------------- tabs and windows

    private JMenuBar menuBar;
    private JCheckBoxMenuItem outlineItem;
    private JCheckBoxMenuItem toolbarItem;
    private final Map<Theme.Paper, JRadioButtonMenuItem> paperItems = new java.util.EnumMap<>(Theme.Paper.class);
    /** The paper and zoom this document is drawn with: the settings may have changed while another tab was in front. */
    private Theme.Paper drawnPaper;
    private float drawnZoom;

    /** The window this document is in, or null while it's being made or moved. */
    EditorWindow window() {
        return SwingUtilities.getWindowAncestor(this) instanceof EditorWindow w ? w : null;
    }

    JMenuBar menuBar() {
        return menuBar;
    }

    Path file() {
        return file;
    }

    boolean dirty() {
        return dirty;
    }

    /** Moves this document, with everything that's going on in it, to another window. */
    void hand(EditorWindow to, int at) {
        EditorWindow was = window();
        if (was == to) return;
        if (was != null) was.removed(this);
        to.add(this, at);
    }

    /** Shows this document: its tab, and its window in front. */
    void bring() {
        EditorWindow w = window();
        if (w == null) return;
        w.select(this);
        w.toFront();
        w.requestFocus();
    }

    /** Called as this tab comes to the front: catches up with what was changed from other tabs. */
    void shown() {
        outline.setVisible(settings.outline);
        toolbar.setVisible(settings.toolbar);
        outlineItem.setSelected(settings.outline);
        toolbarItem.setSelected(settings.toolbar);
        paperItems.get(settings.paper).setSelected(true);
        syncUpdateMenu();
        if (drawnPaper != settings.paper || Math.abs(drawnZoom - settings.zoom) > 0.001f) restyle();
        layout.restart();
        view().requestFocusInWindow();
    }

    private void error(String what, Exception e) {
        String msg = e.getMessage() == null ? e.toString() : e.getMessage();
        JOptionPane.showMessageDialog(this, what + ".\n\n" + msg, Main.NAME, JOptionPane.ERROR_MESSAGE);
    }

    /** The system's own file dialog (Explorer on Windows, GTK on Linux). */
    private Path chooseFile(boolean open, Path suggestion) {
        List<Path> l = chooseFiles(open, suggestion);
        return l.isEmpty() ? null : l.getFirst();
    }

    private List<Path> chooseFiles(boolean open, Path suggestion) {
        FileDialog fd = new FileDialog(window(), open ? "Open a document" : "Save as", open ? FileDialog.LOAD : FileDialog.SAVE);
        fd.setMultipleMode(open);
        if (open) {
            // Windows uses this as the file type filter; other systems use the filter below
            if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
                fd.setFile("*.docx;*.odt;*.ott;*.doc;*.dot;*.rtf;*.txt;*.json;*.rbicrate;*.gdoc;*.html;*.htm;*.md;*.zip");
            }
            fd.setFilenameFilter((dir, name) -> {
                String n = name.toLowerCase(Locale.ROOT);
                return n.endsWith(".docx") || n.endsWith(".odt") || n.endsWith(".ott") || n.endsWith(".fodt") || n.endsWith(".doc") || n.endsWith(".dot") || n.endsWith(".rtf") || n.endsWith(".txt")
                        || n.endsWith(".json") || n.endsWith(".rbicrate") || n.endsWith(".gdoc") || n.endsWith(".html") || n.endsWith(".htm") || n.endsWith(".zip") || n.endsWith(".md") || n.endsWith(".log");
            });
            if (suggestion != null) fd.setDirectory(suggestion.getParent().toString());
            else if (file != null && file.getParent() != null) fd.setDirectory(file.getParent().toString());
        } else if (suggestion != null) {
            if (suggestion.getParent() != null) fd.setDirectory(suggestion.getParent().toString());
            fd.setFile(suggestion.getFileName().toString());
        }
        fd.setVisible(true);
        if (open) return java.util.Arrays.stream(fd.getFiles()).map(File::toPath).toList();
        if (fd.getFile() == null) return List.of();
        Path p = new File(fd.getDirectory(), fd.getFile()).toPath();
        if (!p.getFileName().toString().contains(".")) p = p.resolveSibling(p.getFileName() + ".docx");
        return List.of(p);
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
