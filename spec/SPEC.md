# `.rbicrate` Archive Format Specification (v1.0)

* **Status:** Draft / v1.0
* **Author:** Maddie/Matta (`E_DX` / RB Industries)
* **File Extension:** `.rbicrate`
* **MIME Type:** `application/x-rbicrate`
* **License:** MIT

---

## 1. Overview
A `.rbicrate` file is a self-verifying, tamper-evident archive container built on the standard ZIP format (PKWARE APPNOTE 6.3.3+). Every payload file inside a crate is indexed in a UTF-8 JSON manifest (`rbi-crate.json`) alongside its uncompressed byte size and SHA-256 digest.

## 2. Container Structure
A valid `.rbicrate` archive **MUST** follow this exact layout:

```text
example.rbicrate (ZIP archive)
├── mimetype                  # Mandatory 1st entry, STORED (uncompressed), 22 bytes
├── rbi-crate.json            # Mandatory UTF-8 JSON manifest
└── files/                    # Payload root directory
    ├── document.docx
    └── media/
        └── banner.png
```

### 2.1 The `mimetype` Entry (Magic-Byte Header)
To allow operating systems and tools (`file`, `shared-mime-info`, Dolphin, Finder) to identify `.rbicrate` archives via magic bytes without parsing the ZIP central directory:
1. `mimetype` **MUST** be the very first entry in the ZIP file.
2. It **MUST** use compression method `0` (`STORED` / uncompressed).
3. Its Local File Header **MUST NOT** contain any extra field bytes (`extra field length = 0`), and its sizes and CRC-32 **MUST** be in the header itself (no data descriptor).
4. Its content **MUST** be the exact 22-byte ASCII string `application/x-rbicrate` with no trailing newline or whitespace.

Together these fix the first 60 bytes of every crate, the same way EPUB and OpenDocument files are identified:

| Offset | Length | Content |
| :--- | :--- | :--- |
| `0` | 30 | ZIP local file header (`PK\x03\x04`, method `0`, name length `8`, extra length `0`) |
| `30` | 8 | the file name `mimetype` |
| `38` | 22 | the content `application/x-rbicrate` |

The magic-byte signature is therefore the 30-byte ASCII string `mimetypeapplication/x-rbicrate` at offset `30` (the media type itself starts at offset `38`).

### 2.2 The `rbi-crate.json` Manifest
* `rbi-crate.json` **MUST** reside at the root of the ZIP archive.
* It **MUST** be encoded as UTF-8 without a Byte Order Mark (BOM).
* All paths listed in `entries[].path` **MUST** begin with `files/` and use forward slashes (`/`).

### 2.3 Payload Directory (`files/`)
* All archived files **MUST** be stored under the `files/` directory prefix.
* Paths **MUST** be normalized relative paths. Readers **MUST** reject any entry containing `..` path traversal segments, Windows drive letters, or leading `/` characters.

---

## 3. Standard Crate Kinds (`kind`)
The top-level `"kind"` field identifies the semantic type of the crate so desktop viewers and CLI tools can offer tailored previews, icons, and actions:

| `kind` | Producer / Consumer | Description |
| :--- | :--- | :--- |
| `generic` | `rbi`, `rbicrate-app` | General-purpose verified file archive. |
| `quill-doc` | `EDX Quill` | Multi-format document bundle (`.docx`, `.quill.json`, `.txt`, `files/media/*`). |
| `project-archive` | `rbi archive` | Indexed source code or project snapshot. |
| `mc-backup` | `EDX Screen Terminal Plus` | Verified Minecraft server world/plugin backup. |
| `rice-pack` | `E_DX Rose`, `rbi` | Desktop/terminal theme and configuration bundle. |
| `vrc-bundle` | `VideoRBI`, `rbi archive udon` | Verified Unity/VRChat prefab, script, and `.meta` GUID archive. |

---

## 4. Manifest Reference (`rbi-crate.json`)

