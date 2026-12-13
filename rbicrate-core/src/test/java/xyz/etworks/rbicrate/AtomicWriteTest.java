package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec 6: write to <name>.rbicrate.tmp, flush, verify, then move over the target in one step. */
class AtomicWriteTest {

    @TempDir
    Path tmp;

    @Test
    void writesGoThroughTheTmpFileAndTheTargetIsUntouchedUntilVerified() throws IOException {
        Path out = tmp.resolve("notes.rbicrate");
        Files.writeString(out, "the old crate");
        Path tmpFile = tmp.resolve("notes.rbicrate.tmp");
        List<String> seen = new ArrayList<>();
        CratePacker.create().name("Notes").addBytes("a.txt", TestCrates.utf8("hello"))
                .progress((phase, done, total, path) -> {
                    if (phase.equals("Verifying") && done == 0) {
                        try {
                            seen.add("tmp exists: " + Files.exists(tmpFile));
                            seen.add("target: " + Files.readString(out));
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    }
                })
                .pack(out);
        assertEquals(List.of("tmp exists: true", "target: the old crate"), seen);
        assertFalse(Files.exists(tmpFile), "the tmp file is gone after the move");
        assertTrue(CrateReader.verify(out).isVerified());
    }

    @Test
    void aFailedPackLeavesTheOldCrateAndNoTmpFile() throws IOException {
        Path good = TestCrates.sampleCrate(tmp);
        byte[] before = Files.readAllBytes(good);
        Path vanishing = Files.writeString(tmp.resolve("gone.txt"), "soon gone");
        CratePacker p = CratePacker.create().name("Broken").addFile(vanishing, "gone.txt");
        Files.delete(vanishing);
        assertThrows(IOException.class, () -> p.pack(good));
        assertArrayEquals(before, Files.readAllBytes(good));
        assertFalse(Files.exists(tmp.resolve("sample.rbicrate.tmp")));
    }

    @Test
    void aFileChangingBetweenPassesAbortsTheWrite() throws IOException {
        Path out = tmp.resolve("race.rbicrate");
        int[] calls = {0};
        CratePacker p = CratePacker.create().name("Race");
        // a source that returns different bytes the second time it is read (as a file being edited would)
        java.lang.reflect.Field f;
        try {
            f = CratePacker.class.getDeclaredField("sources");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.Map<String, CratePacker.Source> m = (java.util.Map<String, CratePacker.Source>) f.get(p);
            m.put("files/live.log", () -> new java.io.ByteArrayInputStream(TestCrates.utf8(calls[0]++ == 0 ? "first" : "second")));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        IOException e = assertThrows(IOException.class, () -> p.pack(out));
        assertTrue(e.getMessage().contains("changed while it was being packed"), e.getMessage());
        assertFalse(Files.exists(out));
        assertFalse(Files.exists(tmp.resolve("race.rbicrate.tmp")));
    }

    @Test
    void aStaleTmpFileFromACrashIsReplaced() throws IOException {
        Path out = tmp.resolve("c.rbicrate");
        Files.writeString(tmp.resolve("c.rbicrate.tmp"), "left over from a crash");
        CratePacker.create().name("C").addBytes("x.txt", TestCrates.utf8("x")).pack(out);
        assertTrue(CrateReader.verify(out).isVerified());
        assertFalse(Files.exists(tmp.resolve("c.rbicrate.tmp")));
    }

    @Test
    void nothingToPackIsAnError() {
        assertThrows(IOException.class, () -> CratePacker.create().name("Empty").pack(tmp.resolve("e.rbicrate")));
    }
}
