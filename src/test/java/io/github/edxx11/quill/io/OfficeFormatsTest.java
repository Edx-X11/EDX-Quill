package io.github.edxx11.quill.io;

import io.github.edxx11.quill.OfficeSample;
import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pictures, footnotes, comments, colours, spacing and page setup survive every format that can hold them. */
class OfficeFormatsTest {

    /** Compares block by block, so a failure names the block that changed. */
    private static void same(Doc want, Doc got) {
        for (int i = 0; i < Math.min(want.body().size(), got.body().size()); i++) assertEquals(want.body().get(i), got.body().get(i), "block " + i);
        assertEquals(want.body().size(), got.body().size());
        assertEquals(want.meta(), got.meta());
    }

    @Test
    void json() {
        same(OfficeSample.doc(), QuillJson.read(QuillJson.write(OfficeSample.doc())));
        assertTrue(QuillJson.write(OfficeSample.doc()).contains("\"version\": 2"));
        // documents without anything new still open in EDX Quill 1.0
        assertTrue(QuillJson.write(Samples.everything()).contains("\"version\": 1"));
    }

    @Test
    void docx() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxWriter.write(OfficeSample.doc(), out);
        same(OfficeSample.doc(), DocxReader.read(new ByteArrayInputStream(out.toByteArray())));
    }

    @Test
    void odt() throws IOException {
        for (Doc d : List.of(OfficeSample.doc(), Samples.everything())) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            OdtWriter.write(d, out);
            assertEquals(Formats.Kind.ODT, Formats.sniff(out.toByteArray(), "x.zip"));
            same(d, OdtReader.read(out.toByteArray()));
        }
    }

    @Test
    void htmlKeepsTheLook() {
        String html = WebExport.html(OfficeSample.doc());
        assertTrue(html.contains("<img src=\"data:image/png;base64,"));
        assertTrue(html.contains("<sup>2</sup>") && html.contains("<sub>2</sub>"));
        assertTrue(html.contains("color:#c00000") && html.contains("background-color:#ffff00"));
        assertTrue(html.contains("href=\"#note-2\"") && html.contains("id=\"note-2\""));
        assertTrue(html.contains("<a href=\"#h-1\">Pictures</a>") && html.contains("<h1 id=\"h-1\">Pictures</h1>"));
        Doc back = HtmlReader.read(html);
        List<Run> runs = back.paragraphs().stream().flatMap(p -> p.runs().stream()).toList();
        assertEquals(3, runs.stream().filter(r -> r.inline() instanceof Picture).count());
        assertTrue(runs.stream().anyMatch(r -> r.text().equals("Red") && "C00000".equals(r.color())));
        assertTrue(runs.stream().anyMatch(r -> r.text().equals("2") && r.has(Mark.SUPERSCRIPT)));
        assertTrue(back.body().stream().anyMatch(b -> b instanceof Block.Table t && t.header() && "D9EAD3".equals(t.fill(1, 1))));
        assertTrue(back.body().stream().anyMatch(b -> b instanceof Block.Para p && p.style() == Style.CHECKLIST && p.format().checked()));
    }

    @Test
    void markdownAndTextKeepNotes() {
        String md = WebExport.markdown(OfficeSample.doc());
        assertTrue(md.contains("A claim[^1] and another[^2]."));
        assertTrue(md.contains("[^2]: Second source"));
        assertTrue(md.contains("- [x] Done") && md.contains("- [ ] To do"));
        String txt = new String(TextIO.write(OfficeSample.doc()), StandardCharsets.UTF_8);
        assertTrue(txt.contains("[1] Its source, p. 4 <&>"), txt);
        assertFalse(txt.contains("\uFFFC"));
    }

    @Test
    void pastedWebContent() {
        // the shape of what Google Docs puts on the clipboard
        Doc d = HtmlReader.read("""
                <meta charset='utf-8'><b style="font-weight:normal;" id="docs-internal-guid"><h2 dir="ltr"><span style="font-size:16pt;color:#000000;font-weight:400;">Plan</span></h2>
                <p dir="ltr" style="text-align:center"><span style="font-size:11pt;color:#000000;font-weight:700">Bold</span><span style="font-size:11pt;color:#ff0000"> red</span></p>
                <ul><li>one<ul><li>inner</li></ul></li><li>two</li></ul><ol><li><p>first</p></li></ol>
                <table><tr><td style="background-color:#fff2cc">a</td><td>b</td></tr></table><p>1 &lt; 2 &amp; <a href="javascript:alert(1)">bad</a> <a href="https://e.com">good</a></p>
                <img src="https://example.com/x.png" alt="A cat"><script>alert(1)</script></b>""");
        List<Block> b = d.body();
        Block.Para h = (Block.Para) b.get(0);
        assertEquals(Style.HEADING2, h.style());
        Block.Para p = (Block.Para) b.get(1);
        assertEquals(Align.CENTER, p.align());
        assertEquals(List.of(Run.of("Bold", Mark.BOLD), Run.plain(" red").withColors("FF0000", null)), p.runs());
        assertEquals("one inner two first".split(" ").length, b.stream().filter(x -> x instanceof Block.Para q && q.style().isList()).count());
        assertEquals(1, ((Block.Para) b.get(3)).level());
        assertEquals(Style.NUMBERED, ((Block.Para) b.get(5)).style());
        assertEquals("FFF2CC", ((Block.Table) b.get(6)).fill(0, 0));
        Block.Para links = (Block.Para) b.get(7);
        assertEquals("1 < 2 & bad good", links.text());
        assertNull(links.runs().getFirst().link());
        assertEquals("https://e.com", links.runs().getLast().link());
        assertEquals("[A cat]", ((Block.Para) b.get(8)).text());
        assertEquals(9, b.size());
    }

    @Test
    void brokenHtmlStillReads() {
        assertEquals("a b", HtmlReader.read("<p>a <b>b").plainText().strip());
        assertEquals("x < y", HtmlReader.read("x < y").plainText().strip());
        assertDoesNotThrow(() -> HtmlReader.read("<table><tr><td>a<table><td>b</table><li>c</td"));
        assertDoesNotThrow(() -> HtmlReader.read("</p></td></table><<><a href='"));
        assertDoesNotThrow(() -> HtmlReader.read("<img src='data:image/png;base64,AAAA'><font color=zzz size=>q"));
    }

    @Test
    void sidewaysPhotosAreTurned() throws IOException {
        // a 4x2 JPEG with EXIF orientation 6: shown 2 wide, 4 tall
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(40, 20, java.awt.image.BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream j = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "jpeg", j);
        byte[] jpeg = j.toByteArray();
        byte[] exif = {(byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(jpeg, 0, 2);
        all.write(exif);
        all.write(jpeg, 2, jpeg.length - 2);
        assertEquals(6, Pictures.orientation(all.toByteArray()));
        Picture p = Pictures.of(all.toByteArray(), "", 500, 500);
        assertEquals(15f, p.width());
        assertEquals(30f, p.height());
        assertEquals(1, Pictures.orientation(p.data()));
    }

    @Test
    void picturesNotUnderstoodAreRefusedKindly() {
        IOException webp = assertThrows(IOException.class, () -> Pictures.of("RIFF....WEBPVP8 ....".getBytes(StandardCharsets.US_ASCII), "", 100, 100));
        assertTrue(webp.getMessage().contains("WebP"));
        assertThrows(IOException.class, () -> Pictures.of(new byte[]{1, 2, 3}, "", 100, 100));
    }

    @Test
    void bigPicturesAreFitted() throws IOException {
        Picture p = Pictures.of(OfficeSample.png(2000, 1000), "wide", 450, 600);
        assertEquals(450f, p.width());
        assertEquals(225f, p.height());
        assertEquals("[wide]", Run.of(p).plainText());
        assertEquals("", Run.of(new Note("n")).plainText());
        assertTrue(Base64.getEncoder().encodeToString(p.data()).startsWith("iVBOR"));
    }
}
