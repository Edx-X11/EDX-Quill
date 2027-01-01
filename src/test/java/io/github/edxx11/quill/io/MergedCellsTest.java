package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Block.Table.Merge;
import io.github.edxx11.quill.model.Doc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Cells joined across rows and columns, through every kind of file that can hold them. */
class MergedCellsTest {

    @TempDir
    Path tmp;

    static Block.Table table(int rows, int cols, Merge... merges) {
        List<List<List<Block.Para>>> l = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            List<List<Block.Para>> row = new ArrayList<>();
            for (int c = 0; c < cols; c++) {
                int y = r;
                int x = c;
                boolean hidden = List.of(merges).stream().anyMatch(m -> m.covers(y, x) && !m.starts(y, x));
                row.add(List.of(Block.Para.of(hidden ? "" : "r" + r + "c" + c)));
            }
            l.add(row);
        }
        return new Block.Table(l, false, List.of(), List.of(), List.of(merges));
    }

    private static Block.Table first(Doc d) {
        return (Block.Table) d.body().stream().filter(b -> b instanceof Block.Table).findFirst().orElseThrow();
    }

    @Test
    void everyFormatKeepsThem() throws Exception {
        List<Block.Table> tables = List.of(table(3, 3, new Merge(0, 0, 2, 1), new Merge(0, 1, 1, 2), new Merge(2, 1, 1, 2)), table(3, 3, new Merge(0, 0, 2, 2)), table(4, 2, new Merge(0, 0, 4, 1)),
                table(2, 3, new Merge(0, 0, 1, 3)), table(2, 2, new Merge(0, 0, 2, 2)), table(3, 4, new Merge(0, 1, 3, 1), new Merge(0, 2, 2, 2)));
        for (Block.Table t : tables) {
            for (Formats.Kind k : List.of(Formats.Kind.DOCX, Formats.Kind.ODT, Formats.Kind.JSON)) {
                Path f = tmp.resolve("t" + k.extension);
                Formats.save(new Doc(null, List.of(Block.Para.of("before"), t, Block.Para.of("after"))), f, k);
                Formats.Opened o = Formats.open(f);
                assertEquals(t, first(o.doc()), k.label);
                assertFalse(o.extras().any(), k.label);
            }
        }
    }

    @Test
    void htmlPutsBackCoveredCells() throws Exception {
        Path f = tmp.resolve("a.html");
        Files.writeString(f, "<table><tr><td rowspan=2>r0c0<td colspan=2>r0c1</tr><tr><td>r1c1<td>r1c2</tr><tr><td>r2c0<td colspan=9 rowspan=7>r2c1</tr></table>", StandardCharsets.UTF_8);
        Block.Table t = first(Formats.open(f).doc());
        assertEquals("r1c2", Block.Table.cellText(t.rows().get(1).get(2)));
        assertTrue(t.merges().contains(new Merge(0, 0, 2, 1)) && t.merges().contains(new Merge(0, 1, 1, 2)), t.merges().toString());
        assertEquals("r2c1", Block.Table.cellText(t.rows().get(2).get(1)));
    }

    @Test
    void nonsenseIsIgnored() {
        Block.Table t = new Block.Table(table(2, 2).rows(), false, List.of(), List.of(), List.of(new Merge(0, 0, 9, 1), new Merge(1, 0, 1, 2), new Merge(-1, 0, 2, 2), new Merge(5, 5, 2, 2), new Merge(0, 1, 1, 1)));
        assertEquals(List.of(new Merge(0, 0, 2, 1)), t.merges());
        assertTrue(t.covered(1, 0) && !t.covered(0, 0) && !t.covered(1, 1));
    }
}
