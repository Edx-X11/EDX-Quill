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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class DocxTest {

    static byte[] docx(Doc d) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxWriter.write(d, out);
        return out.toByteArray();
    }

    static Doc read(byte[] b) throws IOException {
        return DocxReader.read(new ByteArrayInputStream(b));
    }

    @Test
    void fontsAndSizesRoundTrip() throws Exception {
        Doc d = new Doc(Doc.Meta.DEFAULT, List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(
                new Run("Georgia ", Set.of(), null, "Georgia", 0f),
                new Run("big & bold", EnumSet.of(Mark.BOLD, Mark.UNDERLINE), null, "Times \"New\" <Roman>", 20.5f),
                new Run(" eleven", Set.of(), null, null, 11f)))));
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        DocxWriter.write(d, out);
        Doc back = DocxReader.read(new java.io.ByteArrayInputStream(out.toByteArray()));
        List<Run> runs = ((Block.Para) back.body().getFirst()).runs();
        assertEquals("Georgia", runs.get(0).font());
        assertEquals("Times \"New\" <Roman>", runs.get(1).font());
        assertEquals(20.5f, runs.get(1).size());
        assertTrue(runs.get(1).has(Mark.UNDERLINE));
        assertEquals(0f, runs.get(2).size(), "the body size is no choice");
        assertEquals(d, back);
        assertEquals(d, io.github.edxx11.quill.io.QuillJson.read(QuillJson.write(d)));
    }

    @Test
    void lineBreaksKeepFormatting() throws Exception {
        String body = "<w:p><w:r><w:rPr><w:b/><w:sz w:val=\"28\"/></w:rPr><w:t>one</w:t><w:br/><w:t>two</w:t></w:r></w:p>";
        Doc d = read(handMade(body));
        assertEquals(1, d.body().size(), "a line break doesn't end the paragraph");
        List<Run> runs = ((Block.Para) d.body().getFirst()).runs();
        assertEquals(List.of("one", "\n", "two"), runs.stream().map(Run::plainText).toList());
        Run two = runs.getLast();
        assertTrue(two.has(Mark.BOLD));
        assertEquals(14f, two.size());
    }

    @Test
    void everythingSurvivesARoundTrip() throws IOException {
        Doc d = Samples.everything();
        Doc back = read(docx(d));
        assertEquals(d.meta(), back.meta());
        assertEquals(d.body().size(), back.body().size(), "same number of blocks");
        for (int i = 0; i < d.body().size(); i++) assertEquals(d.body().get(i), back.body().get(i), "block " + i);
    }

    @Test
    void tablesNextToTablesAndAtTheEnd() throws IOException {
        Block.Table t = new Block.Table(List.of(List.of(List.of(Block.Para.of("x")))));
        for (List<Block> body : List.<List<Block>>of(List.of(t), List.of(t, t), List.of(Block.Para.of("a"), t, new Block.PageBreak(), t))) {
            Doc d = new Doc(Doc.Meta.DEFAULT, body);
            assertEquals(d, read(docx(d)), body.toString());
        }
    }

    @Test
    void twoRoundTripsChangeNothing() throws IOException {
        Doc once = read(docx(Samples.everything()));
        assertEquals(once, read(docx(once)));
    }

    @Test
    void controlCharactersNeverReachTheXml() throws IOException {
        Doc d = new Doc(Doc.Meta.DEFAULT, List.of(Block.Para.of("bell\u0007 null\u0000 escape\u001B ok")));
        byte[] b = docx(d);
        assertEquals("bell null escape ok", read(b).body().getFirst() instanceof Block.Para p ? p.text() : null);
    }

    @Test
    void writesAValidPackage() throws IOException {
        byte[] b = docx(Samples.everything());
        List<String> names = new java.util.ArrayList<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(b))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                names.add(e.getName());
                byte[] xml = z.readAllBytes();
                // every part must be well-formed XML
                assertDoesNotThrow(() -> {
                    var x = DocxReader.xml(xml);
                    while (x.hasNext()) x.next();
                    return null;
                });
            }
        }
        assertEquals("[Content_Types].xml", names.getFirst());
        assertTrue(names.containsAll(List.of("_rels/.rels", "word/document.xml", "word/styles.xml", "word/numbering.xml",
                "word/_rels/document.xml.rels", "docProps/core.xml")));
    }

    @Test
    void readsPythonDocxAndLibreOfficeFiles() throws IOException {
        for (String name : List.of("corpus.docx", "corpus-libreoffice.docx")) {
            Doc d = read(Samples.resource(name));
            List<Block> b = d.body();
            assertEquals(Style.TITLE, ((Block.Para) b.get(0)).style(), name);
            assertEquals("The Corpus Title", ((Block.Para) b.get(0)).text(), name);
            assertEquals(Style.HEADING1, ((Block.Para) b.get(1)).style(), name);
            Block.Para marks = (Block.Para) b.get(2);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("bold") && r.has(Mark.BOLD)), name);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("italic") && r.has(Mark.ITALIC)), name);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("under") && r.has(Mark.UNDERLINE)), name);
            assertTrue(marks.runs().stream().anyMatch(r -> r.text().equals("struck") && r.has(Mark.STRIKE)), name);
            assertTrue(marks.text().contains("\tTabbed."), name);
            assertEquals(Style.BULLET, ((Block.Para) b.get(4)).style(), name);
            assertEquals(Style.NUMBERED, ((Block.Para) b.get(6)).style(), name);
            assertEquals(Align.CENTER, ((Block.Para) b.get(8)).align(), name);
            assertEquals(Style.QUOTE, ((Block.Para) b.get(9)).style(), name);
            Block.Table t = (Block.Table) b.get(10);
            assertEquals(2, t.rows().size(), name);
            assertEquals("r1c2", Block.Table.cellText(t.rows().get(1).get(2)), name);
            assertEquals("After the table: café, naïve, “quotes”, emoji 🐑, 日本語", ((Block.Para) b.get(11)).text(), name);
            assertInstanceOf(b.get(13), Block.PageBreak.class, name);
            assertEquals(Style.HEADING3, ((Block.Para) b.getLast()).style(), name);
        }
    }

    private static void assertInstanceOf(Object o, Class<?> c, String m) {
        assertTrue(c.isInstance(o), m + ": expected " + c.getSimpleName() + " but was " + o);
    }

    /** A hand-written document with the awkward parts of real Word files. */
    @Test
    void handlesFieldsDeletionsLineBreaksAndBadBooleans() throws IOException {
        String body = """
                <w:p><w:r><w:t>Page </w:t></w:r><w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText> PAGE </w:instrText></w:r>
                <w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t>7</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r>
                <w:del><w:r><w:delText>gone</w:delText></w:r></w:del><w:ins><w:r><w:t> added</w:t></w:r></w:ins></w:p>
                <w:p><w:r><w:rPr><w:b w:val="0"/><w:i w:val="false"/><w:u w:val="none"/></w:rPr><w:t>not bold</w:t></w:r></w:p>
                <w:p><w:r><w:t>line one</w:t><w:br/><w:t>line two</w:t></w:r></w:p>
                <w:p><w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText>TOC</w:instrText></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r><w:r><w:t>after field</w:t></w:r></w:p>
                <w:p><w:r><w:drawing><wp:inline xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"/></w:drawing></w:r></w:p>
                """;
        Doc d = read(handMade(body));
        List<String> texts = d.body().stream().map(b -> ((Block.Para) b).text()).toList();
        assertEquals(List.of("Page 7 added", "not bold", "line one\nline two", "after field", "[image]"), texts);
        assertTrue(((Block.Para) d.body().get(1)).runs().getFirst().marks().isEmpty());
    }

    /** Content controls, smart tags, custom XML, alternate content and tab stops, as Word 2016+ writes them. */
    @Test
    void readsWordsNewerWrappers() throws IOException {
        String body = """
                <w:sdt><w:sdtPr><w:alias w:val="Title"/></w:sdtPr><w:sdtContent><w:p><w:r><w:t>In a content control</w:t></w:r></w:p></w:sdtContent></w:sdt>
                <w:p><w:pPr><w:tabs><w:tab w:val="left" w:pos="720"/></w:tabs><w:rPr><w:b/></w:rPr></w:pPr>
                  <w:smartTag w:element="place"><w:r><w:t>Glasgow</w:t></w:r></w:smartTag><w:customXml w:element="x"><w:r><w:t> city</w:t></w:r></w:customXml></w:p>
                <w:p><mc:AlternateContent xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006"><mc:Choice Requires="w14"><w:r><w:t>new</w:t></w:r></mc:Choice><mc:Fallback><w:r><w:t>old</w:t></w:r></mc:Fallback></mc:AlternateContent></w:p>
                <w:p><w:fldSimple w:instr=" HYPERLINK &quot;https://x.y&quot; "><w:r><w:t>simple field</w:t></w:r></w:fldSimple><w:r><w:softHyphen/><w:t>end</w:t></w:r></w:p>
                """;
        Doc d = read(handMade(body));
        List<String> texts = d.body().stream().map(b -> ((Block.Para) b).text()).toList();
        assertEquals(List.of("In a content control", "Glasgow city", "new", "simple fieldend"), texts);
        assertTrue(((Block.Para) d.body().get(1)).runs().stream().noneMatch(r -> r.has(Mark.BOLD)), "the paragraph mark's bold isn't the text's");
    }

    @Test
    void refusesWhatIsNotAWordDocument() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("hello.txt"));
            z.write("hi".getBytes(StandardCharsets.UTF_8));
        }
        IOException e = assertThrows(IOException.class, () -> read(out.toByteArray()));
        assertTrue(e.getMessage().contains("word/document.xml"));
        assertThrows(IOException.class, () -> read("not a zip at all".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void externalEntitiesAreNotResolved() throws IOException {
        String body = "<w:p><w:r><w:t>safe</w:t></w:r></w:p>";
        byte[] b = handMade(body, "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>");
        // DTDs are switched off: the file is refused or read without the entity, never with the file's contents
        try {
            Doc d = read(b);
            assertFalse(d.plainText().contains("root:"));
        } catch (IOException expected) {
            // fine
        }
    }

    static byte[] handMade(String body) throws IOException {
        return handMade(body, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
    }

    static byte[] handMade(String body, String prolog) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("word/document.xml"));
            z.write((prolog + "<w:document xmlns:w=\"" + DocxWriter.W + "\" xmlns:r=\"" + DocxWriter.R + "\"><w:body>"
                    + body + "</w:body></w:document>").getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    @Test
    void runsKeepTheirFormattingSeparate() throws IOException {
        Doc d = new Doc(Doc.Meta.DEFAULT, List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0,
                List.of(Run.of("a", Mark.BOLD), Run.of("b", Mark.BOLD), Run.plain("c")))));
        Block.Para p = (Block.Para) read(docx(d)).body().getFirst();
        assertEquals(List.of(Run.of("ab", Mark.BOLD), Run.plain("c")), p.runs());
    }
}
