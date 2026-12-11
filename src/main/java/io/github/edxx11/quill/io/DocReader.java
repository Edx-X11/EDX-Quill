package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Run;
import io.github.edxx11.quill.model.Style;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads Word 97–2003 documents (.doc, [MS-DOC]). Gets every word of the main text through the piece table, and on
 * top of that the paragraph styles (title, headings, quotes, lists), alignment, tables, page breaks, and bold,
 * italic, underline and strikethrough, read from the formatting pages. Images, footnotes, headers and text boxes
 * are left out. Files that are really RTF or HTML with a .doc name (Word could save those) are read too.
 */
public final class DocReader {

    private static final Charset CP1252 = Charset.forName("windows-1252");
    /** Byte to character for 8-bit ("compressed") text, built once. */
    private static final char[] CP1252_TABLE = new char[256];

    static {
        byte[] all = new byte[256];
        for (int i = 0; i < 256; i++) all[i] = (byte) i;
        String decoded = new String(all, CP1252);
        for (int i = 0; i < 256; i++) CP1252_TABLE[i] = decoded.charAt(i);
    }

    private final ByteBuffer word;
    private final ByteBuffer table;
    private final byte[] wordBytes;
    private final int ccpText;
    /** Piece table: cp[i]..cp[i+1] come from fc[i], compressed (8-bit) or not. */
    private int[] pieceCp = new int[0];
    private int[] pieceFc = new int[0];
    private boolean[] pieceCompressed = new boolean[0];
    /** Formatting runs, by file position. */
    private final List<int[]> paraRuns = new ArrayList<>();   // {fcStart, fcEnd, istd, jc, inTable, ttp, list, breakBefore, level}
    private final List<int[]> charRuns = new ArrayList<>();   // {fcStart, fcEnd, marks bitset}
    private final Map<Integer, Style> styleByIstd = new HashMap<>();
    /** List format override (ilfo, 1-based) -> whether the list's first level is numbered. */
    private final Map<Integer, Boolean> numberedByLfo = new HashMap<>();
    /** Font names by index, from the font table. */
    private final List<String> fontNames = new ArrayList<>();

    private DocReader(byte[] wordDocument, byte[] tableStream) throws IOException {
        wordBytes = wordDocument;
        word = ByteBuffer.wrap(wordDocument).order(ByteOrder.LITTLE_ENDIAN);
        table = ByteBuffer.wrap(tableStream).order(ByteOrder.LITTLE_ENDIAN);
        int csw = u16(word, 32);
        int lwStart = 34 + csw * 2;
        int cslw = u16(word, lwStart);
        int lw = lwStart + 2;
        ccpText = word.getInt(lw + 3 * 4);
        int fcLcb = lw + cslw * 4 + 2;
        int cbRgFcLcb = u16(word, lw + cslw * 4);
        if (cbRgFcLcb < 34) throw new IOException("This Word file is too old to read (Word 6 or 95). Open it in Word and save it again.");
        readPieces(word.getInt(fcLcb + 33 * 8), word.getInt(fcLcb + 33 * 8 + 4));
        readStyles(word.getInt(fcLcb + 8), word.getInt(fcLcb + 8 + 4));
        readFonts(word.getInt(fcLcb + 15 * 8), word.getInt(fcLcb + 15 * 8 + 4));
        if (cbRgFcLcb > 74) readLists(word.getInt(fcLcb + 73 * 8), word.getInt(fcLcb + 73 * 8 + 4),
                word.getInt(fcLcb + 74 * 8), word.getInt(fcLcb + 74 * 8 + 4));
        readFormatting(word.getInt(fcLcb + 13 * 8), word.getInt(fcLcb + 13 * 8 + 4), true);
        readFormatting(word.getInt(fcLcb + 12 * 8), word.getInt(fcLcb + 12 * 8 + 4), false);
    }

