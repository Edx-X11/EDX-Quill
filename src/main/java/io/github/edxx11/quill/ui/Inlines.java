package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.io.Pictures;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Inline;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.Picture;

import javax.swing.Icon;
import javax.swing.text.AttributeSet;
import javax.swing.text.StyleConstants;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.ref.SoftReference;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Pictures and footnote numbers as they sit in a line of text. Each is one character, drawn by an icon. */
public final class Inlines {

    private Inlines() {
    }

    /** An icon that stands for part of the document. */
    public interface Item extends Icon {
        Inline inline();

        /** Says how wide the text it's in is, when that isn't the whole page. */
        default void room(int width) {
        }
    }

    /** The picture or footnote a character stands for, or null. */
    public static Inline of(AttributeSet a) {
        Icon i = a == null || !a.isDefined(StyleConstants.IconAttribute) ? null : StyleConstants.getIcon(a);
        return i instanceof Item it ? it.inline() : null;
    }

    static Item icon(Inline in, QuillDocument doc) {
        return switch (in) {
            case Break b -> new BreakIcon();
            case Picture p -> new PictureIcon(p, doc);
            case Note n -> new NoteIcon(n, doc);
            case io.github.edxx11.quill.model.Formula f -> new FormulaIcon(f, doc);
        };
    }

    // ------------------------------------------------------------------------------------- pictures

    /** Decoded pixels, shared by every copy of a picture and dropped when memory runs short. */
    private static final Map<byte[], SoftReference<BufferedImage>> DECODED = Collections.synchronizedMap(new WeakHashMap<>());

    static BufferedImage pixels(Picture p) throws IOException {
        SoftReference<BufferedImage> r = DECODED.get(p.data());
        BufferedImage img = r == null ? null : r.get();
        if (img == null) {
            img = Pictures.decode(p.data(), 3200);
            DECODED.put(p.data(), new SoftReference<>(img));
        }
        return img;
    }

    static final class PictureIcon implements Item {
        private final Picture picture;
        private final QuillDocument doc;
        private SoftReference<BufferedImage> scaled = new SoftReference<>(null);
        private String broken;
        private int width;

        PictureIcon(Picture picture, QuillDocument doc) {
            this.picture = picture;
            this.doc = doc;
        }

        @Override
        public Picture inline() {
            return picture;
        }

        @Override
        public void room(int width) {
            this.width = width;
        }

        /** Wider pictures than the text shrink to fit it on screen and on paper; the document keeps their real size. */
        private float fit() {
            float w = Look.px(picture.width(), doc.zoom());
            float room = Math.max(8, (width > 0 ? Math.min(width, doc.contentWidth()) : doc.contentWidth()) - 4);
            return w > room ? room / w : 1f;
        }

        @Override
        public int getIconWidth() {
            return Math.max(2, Math.round(Look.px(picture.width(), doc.zoom()) * fit()));
        }

