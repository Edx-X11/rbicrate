<p align="center"><img src="docs/rbicrate-icon.png" alt="RBI Crate icon" width="96"></p>

<h1 align="center">RBI Crate</h1>

<p align="center">A self-verifying archive format (<code>.rbicrate</code>), a Java 21 library with no dependencies, a desktop Viewer &amp; Packer for Windows, Mac and Linux, and a Unity tool for VRChat projects.<br>
Every file in a crate carries its SHA-256, checked the moment the crate opens. Themed with <a href="https://github.com/Edx-X11/E_DX-Rose">E_DX Rose</a>.</p>

<p align="center">
<a href="https://github.com/Edx-X11/rbicrate/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Edx-X11/rbicrate?style=for-the-badge&labelColor=160c12&color=e7a3ad&label=download"></a>
<a href="https://github.com/Edx-X11/rbicrate/actions/workflows/ci.yml"><img alt="Build" src="https://img.shields.io/github/actions/workflow/status/Edx-X11/rbicrate/ci.yml?branch=main&style=for-the-badge&labelColor=160c12&color=8fd6a5&label=build"></a>
<a href="spec/SPEC.md"><img alt="Spec" src="https://img.shields.io/badge/spec-v1.0-b9a0f0?style=for-the-badge&labelColor=160c12"></a>
<a href="https://edx-x11.github.io/rbicrate/"><img alt="Website" src="https://img.shields.io/badge/website-edx--x11.github.io-e7a3ad?style=for-the-badge&labelColor=160c12"></a>
<a href="https://github.com/Edx-X11/rbicrate/wiki"><img alt="Wiki" src="https://img.shields.io/badge/wiki-read%20me-f3c1c9?style=for-the-badge&labelColor=160c12"></a>
</p>

<p align="center"><b><a href="https://edx-x11.github.io/rbicrate/">edx-x11.github.io/rbicrate</a></b>: verify a crate right in your browser, nothing uploaded.</p>

![The RBI Crate viewer showing a verified crate](docs/screenshot-viewer.png)

## What is a `.rbicrate`?

A ZIP archive with a fixed layout:

```text
harborlight.rbicrate
├── mimetype          # first entry, STORED, exactly "application/x-rbicrate"
├── rbi-crate.json    # UTF-8 manifest: kind, details, and every file's size and SHA-256
└── files/            # the payload
```

Because `mimetype` comes first, uncompressed and with no extra field, the bytes `mimetypeapplication/x-rbicrate` always sit at offset 30, so file managers recognise a crate even without its name. Opening a crate checks the header, the manifest against [the JSON Schema](spec/rbi-crate.schema.json), and every file's hash and size; files missing from the archive and files slipped in without being listed are both caught. The full rules are in **[spec/SPEC.md](spec/SPEC.md)**.

The manifest's `kind` says what the crate holds:

