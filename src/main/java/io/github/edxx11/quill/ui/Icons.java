package io.github.edxx11.quill.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Line icons drawn in code, so they stay sharp at any scale and match the Rose palette. */
public final class Icons {

    private Icons() {
    }

    /** An 18 px icon drawn by {@code paint} in a 18x18 space, in the component's foreground (or Rose when off). */
    private record Drawn(Consumer<Graphics2D> paint) implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.setColor(c != null && !c.isEnabled() ? (Theme.light ? Theme.FOG : Theme.NIGHT4.brighter()) : c != null ? c.getForeground() : Theme.INK);
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            paint.accept(g2);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 18;
        }

        @Override
        public int getIconHeight() {
            return 18;
        }
    }

    private static Icon letter(String s, int style, boolean underline, boolean strike) {
        return new Drawn(g -> {
            g.setFont(new Font(Theme.HEADING_FONT, style, 15));
            var fm = g.getFontMetrics();
            int w = fm.stringWidth(s);
            int x = (18 - w) / 2;
            int y = 14;
            g.drawString(s, x, y);
            if (underline) g.drawLine(x, 16, x + w, 16);
            if (strike) g.drawLine(x - 1, 9, x + w + 1, 9);
        });
    }

    public static final Icon BOLD = letter("B", Font.BOLD, false, false);
    public static final Icon ITALIC = letter("I", Font.ITALIC, false, false);
    public static final Icon UNDERLINE = letter("U", Font.PLAIN, true, false);
    public static final Icon STRIKE = letter("S", Font.PLAIN, false, true);

    public static final Icon NEW = new Drawn(g -> {
        Path2D p = new Path2D.Float();
        p.moveTo(4, 2);
        p.lineTo(11, 2);
        p.lineTo(15, 6);
        p.lineTo(15, 16);
        p.lineTo(4, 16);
        p.closePath();
        g.draw(p);
        g.drawLine(11, 2, 11, 6);
        g.drawLine(11, 6, 15, 6);
    });

    public static final Icon OPEN = new Drawn(g -> {
        Path2D p = new Path2D.Float();
        p.moveTo(2, 15);
        p.lineTo(2, 4);
        p.lineTo(7, 4);
        p.lineTo(9, 6);
        p.lineTo(15, 6);
        p.lineTo(15, 8);
        g.draw(p);
        Path2D q = new Path2D.Float();
        q.moveTo(2, 15);
        q.lineTo(5, 8);
        q.lineTo(17, 8);
        q.lineTo(14, 15);
        q.closePath();
        g.draw(q);
    });

    public static final Icon SAVE = new Drawn(g -> {
        g.drawRoundRect(3, 3, 12, 12, 2, 2);
        g.drawRect(6, 3, 6, 4);
        g.drawRect(6, 10, 6, 5);
    });

    public static final Icon UNDO = new Drawn(g -> {
        g.drawArc(4, 5, 11, 10, 90, -200);
        g.drawLine(9, 5, 5, 3);
        g.drawLine(9, 5, 6, 8);
    });

    public static final Icon REDO = new Drawn(g -> {
        g.drawArc(3, 5, 11, 10, 90, 200);
        g.drawLine(9, 5, 13, 3);
        g.drawLine(9, 5, 12, 8);
    });

    public static final Icon CODE = new Drawn(g -> {
        g.drawPolyline(new int[]{7, 3, 7}, new int[]{5, 9, 13}, 3);
        g.drawPolyline(new int[]{11, 15, 11}, new int[]{5, 9, 13}, 3);
    });

    public static final Icon BULLETS = new Drawn(g -> {
        for (int i = 0; i < 3; i++) {
            g.fillOval(3, 4 + i * 5 - 1, 3, 3);
            g.drawLine(8, 4 + i * 5, 15, 4 + i * 5);
        }
    });

    public static final Icon NUMBERS = new Drawn(g -> {
        g.setFont(new Font(Theme.UI_FONT, Font.BOLD, 6));
        for (int i = 0; i < 3; i++) {
            g.drawString(String.valueOf(i + 1), 2, 6 + i * 5);
            g.drawLine(8, 4 + i * 5, 15, 4 + i * 5);
        }
    });

    private static Icon align(int mode) {
        return new Drawn(g -> {
            int[] lens = {12, 8, 12, 6};
            for (int i = 0; i < 4; i++) {
                int len = mode == 3 ? 12 : lens[i];
                int x = switch (mode) {
                    case 1 -> 3 + (12 - len) / 2;
                    case 2 -> 15 - len;
                    default -> 3;
                };
                g.drawLine(x, 4 + i * 3, x + len, 4 + i * 3);
            }
        });
    }

    public static final Icon ALIGN_LEFT = align(0);
    public static final Icon ALIGN_CENTER = align(1);
    public static final Icon ALIGN_RIGHT = align(2);
    public static final Icon ALIGN_JUSTIFY = align(3);

    public static final Icon LINK = new Drawn(g -> {
        g.drawRoundRect(2, 7, 8, 5, 5, 5);
        g.drawRoundRect(8, 6, 8, 5, 5, 5);
    });

    public static final Icon TABLE = new Drawn(g -> {
        g.drawRect(2, 3, 14, 12);
        g.drawLine(2, 7, 16, 7);
        g.drawLine(2, 11, 16, 11);
        g.drawLine(7, 3, 7, 15);
        g.drawLine(12, 3, 12, 15);
    });

    public static final Icon PAGE_BREAK = new Drawn(g -> {
        g.drawPolyline(new int[]{4, 4, 14, 14}, new int[]{2, 6, 6, 2}, 4);
        g.drawPolyline(new int[]{4, 4, 14, 14}, new int[]{16, 12, 12, 16}, 4);
        for (int x = 2; x < 17; x += 4) g.drawLine(x, 9, x + 1, 9);
    });

    public static final Icon FIND = new Drawn(g -> {
        g.drawOval(3, 3, 9, 9);
        g.drawLine(11, 11, 15, 15);
    });

    public static final Icon OUTLINE = new Drawn(g -> {
        g.drawLine(3, 4, 15, 4);
        g.drawLine(6, 8, 15, 8);
        g.drawLine(6, 12, 15, 12);
        g.drawLine(3, 16, 15, 16);
    });

    public static final Icon PALETTE = new Drawn(g -> {
        g.drawRoundRect(2, 4, 14, 10, 3, 3);
        g.drawPolyline(new int[]{5, 7, 5}, new int[]{7, 9, 11}, 3);
        g.drawLine(9, 11, 13, 11);
    });

    public static final Icon CRATE = new Drawn(g -> {
        g.drawRect(2, 4, 14, 11);
        g.drawLine(2, 8, 16, 8);
        g.drawLine(2, 4, 16, 15);
    });

    public static final Icon PAPER = new Drawn(g -> {
        g.drawOval(3, 3, 12, 12);
        g.fillArc(3, 3, 12, 12, 90, 180);
    });

    public static final Icon IMAGE = new Drawn(g -> {
        g.drawRoundRect(2, 3, 14, 12, 2, 2);
        g.fillOval(5, 6, 3, 3);
        g.drawPolyline(new int[]{3, 7, 10, 12, 15}, new int[]{14, 10, 13, 9, 13}, 5);
    });

    public static final Icon CHECKS = new Drawn(g -> {
        g.drawRect(2, 3, 5, 5);
        g.drawPolyline(new int[]{3, 5, 8}, new int[]{5, 7, 2}, 3);
        g.drawRect(2, 11, 5, 5);
        g.drawLine(10, 6, 16, 6);
        g.drawLine(10, 14, 16, 14);
    });

    public static final Icon SUPERSCRIPT = script(true);
    public static final Icon SUBSCRIPT = script(false);

    private static Icon script(boolean up) {
        return new Drawn(g -> {
            g.setFont(new Font(Theme.UI_FONT, Font.PLAIN, 13));
            g.drawString("x", 3, 13);
            g.setFont(new Font(Theme.UI_FONT, Font.BOLD, 8));
            g.drawString("2", 11, up ? 8 : 16);
        });
    }

    public static final Icon TEXT_COLOR = new Drawn(g -> {
        g.setFont(new Font(Theme.UI_FONT, Font.BOLD, 12));
        g.drawString("A", 5, 11);
        g.setColor(Theme.SUNSET);
        g.fillRect(3, 14, 12, 3);
    });

    public static final Icon HIGHLIGHT = new Drawn(g -> {
        g.drawPolygon(new int[]{6, 12, 15, 9}, new int[]{8, 2, 5, 11}, 4);
        g.drawLine(6, 8, 5, 12);
        g.drawLine(9, 11, 5, 12);
        g.setColor(new Color(0xFFD966));
        g.fillRect(3, 14, 12, 3);
    });

    public static final Icon COMMENT = new Drawn(g -> {
        g.drawRoundRect(2, 3, 14, 9, 3, 3);
        g.drawPolyline(new int[]{5, 5, 9}, new int[]{12, 16, 12}, 3);
        g.drawLine(5, 7, 13, 7);
    });

    public static final Icon CLOUD = new Drawn(g -> {
        g.drawArc(2, 8, 6, 6, 90, 180);
        g.drawArc(4, 3, 8, 9, 20, 160);
        g.drawArc(10, 7, 6, 7, -90, 200);
        g.drawLine(5, 14, 13, 14);
    });

    public static final Icon SPACING = new Drawn(g -> {
        for (int y : new int[]{4, 9, 14}) g.drawLine(8, y, 16, y);
        g.drawLine(3, 4, 3, 14);
        g.drawPolyline(new int[]{1, 3, 5}, new int[]{6, 4, 6}, 3);
        g.drawPolyline(new int[]{1, 3, 5}, new int[]{12, 14, 12}, 3);
    });

    /** The EDX Quill mark: a rose quill feather on a night tile, in the dark colours whatever the theme. Drawn at any size for window and installer icons. */
    public static BufferedImage appIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float s = size / 64f;
        g.scale(s, s);
        g.setColor(Theme.hex("#24131b"));
        g.fillRoundRect(2, 2, 60, 60, 16, 16);
        g.setColor(Theme.hex("#4a2735"));
        g.setStroke(new BasicStroke(2f));
        g.drawRoundRect(2, 2, 60, 60, 16, 16);
        // the feather
        Path2D vane = new Path2D.Float();
        vane.moveTo(16, 50);
        vane.curveTo(18, 30, 32, 14, 52, 10);
        vane.curveTo(50, 28, 38, 44, 16, 50);
        vane.closePath();
        g.setColor(Theme.hex("#e7a3ad"));
        g.fill(vane);
        g.setColor(Theme.hex("#c46b78"));
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 5; i++) {
            float t = 0.25f + i * 0.13f;
            float x = 16 + (52 - 16) * t;
            float y = 50 + (10 - 50) * t;
            g.drawLine(Math.round(x), Math.round(y), Math.round(x + 7 - i), Math.round(y + 2 + i));
        }
        // the shaft and the ink line
        g.setColor(Theme.hex("#fff4f6"));
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(12, 54, 46, 18);
        g.setColor(Theme.hex("#f3c1c9"));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(10, 56, 30, 56);
        g.dispose();
        return img;
    }

    public static List<BufferedImage> appIcons() {
        List<BufferedImage> list = new ArrayList<>();
        for (int s : new int[]{16, 24, 32, 48, 64, 128, 256}) list.add(appIcon(s));
        return list;
    }

    static Color withAlpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }
}
