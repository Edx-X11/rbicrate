package xyz.etworks.rbicrate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reads the manifests of crates made by {@code rbi crate} before format v1.0 ({@code "format": "rbi-crate"},
 * {@code formatVersion} 2, media type {@code application/vnd.rbi.crate}). They become
 * {@link CrateKind#PROJECT_ARCHIVE} manifests (or {@link CrateKind#QUILL_DOC} when EDX Quill packed them) so they can
 * be viewed and verified; re-sealing writes a v1.0 crate.
 */
final class LegacyCrates {

    private LegacyCrates() {
    }

    static CrateManifest convert(String json) {
        Object root;
        try {
            root = CrateJson.parse(json);
        } catch (CrateJson.JsonException e) {
            throw new IllegalArgumentException("not valid JSON: " + e.getMessage());
        }
        if (!(root instanceof Map<?, ?> m) || !"rbi-crate".equals(m.get("format"))) {
            throw new IllegalArgumentException("not an rbi crate manifest (no \"format\": \"rbi-crate\")");
        }
        String by = m.get("packedBy") instanceof String s ? s : "rbi";
        boolean quill = by.startsWith("EDX Quill");
        CrateManifest.Builder b = CrateManifest.builder()
                .kind(quill ? CrateKind.QUILL_DOC : CrateKind.PROJECT_ARCHIVE)
                // legacy crates have no id: derive a stable one from the manifest so the same crate always shows the same id
                .id(UUID.nameUUIDFromBytes(json.getBytes(StandardCharsets.UTF_8)).toString())
                .name(m.get("label") instanceof String s && !s.isBlank() ? s : "Unlabelled crate");
        if (m.get("packedAt") instanceof String s && Timestamps.isValid(s)) b.created(Timestamps.format(Timestamps.parse(s)));
        b.createdBy(by, m.get("formatVersion") == null ? null : "format " + m.get("formatVersion"), null);
        b.putMeta("legacyFormat", "rbi-crate/2");
        if (m.get("files") instanceof List<?> files) {
            for (Object o : files) {
                if (!(o instanceof Map<?, ?> f)) throw new IllegalArgumentException("a files[] item is not an object");
                if (!(f.get("path") instanceof String p) || !(f.get("sha256") instanceof String sha) || !(f.get("bytes") instanceof Long size)) {
                    throw new IllegalArgumentException("a files[] item lacks path, sha256 or bytes");
                }
                String cratePath = CratePaths.toCrate(p);
                String problem = CratePaths.problem(cratePath);
                if (problem != null) throw new IllegalArgumentException("unsafe path \"" + p + "\" (" + problem + ")");
                b.addEntry(new CrateEntry(cratePath, size, sha.toLowerCase(java.util.Locale.ROOT), null, MediaTypes.guess(p)));
            }
        }
        if (quill) {
            CrateManifest built = b.build();
            for (CrateEntry e : built.entries()) {
                if (e.path().endsWith(".quill.json")) return built.toBuilder().putMeta("primaryFile", e.path()).build();
            }
            return built;
        }
        return b.build();
    }
}