    public static Doc read(byte[] data) throws IOException {
        String head = new String(data, 0, Math.min(data.length, 512), StandardCharsets.ISO_8859_1).stripLeading();
        if (head.startsWith("{\\rtf")) return RtfReader.read(data);
        if (!Cfb.looksLike(data)) {
            String lower = head.toLowerCase(Locale.ROOT);
            if (lower.startsWith("<html") || lower.startsWith("<!doctype html") || lower.startsWith("mime-version")
                    || lower.startsWith("<?xml")) {
                return HtmlText.read(data);
            }
            throw new IOException("This doesn't look like a Word document.");
        }
        Cfb cfb = Cfb.open(data);
        byte[] wd = cfb.stream("WordDocument");
        if (wd == null) throw new IOException("This Office file isn't a Word document (no WordDocument inside).");
        if (wd.length < 0x200 || u16(ByteBuffer.wrap(wd).order(ByteOrder.LITTLE_ENDIAN), 0) != 0xA5EC) {
            throw new IOException("This Word file is too old or damaged to read.");
        }
        int flags = u16(ByteBuffer.wrap(wd).order(ByteOrder.LITTLE_ENDIAN), 0x0A);
        if ((flags & 0x0100) != 0) throw new IOException("This document is password-protected. Remove the password in Word, then open it here.");
        byte[] tbl = cfb.stream((flags & 0x0200) != 0 ? "1Table" : "0Table");
        if (tbl == null) throw new IOException("This Word document is damaged (its table stream is missing).");
        try {
            return new DocReader(wd, tbl).build(titleOf(cfb));
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new IOException("This Word document is damaged and couldn't be read.", e);
        }
    }

    /** The title from the summary information, if there is one. */
    private static String titleOf(Cfb cfb) {
        try {
            byte[] si = cfb.stream("\u0005SummaryInformation");
            if (si == null || si.length < 48) return "";
            ByteBuffer b = ByteBuffer.wrap(si).order(ByteOrder.LITTLE_ENDIAN);
            int section = b.getInt(44);
            int count = b.getInt(section + 4);
            for (int i = 0; i < count && i < 64; i++) {
                int id = b.getInt(section + 8 + i * 8);
                int off = section + b.getInt(section + 12 + i * 8);
                if (id == 2 && b.getInt(off) == 30) {   // PIDSI_TITLE, VT_LPSTR
                    int len = b.getInt(off + 4);
                    if (len <= 0 || len > 1024) return "";
                    return new String(si, off + 8, len, CP1252).replace("\0", "").strip();
                }
            }
        } catch (IOException | RuntimeException e) {
            // no title is fine
        }
        return "";
    }

    private static int u16(ByteBuffer b, int at) {
        return b.getShort(at) & 0xFFFF;
    }

    // ------------------------------------------------------------------------------------ piece table

    private void readPieces(int fcClx, int lcbClx) throws IOException {
        if (lcbClx <= 0 || fcClx < 0 || fcClx + lcbClx > table.capacity()) throw new IOException("This Word document is damaged (no text table).");
        int pos = fcClx;
        int end = fcClx + lcbClx;
        while (pos < end) {
            int type = table.get(pos);
            if (type == 1) {   // Prc: skip its property list
                pos += 3 + u16(table, pos + 1);
            } else if (type == 2) {
                int lcb = table.getInt(pos + 1);
                int plc = pos + 5;
                int n = (lcb - 4) / 12;
                if (n <= 0 || plc + lcb > table.capacity()) throw new IOException("This Word document is damaged (empty text table).");
                pieceCp = new int[n + 1];
                pieceFc = new int[n];
                pieceCompressed = new boolean[n];
                for (int i = 0; i <= n; i++) pieceCp[i] = table.getInt(plc + i * 4);
                for (int i = 0; i < n; i++) {
                    int pcd = plc + (n + 1) * 4 + i * 8;
                    int fc = table.getInt(pcd + 2);
                    pieceCompressed[i] = (fc & 0x40000000) != 0;
                    pieceFc[i] = pieceCompressed[i] ? (fc & 0x3FFFFFFF) / 2 : fc & 0x3FFFFFFF;
                }
                return;
            } else {
                throw new IOException("This Word document is damaged (unexpected text table).");
            }
        }
        throw new IOException("This Word document is damaged (no piece table).");
    }

    /** The main text, character by character, with each character's file position. */
    private record Text(char[] chars, int[] fcs) {
    }

