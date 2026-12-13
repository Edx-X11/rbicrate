package xyz.etworks.rbicrate.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.etworks.rbicrate.CrateKind;
import xyz.etworks.rbicrate.CratePacker;
import xyz.etworks.rbicrate.CrateReader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class QuillSummaryTest {

    @TempDir
    Path tmp;

    private static final String QUILL = """
            {"format":"edx-quill","version":1,"meta":{"title":"Harborlight build notes"},"body":[
             {"type":"paragraph","style":"Title","runs":[{"text":"Harborlight build notes"}]},
             {"type":"paragraph","runs":[{"text":"Draft notes "},{"text":"for the team","marks":["bold"]}]},
             {"type":"paragraph","style":"Heading1","runs":[{"text":"Lighting"}]},
             {"type":"table","rows":[[[{"type":"paragraph","runs":[{"text":"two words"}]}]]]}]}""";

    @Test
    void readsQuillJson() throws IOException {
        Path crate = tmp.resolve("q.rbicrate");
        CratePacker.create().kind(CrateKind.QUILL_DOC).name("Notes").putMeta("primaryFile", "files/notes.quill.json")
                .addBytes("notes.quill.json", QUILL.getBytes(StandardCharsets.UTF_8))
                .addBytes("notes.txt", "other copy".getBytes(StandardCharsets.UTF_8)).pack(crate);
        try (CrateReader r = CrateReader.open(crate)) {
            QuillSummary s = QuillSummary.of(r);
            assertNotNull(s);
            assertEquals("Harborlight build notes", s.title());
            assertEquals(3 + 5 + 1 + 2, s.words());
            assertEquals(List.of("Harborlight build notes", "Lighting"), s.headings());
        }
    }

    @Test
    void readsDocx() throws IOException {
        ByteArrayOutputStream docx = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(docx)) {
            z.putNextEntry(new ZipEntry("word/document.xml"));
            z.write("""
                    <w:document><w:body>
                    <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Weather board</w:t></w:r></w:p>
                    <w:p><w:r><w:t xml:space="preserve">Rain at night &amp; fog </w:t></w:r><w:r><w:t>in the morning</w:t></w:r></w:p>
                    </w:body></w:document>""".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        QuillSummary s = QuillSummary.fromDocx("files/a.docx", docx.toByteArray());
        assertEquals(List.of("Weather board"), s.headings());
        assertEquals(2 + 7, s.words());
    }

    @Test
    void primaryFileFallsBackToTheBestCopy() throws IOException {
        Path crate = tmp.resolve("p.rbicrate");
        CratePacker.create().kind(CrateKind.QUILL_DOC).name("x")
                .addBytes("a.txt", new byte[]{'a'}).addBytes("b.docx", new byte[]{'b'}).pack(crate);
        try (CrateReader r = CrateReader.open(crate)) {
            assertEquals("files/b.docx", QuillSummary.primaryFile(r.manifest()));
        }
    }
}
