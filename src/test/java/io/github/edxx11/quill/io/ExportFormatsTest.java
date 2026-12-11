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
        assertTrue(s.contains("/URI (https://example.com/a%20b)"));
        assertTrue(s.contains("/Outlines 5 0 R"));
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

    @Test
    void pdfText() {
        assertEquals("(caf\\351 \\(1\\) ?)", io.github.edxx11.quill.ui.PdfExport.winAnsiForTest("café (1) 日"));
    }

    @Test
    void newKindsByName() {
        assertEquals(Formats.Kind.TAR_GZ, Formats.Kind.byName("a.TGZ"));
        assertEquals(Formats.Kind.HTML, Formats.Kind.byName("a.htm"));
        assertEquals(Formats.Kind.GOOGLE, Formats.Kind.byName("Plan.gdoc"));
        assertEquals(Formats.Kind.TXT, Formats.sniff("# hi".getBytes(StandardCharsets.UTF_8), "notes.md"));
    }
}
