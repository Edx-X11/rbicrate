package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec 5: hash, size, missing and untracked checks. */
class TamperDetectionTest {

    @TempDir
    Path tmp;

    @Test
    void oneChangedByteIsCaught() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("flip.rbicrate"), (name, data) -> {
            if (name.equals("files/README.md")) data[3] ^= 0x01; // "# Harborlight" -> one bit off
            return data;
        }, Map.of());
        VerificationReport r = CrateReader.verify(bad);
        assertFalse(r.isVerified());
        assertEquals(VerificationReport.Status.HASH_MISMATCH, r.result("files/README.md").status());
        assertEquals(VerificationReport.Status.OK, r.result("files/config.json").status());
        assertTrue(r.toText().startsWith("TAMPERED"));
    }

    @Test
    void aFlippedByteInTheRawFileIsCaught() throws IOException {
        // banner.png is STORED, so its bytes appear as-is in the file: flip one in place
        Path crate = TestCrates.sampleCrate(tmp);
        byte[] all = Files.readAllBytes(crate);
        byte[] png = Files.readAllBytes(tmp.resolve("project/media/banner.png"));
        int at = indexOf(all, java.util.Arrays.copyOfRange(png, 100, 140));
        assertTrue(at > 0, "STORED payload should be findable in the raw crate");
        all[at + 5] ^= 0x40;
        Path bad = Files.write(tmp.resolve("raw.rbicrate"), all);
        VerificationReport r = CrateReader.verify(bad);
        assertFalse(r.isVerified());
        assertEquals(VerificationReport.Status.HASH_MISMATCH, r.result("files/media/banner.png").status(), r.toText());
    }

    @Test
    void appendedBytesAreASizeMismatch() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("long.rbicrate"), (name, data) ->
                name.equals("files/config.json") ? (new String(data) + "extra").getBytes() : data, Map.of());
        assertEquals(VerificationReport.Status.SIZE_MISMATCH, CrateReader.verify(bad).result("files/config.json").status());
    }

    @Test
    void untrackedFileIsFlagged() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("orphan.rbicrate"), (n, d) -> d,
                Map.of("files/payload.exe", TestCrates.utf8("MZ")));
        VerificationReport r = CrateReader.verify(bad);
        assertFalse(r.isVerified());
        assertTrue(r.has(VerificationReport.Code.UNTRACKED_ENTRY));
        assertEquals(VerificationReport.Status.UNTRACKED_ENTRY, r.result("files/payload.exe").status());
    }

    @Test
    void entryOutsideFilesIsFlagged() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("root.rbicrate"), (n, d) -> d, Map.of("autorun.inf", TestCrates.utf8("x")));
        assertTrue(CrateReader.verify(bad).has(VerificationReport.Code.UNEXPECTED_ENTRY));
    }

    @Test
    void missingFileIsFlagged() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("missing.rbicrate"),
                (name, data) -> name.equals("files/src/deep/Main.java") ? null : data, Map.of());
        VerificationReport r = CrateReader.verify(bad);
        assertFalse(r.isVerified());
        assertEquals(VerificationReport.Status.MISSING_ENTRY, r.result("files/src/deep/Main.java").status());
    }

    @Test
    void missingManifestIsFlagged() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("nomanifest.rbicrate"),
                (name, data) -> name.equals("rbi-crate.json") ? null : data, Map.of());
        assertTrue(CrateReader.verify(bad).has(VerificationReport.Code.MANIFEST_MISSING));
    }

    @Test
    void editedManifestHashIsCaught() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        String readmeSha = CrateReader.verify(crate).manifest().entry("files/README.md").sha256();
        Path bad = TestCrates.rewrite(crate, tmp.resolve("m.rbicrate"), (name, data) -> name.equals("rbi-crate.json")
                ? new String(data).replace(readmeSha, "0".repeat(64)).getBytes() : data, Map.of());
        assertEquals(VerificationReport.Status.HASH_MISMATCH, CrateReader.verify(bad).result("files/README.md").status());
    }

    @Test
    void manifestWithBomIsRejected() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("bom.rbicrate"), (name, data) -> {
            if (!name.equals("rbi-crate.json")) return data;
            byte[] withBom = new byte[data.length + 3];
            withBom[0] = (byte) 0xEF;
            withBom[1] = (byte) 0xBB;
            withBom[2] = (byte) 0xBF;
            System.arraycopy(data, 0, withBom, 3, data.length);
            return withBom;
        }, Map.of());
        assertTrue(CrateReader.verify(bad).has(VerificationReport.Code.MANIFEST_BOM));
    }

    @Test
    void tamperedCrateRefusesExtractionUnlessOverridden() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("x.rbicrate"), (name, data) -> {
            if (name.equals("files/README.md")) data[0] = 'X';
            return data;
        }, Map.of());
        try (CrateReader r = CrateReader.open(bad)) {
            assertThrows(CrateReader.TamperedCrateException.class, () -> r.extractAll(tmp.resolve("out")));
            CrateReader.ExtractResult x = r.extract(tmp.resolve("out2"), null, new CrateReader.ExtractOptions(true, false));
            assertEquals(4, x.written().size());
            assertTrue(Files.readString(tmp.resolve("out2/README.md")).startsWith("X"));
        }
    }

    @Test
    void verifiedOnlyExtractsJustTheFilesThatPass() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("v.rbicrate"), (name, data) -> {
            if (name.equals("files/README.md")) data[0] = 'X';
            return data;
        }, Map.of());
        try (CrateReader r = CrateReader.open(bad)) {
            CrateReader.ExtractResult x = r.extract(tmp.resolve("vo"), null, new CrateReader.ExtractOptions(false, false, true));
            assertEquals(3, x.written().size());
            assertEquals(Map.of("files/README.md", "HASH_MISMATCH"), x.refused());
            assertFalse(Files.exists(tmp.resolve("vo/README.md")));
        }
    }

    @Test
    void anUntouchedRewriteStillVerifies() throws IOException {
        // guards the other tests: the rewrite helper on its own must not break a crate
        Path crate = TestCrates.sampleCrate(tmp);
        Path same = TestCrates.rewrite(crate, tmp.resolve("same.rbicrate"), (n, d) -> d, Map.of());
        assertTrue(CrateReader.verify(same).isVerified(), CrateReader.verify(same).toText());
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }
}