    private Text text() {
        int total = Math.max(0, Math.min(ccpText, pieceCp[pieceCp.length - 1]));
        char[] chars = new char[total];
        int[] fcs = new int[total];
        int n = 0;
        for (int i = 0; i < pieceFc.length && n < total; i++) {
            int from = pieceCp[i];
            int to = Math.min(pieceCp[i + 1], total);
            for (int cp = from; cp < to && n < total; cp++) {
                int k = cp - from;
                if (pieceCompressed[i]) {
                    int fc = pieceFc[i] + k;
                    if (fc >= wordBytes.length) break;
                    chars[n] = CP1252_TABLE[wordBytes[fc] & 0xFF];
                    fcs[n++] = fc;
                } else {
                    int fc = pieceFc[i] + k * 2;
                    if (fc + 1 >= wordBytes.length) break;
                    chars[n] = word.getChar(fc);
                    fcs[n++] = fc;
                }
            }
        }
        return new Text(Arrays.copyOf(chars, n), Arrays.copyOf(fcs, n));
    }

    // ----------------------------------------------------------------------------------------- styles

    private void readStyles(int fc, int lcb) {
        if (lcb <= 0 || fc < 0 || fc + lcb > table.capacity()) return;
        try {
            int cbStshi = u16(table, fc);
            int stshi = fc + 2;
            int cstd = u16(table, stshi);
            int cbBase = u16(table, stshi + 2);
            int pos = stshi + cbStshi;
            for (int istd = 0; istd < cstd && pos + 2 <= fc + lcb; istd++) {
                int cbStd = u16(table, pos);
                int std = pos + 2;
                pos = std + cbStd;
                if (cbStd == 0) continue;
                int sti = u16(table, std) & 0x0FFF;
                String name = "";
                int nameAt = std + cbBase;
                if (nameAt + 2 <= pos) {
                    int cch = u16(table, nameAt);
                    if (cch > 0 && cch < 256 && nameAt + 2 + cch * 2 <= pos) {
                        byte[] nb = new byte[cch * 2];
                        table.get(nameAt + 2, nb);
                        name = new String(nb, StandardCharsets.UTF_16LE);
                    }
                }
                Style s = switch (sti) {
                    case 1 -> Style.HEADING1;
                    case 2 -> Style.HEADING2;
                    case 3, 4, 5, 6, 7, 8, 9 -> Style.HEADING3;
                    case 62 -> Style.TITLE;
                    default -> DocxReader.byName(name);
                };
                if (s != null) styleByIstd.put(istd, s);
            }
        } catch (IndexOutOfBoundsException e) {
            styleByIstd.clear();   // damaged style sheet: carry on with plain paragraphs
        }
    }

    // ------------------------------------------------------------------------------------------ lists

    /** Reads which lists are numbered and which are bullets (PlfLst, then PlfLfo maps overrides to lists). */
    private void readLists(int fcLst, int lcbLst, int fcLfo, int lcbLfo) {
        if (lcbLst < 2 || lcbLfo < 4 || fcLst < 0 || fcLfo < 0 || fcLst + lcbLst > table.capacity() || fcLfo + lcbLfo > table.capacity()) return;
        try {
            Map<Integer, Boolean> numberedByLsid = new HashMap<>();
            int count = u16(table, fcLst);
            int[] lsids = new int[count];
            boolean[] simple = new boolean[count];
            for (int i = 0; i < count; i++) {
                int at = fcLst + 2 + i * 28;
                lsids[i] = table.getInt(at);
                simple[i] = (table.get(at + 26) & 1) != 0;
            }
            int pos = fcLst + 2 + count * 28;
            for (int i = 0; i < count; i++) {
                int levels = simple[i] ? 1 : 9;
                for (int l = 0; l < levels; l++) {
                    int nfc = table.get(pos + 4) & 0xFF;
                    int cbChpx = table.get(pos + 24) & 0xFF;
                    int cbPapx = table.get(pos + 25) & 0xFF;
                    if (l == 0) numberedByLsid.put(lsids[i], nfc != 23 && nfc != 255);   // 23 = bullet, 255 = none
                    pos += 28 + cbPapx + cbChpx;
                    int cch = u16(table, pos);
                    pos += 2 + cch * 2;
                }
            }
            int lfos = table.getInt(fcLfo);
            for (int i = 0; i < lfos && i < 10_000; i++) {
                int lsid = table.getInt(fcLfo + 4 + i * 16);
                numberedByLfo.put(i + 1, numberedByLsid.getOrDefault(lsid, false));
            }
        } catch (IndexOutOfBoundsException e) {
            numberedByLfo.clear();   // damaged list table: lists come out as bullets
        }
    }

