package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Reads Rich Text Format. Word could save RTF with a .doc name, so .doc files that are really RTF open through here:
 * paragraphs, headings (outline levels), alignment, bold, italic, underline, strikethrough, tables and page breaks.
 */
final class RtfReader {

    private static final Set<String> SKIP = Set.of("fonttbl", "colortbl", "info", "pict", "object",
            "header", "headerl", "headerr", "headerf", "footer", "footerl", "footerr", "footerf", "footnote", "fldinst",
            "themedata", "colorschememapping", "latentstyles", "datastore", "xmlnstbl", "listtable", "listoverridetable",
            "rsidtbl", "generator", "pgdsctbl", "shppict", "nonshppict", "bkmkstart", "bkmkend", "annotation", "atnid",
            "atnauthor", "filetbl", "revtbl", "mmathPr", "wgrffmtfilter", "panose", "falt");

    private static final class State {
        boolean skip;
        boolean listText;
        boolean styleSheet;
        EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        int uc = 1;
        int halfPoints;

        State copy() {
            State s = new State();
            s.skip = skip;
            s.listText = listText;
            s.styleSheet = styleSheet;
            s.marks = EnumSet.copyOf(marks);
            s.uc = uc;
            s.halfPoints = halfPoints;
            return s;
        }
    }

    private final List<Block> body = new ArrayList<>();
    private List<Run> runs = new ArrayList<>();
    private final StringBuilder buf = new StringBuilder();
    private EnumSet<Mark> bufMarks = EnumSet.noneOf(Mark.class);
    private int bufSize;
    private Style style = Style.NORMAL;
    private Align align = Align.LEFT;
    private boolean inTable;
    private boolean breakBefore;
    private List<List<List<Block.Para>>> rows = new ArrayList<>();
    private List<List<Block.Para>> row = new ArrayList<>();
    private List<Block.Para> cell = new ArrayList<>();
    private final StringBuilder listMarker = new StringBuilder();
    private final java.util.Map<Integer, Style> sheet = new java.util.HashMap<>();
    private final StringBuilder styleName = new StringBuilder();
    private int styleNumber;
    private Charset charset = Charset.forName("windows-1252");

    static Doc read(byte[] data) throws IOException {
        RtfReader r = new RtfReader();
        r.parse(new String(data, StandardCharsets.ISO_8859_1));
        return new Doc(Doc.Meta.DEFAULT, r.body);
    }

