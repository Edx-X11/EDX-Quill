package io.github.edxx11.quill.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads streams out of a Compound File Binary file, the container Word 97–2003 (.doc), Excel .xls and other
 * old Office formats use ([MS-CFB]). Only reading, and only what's needed: the named streams in the file.
 * Every chain is checked for loops and out-of-range sectors, so a damaged file gives an error, not a hang.
 */
final class Cfb {

    static final long SIGNATURE = 0xE11AB1A1E011CFD0L;
    private static final int END_OF_CHAIN = 0xFFFFFFFE;
    private static final int FREE = 0xFFFFFFFF;

    private final ByteBuffer file;
    private final int sectorSize;
    private final int miniSectorSize;
    private final int miniCutoff;
    private final int[] fat;
    private final int[] miniFat;
    private final Map<String, int[]> entries = new HashMap<>();   // name -> {start, size}
    private byte[] miniStream = new byte[0];

    private Cfb(byte[] data) throws IOException {
        if (data.length < 512) throw new IOException("This file is too short to be an Office document.");
        file = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (file.getLong(0) != SIGNATURE) throw new IOException("This isn't an Office 97–2003 document.");
        int shift = file.getShort(30) & 0xFFFF;
        if (shift != 9 && shift != 12) throw new IOException("Unsupported sector size in this document.");
        sectorSize = 1 << shift;
        miniSectorSize = 1 << (file.getShort(32) & 0xFFFF);
        int fatSectors = file.getInt(44);
        int dirStart = file.getInt(48);
        miniCutoff = file.getInt(56);
        int miniFatStart = file.getInt(60);
        int miniFatSectors = file.getInt(64);
        int difatStart = file.getInt(68);
        int difatSectors = file.getInt(72);

        // the sectors that make up the FAT: 109 listed in the header, the rest in a DIFAT chain
        List<Integer> fatList = new ArrayList<>();
        for (int i = 0; i < 109 && fatList.size() < fatSectors; i++) {
            int s = file.getInt(76 + i * 4);
            if (s >= 0) fatList.add(s);
        }
        int d = difatStart;
        Set<Integer> seen = new HashSet<>();
        for (int n = 0; n < difatSectors && d >= 0 && fatList.size() < fatSectors; n++) {
            if (!seen.add(d)) throw new IOException("This document is damaged (DIFAT loop).");
            int off = offset(d);
            int per = sectorSize / 4 - 1;
            for (int i = 0; i < per && fatList.size() < fatSectors; i++) {
                int s = file.getInt(off + i * 4);
                if (s >= 0) fatList.add(s);
            }
            d = file.getInt(off + per * 4);
        }
        fat = new int[fatList.size() * (sectorSize / 4)];
        for (int i = 0; i < fatList.size(); i++) {
            int off = offset(fatList.get(i));
            for (int j = 0; j < sectorSize / 4; j++) fat[i * (sectorSize / 4) + j] = file.getInt(off + j * 4);
        }

        byte[] mf = miniFatSectors > 0 ? chain(miniFatStart, -1) : new byte[0];
        ByteBuffer mfb = ByteBuffer.wrap(mf).order(ByteOrder.LITTLE_ENDIAN);
        miniFat = new int[mf.length / 4];
        for (int i = 0; i < miniFat.length; i++) miniFat[i] = mfb.getInt(i * 4);

        byte[] dir = chain(dirStart, -1);
        ByteBuffer db = ByteBuffer.wrap(dir).order(ByteOrder.LITTLE_ENDIAN);
        for (int off = 0; off + 128 <= dir.length; off += 128) {
            int nameLen = db.getShort(off + 64) & 0xFFFF;
            int type = dir[off + 66];
            if (type == 0 || nameLen < 2 || nameLen > 64) continue;
            String name = new String(dir, off, nameLen - 2, StandardCharsets.UTF_16LE);
            int start = db.getInt(off + 116);
            long size = db.getInt(off + 120) & 0xFFFFFFFFL;
            if (sectorSize == 512) size &= 0xFFFFFFFFL;   // version 3 files: high half may hold junk
            if (size > Integer.MAX_VALUE - 8) throw new IOException("A part of this document is too big.");
            if (type == 5) {   // the root entry owns the mini stream
                miniStream = chain(start, (int) size);
            } else if (type == 2) {
                entries.putIfAbsent(name, new int[]{start, (int) size});
            }
        }
    }

    static Cfb open(byte[] data) throws IOException {
        try {
            return new Cfb(data);
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("This document is damaged (it points past its own end).", e);
        }
    }

    static boolean looksLike(byte[] head) {
        return head.length >= 8 && ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getLong(0) == SIGNATURE;
    }

    boolean has(String name) {
        return entries.containsKey(name);
    }

    /** A stream's bytes, or null if the file doesn't have it. */
    byte[] stream(String name) throws IOException {
        int[] e = entries.get(name);
        if (e == null) return null;
        try {
            return e[1] < miniCutoff ? miniChain(e[0], e[1]) : chain(e[0], e[1]);
        } catch (IndexOutOfBoundsException ex) {
            throw new IOException("This document is damaged (a part points past its end).", ex);
        }
    }

    private int offset(int sector) throws IOException {
        long off = (long) (sector + 1) * sectorSize;
        if (sector < 0 || off + sectorSize > file.capacity()) throw new IOException("This document is damaged (bad sector " + sector + ").");
        return (int) off;
    }

    /** Follows a FAT chain. With size -1, reads the whole chain. */
    private byte[] chain(int start, int size) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(Math.max(0, size));
        int s = start;
        Set<Integer> seen = new HashSet<>();
        while (s != END_OF_CHAIN && s != FREE && (size < 0 || out.size() < size)) {
            if (s < 0 || s >= fat.length || !seen.add(s)) throw new IOException("This document is damaged (broken sector chain).");
            out.write(file.array(), offset(s), sectorSize);
            s = fat[s];
        }
        byte[] b = out.toByteArray();
        if (size >= 0) {
            if (b.length < size) throw new IOException("This document is damaged (a part is cut short).");
            return java.util.Arrays.copyOf(b, size);
        }
        return b;
    }

    private byte[] miniChain(int start, int size) throws IOException {
        byte[] out = new byte[size];
        int pos = 0;
        int s = start;
        Set<Integer> seen = new HashSet<>();
        while (pos < size) {
            if (s < 0 || s >= miniFat.length || !seen.add(s)) throw new IOException("This document is damaged (broken mini chain).");
            int off = s * miniSectorSize;
            int n = Math.min(miniSectorSize, size - pos);
            if (off + n > miniStream.length) throw new IOException("This document is damaged (mini stream).");
            System.arraycopy(miniStream, off, out, pos, n);
            pos += n;
            s = miniFat[s];
        }
        return out;
    }
}
