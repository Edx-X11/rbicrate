# Installing

Downloads are on the [Releases](https://github.com/Edx-X11/rbicrate/releases/latest) page. Java is built into every one except the two `.jar` files. Check a download with `sha256sum -c SHA256SUMS.txt` (or `Get-FileHash` on Windows).

## Windows 10 and 11

- **Installer:** `RBI-Crate-…-windows-x64.msi`. Double-click it; it installs for your user only, so no admin password is needed. You can pick the folder and whether to add a desktop shortcut. Afterwards `.rbicrate` files open in RBI Crate.
- **Explorer menu:** the first time the installed app starts, it adds **Pack into .rbicrate** to the right-click menu of folders (for your user only). To remove it, run `rbicrate --unregister-shell`; to add it back, `rbicrate --register-shell`. Uninstalling the app doesn't remove this menu entry by itself, so run `--unregister-shell` first if you want it gone.
- **Command line:** the installer includes `rbicrate.exe` next to `RBI Crate.exe` in the install folder (under `%LOCALAPPDATA%` unless you chose another). It keeps its console, so use it in a terminal: `rbicrate.exe --verify file.rbicrate`.
- **Portable:** `RBI-Crate-…-windows-x64-portable.zip`. Unzip anywhere and run `RBI Crate.exe`. It doesn't touch the registry.

The first time, Windows SmartScreen may say it protected your PC, because the app isn't signed with a paid certificate. Click **More info**, then **Run anyway**.

## macOS

Pick the file for your Mac: Apple menu → **About This Mac**. "Chip: Apple M…" means Apple silicon (`…-mac-apple-silicon.dmg`); "Processor: … Intel" means Intel (`…-mac-intel.dmg`). Open the `.dmg` and drag **RBI Crate** to **Applications**. `.rbicrate` files then open in it, and Finder knows them as "RBI crate".

The app is signed ad hoc, not with an Apple Developer ID, so the first time macOS says it can't check it. Open **System Settings → Privacy & Security**, scroll down and click **Open Anyway** next to RBI Crate, then confirm. You only do this once.

## Linux

- **AppImage** (any distribution): `chmod +x RBI-Crate-…-x86_64.AppImage`, then double-click it or run it.
- **Debian, Ubuntu, Mint:** `sudo apt install ./rbicrate_…_amd64.deb`. This adds RBI Crate to the menu, `/opt/rbicrate/bin/rbicrate` for the command line, and registers `application/x-rbicrate` with the desktop: by the `.rbicrate` name and by the magic bytes, so a crate is recognised even renamed.
- **Flatpak:** `flatpak install --user RBI-Crate-…-x86_64.flatpak`, then run it from the menu or `flatpak run xyz.etworks.rbicrate`. It can read and write your home folder.
- **Snap:** `sudo snap install --dangerous rbicrate_…_amd64.snap` (`--dangerous` because it's installed from a file, not the Snap Store). It can reach your home folder and removable drives.
- **Portable:** unpack `RBI-Crate-…-linux-x86_64.tar.gz` and run `rbicrate/bin/rbicrate`.

RBI Crate is not listed on Flathub or the Snap Store; the files above come from the GitHub releases.

## Anywhere with Java 21

`java -jar rbicrate-app-….jar` runs the app, and `java -jar rbicrate-app-….jar --verify file.rbicrate` the command line.