    private void parse(String s) throws IOException {
        Deque<State> stack = new ArrayDeque<>();
        State st = new State();
        int skipUnicode = 0;
        java.io.ByteArrayOutputStream hex = new java.io.ByteArrayOutputStream();
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= n || s.charAt(i + 1) != '\'') flushHex(hex, st);
            switch (c) {
                case '{' -> {
                    if (stack.size() > 1000) throw new IOException("This RTF file nests too deeply to read.");
                    stack.push(st);
                    st = st.copy();
                    i++;
                }
                case '}' -> {
                    st = stack.isEmpty() ? new State() : stack.pop();
                    i++;
                }
                case '\\' -> {
                    if (i + 1 >= n) {
                        i++;
                        break;
                    }
                    char next = s.charAt(i + 1);
                    if (next == '\'') {
                        if (i + 4 <= n) {
                            try {
                                int b = Integer.parseInt(s.substring(i + 2, i + 4), 16);
                                if (skipUnicode > 0) skipUnicode--;
                                else if (!st.skip) hex.write(b);
                            } catch (NumberFormatException ignored) {
                                // not hex: skip it
                            }
                        }
                        i += 4;
                    } else if (Character.isLetter(next)) {
                        int j = i + 1;
                        while (j < n && Character.isLetter(s.charAt(j))) j++;
                        String word = s.substring(i + 1, j);
                        int k = j;
                        if (k < n && (s.charAt(k) == '-' || Character.isDigit(s.charAt(k)))) {
                            k++;
                            while (k < n && Character.isDigit(s.charAt(k))) k++;
                        }
                        Integer param = k > j ? parseInt(s.substring(j, k)) : null;
                        if (k < n && s.charAt(k) == ' ') k++;
                        i = k;
                        if (skipUnicode > 0 && !word.equals("u")) {
                            skipUnicode--;
                            continue;
                        }
                        skipUnicode = control(word, param, st, stack.isEmpty() ? null : stack.peek());
                    } else {
                        // control symbols
                        switch (next) {
                            case '*' -> st.skip = true;
                            case '~' -> text(" ", st);
                            case '_' -> text("-", st);
                            case '\\', '{', '}' -> text(String.valueOf(next), st);
                            case '\n', '\r' -> endParagraph(false);
                            default -> {
                            }
                        }
                        i += 2;
                    }
                }
                case '\r', '\n' -> i++;
                default -> {
                    if (skipUnicode > 0) skipUnicode--;
                    else text(String.valueOf(c), st);
                    i++;
                }
            }
        }
        flushHex(hex, st);
        if (!buf.isEmpty() || !runs.isEmpty()) endParagraph(false);
        closeTable();
        while (body.size() > 1 && body.getLast() instanceof Block.Para p && p.runs().isEmpty()) body.removeLast();
    }

    private void flushHex(java.io.ByteArrayOutputStream hex, State st) {
        if (hex.size() == 0) return;
        text(new String(hex.toByteArray(), charset), st);
        hex.reset();
    }

    /** Handles one control word; returns how many following characters to skip (after \\u). */
    private int control(String word, Integer param, State st, State parent) {
        if (SKIP.contains(word)) {
            st.skip = true;
            return 0;
        }
        switch (word) {
            case "listtext", "pntext" -> st.listText = true;
            case "stylesheet" -> {
                st.styleSheet = true;
                styleNumber = 0;
                styleName.setLength(0);
            }
            case "s" -> {
                if (st.styleSheet) {
                    styleNumber = param == null ? 0 : param;
                    styleName.setLength(0);
                } else if (param != null && sheet.containsKey(param)) {
                    style = sheet.get(param);
                }
            }
            case "ls" -> {
                if (param != null && param > 0 && !style.isHeading() && !style.isList()) style = Style.BULLET;
            }
            case "ansicpg" -> {
                try {
                    if (param != null) charset = Charset.forName("windows-" + param);
                } catch (RuntimeException ignored) {
                    // unknown code page: keep 1252
                }
            }
            case "uc" -> st.uc = param == null ? 1 : Math.max(0, param);
            case "u" -> {
                if (param != null) {
                    int cp = param < 0 ? param + 65536 : param;
                    text(String.valueOf((char) cp), st);
                }
                return st.uc;
            }
            case "par" -> endParagraph(false);
            case "line" -> {
                if (!buf.isEmpty()) runs.add(new Run(buf.toString(), bufMarks, null, null, bufSize / 2f));
                buf.setLength(0);
                runs.add(Run.of(Break.LINE));
            }
            case "page" -> {
                endParagraph(false);
                body.add(new Block.PageBreak());
            }
            case "tab" -> text("\t", st);
            case "emdash" -> text("—", st);
            case "endash" -> text("–", st);
            case "bullet" -> text("•", st);
            case "lquote" -> text("‘", st);
            case "rquote" -> text("’", st);
            case "ldblquote" -> text("“", st);
            case "rdblquote" -> text("”", st);
            case "pard" -> {
                style = Style.NORMAL;
                align = Align.LEFT;
                inTable = false;
                breakBefore = false;
            }
            case "intbl" -> inTable = true;
            case "pagebb" -> breakBefore = true;
            case "cell" -> endParagraph(true);
            case "row" -> {
                if (!row.isEmpty()) rows.add(row);
                row = new ArrayList<>();
            }
            case "qc" -> align = Align.CENTER;
            case "qr" -> align = Align.RIGHT;
            case "qj" -> align = Align.JUSTIFY;
            case "ql" -> align = Align.LEFT;
            case "outlinelevel" -> style = switch (param == null ? 9 : param) {
                case 0 -> Style.HEADING1;
                case 1 -> Style.HEADING2;
                case 2 -> Style.HEADING3;
                default -> style;
            };
            case "pnlvlblt" -> style = Style.BULLET;
            case "pnlvlbody" -> style = Style.NUMBERED;
            case "plain" -> {
                st.marks.clear();
                st.halfPoints = 0;
            }
            case "fs" -> st.halfPoints = param == null || param == 24 ? 0 : Math.max(0, param);   // 12 pt is RTF's default
            case "b" -> toggle(st, Mark.BOLD, param);
            case "i" -> toggle(st, Mark.ITALIC, param);
            case "strike", "striked" -> toggle(st, Mark.STRIKE, param);
            case "ul", "uld", "uldb", "ulw" -> toggle(st, Mark.UNDERLINE, param);
            case "ulnone" -> st.marks.remove(Mark.UNDERLINE);
            default -> {
            }
        }
        return 0;
    }

    private static void toggle(State st, Mark m, Integer param) {
        if (param == null || param != 0) st.marks.add(m);
        else st.marks.remove(m);
    }

    private void text(String t, State st) {
        if (st.skip) return;
        if (st.styleSheet) {
            for (char ch : t.toCharArray()) {
                if (ch == ';') {
                    Style named = DocxReader.byName(styleName.toString().strip());
                    if (named != null) sheet.put(styleNumber, named);
                    styleName.setLength(0);
                } else {
                    styleName.append(ch);
                }
            }
            return;
        }
        if (st.listText) {
            listMarker.append(t);
            return;
        }
        if (!buf.isEmpty() && (!bufMarks.equals(st.marks) || bufSize != st.halfPoints)) {
            runs.add(new Run(buf.toString(), bufMarks, null, null, bufSize / 2f));
            buf.setLength(0);
        }
        bufMarks = EnumSet.copyOf(st.marks);
        bufSize = st.halfPoints;
        buf.append(t);
    }

    private void endParagraph(boolean cellEnd) {
        if (!buf.isEmpty()) runs.add(new Run(buf.toString(), bufMarks, null, null, bufSize / 2f));
        buf.setLength(0);
        Style s = style;
        if (!listMarker.isEmpty() && !s.isHeading()) s = listMarker.toString().matches("(?s).*[0-9A-Za-z].*") ? Style.NUMBERED : Style.BULLET;
        else if (s.isList() && !listMarker.isEmpty() && listMarker.toString().matches("(?s).*[0-9].*")) s = Style.NUMBERED;
        listMarker.setLength(0);
        if (s != Style.NORMAL) {
            // a styled paragraph's size comes from RTF's stylesheet, not a choice: let the style size it
            List<Run> plain = new ArrayList<>();
            for (Run r : runs) plain.add(r.withSize(0f));
            runs = plain;
        }
        Block.Para p = new Block.Para(s, align, 0, runs);
        runs = new ArrayList<>();
        if (cellEnd || inTable) {
            cell.add(p);
            if (cellEnd) {
                row.add(cell);
                cell = new ArrayList<>();
            }
            return;
        }
        closeTable();
        if (breakBefore && !body.isEmpty()) body.add(new Block.PageBreak());
        breakBefore = false;
        body.add(p);
    }

    private void closeTable() {
        if (!row.isEmpty()) rows.add(row);
        row = new ArrayList<>();
        if (!rows.isEmpty()) body.add(new Block.Table(rows));
        rows = new ArrayList<>();
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
