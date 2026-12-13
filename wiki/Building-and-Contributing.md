# Building and contributing

You need Java 21. Everything else comes through the Gradle wrapper; JUnit 5 is the only (test) dependency.

```bash
git clone https://github.com/Edx-X11/rbicrate && cd rbicrate
./gradlew test                                  # core and app tests
./gradlew :rbicrate-core:jar :rbicrate-app:jar  # the two jars, in */build/libs
./gradlew :rbicrate-app:run --args="--help"
./gradlew -PrbicrateVersion=1.2.3 :rbicrate-app:jar   # stamp a version
```

## Layout

- `rbicrate-core/src/main/java/xyz/etworks/rbicrate/`: the format. `CratePacker` writes, `CrateReader` verifies and extracts, `CrateManifest` and `CrateJson` read and write the manifest, `IgnoreRules` decides what a folder contributes, `CrateDiff` compares, `LegacyCrates` reads pre-1.0 crates.
- `rbicrate-app/src/main/java/xyz/etworks/rbicrate/app/`: `Main` (command line), `ui/` (the Swing app: `RoseTheme`, `ViewerPanel`, `PreviewPane`, `PackerPanel`, `DiffPanel`, `KindPanels`), `QuillSummary`, `QuillLauncher`, `WindowsShell`.
- `packaging/`: the Unity tool and everything the installers need.
- `index.html` and `static/`: the website, with the browser verifier in `static/verifier.js`.

## Rules of the house

- Standard library only in both modules. No runtime dependencies.
- Every format rule in [SPEC.md](https://github.com/Edx-X11/rbicrate/blob/main/spec/SPEC.md) has a test. If you change a rule, change the spec, the schema, the Java reader, `static/verifier.js` and the Unity tool together.
- Colours come from E_DX Rose's tokens in `RoseTheme`, `static/site.css` and the Unity tool.

## CI and releases

Every push and pull request runs `.github/workflows/ci.yml`: the tests, then [`package.yml`](https://github.com/Edx-X11/rbicrate/blob/main/.github/workflows/package.yml), which builds every download (Windows `.msi` and `.zip`, both kinds of Mac, AppImage, `.deb`, `.tar.gz`, Flatpak, snap), starts each one, installs the `.msi` and `.deb`, and checks that crates from the Unity tool's code and from the Java library verify in each other. Publishing a release with a tag like `v1.0.0` (Releases → Draft a new release) runs the same build from that tag and attaches every file and `SHA256SUMS.txt` to the release.
