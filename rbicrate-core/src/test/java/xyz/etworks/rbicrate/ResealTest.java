package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResealTest {

    @TempDir
    Path tmp;

    @Test
    void resealInPlaceKeepsCreatedAndGivesANewIdAndModified() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        CrateManifest before = CrateReader.verify(crate).manifest();
        Path extra = Files.writeString(tmp.resolve("CHANGELOG.md"), "- re-sealed\n");

        CratePacker.reseal(crate, false)
                .remove("config.json")
                .addFile(extra, "CHANGELOG.md")
                .description("updated")
                .pack(crate);

        VerificationReport r = CrateReader.verify(crate);
        assertTrue(r.isVerified(), r.toText());
        CrateManifest after = r.manifest();
        assertEquals(before.created(), after.created());
        assertNotEquals(before.id(), after.id());
        assertNotNull(after.modified());
        assertEquals("updated", after.description());
        assertEquals("Harborlight", after.name());
        assertNull(after.entry("files/config.json"));
        assertNotNull(after.entry("files/CHANGELOG.md"));
        assertEquals(before.entry("files/README.md").sha256(), after.entry("files/README.md").sha256());
    }

    @Test
    void tamperedCrateIsNotResealedWithoutForce() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        Path bad = TestCrates.rewrite(crate, tmp.resolve("bad.rbicrate"), (name, data) -> {
            if (name.equals("files/README.md")) data[0] = '!';
            return data;
        }, Map.of("files/untracked.txt", TestCrates.utf8("sneaky")));
        assertThrows(CrateReader.TamperedCrateException.class, () -> CratePacker.reseal(bad, false));

        // forced: the changed bytes are sealed in, the untracked file is dropped
        CratePacker.reseal(bad, true).pack(bad);
        VerificationReport r = CrateReader.verify(bad);
        assertTrue(r.isVerified(), r.toText());
        assertNull(r.manifest().entry("files/untracked.txt"));
    }
}
