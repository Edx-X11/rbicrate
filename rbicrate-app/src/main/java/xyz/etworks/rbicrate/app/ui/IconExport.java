package xyz.etworks.rbicrate.app.ui;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the RBI Crate icon as PNGs, a Windows .ico and a macOS .icns for the installers. The release build runs
 * {@code java -Djava.awt.headless=true -cp rbicrate-app.jar xyz.etworks.rbicrate.app.ui.IconExport DIR}.
 */
public final class IconExport {

    private IconExport() {
    }

    public static void main(String[] args) throws IOException {
        Path dir = Path.of(args.length > 0 ? args[0] : "icons");
        Files.createDirectories(dir);
        int[] sizes = {16, 24, 32, 48, 64, 128, 256, 512};
        List<byte[]> ico = new ArrayList<>();
        for (int s : sizes) {
            byte[] png = png(RoseIcons.appIcon(s));
            Files.write(dir.resolve("rbicrate-" + s + ".png"), png);
            if (s <= 256) ico.add(png);
        }
        Files.write(dir.resolve("rbicrate.png"), png(RoseIcons.appIcon(256)));
        Files.write(dir.resolve("rbicrate.ico"), ico(ico, new int[]{16, 24, 32, 48, 64, 128, 256}));
        Files.write(dir.resolve("rbicrate.icns"), icns());
        System.out.println("Icons written to " + dir.toAbsolutePath());
    }

    static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    /** A macOS .icns holding PNG images: 16 to 512 points, each also at double size for Retina screens. */
    static byte[] icns() throws IOException {
        String[] types = {"icp4", "icp5", "ic11", "ic12", "ic07", "ic13", "ic08", "ic14", "ic09", "ic10"};
        int[] pixels = {16, 32, 32, 64, 128, 256, 256, 512, 512, 1024};
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        Map<Integer, byte[]> made = new HashMap<>();
        for (int i = 0; i < types.length; i++) {
            byte[] p = made.get(pixels[i]);
            if (p == null) {
                p = png(RoseIcons.appIcon(pixels[i]));
                made.put(pixels[i], p);
            }
            body.write(types[i].getBytes(StandardCharsets.US_ASCII));
            body.write(ByteBuffer.allocate(4).putInt(8 + p.length).array());
            body.write(p);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("icns".getBytes(StandardCharsets.US_ASCII));
        out.write(ByteBuffer.allocate(4).putInt(8 + body.size()).array());
        body.writeTo(out);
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