    // ------------------------------------------------------------------------------------- formatting

    /** Reads the paragraph (PAPX) or character (CHPX) formatting pages listed by a PlcBte. */
    /** Font names by index (SttbfFfn): each FFN is its length minus one, 39 bytes of details, then the name. */
    private void readFonts(int fc, int lcb) {
        if (lcb < 4 || fc < 0 || fc + lcb > table.capacity()) return;
        int end = fc + lcb;
        int count = u16(table, fc);
        int pos = fc + 4;
        for (int i = 0; i < count && pos < end; i++) {
            int size = (table.get(pos) & 0xFF) + 1;
            if (size < 41 || pos + size > end) break;
            StringBuilder name = new StringBuilder();
            for (int at = pos + 40; at + 1 < pos + size; at += 2) {
                char ch = table.getChar(at);
                if (ch == 0) break;
                name.append(ch);
            }
            fontNames.add(name.toString());
            pos += size;
        }
    }

    private void readFormatting(int fc, int lcb, boolean paragraphs) {
        if (lcb < 8 || fc < 0 || fc + lcb > table.capacity()) return;
        int n = (lcb - 4) / 8;
        for (int i = 0; i < n; i++) {
            int pn = table.getInt(fc + (n + 1) * 4 + i * 4) & 0x3FFFFF;
            int page = pn * 512;
            if (page < 0 || page + 512 > wordBytes.length) continue;
            try {
                if (paragraphs) papxPage(page);
                else chpxPage(page);
            } catch (IndexOutOfBoundsException e) {
                // one damaged page loses its formatting, not the text
            }
        }
        (paragraphs ? paraRuns : charRuns).sort((a, b) -> Integer.compare(a[0], b[0]));
    }

    private void papxPage(int page) {
        int crun = wordBytes[page + 511] & 0xFF;
        for (int k = 0; k < crun; k++) {
            int fcStart = word.getInt(page + k * 4);
            int fcEnd = word.getInt(page + (k + 1) * 4);
            int bx = page + (crun + 1) * 4 + k * 13;
            int off = (wordBytes[bx] & 0xFF) * 2;
            int istd = 0;
            int jc = 0;
            int inTable = 0;
            int ttp = 0;
            int list = 0;
            int breakBefore = 0;
            int level = 0;
            if (off != 0) {
                int at = page + off;
                int cb = wordBytes[at] & 0xFF;
                int len;
                int start;
                if (cb == 0) {
                    len = (wordBytes[at + 1] & 0xFF) * 2;
                    start = at + 2;
                } else {
                    len = cb * 2 - 1;
                    start = at + 1;
                }
                if (len >= 2) {
                    istd = u16(word, start);
                    int[] props = sprms(start + 2, start + len, true);
                    jc = props[0];
                    inTable = props[1];
                    ttp = props[2];
                    list = props[3];
                    breakBefore = props[4];
                    level = props[5];
                }
            }
            paraRuns.add(new int[]{fcStart, fcEnd, istd, jc, inTable, ttp, list, breakBefore, level});
        }
    }

    private void chpxPage(int page) {
        int crun = wordBytes[page + 511] & 0xFF;
        for (int k = 0; k < crun; k++) {
            int fcStart = word.getInt(page + k * 4);
            int fcEnd = word.getInt(page + (k + 1) * 4);
            int off = (wordBytes[page + (crun + 1) * 4 + k] & 0xFF) * 2;
            int[] props = {0, -1, 0};
            if (off != 0) {
                int at = page + off;
                int cb = wordBytes[at] & 0xFF;
                props = sprms(at + 1, at + 1 + cb, false);
            }
            charRuns.add(new int[]{fcStart, fcEnd, props[0], props[1], props[2]});
        }
    }

