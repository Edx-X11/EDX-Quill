package io.github.edxx11.quill.ui;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** Writes numbered objects straight to the output, remembering where each starts for the cross-reference table. */
final class PdfFile {

    private final OutputStream out;
    /** Where each object starts, by its number; -1 until it's written. */
    private final List<Long> offsets = new ArrayList<>(List.of(0L));
    private long pos;

    PdfFile(OutputStream out) throws IOException {
        this.out = out;
        raw("%PDF-1.4\n");
        raw(new byte[]{'%', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'});
    }

    /** A number for an object that's written later. */
    int reserve() {
        offsets.add(-1L);
        return offsets.size() - 1;
    }

    private void raw(byte[] b) throws IOException {
        out.write(b);
        pos += b.length;
    }

    private void raw(String s) throws IOException {
        raw(s.getBytes(StandardCharsets.ISO_8859_1));
    }

    void object(int n, String body) throws IOException {
        offsets.set(n, pos);
        raw(n + " 0 obj\n" + body + "\nendobj\n");
    }

    int object(String body) throws IOException {
        int n = reserve();
        object(n, body);
        return n;
    }

    /** A stream, squeezed unless {@code dict} already says how it's packed. */
    void stream(int n, String dict, byte[] data) throws IOException {
        byte[] body = data;
        String filter = "";
        if (!dict.contains("/Filter")) {
            ByteArrayOutputStream z = new ByteArrayOutputStream(Math.max(1024, data.length / 4));
            Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
            try (DeflaterOutputStream dz = new DeflaterOutputStream(z, d, 1 << 16)) {
                dz.write(data);
            } finally {
                d.end();
            }
            body = z.toByteArray();
            filter = " /Filter /FlateDecode";
        }
        offsets.set(n, pos);
        raw(n + " 0 obj\n<< " + dict + filter + " /Length " + body.length + " >>\nstream\n");
        raw(body);
        raw("\nendstream\nendobj\n");
    }

    int stream(String dict, byte[] data) throws IOException {
        int n = reserve();
        stream(n, dict, data);
        return n;
    }

    void finish(int catalog, int info) throws IOException {
        long xref = pos;
        StringBuilder x = new StringBuilder("xref\n0 " + offsets.size() + "\n0000000000 65535 f \n");
        for (int i = 1; i < offsets.size(); i++) {
            if (offsets.get(i) < 0) throw new IllegalStateException("object " + i + " was never written");
            x.append(String.format(Locale.ROOT, "%010d 00000 n \n", offsets.get(i)));
        }
        raw(x.toString());
        raw("trailer\n<< /Size " + offsets.size() + " /Root " + catalog + " 0 R /Info " + info + " 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        out.flush();
    }

    // ------------------------------------------------------------------------------------------ values

    static String num(double d) {
        long hundredths = Math.round(d * 100);
        if (hundredths % 100 == 0) return String.valueOf(hundredths / 100);
        String s = (hundredths < 0 ? "-" : "") + Math.abs(hundredths) / 100 + "." + (Math.abs(hundredths) % 100 < 10 ? "0" : "") + Math.abs(hundredths) % 100;
        return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
    }

    /** A text string for titles and bookmarks: UTF-16 with a byte-order mark, in hex. */
    static String text(String s) {
        StringBuilder b = new StringBuilder("<FEFF");
        hex(b, s);
        return b.append('>').toString();
    }

    static void hex(StringBuilder b, String s) {
        for (char c : s.toCharArray()) hex(b, c);
    }

    static void hex(StringBuilder b, int v) {
        for (int shift = 12; shift >= 0; shift -= 4) b.append("0123456789ABCDEF".charAt(v >> shift & 15));
    }

    /** An ASCII string (link addresses), escaped. */
    static String ascii(String s) {
        StringBuilder b = new StringBuilder("(");
        for (int c : s.codePoints().toArray()) {
            if (c == '(' || c == ')' || c == '\\') b.append('\\').append((char) c);
            else if (c <= 32 || c > 126) {
                // URIs stay ASCII: spaces and other characters as %XX of their UTF-8 bytes
                for (byte x : Character.toString(c).getBytes(StandardCharsets.UTF_8)) b.append(String.format("%%%02X", x & 0xFF));
            } else b.append((char) c);
        }
        return b.append(')').toString();
    }
}
