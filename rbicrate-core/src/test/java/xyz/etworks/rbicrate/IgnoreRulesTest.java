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

class IgnoreRulesTest {

    @TempDir
    Path tmp;

    private Path touch(String rel) throws IOException {
        Path p = tmp.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, rel);
        return p;
    }

    @Test
    void defaultsSkipJunkCachesAndGitignoredFiles() throws IOException {
        touch("src/Main.java");
        touch("README.md");
        touch(".DS_Store");
        touch("sub/Thumbs.db");
        touch("build/classes/Main.class");
        touch("node_modules/x/index.js");
        touch(".git/HEAD");
        touch("debug.log");
        touch("keep.log");
        touch("secret/key.txt");
        touch("Assets/Prefab.prefab");
        touch("Library/cache.bin");
        touch("notes.rbicrate.tmp");
        Files.writeString(tmp.resolve(".gitignore"), "# comment\n*.log\n!keep.log\n/secret/\n");
        List<String> files = IgnoreRules.defaults().collect(tmp);
        assertEquals(List.of(".gitignore", "Assets/Prefab.prefab", "README.md", "keep.log", "src/Main.java"), files);
    }

    @Test
    void togglesTurnGroupsOff() throws IOException {
        touch(".DS_Store");
        touch("build/out.txt");
        touch("a.log");
        Files.writeString(tmp.resolve(".gitignore"), "*.log\n");
        List<String> files = IgnoreRules.none().collect(tmp);
        assertEquals(List.of(".DS_Store", ".gitignore", "a.log", "build/out.txt"), files);
        assertEquals(List.of(".gitignore", "a.log", "build/out.txt"), IgnoreRules.defaults().withGitignore(false).withBuildCaches(false).collect(tmp));
    }

    @Test
    void nestedGitignoreAppliesToItsOwnFolder() throws IOException {
        touch("a/x.tmp");
        touch("b/x.tmp");
        Files.writeString(tmp.resolve("a/.gitignore"), "*.tmp\n");
        List<String> files = IgnoreRules.defaults().collect(tmp);
        assertEquals(List.of("a/.gitignore", "b/x.tmp"), files);
    }

    @Test
    void globs() {
        IgnoreRules r = IgnoreRules.none().withPatterns(List.of("docs/**/draft-?.md", "**/cache", "*.[oa]", "/top.txt"));
        assertTrue(r.isIgnored("docs/a/b/draft-1.md", false));
        assertTrue(r.isIgnored("docs/draft-2.md", false));
        assertFalse(r.isIgnored("docs/draft-10.md", false));
        assertTrue(r.isIgnored("x/y/cache", true));
        assertTrue(r.isIgnored("lib/m.o", false));
        assertTrue(r.isIgnored("top.txt", false));
        assertFalse(r.isIgnored("sub/top.txt", false));
    }

    @Test
    void symlinksAreNotPacked() throws IOException {
        touch("real.txt");
        try {
            Files.createSymbolicLink(tmp.resolve("link.txt"), tmp.resolve("real.txt"));
        } catch (UnsupportedOperationException | IOException e) {
            return;
        }
        assertEquals(List.of("real.txt"), IgnoreRules.defaults().collect(tmp));
    }
}
