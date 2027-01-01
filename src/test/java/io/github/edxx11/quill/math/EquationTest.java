package io.github.edxx11.quill.math;

import io.github.edxx11.quill.io.Formats;
import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Formula;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Equations: LaTeX in and out, Word's and the web's ways of keeping them, and how big they come out. */
class EquationTest {

    private static final String[] SOME = {
            "E = mc^2", "x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}", "\\sum_{i=1}^{n} i = \\frac{n(n+1)}{2}", "\\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}",
            "\\lim_{x\\to 0} \\frac{\\sin x}{x} = 1", "A = \\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}", "f(x) = \\begin{cases} x^2 & \\text{if } x > 0 \\\\ 0 & \\text{otherwise} \\end{cases}",
            "\\vec{F} = m\\vec{a},\\quad \\hat{x}, \\bar{y}, \\dot{z}, \\ddot{q}, \\tilde{n}", "\\left(\\frac{a}{b}\\right)^2 \\left[\\frac{x}{y}\\right] \\left\\{\\frac{p}{q}\\right\\}", "\\sqrt[3]{x^3+y^3} \\neq x+y",
            "\\overbrace{a+b+c}^{3} + \\underbrace{x+y}_{2}", "\\forall x \\in \\mathbb{R},\\ \\exists n \\in \\mathbb{N}", "\\begin{aligned} 2x + 3 &= 7 \\\\ x &= 2 \\end{aligned}", "x_1^2 + x_{ij} + y'' + a_n^{k+1}",
            "\\binom{n}{k} = \\frac{n!}{k!(n-k)!}", "\\nabla \\times \\mathbf{E} = -\\frac{\\partial \\mathbf{B}}{\\partial t}", "\\left\\langle \\psi \\middle| H \\middle| \\psi \\right\\rangle \\ge E_0",
            "\\log_2 8 = 3,\\ \\sin^2\\theta + \\cos^2\\theta = 1", "\\overline{AB} \\parallel \\overrightarrow{CD}", "\\mathrm{H_2O}", "\\max_{a \\le x \\le b} |f(x)|", "\\overset{!}{=}", "a \\not= b"};

    @TempDir
    Path dir;

    @Test
    void everyWayOfKeepingThemAgrees() throws Exception {
        for (String s : SOME) {
            Node n = Tex.parse(s);
            String tex = Tex.write(n);
            assertEquals(tex, Tex.write(Tex.parse(tex)), s);
            assertEquals(tex, Tex.write(Omml.read(Xml.parse(Omml.write(n)))), "Word: " + s);
            assertEquals(tex, Tex.write(MathMl.read(Xml.parse(MathMl.write(n, "", false)))), "MathML: " + s);
        }
    }

