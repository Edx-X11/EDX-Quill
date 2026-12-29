package io.github.edxx11.quill;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** A document using everything EDX Quill 1.1 added: pictures, footnotes, comments, colours, spacing, page setup. */
public final class OfficeSample {

    private OfficeSample() {
    }

    public static byte[] png(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0xE7A3AD), w, h, new Color(0x160C12)));
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(img, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static Run run(String text, String color, String highlight, Mark... marks) {
        return new Run(text, marks.length == 0 ? Set.of() : EnumSet.of(marks[0], marks), null, null, 0f, color, highlight, null, null);
    }

    private static Block.Para para(Run... runs) {
        return new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(runs));
    }

    public static Doc doc() {
        List<Block> body = new ArrayList<>();
        byte[] png = png(320, 160);
        body.add(Block.Para.of(Style.TITLE, "Field report"));
        body.add(new Block.Contents());
        body.add(Block.Para.of(Style.HEADING1, "Pictures"));
        body.add(para(Run.plain("Before "), Run.of(new Picture(png, "image/png", 60, 30, "Rose & night")), Run.plain(" after, in a line.")));
        body.add(new Block.Para(Style.NORMAL, Align.CENTER, 0, List.of(Run.of(new Picture(png, "image/png", 240, 120, "")))));
        body.add(Block.Para.of(Style.HEADING2, "Colour"));
        body.add(para(run("Red", "C00000", null), Run.plain(" "), run("on yellow", null, "FFFF00", Mark.BOLD), Run.plain(" "), run("on blush", "2B1A22", "F3C1C9"),
                Run.plain(" H"), run("2", null, null, Mark.SUBSCRIPT), Run.plain("O, x"), run("2", null, null, Mark.SUPERSCRIPT), Run.plain(".")));
        body.add(para(Run.plain("A claim"), Run.of(new Note("Its source, p. 4 <&>")), Run.plain(" and another"), Run.of(new Note("Second source")), Run.plain(".")));
        body.add(para(Run.plain("Some "), run("remarked", null, null).withComment(new Comment("Māddie", "Check this\nand this")), Run.plain(" words.")));
        body.add(Block.Para.of(Style.HEADING2, "Spacing"));
        body.add(new Block.Para(Style.NORMAL, Align.JUSTIFY, 0, List.of(Run.plain("Double spaced, indented, with a first line set in.")), new ParaFormat(2f, 6f, 12f, 36f, 18f, false)));
        body.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("A hanging indent.")), new ParaFormat(0f, -1f, 0f, 36f, -18f, false)));
        body.add(new Block.Para(Style.QUOTE, Align.LEFT, 0, List.of(Run.plain("A quote, moved in.")), new ParaFormat(0f, -1f, -1f, 20f, 0f, false)));
        body.add(new Block.Para(Style.CHECKLIST, Align.LEFT, 0, List.of(Run.plain("Done")), ParaFormat.DEFAULT.withChecked(true)));
        body.add(new Block.Para(Style.CHECKLIST, Align.LEFT, 0, List.of(Run.plain("To do"))));
        body.add(new Block.Para(Style.CHECKLIST, Align.LEFT, 1, List.of(Run.plain("Part of it"))));
        body.add(new Block.Rule());
        body.add(Block.Para.of(Style.HEADING1, "Table"));
        body.add(new Block.Table(List.of(
                List.of(List.of(para(Run.of("Item", Mark.BOLD))), List.of(para(Run.of("Cost", Mark.BOLD)))),
                List.of(List.of(para(Run.plain("Wool "), run("(pink)", "A8475B", null, Mark.ITALIC)), Block.Para.of("Second line")),
                        List.of(new Block.Para(Style.NORMAL, Align.RIGHT, 0, List.of(Run.plain("£12"))))),
                List.of(List.of(para(Run.of(new Picture(png, "image/png", 40, 20, "Swatch")))), List.of(Block.Para.of("£3")))),
                true, List.of(0.7f, 0.3f), List.of(List.of("", ""), List.of("", "D9EAD3"), List.of("", ""))));
        body.add(Block.Para.of("After the table."));
        return new Doc(new Doc.Meta("Field report", "E_DX", Doc.PageSize.A5, 1000,
                new Doc.Page(true, 1200, -1, 900, "Field report\t\t{date}", "{title}\t\tPage {page} of {pages}")), body);
    }
}
