package io.github.edxx11.quill.ui;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes the EDX Quill icon as PNGs and a Windows .ico, for the installers. Run by the release build:
 * {@code java -cp edx-quill.jar io.github.edxx11.quill.ui.IconExport DIR}.
 */
public final class IconExport {

    private IconExport() {
    }

    public static void main(String[] args) throws IOException {
        Path dir = Path.of(args.length > 0 ? args[0] : "icons");
        Files.createDirectories(dir);
        int[] sizes = {16, 24, 32, 48, 64, 128, 256, 512};
        List<byte[]> icoImages = new ArrayList<>();
        for (int s : sizes) {
            byte[] png = png(Icons.appIcon(s));
            Files.write(dir.resolve("edx-quill-" + s + ".png"), png);
            if (s <= 256) icoImages.add(png);
        }
        Files.write(dir.resolve("edx-quill.png"), png(Icons.appIcon(256)));
        Files.write(dir.resolve("edx-quill.ico"), ico(icoImages, new int[]{16, 24, 32, 48, 64, 128, 256}));
        System.out.println("Icons written to " + dir.toAbsolutePath());
    }

    private static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    /** An .ico holding PNG images (Windows Vista and later read these). */
    static byte[] ico(List<byte[]> pngs, int[] sizes) {
        int header = 6 + 16 * pngs.size();
        int total = header;
        for (byte[] p : pngs) total += p.length;
        ByteBuffer b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) 0).putShort((short) 1).putShort((short) pngs.size());
        int offset = header;
        for (int i = 0; i < pngs.size(); i++) {
            int s = sizes[i];
            b.put((byte) (s >= 256 ? 0 : s)).put((byte) (s >= 256 ? 0 : s)).put((byte) 0).put((byte) 0);
            b.putShort((short) 1).putShort((short) 32).putInt(pngs.get(i).length).putInt(offset);
            offset += pngs.get(i).length;
        }
        for (byte[] p : pngs) b.put(p);
        return b.array();
    }
}
