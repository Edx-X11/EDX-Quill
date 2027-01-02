package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Run;

import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.EventObject;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Things that sit in the text as one object: tables, page breaks, lines and the table of contents. Each is a Swing component placed in its own
 * paragraph; the editor asks it for its contents when saving.
 */
public final class Blocks {

    /** True while drawing pages for paper or PDF: on paper, a page break is a new page, not a dashed line. */
    static boolean printing;

    private Blocks() {
    }

    /** What the page is like right now, so blocks can match it. */
    public interface Restyle {
        void restyle(Theme.Paper paper, float zoom, int width);
    }

    // ------------------------------------------------------------------------------------- page break

    /** A labelled line across the text that shows where something starts. It doesn't print. */
    public abstract static class Marker extends JComponent implements Restyle {
        private Theme.Paper paper = Theme.Paper.NIGHT;
        private float zoom = 1f;

        Marker(Theme.Paper paper, float zoom, int width, String tip) {
            setOpaque(false);
            setFocusable(false);
            setToolTipText(tip);
            restyle(paper, zoom, width);
        }

        abstract String label();

        @Override
        public void restyle(Theme.Paper paper, float zoom, int width) {
            this.paper = paper;
            this.zoom = zoom;
            Dimension d = new Dimension(Math.max(40, width - 2), Math.round(26 * zoom));
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            setAlignmentY(0.8f);
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (printing) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int mid = getHeight() / 2;
            g2.setColor(paper.rule);
            g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{5f, 4f}, 0f));
            String label = label();
            g2.setFont(Theme.ui(Font.PLAIN, 11 * zoom));
            int tw = g2.getFontMetrics().stringWidth(label) + 16;
            int cx = getWidth() / 2;
            g2.drawLine(0, mid, cx - tw / 2, mid);
            g2.drawLine(cx + tw / 2, mid, getWidth(), mid);
            g2.setColor(paper.faint);
            g2.drawString(label, cx - tw / 2 + 8, mid + g2.getFontMetrics().getAscent() / 2 - 1);
            g2.dispose();
        }
    }

    public static final class PageBreak extends Marker {
        public PageBreak(Theme.Paper paper, float zoom, int width) {
            super(paper, zoom, width, "Page break: what follows starts on a new page. Delete it like a character.");
        }

        @Override
        String label() {
            return "Page break";
        }
    }

    public static final class ColumnBreak extends Marker {
        public ColumnBreak(Theme.Paper paper, float zoom, int width) {
            super(paper, zoom, width, "Column break: what follows starts at the top of the next column. Delete it like a character.");
        }

        @Override
        String label() {
            return "Column break";
        }
    }

    /** Where the number of columns changes. */
    public static final class Columns extends Marker {
        private final Block.Columns columns;

        public Columns(Block.Columns columns, Theme.Paper paper, float zoom, int width) {
            super(paper, zoom, width, columns.count() == 1 ? "From here the text goes across the page again. Double-click to change it."
                    : "From here the text is in columns. Here they're one under another; View \u2192 Page preview shows them side by side. Double-click to change it.");
            this.columns = columns;
        }

        public Block.Columns columns() {
            return columns;
        }

        @Override
        String label() {
            return new String[]{"One column", "Two columns, side by side on paper", "Three columns, side by side on paper", "Four columns, side by side on paper"}[columns.count() - 1];
        }
    }

    // ------------------------------------------------------------------------------------------ line

    /** A line across the page. */
    public static final class Rule extends JComponent implements Restyle {
        private Theme.Paper paper;

        public Rule(Theme.Paper paper, float zoom, int width) {
            setFocusable(false);
            restyle(paper, zoom, width);
        }

        @Override
        public void restyle(Theme.Paper paper, float zoom, int width) {
            this.paper = paper;
            fix(this, new Dimension(Math.max(40, width - 2), Math.round(18 * zoom)), 0.8f);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(paper.faint);
            g.fillRect(0, getHeight() / 2, getWidth(), 1);
        }
    }

    private static void fix(JComponent c, Dimension d, float alignY) {
        c.setPreferredSize(d);
        c.setMinimumSize(d);
        c.setMaximumSize(d);
        c.setAlignmentY(alignY);
        c.revalidate();
        c.repaint();
    }

    // -------------------------------------------------------------------------------- table of contents

    /** The document's headings with their page numbers. It keeps itself up to date; a click goes to the heading. */
    public static final class Contents extends JComponent implements Restyle {
        private final QuillDocument doc;
        private Theme.Paper paper;
        private float zoom;
        private int width;

        /** One line of the table. */
        record Row(int offset, String text, int level) {
        }

        private List<Row> rows = List.of();

        Contents(QuillDocument doc, Theme.Paper paper, float zoom, int width) {
            this.doc = doc;
            setFocusable(false);
            setToolTipText("Table of contents, made from the headings. Click a line to go there.");
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    int i = (e.getY() - rowHeight() - 4) / rowHeight();
                    var text = (javax.swing.text.JTextComponent) SwingUtilities.getAncestorOfClass(javax.swing.text.JTextComponent.class, Contents.this);
                    if (text == null || i < 0 || i >= rows.size() || e.getY() < rowHeight() + 4) return;
                    text.setCaretPosition(Math.min(rows.get(i).offset(), text.getDocument().getLength()));
                    text.requestFocusInWindow();
                }
            });
            restyle(paper, zoom, width);
        }

        /** Reads the headings again. */
        void refresh() {
            List<Row> now = new ArrayList<>();
            for (var h : doc.headings()) now.add(new Row(h.getStartOffset(), doc.textOf(h), Look.styleOf(h.getAttributes()).outlineLevel()));
            boolean sized = now.size() != rows.size() || !isPreferredSizeSet();
            rows = now;
            if (sized) fix(this, new Dimension(Math.max(80, width - 4), rowHeight() * (Math.max(1, rows.size()) + 1) + 8), 0.85f);
            else repaint();
        }

        private int rowHeight() {
            return Math.round(Look.px(Look.BASE_SIZE * 1.55f, zoom));
        }

        @Override
        public void restyle(Theme.Paper paper, float zoom, int width) {
            this.paper = paper;
            this.zoom = zoom;
            this.width = width;
            setPreferredSize(null);
            refresh();
        }

        /** The lines, for a PDF's text: text and its top, in this component. */
        List<PageLayout.Line> lines() {
            List<PageLayout.Line> out = new ArrayList<>();
            int h = rowHeight();
            for (int i = 0; i < rows.size(); i++) {
                out.add(new PageLayout.Line(rows.get(i).text() + " " + doc.pageOf(rows.get(i).offset()), new java.awt.geom.Rectangle2D.Double(0, 4 + h * (i + 1), getWidth(), h)));
            }
            return out;
        }

        /** Where each line's heading is in the text. */
        List<Integer> targets() {
            return rows.stream().map(Row::offset).toList();
        }

        List<Integer> cuts() {
            List<Integer> out = new ArrayList<>();
            for (int i = 1; i <= rows.size(); i++) out.add(4 + rowHeight() * (i + 1));
            return out;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int h = rowHeight();
            g2.setFont(new Font(Theme.HEADING_FONT, Font.BOLD, 1).deriveFont(Look.px(13f, zoom)));
            g2.setColor(paper.heading);
            g2.drawString("Contents", 0, 4 + g2.getFontMetrics().getAscent());
            Font body = new Font(Theme.BODY_FONT, Font.PLAIN, 1).deriveFont(Look.px(Look.BASE_SIZE, zoom));
            g2.setFont(body);
            var fm = g2.getFontMetrics();
            if (rows.isEmpty()) {
                g2.setColor(paper.faint);
                g2.drawString("Headings you add show up here.", 0, 4 + h + fm.getAscent());
            }
            for (int i = 0; i < rows.size(); i++) {
                Row r = rows.get(i);
                int y = 4 + h * (i + 1) + fm.getAscent();
                int x = Math.round(Look.px(14f, zoom)) * (r.level() - 1);
                String no = String.valueOf(doc.pageOf(r.offset()));
                int nw = fm.stringWidth(no);
                String t = r.text();
                int room = getWidth() - x - nw - fm.charWidth('.') * 4;
                while (t.length() > 2 && fm.stringWidth(t) > room) t = t.substring(0, t.length() - 2).stripTrailing() + "…";
                g2.setColor(paper.text);
                g2.drawString(t, x, y);
                g2.drawString(no, getWidth() - nw, y);
                g2.setColor(paper.faint);
                int dot = Math.max(2, fm.charWidth('.') + Math.round(2 * zoom));
                if (g2 instanceof PdfGraphics pdf) pdf.shapesOnly(true);
                for (int dx = getWidth() - nw - dot * 2; dx > x + fm.stringWidth(t) + dot; dx -= dot) g2.drawString(".", dx, y);
                if (g2 instanceof PdfGraphics pdf) pdf.shapesOnly(false);
            }
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------------------------------ table

    /**
     * An editable table. Each cell holds paragraphs with all their formatting: the cell being edited is a small
     * editor of its own, and the others are drawn by one that's lent from cell to cell.
     */
    public static final class Table extends JComponent implements Restyle {
        private static final int PAD_X = 6;
        private static final int PAD_Y = 3;

        private final DefaultTableModel model;
        private final JTable grid;
        private final Runnable onChange;
        private final EditorPane painter = cellPane();
        private final EditorPane typing = cellPane();
        private final Map<Object, int[]> heights = new IdentityHashMap<>();
        private boolean header;
        /** Column shares of the width, or empty for equal columns. */
        private List<Float> widths = List.of();
        private List<List<String>> fills = List.of();
        private List<Block.Table.Merge> merges = List.of();
        private Theme.Paper paper = Theme.Paper.NIGHT;
        private float zoom = 1f;
        private int width = 600;
        /** The table as it was after the last recorded change, for undo. */
        private Block.Table recorded;
        private boolean quiet;

        public Table(Block.Table table, Theme.Paper paper, float zoom, int width, Runnable onChange) {
            this.onChange = onChange;
            this.paper = paper;
            this.zoom = zoom;
            this.width = width;
            model = new DefaultTableModel(0, 1);
            grid = new Grid(model);
            grid.setTableHeader(null);
            grid.setCellSelectionEnabled(true);
            grid.setSelectionMode(ListSelectionModel.SINGLE_INTERVAL_SELECTION);
            grid.setShowGrid(true);
            grid.setIntercellSpacing(new Dimension(1, 1));
            grid.setSurrendersFocusOnKeystroke(true);
            // (the window ends typing when the page gets the focus; the toolbar's boxes may borrow it meanwhile)
            grid.setDefaultRenderer(Object.class, new CellPainter());
            grid.setDefaultEditor(Object.class, new CellTyping());
            bind(grid, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "quill.leaveTable", this::leave);
            bind(grid, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "quill.emptyCells", this::emptySelected);
            setLayout(new BorderLayout());
            add(grid, BorderLayout.CENTER);
            setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
            setOpaque(false);
            grid.setComponentPopupMenu(menu());
            Mouse mouse = new Mouse();
            grid.addMouseListener(mouse);
            grid.addMouseMotionListener(mouse);
            put(table);
            recorded = snapshot();
        }

        private static EditorPane cellPane() {
            EditorPane p = new EditorPane(new QuillDocument(Theme.Paper.WHITE, 1f, 100).asCell());
            p.setBorder(BorderFactory.createEmptyBorder(PAD_Y, PAD_X, PAD_Y, PAD_X));
            p.setOpaque(true);
            return p;
        }

        private static void bind(JComponent c, int when, KeyStroke key, String name, Runnable r) {
            c.getInputMap(when).put(key, name);
            c.getActionMap().put(name, EditorPane.action(r));
        }

        /** The merged cell covering a place, or null. */
        private Block.Table.Merge mergeAt(int r, int c) {
            for (Block.Table.Merge m : merges) if (m.covers(r, c)) return m;
            return null;
        }

        private boolean covered(int r, int c) {
            Block.Table.Merge m = mergeAt(r, c);
            return m != null && !m.starts(r, c);
        }

        /** JTable knows nothing of merged cells: this one draws them, and takes every place in one for its first. */
        private final class Grid extends JTable {
            Grid(DefaultTableModel m) {
                super(m);
            }

            @Override
            public boolean isCellEditable(int r, int c) {
                return !covered(r, c);
            }

            private Block.Table.Merge over(java.awt.Point p) {
                int r = super.rowAtPoint(p);
                int c = super.columnAtPoint(p);
                return merges == null || r < 0 || c < 0 ? null : mergeAt(r, c);
            }

            @Override
            public int rowAtPoint(java.awt.Point p) {
                Block.Table.Merge m = over(p);
                return m == null ? super.rowAtPoint(p) : m.row();
            }

            @Override
            public int columnAtPoint(java.awt.Point p) {
                Block.Table.Merge m = over(p);
                return m == null ? super.columnAtPoint(p) : m.col();
            }

            @Override
            public java.awt.Rectangle getCellRect(int r, int c, boolean spacing) {
                Block.Table.Merge m = merges == null ? null : mergeAt(r, c);
                return m != null && m.starts(r, c) ? whole(m, spacing) : super.getCellRect(r, c, spacing);
            }

            private java.awt.Rectangle whole(Block.Table.Merge m, boolean spacing) {
                return super.getCellRect(m.row(), m.col(), spacing).union(super.getCellRect(m.row() + m.rows() - 1, m.col() + m.cols() - 1, spacing));
            }

            /** The arrow keys step over a merged cell rather than into what it hides. */
            @Override
            public void changeSelection(int r, int c, boolean toggle, boolean extend) {
                Block.Table.Merge m = extend || merges == null ? null : mergeAt(r, c);
                if (m != null && !m.starts(r, c)) {
                    int fromR = getSelectionModel().getLeadSelectionIndex();
                    int fromC = getColumnModel().getSelectionModel().getLeadSelectionIndex();
                    boolean out = m.covers(fromR, fromC);
                    int toC = out && c > fromC ? m.col() + m.cols() : m.col();
                    int toR = out && r > fromR ? m.row() + m.rows() : m.row();
                    if (toC < getColumnCount() && toR < getRowCount()) {
                        Block.Table.Merge n = mergeAt(toR, toC);
                        r = n == null ? toR : n.row();
                        c = n == null ? toC : n.col();
                    } else {
                        r = m.row();
                        c = m.col();
                    }
                }
                super.changeSelection(r, c, toggle, extend);
            }

            /** While the plain grid is drawn: Swing would otherwise squeeze the editor into one column of a merged cell. */
            private boolean drawing;

            @Override
            public boolean isEditing() {
                return super.isEditing() && !(drawing && mergeAt(getEditingRow(), getEditingColumn()) != null);
            }

            @Override
            protected void paintComponent(java.awt.Graphics g) {
                drawing = true;
                try {
                    super.paintComponent(g);
                } finally {
                    drawing = false;
                }
                for (Block.Table.Merge m : merges) {
                    java.awt.Rectangle a = whole(m, true);
                    if (!g.hitClip(a.x, a.y, a.width, a.height)) continue;
                    g.setColor(background(m.row(), m.col()));
                    g.fillRect(a.x, a.y, a.width, a.height);
                    g.setColor(getGridColor());
                    g.drawLine(a.x, a.y + a.height - 1, a.x + a.width - 1, a.y + a.height - 1);
                    g.drawLine(a.x + a.width - 1, a.y, a.x + a.width - 1, a.y + a.height - 1);
                    if (isEditing() && m.starts(getEditingRow(), getEditingColumn())) continue;   // the editor shows it
                    java.awt.Rectangle in = whole(m, false);
                    boolean chosen = false;
                    for (int r = m.row(); r < m.row() + m.rows(); r++) for (int c = m.col(); c < m.col() + m.cols(); c++) chosen |= isCellSelected(r, c);
                    Component cell = getDefaultRenderer(Object.class).getTableCellRendererComponent(this, getValueAt(m.row(), m.col()), chosen && !isPaintingForPrint(), false, m.row(), m.col());
                    SwingUtilities.paintComponent(g, cell, rendererHome, in);
                }
            }
        }

        private final javax.swing.CellRendererPane rendererHome = new javax.swing.CellRendererPane();

        // -------------------------------------------------------------------------------- contents

        private void put(Block.Table t) {
            quiet = true;
            try {
                if (grid.isEditing()) grid.removeEditor();
                int cols = Math.max(1, t.columns());
                model.setRowCount(0);
                model.setColumnCount(cols);
                for (var row : t.rows()) {
                    Object[] values = new Object[cols];
                    for (int c = 0; c < cols; c++) values[c] = c < row.size() ? row.get(c) : blank();
                    model.addRow(values);
                }
                if (model.getRowCount() == 0) model.addRow(blankRow(cols));
                header = t.header();
                widths = t.widths();
                fills = t.fills();
                merges = t.merges();
            } finally {
                quiet = false;
            }
            restyle(paper, zoom, width);
        }

        private static List<Block.Para> blank() {
            // a new list each time: heights are remembered by identity
            return new ArrayList<>(List.of(Block.Para.of("")));
        }

        private static Object[] blankRow(int cols) {
            Object[] r = new Object[cols];
            for (int c = 0; c < cols; c++) r[c] = blank();
            return r;
        }

        @SuppressWarnings("unchecked")
        List<Block.Para> cell(int r, int c) {
            Object v = model.getValueAt(r, c);
            return v instanceof List<?> l ? (List<Block.Para>) l : List.of(Block.Para.of(v == null ? "" : v.toString()));
        }

        String cellText(int r, int c) {
            return Block.Table.cellText(cell(r, c));
        }

        private Block.Table snapshot() {
            List<List<List<Block.Para>>> rows = new ArrayList<>();
            for (int r = 0; r < model.getRowCount(); r++) {
                List<List<Block.Para>> row = new ArrayList<>();
                for (int c = 0; c < model.getColumnCount(); c++) row.add(cell(r, c));
                rows.add(row);
            }
            return new Block.Table(rows, header, widths, fills, merges);
        }

        /** The table as it is now, with anything still being typed. */
        public Block.Table toBlock() {
            if (grid.isEditing()) {
                int r = grid.getEditingRow();
                int c = grid.getEditingColumn();
                if (r >= 0 && c >= 0 && r < model.getRowCount() && c < model.getColumnCount()) {
                    quiet = true;
                    model.setValueAt(typed(), r, c);
                    quiet = false;
                }
            }
            return snapshot();
        }

        private List<Block.Para> typed() {
            List<Block.Para> out = new ArrayList<>();
            for (Block b : typing.quillDocument().toDoc(null).body()) {
                if (b instanceof Block.Para p) out.add(p);
                else if (b instanceof Block.Table t) {
                    for (var row : t.rows()) for (var cell : row) out.addAll(cell);   // a table pasted into a cell: its text
                }
            }
            if (out.isEmpty()) out.add(Block.Para.of(""));
            return out;
        }

        /** Something changed: fit the rows, mark the document edited, and let the text's undo take it back. */
        private void changed() {
            restyle(paper, zoom, width);
            Block.Table before = recorded;
            Block.Table after = snapshot();
            if (after.equals(before)) return;
            recorded = after;
            onChange.run();
            if (host() instanceof EditorPane text) text.recordTableEdit(this, before, after);
        }

        /** Puts back an earlier state (undo and redo). */
        void restore(Block.Table t) {
            put(t);
            recorded = snapshot();
            onChange.run();
        }

        /** Accepts or rejects every tracked change in the cells. */
        void settle(boolean accept) {
            stopEditing();
            Block.Table now = snapshot();
            Block.Table then = (Block.Table) new Doc(null, List.of(now)).settled(accept).body().getFirst();
            if (then.equals(now)) return;
            put(then);
            changed();
        }

        /** Adds the cells with tracked changes in them, one for each. */
        void changes(int at, List<QuillDocument.Found> out) {
            for (int r = 0; r < model.getRowCount(); r++) {
                for (int c = 0; c < model.getColumnCount(); c++) {
                    List<io.github.edxx11.quill.model.Change> l = new Doc(null, new ArrayList<>(cell(r, c))).changes();
                    if (!l.isEmpty()) out.add(new QuillDocument.Found(at, at + 1, l.getFirst(), this, r, c));
                }
            }
        }

        private Component host() {
            return SwingUtilities.getAncestorOfClass(EditorPane.class, this);
        }

        private void leave() {
            stopEditing();
            grid.clearSelection();
            Component text = host();
            if (text != null) text.requestFocusInWindow();
        }

        // ------------------------------------------------------------------------- rows and columns

        private JPopupMenu menu() {
            JPopupMenu m = new JPopupMenu();
            m.add(item("Insert row above", () -> insertRow(selRow())));
            m.add(item("Insert row below", () -> insertRow(selRow() + 1)));
            m.add(item("Insert column left", () -> insertColumn(selCol())));
            m.add(item("Insert column right", () -> insertColumn(selCol() + 1)));
            m.addSeparator();
            m.add(item("Delete row", () -> deleteRow(selRow())));
            m.add(item("Delete column", () -> deleteColumn(selCol())));
            m.add(item("Delete table", this::deleteTable));
            m.addSeparator();
            JMenuItem merge = item("Merge cells", this::mergeSelected);
            JMenuItem split = item("Split cell", this::splitSelected);
            m.add(merge);
            m.add(split);
            m.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                    merge.setEnabled(canMerge());
                    split.setEnabled(canSplit());
                }

                @Override
                public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
                }

                @Override
                public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
                }
            });
            m.addSeparator();
            m.add(item("Heading row on or off", () -> setHeader(!header)));
            m.add(item("Cell colour…", () -> {
                String c = ColorPicker.ask(this, "Cell colour", selectedFill(), true);
                if (c != null) fillSelected(c.isEmpty() ? null : c);
            }));
            m.add(item("Make columns the same width", () -> setWidths(List.of())));
            m.addSeparator();
            m.add(item("Sort rows A to Z by this column", () -> sort(selCol(), false)));
            m.add(item("Sort rows Z to A by this column", () -> sort(selCol(), true)));
            return m;
        }

        private static JMenuItem item(String label, Runnable r) {
            JMenuItem i = new JMenuItem(label);
            i.addActionListener(e -> r.run());
            return i;
        }

        private int selRow() {
            return Math.max(0, grid.getSelectedRow());
        }

        private int selCol() {
            return Math.max(0, grid.getSelectedColumn());
        }

        void stopEditing() {
            if (grid.isEditing()) grid.getCellEditor().stopCellEditing();
        }

        void insertRow(int at) {
            stopEditing();
            int pos = Math.max(0, Math.min(at, model.getRowCount()));
            model.insertRow(pos, blankRow(model.getColumnCount()));
            List<List<String>> f = grownFills(model.getRowCount() - 1, model.getColumnCount());
            f.add(pos, blankFills(model.getColumnCount()));
            fills = f;
            merges = merges.stream().map(m -> m.row() >= pos ? new Block.Table.Merge(m.row() + 1, m.col(), m.rows(), m.cols())
                    : pos < m.row() + m.rows() ? new Block.Table.Merge(m.row(), m.col(), m.rows() + 1, m.cols()) : m).toList();
            changed();
        }

        void deleteRow(int at) {
            stopEditing();
            if (model.getRowCount() > 1 && at >= 0 && at < model.getRowCount()) {
                for (Block.Table.Merge m : merges) if (m.row() == at && m.rows() > 1) model.setValueAt(cell(at, m.col()), at + 1, m.col());   // its words stay
                merges = merges.stream().map(m -> at < m.row() ? new Block.Table.Merge(m.row() - 1, m.col(), m.rows(), m.cols())
                        : at < m.row() + m.rows() ? new Block.Table.Merge(m.row(), m.col(), m.rows() - 1, m.cols()) : m).filter(m -> m.rows() * m.cols() > 1).toList();
                model.removeRow(at);
                List<List<String>> f = grownFills(model.getRowCount() + 1, model.getColumnCount());
                f.remove(at);
                fills = f;
                changed();
            }
        }

        void insertColumn(int at) {
            stopEditing();
            int cols = model.getColumnCount();
            int pos = Math.max(0, Math.min(at, cols));
            List<List<String>> f = grownFills();
            f.forEach(r -> r.add(pos, ""));
            List<Float> w = new ArrayList<>(widths);
            if (!w.isEmpty()) w.add(pos, 1f / (cols + 1));
            columns(cols + 1, c -> c == pos ? -1 : c > pos ? c - 1 : c, w, f, merges.stream().map(m -> m.col() >= pos ? new Block.Table.Merge(m.row(), m.col() + 1, m.rows(), m.cols())
                    : pos < m.col() + m.cols() ? new Block.Table.Merge(m.row(), m.col(), m.rows(), m.cols() + 1) : m).toList());
        }

        void deleteColumn(int at) {
            stopEditing();
            int cols = model.getColumnCount();
            if (cols <= 1 || at < 0 || at >= cols) return;
            List<List<String>> f = grownFills();
            f.forEach(r -> r.remove(at));
            List<Float> w = new ArrayList<>(widths);
            if (!w.isEmpty()) w.remove(at);
            quiet = true;
            for (Block.Table.Merge m : merges) if (m.col() == at && m.cols() > 1) model.setValueAt(cell(m.row(), at), m.row(), at + 1);
            quiet = false;
            columns(cols - 1, c -> c >= at ? c + 1 : c, w, f, merges.stream().map(m -> at < m.col() ? new Block.Table.Merge(m.row(), m.col() - 1, m.rows(), m.cols())
                    : at < m.col() + m.cols() ? new Block.Table.Merge(m.row(), m.col(), m.rows(), m.cols() - 1) : m).filter(m -> m.rows() * m.cols() > 1).toList());
        }

        /** Rebuilds with {@code n} columns, each taken from an old one (or blank for -1). */
        private void columns(int n, java.util.function.IntUnaryOperator from, List<Float> w, List<List<String>> f, List<Block.Table.Merge> joined) {
            Block.Table t = snapshot();
            List<List<List<Block.Para>>> rows = new ArrayList<>();
            for (var row : t.rows()) {
                List<List<Block.Para>> r = new ArrayList<>();
                for (int c = 0; c < n; c++) {
                    int k = from.applyAsInt(c);
                    r.add(k < 0 ? blank() : row.get(k));
                }
                rows.add(r);
            }
            put(new Block.Table(rows, header, w, f, joined));
            changed();
        }

        /** The selected cells, grown to take in the whole of any merged cell they touch. */
        private Block.Table.Merge chosen() {
            int[] rs = grid.getSelectedRows();
            int[] cs = grid.getSelectedColumns();
            if (rs.length == 0 || cs.length == 0) return null;
            int top = rs[0];
            int left = cs[0];
            int bottom = rs[rs.length - 1];
            int right = cs[cs.length - 1];
            for (boolean grew = true; grew; ) {
                grew = false;
                for (Block.Table.Merge m : merges) {
                    int b = m.row() + m.rows() - 1;
                    int r = m.col() + m.cols() - 1;
                    if (m.row() > bottom || b < top || m.col() > right || r < left) continue;
                    if (m.row() >= top && b <= bottom && m.col() >= left && r <= right) continue;
                    top = Math.min(top, m.row());
                    left = Math.min(left, m.col());
                    bottom = Math.max(bottom, b);
                    right = Math.max(right, r);
                    grew = true;
                }
            }
            return new Block.Table.Merge(top, left, bottom - top + 1, right - left + 1);
        }

        boolean canMerge() {
            Block.Table.Merge m = chosen();
            return m != null && m.rows() * m.cols() > 1 && !merges.contains(m);
        }

        boolean canSplit() {
            Block.Table.Merge m = chosen();
            return m != null && merges.stream().anyMatch(x -> m.covers(x.row(), x.col()));
        }

        /** Joins the selected cells into one that holds all their words. */
        void mergeSelected() {
            stopEditing();
            Block.Table.Merge m = chosen();
            if (m == null || m.rows() * m.cols() < 2) return;
            List<Block.Para> all = new ArrayList<>();
            quiet = true;
            for (int r = m.row(); r < m.row() + m.rows(); r++) {
                for (int c = m.col(); c < m.col() + m.cols(); c++) {
                    boolean words = cell(r, c).stream().anyMatch(p -> !p.runs().isEmpty());
                    if (words) all.addAll(cell(r, c));
                    model.setValueAt(blank(), r, c);
                }
            }
            if (!all.isEmpty()) model.setValueAt(all, m.row(), m.col());
            quiet = false;
            List<Block.Table.Merge> l = new ArrayList<>(merges);
            l.removeIf(x -> m.covers(x.row(), x.col()));
            l.add(m);
            merges = List.copyOf(l);
            changed();
            grid.changeSelection(m.row(), m.col(), false, false);
        }

        /** Takes the selected merged cells apart. The words stay in the first. */
        void splitSelected() {
            stopEditing();
            Block.Table.Merge m = chosen();
            if (m == null) return;
            List<List<String>> f = grownFills();
            for (Block.Table.Merge x : merges) {
                if (!m.covers(x.row(), x.col())) continue;
                for (int r = x.row(); r < x.row() + x.rows(); r++) for (int c = x.col(); c < x.col() + x.cols(); c++) f.get(r).set(c, f.get(x.row()).get(x.col()));
            }
            fills = f;
            merges = merges.stream().filter(x -> !m.covers(x.row(), x.col())).toList();
            changed();
        }

        private void deleteTable() {
            stopEditing();
            if (host() instanceof EditorPane text) text.removeBlock(this);
        }

        void setHeader(boolean on) {
            stopEditing();
            header = on;
            changed();
        }

        private void setWidths(List<Float> w) {
            widths = w;
            changed();
        }

        /** Sorts the rows below a heading row: by number if both cells are numbers, else by letters. */
        void sort(int col, boolean down) {
            stopEditing();
            if (merges.stream().anyMatch(m -> m.rows() > 1 && m.row() + m.rows() > (header ? 1 : 0))) {
                javax.swing.JOptionPane.showMessageDialog(this, "Some cells here are joined across rows, so the rows can't be sorted.\nSplit those cells first.", "Can't sort this table", javax.swing.JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            Block.Table t = snapshot();
            List<Integer> order = new ArrayList<>();
            for (int r = header ? 1 : 0; r < t.rows().size(); r++) order.add(r);
            java.text.Collator letters = java.text.Collator.getInstance();
            order.sort((a, b) -> {
                String x = Block.Table.cellText(t.rows().get(a).get(col)).strip();
                String y = Block.Table.cellText(t.rows().get(b).get(col)).strip();
                if (x.isEmpty() || y.isEmpty()) return x.isEmpty() == y.isEmpty() ? 0 : x.isEmpty() ? 1 : -1;   // blanks last
                Double nx = number(x);
                Double ny = number(y);
                // numbers before words, so mixed columns still have one clear order
                int d = nx != null && ny != null ? nx.compareTo(ny) : nx != null ? -1 : ny != null ? 1 : letters.compare(x, y);
                return down ? -d : d;
            });
            if (header) order.addFirst(0);
            List<List<List<Block.Para>>> rows = new ArrayList<>();
            List<List<String>> old = grownFills();
            List<List<String>> f = new ArrayList<>();
            for (int r : order) {
                rows.add(t.rows().get(r));
                f.add(old.get(r));
            }
            List<Block.Table.Merge> moved = merges.stream().map(m -> new Block.Table.Merge(order.indexOf(m.row()), m.col(), 1, m.cols())).toList();
            put(new Block.Table(rows, header, widths, f, moved));
            changed();
        }

        /** 1,234.5 and 1.234,5 and 1,5: with or without a sign for money or per cent. Null if it isn't a number. */
        static Double number(String s) {
            String n = s.replaceAll("[\\s\\u00A0\\u202F]", "").replace('−', '-').replaceAll("^(-?)[£$€]", "$1").replaceAll("[€%]$", "");
            if (!n.matches("-?[0-9.,]*[0-9]")) return null;
            if (n.matches("-?\\d{1,3}(,\\d{3})+(\\.\\d+)?")) n = n.replace(",", "");
            else if (n.matches("-?\\d{1,3}(\\.\\d{3})+,\\d+|-?\\d{1,3}(\\.\\d{3}){2,}")) n = n.replace(".", "").replace(',', '.');
            else n = n.replace(',', '.');
            try {
                return Double.valueOf(n);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        // ------------------------------------------------------------------------- cell colours

        private static List<String> blankFills(int cols) {
            return new ArrayList<>(java.util.Collections.nCopies(cols, ""));
        }

        private List<List<String>> grownFills() {
            return grownFills(model.getRowCount(), model.getColumnCount());
        }

        /** The cell colours as a full grid that can be changed. */
        private List<List<String>> grownFills(int rows, int cols) {
            List<List<String>> out = new ArrayList<>();
            for (int r = 0; r < rows; r++) {
                List<String> row = blankFills(cols);
                for (int c = 0; c < cols; c++) if (r < fills.size() && c < fills.get(r).size()) row.set(c, fills.get(r).get(c));
                out.add(row);
            }
            return out;
        }

        private String selectedFill() {
            int r = selRow();
            int c = selCol();
            return r < fills.size() && c < fills.get(r).size() && !fills.get(r).get(c).isEmpty() ? fills.get(r).get(c) : null;
        }

        void fillSelected(String color) {
            int[] rows = grid.getSelectedRows();
            int[] cols = grid.getSelectedColumns();
            stopEditing();
            List<List<String>> f = grownFills();
            for (int r : rows) for (int c : cols) f.get(r).set(c, color == null ? "" : color);
            fills = f;
            changed();
        }

        /** The colour behind a cell as it shows on the paper. */
        private Color background(int r, int c) {
            String f = r < fills.size() && c < fills.get(r).size() ? Run.hex(fills.get(r).get(c)) : null;
            if (f != null) return Look.behind(Look.rgb(f), paper);
            return header && r == 0 ? paper.codeBackground : paper.page;
        }

        // ------------------------------------------------------------------------ formatting cells

        /** The editor in the cell being typed in, or null. */
        int editingRow() {
            return grid.getEditingRow();
        }

        int editingColumn() {
            return grid.getEditingColumn();
        }

        /** Where the table is in the text, or -1. */
        int place() {
            if (host() instanceof EditorPane page) {
                var root = page.getDocument().getDefaultRootElement();
                for (int i = 0; i < root.getElementCount(); i++) if (QuillDocument.blockOf(root.getElement(i)) == this) return root.getElement(i).getStartOffset();
            }
            return -1;
        }

        EditorPane editing() {
            return grid.isEditing() ? typing : null;
        }

        EditorPane typingPane() {
            return typing;
        }

        boolean hasSelection() {
            return grid.getSelectedRowCount() > 0 && grid.getSelectedColumnCount() > 0;
        }

        /** Formats whole selected cells: each is loaded, selected, changed and put back. */
        void formatSelected(java.util.function.Consumer<EditorPane> op) {
            int[] rows = grid.getSelectedRows();
            int[] cols = grid.getSelectedColumns();
            stopEditing();
            quiet = true;
            try {
                for (int r : rows) {
                    for (int c : cols) {
                        if (covered(r, c)) continue;
                        load(typing, r, c);
                        typing.selectAll();
                        op.accept(typing);
                        model.setValueAt(typed(), r, c);
                    }
                }
            } finally {
                quiet = false;
            }
            changed();
        }

        private void emptySelected() {
            if (grid.isEditing()) return;
            for (int r : grid.getSelectedRows()) for (int c : grid.getSelectedColumns()) model.setValueAt(blank(), r, c);
            changed();
        }

        public int rows() {
            return model.getRowCount();
        }

        public int columns() {
            return model.getColumnCount();
        }

        JTable grid() {
            return grid;
        }

        public String plainText() {
            StringBuilder sb = new StringBuilder();
            for (int r = 0; r < model.getRowCount(); r++) {
                for (int c = 0; c < model.getColumnCount(); c++) {
                    if (c > 0) sb.append('\t');
                    sb.append(cellText(r, c));
                }
                sb.append('\n');
            }
            return sb.toString();
        }

        // ------------------------------------------------------------------------------ appearance

        @Override
        public void restyle(Theme.Paper paper, float zoom, int width) {
            boolean look = paper != this.paper || zoom != this.zoom || width != this.width;
            // a long table is slow to measure: only what changed is measured again
            if (paper != this.paper || zoom != this.zoom || heights.size() > 3 * model.getRowCount() * model.getColumnCount()) heights.clear();
            this.paper = paper;
            this.zoom = zoom;
            this.width = width;
            if (look && grid.isEditing()) stopEditing();
            grid.setBackground(paper.page);
            grid.setForeground(paper.text);
            grid.setGridColor(paper.rule);
            grid.setSelectionBackground(Icons.withAlpha(Theme.DEEP_ROSE, 70));
            grid.setSelectionForeground(paper.text);
            // the grid draws each cell's right and bottom edge; the border adds the top and left
            grid.setBorder(BorderFactory.createMatteBorder(1, 1, 0, 0, paper.rule));
            grid.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            int cols = grid.getColumnCount();
            int w = Math.max(80, width - 4) - 1;
            int used = 0;
            for (int c = 0; c < cols; c++) {
                float share = widths.size() == cols ? widths.get(c) : 1f / cols;
                int cw = c == cols - 1 ? Math.max(12, w - used) : Math.max(12, Math.round(w * share));
                used += cw;
                var col = grid.getColumnModel().getColumn(c);
                col.setMinWidth(8);
                col.setPreferredWidth(cw);
                col.setWidth(cw);
            }
            fitRows();
        }

        private void fitRows() {
            int total = 1;
            for (int r = 0; r < grid.getRowCount(); r++) {
                int h = Math.round(Look.px(Look.BASE_SIZE * 1.9f, zoom));
                for (int c = 0; c < grid.getColumnCount(); c++) {
                    Block.Table.Merge m = mergeAt(r, c);
                    if (m == null || m.rows() == 1 && m.starts(r, c)) h = Math.max(h, height(r, c));
                    // a cell down several rows: the last one takes up whatever the others don't
                    if (m != null && m.rows() > 1 && r == m.row() + m.rows() - 1 && c == m.col()) {
                        int above = 0;
                        for (int k = m.row(); k < r; k++) above += grid.getRowHeight(k);
                        h = Math.max(h, height(m.row(), c) - above);
                    }
                }
                if (grid.getRowHeight(r) != h) grid.setRowHeight(r, h);
                total += h;
            }
            Dimension d = new Dimension(Math.max(80, width - 4), total + 8);
            if (!d.equals(getPreferredSize()) || !isPreferredSizeSet()) fix(this, d, 0.85f);
            else repaint();
        }

        private int height(int r, int c) {
            if (grid.isEditing() && grid.getEditingRow() == r && grid.getEditingColumn() == c) {
                return tall(typing, wide(r, c) - 1);
            }
            Object v = model.getValueAt(r, c);
            int w = wide(r, c);
            int[] known = heights.get(v);   // {at this width, this tall}
            if (known != null && known[0] == w) return known[1];
            load(painter, r, c);
            int h = tall(painter, w - 1);
            heights.put(v, new int[]{w, h});
            return h;
        }

        /** How wide a cell is, with every column it covers. */
        private int wide(int r, int c) {
            Block.Table.Merge m = mergeAt(r, c);
            int w = 0;
            for (int k = c; k < (m != null && m.starts(r, c) ? c + m.cols() : c + 1); k++) w += grid.getColumnModel().getColumn(k).getWidth();
            return w;
        }

        private static int tall(EditorPane p, int w) {
            p.setSize(w, Short.MAX_VALUE);   // Swing only lays text out at a width once there's height to spare
            return p.getUI().getPreferredSize(p).height + 1;
        }

        /** Puts one cell's paragraphs into a cell editor, laid out at that column's width. */
        private void load(EditorPane p, int r, int c) {
            int w = wide(r, c) - 1 - 2 * PAD_X;
            p.quillDocument().prepare(paper, zoom, Math.max(10, w));
            p.load(new Doc(null, new ArrayList<>(cell(r, c))));
            p.setBackground(background(r, c));
            p.setSize(w + 2 * PAD_X, Short.MAX_VALUE);
        }

        private final class CellPainter implements TableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int r, int c) {
                load(painter, r, c);
                if (selected && !printing && !grid.isEditing()) painter.setBackground(Look.mix(background(r, c), Theme.DEEP_ROSE, 0.3f));
                return painter;
            }
        }

        /** Typing in a cell: Tab goes to the next one (making a row at the end), Escape leaves the table. */
        private final class CellTyping extends AbstractCellEditor implements TableCellEditor {
            CellTyping() {
                bind(typing, JComponent.WHEN_FOCUSED, KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "quill.nextCell", () -> step(1));
                bind(typing, JComponent.WHEN_FOCUSED, KeyStroke.getKeyStroke(KeyEvent.VK_TAB, KeyEvent.SHIFT_DOWN_MASK), "quill.prevCell", () -> step(-1));
                bind(typing, JComponent.WHEN_FOCUSED, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "quill.leaveTable", Table.this::leave);
                typing.onEdit(() -> SwingUtilities.invokeLater(() -> {
                    if (!grid.isEditing()) return;
                    onChange.run();
                    fitRows();
                    int r = grid.getEditingRow();
                    int c = grid.getEditingColumn();
                    if (r >= 0 && c >= 0) typing.setBounds(grid.getCellRect(r, c, false));
                }));
            }

            @Override
            public Object getCellEditorValue() {
                return typed();
            }

            @Override
            public boolean isCellEditable(EventObject e) {
                // clicks are handled by the table's mouse listener, which also moves the focus
                return !(e instanceof MouseEvent);
            }

            @Override
            public Component getTableCellEditorComponent(JTable t, Object value, boolean selected, int r, int c) {
                load(typing, r, c);
                typing.track(host() instanceof EditorPane page ? page.quillDocument().tracker() : null);
                return typing;
            }

            @Override
            public boolean stopCellEditing() {
                boolean ok = super.stopCellEditing();
                if (ok && !quiet) changed();
                return ok;
            }
        }

        private void step(int by) {
            int cols = grid.getColumnCount();
            int at = grid.getEditingRow() * cols + grid.getEditingColumn() + by;
            while (at >= 0 && at < grid.getRowCount() * cols && covered(at / cols, at % cols)) at += by;
            stopEditing();
            if (at < 0) {
                leave();
                return;
            }
            if (at >= grid.getRowCount() * cols) insertRow(grid.getRowCount());
            edit(at / cols, at % cols, null);
            typing.selectAll();   // like Word: typing replaces what's there, an arrow key keeps it
            // the grid asks for the focus back as the old cell closes: have the last word
            SwingUtilities.invokeLater(typing::requestFocusInWindow);
        }

        /** Starts typing in a cell, with the caret where it was clicked (or after the text). */
        void edit(int r, int c, java.awt.Point click) {
            grid.changeSelection(r, c, false, false);
            grid.requestFocusInWindow();
            if (!grid.editCellAt(r, c)) return;
            typing.requestFocusInWindow();
            int pos = typing.quillDocument().getLength();
            if (click != null) {
                typing.setBounds(grid.getCellRect(r, c, false));
                int hit = typing.viewToModel2D(SwingUtilities.convertPoint(grid, click, typing));
                if (hit >= 0) pos = Math.min(pos, hit);
            }
            typing.setCaretPosition(pos);
        }

        /** Clicks put the caret in a cell, drags select cells, and dragging a column's edge resizes it. */
        private final class Mouse extends MouseAdapter {
            private int edge = -1;
            private int from = -1;
            private boolean selecting;
            private java.awt.Point pressed;

            private int edgeAt(int x, int y) {
                int right = 0;
                int r = Math.max(0, Math.min(grid.getRowCount() - 1, row(y)));
                for (int c = 0; c < grid.getColumnCount() - 1; c++) {
                    right += grid.getColumnModel().getColumn(c).getWidth();
                    if (Math.abs(x - right) > 4) continue;
                    Block.Table.Merge m = mergeAt(r, c);
                    if (m == null || !m.covers(r, c + 1)) return c;
                }
                return -1;
            }

            private int row(int y) {
                int r = 0;
                for (int h = grid.getRowHeight(0); h <= y && r < grid.getRowCount() - 1; ) h += grid.getRowHeight(++r);
                return r;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                grid.setCursor(java.awt.Cursor.getPredefinedCursor(edgeAt(e.getX(), e.getY()) >= 0 ? java.awt.Cursor.E_RESIZE_CURSOR : java.awt.Cursor.TEXT_CURSOR));
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int r = grid.rowAtPoint(e.getPoint());
                int c = grid.columnAtPoint(e.getPoint());
                if (r < 0 || c < 0) return;
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    if (!grid.isCellSelected(r, c)) grid.changeSelection(r, c, false, false);
                    return;
                }
                edge = edgeAt(e.getX(), e.getY());
                from = e.getX();
                pressed = e.getPoint();
                selecting = false;
                if (edge >= 0) stopEditing();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (edge >= 0) {
                    var left = grid.getColumnModel().getColumn(edge);
                    var right = grid.getColumnModel().getColumn(edge + 1);
                    int least = Math.round(24 * zoom);
                    int by = Math.max(least - left.getWidth(), Math.min(right.getWidth() - least, e.getX() - from));
                    if (by == 0) return;
                    from += by;
                    List<Float> w = new ArrayList<>();
                    for (int c = 0; c < grid.getColumnCount(); c++) {
                        w.add((float) grid.getColumnModel().getColumn(c).getWidth() + (c == edge ? by : c == edge + 1 ? -by : 0));
                    }
                    float sum = 0;
                    for (Float f : w) sum += f;
                    for (int c = 0; c < w.size(); c++) w.set(c, w.get(c) / sum);
                    widths = w;
                    restyle(paper, zoom, width);
                } else if (pressed != null) {
                    selecting |= grid.rowAtPoint(e.getPoint()) != grid.rowAtPoint(pressed) || grid.columnAtPoint(e.getPoint()) != grid.columnAtPoint(pressed);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (edge >= 0) {
                    edge = -1;
                    changed();
                    return;
                }
                if (pressed == null || SwingUtilities.isRightMouseButton(e)) return;
                java.awt.Point p = pressed;
                pressed = null;
                if (selecting) return;
                int r = grid.rowAtPoint(p);
                int c = grid.columnAtPoint(p);
                SwingUtilities.invokeLater(() -> edit(r, c, p));
            }
        }
    }
}
