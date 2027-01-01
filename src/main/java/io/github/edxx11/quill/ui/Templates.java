package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Documents to start from: File → New from template. */
final class Templates {

    static final Map<String, Supplier<Doc>> ALL = new LinkedHashMap<>();

    static {
        ALL.put("Letter", Templates::letter);
        ALL.put("Report", Templates::report);
        ALL.put("CV", Templates::cv);
        ALL.put("Newsletter", Templates::newsletter);
        ALL.put("Meeting notes", Templates::meeting);
        ALL.put("To-do list", Templates::todo);
    }

    private Templates() {
    }

    private static Block.Para p(String s) {
        return Block.Para.of(s);
    }

    private static Block.Para p(Style st, String s) {
        return Block.Para.of(st, s);
    }

    private static Block.Para bold(String s, String rest) {
        return new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.of(s, Mark.BOLD), Run.plain(rest)));
    }

    private static Block.Table table(int cols, String... cells) {
        List<List<List<Block.Para>>> rows = new ArrayList<>();
        for (int i = 0; i < cells.length; i += cols) {
            List<List<Block.Para>> row = new ArrayList<>();
            for (int c = 0; c < cols; c++) row.add(List.of(i == 0 ? new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.of(cells[c], Mark.BOLD))) : p(cells[i + c])));
            rows.add(row);
        }
        return new Block.Table(rows, true, List.of(), List.of());
    }

    private static String today() {
        return LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG));
    }

    private static Doc letter() {
        ParaFormat tight = new ParaFormat(0, 0, 0, 0, 0, false);
        List<Block> b = new ArrayList<>();
        for (String s : new String[]{"Your name", "Your address", "Town and postcode"}) b.add(new Block.Para(Style.NORMAL, Align.RIGHT, 0, List.of(Run.plain(s)), tight));
        b.add(new Block.Para(Style.NORMAL, Align.RIGHT, 0, List.of(Run.plain(today())), new ParaFormat(0, 12, 24, 0, 0, false)));
        for (String s : new String[]{"Their name", "Their address"}) b.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain(s)), tight));
        b.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("Dear …,")), new ParaFormat(0, 24, 8, 0, 0, false)));
        b.add(p("Say why you're writing."));
        b.add(p("Give the details."));
        b.add(p("Say what you'd like to happen next."));
        b.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.plain("Yours sincerely,")), new ParaFormat(0, 12, 48, 0, 0, false)));
        b.add(p("Your name"));
        return new Doc(Doc.Meta.DEFAULT.withPage(new Doc.Page(false, -1, -1, -1, "", "")), b);
    }

    private static Doc report() {
        return new Doc(new Doc.Meta("Report", "", Doc.PageSize.A4, 1440, new Doc.Page(false, -1, -1, -1, "{title}\t\t{date}", "\tPage {page} of {pages}")), List.of(
                p(Style.TITLE, "Report title"), bold("Author: ", "your name"), new Block.Contents(), new Block.PageBreak(),
                p(Style.HEADING1, "Summary"), p("The findings in a few sentences."),
                p(Style.HEADING1, "Background"), p("What led to this report."),
                p(Style.HEADING1, "Findings"), p(Style.HEADING2, "First finding"), p("What you found, and how you know."), p(Style.HEADING2, "Second finding"), p("What you found, and how you know."),
                p(Style.HEADING1, "Recommendations"), p(Style.NUMBERED, "What should happen first."), p(Style.NUMBERED, "What should happen next.")));
    }

    private static Doc cv() {
        return new Doc(new Doc.Meta("CV", "", Doc.PageSize.A4, 1134, new Doc.Page(false, 1000, -1, 1000, "", "")), List.of(
                p(Style.TITLE, "Your name"), p("Town  ·  email  ·  phone  ·  website"), new Block.Rule(),
                p(Style.HEADING2, "Profile"), p("Two or three lines on what you do and what you're looking for."),
                p(Style.HEADING2, "Experience"), bold("Job title", ", employer, dates"), p(Style.BULLET, "Something you did, and what came of it."), p(Style.BULLET, "Something else."),
                p(Style.HEADING2, "Education"), bold("Course", ", place, dates"),
                p(Style.HEADING2, "Skills"), p(Style.BULLET, "A skill"), p(Style.BULLET, "Another skill")));
    }

    private static Doc newsletter() {
        String words = "Tell the story in a few short paragraphs. Start with what happened, then say who was there and why it matters.";
        return new Doc(new Doc.Meta("Newsletter", "", Doc.PageSize.A4, 1134, new Doc.Page(false, -1, -1, -1, "", "{title}\t\tPage {page}")), List.of(
                p(Style.TITLE, "Newsletter name"), new Block.Para(Style.NORMAL, Align.LEFT, 0, List.of(Run.of(today(), Mark.ITALIC))), new Block.Rule(),
                new Block.Columns(2, 24, true),
                p(Style.HEADING2, "The main story"), p(words), p("Add a picture with Insert \u2192 Picture: it fits itself to the column."),
                p(Style.HEADING2, "Another story"), p(words),
                p(Style.HEADING2, "Coming up"), p(Style.BULLET, "Something, and when"), p(Style.BULLET, "Something else, and when"),
                p(Style.HEADING2, "A short piece"), p(words),
                Block.Columns.ONE, new Block.Rule(), p("How to get in touch, or to take part.")));
    }

    private static Doc meeting() {
        return new Doc(Doc.Meta.DEFAULT, List.of(p(Style.TITLE, "Meeting notes"), bold("Date: ", today()), bold("There: ", ""), p(Style.HEADING2, "To discuss"), p(Style.NUMBERED, ""),
                p(Style.HEADING2, "Decided"), p(Style.BULLET, ""), p(Style.HEADING2, "To do"), table(3, "What", "Who", "By when", "", "", "")));
    }

    private static Doc todo() {
        return new Doc(Doc.Meta.DEFAULT, List.of(p(Style.TITLE, "To do"), p(Style.HEADING2, "Today"), p(Style.CHECKLIST, ""), p(Style.CHECKLIST, ""), p(Style.HEADING2, "Later"), p(Style.CHECKLIST, "")));
    }
}
