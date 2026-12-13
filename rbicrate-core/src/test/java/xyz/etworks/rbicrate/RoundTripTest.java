package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundTripTest {

    @TempDir
    Path tmp;

    @Test
    void packVerifyExtractGivesTheSameBytes() throws IOException {
        Path dir = TestCrates.sampleFolder(tmp);
        Path crate = tmp.resolve("rt.rbicrate");
        CratePacker.PackResult res = CratePacker.create().kind(CrateKind.QUILL_DOC).name("Round trip")
                .putMeta("primaryFile", "files/README.md").addDirectory(dir, IgnoreRules.defaults()).pack(crate);
        assertEquals(4, res.files());
        assertTrue(res.report().isVerified(), res.report().toText());

        try (CrateReader r = CrateReader.open(crate)) {
            VerificationReport rep = r.report();
            assertTrue(rep.isVerified(), rep.toText());
            assertEquals(0, rep.warnings().size(), rep.toText());
            CrateManifest m = r.manifest();
            assertEquals(CrateKind.QUILL_DOC, m.kind());
            assertEquals("Round trip", m.name());
            assertEquals("1.0", m.specVersion());
            assertNotNull(m.created());
            assertEquals(List.of("files/README.md", "files/config.json", "files/media/banner.png", "files/src/deep/Main.java"),
                    m.entries().stream().map(CrateEntry::path).toList());
            assertEquals("image/png", m.entry("files/media/banner.png").mediaType());

            Path out = tmp.resolve("out");
            CrateReader.ExtractResult x = r.extractAll(out);
            assertTrue(x.clean());
            assertEquals(4, x.written().size());
            for (CrateEntry e : m.entries()) {
                assertArrayEquals(Files.readAllBytes(dir.resolve(e.relativePath())), Files.readAllBytes(out.resolve(e.relativePath())), e.path());
            }
        }
    }

    @Test
    void manifestJsonRoundTripsThroughTheParser() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        try (CrateReader r = CrateReader.open(crate)) {
            CrateManifest m = r.manifest();
            CrateManifest again = CrateManifest.parse(m.toJson());
            assertEquals(m.toJson(), again.toJson());
            assertEquals(List.of("test", "harborlight"), again.tags());
        }
    }

    @Test
    void metaAndCreatedBySurvive() throws IOException {
        Path f = Files.writeString(tmp.resolve("level.dat"), "nbt");
        Path crate = tmp.resolve("mc.rbicrate");
        CratePacker.create().kind(CrateKind.MC_BACKUP).name("Survival")
                .meta(Map.of("mcVersion", "1.21.4", "serverSoftware", "Paper", "backupType", "manual"))
                .createdBy("EDX Screen Terminal Plus", "3.0", "Maddie/Matta (E_DX)")
                .addFile(f, "world/level.dat").pack(crate);
        VerificationReport rep = CrateReader.verify(crate);
        assertTrue(rep.isVerified(), rep.toText());
        assertTrue(rep.warnings().isEmpty(), rep.toText());
        assertEquals("1.21.4", rep.manifest().metaString("mcVersion"));
        assertEquals("EDX Screen Terminal Plus", rep.manifest().createdByString("tool"));
    }

    @Test
    void kindNotesWarnButDoNotFail() throws IOException {
        Path f = Files.writeString(tmp.resolve("Player.prefab"), "%YAML 1.1");
        Path crate = tmp.resolve("vrc.rbicrate");
        CratePacker.create().kind(CrateKind.VRC_BUNDLE).name("Props").addFile(f, "Props/Player.prefab").pack(crate);
        VerificationReport rep = CrateReader.verify(crate);
        assertTrue(rep.isVerified());
        assertTrue(rep.has(VerificationReport.Code.KIND_NOTE));
    }

    @Test
    void emptyFilesAndUnicodeNamesWork() throws IOException {
        Path crate = tmp.resolve("u.rbicrate");
        CratePacker.create().name("Ünïcødé ☂").addBytes("empty.txt", new byte[0])
                .addBytes("noten/Glasgow regen ☔.md", TestCrates.utf8("Regen über Glasgow")).pack(crate);
        try (CrateReader r = CrateReader.open(crate)) {
            assertTrue(r.report().isVerified(), r.report().toText());
            assertEquals(0, r.manifest().entry("files/empty.txt").size());
            assertEquals("Regen über Glasgow", new String(r.read("files/noten/Glasgow regen ☔.md", 100), java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    @Test
    void eachPackGetsAFreshId() throws IOException {
        Path a = TestCrates.sampleCrate(tmp.resolve("a"));
        Path b = TestCrates.sampleCrate(tmp.resolve("b"));
        assertNotEquals(CrateReader.verify(a).manifest().id(), CrateReader.verify(b).manifest().id());
    }
}
