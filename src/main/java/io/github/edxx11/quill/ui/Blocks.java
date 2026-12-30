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

    /** A dashed line across the page, marking where a new page starts. */
    public static final class PageBreak extends JComponent implements Restyle {
        private Theme.Paper paper = Theme.Paper.NIGHT;
        private float zoom = 1f;

        public PageBreak(Theme.Paper paper, float zoom, int width) {
            setOpaque(false);
            setFocusable(false);
            setToolTipText("Page break: what follows starts on a new page. Delete it like a character.");
            restyle(paper, zoom, width);
        }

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
            String label = "Page break";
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
                for (int dx = getWidth() - nw - dot * 2; dx > x + fm.stringWidth(t) + dot; dx -= dot) g2.drawString(".", dx, y);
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
        private final Map<Object, Integer> heights = new IdentityHashMap<>();
        private boolean header;
        /** Column shares of the width, or empty for equal columns. */
        private List<Float> widths = List.of();
        private List<List<String>> fills = List.of();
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

        /** JTable draws the grid over everything; this one also shows where a column can be dragged. */
        private static final class Grid extends JTable {
            Grid(DefaultTableModel m) {
                super(m);
            }

            @Override
            public boolean isCellEditable(int r, int c) {
                return true;
            }
        }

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
            return new Block.Table(rows, header, widths, fills);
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
            List<List<String>> f = grownFills();
            f.add(pos, blankFills(model.getColumnCount()));
            fills = f;
            changed();
        }

        void deleteRow(int at) {
            stopEditing();
            if (model.getRowCount() > 1 && at >= 0 && at < model.getRowCount()) {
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
            columns(cols + 1, c -> c == pos ? -1 : c > pos ? c - 1 : c, w, f);
        }

        void deleteColumn(int at) {
            stopEditing();
            int cols = model.getColumnCount();
            if (cols <= 1 || at < 0 || at >= cols) return;
            List<List<String>> f = grownFills();
            f.forEach(r -> r.remove(at));
            List<Float> w = new ArrayList<>(widths);
            if (!w.isEmpty()) w.remove(at);
            columns(cols - 1, c -> c >= at ? c + 1 : c, w, f);
        }

        /** Rebuilds with {@code n} columns, each taken from an old one (or blank for -1). */
        private void columns(int n, java.util.function.IntUnaryOperator from, List<Float> w, List<List<String>> f) {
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
            put(new Block.Table(rows, header, w, f));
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
            put(new Block.Table(rows, header, widths, f));
            changed();
        }

        private static Double number(String s) {
            try {
                return Double.valueOf(s.replaceAll("^[£$€]", "").replaceAll("%$", "").replace(",", "").strip());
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
            this.paper = paper;
            this.zoom = zoom;
            this.width = width;
            if (look && grid.isEditing()) stopEditing();
            heights.clear();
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
                for (int c = 0; c < grid.getColumnCount(); c++) h = Math.max(h, height(r, c));
                if (grid.getRowHeight(r) != h) grid.setRowHeight(r, h);
                total += h;
            }
            Dimension d = new Dimension(Math.max(80, width - 4), total + 8);
            if (!d.equals(getPreferredSize()) || !isPreferredSizeSet()) fix(this, d, 0.85f);
            else repaint();
        }

        private int height(int r, int c) {
            if (grid.isEditing() && grid.getEditingRow() == r && grid.getEditingColumn() == c) {
                return tall(typing, grid.getColumnModel().getColumn(c).getWidth() - 1);
            }
            Object v = model.getValueAt(r, c);
            Integer known = heights.get(v);
            if (known != null) return known;
            load(painter, r, c);
            int h = tall(painter, grid.getColumnModel().getColumn(c).getWidth() - 1);
            heights.put(v, h);
            return h;
        }

        private static int tall(EditorPane p, int w) {
            p.setSize(w, Short.MAX_VALUE);   // Swing only lays text out at a width once there's height to spare
            return p.getUI().getPreferredSize(p).height + 1;
        }

        /** Puts one cell's paragraphs into a cell editor, laid out at that column's width. */
        private void load(EditorPane p, int r, int c) {
            int w = grid.getColumnModel().getColumn(c).getWidth() - 1 - 2 * PAD_X;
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

            private int edgeAt(int x) {
                int right = 0;
                for (int c = 0; c < grid.getColumnCount() - 1; c++) {
                    right += grid.getColumnModel().getColumn(c).getWidth();
                    if (Math.abs(x - right) <= 4) return c;
                }
                return -1;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                grid.setCursor(java.awt.Cursor.getPredefinedCursor(edgeAt(e.getX()) >= 0 ? java.awt.Cursor.E_RESIZE_CURSOR : java.awt.Cursor.TEXT_CURSOR));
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
                edge = edgeAt(e.getX());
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
