package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec 2.3 and 5.5: zip-slip, absolute paths, drive letters and size limits. */
class PathSafetyTest {

    @TempDir
    Path tmp;

    @Test
    void pathRules() {
        assertNull(CratePaths.problem("files/a.txt"));
        assertNull(CratePaths.problem("files/media/banner.png"));
        assertNull(CratePaths.problem("files/..hidden/x")); // a name that starts with dots is fine
        assertNotNull(CratePaths.problem("files/../evil.txt"));
        assertNotNull(CratePaths.problem("files/a/../../evil.txt"));
        assertNotNull(CratePaths.problem("../files/a.txt"));
        assertNotNull(CratePaths.problem("/files/a.txt"));
        assertNotNull(CratePaths.problem("C:/files/a.txt"));
        assertNotNull(CratePaths.problem("files/C:/x"));
        assertNotNull(CratePaths.problem("files\\a.txt"));
        assertNotNull(CratePaths.problem("files/a\\..\\..\\b"));
        assertNotNull(CratePaths.problem("files//a"));
        assertNotNull(CratePaths.problem("files/./a"));
        assertNotNull(CratePaths.problem("files/"));
        assertNotNull(CratePaths.problem("other/a.txt"));
        assertNotNull(CratePaths.problem("files/a\u0000b"));
    }

    @Test
    void manifestListingATraversalPathIsInvalid() throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        String evil = "pwned";
        entries.put("rbi-crate.json", TestCrates.utf8("""
                {"specVersion":"1.0","kind":"generic","id":"550e8400-e29b-41d4-a716-446655440000","name":"evil",
                 "created":"2026-12-13T09:30:00Z","entries":[{"path":"files/../../evil.txt","size":5,"sha256":"%s"}]}
                """.formatted(TestCrates.sha(evil))));
        entries.put("files/../../evil.txt", TestCrates.utf8(evil));
        Path crate = TestCrates.rawCrate(tmp.resolve("slip.rbicrate"), true, entries);

        VerificationReport r = CrateReader.verify(crate);
        assertFalse(r.isVerified());
        assertTrue(r.has(VerificationReport.Code.MANIFEST_INVALID), r.toText());
        assertTrue(r.has(VerificationReport.Code.UNSAFE_PATH), r.toText());
        try (CrateReader reader = CrateReader.open(crate)) {
            assertThrows(CrateReader.TamperedCrateException.class,
                    () -> reader.extract(tmp.resolve("out"), null, new CrateReader.ExtractOptions(true, true)));
        }
        assertFalse(Files.exists(tmp.resolve("evil.txt")));
        assertFalse(Files.exists(tmp.getParent().resolve("evil.txt")));
    }

    @Test
    void unlistedTraversalEntryIsFlaggedAndNeverExtracted() throws IOException {
        Path good = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(good, tmp.resolve("slip2.rbicrate"), (n, d) -> d,
                Map.of("files/../../../tmp/evil.sh", TestCrates.utf8("rm -rf /")));
        try (CrateReader r = CrateReader.open(bad)) {
            assertTrue(r.report().has(VerificationReport.Code.UNSAFE_PATH));
            Path out = tmp.resolve("x/out");
            CrateReader.ExtractResult res = r.extract(out, null, new CrateReader.ExtractOptions(true, true));
            assertEquals(4, res.written().size());
            for (Path p : res.written()) assertTrue(p.startsWith(out.toRealPath()), p.toString());
        }
        assertFalse(Files.exists(tmp.resolve("evil.sh")));
    }

    @Test
    void packerRefusesUnsafeNames() {
        assertThrows(IllegalArgumentException.class, () -> CratePacker.create().addBytes("../escape.txt", new byte[1]));
        assertThrows(IllegalArgumentException.class, () -> CratePacker.create().addBytes("/abs.txt", new byte[1]));
    }

    @Test
    void declaredSizeOverTheLimitIsNotRead() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        VerificationReport r = CrateReader.verify(crate, CrateLimits.DEFAULT.withMaxTotalBytes(100));
        assertFalse(r.isVerified());
        assertTrue(r.has(VerificationReport.Code.LIMIT_EXCEEDED));
        assertEquals(VerificationReport.Status.NOT_CHECKED, r.result("files/README.md").status());
    }

    @Test
    void entryCountLimit() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        assertTrue(CrateReader.verify(crate, CrateLimits.DEFAULT.withMaxEntries(3)).has(VerificationReport.Code.LIMIT_EXCEEDED));
    }

    @Test
    void bombIsStoppedAtTheDeclaredSize() throws IOException {
        // 50 MB of zeros deflates to ~50 KB; the manifest claims 10 bytes. Reading stops just past 10.
        byte[] zeros = new byte[50 * 1024 * 1024];
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("rbi-crate.json", TestCrates.utf8("""
                {"specVersion":"1.0","kind":"generic","id":"550e8400-e29b-41d4-a716-446655440000","name":"bomb",
                 "created":"2026-12-13T09:30:00Z","entries":[{"path":"files/zeros.bin","size":10,"sha256":"%s"}]}
                """.formatted("0".repeat(64))));
        entries.put("files/zeros.bin", zeros);
        Path crate = TestCrates.rawCrate(tmp.resolve("bomb.rbicrate"), true, entries);
        VerificationReport r = CrateReader.verify(crate);
        VerificationReport.EntryResult e = r.result("files/zeros.bin");
        assertEquals(VerificationReport.Status.SIZE_MISMATCH, e.status());
        assertTrue(e.actualSize() <= 128 * 1024, "stopped early, read " + e.actualSize());
    }

    @Test
    void extractionNeverFollowsALinkOutOfTheTarget() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path out = Files.createDirectories(tmp.resolve("t"));
        Path outside = Files.createDirectories(tmp.resolve("outside"));
        try {
            Files.createSymbolicLink(out.resolve("media"), outside);
        } catch (UnsupportedOperationException | IOException e) {
            return; // no symlinks here (Windows without the privilege): nothing to test
        }
        try (CrateReader r = CrateReader.open(crate)) {
            CrateReader.ExtractResult res = r.extract(out, null, new CrateReader.ExtractOptions(false, true));
            assertTrue(res.refused().containsKey("files/media/banner.png"), res.toString());
        }
        assertFalse(Files.exists(outside.resolve("banner.png")));
    }
}
