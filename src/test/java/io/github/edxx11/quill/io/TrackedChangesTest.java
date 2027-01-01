package io.github.edxx11.quill.io;

import io.github.edxx11.quill.Samples;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Changes waiting for a decision survive saving, and deciding gives the text there was or the text there should be. */
class TrackedChangesTest {

    @TempDir
    Path tmp;

    static final Change ADDED = new Change(true, "Ana", "2027-01-01T10:30:00Z");
    static final Change GONE = new Change(false, "Ben <b>", "2026-12-24T18:00:00Z");

    static Run added(String s) {
        return Run.plain(s).withChange(ADDED);
    }

    static Run gone(String s) {
        return Run.of(s, Mark.BOLD).withChange(GONE);
    }

    static Block.Para para(Change end, Run... runs) {
        return new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(runs), ParaFormat.DEFAULT, end);
    }

    static Doc sample() {
        return new Doc(Doc.Meta.DEFAULT.withTracking(true), List.of(
                para(null, Run.plain("The party is at "), gone("seven "), added("eight "), Run.plain("sharp")),
                para(GONE, Run.plain("One "), gone("two")),
                para(GONE, gone("all of this")),
                para(null, gone("three "), Run.plain("four")),
                para(ADDED, Run.plain("Five "), added("six")),
                para(ADDED, added("a whole new one")),
                para(null, added("and "), Run.plain("seven")),
                new Block.Table(List.of(List.of(List.of(para(null, Run.plain("cell "), added("more"))), List.of(para(null, gone("x")))))),
                para(null, Run.plain("end"))));
    }

    @Test
    void decidingGivesTheTextBeforeAndAfter() {
        Doc d = sample();
        assertEquals("The party is at eight sharp\nOne four\nFive six\na whole new one\nand seven\ncell more\t\nend\n", d.settled(true).plainText());
        assertEquals("The party is at seven sharp\nOne two\nall of this\nthree four\nFive seven\ncell \tx\nend\n", d.settled(false).plainText());
        assertFalse(d.settled(true).changed());
        assertFalse(d.settled(false).changed());
        assertSame(Samples.everything().getClass(), Doc.class);
    }

    @Test
    void everyFormatKeepsThem() throws Exception {
        Doc d = sample();
        for (Formats.Kind k : List.of(Formats.Kind.DOCX, Formats.Kind.JSON, Formats.Kind.ODT)) {
            Path f = tmp.resolve("t" + k.extension);
            Formats.save(d, f, k);
            Formats.Opened o = Formats.open(f);
            assertEquals(d.settled(true).body(), o.doc().settled(true).body(), k.label + " accepted");
            assertEquals(d.settled(false).body(), o.doc().settled(false).body(), k.label + " rejected");
            assertEquals(d.changes(), o.doc().changes(), k.label);
            assertTrue(o.doc().meta().tracking(), k.label);
            assertFalse(o.extras().any(), k.label + " loses nothing");
            assertEquals(d.body(), o.doc().body(), k.label);
        }
    }

    /** Turning down a change that ran paragraphs together brings them back as they were, headings, lists and comments too. */
    @Test
    void joinedParagraphsStayWhatTheyWere() throws Exception {
        Run remarked = new Run("said", java.util.Set.of(), null, null, 0f, null, null, null, new io.github.edxx11.quill.model.Comment("Ana", "really?"), GONE);
        ParaFormat ticked = ParaFormat.DEFAULT.withChecked(true);
        Doc d = new Doc(Doc.Meta.DEFAULT, List.of(
                para(GONE, Run.plain("Words "), gone("gone")),
                new Block.Para(Style.HEADING2, Align.CENTER, 0, List.of(gone("A head"), Run.plain("ing")), ParaFormat.DEFAULT, GONE),
                new Block.Para(Style.NUMBERED, Align.LEFT, 2, List.of(gone("first")), ParaFormat.DEFAULT, GONE),
                new Block.Para(Style.CHECKLIST, Align.LEFT, 0, List.of(remarked), ticked, GONE),
                new Block.Para(Style.QUOTE, Align.LEFT, 0, List.of(gone("q"), Run.plain("uote")), ParaFormat.DEFAULT, null),
                para(null, Run.plain("end"))));
        for (Formats.Kind k : List.of(Formats.Kind.DOCX, Formats.Kind.JSON, Formats.Kind.ODT)) {
            Path f = tmp.resolve("j" + k.extension);
            Formats.save(d, f, k);
            assertEquals(d.body(), Formats.open(f).doc().body(), k.label);
        }
    }

    @Test
    void whatIsSentOutHasNone() throws Exception {
        for (Formats.Kind k : List.of(Formats.Kind.TXT, Formats.Kind.HTML, Formats.Kind.MARKDOWN)) {
            Path f = tmp.resolve("t" + k.extension);
            Formats.save(sample(), f, k);
            String s = Files.readString(f);
            assertTrue(s.contains("The party is at eight sharp") && !s.contains("all of this") && !s.contains("Ana"), k.label + ": " + s);
        }
    }

    @Test
    void oldWordFilesKeepThem() throws Exception {
        Doc d = DocReader.read(Samples.resource("notes.doc"));
        assertEquals(List.of("Ben", "Ana"), d.changes().stream().map(Change::by).toList());
        assertEquals("2026-12-24T10:30:00Z", d.changes().getFirst().when());
        assertTrue(((Block.Para) d.settled(false).body().getFirst()).text().endsWith("after  gone end."), ((Block.Para) d.settled(false).body().getFirst()).text());
    }
}