```json
{
  "specVersion": "1.0",
  "kind": "quill-doc",
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "name": "Harborlight build notes",
  "description": "Draft notes for the RBI team",
  "created": "2026-12-13T09:30:00Z",
  "modified": "2026-12-13T09:36:00Z",
  "createdBy": {
    "tool": "EDX Quill",
    "version": "1.1.0",
    "author": "Maddie/Matta (E_DX)"
  },
  "tags": ["harborlight", "vrchat", "notes"],
  "meta": {
    "primaryFile": "files/Harborlight build notes.quill.json"
  },
  "entries": [
    {
      "path": "files/Harborlight build notes.docx",
      "size": 18432,
      "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
      "mtime": "2026-12-13T09:35:50Z",
      "mediaType": "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }
  ]
}
```

### Top-Level Fields
* **`specVersion`** *(string, required)*: Must be `"1.0"`.
* **`kind`** *(string, required)*: One of the standard crate kinds in Section 3 (defaults to `"generic"`).
* **`id`** *(string, required)*: UUIDv4 uniquely identifying this crate revision.
* **`name`** *(string, required)*: Human-readable crate title.
* **`description`** *(string, optional)*: Summary or notes describing the archive.
* **`created`** *(string, required)*: ISO-8601 UTC timestamp when the crate was first created.
* **`modified`** *(string, optional)*: ISO-8601 UTC timestamp when the crate was last re-sealed.
* **`createdBy`** *(object, optional)*: Tool metadata (`tool`, `version`, `author`).
* **`tags`** *(array of strings, optional)*: Searchable tags.
* **`meta`** *(object, optional)*: Arbitrary key-value metadata scoped to the crate's `kind` (e.g., `primaryFile` for `quill-doc`, `mcVersion` and `serverSoftware` for `mc-backup`).
* **`entries`** *(array of objects, required)*: Complete manifest of every file inside `files/`.

### Entry Object Fields (`entries[]`)
* **`path`** *(string, required)*: Relative path inside the ZIP starting with `files/` (forward slashes only).
* **`size`** *(integer, required)*: Exact uncompressed byte size (`>= 0`).
* **`sha256`** *(string, required)*: Lowercase 64-character hexadecimal SHA-256 digest of the uncompressed file.
* **`mtime`** *(string, optional)*: Original last-modified timestamp in ISO-8601 UTC.
* **`mediaType`** *(string, optional)*: MIME type hint for previewers.

---

## 5. Verification & Tamper Detection Rules
When opening or extracting a `.rbicrate`, compliant readers **MUST** perform a full integrity audit:
1. **Header Check:** Confirm `mimetype` is entry #0, uses `STORED` compression, has zero extra header bytes, and equals `application/x-rbicrate`.
2. **Manifest Parse:** Validate `rbi-crate.json` syntax, required fields, and `specVersion`.
3. **Hash Verification:** Stream every file listed in `entries` through `SHA-256` and compare the lowercase hex digest against `entry.sha256` and exact byte count against `entry.size`.
4. **Completeness & Orphan Audit:**
   * If a file listed in `entries` is missing from `files/`, flag status as `MISSING_ENTRY`.
   * If a file exists inside `files/` that is **not** listed in `entries`, flag status as `UNTRACKED_ENTRY`.
5. **Path & Size Safety:** Reject any path traversal (`..`) and enforce configurable uncompressed size limits to prevent decompression bombs.
6. **Extraction Safety:** If verification fails for any reason, automated extraction **MUST** abort unless explicitly overridden by the user.

---

## 6. Atomic Write Requirement
Writers creating or re-sealing a `.rbicrate` **MUST** write to a temporary file (`<name>.rbicrate.tmp`), flush and close the archive stream, verify the newly written crate, and atomically move/rename it over the target destination path so interrupted writes never corrupt an existing archive.

---

## 7. Compatibility with earlier rbi crates
Before this specification, `rbi crate` (rbi 2.2 and later) and EDX Quill wrote crates with the media type
`application/vnd.rbi.crate` and a manifest of the form `{"format": "rbi-crate", "formatVersion": 2, "label", "packedBy",
"packedAt", "files": [{"path", "sha256", "bytes", …}]}`, where `path` is relative to `files/`. rbi 2.1 and earlier wrote
the same manifest without the `mimetype` entry, and sometimes without `bytes`; readers that accept those take each size
from the ZIP entry. Readers **MAY** open such
crates read-only, applying the same hash, completeness and path checks, and **SHOULD** say that the crate uses the earlier
format. Writers **MUST NOT** produce it: re-sealing an earlier crate writes a v1.0 crate.