| Kind | For | The viewer shows |
|---|---|---|
| `generic` | anything | the files |
| `quill-doc` | documents from [EDX Quill](https://quill.etworks.xyz/) | word and heading counts, **Open in EDX Quill** |
| `project-archive` | code and project snapshots, as from [rbi](https://edx-x11.github.io/rbi/) | top-level folders, **Compare with folder** |
| `mc-backup` | Minecraft servers run with [EDX Screen Terminal Plus](https://edx-x11.github.io/EDX-Screen-Terminal-Plus/) | Minecraft version, server software, manual or automatic, plugins |
| `rice-pack` | [E_DX Rose](https://edx-x11.github.io/E_DX-Rose/) desktop and terminal themes | target system and desktop |
| `vrc-bundle` | Unity and VRChat assets, as in [VideoRBI](https://videorbi.etworks.xyz/) | prefabs, scripts, materials, and any asset missing its `.meta` |

Crates made before this format by `rbi crate` and EDX Quill (`application/vnd.rbi.crate`) still open and verify, read-only; re-sealing one upgrades it.

## Download

Get the newest version from **[Releases](https://github.com/Edx-X11/rbicrate/releases/latest)**. Java is built in, so there's nothing else to install.

| System | File | How |
|---|---|---|
| Windows 10 and 11 | `RBI-Crate-…-windows-x64.msi` | Double-click it. No admin password needed. `.rbicrate` files open in RBI Crate, and a console `rbicrate` is there for the command line. |
| Windows, no install | `RBI-Crate-…-windows-x64-portable.zip` | Unzip anywhere and run `RBI Crate.exe`. |
| Mac with Apple silicon (M1 and later) | `RBI-Crate-…-mac-apple-silicon.dmg` | Open it and drag RBI Crate to Applications. |
| Mac with an Intel processor | `RBI-Crate-…-mac-intel.dmg` | Open it and drag RBI Crate to Applications. |
| Linux, any distribution | `RBI-Crate-…-x86_64.AppImage` | Make it executable (`chmod +x`), then double-click it. |
| Debian, Ubuntu, Mint | `rbicrate_…_amd64.deb` | `sudo apt install ./rbicrate_…_amd64.deb`. Registers the type by name and by magic bytes. |
| Linux, as a Flatpak | `RBI-Crate-…-x86_64.flatpak` | `flatpak install --user RBI-Crate-…-x86_64.flatpak` |
| Linux, as a snap | `rbicrate_…_amd64.snap` | `sudo snap install --dangerous rbicrate_…_amd64.snap` |
| Linux, portable | `RBI-Crate-…-linux-x86_64.tar.gz` | Unpack and run `rbicrate/bin/rbicrate`. |
| Anything with Java 21 | `rbicrate-app-….jar` | `java -jar rbicrate-app-….jar` |
| Java library | `rbicrate-core-….jar` | No dependencies. |
| Unity 2022.3 (VRChat) | `RbiCrateEditorWindow.cs` | Put it in any `Editor` folder under Assets. |

Every release lists `SHA256SUMS.txt` to check downloads with. Windows and macOS ask once before opening an app that isn't signed with a paid certificate; the wiki's [Installing](https://github.com/Edx-X11/rbicrate/wiki/Installing) page shows what to click.

## The desktop app

- **Viewer**: a VERIFIED or TAMPERED banner, the crate's kind badge and details, a searchable file tree with a mark for each file's SHA-256 check, and a live preview: line-numbered text, code, JSON and Markdown, images scaled with their size, a hex peek at anything else, and the formatted `rbi-crate.json`. Copy any file's SHA-256 with one click.
- **Extract** everything or just the files you select. A crate that failed verification asks first, and untracked or unsafe entries are never written; nothing lands outside the folder you pick.
- **Packer**: drag files and folders in, choose the kind, write a description and tags, add metadata, and choose what to leave out: `.gitignore` rules, OS junk, build caches.
- **Re-seal**: change a crate's files or details and write a new revision with fresh hashes, a new id and the same creation date, through the same atomic write.
- **Compare**: two crates side by side, or a crate with a folder on disk: added, removed and changed files.
- **E_DX Rose** or **Rose Dawn**, switched with the moon in the corner (`Ctrl+Shift+L`).
- On Windows, the installed app adds **Pack into .rbicrate** to Explorer's menu for folders.

![Packing a crate](docs/screenshot-packer.png)

## Command line

```bash
rbicrate world.rbicrate                                   # open it in the viewer
rbicrate --pack ./world --kind mc-backup --name Survival \
         --meta mcVersion=1.21.4 --meta serverSoftware=Paper --meta backupType=manual
rbicrate --verify world.rbicrate                          # exit 0 if valid, 1 with a report if not
rbicrate --verify world.rbicrate --json                   # the report as JSON
rbicrate --diff snapshot.rbicrate ./project               # exit 0 if identical, 1 if not
rbicrate --extract world.rbicrate -o restored             # refuses a tampered crate unless --force
rbicrate --info world.rbicrate                            # print the manifest
```

`--pack` leaves out `.gitignore`'d files, OS junk and build caches unless you add `--no-gitignore`, `--include-junk` or `--include-build`. The [Command line](https://github.com/Edx-X11/rbicrate/wiki/Command-Line) page has every option.

## Unity tool (VRChat)

[`packaging/unity/RbiCrateEditorWindow.cs`](packaging/unity/RbiCrateEditorWindow.cs) is one C# file for Unity 2022.3 LTS, with nothing to install alongside it. Open it from **Window → RB Industries → RBI Crate Tool**, or right-click in the Project window:

- **Assets → RBI Crate → Verify and Unpack…** checks the header and every hash, flags untracked entries, lets you tick which files to take, and extracts into an `Assets/…` folder, refreshing the AssetDatabase so prefabs, materials and their `.meta` GUIDs stay connected.
- **Assets → RBI Crate → Pack Selection into .rbicrate…** packs the selected folders or assets with their `.meta` files as a `vrc-bundle` (or any kind), written atomically.

## Java library

```kotlin
// build.gradle.kts, with rbicrate-core-<version>.jar from a release in libs/
dependencies { implementation(files("libs/rbicrate-core-1.0.0.jar")) }
```

```java
CratePacker.PackResult packed = CratePacker.create()
        .kind(CrateKind.PROJECT_ARCHIVE).name("Harborlight")
        .addDirectory(projectDir, IgnoreRules.defaults())
        .pack(Path.of("harborlight.rbicrate"));

try (CrateReader crate = CrateReader.open(Path.of("harborlight.rbicrate"))) {
    VerificationReport report = crate.report();
    if (report.isVerified()) crate.extractAll(target);
    else System.out.print(report.toText());
}

CrateDiff diff = CrateDiff.compare(Path.of("harborlight.rbicrate"), projectDir, IgnoreRules.defaults());
```

Packages: `xyz.etworks.rbicrate` (`CrateManifest`, `CrateEntry`, `CrateKind`, `CrateJson`, `CratePacker`, `CrateReader`, `CrateDiff`, `VerificationReport`, `IgnoreRules`). The [Java library](https://github.com/Edx-X11/rbicrate/wiki/Java-Library) page covers limits, re-sealing and extraction options.

## Building

Java 21 and nothing else: the Gradle wrapper fetches Gradle, and JUnit 5 is the only test dependency.

```bash
./gradlew test                                  # 76 tests: header bytes, round trips, tampering, zip-slip, atomic writes…
./gradlew :rbicrate-core:jar :rbicrate-app:jar  # build/libs/rbicrate-core-<v>.jar and rbicrate-app-<v>.jar
java -jar rbicrate-app/build/libs/rbicrate-app-0.0.0-dev.jar
```

Every push and pull request runs the tests and builds every download (see [`.github/workflows/package.yml`](.github/workflows/package.yml)), including a check that the Unity tool's crates and the Java library's crates verify in each other. Publishing a release with a tag such as `v1.0.0` (Releases → Draft a new release) builds the downloads from that tag and attaches them.

## Repository layout

- `spec/`: the format, [SPEC.md](spec/SPEC.md) v1.0 and [rbi-crate.schema.json](spec/rbi-crate.schema.json)
- `rbicrate-core/`: the library (`xyz.etworks.rbicrate`)
- `rbicrate-app/`: the desktop app and command line (`xyz.etworks.rbicrate.app`)
- `packaging/`: the Unity tool, the Linux MIME type and desktop entries, Windows file association, macOS `Info.plist` types, Flatpak and snap
- `index.html`, `static/`: the website, deployed to GitHub Pages by `.github/workflows/pages.yml`
- `wiki/`: the wiki, published by a workflow

---

Made by **Maddie/Matta (E_DX)** for RB Industries · [MIT licence](LICENSE)
