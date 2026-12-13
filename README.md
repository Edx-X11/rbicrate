# RBI Crate (`.rbicrate`)

**A self-verifying, tamper-evident archive format, zero-dependency Java 21 library, and desktop Viewer & Packer with per-file SHA-256 verification.**

![Spec](https://shields.io)
![Java](https://shields.io)
![License: MIT](https://shields.io)


---

## What is `.rbicrate`?

A `.rbicrate` file is a standard ZIP container with a strict layout:
* **`mimetype`** — Uncompressed (`STORED`) 22-byte header (`application/x-rbicrate`) at offset `30` for instant OS file detection.
* **`rbi-crate.json`** — UTF-8 manifest recording crate `kind`, metadata, and the exact byte size and `SHA-256` digest of every payload file.
* **`files/`** — The verified payload files.

Used across the **RB Industries / E_DX** ecosystem:
* **`quill-doc`** — Multi-format document bundles (`.docx`, `.quill.json`, `.txt`, and embedded media) from **EDX Quill**.
* **`project-archive`** — Verified project snapshots from **`rbi` CLI**.
* **`mc-backup`** — Tamper-checked Minecraft server snapshots from **EDX Screen Terminal Plus**.
* **`rice-pack`** — Desktop & terminal theme bundles from **E_DX Rose**.
* **`vrc-bundle`** — Verified Unity/VRChat prefab and `.meta` GUID archives.

## Repository Structure
* `spec/` — Formal `.rbicrate` v1.0 specification (`SPEC.md`) and JSON Schema.
* `rbicrate-core/` — Zero-dependency Java 21 reader, packer, diff, and SHA-256 verifier library.
* `rbicrate-app/` — Desktop Viewer & Packer GUI themed with **E_DX Rose** & **Rose Dawn**.
* `packaging/` — Freedesktop MIME/desktop entries, Windows file associations, and macOS `Info.plist` definitions.

---

Made by **Maddie/Matta (E_DX)** · MIT License
