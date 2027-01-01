package io.github.edxx11.quill.ui;

import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A font inside a PDF, holding only the characters the document uses. It's built from the outlines Java draws, so any
 * font works the same way, whatever kind of file it came from, and bold or slanted letters Java makes up itself look as
 * they do in EDX Quill. It's written in the Compact Font Format (Adobe Technical Notes 5176 and 5177).
 */
final class PdfFont {

    static final FontRenderContext EVEN = new FontRenderContext(null, true, true);
    private static final int EM = 1000;

    /** A letter's shape, and what it says: a shape that stands for two different characters is kept once for each. */
    private record Key(int glyph, String says) {
    }

    private record Glyph(byte[] outline, int width, String says) {
    }

    final String name;
    private final Font big;
    private final String face;
    private final Map<Key, Integer> ids = new HashMap<>();
    private final List<Glyph> glyphs = new ArrayList<>();
    private Rectangle2D box = new Rectangle2D.Double();
    /** What each of the font's own glyph numbers says, for text that comes laid out already. Made when it's needed. */
    private Map<Integer, String> says;

    PdfFont(String name, Font font) {
        this.name = name;
        this.big = font.deriveFont((float) EM);
        String ps = font.getPSName().replaceAll("[^A-Za-z0-9-]", "");
        face = ps.isEmpty() ? "Font" : ps;
        glyphs.add(new Glyph(new byte[]{(byte) 139, 14}, 0, null));   // number 0 is "missing"
    }

    /** The same font at any size is one font in the PDF. */
    static Font key(Font f) {
        return f.deriveFont((float) EM);
    }

    /** The number of a glyph in this font, adding it if it's new. */
    int id(int glyph, String means) {
        return ids.computeIfAbsent(new Key(glyph, means), k -> {
            GlyphVector v = big.createGlyphVector(EVEN, new int[]{glyph});
            int width = Math.round(v.getGlyphMetrics(0).getAdvanceX());
            Shape s = v.getGlyphOutline(0);
            Rectangle2D b = s.getBounds2D();
            if (!b.isEmpty()) box = box.isEmpty() ? b : box.createUnion(b);
            glyphs.add(new Glyph(outline(s, width), width, means));
            return glyphs.size() - 1;
        });
    }

    int width(int id) {
        return glyphs.get(id).width();
    }

    /** What a glyph says, or null if the font doesn't tell. */
    String meaning(int glyph) {
        if (says == null) {
            says = new HashMap<>();
            StringBuilder all = new StringBuilder();
            for (char c = 32; c < 0xFFFE; c++) if (!Character.isSurrogate(c) && Character.isDefined(c)) all.append(c);
            GlyphVector v = big.createGlyphVector(EVEN, all.toString());
            int missing = big.getMissingGlyphCode();
            for (int i = 0; i < v.getNumGlyphs() && i < all.length(); i++) {
                int g = v.getGlyphCode(i);
                // joined-up Arabic letters have characters of their own: the plain letter is what people search for
                if (g != missing) says.putIfAbsent(g, java.text.Normalizer.normalize(all.substring(i, i + 1), all.charAt(i) >= 0xFB00 ? java.text.Normalizer.Form.NFKC : java.text.Normalizer.Form.NFC));
            }
        }
        return says.get(glyph);
    }

    // ------------------------------------------------------------------------------------------ outlines

