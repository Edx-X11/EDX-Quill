package io.github.edxx11.quill.ui;

import java.awt.image.BufferedImage;
import java.io.IOException;

/** Puts a picture in a PDF without losing anything, packed the way PNG files are. */
final class PdfImage {

    private PdfImage() {
    }

    static int write(PdfFile pdf, BufferedImage img) throws IOException {
        int w = img.getWidth();
        int h = img.getHeight();
        boolean grey = true;
        boolean clear = false;
        int[] row = new int[w];
        for (int y = 0; y < h && (grey || !clear); y++) {
            img.getRGB(0, y, w, 1, row, 0, w);
            for (int p : row) {
                clear |= p >>> 24 != 255;
                grey &= (p >> 16 & 255) == (p & 255) && (p >> 8 & 255) == (p & 255);
            }
        }
        int mask = clear ? part(pdf, img, 1, 24, "/ColorSpace /DeviceGray", "") : 0;
        return part(pdf, img, grey ? 1 : 3, grey ? 0 : 16, grey ? "/ColorSpace /DeviceGray" : "/ColorSpace /DeviceRGB", clear ? " /SMask " + mask + " 0 R" : "");
    }

    /** One or three colours of a picture, the first {@code shift} bits up in each pixel. */
    private static int part(PdfFile pdf, BufferedImage img, int colours, int shift, String space, String more) throws IOException {
        int w = img.getWidth();
        int h = img.getHeight();
        int len = w * colours;
        byte[] out = new byte[Math.multiplyExact(len + 1, h)];
        byte[] above = new byte[len];
        byte[] now = new byte[len];
        byte[][] tries = new byte[4][len];
        int[] row = new int[w];
        int at = 0;
        for (int y = 0; y < h; y++) {
            img.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0, j = 0; x < w; x++) for (int c = 0; c < colours; c++) now[j++] = (byte) (row[x] >> shift - 8 * c);
            // each row says how it differs from the pixel to the left, the one above, or neither: whichever is least
            long best = Long.MAX_VALUE;
            int pick = 0;
            for (int kind = 0; kind < 5; kind++) {
                if (kind == 3) continue;
                byte[] t = tries[kind == 4 ? 3 : kind];
                long sum = 0;
                for (int j = 0; j < len; j++) {
                    int a = j >= colours ? now[j - colours] & 255 : 0;
                    int b = above[j] & 255;
                    int d = now[j] & 255;
                    if (kind == 1) d -= a;
                    else if (kind == 2) d -= b;
                    else if (kind == 4) d -= paeth(a, b, j >= colours ? above[j - colours] & 255 : 0);
                    t[j] = (byte) d;
                    sum += Math.abs(t[j]);
                }
                if (sum < best) {
                    best = sum;
                    pick = kind;
                }
            }
            out[at++] = (byte) pick;
            System.arraycopy(tries[pick == 4 ? 3 : pick], 0, out, at, len);
            at += len;
            byte[] s = above;
            above = now;
            now = s;
        }
        return pdf.stream("/Type /XObject /Subtype /Image /Width " + w + " /Height " + h + " " + space + " /BitsPerComponent 8" + more
                + " /DecodeParms << /Predictor 15 /Colors " + colours + " /BitsPerComponent 8 /Columns " + w + " >>", out);
    }

    private static int paeth(int a, int b, int c) {
        int p = a + b - c;
        int pa = Math.abs(p - a);
        int pb = Math.abs(p - b);
        int pc = Math.abs(p - c);
        return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
    }
}