    /**
     * Walks a property list. For paragraphs returns {alignment, in table, row end, list}; for characters returns
     * {mark bits, font index or -1, size in half points or 0}.
     */
    private int[] sprms(int from, int to, boolean paragraph) {
        int[] out = new int[6];
        if (!paragraph) out[1] = -1;
        int pos = from;
        while (pos + 2 <= to) {
            int sprm = u16(word, pos);
            pos += 2;
            int spra = sprm >>> 13;
            int size = switch (spra) {
                case 0, 1 -> 1;
                case 2, 4, 5 -> 2;
                case 3 -> 4;
                case 7 -> 3;
                default -> {
                    if (sprm == 0xD608 || sprm == 0xC615) yield -1;   // two-byte length forms
                    yield (wordBytes[pos] & 0xFF) + 1;
                }
            };
            if (size == -1) {
                size = u16(word, pos) + 2;
                if (sprm == 0xD608) size -= 1;
            }
            if (pos + size > to) break;
            int b = wordBytes[pos] & 0xFF;
            if (paragraph) {
                switch (sprm) {
                    case 0x2403, 0x2461 -> out[0] = b;
                    case 0x2416 -> out[1] = b;
                    case 0x2417, 0x244B -> out[2] = b;
                    case 0x460B -> out[3] = u16(word, pos);
                    case 0x2407 -> out[4] = b;
                    case 0x260A -> out[5] = b;
                    default -> {
                    }
                }
            } else {
                boolean on = b == 1 || b == 0x81;
                switch (sprm) {
                    case 0x0835 -> out[0] = on ? out[0] | 1 : out[0] & ~1;
                    case 0x0836 -> out[0] = on ? out[0] | 2 : out[0] & ~2;
                    case 0x0837, 0x2A53 -> out[0] = on ? out[0] | 4 : out[0] & ~4;
                    case 0x2A3E -> out[0] = b != 0 ? out[0] | 8 : out[0] & ~8;
                    case 0x4A4F -> out[1] = u16(word, pos);   // sprmCRgFtc0: the font for Latin text
                    case 0x4A43 -> out[2] = u16(word, pos);   // sprmCHps: size in half points
                    default -> {
                    }
                }
            }
            pos += size;
        }
        return out;
    }

