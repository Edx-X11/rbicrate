# Troubleshooting

**The banner says TAMPERED.** Hover over it (or run `rbicrate --verify FILE`) for the list. The usual reasons:

- *SHA-256 does not match*: the file's content changed after the crate was sealed, or the download was damaged. Download it again; if it still fails, ask whoever made it.
- *File is not listed in the manifest*: something was added to the ZIP afterwards. It is never extracted.
- *Listed file is missing*: something was removed.
- *mimetype is compressed* or *has extra field bytes*: the crate was re-zipped by another tool. The files may be fine; re-sealing it (after checking) makes it a proper crate again.

**A crate made by `rbi crate` or EDX Quill shows "legacy crate".** That's an older crate format. It's checked the same way and opens read-only; **Re-seal…** upgrades it to v1.0.

**Double-clicking a crate doesn't open RBI Crate.** On Windows, right-click it, **Open with → Choose another app**, pick RBI Crate and tick "Always". On Linux, `xdg-mime default rbicrate-rbicrate.desktop application/x-rbicrate` (for the `.deb`) or set it in your file manager's properties dialog.

**Windows: there's no output from `RBI Crate.exe --verify`.** That's the windowed launcher. Use `rbicrate.exe` from the same folder, which keeps its console.

**"Pack into .rbicrate" is missing from Explorer.** Start the installed app once, or run `rbicrate --register-shell`. The portable zip doesn't add it.

**The browser verifier says it can't run.** It needs `DecompressionStream` and Web Crypto, in current Chrome, Edge, Firefox and Safari, and handles files up to 1 GB each. Use the app or `rbicrate --verify` for bigger crates.

Something else? [Open an issue](https://github.com/Edx-X11/rbicrate/issues).
