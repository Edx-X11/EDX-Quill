package io.github.edxx11.quill;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Documents used across the tests. */
public final class Samples {

    private Samples() {
    }

    public static byte[] resource(String name) throws IOException {
        try (InputStream in = Samples.class.getResourceAsStream("/samples/" + name)) {
            if (in == null) throw new IOException("missing test sample " + name);
            return in.readAllBytes();
        }
    }

    /** Every feature EDX Quill has, in one document. */
    public static Doc everything() {
        List<Block> body = new ArrayList<>();
        body.add(Block.Para.of(Style.TITLE, "Quarterly report"));
        body.add(Block.Para.of(Style.HEADING1, "Summary"));
        body.add(new Block.Para(Style.NORMAL, Align.JUSTIFY, 0, List.of(
                Run.plain("Plain, "),
                Run.of("bold", Mark.BOLD),
                Run.plain(", "),
                Run.of("bold italic", Mark.BOLD, Mark.ITALIC),
                Run.plain(", "),
                Run.of("underlined", Mark.UNDERLINE),
                Run.plain(", "),
                Run.of("struck", Mark.STRIKE),
                Run.plain(", "),
                Run.of("code()", Mark.CODE),
                Run.plain(" and "),
                new Run("a link", EnumSet.of(Mark.BOLD), "https://github.com/Edx-X11/rbi?a=1&b=2"),
                Run.plain(".\tAfter a tab: <xml> & \"quotes\" 'single' café 日本語 🐑"))));
        body.add(new Block.Para(Style.NORMAL, Align.CENTER, 0, List.of(Run.plain("Centred"))));
        body.add(new Block.Para(Style.NORMAL, Align.RIGHT, 0, List.of(Run.plain("Right, "),
                new Run("in Georgia at 16", Set.of(), null, "Georgia", 16f),
                Run.plain(" and "),
                new Run("small italic", EnumSet.of(Mark.ITALIC), null, null, 9.5f))));
        body.add(Block.Para.of(Style.HEADING2, "Lists"));
        body.add(new Block.Para(Style.BULLET, Align.LEFT, 0, List.of(Run.plain("one"))));
        body.add(new Block.Para(Style.BULLET, Align.LEFT, 1, List.of(Run.plain("one point one"))));
        body.add(new Block.Para(Style.BULLET, Align.LEFT, 0, List.of(Run.plain("two"))));
        body.add(new Block.Para(Style.NUMBERED, Align.LEFT, 0, List.of(Run.plain("first"))));
        body.add(new Block.Para(Style.NUMBERED, Align.LEFT, 0, List.of(Run.plain("second"))));
        body.add(Block.Para.of("Between lists"));
        body.add(new Block.Para(Style.NUMBERED, Align.LEFT, 0, List.of(Run.plain("restarts at one"))));
        body.add(Block.Para.of(Style.HEADING3, "Other"));
        body.add(Block.Para.of(Style.QUOTE, "A quote."));
        body.add(Block.Para.of(Style.CODE, "for (int i = 0; i < 3; i++) {}"));
        body.add(new Block.Table(List.of(
                List.of(List.of(Block.Para.of("Name")), List.of(Block.Para.of("Score")), List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.of("Bold cell", Mark.BOLD))))),
                List.of(List.of(Block.Para.of("Baa")), List.of(), List.of(Block.Para.of("3"))))));
        body.add(Block.Para.of(""));
        body.add(Block.Para.of("An empty line above, a page break below."));
        body.add(new Block.PageBreak());
        body.add(Block.Para.of("Last page."));
        return new Doc(new Doc.Meta("Quarterly report", "E_DX", Doc.PageSize.LETTER, 1134), body);
    }
}
