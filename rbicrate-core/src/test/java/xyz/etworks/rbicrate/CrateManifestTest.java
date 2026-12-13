package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The schema rules of spec/rbi-crate.schema.json. */
class CrateManifestTest {

    private static final String SHA = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private static String manifest(String extra, String entries) {
        return """
                {"specVersion":"1.0","kind":"quill-doc","id":"550e8400-e29b-41d4-a716-446655440000",
                 "name":"Harborlight build notes","created":"2026-12-13T09:30:00Z"%s,
                 "entries":[%s]}""".formatted(extra, entries);
    }

    @Test
    void parsesTheSpecExample() {
        CrateManifest m = CrateManifest.parse(manifest("""
                ,"description":"Draft notes","modified":"2026-12-13T09:36:00Z",
                 "createdBy":{"tool":"EDX Quill","version":"1.1.0","author":"Maddie/Matta (E_DX)"},
                 "tags":["harborlight","vrchat"],"meta":{"primaryFile":"files/notes.docx"}""",
                "{\"path\":\"files/notes.docx\",\"size\":0,\"sha256\":\"" + SHA + "\",\"mtime\":\"2026-12-13T09:35:50Z\","
                        + "\"mediaType\":\"application/vnd.openxmlformats-officedocument.wordprocessingml.document\"}"));
        assertEquals(CrateKind.QUILL_DOC, m.kind());
        assertEquals("EDX Quill", m.createdByString("tool"));
        assertEquals(List.of("harborlight", "vrchat"), m.tags());
        assertEquals("files/notes.docx", m.metaString("primaryFile"));
        assertEquals(1, m.entries().size());
    }

    @Test
    void reportsEveryProblemAtOnce() {
        CrateManifest.InvalidManifestException e = assertThrows(CrateManifest.InvalidManifestException.class, () -> CrateManifest.parse("""
                {"specVersion":"2.0","kind":"spaceship","id":"nope","name":"","created":"yesterday","extra":1,
                 "tags":["a","a"],"entries":[{"path":"files/a","size":-1,"sha256":"ABC","colour":"red"}]}"""));
        String all = String.join("\n", e.problems());
        for (String expect : List.of("specVersion", "unknown kind", "id must be a UUID", "name must not be empty",
                "created must be", "unknown field \"extra\"", "listed twice", "size must be 0 or more", "sha256 must be",
                "unknown field \"colour\"")) {
            assertTrue(all.contains(expect), "expected a problem mentioning " + expect + " in:\n" + all);
        }
    }

    @Test
    void missingRequiredFields() {
        CrateManifest.InvalidManifestException e = assertThrows(CrateManifest.InvalidManifestException.class,
                () -> CrateManifest.parse("{}"));
        assertEquals(6, e.problems().size(), String.join("\n", e.problems()));
    }

    @Test
    void uppercaseHashAndDuplicatePathsAreInvalid() {
        assertThrows(CrateManifest.InvalidManifestException.class, () -> CrateManifest.parse(manifest("",
                "{\"path\":\"files/a\",\"size\":0,\"sha256\":\"" + SHA.toUpperCase() + "\"}")));
        assertThrows(CrateManifest.InvalidManifestException.class, () -> CrateManifest.parse(manifest("",
                "{\"path\":\"files/a\",\"size\":0,\"sha256\":\"" + SHA + "\"},{\"path\":\"files/a\",\"size\":0,\"sha256\":\"" + SHA + "\"}")));
    }

    @Test
    void sizeMustBeAWholeNumber() {
        assertThrows(CrateManifest.InvalidManifestException.class, () -> CrateManifest.parse(manifest("",
                "{\"path\":\"files/a\",\"size\":1.5,\"sha256\":\"" + SHA + "\"}")));
    }

    @Test
    void kindsRoundTrip() {
        for (CrateKind k : CrateKind.values()) {
            assertEquals(k, CrateKind.parse(k.id()));
        }
        assertThrows(IllegalArgumentException.class, () -> CrateKind.parse("zip"));
    }
}
