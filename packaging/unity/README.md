# RBI Crate tool for Unity

`RbiCrateEditorWindow.cs` verifies, unpacks and packs `.rbicrate` files inside the Unity Editor (2022.3 LTS, as VRChat uses), keeping each asset's `.meta` file and GUID with it.

1. Put `RbiCrateEditorWindow.cs` in any folder named `Editor` under Assets, for example `Assets/RBI/Editor/`.
2. Open **Window → RB Industries → RBI Crate Tool**, or right-click in the Project window: **Assets → RBI Crate → Pack Selection into .rbicrate…** or **Verify and Unpack…**.

The [Unity tool](https://github.com/Edx-X11/rbicrate/wiki/Unity-Tool) wiki page has the details.

`tests/` is for CI only: it builds the file's crate code without Unity and checks it against the Java library.
