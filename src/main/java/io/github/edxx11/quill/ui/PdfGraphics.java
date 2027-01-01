package io.github.edxx11.quill.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Image;
import java.awt.Paint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.BufferedImageOp;
import java.awt.image.ImageObserver;
import java.awt.image.RenderedImage;
import java.awt.image.renderable.RenderableImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.AttributedCharacterIterator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * A drawing surface that writes PDF: text stays text, lines and boxes stay shapes, and pictures keep all their detail.
 * Whatever EDX Quill draws on it looks as it does on screen and on paper, and is sharp at any size.
 */
final class PdfGraphics extends Graphics2D {

    /** What the pages of a document share: its fonts and pictures. */
    static final class Book {
        private final PdfFile pdf;
        private final Map<Font, PdfFont> fonts = new LinkedHashMap<>();
        private final Map<PdfFont, Integer> fontObjects = new LinkedHashMap<>();
        private final Map<Object, Integer> pictures = new IdentityHashMap<>();
        private final Map<Integer, Integer> fades = new HashMap<>();

        Book(PdfFile pdf) {
            this.pdf = pdf;
        }

        private PdfFont font(Font f) {
            return fonts.computeIfAbsent(PdfFont.key(f), k -> {
                PdfFont p = new PdfFont("F" + (fonts.size() + 1), f);
                fontObjects.put(p, pdf.reserve());
                return p;
            });
        }

        /** Writes the fonts: last, when it's known which letters they need. */
        void finish() throws IOException {
            for (var e : fontObjects.entrySet()) e.getKey().write(pdf, e.getValue());
        }
    }

    /** One page's drawing instructions, and what the PDF reader has been told so far. */
    private static final class Page {
        private final StringBuilder out = new StringBuilder();
        private final Map<String, Integer> fonts = new TreeMap<>();
        private final Map<String, Integer> images = new TreeMap<>();
        private final Map<String, Integer> states = new TreeMap<>();
        private Shape clip;
        private Color color = Color.BLACK;
        private int alpha = 255;
        private boolean blank = true;
    }

    private final Book book;
    private final Page page;
    /** Only for measuring: Java's own ideas about fonts. */
    private final Graphics2D ruler;
    private final AffineTransform at;
    /** What may be drawn on, in page pixels; null is everywhere. */
    private Shape clip;
    private Color color = Color.BLACK;
    private Color background = Color.WHITE;
    private Stroke stroke = new BasicStroke();
    private float fade = 1f;
    private Composite composite = AlphaComposite.SrcOver;
    private boolean shapesOnly;

    PdfGraphics(Book book, double width, double height) {
        this.book = book;
        page = new Page();
        ruler = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics();
        ruler.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        ruler.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        at = new AffineTransform();
        clip = new Rectangle2D.Double(0, 0, width, height);
    }

    private PdfGraphics(PdfGraphics g) {
        book = g.book;
        page = g.page;
        ruler = (Graphics2D) g.ruler.create();
        at = new AffineTransform(g.at);
        clip = g.clip;
        color = g.color;
        background = g.background;
        stroke = g.stroke;
        fade = g.fade;
        composite = g.composite;
        shapesOnly = g.shapesOnly;
    }

    /** The page's instructions. {@code scale} turns this surface's pixels into points. */
    byte[] content(double scale, double heightInPoints) {
        return ("q " + scale + " 0 0 -" + scale + " 0 " + PdfFile.num(heightInPoints) + " cm\nq\n" + page.out + "Q\nQ\n").getBytes(StandardCharsets.ISO_8859_1);
    }

    /** The fonts, pictures and see-through settings the page uses. */
    String resources() {
        return "<< /ProcSet [/PDF /Text /ImageB /ImageC]" + list("Font", page.fonts) + list("XObject", page.images) + list("ExtGState", page.states) + " >>";
    }

    private static String list(String kind, Map<String, Integer> m) {
        if (m.isEmpty()) return "";
        StringBuilder b = new StringBuilder(" /" + kind + " <<");
        m.forEach((k, v) -> b.append(" /").append(k).append(' ').append(v).append(" 0 R"));
        return b.append(" >>").toString();
    }

    /** Draws letters as shapes from now on, for decoration that shouldn't be read out, found or copied. */
    void shapesOnly(boolean yes) {
        shapesOnly = yes;
    }

