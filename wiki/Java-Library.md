# Java library

`rbicrate-core-<version>.jar` (from a [release](https://github.com/Edx-X11/rbicrate/releases/latest)) is the whole format in one jar: Java 21, no dependencies. Packages: `xyz.etworks.rbicrate`; automatic module name `xyz.etworks.rbicrate`.

## Pack

```java
CratePacker.PackResult r = CratePacker.create()
        .kind(CrateKind.QUILL_DOC)
        .name("Harborlight build notes")
        .description("Draft notes for the RBI team")
        .tags(List.of("harborlight", "vrchat"))
        .putMeta("primaryFile", "files/notes.quill.json")
        .createdBy("My tool", "2.0", "Maddie/Matta (E_DX)")
        .addDirectory(dir, IgnoreRules.defaults())      // files/<relative path>
        .addFile(extra, "media/banner.png")             // files/media/banner.png
        .addBytes("README.txt", bytes)
        .progress((phase, done, total, path) -> { })    // "Hashing", "Writing", "Verifying"
        .pack(Path.of("notes.rbicrate"));
```

`pack` hashes everything, writes `notes.rbicrate.tmp`, flushes it to disk, verifies it in full, and only then moves it over `notes.rbicrate`. If a source file changes between hashing and writing, nothing is written. Already-compressed files (PNG, JPEG, ZIP, `.docx`, …) are stored rather than deflated again.

`IgnoreRules.defaults()` applies `.gitignore` files (in every folder, as git does) and skips OS junk and build caches; `.withGitignore(false)`, `.withOsJunk(false)`, `.withBuildCaches(false)` and `.withPatterns(List.of("*.log"))` adjust it. `IgnoreRules.none()` keeps everything but `.git/` and `*.rbicrate.tmp`.

## Verify and read

```java
VerificationReport report = CrateReader.verify(path);   // never throws for a bad crate
report.isVerified();                                    // no errors
report.errors(); report.warnings();                     // Issue(code, path, message)
report.result("files/a.txt").status();                  // OK, HASH_MISMATCH, MISSING_ENTRY, …
report.toText(); report.toJsonObject();

try (CrateReader crate = CrateReader.open(path)) {      // verifies on open
    CrateManifest m = crate.manifest();
    byte[] head = crate.read("files/a.txt", 4096);
    crate.extractAll(target);                           // throws TamperedCrateException if not verified
    crate.extract(target, List.of("files/media/"), new CrateReader.ExtractOptions(false, true));
}
```

`CrateLimits` sets the safety limits (`CrateLimits.DEFAULT`: 16 GiB, 200,000 entries, 32 MiB manifest): `CrateReader.verify(path, CrateLimits.DEFAULT.withMaxTotalBytes(1L << 30))`.

## Re-seal

```java
CratePacker.reseal(path, false)       // refuses a crate that failed verification unless force = true
        .remove("old.txt")
        .addFile(newFile, "new.txt")
        .description("updated")
        .pack(path);                  // same file: replaced atomically
```

The new revision keeps `created`, gets a new `id` and `modified`, and fresh hashes. Untracked files are dropped.

## Compare

```java
CrateDiff d = CrateDiff.compare(crateA, crateBOrFolder, IgnoreRules.defaults());
d.added(); d.removed(); d.modified(); d.isIdentical(); d.toText();
```

## JSON

`CrateJson.parse(text)` and `CrateJson.write(value)` are a strict RFC 8259 reader and writer (objects keep their key order; duplicates, trailing commas and a BOM are refused). `CrateManifest.parse(text)` validates against the schema and lists every problem at once.
