# RBI Crate

**RBI Crate** is a self-verifying archive format, `.rbicrate`, and the tools around it: a Java 21 library with no dependencies, a desktop Viewer & Packer for Windows, Mac and Linux, a command line, a Unity tool for VRChat projects, and a [verifier that runs in your browser](https://edx-x11.github.io/rbicrate/#verify).

A crate is a ZIP file whose manifest records the size and SHA-256 of every file inside it. Opening one checks every hash before you touch anything, and says plainly whether the crate is **VERIFIED** or **TAMPERED**.

## Start here

- [Installing](Installing): which download to pick, and what to click the first time
- [Getting started](Getting-Started): open, extract, pack, re-seal and compare in the desktop app
- [Command line](Command-Line): `--pack`, `--verify`, `--diff`, `--extract`
- [The format](The-Format): what's inside a crate, and the six kinds
- [Unity tool](Unity-Tool): packing and unpacking VRChat assets with their `.meta` files
- [Java library](Java-Library): using `rbicrate-core` in your own code
- [Troubleshooting](Troubleshooting)
- [Building and contributing](Building-and-Contributing)

The formal rules are in [spec/SPEC.md](https://github.com/Edx-X11/rbicrate/blob/main/spec/SPEC.md).
