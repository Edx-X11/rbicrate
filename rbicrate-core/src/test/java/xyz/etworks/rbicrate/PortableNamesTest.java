package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Names that are fine in a crate but can't be files on Windows: extraction there skips them with a reason. */
class PortableNamesTest {

    @Test
    void windowsNames() {
        assertNull(CratePaths.windowsProblem("files/a.txt"));
        assertNull(CratePaths.windowsProblem("files/media/banner image (1).png"));
        assertNull(CratePaths.windowsProblem("files/console.log"));     // only the bare device names are reserved
        assertNull(CratePaths.windowsProblem("files/naïve café 🌙.txt"));
        assertNotNull(CratePaths.windowsProblem("files/12:00 notes.txt"));
        assertNotNull(CratePaths.windowsProblem("files/what?.txt"));
        assertNotNull(CratePaths.windowsProblem("files/a\"b.txt"));
        assertNotNull(CratePaths.windowsProblem("files/CON.txt"));
        assertNotNull(CratePaths.windowsProblem("files/sub/nul"));
        assertNotNull(CratePaths.windowsProblem("files/Com1.log"));
        assertNotNull(CratePaths.windowsProblem("files/trailing."));
        assertNotNull(CratePaths.windowsProblem("files/trailing "));
        assertNotNull(CratePaths.windowsProblem("files/dir./x.txt"));
    }
}
