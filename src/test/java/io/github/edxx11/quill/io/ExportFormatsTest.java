package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

class ExportFormatsTest {

    private static Doc small() {
        return new Doc(new Doc.Meta("Notes & <things>", "E_DX", Doc.PageSize.A4, 1440), List.of(
                new Block.Para(Style.HEADING1, Align.LEFT, 0, List.of(Run.plain("Plan"))),
                new Block.Para(Style.NORMAL, Align.CENTER, 0, List.of(Run.plain("a "), new Run("bold", EnumSet.of(Mark.BOLD), null),
                        Run.plain(" "), new Run("link", Set.of(), "https://example.com/a b"), Run.plain(" 1 < 2 *not italic*"))),
                new Block.Para(Style.BULLET, Align.LEFT, 0, List.of(Run.plain("one"))),
                new Block.Para(Style.BULLET, Align.LEFT, 1, List.of(Run.plain("inner"))),
                new Block.Para(Style.NUMBERED, Align.LEFT, 0, List.of(Run.plain("first"))),
                new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("# not a heading"))),
                new Block.Para(Style.CODE, Align.LEFT, 0, List.of(Run.plain("x = 1"))),
                new Block.Para(Style.CODE, Align.LEFT, 0, List.of(Run.plain("y = 2"))),
                new Block.PageBreak(),
                new Block.Table(List.of(List.of(List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("a|b")))),
                        List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("c")))))))));
    }

    @Test
    void markdown() {
        String md = WebExport.markdown(small());
        assertTrue(md.startsWith("# Plan\n\n"), md);
        assertTrue(md.contains("a **bold** [link](https://example.com/a%20b) 1 \\< 2 \\*not italic\\*"), md);
        assertTrue(md.contains("- one\n   - inner\n1. first\n"), md);
        assertTrue(md.contains("\\# not a heading"), md);
        assertTrue(md.contains("```\nx = 1\ny = 2\n```"), md);
        assertTrue(md.contains("---"), md);
        assertTrue(md.contains("| a\\|b | c |\n| --- | --- |"), md);
    }

    @Test
    void html() {
        String h = WebExport.html(small());
        assertTrue(h.contains("<title>Notes &amp; &lt;things&gt;</title>"), h);
        assertTrue(h.contains("<meta name=\"author\" content=\"E_DX\">"), h);
        assertTrue(h.contains("<h1>Plan</h1>"), h);
        assertTrue(h.contains("<p style=\"text-align:center\">a <strong>bold</strong> <a href=\"https://example.com/a b\">link</a> 1 &lt; 2 *not italic*</p>"), h);
        assertTrue(h.contains("<ul>\n  <li>one\n  <ul>\n    <li>inner</li>\n  </ul>\n</li>\n</ul>\n<ol>"), h);
        assertTrue(h.contains("<pre><code>x = 1\ny = 2</code></pre>"), h);
        assertTrue(h.contains("<hr class=\"page-break\">"), h);
        assertTrue(h.contains("<td>a|b</td><td>c</td>"), h);
    }

    @Test
    void tarHeadersAreValid() {
        byte[] h = ArchiveExport.header("notes/notes.txt", 1234, 1_700_000_000L, '0');
        assertEquals(512, h.length);
        long sum = 0;
        for (int i = 0; i < 512; i++) sum += (i >= 148 && i < 156) ? ' ' : (h[i] & 0xFF);
        assertEquals(sum, Long.parseLong(new String(h, 148, 6, StandardCharsets.US_ASCII).trim(), 8));
        assertEquals(1234, Long.parseLong(new String(h, 124, 11, StandardCharsets.US_ASCII), 8));
        assertEquals("ustar", new String(h, 257, 5, StandardCharsets.US_ASCII));
        assertEquals("ok_name", ArchiveExport.safe("ok/name"));
        assertEquals("document", ArchiveExport.safe(".."));
        assertTrue(ArchiveExport.safe("é".repeat(60)).getBytes(StandardCharsets.UTF_8).length <= 40);
    }

    @Test
    void archivesHoldEveryFormatAndOpenAgain() throws Exception {
        Doc d = Samples.everything();
        Path dir = Files.createTempDirectory("quill");
        Path zip = dir.resolve("My notes.zip");
        Formats.save(d, zip, Formats.Kind.ZIP);
        Doc back = Formats.open(zip).doc();
        assertEquals(d.body(), back.body());
        Path tgz = dir.resolve("My notes.tar.gz");
        Formats.save(d, tgz, Formats.Kind.TAR_GZ);
        List<String> names = new java.util.ArrayList<>();
        try (GZIPInputStream in = new GZIPInputStream(Files.newInputStream(tgz))) {
            byte[] all = in.readAllBytes();
            for (int at = 0; at + 512 <= all.length; ) {
                String name = new String(all, at, 100, StandardCharsets.UTF_8).replace("\0", "");
                if (name.isEmpty()) break;
                long size = Long.parseLong(new String(all, at + 124, 11, StandardCharsets.US_ASCII), 8);
                names.add(name);
                at += 512 + (int) ((size + 511) / 512 * 512);
            }
        }
        assertEquals(List.of("My notes/", "My notes/My notes.docx", "My notes/My notes.pdf", "My notes/My notes.quill.json",
                "My notes/My notes.md", "My notes/My notes.txt"), names);
        assertThrows(java.io.IOException.class, () -> Formats.open(tgz));
    }

    @Test
    void pdfIsWellFormed() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        io.github.edxx11.quill.ui.PdfExport.write(small(), out);
        byte[] pdf = out.toByteArray();
        String s = new String(pdf, StandardCharsets.ISO_8859_1);
        assertTrue(s.startsWith("%PDF-1.4"));
        assertTrue(s.endsWith("%%EOF\n"));
        assertEquals(2, s.split("/Type /Page /Parent", -1).length - 1, "the page break makes two pages");
        assertFalse(s.contains("/Subtype /Image"), "text and tables aren't pictures");
        assertTrue(s.contains("/URI (https://example.com/a%20b)"));
        assertTrue(s.contains("/Outlines "));
        // every cross-reference entry points at its object
        int xref = Integer.parseInt(s.substring(s.lastIndexOf("startxref") + 10).strip().split("\\s")[0]);
        String[] rows = s.substring(xref).split("\n");
        int count = Integer.parseInt(rows[1].split(" ")[1]);
        for (int n = 1; n < count; n++) {
            int at = Integer.parseInt(rows[2 + n].substring(0, 10));
            assertTrue(s.startsWith(n + " 0 obj", at), "object " + n);
        }
        assertEquals(Formats.Kind.PDF, Formats.sniff(pdf, "x.bin"));
    }

    /** Every stream of a PDF, unpacked. */
    private static List<String> streams(byte[] pdf) throws Exception {
        String s = new String(pdf, StandardCharsets.ISO_8859_1);
        List<String> out = new java.util.ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("/Length (\\d+) >>\nstream\n").matcher(s);
        while (m.find()) {
            byte[] body = java.util.Arrays.copyOfRange(pdf, m.end(), m.end() + Integer.parseInt(m.group(1)));
            boolean packed = s.substring(s.lastIndexOf(" obj\n", m.start()), m.start()).contains("/FlateDecode");
            out.add(new String(packed ? new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(body)).readAllBytes() : body, StandardCharsets.ISO_8859_1));
        }
        return out;
    }

    /** What the page's letters say, going by the font's own table, as a PDF reader copies them. */
    private static String copied(byte[] pdf) throws Exception {
        List<String> all = streams(pdf);
        java.util.Map<Integer, String> table = new java.util.HashMap<>();
        StringBuilder out = new StringBuilder();
        // a document in one font: one table
        for (String s : all) {
            if (!s.contains("beginbfchar")) continue;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("<(\\w{4})> <(\\w+)>\n").matcher(s);
            while (m.find()) {
                StringBuilder t = new StringBuilder();
                for (int i = 0; i < m.group(2).length(); i += 4) t.append((char) Integer.parseInt(m.group(2).substring(i, i + 4), 16));
                table.put(Integer.parseInt(m.group(1), 16), t.toString());
            }
        }
        for (String s : all) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[(.*?)] TJ").matcher(s);
            while (m.find()) {
                java.util.regex.Matcher letter = java.util.regex.Pattern.compile("[0-9A-F]{4}(?=[0-9A-F]*>)").matcher(m.group(1));
                while (letter.find()) out.append(table.get(Integer.parseInt(letter.group(), 16)));
                out.append('\n');
            }
        }
        return out.toString();
    }

    private static byte[] pdf(Block... blocks) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        io.github.edxx11.quill.ui.PdfExport.write(new Doc(Doc.Meta.DEFAULT, List.of(blocks)), out);
        return out.toByteArray();
    }

    @Test
    void pdfTextIsRealText() throws Exception {
        assertEquals("caf\u00e9 (1) \u017c\u00f3\u0142\u0107 \u2013 \u20ac5\n", copied(pdf(Block.Para.of(Style.NORMAL, "caf\u00e9 (1) \u017c\u00f3\u0142\u0107 \u2013 \u20ac5"))));
    }

    @Test
    void pdfSaysEachLineOnce() throws Exception {
        Block[] many = new Block[120];
        for (int i = 0; i < many.length; i++) many[i] = Block.Para.of(Style.NORMAL, "Line-" + (i + 100) + ".");
        String text = copied(pdf(many));
        for (int i = 0; i < many.length; i++) {
            String line = "Line-" + (i + 100) + ".";
            assertEquals(text.indexOf(line), text.lastIndexOf(line), "said twice: " + line);
            assertTrue(text.contains(line), "missing: " + line);
        }
    }

    @Test
    void pdfKeepsAPhotoAsItIs() throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(64, 40, java.awt.image.BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream jpg = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "jpg", jpg);
        var photo = Run.of(new io.github.edxx11.quill.model.Picture(jpg.toByteArray(), null, 64, 40, ""));
        String s = new String(pdf(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(photo)), new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(photo))), StandardCharsets.ISO_8859_1);
        assertTrue(s.contains(jpg.toString(StandardCharsets.ISO_8859_1)));
        assertEquals(s.indexOf("/DCTDecode"), s.lastIndexOf("/DCTDecode"), "used twice, kept once");
    }

    @Test
    void pdfContentsLeadToTheirHeadings() throws Exception {
        String s = new String(pdf(new Block.Contents(), Block.Para.of(Style.HEADING1, "One"), Block.Para.of(Style.HEADING2, "Two"), new Block.PageBreak(), Block.Para.of(Style.HEADING1, "Three")), StandardCharsets.ISO_8859_1);
        assertEquals(3, s.split("/Subtype /Link /Border \\[0 0 0] /Rect \\[[^]]*] /Dest", -1).length - 1);
        assertTrue(s.contains("/Count 1 /Dest"), "the smaller heading is under the bigger one");
    }

    @Test
    void newKindsByName() {
        assertEquals(Formats.Kind.TAR_GZ, Formats.Kind.byName("a.TGZ"));
        assertEquals(Formats.Kind.HTML, Formats.Kind.byName("a.htm"));
        assertEquals(Formats.Kind.GOOGLE, Formats.Kind.byName("Plan.gdoc"));
        assertEquals(Formats.Kind.TXT, Formats.sniff("# hi".getBytes(StandardCharsets.UTF_8), "notes.md"));
    }
}
