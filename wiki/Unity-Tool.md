# Unity tool

`RbiCrateEditorWindow.cs` packs and unpacks crates inside the Unity Editor, keeping each asset's `.meta` file (and so its GUID) with it. It is one C# file for Unity 2022.3 LTS, the version VRChat uses, and needs nothing else: it uses `System.IO.Compression` and `System.Security.Cryptography`, which come with Unity.

## Install

Download `RbiCrateEditorWindow.cs` from a [release](https://github.com/Edx-X11/rbicrate/releases/latest) (or [from the repository](https://github.com/Edx-X11/rbicrate/blob/main/packaging/unity/RbiCrateEditorWindow.cs)) and put it in any folder named `Editor` under Assets, for example `Assets/RBI/Editor/`.

## Unpack & Verify

Open **Window → RB Industries → RBI Crate Tool**, or put a `.rbicrate` in your project and right-click it: **Assets → RBI Crate → Verify and Unpack…**.

The tool checks the `mimetype` header (byte 30) and every file's SHA-256 and shows VERIFIED or TAMPERED. Tick the files to take (all are ticked to start), pick a folder inside `Assets`, and click **Extract**. The AssetDatabase refreshes afterwards, so prefabs, materials and scripts appear with the GUIDs from their `.meta` files and their references intact.

A crate that failed verification can only be extracted after ticking **Extract anyway**. Untracked and unsafe entries are never extracted, and nothing is written outside the folder you chose.

## Pack Selection

Select folders or assets in the Project window and right-click: **Assets → RBI Crate → Pack Selection into .rbicrate…**, or use **Use Project selection** in the window's **Pack Selection** tab. Every file's `.meta` goes in with it (and each selected folder's own `.meta`). Paths in the crate start at the selected item, so `Assets/Worlds/Harbor/Props` packs as `files/Props/…` and unpacks into whichever Assets folder you choose.

Set the name, description, tags and kind (`vrc-bundle` by default) and click **Export .rbicrate…**. The crate is written to `name.rbicrate.tmp`, checked, and then moved into place. The Unity version is recorded in `meta.unityVersion`.

## Limits

This tool writes crates up to 4 GB with up to 65,000 files (it doesn't write ZIP64). For bigger crates use the desktop app or command line, which have no such limit.
