package io.github.edxx11.quill.model;

import io.github.edxx11.quill.math.MathMl;
import io.github.edxx11.quill.math.Node;
import io.github.edxx11.quill.math.Omml;
import io.github.edxx11.quill.math.Tex;
import io.github.edxx11.quill.math.Xml;

/**
 * An equation, kept as LaTeX.
 *
 * @param tex     the equation, as in {@code \frac{a}{b}}
 * @param display true for one that stands on a line of its own, set larger
 * @param word    Word's own version of it, if it came from Word and says more than the LaTeX does; "" otherwise
 */
public record Formula(String tex, boolean display, String word) implements Inline {

    public Formula {
        tex = tex == null ? "" : tex.replace('\r', ' ').replace('\n', ' ');
        tex = Tex.trim(tex);
        word = word == null ? "" : word;
    }

    public Formula(String tex, boolean display) {
        this(tex, display, "");
    }

    /** From an {@code m:oMath} element. */
    public static Formula ofWord(Xml e, boolean display) {
        String tex = Tex.write(Omml.read(e));
        // what would be written for that LaTeX is as good as the original if it's the same thing
        String same = Xml.parse(Omml.write(Tex.read(tex))).wordText();
        String own = e.wordText();
        return new Formula(tex, display, same.equals(own) ? "" : own);
    }

    /** From a {@code math} element. */
    public static Formula ofMathMl(Xml e, boolean display) {
        String tex = MathMl.tex(e);
        return new Formula(tex != null ? tex : Tex.write(MathMl.read(e)), display);
    }

    public Node tree() {
        return Tex.read(tex);
    }

    /** The equation as Word keeps it. */
    public String toWord() {
        return word.isEmpty() ? Omml.write(tree()) : word;
    }

    public String toMathMl() {
        return MathMl.write(tree(), tex, display);
    }

    /** The equation as a line of ordinary text. */
    public String plain() {
        return Tex.plain(tree());
    }
}
