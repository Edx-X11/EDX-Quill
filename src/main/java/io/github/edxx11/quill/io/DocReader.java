package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Align;
import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Break;
import io.github.edxx11.quill.model.Change;
import io.github.edxx11.quill.model.Comment;
import io.github.edxx11.quill.model.Doc;
import io.github.edxx11.quill.model.Inline;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.model.Note;
import io.github.edxx11.quill.model.ParaFormat;
import io.github.edxx11.quill.model.Picture;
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
import java.util.Objects;

/**
 * Reads Word 97–2003 documents (.doc, [MS-DOC]). Gets every word of the main text through the piece table, and on
 * top of that the paragraph styles, spacing and alignment, lists, tables with their merged cells, page breaks, fonts,
 * sizes, colours and the rest of a character's looks from the formatting pages; and pictures, footnotes, comments,
 * links, paper, header and footer from tables of their own. Tracked changes stay tracked. The words in text boxes
 * are kept as paragraphs; drawings are left out. Files that are really RTF or HTML with a .doc name (Word could save
 * those) are read too. The phone version reads them the same way, in mobile/web/doc.js.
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
    /** Pictures and long property lists. */
    private final byte[] dataBytes;
    private final ByteBuffer data;
    /** How many characters each part of the text has: 3 main, 4 footnotes, 5 headers, 7 comments, 8 endnotes, 9 boxes. */
    private final int[] lengths = new int[11];
    private final int fcLcb;
    private final int cbRgFcLcb;
    /** Piece table: cp[i]..cp[i+1] come from fc[i], compressed (8-bit) or not. */
    private int[] pieceCp = new int[0];
    private int[] pieceFc = new int[0];
    private boolean[] pieceCompressed = new boolean[0];
    /** Formatting runs, by file position. */
    private final List<ParaLook> paraRuns = new ArrayList<>();
    private final List<CharLook> charRuns = new ArrayList<>();
    private final Map<Integer, Style> styleByIstd = new HashMap<>();
    /** List format override (ilfo, 1-based) -> whether the list's first level is numbered. */
    private final Map<Integer, Boolean> numberedByLfo = new HashMap<>();
    /** Font names by index, from the font table. */
    private final List<String> fontNames = new ArrayList<>();
    private Text text;
    /** What stands at a character: a footnote or comment mentioned there, or a picture or text box anchored there. */
    private final Map<Integer, Inline> inlineAt = new HashMap<>();
    private final Map<Integer, Comment> commentAt = new HashMap<>();
    private final Map<Integer, int[]> boxAt = new HashMap<>();

    /** A paragraph's looks, over a stretch of the file. */
    private static final class ParaLook {
        int from;
        int to;
        int style;
        int align;
        boolean inTable;
        boolean rowEnd;
        int list;
        int level;
        boolean pageBreak;
        int left;
        int first;
        int before = -1;
        int after = -1;
        float line;
        boolean heading;
        int[] edges;
        int[] cellFlags;
        final Map<Integer, Integer> down = new HashMap<>();
        final Map<Integer, String> fills = new HashMap<>();
    }

    private static final class CharLook {
        int from;
        int to;
        final EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        int font = -1;
        int halfPoints;
        String color;
        String behind;
        int picture = -1;
        boolean fieldData;
        boolean deleted;
        boolean added;
        int addedBy = -1;
        int addedWhen;
        int deletedBy = -1;
        int deletedWhen;

        boolean like(CharLook o) {
            return deleted == o.deleted && added == o.added && addedBy == o.addedBy && deletedBy == o.deletedBy && marks.equals(o.marks) && font == o.font && halfPoints == o.halfPoints && Objects.equals(color, o.color) && Objects.equals(behind, o.behind);
        }

        void set(Mark m, boolean on) {
            if (on) marks.add(m);
            else marks.remove(m);
        }
    }

    private static final CharLook PLAIN = new CharLook();
    private static final ParaLook BODY = new ParaLook();
    /** Word's sixteen numbered colours. */
    private static final String[] INK = {null, "000000", "0000FF", "00FFFF", "00FF00", "FF00FF", "FF0000", "FFFF00", "FFFFFF",
            "000080", "008080", "008000", "800080", "800000", "808000", "808080", "C0C0C0"};

    private DocReader(byte[] wordDocument, byte[] tableStream, byte[] dataStream) throws IOException {
        wordBytes = wordDocument;
        word = ByteBuffer.wrap(wordDocument).order(ByteOrder.LITTLE_ENDIAN);
        table = ByteBuffer.wrap(tableStream).order(ByteOrder.LITTLE_ENDIAN);
        dataBytes = dataStream == null ? new byte[0] : dataStream;
        data = ByteBuffer.wrap(dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        int csw = u16(word, 32);
        int lwStart = 34 + csw * 2;
        int cslw = u16(word, lwStart);
        int lw = lwStart + 2;
        for (int i = 3; i < lengths.length && i < cslw; i++) lengths[i] = Math.max(0, Math.min(wordBytes.length, word.getInt(lw + i * 4)));
        fcLcb = lw + cslw * 4 + 2;
        cbRgFcLcb = u16(word, lw + cslw * 4);
        if (cbRgFcLcb < 34) throw new IOException("This Word file is too old to read (Word 6 or 95). Open it in Word and save it again.");
        readPieces(word.getInt(fcLcb + 33 * 8), word.getInt(fcLcb + 33 * 8 + 4));
        readStyles(word.getInt(fcLcb + 8), word.getInt(fcLcb + 8 + 4));
        readFonts(word.getInt(fcLcb + 15 * 8), word.getInt(fcLcb + 15 * 8 + 4));
        if (cbRgFcLcb > 74) readLists(word.getInt(fcLcb + 73 * 8), word.getInt(fcLcb + 73 * 8 + 4),
                word.getInt(fcLcb + 74 * 8), word.getInt(fcLcb + 74 * 8 + 4));
        readFormatting(word.getInt(fcLcb + 13 * 8), word.getInt(fcLcb + 13 * 8 + 4), true);
        readFormatting(word.getInt(fcLcb + 12 * 8), word.getInt(fcLcb + 12 * 8 + 4), false);
        text = text();
        // each of these is its own part of the file: a damaged one loses only itself
        quietly(() -> readNotes(2, 3, lengths[3]));
        quietly(() -> readNotes(46, 47, lengths[3] + lengths[4] + lengths[5] + lengths[6] + lengths[7]));
        quietly(this::readComments);
        quietly(this::readPeople);
        quietly(this::readDrawings);
    }

    private static void quietly(Runnable part) {
        try {
            part.run();
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            // damaged: the document opens without it
        }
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
            byte[] extra = null;
            try {
                extra = cfb.stream("Data");
            } catch (IOException e) {
                // the pictures are lost, the words aren't
            }
            return new DocReader(wd, tbl, extra).build(titleOf(cfb));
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
        int all = 0;
        for (int i = 3; i < lengths.length; i++) all += lengths[i];
        int total = Math.max(0, Math.min(Math.min(all, wordBytes.length), pieceCp[pieceCp.length - 1]));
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

    /** Reads the paragraph (PAPX) or character (CHPX) formatting pages listed by a PlcBte. */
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
        if (paragraphs) paraRuns.sort((a, b) -> Integer.compare(a.from, b.from));
        else charRuns.sort((a, b) -> Integer.compare(a.from, b.from));
    }

    private void papxPage(int page) {
        int crun = wordBytes[page + 511] & 0xFF;
        for (int k = 0; k < crun; k++) {
            ParaLook p = new ParaLook();
            p.from = word.getInt(page + k * 4);
            p.to = word.getInt(page + (k + 1) * 4);
            int off = (wordBytes[page + (crun + 1) * 4 + k * 13] & 0xFF) * 2;
            if (off != 0) {
                int at = page + off;
                int cb = wordBytes[at] & 0xFF;
                int len = cb == 0 ? (wordBytes[at + 1] & 0xFF) * 2 : cb * 2 - 1;
                int start = at + (cb == 0 ? 2 : 1);
                if (len >= 2) {
                    p.style = u16(word, start);
                    paraProps(word, wordBytes, start + 2, start + len, p, false);
                }
            }
            paraRuns.add(p);
        }
    }

    private void chpxPage(int page) {
        int crun = wordBytes[page + 511] & 0xFF;
        for (int k = 0; k < crun; k++) {
            CharLook c = new CharLook();
            c.from = word.getInt(page + k * 4);
            c.to = word.getInt(page + (k + 1) * 4);
            int off = (wordBytes[page + (crun + 1) * 4 + k] & 0xFF) * 2;
            if (off != 0) charProps(page + off + 1, page + off + 1 + (wordBytes[page + off] & 0xFF), c);
            charRuns.add(c);
        }
    }

    /** What to do with one property: its number, and where its value is. */
    private interface Property {
        void read(int sprm, int at);
    }

    private static void sprms(ByteBuffer b, byte[] bytes, int from, int to, Property each) {
        int pos = from;
        while (pos + 2 < to) {
            int sprm = u16(b, pos);
            pos += 2;
            int size = switch (sprm >>> 13) {
                case 0, 1 -> 1;
                case 2, 4, 5 -> 2;
                case 3 -> 4;
                case 7 -> 3;
                default -> {
                    if (sprm == 0xD608) yield u16(b, pos) + 1;   // a table's columns: a two-byte length
                    int n = bytes[pos] & 0xFF;
                    if (sprm != 0xC615 || n != 255) yield n + 1;
                    int gone = bytes[pos + 1] & 0xFF;            // so many tab stops that the length doesn't fit
                    yield 3 + gone * 4 + (bytes[pos + 2 + gone * 4] & 0xFF) * 3;
                }
            };
            if (pos + size > to) break;
            each.read(sprm, pos);
            pos += size;
        }
    }

    private void paraProps(ByteBuffer v, byte[] b, int from, int to, ParaLook p, boolean deep) {
        sprms(v, b, from, to, (sprm, at) -> {
            int n = b[at] & 0xFF;
            switch (sprm) {
                case 0x2403, 0x2461 -> p.align = n;
                case 0x2416 -> p.inTable = n != 0;
                case 0x2417, 0x244C -> p.rowEnd = n != 0;
                case 0x460B -> p.list = u16(v, at);
                case 0x2407 -> p.pageBreak = n != 0;
                case 0x260A -> p.level = n;
                case 0x840F, 0x845E -> p.left = v.getShort(at);
                case 0x8411, 0x8460 -> p.first = v.getShort(at);
                case 0xA413 -> p.before = u16(v, at);
                case 0xA414 -> p.after = u16(v, at);
                case 0x6412 -> {
                    if (v.getShort(at + 2) != 0) p.line = v.getShort(at) / 240f;
                }
                case 0x3404 -> p.heading = n != 0;
                case 0xD608 -> {
                    int cells = b[at + 2] & 0xFF;
                    int end = at + u16(v, at) + 1;
                    p.edges = new int[cells + 1];
                    p.cellFlags = new int[cells];
                    for (int i = 0; i <= cells; i++) p.edges[i] = v.getShort(at + 3 + i * 2);
                    for (int i = 0; i < cells; i++) {
                        int tc = at + 3 + (cells + 1) * 2 + i * 20;
                        if (tc + 2 <= end) p.cellFlags[i] = u16(v, tc);
                    }
                }
                case 0xD62B -> p.down.put(b[at + 1] & 0xFF, b[at + 2] & 0xFF);
                case 0xD609 -> {
                    for (int i = 0; i < n / 2; i++) {
                        int shd = u16(v, at + 1 + i * 2);
                        String c = ink(shd >>> 10 == 1 ? shd & 31 : shd >>> 5 & 31);
                        if (c != null) p.fills.putIfAbsent(i, c);
                    }
                }
                case 0xD612, 0xD616, 0xD60C -> {
                    int first = sprm == 0xD612 ? 0 : sprm == 0xD616 ? 22 : 44;
                    for (int i = 0; i < n / 10; i++) p.fills.put(first + i, shade(v, at + 1 + i * 10));
                }
                case 0x6645, 0x6646 -> {   // too long for its page: the list is among the pictures
                    int far = v.getInt(at);
                    if (!deep && far >= 0 && far + 2 <= dataBytes.length) paraProps(data, dataBytes, far + 2, Math.min(dataBytes.length, far + 2 + u16(data, far)), p, true);
                }
                default -> {
                }
            }
        });
    }

    private void charProps(int from, int to, CharLook c) {
        sprms(word, wordBytes, from, to, (sprm, at) -> {
            int n = wordBytes[at] & 0xFF;
            boolean on = n == 1 || n == 0x81;
            switch (sprm) {
                case 0x0835 -> c.set(Mark.BOLD, on);
                case 0x0836 -> c.set(Mark.ITALIC, on);
                case 0x0837, 0x2A53 -> c.set(Mark.STRIKE, on);
                case 0x2A3E -> c.set(Mark.UNDERLINE, n != 0);
                case 0x2A48 -> {
                    c.set(Mark.SUPERSCRIPT, n == 1);
                    c.set(Mark.SUBSCRIPT, n == 2);
                }
                case 0x0800 -> c.deleted = on;
                case 0x0801 -> c.added = on;
                case 0x4804 -> c.addedBy = u16(word, at);
                case 0x6805 -> c.addedWhen = word.getInt(at);
                case 0x4863 -> c.deletedBy = u16(word, at);
                case 0x6864 -> c.deletedWhen = word.getInt(at);
                case 0x0806 -> c.fieldData = on;
                case 0x4A4F -> c.font = u16(word, at);
                case 0x4A43 -> c.halfPoints = u16(word, at);
                case 0x2A42 -> {
                    if (c.color == null) c.color = ink(n);
                }
                case 0x6870 -> c.color = rgb(word, at);
                case 0x2A0C -> c.behind = ink(n);
                case 0xCA71 -> {
                    if (c.behind == null) c.behind = shade(word, at + 1);
                }
                case 0x6A03 -> c.picture = word.getInt(at);
                default -> {
                }
            }
        });
    }

    /** Who made tracked changes, by number. */
    private final List<String> people = new ArrayList<>();

    private void readPeople() {
        if (cbRgFcLcb <= 51) return;
        int at = word.getInt(fcLcb + 51 * 8);
        int end = at + word.getInt(fcLcb + 51 * 8 + 4);
        if (at < 0 || end > table.capacity() || end - at < 6 || u16(table, at) != 0xFFFF) return;
        int n = u16(table, at + 2);
        at += 6;
        for (int i = 0; i < n && at + 2 <= end; i++) {
            int length = u16(table, at);
            people.add(new String(table.array(), at + 2, length * 2, StandardCharsets.UTF_16LE));
            at += 2 + length * 2;
        }
    }

    private Change change(CharLook c) {
        if (!c.deleted && !c.added) return null;
        int by = c.deleted && c.deletedBy >= 0 ? c.deletedBy : c.addedBy;
        int t = c.deleted && c.deletedWhen != 0 ? c.deletedWhen : c.addedWhen;
        String when = t == 0 ? "" : String.format(Locale.ROOT, "%04d-%02d-%02dT%02d:%02d:00Z", 1900 + (t >>> 20 & 511), t >>> 16 & 15, t >>> 11 & 31, t >>> 6 & 31, t & 63);
        return new Change(!c.deleted, by >= 0 && by < people.size() ? people.get(by) : "", when);
    }

    private static String ink(int n) {
        return n < INK.length ? INK[n] : null;
    }

    /** A colour as red, green, blue and whether it's "automatic"; null if it is. */
    private static String rgb(ByteBuffer b, int at) {
        return (b.get(at + 3) & 0xFF) == 0xFF ? null : String.format("%02X%02X%02X", b.get(at), b.get(at + 1), b.get(at + 2));
    }

    /** A shading's colour: the one in front if it's solid, or the one behind. */
    private static String shade(ByteBuffer b, int at) {
        return rgb(b, u16(b, at + 8) == 1 ? at : at + 4);
    }

    private ParaLook paraAt(int fc) {
        int lo = 0;
        int hi = paraRuns.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            ParaLook r = paraRuns.get(mid);
            if (fc < r.from) hi = mid - 1;
            else if (fc >= r.to) lo = mid + 1;
            else return r;
        }
        return null;
    }

    private CharLook lookAt(int fc) {
        int lo = 0;
        int hi = charRuns.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            CharLook r = charRuns.get(mid);
            if (fc < r.from) hi = mid - 1;
            else if (fc >= r.to) lo = mid + 1;
            else return r;
        }
        return PLAIN;
    }

    // -------------------------------------------------------------- notes, comments, pictures and text boxes

    /** One entry of a list of positions: characters {@code from} to {@code to}, and where what's said about them is. */
    private record At(int from, int to, int info) {
    }

    private List<At> positions(int index, int size) {
        List<At> out = new ArrayList<>();
        if (index >= cbRgFcLcb) return out;
        int fc = word.getInt(fcLcb + index * 8);
        int lcb = word.getInt(fcLcb + index * 8 + 4);
        if (lcb < 4 || fc < 0 || lcb > table.capacity() - fc) return out;
        int n = (lcb - 4) / (4 + size);
        for (int i = 0; i < n; i++) out.add(new At(inText(table.getInt(fc + i * 4)), inText(table.getInt(fc + i * 4 + 4)), fc + (n + 1) * 4 + i * size));
        return out;
    }

    private int inText(int cp) {
        return Math.max(0, Math.min(wordBytes.length, cp));
    }

    /** Words from a part of the text, without fields' instructions. */
    private String words(int from, int to) {
        StringBuilder sb = new StringBuilder();
        java.util.ArrayDeque<Boolean> fields = new java.util.ArrayDeque<>();
        for (int i = Math.max(0, from); i < Math.min(to, text.chars.length); i++) {
            char c = text.chars[i];
            if (c == 0x13) fields.push(true);
            else if (c == 0x14 && !fields.isEmpty()) {
                fields.pop();
                fields.push(false);
            } else if (c == 0x15 && !fields.isEmpty()) fields.pop();
            else if (fields.contains(true)) continue;
            else if (c == '\r' || c == 0x0B) sb.append('\n');
            else if (c == 0x1E) sb.append('-');
            else if (c == '\t' || c >= ' ') sb.append(c);
        }
        return sb.toString().strip();
    }

    private void readNotes(int refs, int texts, int base) {
        List<At> where = positions(refs, 2);
        List<At> what = positions(texts, 0);
        for (int i = 0; i < where.size() && i < what.size(); i++) inlineAt.put(where.get(i).from, new Note(words(base + what.get(i).from, base + what.get(i).to)));
    }

    private void readComments() {
        int base = lengths[3] + lengths[4] + lengths[5] + lengths[6];
        List<String> people = new ArrayList<>();
        int fc = word.getInt(fcLcb + 36 * 8);
        int end = fc + word.getInt(fcLcb + 36 * 8 + 4);
        for (int at = fc; cbRgFcLcb > 36 && at >= 0 && at + 2 <= end && end <= table.capacity(); ) {
            int n = u16(table, at);
            people.add(new String(table.array(), at + 2, n * 2, StandardCharsets.UTF_16LE));
            at += 2 + n * 2;
        }
        List<At> where = positions(4, 30);
        List<At> what = positions(5, 0);
        for (int i = 0; i < where.size() && i < what.size(); i++) {
            int who = table.getShort(where.get(i).info + 20);
            commentAt.put(where.get(i).from, new Comment(who >= 0 && who < people.size() ? people.get(who) : "", words(base + what.get(i).from, base + what.get(i).to)));
        }
    }

    /** The picture in a drawing record, or null if it's a drawing or a kind EDX Quill can't keep. */
    private static byte[] blip(ByteBuffer v, int at) {
        if (at < 0 || at + 8 > v.capacity()) return null;
        int type = u16(v, at + 2);
        if (type < 0xF01A || type > 0xF117) return null;
        long end = Math.min(v.capacity(), at + 8 + (v.getInt(at + 4) & 0xFFFFFFFFL));
        // one or two fingerprints and a byte come before the picture itself
        for (int k = at + 24; k + 4 < Math.min(end, at + 60); k++) {
            int start = v.getInt(k);
            if (start == 0x474E5089 || (start & 0xFFFFFF) == 0xFFD8FF || start == 0x38464947) return Arrays.copyOfRange(v.array(), k, (int) end);
        }
        return null;
    }

    /** The picture of an entry in the picture store: inside it, or elsewhere in the main stream. */
    private byte[] stored(ByteBuffer v, int at) {
        byte[] in = blip(v, at + 8 + 36 + (v.get(at + 8 + 33) & 0xFF));
        int far = v.getInt(at + 8 + 28);
        return in != null ? in : far > 0 ? blip(word, far) : null;
    }

    private Picture inlinePicture(int at) {
        try {
            if (at < 0 || at + 68 > dataBytes.length) return null;
            long end = Math.min(dataBytes.length, at + (long) data.getInt(at));
            float w = data.getShort(at + 28) * u16(data, at + 32) / 20_000f;
            float h = data.getShort(at + 30) * u16(data, at + 34) / 20_000f;
            long pos = at + u16(data, at + 4);
            if (u16(data, at + 6) == 0x66) pos += 1 + (dataBytes[(int) pos] & 0xFF);
            while (pos + 8 <= end) {
                int type = u16(data, (int) pos + 2);
                byte[] pic = type == 0xF007 ? stored(data, (int) pos) : blip(data, (int) pos);
                if (pic != null) return new Picture(pic, null, w, h, "");
                pos += 8 + (data.getInt((int) pos + 4) & 0xFFFFFFFFL);
            }
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            // damaged: left out
        }
        return null;
    }

    /** Finds the floating pictures and text boxes, and the characters they hang from. */
    private void readDrawings() {
        Map<Integer, Integer> pictureOf = new HashMap<>();   // shape -> place in the picture store
        List<Integer> store = new ArrayList<>();
        if (cbRgFcLcb > 50) {
            int fc = word.getInt(fcLcb + 50 * 8);
            int lcb = word.getInt(fcLcb + 50 * 8 + 4);
            if (fc >= 0 && lcb > 8 && lcb <= table.capacity() - fc) {
                long end = (long) fc + lcb;
                long at = Math.min(end, fc + 8 + (table.getInt(fc + 4) & 0xFFFFFFFFL));
                drawing(fc, at, null, pictureOf, store, 0);
                while (at + 9 <= end) {
                    long next = Math.min(end, at + 9 + (table.getInt((int) at + 5) & 0xFFFFFFFFL));
                    drawing(at + 1, next, null, pictureOf, store, 0);
                    at = next;
                }
            }
        }
        Map<Integer, int[]> boxes = new HashMap<>();
        int base = lengths[3] + lengths[4] + lengths[5] + lengths[6] + lengths[7] + lengths[8];
        for (At b : positions(56, 22)) {
            int shape = table.getInt(b.info + 14);
            if (shape != 0 && b.to > b.from) boxes.put(shape, new int[]{base + b.from, base + b.to});
        }
        for (At a : positions(40, 26)) {
            int shape = table.getInt(a.info);
            int[] box = boxes.remove(shape);
            if (box != null) {
                boxAt.put(a.from, box);
                continue;
            }
            Integer n = pictureOf.get(shape);
            byte[] pic = n == null || n < 1 || n > store.size() ? null : stored(table, store.get(n - 1));
            if (pic != null) inlineAt.put(a.from, new Picture(pic, null, (table.getInt(a.info + 12) - table.getInt(a.info + 4)) / 20f,
                    (table.getInt(a.info + 16) - table.getInt(a.info + 8)) / 20f, ""));
        }
    }

    private void drawing(long from, long end, int[] shape, Map<Integer, Integer> pictureOf, List<Integer> store, int depth) {
        long at = from;
        while (at + 8 <= end && depth < 20) {
            int pos = (int) at;
            int head = u16(table, pos);
            int type = u16(table, pos + 2);
            long next = at + 8 + (table.getInt(pos + 4) & 0xFFFFFFFFL);
            if (type == 0xF007) store.add(pos);
            else if (type == 0xF00A && shape != null) shape[0] = table.getInt(pos + 8);
            else if (type == 0xF00B && shape != null) {
                for (int k = 0; k < head >>> 4; k++) if ((u16(table, pos + 8 + k * 6) & 0x3FFF) == 0x104) shape[1] = table.getInt(pos + 10 + k * 6);
            } else if ((head & 15) == 15) {
                int[] s = type == 0xF004 ? new int[2] : shape;
                drawing(at + 8, Math.min(end, next), s, pictureOf, store, depth + 1);
                if (type == 0xF004 && s[0] != 0 && s[1] != 0) pictureOf.put(s[0], s[1]);
            }
            at = next;
        }
    }

    // -------------------------------------------------------------------------------------- building

    private Doc build(String title) {
        List<Block> body = new Story().read(0, Math.min(lengths[3], text.chars.length), true);
        // Word ends the main text with an empty paragraph mark; drop it
        while (body.size() > 1 && body.getLast() instanceof Block.Para p && p.runs().isEmpty()) body.removeLast();
        Doc.Meta meta = new Doc.Meta(title, "", Doc.PageSize.A4, 1440, new Doc.Page(false, -1, -1, -1, "", ""));
        try {
            meta = page(title);
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            // damaged: ordinary paper
        }
        return new Doc(meta, body);
    }

    /** Paper, margins, header and footer: the first section's. */
    private Doc.Meta page(String title) {
        int[] s = {11906, 16838, 1440, 1440, 1440, 1440};   // width, height, left, right, top, bottom
        List<At> sections = positions(6, 12);
        int at = sections.isEmpty() ? -1 : table.getInt(sections.getFirst().info + 2);
        if (at > 0) {
            s[0] = 12240;   // what Word means when it says nothing
            s[1] = 15840;
            s[2] = s[3] = 1800;
            sprms(word, wordBytes, at + 2, at + 2 + u16(word, at), (sprm, v) -> {
                int k = switch (sprm) {
                    case 0xB01F -> 0;
                    case 0xB020 -> 1;
                    case 0xB021 -> 2;
                    case 0xB022 -> 3;
                    case 0x9023 -> 4;
                    case 0x9024 -> 5;
                    default -> -1;
                };
                if (k >= 0) s[k] = Math.abs(word.getShort(v));
            });
        }
        List<At> edges = positions(11, 0);   // six separators, then each section's: even and odd pages' headers, then footers
        return new Doc.Meta(title, "", Doc.PageSize.nearest(s[0], s[1]), s[2],
                new Doc.Page(s[0] > s[1], s[4], s[3], s[5], edges.size() > 7 ? edge(edges.get(7)) : "", edges.size() > 9 ? edge(edges.get(9)) : ""));
    }

    private String edge(At part) {
        int base = lengths[3] + lengths[4];
        StringBuilder sb = new StringBuilder();
        StringBuilder field = null;
        boolean done = false;
        for (int i = base + part.from; i < Math.min(base + part.to, text.chars.length); i++) {
            char c = text.chars[i];
            if (c == 0x13) {
                field = new StringBuilder();
                done = false;
            } else if ((c == 0x14 || c == 0x15) && field != null) {
                String f = field.toString().toUpperCase(Locale.ROOT);
                String now = f.contains("NUMPAGES") ? "{pages}" : f.contains("PAGE") && !f.contains("PAGEREF") ? "{page}" : f.contains("DATE") ? "{date}" : null;
                if (!done && now != null) sb.append(now);
                done |= now != null;
                if (c == 0x15 || now == null) field = null;   // another field's result is words like any others
            } else if (field != null) {
                if (!done) field.append(c);
            } else if (c == '\t' || c >= ' ') sb.append(c);
            else if (c == '\r' || c == 0x0B || c == 0x07) sb.append(' ');
        }
        String s = sb.toString().stripTrailing();
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    /** Turns a stretch of the text into paragraphs and tables. */
    private final class Story {

        private final List<Block> body = new ArrayList<>();
        private final List<Row> rows = new ArrayList<>();
        private List<List<Block.Para>> row = new ArrayList<>();
        private List<Block.Para> cell = new ArrayList<>();
        private List<Run> runs = new ArrayList<>();
        private final StringBuilder buf = new StringBuilder();
        private CharLook look = PLAIN;
        private String link;
        private final List<int[]> boxes = new ArrayList<>();

        private record Row(List<List<Block.Para>> cells, ParaLook look) {
        }

        /** A field: what it's asked to do, until its result starts, and the link around it. */
        private static final class Field {
            final StringBuilder asks = new StringBuilder();
            boolean shown;
            final String outer;

            Field(String outer) {
                this.outer = outer;
            }
        }

        private void flush() {
            if (buf.isEmpty()) return;
            EnumSet<Mark> m = EnumSet.copyOf(look.marks);
            String font = look.font >= 0 && look.font < fontNames.size() ? fontNames.get(look.font) : null;
            if (font != null && DocxReader.isMonospace(font)) {
                m.add(Mark.CODE);
                font = null;
            }
            if (link != null) m.remove(Mark.UNDERLINE);   // links are underlined and coloured anyway
            runs.add(new Run(buf.toString(), m, link, font, look.halfPoints / 2f, link != null || "000000".equals(look.color) ? null : look.color, look.behind, null, null, change(look)));
            buf.setLength(0);
        }

        private Block.Para paragraph(ParaLook p, Change end) {
            flush();
            Style style = styleByIstd.getOrDefault(p.style, Style.NORMAL);
            if (p.list > 0 && p.list < 0x7FF && !style.isHeading()) style = numberedByLfo.getOrDefault(p.list, false) ? Style.NUMBERED : Style.BULLET;
            Align align = switch (p.align) {
                case 1 -> Align.CENTER;
                case 2 -> Align.RIGHT;
                case 3, 4, 5 -> Align.JUSTIFY;
                default -> Align.LEFT;
            };
            boolean plain = !style.isList() && !p.inTable;
            float base = style == Style.QUOTE ? DocxWriter.QUOTE_INDENT : 0f;
            ParaFormat f = new ParaFormat(p.line == 1f ? 0 : p.line, p.before < 0 ? -1 : p.before / 20f, p.after < 0 ? -1 : p.after / 20f,
                    plain && p.left > 0 ? p.left / 20f - base : 0, plain ? p.first / 20f : 0, false);
            if (style.isHeading()) {   // headings are bold anyway: saying so would leave it behind when the style changes
                runs.replaceAll(r -> {
                    if (!r.has(Mark.BOLD)) return r;
                    EnumSet<Mark> m = EnumSet.copyOf(r.marks());
                    m.remove(Mark.BOLD);
                    return r.withMarks(m);
                });
            }
            Block.Para para = new Block.Para(style, align, p.level, runs, f, end);
            runs = new ArrayList<>();
            return para;
        }

        /** The words of the text boxes that hang from the paragraph just ended. */
        private List<Block> boxed() {
            List<Block> out = new ArrayList<>();
            for (int[] b : boxes) out.addAll(new Story().read(b[0], Math.min(b[1], text.chars.length), false));
            boxes.clear();
            return out;
        }

        List<Block> read(int from, int to, boolean main) {
            java.util.ArrayDeque<Field> fields = new java.util.ArrayDeque<>();
            for (int i = from; i < to; i++) {
                char c = text.chars[i];
                int fc = text.fcs[i];
                if (c == 0x13) {
                    flush();
                    fields.push(new Field(link));
                    continue;
                }
                if (c == 0x14) {
                    flush();
                    if (!fields.isEmpty()) {
                        fields.peek().shown = true;
                        java.util.regex.Matcher m = LINK.matcher(fields.peek().asks);
                        if (m.find()) link = m.group(1);
                    }
                    continue;
                }
                if (c == 0x15) {
                    flush();
                    if (!fields.isEmpty()) link = fields.pop().outer;
                    continue;
                }
                boolean hidden = false;
                for (Field f : fields) hidden |= !f.shown;
                if (hidden && c != '\r' && c != 0x07) {
                    if (!fields.peek().shown && fields.peek().asks.length() < 4000) fields.peek().asks.append(c);
                    continue;
                }
                if (c == '\r' || c == 0x07 || c == 0x0C) {
                    end(c, fc);
                    continue;
                }
                CharLook now = lookAt(fc);
                if (main && commentAt.containsKey(i)) {
                    flush();
                    remark(commentAt.get(i));
                }
                if (main && boxAt.containsKey(i)) boxes.add(boxAt.get(i));
                Inline in = main ? inlineAt.get(i) : null;
                if (in == null && c == 0x01 && now.picture >= 0 && !now.fieldData) in = inlinePicture(now.picture);
                if (in == null && c == 0x0B) in = Break.LINE;
                if (in != null) {
                    flush();
                    runs.add(Run.of(in).withChange(change(now)));
                    if (in instanceof Picture || in instanceof Break || c < ' ') continue;
                }
                if (!now.like(look)) {
                    flush();
                    look = now;
                }
                if (c == 0x1E) buf.append('-');   // a hyphen that doesn't break
                else if (c == '\t' || c >= ' ') buf.append(c);
            }
            flush();
            if (!runs.isEmpty()) {
                Block.Para last = paragraph(BODY, null);
                if (cell.isEmpty() && row.isEmpty()) body.add(last);
                else cell.add(last);
            }
            if (!cell.isEmpty()) row.add(cell);
            table();
            return body;
        }

        /** A comment goes on the words just before the place it's mentioned. */
        private void remark(Comment c) {
            for (int k = runs.size() - 1; k >= 0; k--) {
                if (runs.get(k).inline() != null || runs.get(k).comment() != null) continue;
                runs.set(k, runs.get(k).withComment(c));
                return;
            }
        }

        private void end(char c, int fc) {
            ParaLook found = paraAt(fc);
            ParaLook p = found == null ? BODY : found;
            if (c == 0x07 || p.inTable) {
                boolean rowEnd = c == 0x07 && (p.rowEnd || found == null && cell.isEmpty() && runs.isEmpty() && buf.isEmpty() && !row.isEmpty());
                if (rowEnd) {
                    buf.setLength(0);
                    runs.clear();
                    if (!row.isEmpty()) rows.add(new Row(row, p));
                    row = new ArrayList<>();
                    cell = new ArrayList<>();
                    return;
                }
                cell.add(paragraph(p, c == 0x07 ? null : change(lookAt(fc))));
                for (Block b : boxed()) if (b instanceof Block.Para q) cell.add(q);
                if (c == 0x07) {
                    row.add(cell);
                    cell = new ArrayList<>();
                }
                return;
            }
            table();
            if (p.pageBreak && !body.isEmpty()) body.add(new Block.PageBreak());
            body.add(paragraph(p, change(lookAt(fc))));
            body.addAll(boxed());
            if (c == 0x0C) body.add(new Block.PageBreak());
        }

        /** Ends the table being read, if there is one. Rows say where their cells' edges are; together those make the columns. */
        private void table() {
            if (!row.isEmpty()) rows.add(new Row(row, BODY));
            row = new ArrayList<>();
            cell = new ArrayList<>();
            if (rows.isEmpty()) return;
            List<Integer> edges = new ArrayList<>();
            boolean even = true;
            for (Row r : rows) {
                even &= r.look.edges != null && r.look.edges.length == r.cells.size() + 1;
                if (r.look.edges != null) for (int x : r.look.edges) if (near(edges, x) < 0) edges.add(x);
            }
            edges.sort(null);
            List<List<List<Block.Para>>> cells = new ArrayList<>();
            List<List<String>> fills = new ArrayList<>();
            List<Block.Table.Merge> merges = new ArrayList<>();
            if (!even || edges.size() < 2 || edges.size() > 200) {   // not enough said about it: cells in the order they come
                for (Row r : rows) cells.add(r.cells);
                body.add(new Block.Table(cells));
                rows.clear();
                return;
            }
            int cols = edges.size() - 1;
            Map<Integer, Integer> open = new HashMap<>();   // column -> the merge above that goes on down
            for (Row r : rows) {
                List<List<Block.Para>> line = new ArrayList<>();
                List<String> fill = new ArrayList<>();
                for (int k = 0; k < cols; k++) {
                    line.add(List.of());
                    fill.add("");
                }
                int last = -1;   // the merge the cell before is part of
                for (int i = 0; i < r.cells.size(); i++) {
                    int a = near(edges, r.look.edges[i]);
                    int span = Math.max(1, near(edges, r.look.edges[i + 1]) - a);
                    if (a + span > cols) continue;
                    int flags = r.look.cellFlags[i];
                    int down = r.look.down.getOrDefault(i, (flags & 0x40) != 0 ? 3 : (flags & 0x20) != 0 ? 1 : 0);
                    boolean blank = r.cells.get(i).stream().allMatch(q -> q.runs().isEmpty());
                    if ((flags & 3) == 2 && last >= 0 && blank) {
                        Block.Table.Merge m = merges.get(last);
                        merges.set(last, new Block.Table.Merge(m.row(), m.col(), m.rows(), a + span - m.col()));
                        continue;
                    }
                    Integer up = open.get(a);
                    if (down == 1 && up != null && blank && merges.get(up).cols() == span) {
                        Block.Table.Merge m = merges.get(up);
                        merges.set(up, new Block.Table.Merge(m.row(), m.col(), m.rows() + 1, m.cols()));
                        last = -1;
                        continue;
                    }
                    line.set(a, r.cells.get(i));
                    String f = r.look.fills.get(i);
                    fill.set(a, f == null ? "" : f);
                    merges.add(new Block.Table.Merge(cells.size(), a, 1, span));   // ones that stay one cell are dropped below
                    last = merges.size() - 1;
                    open.remove(a);
                    if (down == 3) open.put(a, last);
                }
                cells.add(line);
                fills.add(fill);
            }
            List<Float> widths = new ArrayList<>();
            for (int k = 0; k < cols; k++) widths.add((float) (edges.get(k + 1) - edges.get(k)));
            body.add(new Block.Table(cells, rows.getFirst().look.heading, widths, fills, merges.stream().filter(m -> m.rows() * m.cols() > 1).toList()));
            rows.clear();
        }

        private static int near(List<Integer> edges, int x) {
            for (int k = 0; k < edges.size(); k++) if (Math.abs(edges.get(k) - x) < 30) return k;
            return -1;
        }
    }

    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile("(?i)HYPERLINK\\s+(?:\\\\[a-z]\\s+)*\"((?:https?:|mailto:)[^\"]+)\"");
}
