package io.github.edxx11.quill.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A second EDX Quill gives its files to the first. */
class HandoffTest {

    @TempDir
    Path dir;

    @Test
    void theSecondGivesItsFilesToTheFirst() {
        Handoff.Start first = Handoff.begin(dir, List.of());
        assertNotNull(first.listening());
        List<Path> got = Collections.synchronizedList(new ArrayList<>());
        first.listening().listen(l -> got.addAll(l) || true);
        try {
            Path a = dir.resolve("A day — été.docx");
            assertTrue(Handoff.begin(dir, List.of(a, Path.of("b.txt"))).given());
            assertEquals(List.of(a.toAbsolutePath(), Path.of("b.txt").toAbsolutePath()), got);
            assertTrue(Handoff.begin(dir, List.of()).given(), "with no files it still says hello");
        } finally {
            first.listening().close();
        }
        assertFalse(Files.exists(dir.resolve("open.sock")));
    }

    @Test
    void aSocketLeftByACrashIsNoBother() throws Exception {
        Files.writeString(dir.resolve("open.sock"), "left over");
        Handoff.Start s = Handoff.begin(dir, List.of());
        assertFalse(s.given());
        assertNotNull(s.listening());
        s.listening().close();
        Handoff.Start again = Handoff.begin(dir, List.of());
        assertNotNull(again.listening(), "the next one takes over once the first has gone");
        again.listening().close();
    }

    @Test
    void oneThatIsClosingTurnsFilesAway() throws Exception {
        Handoff first = Handoff.begin(dir, List.of()).listening();
        first.listen(l -> false);
        Thread ends = new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                return;
            }
            first.close();
        });
        ends.start();
        Handoff.Start second = Handoff.begin(dir, List.of(Path.of("x.docx")));
        ends.join();
        assertFalse(second.given());
        assertNotNull(second.listening(), "it opens them itself");
        second.listening().close();
    }
}
