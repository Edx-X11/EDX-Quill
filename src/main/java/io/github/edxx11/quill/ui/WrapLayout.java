package io.github.edxx11.quill.ui;

import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;

/** A FlowLayout that wraps onto more rows when the window is narrow, and reports the height that needs. */
public final class WrapLayout extends FlowLayout {

    public WrapLayout(int align, int hgap, int vgap) {
        super(align, hgap, vgap);
    }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        return size(target, true);
    }

    @Override
    public void layoutContainer(Container target) {
        super.layoutContainer(target);
        // once the real width is known, the height may need to change: ask for a new layout if so
        Dimension want = preferredLayoutSize(target);
        if (want.height != target.getHeight() && target.getParent() != null) {
            SwingUtilities.invokeLater(() -> {
                target.invalidate();
                if (target.getParent() != null) target.getParent().revalidate();
            });
        }
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        Dimension d = size(target, false);
        d.width -= getHgap() + 1;
        return d;
    }

    private Dimension size(Container target, boolean preferred) {
        synchronized (target.getTreeLock()) {
            Container sized = target;
            while (sized.getSize().width == 0 && sized.getParent() != null) sized = sized.getParent();
            int width = sized.getSize().width;
            // a toolbar inside the window's top area: the window width is the real limit
            java.awt.Window w = SwingUtilities.getWindowAncestor(target);
            if (w != null && w.getWidth() > 0) width = Math.min(width, w.getWidth() - w.getInsets().left - w.getInsets().right);
            if (width == 0) width = Integer.MAX_VALUE;
            Insets in = target.getInsets();
            int max = width - (in.left + in.right + getHgap() * 2);
            Dimension total = new Dimension(0, 0);
            int rowWidth = 0;
            int rowHeight = 0;
            for (Component c : target.getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = preferred ? c.getPreferredSize() : c.getMinimumSize();
                if (rowWidth + d.width > max && rowWidth > 0) {
                    total.width = Math.max(total.width, rowWidth);
                    total.height += rowHeight + getVgap();
                    rowWidth = 0;
                    rowHeight = 0;
                }
                if (rowWidth > 0) rowWidth += getHgap();
                rowWidth += d.width;
                rowHeight = Math.max(rowHeight, d.height);
            }
            total.width = Math.max(total.width, rowWidth);
            total.height += rowHeight;
            total.width += in.left + in.right + getHgap() * 2;
            total.height += in.top + in.bottom + getVgap() * 2;
            // inside a scroll pane the width would never shrink; leave room for that case
            if (SwingUtilities.getAncestorOfClass(JScrollPane.class, target) != null && target.isValid()) total.width -= getHgap() + 1;
            return total;
        }
    }
}
