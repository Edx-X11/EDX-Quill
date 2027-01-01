package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Tracked changes, and noticing what a file holds that can't be kept. */
class WordExtrasTest {

    @TempDir
    Path tmp;

    private static byte[] word(String body) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("word/document.xml"));
            z.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\"" + DocxWriter.W + "\" xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\"><w:body>"
                    + body + "</w:body></w:document>").getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    private static final String TRACKED = "<w:p><w:r><w:t xml:space=\"preserve\">The </w:t></w:r><w:del w:id=\"1\" w:author=\"Ana\"><w:r><w:delText xml:space=\"preserve\">old </w:delText></w:r></w:del>"
            + "<w:ins w:id=\"2\" w:author=\"Ben\"><w:r><w:t xml:space=\"preserve\">new </w:t></w:r></w:ins>"
            + "<w:r><w:rPr><w:b/><w:rPrChange w:id=\"3\" w:author=\"Ana\"><w:rPr><w:i/></w:rPr></w:rPrChange></w:rPr><w:t>plan</w:t></w:r></w:p>"
            + "<w:p><w:pPr><w:rPr><w:del w:id=\"4\" w:author=\"Ana\"/></w:rPr></w:pPr><w:del w:id=\"5\" w:author=\"Ana\"><w:r><w:delText>Gone</w:delText></w:r></w:del></w:p>"
            + "<w:tbl><w:tr><w:tc><w:p><w:r><w:t>kept</w:t></w:r></w:p></w:tc></w:tr>"
            + "<w:tr><w:trPr><w:del w:id=\"6\" w:author=\"Ana\"/></w:trPr><w:tc><w:p><w:del w:id=\"7\" w:author=\"Ana\"><w:r><w:delText>row</w:delText></w:r></w:del></w:p></w:tc></w:tr></w:tbl>"
            + "<w:p><w:r><w:t>End</w:t></w:r></w:p>";

    private static Doc read(WordExtras.Changes c) throws IOException {
        return DocxReader.read(new ByteArrayInputStream(word(TRACKED)), c);
    }

    @Test
    void changesThreeWays() throws IOException {
        Doc now = read(WordExtras.Changes.ACCEPTED);
        assertEquals("The new plan\nkept\nEnd", now.plainText().strip());
        assertEquals(3, now.body().size());
        Run plan = ((Block.Para) now.body().getFirst()).runs().getLast();
        assertTrue(plan.marks().contains(Mark.BOLD) && !plan.marks().contains(Mark.ITALIC), "formatting from before the change leaked in");

        Doc before = read(WordExtras.Changes.ORIGINAL);
        assertEquals("The old plan", ((Block.Para) before.body().getFirst()).text());
        assertEquals("Gone", ((Block.Para) before.body().get(1)).text());
        assertEquals(2, ((Block.Table) before.body().get(2)).rows().size());

        List<Run> marked = ((Block.Para) read(WordExtras.Changes.MARKED).body().getFirst()).runs();
        assertEquals("old ", marked.get(1).text());
        assertTrue(marked.get(1).marks().contains(Mark.STRIKE));
        assertNotNull(marked.get(1).color());
        assertEquals("new ", marked.get(2).text());
        assertTrue(marked.get(2).marks().contains(Mark.UNDERLINE));
    }

    @Test
    void noticesWhatWouldBeLost() throws IOException {
        WordExtras x = WordExtras.of(word(TRACKED), Formats.Kind.DOCX);
        assertEquals(7, x.changes());
        assertEquals(List.of("Ana", "Ben"), x.people());
        assertEquals("tracked changes", x.list());
        x = WordExtras.of(word("<w:p><m:oMath/></w:p><w:tbl><w:tr><w:tc><w:tbl><w:tr><w:tc><w:p/></w:tc></w:tr></w:tbl><w:p/></w:tc></w:tr></w:tbl><w:sectPr><w:cols w:num=\"2\"/></w:sectPr>"), Formats.Kind.DOCX);
        assertEquals("equations, tables inside tables and columns", x.list());
        assertTrue(x.any());
    }

    @Test
    void ownFilesAreFine() throws IOException {
        for (Formats.Kind k : List.of(Formats.Kind.DOCX, Formats.Kind.ODT)) {
            Path f = tmp.resolve("own" + k.extension);
            Formats.save(Samples.everything(), f, k);
            assertEquals("", Formats.open(f).extras().list(), k.label);
        }
    }

    @Test
    void originalIsKept() throws IOException {
        Path f = tmp.resolve("Report.docx");
        Files.write(f, new byte[]{1, 2});
        assertEquals("Report (original).docx", Formats.keepOriginal(f).getFileName().toString());
        assertEquals("Report (original 2).docx", Formats.keepOriginal(f).getFileName().toString());
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(tmp.resolve("Report (original).docx")));
    }
}
