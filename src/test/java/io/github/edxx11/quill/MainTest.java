package io.github.edxx11.quill;

import io.github.edxx11.quill.io.Formats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MainTest {

    @TempDir
    Path dir;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(String... args) {
        return Main.cli(List.of(args), new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @Test
    void convertsBetweenEveryFormat() throws Exception {
        Path doc = dir.resolve("in.doc");
        Files.write(doc, Samples.resource("corpus.doc"));
        assertEquals(0, run("--convert", doc.toString(), dir.resolve("out.docx").toString()));
        assertEquals(0, run("--convert", dir.resolve("out.docx").toString(), dir.resolve("out.json").toString()));
        assertEquals(0, run("--convert", dir.resolve("out.json").toString(), dir.resolve("out.rbicrate").toString()));
        assertEquals(0, run("--convert", dir.resolve("out.rbicrate").toString(), dir.resolve("out.txt").toString()));
        assertEquals(Formats.open(dir.resolve("out.docx")).doc(), Formats.open(dir.resolve("out.rbicrate")).doc());
        assertTrue(Files.readString(dir.resolve("out.txt")).contains("The Corpus Title"));
    }

    @Test
    void helpVersionAndMistakes() {
        assertEquals(0, run("--version"));
        assertTrue(out.toString().startsWith("EDX Quill "));
        assertEquals(0, run("--help"));
        assertEquals(2, run("--convert", "only-one"));
        assertEquals(2, run("--nope"));
        assertEquals(1, run("--text", dir.resolve("missing.docx").toString()));
        assertTrue(err.toString().contains("Couldn't do that"));
        assertEquals(-1, run("some-file.docx"), "a file name opens the editor");
        assertEquals(-1, run(), "no arguments opens the editor");
    }

    @Test
    void refusesToOverwriteTheInput() throws Exception {
        Path f = dir.resolve("same.docx");
        Files.write(f, Samples.resource("corpus.docx"));
        assertEquals(2, run("--convert", f.toString(), f.toString()));
    }
}
