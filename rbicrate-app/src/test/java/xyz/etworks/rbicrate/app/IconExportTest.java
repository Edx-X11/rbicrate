package xyz.etworks.rbicrate.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.etworks.rbicrate.app.ui.IconExport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The installers need these icons; they are drawn without a screen. */
class IconExportTest {

    @TempDir
    Path tmp;

    @Test
    void writesPngIcoAndIcns() throws IOException {
        IconExport.main(new String[]{tmp.toString()});
        byte[] png = Files.readAllBytes(tmp.resolve("rbicrate-256.png"));
        assertEquals((byte) 0x89, png[0]);
        assertEquals("PNG", new String(png, 1, 3, StandardCharsets.US_ASCII));
        byte[] ico = Files.readAllBytes(tmp.resolve("rbicrate.ico"));
        assertEquals(0, ico[0]);
        assertEquals(1, ico[2]);
        assertEquals(7, ico[4]);
        byte[] icns = Files.readAllBytes(tmp.resolve("rbicrate.icns"));
        assertEquals("icns", new String(icns, 0, 4, StandardCharsets.US_ASCII));
        assertTrue(Files.size(tmp.resolve("rbicrate-512.png")) > 1000);
    }
}
