package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.model.Doc;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Writes a document as a PDF, page for page as it prints. Each page is a sharp picture of the printed page (so
 * every font, list marker and table looks exactly as in EDX Quill) with the text laid invisibly on top, so it can
 * be searched, selected and copied, plus clickable links, bookmarks for the headings, and the title and author.
 */
public final class PdfExport {

    /** Picture resolution: twice 96 per inch, 192 dpi, sharp on paper and on high-resolution screens. */
    private static final int SCALE = 2;
    private static final double PT = 0.75;   // points per 96-dpi pixel

    private PdfExport() {
    }

    private record PageInfo(List<PageLayout.Line> lines, List<PageLayout.Link> links) {
    }

    public static void write(Doc doc, OutputStream out) throws IOException {
        PageLayout layout = PageLayout.of(doc);
        int n = layout.pageCount();
        List<PageInfo> info = new ArrayList<>();
        List<PageLayout.Heading> headings = new ArrayList<>();
        PageLayout.onSwing(() -> {
            for (int i = 0; i < n; i++) info.add(new PageInfo(layout.lines(i), layout.links(i)));
            headings.addAll(layout.headings());
        });
        double wPt = layout.pageWidth() * PT;
        double hPt = layout.pageHeight() * PT;

        // object numbers: 1 catalog, 2 page tree, 3 font, 4 info, 5 outlines, then 3 per page, then links, then bookmarks
        int pageBase = 6;
        int linkBase = pageBase + 3 * n;
        int[] firstLink = new int[n + 1];
        int count = 0;
        for (int i = 0; i < n; i++) {
            firstLink[i] = linkBase + count;
            count += info.get(i).links().size();
        }
        firstLink[n] = linkBase + count;
        int markBase = linkBase + count;
        int total = markBase + headings.size() - 1;

        Pdf pdf = new Pdf(out, total);
        pdf.header();

        pdf.object(1, "<< /Type /Catalog /Pages 2 0 R" + (headings.isEmpty() ? "" : " /Outlines 5 0 R /PageMode /UseOutlines")
                + " /ViewerPreferences << /DisplayDocTitle true >> >>");
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(pageBase + 3 * i).append(" 0 R ");
        pdf.object(2, "<< /Type /Pages /Count " + n + " /Kids [" + kids.toString().strip() + "] >>");
        pdf.object(3, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
        String now = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").format(ZonedDateTime.now(ZoneOffset.UTC));
        Doc.Meta meta = doc.meta();
        pdf.object(4, "<< /Producer " + text("EDX Quill " + Main.VERSION) + " /Creator " + text("EDX Quill")
                + (meta.title().isBlank() ? "" : " /Title " + text(meta.title()))
                + (meta.author().isBlank() ? "" : " /Author " + text(meta.author()))
                + " /CreationDate (D:" + now + "Z) /ModDate (D:" + now + "Z) >>");
        if (headings.isEmpty()) {
            pdf.object(5, "<< /Type /Outlines /Count 0 >>");
        } else {
            pdf.object(5, "<< /Type /Outlines /First " + markBase + " 0 R /Last " + (markBase + headings.size() - 1)
                    + " 0 R /Count " + headings.size() + " >>");
        }

        Measure measure = new Measure();
        BufferedImage img = new BufferedImage(layout.pageWidth() * SCALE, layout.pageHeight() * SCALE, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < n; i++) {
            int page = pageBase + 3 * i;
            int index = i;
            PageLayout.onSwing(() -> {
                Graphics2D g = img.createGraphics();
                g.scale(SCALE, SCALE);
                layout.paint(g, index);
                g.dispose();
            });
            StringBuilder annots = new StringBuilder();
            for (int a = firstLink[i]; a < firstLink[i + 1]; a++) annots.append(a).append(" 0 R ");
            pdf.object(page, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + num(wPt) + " " + num(hPt) + "]"
                    + " /Resources << /Font << /F1 3 0 R >> /XObject << /Im1 " + (page + 2) + " 0 R >> >>"
                    + " /Contents " + (page + 1) + " 0 R"
                    + (annots.isEmpty() ? "" : " /Annots [" + annots.toString().strip() + "]") + " >>");
            pdf.stream(page + 1, "", content(info.get(i).lines(), wPt, hPt, measure).getBytes(StandardCharsets.ISO_8859_1), true);
            pdf.stream(page + 2, "/Type /XObject /Subtype /Image /Width " + img.getWidth() + " /Height " + img.getHeight()
                    + " /ColorSpace /DeviceRGB /BitsPerComponent 8", rgb(img), true);
        }
        int a = linkBase;
        for (int i = 0; i < n; i++) {
            for (PageLayout.Link l : info.get(i).links()) {
                Rectangle2D r = l.box();
                pdf.object(a++, "<< /Type /Annot /Subtype /Link /Border [0 0 0] /Rect [" + num(r.getX() * PT) + " "
                        + num(hPt - r.getMaxY() * PT) + " " + num(r.getMaxX() * PT) + " " + num(hPt - r.getY() * PT)
                        + "] /A << /S /URI /URI " + ascii(l.url()) + " >> >>");
            }
        }
        for (int h = 0; h < headings.size(); h++) {
            PageLayout.Heading hd = headings.get(h);
            int me = markBase + h;
            String title = (hd.level() > 1 ? "  ".repeat(hd.level() - 1) : "") + hd.text();
            pdf.object(me, "<< /Title " + text(title) + " /Parent 5 0 R"
                    + (h > 0 ? " /Prev " + (me - 1) + " 0 R" : "") + (h < headings.size() - 1 ? " /Next " + (me + 1) + " 0 R" : "")
                    + " /Dest [" + (pageBase + 3 * hd.page()) + " 0 R /XYZ 0 " + num(hPt - hd.y() * PT + 6) + " null] >>");
        }
        pdf.finish();
    }

    // ------------------------------------------------------------------------------------------ page content

    /** The page picture, and the invisible text over it (rendering mode 3: neither filled nor stroked). */
    private static String content(List<PageLayout.Line> lines, double wPt, double hPt, Measure measure) {
        StringBuilder c = new StringBuilder();
        c.append("q ").append(num(wPt)).append(" 0 0 ").append(num(hPt)).append(" 0 0 cm /Im1 Do Q\n");
        if (lines.isEmpty()) return c.toString();
        c.append("BT 3 Tr\n");
        for (PageLayout.Line l : lines) {
            Rectangle2D b = l.box();
            String t = l.text().strip();
            if (t.isEmpty()) continue;
            double size = Math.max(4, b.getHeight() * PT * 0.72);
            double x = b.getX() * PT;
            double baseline = hPt - (b.getY() + b.getHeight() * 0.78) * PT;
            double natural = measure.width(t, size);
            double scale = natural > 0 ? Math.max(20, Math.min(400, 100 * b.getWidth() * PT / natural)) : 100;
            c.append("/F1 ").append(num(size)).append(" Tf ").append(num(scale)).append(" Tz 1 0 0 1 ")
                    .append(num(x)).append(' ').append(num(baseline)).append(" Tm ").append(winAnsi(t)).append(" Tj\n");
        }
        c.append("ET\n");
        return c.toString();
    }

    /** How wide Helvetica sets a line, measured with a font that has its widths (Arial and its look-alikes). */
    private static final class Measure {
        private final Font font;
        private final FontRenderContext frc = new FontRenderContext(null, true, true);

        Measure() {
            String pick = "SansSerif";
            for (String f : new String[]{"Helvetica", "Arial", "Liberation Sans", "Arimo", "Nimbus Sans"}) {
                if (Theme.installed(f) != null) {
                    pick = Theme.installed(f);
                    break;
                }
            }
            font = new Font(pick, Font.PLAIN, 100);
        }

        double width(String s, double size) {
            return font.getStringBounds(s, frc).getWidth() * size / 100.0;
        }
    }

    private static byte[] rgb(BufferedImage img) {
        int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        byte[] out = new byte[px.length * 3];
        for (int i = 0, j = 0; i < px.length; i++) {
            int p = px[i];
            out[j++] = (byte) (p >> 16);
            out[j++] = (byte) (p >> 8);
            out[j++] = (byte) p;
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------ PDF strings

    static String num(double d) {
        if (Math.abs(d - Math.rint(d)) < 0.005) return String.valueOf((long) Math.rint(d));
        return String.format(Locale.ROOT, "%.2f", d);
    }

    /** A text string for titles and bookmarks: UTF-16 with a byte-order mark, in hex. */
    static String text(String s) {
        StringBuilder b = new StringBuilder("<FEFF");
        for (byte x : s.getBytes(StandardCharsets.UTF_16BE)) b.append(String.format("%02X", x & 0xFF));
        return b.append('>').toString();
    }

    /** An ASCII string (link addresses), escaped. */
    static String ascii(String s) {
        StringBuilder b = new StringBuilder("(");
        for (char ch : s.toCharArray()) {
            if (ch == '(' || ch == ')' || ch == '\\') b.append('\\').append(ch);
            else if (ch <= 32 || ch > 126) {
                // URIs stay ASCII: spaces and other characters as %XX of their UTF-8 bytes
                for (byte x : String.valueOf(ch).getBytes(StandardCharsets.UTF_8)) b.append(String.format("%%%02X", x & 0xFF));
            }
            else b.append(ch);
        }
        return b.append(')').toString();
    }

    /** For tests: the WinAnsi string for {@code s}. */
    public static String winAnsiForTest(String s) {
        return winAnsi(s);
    }

    private static final Charset CP1252 = Charset.forName("windows-1252");

    /** Text in Helvetica's WinAnsi encoding: other characters become ? (they still show in the picture). */
    static String winAnsi(String s) {
        CharsetEncoder enc = CP1252.newEncoder().onUnmappableCharacter(CodingErrorAction.REPLACE).onMalformedInput(CodingErrorAction.REPLACE)
                .replaceWith(new byte[]{'?'});
        byte[] bytes;
        try {
            var bb = enc.encode(java.nio.CharBuffer.wrap(s));
            bytes = new byte[bb.remaining()];
            bb.get(bytes);
        } catch (java.nio.charset.CharacterCodingException e) {
            bytes = s.replaceAll("[^\\x20-\\x7e]", "?").getBytes(StandardCharsets.US_ASCII);
        }
        StringBuilder b = new StringBuilder("(");
        for (byte x : bytes) {
            int v = x & 0xFF;
            if (v == '(' || v == ')' || v == '\\') b.append('\\').append((char) v);
            else if (v < 32 || v > 126) b.append(String.format("\\%03o", v));
            else b.append((char) v);
        }
        return b.append(')').toString();
    }

    // ------------------------------------------------------------------------------------------ the file

    /** Writes numbered objects straight to the output, remembering where each starts for the cross-reference table. */
    private static final class Pdf {
        private final OutputStream out;
        private final long[] offsets;
        private long pos;

        Pdf(OutputStream out, int objects) {
            this.out = out;
            this.offsets = new long[objects + 1];
        }

        private void raw(byte[] b) throws IOException {
            out.write(b);
            pos += b.length;
        }

        private void raw(String s) throws IOException {
            raw(s.getBytes(StandardCharsets.ISO_8859_1));
        }

        void header() throws IOException {
            raw("%PDF-1.4\n");
            raw(new byte[]{'%', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'});
        }

        void object(int n, String body) throws IOException {
            offsets[n] = pos;
            raw(n + " 0 obj\n" + body + "\nendobj\n");
        }

        void stream(int n, String dict, byte[] data, boolean compress) throws IOException {
            byte[] body = data;
            String filter = "";
            if (compress) {
                ByteArrayOutputStream z = new ByteArrayOutputStream(Math.max(1024, data.length / 8));
                Deflater d = new Deflater(6);
                try (DeflaterOutputStream dz = new DeflaterOutputStream(z, d, 1 << 16)) {
                    dz.write(data);
                } finally {
                    d.end();
                }
                body = z.toByteArray();
                filter = " /Filter /FlateDecode";
            }
            offsets[n] = pos;
            raw(n + " 0 obj\n<< " + dict + filter + " /Length " + body.length + " >>\nstream\n");
            raw(body);
            raw("\nendstream\nendobj\n");
        }

        void finish() throws IOException {
            long xref = pos;
            StringBuilder x = new StringBuilder("xref\n0 " + offsets.length + "\n0000000000 65535 f \n");
            for (int i = 1; i < offsets.length; i++) x.append(String.format("%010d 00000 n \n", offsets[i]));
            raw(x.toString());
            raw("trailer\n<< /Size " + offsets.length + " /Root 1 0 R /Info 4 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
            out.flush();
        }
    }
}
