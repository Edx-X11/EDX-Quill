package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** New lines inside one paragraph (Shift+Enter): an address stays one paragraph in every format. */
class LineBreakTest {

    @TempDir
    Path tmp;

    private static Block.Para address() {
        Run br = Run.of(Break.LINE);
        return new Block.Para(io.github.edxx11.quill.model.Style.NORMAL, io.github.edxx11.quill.model.Align.LEFT, 0,
                List.of(Run.of("12 Rose Lane", Mark.BOLD), br, Run.plain("Glasgow"), br, br, Run.plain("Scotland")));
    }

    @Test
    void everyFormatKeepsThem() throws Exception {
        Doc d = new Doc(Doc.Meta.DEFAULT, List.of(address(), Block.Para.of("after")));
        for (Formats.Kind k : List.of(Formats.Kind.DOCX, Formats.Kind.ODT, Formats.Kind.JSON, Formats.Kind.HTML)) {
            String ext = k.label;
            Path f = tmp.resolve("a" + k.extension);
            Formats.save(d, f, k);
            Doc back = Formats.open(f).doc();
            assertEquals(2, back.body().size(), ext);
            assertEquals("12 Rose Lane\nGlasgow\n\nScotland", ((Block.Para) back.body().getFirst()).text(), ext);
        }
    }

    @Test
    void richTextKeepsThem() throws Exception {
        Path f = tmp.resolve("a.rtf");
        Files.writeString(f, "{\\rtf1 one\\line two\\par three\\par}");
        Doc d = Formats.open(f).doc();
        assertEquals("one\ntwo", ((Block.Para) d.body().getFirst()).text());
    }
}