        @Override
        public int getIconHeight() {
            return Math.max(2, Math.round(Look.px(picture.height(), doc.zoom()) * fit()));
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            int w = getIconWidth();
            int h = getIconHeight();
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                if (broken == null) {
                    if (g2 instanceof PdfGraphics pdf) {
                        pdf.picture(picture, x, y, w, h);
                        return;
                    }
                    AffineTransform t = g2.getTransform();
                    int pw = Math.max(1, (int) Math.round(w * Math.hypot(t.getScaleX(), t.getShearY())));
                    int ph = Math.max(1, (int) Math.round(h * Math.hypot(t.getScaleY(), t.getShearX())));
                    BufferedImage s = scaled.get();
                    if (s == null || s.getWidth() != pw || s.getHeight() != ph) {
                        s = Pictures.scale(pixels(picture), pw, ph);
                        scaled = new SoftReference<>(s);
                    }
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g2.drawImage(s, x, y, w, h, null);
                    return;
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                broken = "Picture (" + picture.extension() + ") kept, but it can't be shown here";
            } finally {
                if (broken == null) g2.dispose();
            }
            // it's still in the document and saved again as it was; say so where it would be
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(doc.paper().codeBackground);
            g2.fillRect(x, y, w, h);
            g2.setColor(doc.paper().rule);
            g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{4f, 3f}, 0f));
            g2.drawRect(x, y, w - 1, h - 1);
            g2.setColor(doc.paper().faint);
            g2.clipRect(x, y, w, h);
            g2.setFont(Theme.ui(Font.PLAIN, 11 * doc.zoom()));
            g2.drawString(picture.alt().isEmpty() ? broken : picture.alt(), x + 6, y + Math.min(h - 4, g2.getFontMetrics().getAscent() + 5));
            g2.dispose();
        }
    }

    /** A line break shows nothing: its view just ends the line. Each is an object of its own, so that two in a row stay two. */
    static final class BreakIcon implements Item {
        @Override
        public Break inline() {
            return Break.LINE;
        }

        @Override
        public int getIconWidth() {
            return 1;
        }

        @Override
        public int getIconHeight() {
            return 1;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            // nothing to see
        }
    }

    // ------------------------------------------------------------------------------------ footnotes

    static final class NoteIcon implements Item {
        private final Note note;
        private final QuillDocument doc;

        NoteIcon(Note note, QuillDocument doc) {
            this.note = note;
            this.doc = doc;
        }

        @Override
        public Note inline() {
            return note;
        }

        private Font font() {
            return new Font(Theme.BODY_FONT, Font.PLAIN, 1).deriveFont(Look.px(Look.BASE_SIZE * 0.68f, doc.zoom()));
        }

        private String text() {
            return String.valueOf(doc.noteNumber(this));
        }

        @Override
        public int getIconWidth() {
            return (int) Math.ceil(font().getStringBounds(text(), new FontRenderContext(null, true, true)).getWidth()) + 1;
        }

        @Override
        public int getIconHeight() {
            return Math.round(Look.px(Look.BASE_SIZE, doc.zoom()));
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(font());
            g2.setColor(doc.paper().heading);
            g2.drawString(text(), x, y + g2.getFontMetrics().getAscent() * 0.9f);
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------------------------ equations

    static final class FormulaIcon implements Item {
        private final io.github.edxx11.quill.model.Formula formula;
        private final QuillDocument doc;
        private io.github.edxx11.quill.math.Setting set;
        private float size;
        private int width;

        @Override
        public void room(int width) {
            if (this.width != width) set = null;
            this.width = width;
        }

        FormulaIcon(io.github.edxx11.quill.model.Formula formula, QuillDocument doc) {
            this.formula = formula;
            this.doc = doc;
        }

        @Override
        public io.github.edxx11.quill.model.Formula inline() {
            return formula;
        }

        /** How it's set at the present zoom. One wider than the text shrinks to fit. */
        private io.github.edxx11.quill.math.Setting set() {
            float s = Look.px(Look.BASE_SIZE, doc.zoom());
            if (set == null || size != s) {
                size = s;
                var tree = formula.tree();
                set = new io.github.edxx11.quill.math.Setting(tree, s, formula.display(), false);
                float room = Math.max(20, (width > 0 ? Math.min(width, doc.contentWidth()) : doc.contentWidth()) - 6);
                if (set.width() > room) set = new io.github.edxx11.quill.math.Setting(tree, (float) Math.max(s * 0.3, s * room / set.width()), formula.display(), false);
            }
            return set;
        }

        /** From the top to the line the letters stand on. */
        int ascent() {
            return (int) Math.ceil(set().ascent()) + 1;
        }

        @Override
        public int getIconWidth() {
            return Math.max(4, (int) Math.ceil(set().width()) + 2);
        }

        @Override
        public int getIconHeight() {
            return ascent() + (int) Math.ceil(set().descent()) + 1;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g2.setColor(doc.paper().text);
            set().draw(g2, x + 1, y + ascent());
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------------------------- resizing

    /** The eight squares around a selected picture: each {x, y} as -1, 0 or 1 from its middle. */
    static final int[][] HANDLES = {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}};

    static Rectangle handle(Rectangle r, int[] h) {
        int cx = r.x + (h[0] + 1) * r.width / 2;
        int cy = r.y + (h[1] + 1) * r.height / 2;
        return new Rectangle(cx - 4, cy - 4, 9, 9);
    }

    static void paintFrame(Graphics g, Rectangle r) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setColor(Theme.DEEP_ROSE);
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawRect(r.x, r.y, r.width - 1, r.height - 1);
        for (int[] h : HANDLES) {
            Rectangle k = handle(r, h);
            g2.setColor(java.awt.Color.WHITE);
            g2.fill(k);
            g2.setColor(Theme.DEEP_ROSE);
            g2.draw(k);
        }
        g2.dispose();
    }
}
