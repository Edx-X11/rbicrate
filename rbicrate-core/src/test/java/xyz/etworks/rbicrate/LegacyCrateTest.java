package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Crates made by rbi 2.2-2.x (application/vnd.rbi.crate, formatVersion 2) open read-only and re-seal to v1.0. */
class LegacyCrateTest {

    @TempDir
    Path tmp;

    private Path legacyCrate(String readme) throws IOException {
        Path out = tmp.resolve("old.rbicrate");
        try (OutputStream os = Files.newOutputStream(out); ZipOutputStream zip = new ZipOutputStream(os)) {
            TestCrates.stored(zip, "mimetype", CrateReader.LEGACY_MEDIA_TYPE.getBytes(StandardCharsets.US_ASCII));
            zip.putNextEntry(new ZipEntry("files/README.md"));
            zip.write(TestCrates.utf8(readme));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("rbi-crate.json"));
            zip.write(TestCrates.utf8("""
                    {"format":"rbi-crate","formatVersion":2,"label":"Old shipment","packedBy":"OW2 Import/Export, RBIndustries",
                     "packedAt":"2026-11-01T12:00:00.123Z","files":[{"path":"README.md","sha256":"%s","bytes":%d,
                     "world":null,"owner":null,"department":"misc","tags":[],"notes":null}]}"""
                    .formatted(TestCrates.sha("hello"), 5)));
            zip.closeEntry();
        }
        return out;
    }

    @Test
    void legacyCrateVerifiesWithAWarning() throws IOException {
        VerificationReport r = CrateReader.verify(legacyCrate("hello"));
        assertTrue(r.isVerified(), r.toText());
        assertTrue(r.isLegacy());
        assertTrue(r.has(VerificationReport.Code.LEGACY_FORMAT));
        assertEquals("Old shipment", r.manifest().name());
        assertEquals(CrateKind.PROJECT_ARCHIVE, r.manifest().kind());
        assertEquals("2026-11-01T12:00:00Z", r.manifest().created());
    }

    @Test
    void edxQuillCratesBecomeQuillDocs() throws IOException {
        Path out = tmp.resolve("quill.rbicrate");
        try (OutputStream os = Files.newOutputStream(out); ZipOutputStream zip = new ZipOutputStream(os)) {
            TestCrates.stored(zip, "mimetype", CrateReader.LEGACY_MEDIA_TYPE.getBytes(StandardCharsets.US_ASCII));
            zip.putNextEntry(new ZipEntry("files/Notes.quill.json"));
            zip.write(TestCrates.utf8("{}"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("rbi-crate.json"));
            zip.write(TestCrates.utf8("""
                    {"format":"rbi-crate","formatVersion":2,"label":"Notes","packedBy":"EDX Quill","packedAt":"2026-12-01T10:00:00Z",
                     "files":[{"path":"Notes.quill.json","sha256":"%s","bytes":2}]}""".formatted(TestCrates.sha("{}"))));
            zip.closeEntry();
        }
        VerificationReport r = CrateReader.verify(out);
        assertTrue(r.isVerified(), r.toText());
        assertEquals(CrateKind.QUILL_DOC, r.manifest().kind());
        assertEquals("files/Notes.quill.json", r.manifest().metaString("primaryFile"));
    }

    @Test
    void unsignedCratesFromRbi21OpenToo() throws IOException {
        // rbi 2.1 and earlier: no mimetype entry, and sizes left out of the manifest
        Path old = tmp.resolve("old.crate.zip");
        try (OutputStream os = Files.newOutputStream(old); ZipOutputStream zip = new ZipOutputStream(os)) {
            zip.putNextEntry(new ZipEntry("files/good.txt"));
            zip.write(TestCrates.utf8("hello"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("rbi-crate.json"));
            zip.write(TestCrates.utf8("{\"format\":\"rbi-crate\",\"label\":\"old\",\"files\":[{\"path\":\"good.txt\",\"sha256\":\""
                    + TestCrates.sha("hello") + "\"}]}"));
            zip.closeEntry();
        }
        VerificationReport r = CrateReader.verify(old);
        assertTrue(r.isVerified(), r.toText());
        assertTrue(r.isLegacy());
        assertEquals(5, r.manifest().entry("files/good.txt").size());
    }

    @Test
    void unsafePathsInAnOldManifestAreFlaggedNotFatal() throws IOException {
        Path bad = tmp.resolve("bad.crate.zip");
        try (OutputStream os = Files.newOutputStream(bad); ZipOutputStream zip = new ZipOutputStream(os)) {
            zip.putNextEntry(new ZipEntry("files/good.txt"));
            zip.write(TestCrates.utf8("hello"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("files/../escape.txt"));
            zip.write(TestCrates.utf8("hello"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("rbi-crate.json"));
            zip.write(TestCrates.utf8("{\"format\":\"rbi-crate\",\"label\":\"dodgy\",\"files\":["
                    + "{\"path\":\"good.txt\",\"sha256\":\"" + TestCrates.sha("hello") + "\"},"
                    + "{\"path\":\"../escape.txt\",\"sha256\":\"" + TestCrates.sha("hello") + "\"}]}"));
            zip.closeEntry();
        }
        VerificationReport r = CrateReader.verify(bad);
        assertFalse(r.isVerified());
        assertTrue(r.isLegacy());
        assertTrue(r.has(VerificationReport.Code.UNSAFE_PATH), r.toText());
        assertEquals(VerificationReport.Status.OK, r.result("files/good.txt").status());
    }

    @Test
    void aPlainZipWithoutAManifestIsNotLegacy() throws IOException {
        Path zip = TestCrates.rawCrate(tmp.resolve("plain.zip"), false, java.util.Map.of("a.txt", TestCrates.utf8("a")));
        VerificationReport r = CrateReader.verify(zip);
        assertFalse(r.isVerified());
        assertFalse(r.isLegacy());
        assertTrue(r.has(VerificationReport.Code.HEADER_NOT_FIRST), r.toText());
    }

    @Test
    void tamperedLegacyCrateFails() throws IOException {
        assertFalse(CrateReader.verify(legacyCrate("HELLO")).isVerified());
    }

    @Test
    void resealUpgradesToV1() throws IOException {
        Path old = legacyCrate("hello");
        Path upgraded = tmp.resolve("new.rbicrate");
        CratePacker.reseal(old, false).pack(upgraded);
        VerificationReport r = CrateReader.verify(upgraded);
        assertTrue(r.isVerified(), r.toText());
        assertFalse(r.isLegacy());
        assertTrue(r.warnings().isEmpty(), r.toText());
        assertEquals("Old shipment", r.manifest().name());
    }
}
