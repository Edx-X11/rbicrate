# The format

The full rules are in [spec/SPEC.md](https://github.com/Edx-X11/rbicrate/blob/main/spec/SPEC.md) and the manifest's [JSON Schema](https://github.com/Edx-X11/rbicrate/blob/main/spec/rbi-crate.schema.json). In short:

```text
example.rbicrate (a ZIP archive)
├── mimetype          # first entry, STORED, no extra field, exactly "application/x-rbicrate"
├── rbi-crate.json    # UTF-8 (no BOM) manifest
└── files/            # every payload file, forward slashes
```

## The magic bytes

| Offset | Length | Content |
|---|---|---|
| 0 | 30 | ZIP local file header: `PK 03 04`, method 0, name length 8, extra length 0 |
| 30 | 8 | `mimetype` |
| 38 | 22 | `application/x-rbicrate` |

So `mimetypeapplication/x-rbicrate` always starts at byte 30, the way `.epub` and `.odt` files are recognised. The Linux `.deb`, AppImage and Flatpak register exactly that with shared-mime-info.

## The manifest

```json
{
  "specVersion": "1.0",
  "kind": "mc-backup",
  "id": "8d0b0e8e-5d4c-4b1e-9a51-3f2a2f6c9c11",
  "name": "Survival, 13 Dec",
  "created": "2026-12-13T09:30:00Z",
  "createdBy": { "tool": "RBI Crate", "version": "1.0.0" },
  "tags": ["survival"],
  "meta": { "mcVersion": "1.21.4", "serverSoftware": "Paper", "backupType": "manual" },
  "entries": [
    { "path": "files/world/level.dat", "size": 2048, "sha256": "…64 lowercase hex…", "mtime": "2026-12-13T09:29:58Z" }
  ]
}
```

Unknown fields are refused, `id` is a new UUID for every revision, and every `path` starts with `files/`.

## Kinds

| Kind | Meta keys the viewer reads |
|---|---|
| `generic` | |
| `quill-doc` | `primaryFile`: the copy to open in EDX Quill (`.quill.json`, `.docx` or `.txt`) |
| `project-archive` | |
| `mc-backup` | `mcVersion`, `serverSoftware`, `backupType` (`manual` or `automatic`), `plugins` (a list) |
| `rice-pack` | `targetOs`, `desktop` |
| `vrc-bundle` | (the Unity tool adds `unityVersion`) |

Missing keys give a note in the viewer, never a failed verification: `meta` is free-form.

## What verification checks

1. The header, as above.
2. The manifest: valid UTF-8 JSON, no byte order mark, the schema, `specVersion` 1.0.
3. Every listed file: its SHA-256 and exact size. Reading stops as soon as a file is longer than it should be.
4. Completeness: `MISSING_ENTRY` for a listed file that isn't there, `UNTRACKED_ENTRY` for a file in `files/` that isn't listed, and anything else at the root is refused.
5. Safety: paths with `..`, a drive letter, a leading `/` or a backslash are refused, and so are duplicate names. Size limits (16 GiB of payload, 200,000 entries, a 32 MiB manifest by default) stop zip bombs.
6. Extraction stops if anything failed, unless you explicitly say otherwise.

Writing always goes to `name.rbicrate.tmp`, which is flushed, verified, and then moved over the target in one step.

## Crates from before v1.0

`rbi crate` and EDX Quill wrote crates with the media type `application/vnd.rbi.crate` and a manifest with `"format": "rbi-crate"` (rbi 2.1 and earlier left out the `mimetype` entry too, often naming them `.crate.zip`). RBI Crate opens and verifies these read-only (EDX Quill's as `quill-doc`, the rest as `project-archive`) and says they're legacy crates. Re-sealing one writes a v1.0 crate.
