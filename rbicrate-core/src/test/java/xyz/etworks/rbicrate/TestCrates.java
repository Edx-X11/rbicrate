package xyz.etworks.rbicrate;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Fixtures for the tests: sample folders, crates, and ways to tamper with them. */
final class TestCrates {

    private TestCrates() {
    }

    /** A small project folder with text, JSON, an "image" and a nested file. */
    static Path sampleFolder(Path root) throws IOException {
        Path dir = Files.createDirectories(root.resolve("project"));
        Files.writeString(dir.resolve("README.md"), "# Harborlight\n\nBuild notes for the RBI team.\n");
        Files.writeString(dir.resolve("config.json"), "{\"weather\": \"rain\", \"city\": \"Glasgow\"}\n");
        Files.createDirectories(dir.resolve("media"));
        byte[] png = new byte[2048];
        for (int i = 0; i < png.length; i++) png[i] = (byte) (i * 31);
        Files.write(dir.resolve("media/banner.png"), png);
        Files.createDirectories(dir.resolve("src/deep"));
        Files.writeString(dir.resolve("src/deep/Main.java"), "class Main { public static void main(String[] a) {} }\n");
        return dir;
    }

    static Path sampleCrate(Path root) throws IOException {
        Path dir = sampleFolder(root);
        Path out = root.resolve("sample.rbicrate");
        CratePacker.create().kind(CrateKind.PROJECT_ARCHIVE).name("Harborlight").description("test crate")
                .tags(java.util.List.of("test", "harborlight")).addDirectory(dir, IgnoreRules.defaults()).pack(out);
        return out;
    }

    /**
     * Copies a crate entry by entry, letting {@code change} replace an entry's bytes (return null to drop it),
     * then adds {@code extra} entries at the end. The mimetype entry is copied the spec way.
     */
    static Path rewrite(Path crate, Path out, BiFunction<String, byte[], byte[]> change, Map<String, byte[]> extra) throws IOException {
        try (ZipFile in = new ZipFile(crate.toFile()); ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
            Enumeration<? extends ZipEntry> en = in.entries();
            while (en.hasMoreElements()) {
                ZipEntry z = en.nextElement();
                byte[] data;
                try (InputStream s = in.getInputStream(z)) {
                    data = s.readAllBytes();
                }
                if (z.getName().equals("mimetype")) {
                    CratePacker.writeMimetype(zip);
                    continue;
                }
                byte[] changed = change.apply(z.getName(), data);
                if (changed == null) continue;
                zip.putNextEntry(new ZipEntry(z.getName()));
                zip.write(changed);
                zip.closeEntry();
            }
            for (Map.Entry<String, byte[]> e : extra.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        return out;
    }

    /** Writes a zip from scratch: a spec mimetype (if {@code withMimetype}), then the given entries in order. */
    static Path rawCrate(Path out, boolean withMimetype, Map<String, byte[]> entries) throws IOException {
        try (OutputStream os = Files.newOutputStream(out); ZipOutputStream zip = new ZipOutputStream(os)) {
            if (withMimetype) CratePacker.writeMimetype(zip);
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        return out;
    }

    /** A STORED entry with the given name and content (for mimetype variations). */
    static void stored(ZipOutputStream zip, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setMethod(ZipEntry.STORED);
        e.setSize(data.length);
        e.setCompressedSize(data.length);
        CRC32 c = new CRC32();
        c.update(data);
        e.setCrc(c.getValue());
        zip.putNextEntry(e);
        zip.write(data);
        zip.closeEntry();
    }

    static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    static String sha(String s) {
        return Bytes.sha256Hex(utf8(s));
    }
}
