package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrateDiffTest {

    @TempDir
    Path tmp;

    @Test
    void crateAgainstItsOwnFolderIsIdentical() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        CrateDiff d = CrateDiff.compare(crate, tmp.resolve("project"), IgnoreRules.defaults());
        assertTrue(d.isIdentical(), d.toText());
        assertEquals(4, d.unchanged().size());
    }

    @Test
    void crateAgainstAChangedFolder() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path dir = tmp.resolve("project");
        Files.writeString(dir.resolve("README.md"), "# Harborlight v2\n");
        Files.delete(dir.resolve("config.json"));
        Files.writeString(dir.resolve("NEW.txt"), "new");
        CrateDiff d = CrateDiff.compare(crate, dir, IgnoreRules.defaults());
        assertFalse(d.isIdentical());
        assertEquals(List.of("files/NEW.txt"), d.added().stream().map(CrateDiff.Change::path).toList());
        assertEquals(List.of("files/config.json"), d.removed().stream().map(CrateDiff.Change::path).toList());
        assertEquals(List.of("files/README.md"), d.modified().stream().map(CrateDiff.Change::path).toList());
        assertTrue(d.toText().contains("1 added, 1 removed, 1 modified, 2 unchanged"));
    }

    @Test
    void crateAgainstCrate() throws IOException {
        Path a = TestCrates.sampleCrate(tmp);
        Path b = tmp.resolve("b.rbicrate");
        Files.copy(a, b);
        CratePacker.reseal(b, false).addBytes("media/extra.png", new byte[]{1, 2, 3}).pack(b);
        CrateDiff d = CrateDiff.compare(a, b, IgnoreRules.defaults());
        assertEquals(1, d.added().size());
        assertEquals(0, d.removed().size());
        assertEquals(0, d.modified().size());
    }
}