    @Test
    void filesKeepThem() throws Exception {
        List<Block> body = new java.util.ArrayList<>();
        body.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("Energy is "), Run.of(new Formula("E=mc^2", false)), Run.plain(" here."))));
        for (String s : SOME) body.add(new Block.Para(Style.NORMAL, Align.CENTER, 0, List.of(Run.of(new Formula(Tex.write(Tex.parse(s)), true)))));
        Doc d = new Doc(Doc.Meta.DEFAULT, body);
        for (Formats.Kind k : new Formats.Kind[]{Formats.Kind.DOCX, Formats.Kind.ODT, Formats.Kind.HTML, Formats.Kind.JSON}) {
            Path f = dir.resolve("equations" + k.extension);
            Formats.save(d, f, k);
            Formats.Opened o = Formats.open(f);
            assertEquals(d.body(), o.doc().body(), k.name());
            assertFalse(o.extras().any(), k.name());
        }
        Path md = dir.resolve("equations.md");
        Formats.save(d, md, Formats.Kind.MARKDOWN);
        String text = Files.readString(md);
        assertTrue(text.contains("Energy is $E=mc^2$ here."), text);
        assertTrue(text.contains("$$x=\\frac{-b\\pm \\sqrt{b^2-4ac}}{2a}$$"), text);
        assertTrue(d.plainText().startsWith("Energy is E = mc² here."), d.plainText());
    }

    @Test
    void wordsOwnDetailsSurvive() {
        String word = "<m:oMath xmlns:m=\"" + Xml.WORD_MATH + "\" xmlns:w=\"" + Xml.WORD + "\"><m:sSup><m:sSupPr><m:ctrlPr><w:rPr><w:rFonts w:ascii=\"Cambria Math\"/><w:color w:val=\"FF0000\"/></w:rPr></m:ctrlPr></m:sSupPr>"
                + "<m:e><m:r><w:rPr><w:color w:val=\"FF0000\"/></w:rPr><m:t>x</m:t></m:r></m:e><m:sup><m:r><m:t>2</m:t></m:r></m:sup></m:sSup></m:oMath>";
        Formula f = Formula.ofWord(Xml.parse(word), false);
        assertEquals("x^2", f.tex());
        assertTrue(f.toWord().contains("FF0000"), "what EDX Quill doesn't show goes back as it was");
        assertEquals("", Formula.ofWord(Xml.parse(Omml.write(Tex.read("x^2"))), false).word());
    }

    @Test
    void trackedEquations() throws Exception {
        Doc d = new Doc(Doc.Meta.DEFAULT, List.of(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("So "), Run.of(new Formula("a=b", false)).withChange(new Change(true, "Ana", "2027-01-01T10:00:00Z"))))));
        Path f = dir.resolve("t.docx");
        Formats.save(d, f, Formats.Kind.DOCX);
        assertEquals(d.body(), Formats.open(f).doc().body());
        assertEquals("So", Formats.open(f).doc().settled(false).plainText().strip());
    }

    @Test
    void smallPrint() throws Exception {
        assertEquals("x\\ ", new Formula(Tex.write(Tex.parse(" x\\  ")), false).tex(), "a space at the end is a space");
        Tex.parse(Formula.ofWord(Xml.parse(Omml.write(Tex.parse("x\\ "))), false).tex());
        assertEquals("a b c", Tex.plain(Tex.parse("\\text{a {b} c}")));
        assertEquals("log_2 8", Tex.plain(Tex.parse("\\log_2 8")));
        for (String s : new String[]{"\\Pr\\nolimits_x", "\\begin{matrix}a \\\\  \\\\ \\end{matrix}", "\\sqrt[]{2}"}) {
            Node n = Tex.parse(s);
            assertEquals(Omml.write(n), Omml.write(Tex.parse(Tex.write(n))), "nothing changes when it's opened and saved: " + s);
        }
    }

    /** A bigger equation at the start of a paragraph with words in it doesn't move the words to the middle. */
    @Test
    void wordsBesideOneStayPut() throws Exception {
        Run eq = Run.of(new Formula("a=b", true));
        Doc d = new Doc(Doc.Meta.DEFAULT, List.of(new Block.Para(Style.NORMAL, Align.JUSTIFY, 0, List.of(eq, Run.plain(" and more"))), new Block.Para(Style.NORMAL, Align.CENTER, 0, List.of(eq)), new Block.Para(Style.NORMAL, Align.RIGHT, 0, List.of(eq))));
        Path f = dir.resolve("beside.docx");
        Formats.save(d, f, Formats.Kind.DOCX);
        assertEquals(d.body(), Formats.open(f).doc().body());
    }

    @Test
    void mistakesSayWhatAndWhere() {
        assertEquals("EDX Quill doesn't know \\fraq", assertThrows(Tex.Problem.class, () -> Tex.parse("a+\\fraq{1}{2}")).getMessage());
        assertEquals(5, assertThrows(Tex.Problem.class, () -> Tex.parse("\\sqrt{x")).at);
        for (String s : new String[]{"\\frac{a}", "x^", "x^2^3", "\\left(x", "a}", "\\begin{pmatrix}a", "\\", "{", "\\begin{nope}"}) {
            assertThrows(Tex.Problem.class, () -> Tex.parse(s), s);
            Tex.write(Tex.read(s));   // and it can still be shown
        }
        String deep = "{".repeat(100_000);
        assertThrows(Tex.Problem.class, () -> Tex.parse(deep));
        Tex.read(deep);
    }

    @Test
    void sizes() {
        Setting x = new Setting(Tex.read("x"), 20, false, false);
        Setting half = new Setting(Tex.read("\\frac{1}{2}"), 20, true, false);
        assertTrue(half.ascent() > 1.5 * x.ascent() && half.descent() > x.descent() + 5);
        assertTrue(new Setting(Tex.read("\\sum_{i=1}^n"), 20, true, false).ascent() > new Setting(Tex.read("\\sum_{i=1}^n"), 20, false, false).ascent(), "larger on its own line");
        assertEquals(0, new Setting(Node.EMPTY, 20, false, false).width());
    }
}