    // ------------------------------------------------------------------------------------------ telling the reader

    /** Sets what's needed for drawing in {@code bounds} (page pixels). False if nothing of it would show. */
    private boolean ready(Rectangle2D bounds, boolean coloured) {
        if (clip != null && !clip.intersects(bounds.getX() - 0.01, bounds.getY() - 0.01, bounds.getWidth() + 0.02, bounds.getHeight() + 0.02)) return false;
        boolean free = clip == null || clip.contains(bounds);
        Shape need = free ? null : clip;
        boolean same = free ? page.clip == null || page.clip.contains(bounds) : clip.equals(page.clip);
        if (!same) {
            page.out.append("Q\nq\n");
            page.color = Color.BLACK;
            page.alpha = 255;
            page.clip = need;
            if (need != null) {
                path(need, null);
                page.out.append(need instanceof Path2D p && p.getWindingRule() == PathIterator.WIND_EVEN_ODD ? "W* n\n" : "W n\n");
            }
        }
        int alpha = Math.round((coloured ? color.getAlpha() : 255) * fade);
        if (alpha <= 0) return false;
        if (alpha != page.alpha) {
            int a = alpha;
            int state = book.fades.computeIfAbsent(alpha, k -> write(() -> book.pdf.object("<< /Type /ExtGState /ca " + PdfFile.num(a / 255.0) + " /CA " + PdfFile.num(a / 255.0) + " >>")));
            page.states.put("A" + alpha, state);
            page.out.append("/A").append(alpha).append(" gs\n");
            page.alpha = alpha;
        }
        if (coloured && color.getRGB() << 8 != page.color.getRGB() << 8) {
            page.out.append(part(color.getRed())).append(' ').append(part(color.getGreen())).append(' ').append(part(color.getBlue())).append(" rg\n");
            page.color = color;
        }
        return true;
    }

    private static String part(int v) {
        if (v == 0 || v == 255) return v == 0 ? "0" : "1";
        return String.format(java.util.Locale.ROOT, "%.3f", v / 255.0);
    }

    private interface Writing {
        int run() throws IOException;
    }

    private static int write(Writing w) {
        try {
            return w.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void path(Shape s, AffineTransform t) {
        StringBuilder o = page.out;
        if (s instanceof Rectangle2D r && (t == null || (t.getType() & ~(AffineTransform.TYPE_TRANSLATION | AffineTransform.TYPE_MASK_SCALE)) == 0)) {
            Rectangle2D b = t == null ? r : t.createTransformedShape(r).getBounds2D();
            n(b.getX()).n(b.getY()).n(b.getWidth()).n(b.getHeight());
            o.append("re\n");
            return;
        }
        double[] c = new double[6];
        double x = 0;
        double y = 0;
        for (PathIterator it = s.getPathIterator(t); !it.isDone(); it.next()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> {
                    n(c[0]).n(c[1]);
                    o.append("m\n");
                    x = c[0];
                    y = c[1];
                }
                case PathIterator.SEG_LINETO -> {
                    n(c[0]).n(c[1]);
                    o.append("l\n");
                    x = c[0];
                    y = c[1];
                }
                case PathIterator.SEG_QUADTO -> {
                    n(x + (c[0] - x) * 2 / 3).n(y + (c[1] - y) * 2 / 3).n(c[2] + (c[0] - c[2]) * 2 / 3).n(c[3] + (c[1] - c[3]) * 2 / 3).n(c[2]).n(c[3]);
                    o.append("c\n");
                    x = c[2];
                    y = c[3];
                }
                case PathIterator.SEG_CUBICTO -> {
                    for (double v : c) n(v);
                    o.append("c\n");
                    x = c[4];
                    y = c[5];
                }
                default -> o.append("h\n");
            }
        }
    }

    private PdfGraphics n(double v) {
        page.out.append(PdfFile.num(v)).append(' ');
        return this;
    }

    // ------------------------------------------------------------------------------------------ shapes

    @Override
    public void fill(Shape s) {
        Shape here = at.createTransformedShape(s);
        Rectangle2D b = here.getBounds2D();
        if (b.getWidth() <= 0 && b.getHeight() <= 0) return;
        // paper is white already
        if (page.blank && color.getRGB() == 0xFFFFFFFF) return;
        if (!ready(b, true)) return;
        page.blank = false;
        path(s, at);
        page.out.append(s.getPathIterator(null).getWindingRule() == PathIterator.WIND_EVEN_ODD ? "f*\n" : "f\n");
    }

    @Override
    public void draw(Shape s) {
        // Java draws a one-pixel line through the middle of pixels, half a pixel from the numbers
        AffineTransform half = AffineTransform.getTranslateInstance(0.5, 0.5);
        fill(stroke.createStrokedShape(half.createTransformedShape(s)));
    }

    @Override
    public void drawLine(int x1, int y1, int x2, int y2) {
        draw(new Line2D.Double(x1, y1, x2, y2));
    }

    @Override
    public void fillRect(int x, int y, int w, int h) {
        fill(new Rectangle(x, y, w, h));
    }

    @Override
    public void clearRect(int x, int y, int w, int h) {
        Color was = color;
        color = background;
        fillRect(x, y, w, h);
        color = was;
    }

    @Override
    public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) {
        draw(new RoundRectangle2D.Double(x, y, w, h, aw, ah));
    }

