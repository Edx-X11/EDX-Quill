package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Block;

import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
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
import java.util.List;

/**
 * Things that sit in the text as one object: tables and page breaks. Each is a Swing component placed in its own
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

    // ------------------------------------------------------------------------------------------ table

    /** An editable table. Cells keep their original formatting until their text is changed. */
    public static final class Table extends JComponent implements Restyle {
        private final DefaultTableModel model;
        private final JTable grid;
        /** The cells as they were loaded, to keep their formatting when unchanged. */
        private final List<List<List<Block.Para>>> original;
        private final Runnable onChange;
        private Theme.Paper paper = Theme.Paper.NIGHT;
        private float zoom = 1f;
        private int width = 600;

        public Table(Block.Table table, Theme.Paper paper, float zoom, int width, Runnable onChange) {
            this.onChange = onChange;
            this.original = table.rows();
            int cols = Math.max(1, table.columns());
            model = new DefaultTableModel(0, cols) {
                @Override
                public boolean isCellEditable(int r, int c) {
                    return true;
                }
            };
            for (var row : table.rows()) {
                Object[] values = new Object[cols];
                for (int c = 0; c < cols; c++) values[c] = c < row.size() ? Block.Table.cellText(row.get(c)).replace("\t", " ") : "";
                model.addRow(values);
            }
            if (model.getRowCount() == 0) model.addRow(new Object[cols]);
            grid = new JTable(model);
            grid.setTableHeader(null);
            grid.setCellSelectionEnabled(true);
            grid.setSelectionMode(ListSelectionModel.SINGLE_INTERVAL_SELECTION);
            grid.setShowGrid(true);
            grid.setIntercellSpacing(new Dimension(1, 1));
            grid.setSurrendersFocusOnKeystroke(true);
            grid.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            grid.setDefaultRenderer(Object.class, new WrapRenderer());
            grid.setDefaultEditor(Object.class, new WrapEditor());
            grid.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "quill.leaveTable");
            grid.getActionMap().put("quill.leaveTable", new javax.swing.AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    if (grid.isEditing()) grid.getCellEditor().cancelCellEditing();
                    Component text = SwingUtilities.getAncestorOfClass(javax.swing.text.JTextComponent.class, Table.this);
                    if (text != null) text.requestFocusInWindow();
                }
            });
            model.addTableModelListener(e -> {
                SwingUtilities.invokeLater(this::fitRows);
                onChange.run();
            });
            setLayout(new BorderLayout());
            add(grid, BorderLayout.CENTER);
            setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
            setOpaque(false);
            grid.setComponentPopupMenu(menu());
            grid.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int r = grid.rowAtPoint(e.getPoint());
                    int c = grid.columnAtPoint(e.getPoint());
                    if (r < 0 || c < 0) return;
                    if (SwingUtilities.isRightMouseButton(e)) {
                        grid.changeSelection(r, c, false, false);
                        return;
                    }
                    // a click puts the caret in the cell, like a word processor
                    SwingUtilities.invokeLater(() -> {
                        grid.requestFocusInWindow();
                        if (!(grid.isEditing() && grid.getEditingRow() == r && grid.getEditingColumn() == c)) {
                            grid.changeSelection(r, c, false, false);
                            grid.editCellAt(r, c);
                        }
                        Component ed = grid.getEditorComponent();
                        if (ed != null) ed.requestFocusInWindow();
                    });
                }
            });
            restyle(paper, zoom, width);
        }

        private JPopupMenu menu() {
            JPopupMenu m = new JPopupMenu();
            m.add(item("Insert row above", () -> insertRow(selRow())));
            m.add(item("Insert row below", () -> insertRow(selRow() + 1)));
            m.add(item("Insert column left", () -> insertColumn(selCol())));
            m.add(item("Insert column right", () -> insertColumn(selCol() + 1)));
            m.addSeparator();
            m.add(item("Delete row", () -> deleteRow(selRow())));
            m.add(item("Delete column", () -> deleteColumn(selCol())));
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

        private void stopEditing() {
            if (grid.isEditing()) grid.getCellEditor().stopCellEditing();
        }

        void insertRow(int at) {
            stopEditing();
            model.insertRow(Math.max(0, Math.min(at, model.getRowCount())), new Object[model.getColumnCount()]);
            changed();
        }

        void deleteRow(int at) {
            stopEditing();
            if (model.getRowCount() > 1 && at >= 0 && at < model.getRowCount()) {
                model.removeRow(at);
                changed();
            }
        }

        void insertColumn(int at) {
            stopEditing();
            List<Object[]> rows = snapshot();
            int cols = model.getColumnCount() + 1;
            int pos = Math.max(0, Math.min(at, cols - 1));
            model.setColumnCount(0);
            model.setRowCount(0);
            model.setColumnCount(cols);
            for (Object[] r : rows) {
                Object[] n = new Object[cols];
                for (int c = 0, k = 0; c < cols; c++) n[c] = c == pos ? "" : r[k++];
                model.addRow(n);
            }
            changed();
        }

        void deleteColumn(int at) {
            stopEditing();
            int cols = model.getColumnCount();
            if (cols <= 1 || at < 0 || at >= cols) return;
            List<Object[]> rows = snapshot();
            model.setColumnCount(0);
            model.setRowCount(0);
            model.setColumnCount(cols - 1);
            for (Object[] r : rows) {
                Object[] n = new Object[cols - 1];
                for (int c = 0, k = 0; c < cols; c++) if (c != at) n[k++] = r[c];
                model.addRow(n);
            }
            changed();
        }

        private List<Object[]> snapshot() {
            List<Object[]> rows = new ArrayList<>();
            for (int r = 0; r < model.getRowCount(); r++) {
                Object[] row = new Object[model.getColumnCount()];
                for (int c = 0; c < row.length; c++) row[c] = model.getValueAt(r, c);
                rows.add(row);
            }
            return rows;
        }

        private void changed() {
            restyle(paper, zoom, width);
            onChange.run();
        }

        public int rows() {
            return model.getRowCount();
        }

        public int columns() {
            return model.getColumnCount();
        }

        /** The table as it is now. Unchanged cells keep the formatting they were loaded with. */
        public Block.Table toBlock() {
            stopEditing();
            List<List<List<Block.Para>>> rows = new ArrayList<>();
            for (int r = 0; r < model.getRowCount(); r++) {
                List<List<Block.Para>> row = new ArrayList<>();
                for (int c = 0; c < model.getColumnCount(); c++) {
                    String now = String.valueOf(model.getValueAt(r, c) == null ? "" : model.getValueAt(r, c));
                    List<Block.Para> was = r < original.size() && c < original.get(r).size() ? original.get(r).get(c) : null;
                    if (was != null && Block.Table.cellText(was).replace("\t", " ").equals(now)) {
                        row.add(was);
                    } else {
                        List<Block.Para> cell = new ArrayList<>();
                        for (String line : now.split("\n", -1)) if (!line.isEmpty() || cell.isEmpty()) cell.add(Block.Para.of(line));
                        row.add(cell);
                    }
                }
                rows.add(row);
            }
            return new Block.Table(rows);
        }

        public String plainText() {
            StringBuilder sb = new StringBuilder();
            for (int r = 0; r < model.getRowCount(); r++) {
                for (int c = 0; c < model.getColumnCount(); c++) {
                    if (c > 0) sb.append('\t');
                    Object v = model.getValueAt(r, c);
                    sb.append(v == null ? "" : v);
                }
                sb.append('\n');
            }
            return sb.toString();
        }

        @Override
        public void restyle(Theme.Paper paper, float zoom, int width) {
            this.paper = paper;
            this.zoom = zoom;
            this.width = width;
            Font f = new Font(Theme.BODY_FONT, Font.PLAIN, Math.round(Look.px(Look.BASE_SIZE, zoom)));
            grid.setFont(f);
            grid.setBackground(paper.page);
            grid.setForeground(paper.text);
            grid.setGridColor(paper.rule);
            grid.setSelectionBackground(Icons.withAlpha(Theme.DEEP_ROSE, 70));
            grid.setSelectionForeground(paper.text);
            // the grid draws each cell's right and bottom edge; the border adds the top and left
            grid.setBorder(BorderFactory.createMatteBorder(1, 1, 0, 0, paper.rule));
            int cols = Math.max(1, model.getColumnCount());
            int w = Math.max(80, width - 4);
            for (int c = 0; c < cols; c++) grid.getColumnModel().getColumn(c).setPreferredWidth(w / cols);
            fitRows();
        }

        private void fitRows() {
            int cols = Math.max(1, grid.getColumnCount());
            int colWidth = Math.max(20, (Math.max(80, width - 4) - 1) / cols);
            int total = 1;
            for (int r = 0; r < grid.getRowCount(); r++) {
                int h = Math.round(Look.px(Look.BASE_SIZE * 1.9f, zoom));
                for (int c = 0; c < grid.getColumnCount(); c++) {
                    Component comp = grid.prepareRenderer(grid.getCellRenderer(r, c), r, c);
                    comp.setSize(colWidth, Short.MAX_VALUE);
                    h = Math.max(h, comp.getPreferredSize().height);
                }
                if (grid.getRowHeight(r) != h) grid.setRowHeight(r, h);
                total += h;
            }
            Dimension d = new Dimension(Math.max(80, width - 4), total + 8);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            setAlignmentY(0.85f);
            revalidate();
            repaint();
        }

        /** True when a cell still holds what was loaded and all of it is bold (a header row, usually). */
        private boolean allBold(int r, int c, String now) {
            if (r >= original.size() || c >= original.get(r).size()) return false;
            List<Block.Para> cell = original.get(r).get(c);
            if (!Block.Table.cellText(cell).replace("\t", " ").equals(now) || now.isBlank()) return false;
            for (Block.Para p : cell) for (var run : p.runs()) if (!run.has(io.github.edxx11.quill.model.Mark.BOLD) && !run.text().isBlank()) return false;
            return true;
        }

        /** Shows cell text wrapped over as many lines as it needs. */
        private final class WrapRenderer extends JTextArea implements TableCellRenderer {
            WrapRenderer() {
                setLineWrap(true);
                setWrapStyleWord(true);
                setOpaque(true);
                setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
            }

            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int r, int c) {
                setText(value == null ? "" : value.toString());
                setFont(allBold(r, c, getText()) ? t.getFont().deriveFont(Font.BOLD) : t.getFont());
                setForeground(paper.text);
                setBackground(selected && t.isFocusOwner() ? t.getSelectionBackground() : paper.page);
                return this;
            }
        }

        /** Edits a cell in place; Enter finishes, Shift+Enter starts a new line in the cell. */
        private final class WrapEditor extends AbstractCellEditor implements TableCellEditor {
            private final JTextArea area = new JTextArea();

            WrapEditor() {
                area.setLineWrap(true);
                area.setWrapStyleWord(true);
                area.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
                area.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "quill.commit");
                area.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), "insert-break");
                area.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "quill.next");
                area.getActionMap().put("quill.commit", new javax.swing.AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent e) {
                        stopCellEditing();
                    }
                });
                area.getActionMap().put("quill.next", new javax.swing.AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent e) {
                        int r = grid.getEditingRow();
                        int c = grid.getEditingColumn();
                        stopCellEditing();
                        c++;
                        if (c >= grid.getColumnCount()) {
                            c = 0;
                            r++;
                        }
                        if (r >= grid.getRowCount()) insertRow(grid.getRowCount());
                        grid.changeSelection(r, c, false, false);
                        grid.editCellAt(r, c);
                        if (grid.getEditorComponent() != null) grid.getEditorComponent().requestFocusInWindow();
                    }
                });
            }

            @Override
            public Object getCellEditorValue() {
                return area.getText();
            }

            @Override
            public boolean isCellEditable(EventObject e) {
                // clicks are handled by the table's mouse listener, which also moves the focus
                return !(e instanceof MouseEvent);
            }

            @Override
            public Component getTableCellEditorComponent(JTable t, Object value, boolean selected, int r, int c) {
                area.setText(value == null ? "" : value.toString());
                area.setFont(t.getFont());
                area.setForeground(paper.text);
                area.setBackground(paper.page);
                area.setCaretColor(Theme.ROSE);
                area.setSelectionColor(Icons.withAlpha(Theme.DEEP_ROSE, 90));
                return area;
            }
        }
    }
}
