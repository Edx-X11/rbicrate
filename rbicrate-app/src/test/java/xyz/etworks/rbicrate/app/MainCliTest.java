package xyz.etworks.rbicrate.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.etworks.rbicrate.CrateKind;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.VerificationReport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The command line: flags, output and exit codes. */
class MainCliTest {

    @TempDir
    Path tmp;

    private final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();

    private int run(String... args) {
        outBytes.reset();
        errBytes.reset();
        return Main.run(args, new PrintStream(outBytes, true, StandardCharsets.UTF_8), new PrintStream(errBytes, true, StandardCharsets.UTF_8));
    }

    private String out() {
        return outBytes.toString(StandardCharsets.UTF_8);
    }

    private Path project() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("world"));
        Files.writeString(dir.resolve("server.properties"), "motd=Harborlight\n");
        Files.createDirectories(dir.resolve("world/region"));
        Files.write(dir.resolve("world/region/r.0.0.mca"), new byte[]{1, 2, 3, 4});
        Files.createDirectories(dir.resolve("logs"));
        Files.writeString(dir.resolve(".gitignore"), "logs/\n");
        Files.writeString(dir.resolve("logs/latest.log"), "noise");
        return dir;
    }

    @Test
    void packThenVerify() throws IOException {
        Path dir = project();
        Path crate = tmp.resolve("backup.rbicrate");
        assertEquals(0, run("--pack", dir.toString(), "-o", crate.toString(), "--kind", "mc-backup", "--name", "Survival",
                "--meta", "mcVersion=1.21.4", "--meta", "serverSoftware=Paper", "--meta", "backupType=manual", "--tag", "survival"));
        assertTrue(out().contains("VERIFIED"), out());
        VerificationReport r = CrateReader.verify(crate);
        assertTrue(r.isVerified(), r.toText());
        assertEquals(CrateKind.MC_BACKUP, r.manifest().kind());
        assertEquals("Survival", r.manifest().name());
        assertEquals("1.21.4", r.manifest().metaString("mcVersion"));
        assertEquals(null, r.manifest().entry("files/logs/latest.log"), "gitignored logs are left out");
        assertEquals(0, run("--verify", crate.toString()));
        assertTrue(out().startsWith("VERIFIED"));
        assertEquals(0, run("--verify", crate.toString(), "--json"));
        assertTrue(out().contains("\"verified\": true"));
    }

    @Test
    void packRefusesToOverwriteWithoutForce() throws IOException {
        Path dir = project();
        Path crate = tmp.resolve("world.rbicrate");
        assertEquals(0, run("--pack", dir.toString(), "--quiet"));
        assertTrue(Files.exists(crate), "defaults to <folder>.rbicrate next to the folder");
        assertEquals(2, run("--pack", dir.toString()));
        assertEquals(0, run("--pack", dir.toString(), "--force", "--quiet"));
    }

    @Test
    void verifyFailsWithExitCode1OnTampering() throws IOException {
        Path dir = project();
        Path crate = tmp.resolve("a.rbicrate");
        run("--pack", dir.toString(), "-o", crate.toString(), "--quiet");
        Path bad = tmp.resolve("bad.rbicrate");
        try (ZipFile in = new ZipFile(crate.toFile()); ZipOutputStream zo = new ZipOutputStream(Files.newOutputStream(bad))) {
            Enumeration<? extends ZipEntry> en = in.entries();
            while (en.hasMoreElements()) {
                ZipEntry z = en.nextElement();
                byte[] d;
                try (InputStream s = in.getInputStream(z)) {
                    d = s.readAllBytes();
                }
                if (z.getName().equals("files/server.properties")) d = "motd=pwned\n".getBytes(StandardCharsets.UTF_8);
                ZipEntry copy = new ZipEntry(z.getName());
                if (z.getMethod() == ZipEntry.STORED) {
                    copy.setMethod(ZipEntry.STORED);
                    copy.setSize(d.length);
                    copy.setCompressedSize(d.length);
                    java.util.zip.CRC32 c = new java.util.zip.CRC32();
                    c.update(d);
                    copy.setCrc(c.getValue());
                }
                zo.putNextEntry(copy);
                zo.write(d);
                zo.closeEntry();
            }
        }
        assertEquals(1, run("--verify", bad.toString()));
        assertTrue(out().startsWith("TAMPERED"), out());
        assertTrue(out().contains("files/server.properties"));
        assertEquals(1, run("--extract", bad.toString(), "-o", tmp.resolve("x").toString()));
        assertTrue(out().contains("Not extracted"));
    }

    @Test
    void diffExitCodes() throws IOException {
        Path dir = project();
        Path crate = tmp.resolve("d.rbicrate");
        run("--pack", dir.toString(), "-o", crate.toString(), "--quiet");
        assertEquals(0, run("--diff", crate.toString(), dir.toString()));
        Files.writeString(dir.resolve("ops.json"), "[]");
        assertEquals(1, run("--diff", crate.toString(), dir.toString()));
        assertTrue(out().contains("+ files/ops.json"), out());
    }

    @Test
    void extractWritesFiles() throws IOException {
        Path dir = project();
        Path crate = tmp.resolve("e.rbicrate");
        run("--pack", dir.toString(), "-o", crate.toString(), "--quiet");
        Path target = tmp.resolve("restored");
        assertEquals(0, run("--extract", crate.toString(), "-o", target.toString()));
        assertEquals("motd=Harborlight\n", Files.readString(target.resolve("server.properties")));
        assertEquals(0, run("--extract", crate.toString(), "-o", tmp.resolve("only").toString(), "--only", "world/region/r.0.0.mca"));
        assertTrue(Files.exists(tmp.resolve("only/world/region/r.0.0.mca")));
        assertTrue(!Files.exists(tmp.resolve("only/server.properties")));
    }

    @Test
    void usageErrorsExitWith2() {
        assertEquals(2, run("--frobnicate"));
        assertEquals(2, run("--verify"));
        assertEquals(2, run("--pack"));
        assertEquals(2, run("--verify", tmp.resolve("missing.rbicrate").toString()));
        assertEquals(2, run("--pack", tmp.toString(), "--kind", "spaceship"));
        assertEquals(0, run("--help"));
        assertTrue(out().contains("--verify"));
        assertEquals(0, run("--version"));
        assertTrue(out().startsWith("RBI Crate "));
    }

    @Test
    void notAZipIsAFailedVerification() throws IOException {
        Path f = Files.writeString(tmp.resolve("x.rbicrate"), "nope");
        assertEquals(1, run("--verify", f.toString()));
    }

    @Test
    void explorerRegFileEscapesQuotesAndBackslashes() {
        String reg = WindowsShell.regFile(Path.of("C:\\Apps\\RBI Crate\\RBI Crate.exe"));
        assertTrue(reg.startsWith("Windows Registry Editor Version 5.00\r\n"), reg);
        assertTrue(reg.contains("[HKEY_CURRENT_USER\\Software\\Classes\\Directory\\shell\\RBICrate.Pack]"), reg);
        assertTrue(reg.contains("@=\"Pack into .rbicrate\""), reg);
        assertTrue(reg.contains("\"Icon\"=\"\\\"C:\\\\Apps\\\\RBI Crate\\\\RBI Crate.exe\\\",0\""), reg);
        assertTrue(reg.contains("@=\"\\\"C:\\\\Apps\\\\RBI Crate\\\\RBI Crate.exe\\\" --pack-gui \\\"%1\\\"\""), reg);
    }

    @Test
    void explorerCommandQuotesPaths() {
        assertEquals("\"C:\\Users\\Maddie\\AppData\\Local\\RBI Crate\\RBI Crate.exe\" --pack-gui \"%1\"",
                WindowsShell.commandFor(Path.of("C:\\Users\\Maddie\\AppData\\Local\\RBI Crate\\RBI Crate.exe")));
    }
}
