package xyz.etworks.rbicrate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec 2.1: mimetype first, STORED, no extra field, 22 bytes, so the magic sits at byte 30. */
class MimetypeHeaderTest {

    @TempDir
    Path tmp;

    @Test
    void magicBytesSitAtOffset30() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        byte[] head = Arrays.copyOf(Files.readAllBytes(crate), 64);
        ByteBuffer b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);

        assertEquals(0x04034b50, b.getInt(0), "local file header signature PK\\3\\4");
        assertEquals(0, b.getShort(8), "compression method must be 0 (STORED)");
        assertEquals(22, b.getInt(18), "compressed size");
        assertEquals(22, b.getInt(22), "uncompressed size");
        assertEquals(8, b.getShort(26), "file name length of \"mimetype\"");
        assertEquals(0, b.getShort(28), "extra field length must be 0");
        assertEquals(0, b.getShort(6) & 0x08, "no data descriptor: sizes are in the header");

        String magic = new String(head, 30, 30, StandardCharsets.US_ASCII);
        assertEquals("mimetypeapplication/x-rbicrate", magic, "the magic string starts at byte 30");
        assertEquals("application/x-rbicrate", new String(head, CrateReader.MEDIA_TYPE_OFFSET, 22, StandardCharsets.US_ASCII));
        assertEquals(38, CrateReader.MEDIA_TYPE_OFFSET);
    }

    @Test
    void manifestIsTheSecondEntryAndUtf8WithoutBom() throws IOException {
        Path crate = TestCrates.sampleCrate(tmp);
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(crate.toFile())) {
            var names = z.stream().map(ZipEntry::getName).toList();
            assertEquals("mimetype", names.get(0));
            assertEquals("rbi-crate.json", names.get(1));
            assertTrue(names.subList(2, names.size()).stream().allMatch(n -> n.startsWith("files/")));
            byte[] m = z.getInputStream(z.getEntry("rbi-crate.json")).readAllBytes();
            assertFalse(m.length >= 3 && (m[0] & 0xff) == 0xEF, "no byte order mark");
        }
    }

    @Test
    void deflatedMimetypeIsRejected() throws IOException {
        Path bad = tmp.resolve("deflated.rbicrate");
        try (OutputStream os = Files.newOutputStream(bad); ZipOutputStream zip = new ZipOutputStream(os)) {
            zip.putNextEntry(new ZipEntry("mimetype")); // DEFLATED by default
            zip.write(CrateReader.MEDIA_TYPE.getBytes(StandardCharsets.US_ASCII));
            zip.closeEntry();
        }
        VerificationReport r = CrateReader.verify(bad);
        assertFalse(r.isVerified());
        assertTrue(r.has(VerificationReport.Code.HEADER_COMPRESSED), r.toText());
    }

    @Test
    void extraFieldIsRejected() throws IOException {
        Path bad = tmp.resolve("extra.rbicrate");
        try (OutputStream os = Files.newOutputStream(bad); ZipOutputStream zip = new ZipOutputStream(os)) {
            byte[] type = CrateReader.MEDIA_TYPE.getBytes(StandardCharsets.US_ASCII);
            ZipEntry e = new ZipEntry("mimetype");
            e.setMethod(ZipEntry.STORED);
            e.setSize(type.length);
            e.setCompressedSize(type.length);
            java.util.zip.CRC32 c = new java.util.zip.CRC32();
            c.update(type);
            e.setCrc(c.getValue());
            e.setExtra(new byte[]{(byte) 0xCA, (byte) 0xFE, 0, 0}); // the empty extra block jar files use
            zip.putNextEntry(e);
            zip.write(type);
            zip.closeEntry();
        }
        VerificationReport r = CrateReader.verify(bad);
        assertTrue(r.has(VerificationReport.Code.HEADER_EXTRA_FIELD), r.toText());
    }

    @Test
    void mimetypeMustBeFirst() throws IOException {
        Path bad = tmp.resolve("late.rbicrate");
        try (OutputStream os = Files.newOutputStream(bad); ZipOutputStream zip = new ZipOutputStream(os)) {
            zip.putNextEntry(new ZipEntry("files/a.txt"));
            zip.write(1);
            zip.closeEntry();
            CratePacker.writeMimetype(zip);
        }
        VerificationReport r = CrateReader.verify(bad);
        assertTrue(r.has(VerificationReport.Code.HEADER_NOT_FIRST), r.toText());
    }

    @Test
    void wrongMediaTypeIsRejected() throws IOException {
        Path bad = tmp.resolve("epub.rbicrate");
        try (OutputStream os = Files.newOutputStream(bad); ZipOutputStream zip = new ZipOutputStream(os)) {
            TestCrates.stored(zip, "mimetype", "application/epub+zip".getBytes(StandardCharsets.US_ASCII));
        }
        assertTrue(CrateReader.verify(bad).has(VerificationReport.Code.HEADER_WRONG_CONTENT));
    }

    @Test
    void notAZipGivesAFailedReport() throws IOException {
        Path bad = Files.writeString(tmp.resolve("text.rbicrate"), "hello, not a zip");
        VerificationReport r = CrateReader.verify(bad);
        assertFalse(r.isVerified());
        assertTrue(r.has(VerificationReport.Code.NOT_A_ZIP), r.toText());
    }

    @Test
    void trailingNewlineInMimetypeIsRejected() throws IOException {
        Path bad = TestCrates.rawCrate(tmp.resolve("nl.rbicrate"), false, Map.of());
        try (OutputStream os = Files.newOutputStream(bad); ZipOutputStream zip = new ZipOutputStream(os)) {
            TestCrates.stored(zip, "mimetype", "application/x-rbicrate\n".getBytes(StandardCharsets.US_ASCII));
        }
        assertTrue(CrateReader.verify(bad).has(VerificationReport.Code.HEADER_WRONG_CONTENT));
    }
}
