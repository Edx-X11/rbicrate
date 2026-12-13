# Command line

`rbicrate` is the same program as the app. On Windows use `rbicrate.exe` from the install folder (it keeps its console); on Linux the `.deb` puts it at `/opt/rbicrate/bin/rbicrate`; anywhere, `java -jar rbicrate-app-….jar`.

| Command | What it does | Exit code |
|---|---|---|
| `rbicrate` | opens the app | |
| `rbicrate FILE.rbicrate` | opens a crate in the viewer | |
| `rbicrate --pack DIR\|FILE… [options]` | makes a crate | 0, or 2 on error |
| `rbicrate --verify FILE [--json] [--quiet]` | checks every hash and prints a report | 0 verified, 1 not |
| `rbicrate --diff CRATE CRATE\|DIR [--json]` | added, removed and changed files | 0 identical, 1 different |
| `rbicrate --extract FILE [-o DIR] [--only PATH]… [--overwrite] [--force]` | unpacks | 0 clean, 1 refused or unverified |
| `rbicrate --info FILE` | prints the manifest | 0 verified, 1 not |
| `rbicrate --register-shell` / `--unregister-shell` | Windows: adds or removes Explorer's "Pack into .rbicrate" | |
| `rbicrate --version`, `--help` | | 0 |

Exit code 2 always means a usage or file error (a missing file, an unknown option).

## `--pack` options

| Option | |
|---|---|
| `-o`, `--output OUT.rbicrate` | where to write it. Default: next to the folder, named after it |
| `--kind KIND` | `generic` (default), `quill-doc`, `project-archive`, `mc-backup`, `rice-pack`, `vrc-bundle` |
| `--name NAME` | the title. Default: the folder's name |
| `--description TEXT` | |
| `--tag TAG` | repeat for more |
| `--meta KEY=VALUE` | kind metadata; repeat for more |
| `--no-gitignore` | include files that `.gitignore` excludes |
| `--include-junk` | include `.DS_Store`, `Thumbs.db` and friends |
| `--include-build` | include `build/`, `target/`, `node_modules/`, Unity's `Library/` and so on |
| `--force` | replace OUT if it exists (otherwise it's an error) |
| `--quiet` | print nothing |

`.git/` and half-written `*.rbicrate.tmp` files are always left out, and symbolic links are never followed.

## Examples

```bash
# a Minecraft server backup
rbicrate --pack ~/servers/survival --kind mc-backup --name "Survival, 13 Dec" \
  --meta mcVersion=1.21.4 --meta serverSoftware=Paper --meta backupType=manual

# check a crate in a script
if rbicrate --verify download.rbicrate --quiet; then echo intact; else echo "do not trust"; fi

# what changed in a project since the snapshot
rbicrate --diff snapshot.rbicrate ~/code/project

# take just one file out
rbicrate --extract world.rbicrate -o restored --only world/level.dat
```

`--verify --json` prints `{"verified": …, "issues": [...], "entries": [...]}`, one object per file with its status (`OK`, `HASH_MISMATCH`, `SIZE_MISMATCH`, `MISSING_ENTRY`, `UNTRACKED_ENTRY`, `UNSAFE_PATH`, `NOT_CHECKED`).