    @Override
    public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) {
        fill(new RoundRectangle2D.Double(x, y, w, h, aw, ah));
    }

    @Override
    public void drawOval(int x, int y, int w, int h) {
        draw(new Ellipse2D.Double(x, y, w, h));
    }

    @Override
    public void fillOval(int x, int y, int w, int h) {
        fill(new Ellipse2D.Double(x, y, w, h));
    }

    @Override
    public void drawArc(int x, int y, int w, int h, int from, int angle) {
        draw(new Arc2D.Double(x, y, w, h, from, angle, Arc2D.OPEN));
    }

    @Override
    public void fillArc(int x, int y, int w, int h, int from, int angle) {
        fill(new Arc2D.Double(x, y, w, h, from, angle, Arc2D.PIE));
    }

    private static Path2D points(int[] xs, int[] ys, int n, boolean close) {
        Path2D p = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        for (int i = 0; i < n; i++) {
            if (i == 0) p.moveTo(xs[i], ys[i]);
            else p.lineTo(xs[i], ys[i]);
        }
        if (close && n > 0) p.closePath();
        return p;
    }

    @Override
    public void drawPolyline(int[] xs, int[] ys, int n) {
        draw(points(xs, ys, n, false));
    }

    @Override
    public void drawPolygon(int[] xs, int[] ys, int n) {
        draw(points(xs, ys, n, true));
    }

    @Override
    public void fillPolygon(int[] xs, int[] ys, int n) {
        fill(points(xs, ys, n, true));
    }

    // ------------------------------------------------------------------------------------------ text

    @Override
    public void drawString(String s, int x, int y) {
        drawString(s, (float) x, (float) y);
    }

    @Override
    public void drawString(String s, float x, float y) {
        if (s.isEmpty()) return;
        Font f = getFont();
        char[] chars = s.toCharArray();
        if (f.hasLayoutAttributes() || Font.textRequiresLayout(chars, 0, chars.length)) {
            // joined-up writing and right to left: Java puts the letters in place, and hands them back below
            new TextLayout(s, f, getFontRenderContext()).draw(this, x, y);
            return;
        }
        GlyphVector v = f.createGlyphVector(getFontRenderContext(), chars);
        String[] says = new String[v.getNumGlyphs()];
        for (int i = 0; i < says.length && i < chars.length; i++) {
            if (Character.isLowSurrogate(chars[i]) && i > 0) continue;
            says[i] = Character.isHighSurrogate(chars[i]) && i + 1 < chars.length ? new String(chars, i, 2) : String.valueOf(chars[i]);
        }
        letters(v, x, y, says);
    }

    @Override
    public void drawString(AttributedCharacterIterator it, int x, int y) {
        drawString(it, (float) x, (float) y);
    }

    @Override
    public void drawString(AttributedCharacterIterator it, float x, float y) {
        if (it.getBeginIndex() < it.getEndIndex()) new TextLayout(it, getFontRenderContext()).draw(this, x, y);
    }

    @Override
    public void drawGlyphVector(GlyphVector v, float x, float y) {
        PdfFont font = book.font(v.getFont());
        String[] says = new String[v.getNumGlyphs()];
        for (int i = 0; i < says.length; i++) says[i] = font.meaning(v.getGlyphCode(i));
        letters(v, x, y, says);
    }

    private void letters(GlyphVector v, float x, float y, String[] says) {
        Font f = v.getFont();
        float size = f.getSize2D();
        int n = v.getNumGlyphs();
        if (n == 0 || size <= 0) return;
        java.awt.font.LineMetrics m = f.getLineMetrics("Hg", getFontRenderContext());
        double wide = v.getGlyphPosition(n).getX();
        Rectangle2D room = at.createTransformedShape(new Rectangle2D.Double(x - size / 3, y - m.getAscent(), wide + size * 2 / 3, m.getAscent() + m.getDescent())).getBounds2D();
        if (clip != null && !clip.intersects(room)) return;
        Point2D base = at.transform(new Point2D.Double(x, y), null);
        Rectangle2D in = clip == null ? room : clip.getBounds2D();
        boolean away = base.getY() < in.getMinY() - 0.5 || base.getY() > in.getMaxY() + 0.5;
        if (away || shapesOnly || (v.getLayoutFlags() & GlyphVector.FLAG_HAS_TRANSFORMS) != 0 && !f.isTransformed()) {
            // part of a line that belongs to the page before or after: show the part, but don't say it twice
            Shape ink = v.getOutline(x, y);
            Rectangle2D seen = at.createTransformedShape(ink).getBounds2D().createIntersection(in);
            if (!away || seen.getHeight() > 1.5 && seen.getWidth() > 0) fill(ink);
            return;
        }
        if (!ready(room, true)) return;
        page.blank = false;
        PdfFont font = book.font(f);
        page.fonts.put(font.name, book.fontObjects.get(font));
        StringBuilder o = page.out;
        boolean open = false;
        double next = 0;
        double line = 0;
        for (int i = 0; i < n; i++) {
            int code = v.getGlyphCode(i);
            if (code == 0xFFFF || code == 0xFFFE) continue;   // the second half of a character already drawn
            Point2D p = v.getGlyphPosition(i);
            int id = font.id(code, says[i]);
            if (!open || Math.abs(p.getY() - line) > 0.01) {
                if (open) o.append(">] TJ ET\n");
                double px = x + p.getX();
                double py = y + p.getY();
                Point2D start = at.transform(new Point2D.Double(px, py), null);
                o.append("BT /").append(font.name).append(' ').append(PdfFile.num(size)).append(" Tf ");
                small(at.getScaleX()).small(at.getShearY()).small(-at.getShearX()).small(-at.getScaleY()).n(start.getX()).n(start.getY());
                o.append("Tm [<");
                open = true;
                next = p.getX();
                line = p.getY();
            } else {
                int off = (int) Math.round((next - p.getX()) / size * 1000);
                if (off != 0) {
                    o.append("> ").append(off).append(" <");
                    next -= off * size / 1000.0;
                }
            }
            PdfFile.hex(o, id);
            next += font.width(id) * size / 1000.0;
            if (says[i] != null && font.width(id) > 0 && !says[i].isBlank() && v.getGlyphOutline(i).getBounds2D().isEmpty()) later(v, i, x, y);
        }
        if (open) o.append(">] TJ ET\n");
        drawLater();
    }

    private PdfGraphics small(double v) {
        if (v == Math.rint(v)) page.out.append((long) v).append(' ');
        else page.out.append(String.format(java.util.Locale.ROOT, "%.4f ", v));
        return this;
    }

    /** Coloured emoji have no outline: they're drawn as little pictures over their (empty) letters. */
    private final java.util.List<Runnable> waiting = new java.util.ArrayList<>();

    private void later(GlyphVector v, int i, float x, float y) {
        int sharp = 4;
        double size = v.getFont().getSize2D();
        Point2D p = v.getGlyphPosition(i);
        int side = (int) Math.ceil(size * 2 * sharp);
        BufferedImage img = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHints(ruler.getRenderingHints());
        g.setColor(color);
        g.scale(sharp, sharp);
        g.drawGlyphVector(v.getFont().createGlyphVector(getFontRenderContext(), new int[]{v.getGlyphCode(i)}), (float) (size * 0.25), (float) (size * 1.4));
        g.dispose();
        for (int argb : img.getRGB(0, 0, side, side, null, 0, side)) {
            if (argb >>> 24 == 0) continue;
            AffineTransform t = AffineTransform.getTranslateInstance(x + p.getX() - size * 0.25, y + p.getY() - size * 1.4);
            t.scale(1.0 / sharp, 1.0 / sharp);
            waiting.add(() -> image(img, img, t, side, side));
            return;
        }
    }

    private void drawLater() {
        waiting.forEach(Runnable::run);
        waiting.clear();
    }

    // ------------------------------------------------------------------------------------------ pictures

    /** Draws a document's picture with all the detail it has. A photo goes in as the file it came from. */
    void picture(io.github.edxx11.quill.model.Picture p, double x, double y, double w, double h) throws IOException {
        int[] photo = jpeg(p.data());
        int pw;
        int ph;
        Object key = p.data();
        if (photo != null) {
            pw = photo[0];
            ph = photo[1];
            if (!book.pictures.containsKey(key)) {
                book.pictures.put(key, book.pdf.stream("/Type /XObject /Subtype /Image /Width " + pw + " /Height " + ph + " /ColorSpace /" + (photo[2] == 1 ? "DeviceGray" : "DeviceRGB")
                        + " /BitsPerComponent 8 /Filter /DCTDecode", p.data()));
            }
        } else {
            BufferedImage img = Inlines.pixels(p);
            pw = img.getWidth();
            ph = img.getHeight();
            if (!book.pictures.containsKey(key)) book.pictures.put(key, PdfImage.write(book.pdf, img));
        }
        AffineTransform t = AffineTransform.getTranslateInstance(x, y);
        t.scale(w / pw, h / ph);
        place(book.pictures.get(key), t, pw, ph);
    }

    /** Width, height and number of colours, if this is a photo every PDF reader can show as it is. */
    static int[] jpeg(byte[] d) {
        if (d.length < 4 || (d[0] & 0xFF) != 0xFF || (d[1] & 0xFF) != 0xD8) return null;
        int i = 2;
        while (i + 9 < d.length) {
            if ((d[i] & 0xFF) != 0xFF) return null;
            int mark = d[i + 1] & 0xFF;
            if (mark == 0xFF) {
                i++;
                continue;
            }
            int len = (d[i + 2] & 0xFF) << 8 | d[i + 3] & 0xFF;
            if (mark >= 0xC0 && mark <= 0xCF && mark != 0xC4 && mark != 0xC8 && mark != 0xCC) {
                int colours = d[i + 9] & 0xFF;
                int w = (d[i + 7] & 0xFF) << 8 | d[i + 8] & 0xFF;
                int h = (d[i + 5] & 0xFF) << 8 | d[i + 6] & 0xFF;
                return mark <= 0xC2 && (d[i + 4] & 0xFF) == 8 && (colours == 1 || colours == 3) && w > 0 && h > 0 ? new int[]{w, h, colours} : null;
            }
            i += 2 + len;
        }
        return null;
    }

    private void image(Object key, BufferedImage img, AffineTransform t, int w, int h) {
        Integer n = book.pictures.get(key);
        if (n == null) book.pictures.put(key, n = write(() -> PdfImage.write(book.pdf, img)));
        place(n, t, w, h);
    }

    private void place(int object, AffineTransform t, int w, int h) {
        AffineTransform all = new AffineTransform(at);
        all.concatenate(t);
        if (!ready(all.createTransformedShape(new Rectangle2D.Double(0, 0, w, h)).getBounds2D(), false)) return;
        page.blank = false;
        page.images.put("P" + object, object);
        // a PDF picture is one unit wide and high, standing on its bottom edge
        all.translate(0, h);
        all.scale(w, -h);
        page.out.append("q ");
        n(all.getScaleX()).small(all.getShearY()).small(all.getShearX()).n(all.getScaleY()).n(all.getTranslateX()).n(all.getTranslateY());
        page.out.append("cm /P").append(object).append(" Do Q\n");
    }

    @Override
    public boolean drawImage(Image img, AffineTransform t, ImageObserver o) {
        BufferedImage b = img instanceof BufferedImage x ? x : copy(img, o);
        if (b != null) image(img, b, t == null ? new AffineTransform() : t, b.getWidth(), b.getHeight());
        return true;
    }

    private static BufferedImage copy(Image img, ImageObserver o) {
        int w = img.getWidth(o);
        int h = img.getHeight(o);
        if (w <= 0 || h <= 0) return null;
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.drawImage(img, 0, 0, null);
        g.dispose();
        return b;
    }

    @Override
    public void drawImage(BufferedImage img, BufferedImageOp op, int x, int y) {
        drawImage(op == null ? img : op.filter(img, null), x, y, null);
    }

    @Override
    public void drawRenderedImage(RenderedImage img, AffineTransform t) {
        BufferedImage b = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.drawRenderedImage(img, new AffineTransform());
        g.dispose();
        drawImage(b, t, null);
    }

    @Override
    public void drawRenderableImage(RenderableImage img, AffineTransform t) {
        drawRenderedImage(img.createDefaultRendering(), t);
    }

    @Override
    public boolean drawImage(Image img, int x, int y, ImageObserver o) {
        return drawImage(img, AffineTransform.getTranslateInstance(x, y), o);
    }

    @Override
    public boolean drawImage(Image img, int x, int y, int w, int h, ImageObserver o) {
        AffineTransform t = AffineTransform.getTranslateInstance(x, y);
        t.scale((double) w / Math.max(1, img.getWidth(o)), (double) h / Math.max(1, img.getHeight(o)));
        return drawImage(img, t, o);
    }

    @Override
    public boolean drawImage(Image img, int x, int y, Color behind, ImageObserver o) {
        return drawImage(img, x, y, img.getWidth(o), img.getHeight(o), behind, o);
    }

    @Override
    public boolean drawImage(Image img, int x, int y, int w, int h, Color behind, ImageObserver o) {
        if (behind != null) {
            Color was = color;
            color = behind;
            fillRect(x, y, w, h);
            color = was;
        }
        return drawImage(img, x, y, w, h, o);
    }

    @Override
    public boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, ImageObserver o) {
        int w = Math.abs(sx2 - sx1);
        int h = Math.abs(sy2 - sy1);
        if (w == 0 || h == 0) return true;
        BufferedImage part = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = part.createGraphics();
        g.drawImage(img, 0, 0, w, h, sx1, sy1, sx2, sy2, null);
        g.dispose();
        return drawImage(part, Math.min(dx1, dx2), Math.min(dy1, dy2), Math.abs(dx2 - dx1), Math.abs(dy2 - dy1), o);
    }

    @Override
    public boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, Color behind, ImageObserver o) {
        return drawImage(img, dx1, dy1, dx2, dy2, sx1, sy1, sx2, sy2, o);
    }

    // ------------------------------------------------------------------------------------------ where things go

    @Override
    public Graphics create() {
        return new PdfGraphics(this);
    }

    @Override
    public void dispose() {
        ruler.dispose();
    }

    @Override
    public void translate(int x, int y) {
        at.translate(x, y);
    }

    @Override
    public void translate(double x, double y) {
        at.translate(x, y);
    }

    @Override
    public void rotate(double a) {
        at.rotate(a);
    }

    @Override
    public void rotate(double a, double x, double y) {
        at.rotate(a, x, y);
    }

    @Override
    public void scale(double x, double y) {
        at.scale(x, y);
    }

    @Override
    public void shear(double x, double y) {
        at.shear(x, y);
    }

    @Override
    public void transform(AffineTransform t) {
        at.concatenate(t);
    }

    @Override
    public void setTransform(AffineTransform t) {
        at.setTransform(t);
    }

    @Override
    public AffineTransform getTransform() {
        return new AffineTransform(at);
    }

    private static Shape tidy(Shape s) {
        if (s instanceof Rectangle2D) return s;
        Area a = new Area(s);
        return a.isRectangular() ? a.getBounds2D() : new Path2D.Double(a);
    }

    @Override
    public void clip(Shape s) {
        if (s == null) {
            clip = null;
            return;
        }
        Shape here = s instanceof Rectangle2D && (at.getType() & ~(AffineTransform.TYPE_TRANSLATION | AffineTransform.TYPE_MASK_SCALE)) == 0
                ? at.createTransformedShape(s).getBounds2D() : tidy(at.createTransformedShape(s));
        if (clip == null) {
            clip = here;
        } else if (clip instanceof Rectangle2D a && here instanceof Rectangle2D b) {
            Rectangle2D both = a.createIntersection(b);
            clip = both.getWidth() < 0 || both.getHeight() < 0 ? new Rectangle2D.Double() : both;
        } else {
            Area both = new Area(clip);
            both.intersect(new Area(here));
            clip = tidy(both);
        }
    }

    @Override
    public void clipRect(int x, int y, int w, int h) {
        clip(new Rectangle(x, y, w, h));
    }

    @Override
    public void setClip(int x, int y, int w, int h) {
        setClip(new Rectangle(x, y, w, h));
    }

    @Override
    public void setClip(Shape s) {
        clip = null;
        clip(s);
    }

    @Override
    public Shape getClip() {
        if (clip == null) return null;
        try {
            Shape s = at.createInverse().createTransformedShape(clip);
            return clip instanceof Rectangle2D && (at.getType() & ~(AffineTransform.TYPE_TRANSLATION | AffineTransform.TYPE_MASK_SCALE)) == 0 ? s.getBounds2D() : s;
        } catch (NoninvertibleTransformException e) {
            return new Rectangle();
        }
    }

    @Override
    public Rectangle getClipBounds() {
        Shape s = getClip();
        return s == null ? null : s.getBounds();
    }

    @Override
    public boolean hit(Rectangle r, Shape s, boolean onStroke) {
        return at.createTransformedShape(onStroke ? stroke.createStrokedShape(s) : s).intersects(r);
    }

    // ------------------------------------------------------------------------------------------ how things look

    @Override
    public Color getColor() {
        return color;
    }

    @Override
    public void setColor(Color c) {
        if (c != null) color = c;
    }

    @Override
    public Paint getPaint() {
        return color;
    }

    @Override
    public void setPaint(Paint p) {
        if (p instanceof Color c) color = c;
    }

    @Override
    public Color getBackground() {
        return background;
    }

    @Override
    public void setBackground(Color c) {
        background = c;
    }

    @Override
    public Stroke getStroke() {
        return stroke;
    }

    @Override
    public void setStroke(Stroke s) {
        stroke = s;
    }

    @Override
    public Composite getComposite() {
        return composite;
    }

    @Override
    public void setComposite(Composite c) {
        composite = c;
        fade = c instanceof AlphaComposite a ? a.getAlpha() : 1f;
    }

    @Override
    public void setPaintMode() {
        setComposite(AlphaComposite.SrcOver);
    }

    @Override
    public void setXORMode(Color c) {
        // paper has no XOR
    }

    @Override
    public Font getFont() {
        return ruler.getFont();
    }

    @Override
    public void setFont(Font f) {
        ruler.setFont(f);
    }

    @Override
    public FontMetrics getFontMetrics(Font f) {
        return ruler.getFontMetrics(f);
    }

    @Override
    public FontRenderContext getFontRenderContext() {
        return ruler.getFontRenderContext();
    }

    @Override
    public GraphicsConfiguration getDeviceConfiguration() {
        return ruler.getDeviceConfiguration();
    }

    @Override
    public void setRenderingHint(RenderingHints.Key k, Object v) {
        // letters keep their even spacing, whatever the screen would like
        if (k != RenderingHints.KEY_TEXT_ANTIALIASING && k != RenderingHints.KEY_FRACTIONALMETRICS) ruler.setRenderingHint(k, v);
    }

    @Override
    public Object getRenderingHint(RenderingHints.Key k) {
        return ruler.getRenderingHint(k);
    }

    @Override
    public void setRenderingHints(Map<?, ?> hints) {
        addRenderingHints(hints);
    }

    @Override
    public void addRenderingHints(Map<?, ?> hints) {
        hints.forEach((k, v) -> {
            if (k instanceof RenderingHints.Key key && v != null) setRenderingHint(key, v);
        });
    }

    @Override
    public RenderingHints getRenderingHints() {
        return ruler.getRenderingHints();
    }

    @Override
    public void copyArea(int x, int y, int w, int h, int dx, int dy) {
        // nothing in EDX Quill copies parts of a page
    }
}