    private static int[] find(List<int[]> runs, int fc) {
        int lo = 0;
        int hi = runs.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int[] r = runs.get(mid);
            if (fc < r[0]) hi = mid - 1;
            else if (fc >= r[1]) lo = mid + 1;
            else return r;
        }
        return null;
    }

    /** One number for a character run's whole formatting, so neighbouring runs can be compared. */
    private static long key(int[] cr) {
        if (cr == null) return 0xFFFF00L;   // no formatting: font index -1
        return (cr[2] & 0xFFL) | ((cr[3] & 0xFFFFL) << 8) | ((cr[4] & 0xFFFFL) << 24);
    }

    private Run run(String text, long key) {
        if (key < 0) key = key(null);
        EnumSet<Mark> m = EnumSet.copyOf(marks((int) (key & 0xFF)));
        int ftc = (int) ((key >>> 8) & 0xFFFF);
        int hps = (int) ((key >>> 24) & 0xFFFF);
        String font = ftc < fontNames.size() ? fontNames.get(ftc) : null;
        if (font != null && DocxReader.isMonospace(font)) {
            m.add(Mark.CODE);
            font = null;
        }
        return new Run(text, m, null, font, hps / 2f);
    }

    private static Set<Mark> marks(int bits) {
        EnumSet<Mark> m = EnumSet.noneOf(Mark.class);
        if ((bits & 1) != 0) m.add(Mark.BOLD);
        if ((bits & 2) != 0) m.add(Mark.ITALIC);
        if ((bits & 4) != 0) m.add(Mark.STRIKE);
        if ((bits & 8) != 0) m.add(Mark.UNDERLINE);
        return m;
    }

    // -------------------------------------------------------------------------------------- building

    private Doc build(String title) {
        Text t = text();
        List<Block> body = new ArrayList<>();
        List<List<List<Block.Para>>> rows = new ArrayList<>();
        List<List<Block.Para>> row = new ArrayList<>();
        List<Block.Para> cell = new ArrayList<>();

        List<Run> runs = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        long bufMarks = -1;
        int fieldInstr = 0;   // > 0 while inside field instructions (hidden)
        java.util.ArrayDeque<Boolean> fields = new java.util.ArrayDeque<>();

        for (int i = 0; i < t.chars.length; i++) {
            char c = t.chars[i];
            int fc = t.fcs[i];
            switch (c) {
                case 0x13 -> {
                    fields.push(Boolean.TRUE);
                    continue;
                }
                case 0x14 -> {
                    if (!fields.isEmpty()) {
                        fields.pop();
                        fields.push(Boolean.FALSE);
                    }
                    continue;
                }
                case 0x15 -> {
                    if (!fields.isEmpty()) fields.pop();
                    continue;
                }
                default -> {
                }
            }
            fieldInstr = fields.contains(Boolean.TRUE) ? 1 : 0;
            if (fieldInstr > 0 && c != '\r' && c != 0x07) continue;

            if (c == '\r' || c == 0x07 || c == 0x0C) {
                if (!buf.isEmpty()) runs.add(run(buf.toString(), bufMarks));
                buf.setLength(0);
                bufMarks = -1;
                int[] pr = find(paraRuns, fc);
                Style style = pr == null ? Style.NORMAL : styleByIstd.getOrDefault(pr[2], Style.NORMAL);
                if (pr != null && pr[6] != 0 && !style.isHeading()) {
                    style = numberedByLfo.getOrDefault(pr[6], false) ? Style.NUMBERED : Style.BULLET;
                }
                Align align = pr == null ? Align.LEFT : switch (pr[3]) {
                    case 1 -> Align.CENTER;
                    case 2 -> Align.RIGHT;
                    case 3, 4, 5 -> Align.JUSTIFY;
                    default -> Align.LEFT;
                };
                Block.Para para = new Block.Para(style, align, pr == null ? 0 : pr[8], runs);
                runs = new ArrayList<>();
                boolean inTable = c == 0x07 || (pr != null && pr[4] != 0);
                boolean rowEnd = c == 0x07 && pr != null && pr[5] != 0;
                if (c == 0x07 && pr == null && cell.isEmpty() && para.runs().isEmpty() && !row.isEmpty()) rowEnd = true;
                if (inTable) {
                    if (rowEnd) {
                        if (!row.isEmpty()) rows.add(row);
                        row = new ArrayList<>();
                        cell = new ArrayList<>();
                    } else {
                        cell.add(para);
                        if (c == 0x07) {
                            row.add(cell);
                            cell = new ArrayList<>();
                        }
                    }
                    continue;
                }
                if (!rows.isEmpty() || !row.isEmpty()) {
                    if (!row.isEmpty()) rows.add(row);
                    body.add(new Block.Table(rows));
                    rows = new ArrayList<>();
                    row = new ArrayList<>();
                }
                if (pr != null && pr[7] != 0 && !body.isEmpty()) body.add(new Block.PageBreak());
                body.add(para);
                if (c == 0x0C) body.add(new Block.PageBreak());
                continue;
            }
            char out = switch (c) {
                case 0x0B -> '\n';     // line break: becomes a new paragraph below
                case 0x1E -> '-';      // non-breaking hyphen
                case 0x09 -> '\t';
                default -> c;
            };
            if (c == 0x1F || c == 0x01 || c == 0x08 || c == 0x05 || c == 0x02 || (c < 0x20 && out == c && c != '\t')) continue;
            int[] cr = find(charRuns, fc);
            long m = key(cr);
            if (bufMarks != -1 && m != bufMarks && !buf.isEmpty()) {
                runs.add(run(buf.toString(), bufMarks));
                buf.setLength(0);
            }
            bufMarks = m;
            if (out == '\n') {
                if (!buf.isEmpty()) runs.add(run(buf.toString(), bufMarks));
                buf.setLength(0);
                body.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, runs));
                runs = new ArrayList<>();
                continue;
            }
            buf.append(out);
        }
        if (!buf.isEmpty()) runs.add(run(buf.toString(), bufMarks));
        if (!runs.isEmpty()) body.add(new Block.Para(Style.NORMAL, Align.LEFT, 0, runs));
        if (!row.isEmpty()) rows.add(row);
        if (!rows.isEmpty()) body.add(new Block.Table(rows));
        // Word ends the main text with an empty paragraph mark; drop it
        while (body.size() > 1 && body.getLast() instanceof Block.Para p && p.runs().isEmpty()) body.removeLast();
        return new Doc(new Doc.Meta(title, "", Doc.PageSize.A4, 1440), body);
    }
}