    /** A Type 2 charstring. */
    private static byte[] outline(Shape s, int width) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        number(o, width);
        PathIterator it = s.getPathIterator(null);
        double[] c = new double[6];
        int x = 0;
        int y = 0;
        double px = 0;
        double py = 0;
        int lines = 0;   // numbers waiting for a line
        int curves = 0;   // and for a curve
        while (!it.isDone()) {
            int kind = it.currentSegment(c);
            if (kind != PathIterator.SEG_LINETO && lines > 0 || lines >= 46) {
                o.write(5);
                lines = 0;
            }
            if (kind != PathIterator.SEG_CUBICTO && kind != PathIterator.SEG_QUADTO && curves > 0 || curves >= 42) {
                o.write(8);
                curves = 0;
            }
            switch (kind) {
                case PathIterator.SEG_MOVETO, PathIterator.SEG_LINETO -> {
                    int nx = (int) Math.round(c[0]);
                    int ny = (int) Math.round(-c[1]);
                    if (kind == PathIterator.SEG_LINETO && nx == x && ny == y) break;
                    number(o, nx - x);
                    number(o, ny - y);
                    if (kind == PathIterator.SEG_MOVETO) o.write(21);
                    else lines += 2;
                    x = nx;
                    y = ny;
                    px = c[0];
                    py = c[1];
                }
                case PathIterator.SEG_QUADTO, PathIterator.SEG_CUBICTO -> {
                    if (kind == PathIterator.SEG_QUADTO) {
                        double qx = c[0];
                        double qy = c[1];
                        double ex = c[2];
                        double ey = c[3];
                        c[0] = px + (qx - px) * 2 / 3;
                        c[1] = py + (qy - py) * 2 / 3;
                        c[2] = ex + (qx - ex) * 2 / 3;
                        c[3] = ey + (qy - ey) * 2 / 3;
                        c[4] = ex;
                        c[5] = ey;
                    }
                    for (int i = 0; i < 6; i += 2) {
                        int nx = (int) Math.round(c[i]);
                        int ny = (int) Math.round(-c[i + 1]);
                        number(o, nx - x);
                        number(o, ny - y);
                        x = nx;
                        y = ny;
                    }
                    curves += 6;
                    px = c[4];
                    py = c[5];
                }
                default -> {
                    // shapes close by themselves
                }
            }
            it.next();
        }
        if (lines > 0) o.write(5);
        if (curves > 0) o.write(8);
        o.write(14);
        return o.toByteArray();
    }

    private static void number(ByteArrayOutputStream o, int v) {
        if (v >= -107 && v <= 107) o.write(v + 139);
        else if (v >= 108 && v <= 1131) {
            o.write((v - 108 >> 8) + 247);
            o.write(v - 108);
        } else if (v >= -1131 && v <= -108) {
            o.write((-v - 108 >> 8) + 251);
            o.write(-v - 108);
        } else {
            int s = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
            o.write(28);
            o.write(s >> 8);
            o.write(s);
        }
    }

    // ------------------------------------------------------------------------------------------ the font file

    private static void index(ByteArrayOutputStream o, List<byte[]> items) {
        o.write(items.size() >> 8);
        o.write(items.size());
        if (items.isEmpty()) return;
        o.write(4);
        int at = 1;
        four(o, at);
        for (byte[] b : items) four(o, at += b.length);
        for (byte[] b : items) o.writeBytes(b);
    }

    private static void four(ByteArrayOutputStream o, int v) {
        for (int s = 24; s >= 0; s -= 8) o.write(v >> s);
    }

    /** A number in a dictionary, always five bytes, so the sizes don't depend on the values. */
    private static void fixed(ByteArrayOutputStream o, int v) {
        o.write(29);
        four(o, v);
    }

    private byte[] compact(String full) {
        int n = glyphs.size();
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        head.writeBytes(new byte[]{1, 0, 4, 4});
        index(head, List.of(full.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        index(strings, List.of("Adobe".getBytes(java.nio.charset.StandardCharsets.US_ASCII), "Identity".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        index(strings, List.of());   // no shared routines

        int topAt = head.size();
        int topSize = top(0, 0, 0, 0, n).length;
        int charset = topAt + 2 + 1 + 8 + topSize + strings.size();
        ByteArrayOutputStream rest = new ByteArrayOutputStream();
        if (n > 1) {
            rest.write(2);   // glyph 1 is character 1, and so on
            rest.write(0);
            rest.write(1);
            rest.write(n - 2 >> 8);
            rest.write(n - 2);
        } else {
            rest.write(0);
        }
        int select = charset + rest.size();
        rest.writeBytes(new byte[]{3, 0, 1, 0, 0, 0, (byte) (n >> 8), (byte) n});
        int shapes = charset + rest.size();
        index(rest, glyphs.stream().map(Glyph::outline).toList());
        int priv = charset + rest.size();
        ByteArrayOutputStream p = new ByteArrayOutputStream();
        fixed(p, 0);
        p.write(20);
        fixed(p, 0);
        p.write(21);
        rest.writeBytes(p.toByteArray());
        int dicts = charset + rest.size();
        ByteArrayOutputStream fd = new ByteArrayOutputStream();
        fixed(fd, p.size());
        fixed(fd, priv);
        fd.write(18);
        index(rest, List.of(fd.toByteArray()));

        index(head, List.of(top(charset, select, shapes, dicts, n)));
        head.writeBytes(strings.toByteArray());
        head.writeBytes(rest.toByteArray());
        return head.toByteArray();
    }

    private byte[] top(int charset, int select, int shapes, int dicts, int n) {
        ByteArrayOutputStream t = new ByteArrayOutputStream();
        fixed(t, 391);   // "Adobe", "Identity", 0
        fixed(t, 392);
        fixed(t, 0);
        t.write(12);
        t.write(30);
        for (int v : bounds()) fixed(t, v);
        t.write(5);
        fixed(t, n);
        t.write(12);
        t.write(34);
        fixed(t, charset);
        t.write(15);
        fixed(t, select);
        t.write(12);
        t.write(37);
        fixed(t, shapes);
        t.write(17);
        fixed(t, dicts);
        t.write(12);
        t.write(36);
        return t.toByteArray();
    }

    /** Left, bottom, right and top of everything in the font, with up as up. */
    private int[] bounds() {
        return new int[]{(int) Math.floor(box.getMinX()), (int) Math.floor(-box.getMaxY()), (int) Math.ceil(box.getMaxX()), (int) Math.ceil(-box.getMinY())};
    }

    /** Writes the font as object {@code me}. */
    void write(PdfFile pdf, int me) throws IOException {
        // six letters in front say that it's part of a font, different for each one in the file
        StringBuilder tag = new StringBuilder();
        for (int i = 0, v = (face + name).hashCode() & 0x7FFFFFFF; i < 6; i++, v /= 26) tag.append((char) ('A' + v % 26));
        String full = tag + "+" + face;
        int file = pdf.stream("/Subtype /CIDFontType0C", compact(full));
        LineMetrics m = big.getLineMetrics("Hg", EVEN);
        int[] b = bounds();
        int about = pdf.object("<< /Type /FontDescriptor /FontName /" + full + " /Flags " + (big.isItalic() ? 68 : 4) + " /FontBBox [" + b[0] + " " + b[1] + " " + b[2] + " " + b[3]
                + "] /ItalicAngle " + (big.isItalic() ? -12 : 0) + " /Ascent " + Math.round(m.getAscent()) + " /Descent " + -Math.round(m.getDescent())
                + " /CapHeight " + Math.round(-big.createGlyphVector(EVEN, "H").getVisualBounds().getMinY()) + " /StemV " + (big.isBold() ? 140 : 80) + " /FontFile3 " + file + " 0 R >>");
        StringBuilder w = new StringBuilder("[1 [");
        for (int i = 1; i < glyphs.size(); i++) w.append(i > 1 ? " " : "").append(glyphs.get(i).width());
        w.append("]]");
        int letters = pdf.object("<< /Type /Font /Subtype /CIDFontType0 /BaseFont /" + full + " /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor "
                + about + " 0 R /DW 0 /W " + w + " >>");
        int words = pdf.stream("", meanings().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        pdf.object(me, "<< /Type /Font /Subtype /Type0 /BaseFont /" + full + "-Identity-H /Encoding /Identity-H /DescendantFonts [" + letters + " 0 R] /ToUnicode " + words + " 0 R >>");
    }

    /** The table that turns letters back into text, for searching and copying. */
    private String meanings() {
        StringBuilder s = new StringBuilder("""
                /CIDInit /ProcSet findresource begin
                12 dict begin
                begincmap
                /CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def
                /CMapName /Adobe-Identity-UCS def
                /CMapType 2 def
                1 begincodespacerange
                <0000> <FFFF>
                endcodespacerange
                """);
        List<Integer> known = new ArrayList<>();
        for (int i = 1; i < glyphs.size(); i++) if (glyphs.get(i).says() != null) known.add(i);
        for (int from = 0; from < known.size(); from += 100) {
            List<Integer> some = known.subList(from, Math.min(known.size(), from + 100));
            s.append(some.size()).append(" beginbfchar\n");
            for (int i : some) {
                s.append('<');
                PdfFile.hex(s, i);
                s.append("> <");
                PdfFile.hex(s, glyphs.get(i).says());
                s.append(">\n");
            }
            s.append("endbfchar\n");
        }
        return s.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n").toString();
    }
}
