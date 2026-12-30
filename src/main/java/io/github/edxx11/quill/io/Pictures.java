package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Picture;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/** Reading image files: their size, their pixels, and turning a file or a pasted image into a {@link Picture}. */
public final class Pictures {

    /** Biggest image file taken into a document. */
    public static final int MAX_BYTES = 64 * 1024 * 1024;
    /** Biggest image decoded, in pixels: guards against tiny files that unpack to gigabytes. */
    private static final long MAX_PIXELS = 400_000_000L;

    static {
        ImageIO.setUseCache(false);   // no temporary files for reading from memory
    }

    private Pictures() {
    }

    /** What an image file holds: its pixel size and its resolution (96 when it doesn't say). */
    private record Info(int width, int height) {
    }

    private static Info info(byte[] data) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            ImageReader r = reader(in);
            try {
                r.setInput(in, true, true);
                return new Info(r.getWidth(0), r.getHeight(0));
            } finally {
                r.dispose();
            }
        } catch (RuntimeException e) {
            throw new IOException("This picture is damaged.", e);
        }
    }

    private static ImageReader reader(ImageInputStream in) throws IOException {
        Iterator<ImageReader> it = in == null ? null : ImageIO.getImageReaders(in);
        if (it == null || !it.hasNext()) throw new IOException("EDX Quill can't show this kind of picture. PNG, JPEG, GIF, BMP and TIFF work.");
        return it.next();
    }

    /** The pixels, at most about {@code maxSide} across: big photos are read smaller to save memory. */
    public static BufferedImage decode(byte[] data, int maxSide) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            ImageReader r = reader(in);
            try {
                r.setInput(in, true, true);
                int w = r.getWidth(0);
                int h = r.getHeight(0);
                if ((long) w * h > MAX_PIXELS) throw new IOException("This picture is too large to open safely.");
                ImageReadParam p = r.getDefaultReadParam();
                int step = Math.max(1, Math.max(w, h) / Math.max(1, maxSide));
                if (step > 1) p.setSourceSubsampling(step, step, 0, 0);
                return r.read(0, p);
            } finally {
                r.dispose();
            }
        } catch (RuntimeException e) {
            throw new IOException("This picture is damaged.", e);
        }
    }

    /**
     * A picture from an image file, at its natural size but no bigger than {@code maxW} by {@code maxH} points.
     * Photos a phone stored sideways are turned the right way up.
     */
    public static Picture of(byte[] data, String alt, float maxW, float maxH) throws IOException {
        if (data.length > MAX_BYTES) throw new IOException("This picture is over 64 MB. Make it smaller first.");
        String type = Picture.sniff(data);
        if (type.isEmpty() && looksLikeSvg(data)) throw new IOException("EDX Quill can't show SVG drawings yet. Save it as a PNG first.");
        if (type.equals("image/webp")) throw new IOException("EDX Quill can't show WebP pictures yet. Save it as a PNG or JPEG first.");
        int turn = type.equals("image/jpeg") ? orientation(data) : 1;
        if (turn > 1) {
            data = jpeg(upright(decode(data, 6000), turn));
            type = "image/jpeg";
        }
        Info i = info(data);
        float w = i.width() * 0.75f;
        float h = i.height() * 0.75f;
        float fit = Math.min(1f, Math.min(maxW / w, maxH / h));
        return new Picture(data, type, w * fit, h * fit, alt);
    }

    /** A pasted or generated image, kept as a PNG. */
    public static Picture of(BufferedImage img, String alt, float maxW, float maxH) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(img, "png", out)) throw new IOException("Couldn't read the picture.");
        return of(out.toByteArray(), alt, maxW, maxH);
    }

    private static boolean looksLikeSvg(byte[] d) {
        String head = new String(d, 0, Math.min(d.length, 400), java.nio.charset.StandardCharsets.UTF_8);
        return head.contains("<svg");
    }

    private static byte[] jpeg(BufferedImage img) throws IOException {
        BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.drawImage(img, 0, 0, null);
        g.dispose();
        ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var ios = ImageIO.createImageOutputStream(out)) {
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.92f);
            w.setOutput(ios);
            w.write(null, new IIOImage(rgb, null, null), p);
        } finally {
            w.dispose();
        }
        return out.toByteArray();
    }

    /** The EXIF orientation of a JPEG: 1 (upright) to 8. */
    static int orientation(byte[] d) {
        int i = 2;
        while (i + 4 < d.length && (d[i] & 0xFF) == 0xFF) {
            int marker = d[i + 1] & 0xFF;
            int len = (d[i + 2] & 0xFF) << 8 | d[i + 3] & 0xFF;
            if (marker == 0xDA || len < 2) break;
            if (marker == 0xE1 && i + 10 + 8 < d.length && d[i + 4] == 'E' && d[i + 5] == 'x' && d[i + 6] == 'i' && d[i + 7] == 'f') {
                int t = i + 10;
                int end = Math.min(d.length, i + 2 + len);
                boolean little = d[t] == 'I';
                long ifd = t + num(d, t + 4, 4, little);
                if (ifd < t || ifd + 2 > end) return 1;
                int n = (int) num(d, (int) ifd, 2, little);
                for (int k = 0; k < n; k++) {
                    int e = (int) ifd + 2 + k * 12;
                    if (e + 12 > end) return 1;
                    if (num(d, e, 2, little) == 0x0112) {
                        int v = (int) num(d, e + 8, 2, little);
                        return v >= 1 && v <= 8 ? v : 1;
                    }
                }
                return 1;
            }
            i += 2 + len;
        }
        return 1;
    }

    private static long num(byte[] d, int at, int size, boolean little) {
        long v = 0;
        for (int i = 0; i < size; i++) v |= (long) (d[at + i] & 0xFF) << 8 * (little ? i : size - 1 - i);
        return v;
    }

    private static BufferedImage upright(BufferedImage in, int o) {
        int w = in.getWidth();
        int h = in.getHeight();
        AffineTransform t = switch (o) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> new AffineTransform();
        };
        boolean side = o >= 5;
        BufferedImage out = new BufferedImage(side ? h : w, side ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(in, t, null);
        g.dispose();
        return out;
    }

    /** {@code img} drawn at exactly {@code w} by {@code h} pixels, halving on the way down so nothing sparkles. */
    public static BufferedImage scale(BufferedImage img, int w, int h) {
        BufferedImage from = img;
        int cw = img.getWidth();
        int ch = img.getHeight();
        while (cw / 2 >= w && ch / 2 >= h) {
            cw /= 2;
            ch /= 2;
            from = draw(from, cw, ch, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        return draw(from, w, h, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }

    private static BufferedImage draw(BufferedImage in, int w, int h, Object how) {
        BufferedImage out = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, how);
        g.drawImage(in, 0, 0, out.getWidth(), out.getHeight(), null);
        g.dispose();
        return out;
    }
}
