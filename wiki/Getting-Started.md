# Getting started with the desktop app

The window has three modes along the top: **Viewer**, **Packer** and **Compare** (`Ctrl+1`, `Ctrl+2`, `Ctrl+3`). The moon in the corner switches between E_DX Rose and Rose Dawn (`Ctrl+Shift+L`); the choice is remembered.

## Open a crate

Double-click a `.rbicrate`, drop one onto the window, or use **Open…** (`Ctrl+O`). Every file is hashed as it opens, and the banner says:

- **VERIFIED** (green): the header, the manifest and every file's SHA-256 and size check out.
- **VERIFIED · LEGACY CRATE** (amber): an older crate from `rbi crate` or EDX Quill that checks out. It opens read-only; re-seal it to upgrade it.
- **TAMPERED** (red): something is wrong. Hover over the banner for the full list.

Below the banner are the crate's name, kind, description, size, dates, who made it, its id and tags. On the right is a box for the crate's kind: word and heading counts with **Open in EDX Quill** for a document, the Minecraft version and server software for a backup, `.meta` checks for a Unity bundle, and so on.

## Browse and preview

The file list marks each file: a green check when it matches its hash, a red cross when it doesn't (or is missing), an amber warning for a file in the crate that the manifest doesn't list. Type in **Search** to filter. Click a file to preview it: text, code, JSON and Markdown with line numbers, images scaled to fit with their size, or the first bytes of anything else. **Copy SHA-256** copies the file's hash. **rbi-crate.json** shows the formatted manifest.

## Extract

**Extract all…** asks for a folder and writes every listed file there, keeping their folders. To take only some, select them in the list (`Ctrl`- or `Shift`-click; a folder takes everything in it) and use **Extract selected…**. If the folder already has files, you're asked whether to replace them.

If the crate failed verification, the button turns red and says **Extract anyway…**, and you're warned before anything is written. Files not listed in the manifest and entries with unsafe paths are never extracted, and nothing is ever written outside the folder you chose.

## Pack a crate

In **Packer**, drop files and folders in (or **Add files…** / **Add folder…**). One folder packs its contents; several keep their names as top-level folders. Choose the **Kind** (it's guessed for some folders, like a Minecraft server or a Unity folder), a **Name**, a **Description**, **Tags** and any **Metadata** (the usual keys for the kind are filled in for you). Under **Leave out**, choose whether `.gitignore` rules, OS junk and build caches are skipped. Pick where to save and click **Pack crate**: the new crate opens in the viewer, verified.

## Re-seal a crate

**Re-seal…** in the viewer opens the crate in the Packer. Double-click files to drop them (or keep them again), add files from disk, and change the details. **Re-seal in place** replaces the crate; **Save as new file…** keeps the original. The new revision keeps the creation date and gets a new id, a modified time and fresh hashes. A crate that failed verification can be re-sealed only after a warning, since that would seal in whatever was changed.

## Compare

**Compare…** in the viewer, or the **Compare** tab, shows two crates (or a crate and a folder on disk) side by side: green for added files, red for removed ones, amber for changed ones. For a `project-archive`, **Compare with folder…** in the kind box goes straight there.
