# Changelog

## Unreleased (first release, 1.0.0)

- The `.rbicrate` v1.0 format: [spec/SPEC.md](spec/SPEC.md) and [spec/rbi-crate.schema.json](spec/rbi-crate.schema.json), with the magic-byte layout spelled out and a section on reading crates made before v1.0.
- `rbicrate-core`: packer, reader and verifier, diff, ignore rules and a strict JSON reader/writer, in pure Java 21. Reads earlier `rbi crate` and EDX Quill crates read-only.
- `rbicrate-app`: the desktop Viewer, Packer (with Re-seal) and Compare in E_DX Rose and Rose Dawn, and the `rbicrate` command line (`--pack`, `--verify`, `--diff`, `--extract`, `--info`).
- The Unity tool, `packaging/unity/RbiCrateEditorWindow.cs`, for Unity 2022.3 and VRChat projects.
- Downloads for Windows (`.msi`, portable `.zip`), macOS (Apple silicon and Intel `.dmg`), Linux (AppImage, `.deb`, Flatpak, snap, `.tar.gz`) and the two jars, with `.rbicrate` registered as a file type on each.
- The website with an in-browser verifier, and the wiki.
