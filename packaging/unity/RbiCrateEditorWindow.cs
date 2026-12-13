// RBI Crate tool for the Unity Editor (VRChat's Unity 2022.3 LTS and later).
// Verifies, unpacks and packs .rbicrate files (spec v1.0, https://edx-x11.github.io/rbicrate/) without leaving Unity,
// keeping prefabs, materials, UdonSharp scripts and their .meta GUIDs together.
//
// Put this file in any folder named "Editor" inside Assets (for example Assets/RBI/Editor/). It needs nothing else:
// System.IO.Compression and System.Security.Cryptography come with Unity.
//
// Window > RB Industries > RBI Crate Tool, or right-click in the Project window: Assets > RBI Crate.
//
// Made by Maddie/Matta (E_DX) for RB Industries. MIT licence.

using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
#if UNITY_EDITOR
using UnityEditor;
using UnityEngine;
#endif

namespace RBI
{
#if UNITY_EDITOR
    public sealed class RbiCrateEditorWindow : EditorWindow
    {
        const string ToolVersion = "1.0.0";
        static readonly string[] Kinds = { "generic", "quill-doc", "project-archive", "mc-backup", "rice-pack", "vrc-bundle" };

        // E_DX Rose
        static readonly Color Night0 = Hex(0x0f080c), Night1 = Hex(0x160c12), Night2 = Hex(0x24131b), Night3 = Hex(0x331a26), Night4 = Hex(0x4a2735);
        static readonly Color Petal0 = Hex(0x9e8c99), Petal1 = Hex(0xb9a0a7), Petal2 = Hex(0xf1dfe3);
        static readonly Color Bloom0 = Hex(0xc46b78), Bloom1 = Hex(0xe7a3ad);
        static readonly Color Clear = Hex(0x8fd6a5), Sunset = Hex(0xf0a359), Thunder = Hex(0xec7a98), Storm = Hex(0xc45478);

        int tab;
        Vector2 scroll;

        // unpack
        string cratePath = "";
        string targetFolder = "Assets";
        CrateFile.Report report;
        readonly Dictionary<string, bool> picked = new Dictionary<string, bool>();
        bool overrideTamper;
        bool replaceExisting;
        string unpackMessage = "";

        // pack
        readonly List<string> packAssets = new List<string>();
        string packName = "";
        string packDescription = "";
        string packTags = "vrchat";
        int packKind = 5; // vrc-bundle
        string packMessage = "";
        bool packOk;

        GUIStyle title, heading, body, muted, button, primaryButton, dangerButton, tabStyle, tabOn, box;
        Texture2D night2Tex, night3Tex, bloomTex, stormTex;
        GUIContent okIcon, badIcon, warnIcon, folderIcon, fileIcon;

        [MenuItem("Window/RB Industries/RBI Crate Tool", false, 2000)]
        public static RbiCrateEditorWindow Open()
        {
            var w = GetWindow<RbiCrateEditorWindow>();
            w.titleContent = new GUIContent("RBI Crate");
            w.minSize = new Vector2(560, 480);
            w.Show();
            return w;
        }

        [MenuItem("Assets/RBI Crate/Pack Selection into .rbicrate…", false, 2000)]
        static void PackSelectionMenu()
        {
            var w = Open();
            w.tab = 1;
            w.UseSelection();
        }

        [MenuItem("Assets/RBI Crate/Pack Selection into .rbicrate…", true)]
        static bool PackSelectionValidate()
        {
            return SelectedAssetPaths().Any(p => !p.EndsWith(".rbicrate", StringComparison.OrdinalIgnoreCase));
        }

        [MenuItem("Assets/RBI Crate/Verify and Unpack…", false, 2001)]
        static void UnpackMenu()
        {
            var w = Open();
            w.tab = 0;
            var path = SelectedAssetPaths().First(p => p.EndsWith(".rbicrate", StringComparison.OrdinalIgnoreCase));
            w.cratePath = Path.GetFullPath(path);
            w.targetFolder = Path.GetDirectoryName(path).Replace('\\', '/') + "/" + Path.GetFileNameWithoutExtension(path);
            w.Verify();
        }

        [MenuItem("Assets/RBI Crate/Verify and Unpack…", true)]
        static bool UnpackValidate()
        {
            return SelectedAssetPaths().Any(p => p.EndsWith(".rbicrate", StringComparison.OrdinalIgnoreCase));
        }

        static IEnumerable<string> SelectedAssetPaths()
        {
            foreach (var guid in Selection.assetGUIDs)
            {
                var p = AssetDatabase.GUIDToAssetPath(guid);
                if (!string.IsNullOrEmpty(p)) yield return p;
            }
        }

        // ------------------------------------------------------------------------------------------- drawing

        void OnGUI()
        {
            Styles();
            EditorGUI.DrawRect(new Rect(0, 0, position.width, position.height), Night1);
            GUILayout.Space(10);
            using (new GUILayout.HorizontalScope())
            {
                GUILayout.Space(14);
                GUILayout.Label("RBI Crate", title);
                GUILayout.FlexibleSpace();
                if (GUILayout.Button("Unpack & Verify", tab == 0 ? tabOn : tabStyle, GUILayout.Width(130))) tab = 0;
                if (GUILayout.Button("Pack Selection", tab == 1 ? tabOn : tabStyle, GUILayout.Width(130))) tab = 1;
                GUILayout.Space(14);
            }
            var line = GUILayoutUtility.GetRect(1, 1, GUILayout.ExpandWidth(true));
            EditorGUI.DrawRect(new Rect(0, line.y + 6, position.width, 1), Night3);
            GUILayout.Space(14);
            scroll = GUILayout.BeginScrollView(scroll);
            using (new GUILayout.HorizontalScope())
            {
                GUILayout.Space(14);
                using (new GUILayout.VerticalScope())
                {
                    if (tab == 0) UnpackTab(); else PackTab();
                }
                GUILayout.Space(14);
            }
            GUILayout.EndScrollView();
        }

        void UnpackTab()
        {
            GUILayout.Label("Crate", heading);
            using (new GUILayout.HorizontalScope())
            {
                cratePath = EditorGUILayout.TextField(cratePath);
                if (GUILayout.Button("Browse…", button, GUILayout.Width(90)))
                {
                    var p = EditorUtility.OpenFilePanel("Open an RBI crate", Path.GetDirectoryName(cratePath ?? ""), "rbicrate");
                    if (!string.IsNullOrEmpty(p)) { cratePath = p; Verify(); }
                }
                if (GUILayout.Button("Verify", primaryButton, GUILayout.Width(80))) Verify();
            }
            GUILayout.Space(10);
            if (report == null)
            {
                GUILayout.Label("Choose a .rbicrate. Its mimetype header (offset 30) and every file's SHA-256 are checked before anything is unpacked.", muted);
                return;
            }

            Banner(report);
            if (report.Manifest != null)
            {
                GUILayout.Space(8);
                using (new GUILayout.VerticalScope(box))
                {
                    GUILayout.Label(report.Name + "   ·   " + report.Kind, heading);
                    if (!string.IsNullOrEmpty(report.Description)) GUILayout.Label(report.Description, body);
                    GUILayout.Label(report.Files.Count(f => f.Listed) + " files · created " + report.Created + (report.CreatedBy != null ? " · by " + report.CreatedBy : ""), muted);
                }
            }

            GUILayout.Space(8);
            using (new GUILayout.HorizontalScope())
            {
                GUILayout.Label("Files", heading);
                GUILayout.FlexibleSpace();
                if (GUILayout.Button("All", button, GUILayout.Width(50))) foreach (var f in report.Files) picked[f.Path] = f.Listed;
                if (GUILayout.Button("None", button, GUILayout.Width(56))) foreach (var f in report.Files) picked[f.Path] = false;
            }
            using (new GUILayout.VerticalScope(box))
            {
                foreach (var f in report.Files)
                {
                    using (new GUILayout.HorizontalScope())
                    {
                        bool can = f.Listed && f.Status != "MISSING_ENTRY";
                        bool on;
                        picked.TryGetValue(f.Path, out on);
                        GUI.enabled = can;
                        on = GUILayout.Toggle(on && can, GUIContent.none, GUILayout.Width(18));
                        GUI.enabled = true;
                        picked[f.Path] = on;
                        var mark = new GUIStyle(body);
                        mark.normal.textColor = f.Status == "OK" ? Clear : f.Status == "UNTRACKED_ENTRY" ? Sunset : Thunder;
                        GUILayout.Label(f.Status == "OK" ? okIcon : f.Status == "UNTRACKED_ENTRY" ? warnIcon : badIcon, GUILayout.Width(18), GUILayout.Height(18));
                        GUILayout.Label(f.Path.StartsWith("files/") ? f.Path.Substring(6) : f.Path, body);
                        GUILayout.FlexibleSpace();
                        GUILayout.Label(f.Status == "OK" ? Human(f.Size) : f.Status.Replace('_', ' ').ToLowerInvariant(), f.Status == "OK" ? muted : mark);
                    }
                }
            }

            GUILayout.Space(8);
            GUILayout.Label("Extract into", heading);
            using (new GUILayout.HorizontalScope())
            {
                targetFolder = EditorGUILayout.TextField(targetFolder);
                if (GUILayout.Button("Choose…", button, GUILayout.Width(90)))
                {
                    var p = EditorUtility.OpenFolderPanel("Extract into which Assets folder?", Path.GetFullPath("Assets"), "");
                    if (!string.IsNullOrEmpty(p))
                    {
                        var rel = ToProjectPath(p);
                        if (rel == null) EditorUtility.DisplayDialog("RBI Crate", "Pick a folder inside this project's Assets folder.", "OK");
                        else targetFolder = rel;
                    }
                }
            }
            replaceExisting = GUILayout.Toggle(replaceExisting, " Replace files that already exist (off: keep yours and skip those)");
            if (!report.Verified)
            {
                GUILayout.Space(6);
                var warn = new GUIStyle(body);
                warn.normal.textColor = Thunder;
                warn.wordWrap = true;
                GUILayout.Label("This crate failed verification. Its files may have been changed after it was sealed. Untracked and unsafe entries are never extracted.", warn);
                overrideTamper = GUILayout.Toggle(overrideTamper, " Extract anyway: I trust where this crate came from");
            }
            GUILayout.Space(6);
            using (new GUILayout.HorizontalScope())
            {
                GUILayout.FlexibleSpace();
                int count = picked.Count(kv => kv.Value);
                GUI.enabled = report.Manifest != null && count > 0 && (report.Verified || overrideTamper);
                if (GUILayout.Button("Extract " + count + " file(s)", report.Verified ? primaryButton : dangerButton, GUILayout.Width(170), GUILayout.Height(28))) Extract();
                GUI.enabled = true;
            }
            if (!string.IsNullOrEmpty(unpackMessage)) GUILayout.Label(unpackMessage, muted);
        }

        void PackTab()
        {
            GUILayout.Label("Assets to pack", heading);
            GUILayout.Label("Select folders or assets in the Project window. Each asset's .meta file goes in with it, so GUIDs and references survive.", muted);
            using (new GUILayout.HorizontalScope())
            {
                if (GUILayout.Button("Use Project selection", button, GUILayout.Width(170))) UseSelection();
                if (GUILayout.Button("Clear", button, GUILayout.Width(70))) packAssets.Clear();
            }
            using (new GUILayout.VerticalScope(box))
            {
                if (packAssets.Count == 0) GUILayout.Label("Nothing selected yet.", muted);
                foreach (var a in packAssets.ToList())
                {
                    using (new GUILayout.HorizontalScope())
                    {
                        GUILayout.Label(AssetDatabase.IsValidFolder(a) ? folderIcon : fileIcon, GUILayout.Width(18), GUILayout.Height(18));
                        GUILayout.Label(a, body);
                        GUILayout.FlexibleSpace();
                        if (GUILayout.Button("Remove", button, GUILayout.Width(70))) packAssets.Remove(a);
                    }
                }
            }
            var files = CollectFiles(packAssets);
            GUILayout.Label(files.Count + " file(s) including .meta files", muted);

            GUILayout.Space(8);
            GUILayout.Label("Details", heading);
            packKind = EditorGUILayout.Popup("Kind", packKind, Kinds);
            packName = EditorGUILayout.TextField("Name", packName);
            GUILayout.Label("Description", body);
            packDescription = EditorGUILayout.TextArea(packDescription, GUILayout.MinHeight(48));
            packTags = EditorGUILayout.TextField("Tags (comma separated)", packTags);

            GUILayout.Space(10);
            using (new GUILayout.HorizontalScope())
            {
                GUILayout.FlexibleSpace();
                GUI.enabled = files.Count > 0;
                if (GUILayout.Button("Export .rbicrate…", primaryButton, GUILayout.Width(170), GUILayout.Height(28))) Pack(files);
                GUI.enabled = true;
            }
            if (!string.IsNullOrEmpty(packMessage))
            {
                var s = new GUIStyle(body);
                s.normal.textColor = packOk ? Clear : Thunder;
                s.wordWrap = true;
                GUILayout.Label(packMessage, s);
            }
        }

        void Banner(CrateFile.Report r)
        {
            var c = r.Verified ? (r.Legacy ? Sunset : Clear) : Storm;
            var rect = GUILayoutUtility.GetRect(10, 52, GUILayout.ExpandWidth(true));
            EditorGUI.DrawRect(rect, Color.Lerp(Night2, c, 0.16f));
            EditorGUI.DrawRect(new Rect(rect.x, rect.y, 5, rect.height), c);
            var big = new GUIStyle(heading) { fontSize = 16 };
            big.normal.textColor = c;
            GUI.Label(new Rect(rect.x + 16, rect.y + 6, rect.width - 20, 22), r.Verified ? (r.Legacy ? "VERIFIED · LEGACY CRATE" : "VERIFIED") : "TAMPERED", big);
            string detail = r.Verified
                ? r.Files.Count(f => f.Status == "OK") + " files match their SHA-256 · header and manifest check out"
                : r.Errors.Count + " problem(s) · " + (r.Errors.Count > 0 ? r.Errors[0] : "");
            GUI.Label(new Rect(rect.x + 16, rect.y + 28, rect.width - 20, 18), detail, muted);
        }

        // ------------------------------------------------------------------------------------------- actions

        void Verify()
        {
            unpackMessage = "";
            overrideTamper = false;
            picked.Clear();
            if (string.IsNullOrEmpty(cratePath) || !File.Exists(cratePath)) { report = null; unpackMessage = "No such file."; return; }
            try
            {
                report = CrateFile.Verify(cratePath);
                foreach (var f in report.Files) picked[f.Path] = f.Listed && f.Status != "MISSING_ENTRY";
            }
            catch (Exception e)
            {
                report = null;
                unpackMessage = "Couldn't read the crate: " + e.Message;
            }
            Repaint();
        }

        void Extract()
        {
            var full = ProjectFolderToFull(targetFolder);
            if (full == null)
            {
                EditorUtility.DisplayDialog("RBI Crate", "Extract into a folder inside Assets (for example Assets/Imported).", "OK");
                return;
            }
            var chosen = picked.Where(kv => kv.Value).Select(kv => kv.Key).ToList();
            try
            {
                var result = CrateFile.Extract(cratePath, report, chosen, full, overrideTamper, replaceExisting);
                AssetDatabase.Refresh();
                unpackMessage = "Extracted " + result.Written + " file(s) into " + targetFolder + "."
                                + (result.Kept.Count > 0 ? " Kept " + result.Kept.Count + " that already existed (tick Replace to overwrite them)." : "")
                                + (result.Refused.Count > 0 ? " Refused " + result.Refused.Count + ": " + string.Join(", ", result.Refused.Take(4)) : "");
            }
            catch (Exception e)
            {
                unpackMessage = "Extraction stopped: " + e.Message;
            }
        }

        void UseSelection()
        {
            foreach (var p in SelectedAssetPaths())
            {
                if (!p.StartsWith("Assets", StringComparison.Ordinal) || p.EndsWith(".rbicrate", StringComparison.OrdinalIgnoreCase)) continue;
                if (!packAssets.Contains(p)) packAssets.Add(p);
            }
            if (string.IsNullOrEmpty(packName) && packAssets.Count > 0) packName = Path.GetFileNameWithoutExtension(packAssets[0]);
            Repaint();
        }

        /// <summary>Crate path (files/...) to file on disk for the chosen assets, with .meta files.</summary>
        static SortedDictionary<string, string> CollectFiles(List<string> assets)
        {
            var map = new SortedDictionary<string, string>(StringComparer.Ordinal);
            foreach (var asset in assets)
            {
                var full = Path.GetFullPath(asset);
                var parent = Path.GetDirectoryName(full);
                var list = new List<string>();
                if (Directory.Exists(full))
                {
                    list.AddRange(Directory.GetFiles(full, "*", SearchOption.AllDirectories));
                }
                else if (File.Exists(full))
                {
                    list.Add(full);
                }
                if (File.Exists(full + ".meta")) list.Add(full + ".meta");
                foreach (var f in list)
                {
                    var name = Path.GetFileName(f);
                    if (name == ".DS_Store" || name == "Thumbs.db" || name.EndsWith(".rbicrate.tmp", StringComparison.Ordinal)) continue;
                    if (f.EndsWith(".meta", StringComparison.Ordinal) && !File.Exists(f.Substring(0, f.Length - 5)) && !Directory.Exists(f.Substring(0, f.Length - 5))) continue;
                    var rel = f.Substring(parent.Length + 1).Replace('\\', '/');
                    map["files/" + rel] = f;
                }
            }
            return map;
        }

        void Pack(SortedDictionary<string, string> files)
        {
            var defaultName = string.IsNullOrEmpty(packName) ? "bundle" : packName;
            var output = EditorUtility.SaveFilePanel("Export RBI crate", "", defaultName + ".rbicrate", "rbicrate");
            if (string.IsNullOrEmpty(output)) return;
            try
            {
                EditorUtility.DisplayProgressBar("RBI Crate", "Hashing and packing…", 0.3f);
                var tags = packTags.Split(',').Select(t => t.Trim()).Where(t => t.Length > 0).Distinct().ToList();
                var meta = new Dictionary<string, object> { { "unityVersion", Application.unityVersion } };
                int count = CrateFile.Pack(output, Kinds[packKind], defaultName, packDescription, tags, meta, files);
                packOk = true;
                packMessage = "Packed and verified " + count + " file(s) into " + output;
                EditorUtility.RevealInFinder(output);
            }
            catch (Exception e)
            {
                packOk = false;
                packMessage = "Packing failed: " + e.Message;
            }
            finally
            {
                EditorUtility.ClearProgressBar();
            }
        }

        // ------------------------------------------------------------------------------------------- helpers

        static string ToProjectPath(string full)
        {
            var assets = Path.GetFullPath("Assets").Replace('\\', '/').TrimEnd('/');
            var f = Path.GetFullPath(full).Replace('\\', '/').TrimEnd('/');
            if (f == assets) return "Assets";
            if (f.StartsWith(assets + "/", StringComparison.Ordinal)) return "Assets" + f.Substring(assets.Length);
            return null;
        }

        static string ProjectFolderToFull(string projectPath)
        {
            if (string.IsNullOrEmpty(projectPath)) return null;
            var p = projectPath.Replace('\\', '/').TrimEnd('/');
            if (p != "Assets" && !p.StartsWith("Assets/", StringComparison.Ordinal)) return null;
            if (p.Split('/').Any(s => s == ".." || s == ".")) return null;
            return Path.GetFullPath(p);
        }

        static string Human(long bytes)
        {
            if (bytes < 1024) return bytes + " B";
            string[] u = { "KB", "MB", "GB" };
            double v = bytes;
            int i = -1;
            while (v >= 1024 && i < u.Length - 1) { v /= 1024; i++; }
            return v.ToString(v >= 100 ? "0" : "0.0", CultureInfo.InvariantCulture) + " " + u[i];
        }

        static Color Hex(int rgb)
        {
            return new Color(((rgb >> 16) & 0xff) / 255f, ((rgb >> 8) & 0xff) / 255f, (rgb & 0xff) / 255f, 1f);
        }

        static Texture2D Tex(Color c)
        {
            var t = new Texture2D(1, 1) { hideFlags = HideFlags.HideAndDontSave };
            t.SetPixel(0, 0, c);
            t.Apply();
            return t;
        }

        void Styles()
        {
            if (title != null && night2Tex != null) return;
            night2Tex = Tex(Night2);
            night3Tex = Tex(Night3);
            bloomTex = Tex(Bloom0);
            stormTex = Tex(Storm);
            title = new GUIStyle(EditorStyles.boldLabel) { fontSize = 18 };
            title.normal.textColor = Bloom1;
            heading = new GUIStyle(EditorStyles.boldLabel) { fontSize = 12 };
            heading.normal.textColor = Bloom1;
            body = new GUIStyle(EditorStyles.label);
            body.normal.textColor = Petal2;
            muted = new GUIStyle(EditorStyles.label) { wordWrap = true };
            muted.normal.textColor = Petal1;
            button = new GUIStyle(EditorStyles.miniButton) { fixedHeight = 22 };
            button.normal.background = night2Tex;
            button.hover.background = night3Tex;
            button.active.background = night3Tex;
            button.normal.textColor = Petal2;
            button.hover.textColor = Petal2;
            primaryButton = new GUIStyle(button) { fontStyle = FontStyle.Bold };
            primaryButton.normal.background = bloomTex;
            primaryButton.hover.background = bloomTex;
            primaryButton.normal.textColor = Night0;
            primaryButton.hover.textColor = Night0;
            dangerButton = new GUIStyle(primaryButton);
            dangerButton.normal.background = stormTex;
            dangerButton.hover.background = stormTex;
            tabStyle = new GUIStyle(EditorStyles.label) { alignment = TextAnchor.MiddleCenter, fixedHeight = 26 };
            tabStyle.normal.textColor = Petal1;
            tabStyle.hover.textColor = Petal2;
            tabOn = new GUIStyle(tabStyle) { fontStyle = FontStyle.Bold };
            tabOn.normal.background = night3Tex;
            tabOn.normal.textColor = Bloom1;
            box = new GUIStyle(EditorStyles.helpBox) { padding = new RectOffset(10, 10, 8, 8) };
            box.normal.background = night2Tex;
            okIcon = EditorGUIUtility.IconContent("TestPassed");
            badIcon = EditorGUIUtility.IconContent("TestFailed");
            warnIcon = EditorGUIUtility.IconContent("console.warnicon.sml");
            folderIcon = EditorGUIUtility.IconContent("Folder Icon");
            fileIcon = EditorGUIUtility.IconContent("DefaultAsset Icon");
        }

        void OnDisable()
        {
            foreach (var t in new[] { night2Tex, night3Tex, bloomTex, stormTex }) if (t != null) DestroyImmediate(t);
        }
    }

#endif

    /// <summary>Reading, verifying, extracting and writing .rbicrate files (spec v1.0). Needs nothing from Unity.</summary>
    public static class CrateFile
    {
        public const string MediaType = "application/x-rbicrate";
        public const string LegacyMediaType = "application/vnd.rbi.crate";
        const long MaxTotalBytes = 16L << 30;
        const int MaxEntries = 200000;

        public sealed class FileResult
        {
            public string Path;
            public string Status; // OK, HASH_MISMATCH, SIZE_MISMATCH, MISSING_ENTRY, UNTRACKED_ENTRY, UNSAFE_PATH
            public bool Listed;
            public long Size;
            public string Sha256;
        }

        public sealed class Report
        {
            public Dictionary<string, object> Manifest;
            public bool Legacy;
            public string Name, Kind, Description, Created, CreatedBy;
            public readonly List<string> Errors = new List<string>();
            public readonly List<FileResult> Files = new List<FileResult>();
            public bool Verified { get { return Errors.Count == 0; } }
        }

        public sealed class ExtractResult
        {
            public int Written;
            public readonly List<string> Refused = new List<string>();
            public readonly List<string> Kept = new List<string>();
        }

        // ------------------------------------------------------------------------------------------- verify

        public static Report Verify(string path)
        {
            var r = new Report();
            // header problems wait until we know whether this is an unsigned crate from rbi 2.1, which has no header
            var header = new List<string>();
            CheckHeader(path, r, header);
            using (var fs = File.OpenRead(path))
            using (var zip = new ZipArchive(fs, ZipArchiveMode.Read, false, new UTF8Encoding(false)))
            {
                if (zip.Entries.Count > MaxEntries) { r.Errors.Add("more than " + MaxEntries + " entries"); return r; }
                var byName = new Dictionary<string, ZipArchiveEntry>(StringComparer.Ordinal);
                foreach (var e in zip.Entries)
                {
                    if (byName.ContainsKey(e.FullName)) r.Errors.Add("Entry name appears twice: " + e.FullName);
                    else byName[e.FullName] = e;
                }
                if ((zip.Entries.Count == 0 || zip.Entries[0].FullName != "mimetype") && header.Count == 0) header.Add("mimetype is not the first entry");
                bool unsigned = !byName.ContainsKey("mimetype");

                ZipArchiveEntry me;
                if (!byName.TryGetValue("rbi-crate.json", out me)) { r.Errors.InsertRange(0, header); r.Errors.Add("No rbi-crate.json"); return r; }
                byte[] raw;
                using (var s = me.Open()) raw = ReadAll(s, 32 << 20);
                if (raw.Length >= 3 && raw[0] == 0xEF && raw[1] == 0xBB && raw[2] == 0xBF) { r.Errors.InsertRange(0, header); r.Errors.Add("rbi-crate.json starts with a byte order mark"); return r; }
                object root;
                try { root = MiniJson.Parse(new UTF8Encoding(false, true).GetString(raw)); }
                catch (Exception ex) { r.Errors.InsertRange(0, header); r.Errors.Add("rbi-crate.json is not valid JSON: " + ex.Message); return r; }
                var m = root as Dictionary<string, object>;
                if (m == null) { r.Errors.InsertRange(0, header); r.Errors.Add("rbi-crate.json is not an object"); return r; }
                if (!r.Legacy && unsigned && "rbi-crate".Equals(m.ContainsKey("format") ? m["format"] : null))
                {
                    r.Legacy = true;   // rbi 2.1 and earlier made crates without a mimetype entry
                    header.Clear();
                }
                r.Errors.InsertRange(0, header);

                var listed = new Dictionary<string, KeyValuePair<long, string>>(StringComparer.Ordinal);
                if (r.Legacy) ReadLegacy(m, r, listed, byName); else ReadManifest(m, r, listed);
                if (r.Manifest == null) return r;

                long declared = listed.Values.Sum(v => v.Key);
                if (declared > MaxTotalBytes) { r.Errors.Add("the manifest declares more than 16 GB"); return r; }

                foreach (var kv in listed)
                {
                    var fr = new FileResult { Path = kv.Key, Listed = true, Size = kv.Value.Key };
                    ZipArchiveEntry z;
                    if (!byName.TryGetValue(kv.Key, out z) || kv.Key.EndsWith("/"))
                    {
                        fr.Status = "MISSING_ENTRY";
                        r.Errors.Add("Listed file is missing: " + kv.Key);
                    }
                    else
                    {
                        long size;
                        bool tooLong;
                        string sha = Hash(z, kv.Value.Key, out size, out tooLong);
                        if (tooLong || size != kv.Value.Key) { fr.Status = "SIZE_MISMATCH"; r.Errors.Add("Size does not match: " + kv.Key); }
                        else if (sha != kv.Value.Value) { fr.Status = "HASH_MISMATCH"; fr.Sha256 = sha; r.Errors.Add("SHA-256 does not match: " + kv.Key); }
                        else { fr.Status = "OK"; fr.Sha256 = sha; }
                    }
                    r.Files.Add(fr);
                }
                foreach (var e in zip.Entries)
                {
                    var n = e.FullName;
                    if (n == "mimetype" || n == "rbi-crate.json" || listed.ContainsKey(n)) continue;
                    if (HasTraversal(n))
                    {
                        r.Errors.Add("Unsafe path: " + n);
                        r.Files.Add(new FileResult { Path = n, Status = "UNSAFE_PATH" });
                    }
                    else if (n.EndsWith("/"))
                    {
                        if (!n.StartsWith("files/", StringComparison.Ordinal)) r.Errors.Add("Entry outside files/: " + n);
                    }
                    else if (!n.StartsWith("files/", StringComparison.Ordinal))
                    {
                        r.Errors.Add("Entry outside files/: " + n);
                    }
                    else
                    {
                        r.Errors.Add("File is not listed in the manifest: " + n);
                        r.Files.Add(new FileResult { Path = n, Status = "UNTRACKED_ENTRY", Size = e.Length });
                    }
                }
            }
            return r;
        }

        static void CheckHeader(string path, Report r, List<string> errors)
        {
            var head = new byte[64];
            int n;
            using (var fs = File.OpenRead(path)) n = fs.Read(head, 0, head.Length);
            if (n < 30 || head[0] != 'P' || head[1] != 'K' || head[2] != 3 || head[3] != 4) { errors.Add("The file does not start with a ZIP local file header"); return; }
            int method = head[8] | (head[9] << 8);
            int nameLen = head[26] | (head[27] << 8);
            int extraLen = head[28] | (head[29] << 8);
            string name = n >= 30 + nameLen ? Encoding.ASCII.GetString(head, 30, nameLen) : "";
            if (name != "mimetype") { errors.Add("The first entry is \"" + name + "\", not mimetype"); return; }
            if (method != 0) errors.Add("mimetype is compressed (must be STORED)");
            if (extraLen != 0) errors.Add("mimetype header has extra field bytes");
            int start = 30 + nameLen + extraLen;
            string legacy = start + LegacyMediaType.Length <= n ? Encoding.ASCII.GetString(head, start, LegacyMediaType.Length) : "";
            if (method == 0 && extraLen == 0 && legacy == LegacyMediaType) { r.Legacy = true; return; }
            string content = start + MediaType.Length <= n ? Encoding.ASCII.GetString(head, start, MediaType.Length) : "";
            long size = head[22] | (head[23] << 8) | (head[24] << 16) | ((long)head[25] << 24);
            if (content != MediaType || size != MediaType.Length) errors.Add("mimetype does not say " + MediaType);
        }

        static readonly string[] TopLevel = { "specVersion", "kind", "id", "name", "description", "created", "modified", "createdBy", "tags", "meta", "entries" };

        static void ReadManifest(Dictionary<string, object> m, Report r, Dictionary<string, KeyValuePair<long, string>> listed)
        {
            int before = r.Errors.Count;
            foreach (var k in m.Keys) if (Array.IndexOf(TopLevel, k) < 0) r.Errors.Add("rbi-crate.json: unknown field \"" + k + "\"");
            foreach (var k in new[] { "specVersion", "kind", "id", "name", "created", "entries" }) if (!m.ContainsKey(k)) r.Errors.Add("rbi-crate.json: missing " + k);
            if (m.ContainsKey("specVersion") && !"1.0".Equals(m["specVersion"])) r.Errors.Add("rbi-crate.json: specVersion must be \"1.0\"");
            var kind = m.ContainsKey("kind") ? m["kind"] as string : null;
            if (kind != null && Array.IndexOf(RbiKinds, kind) < 0) r.Errors.Add("rbi-crate.json: unknown kind " + kind);
            var entries = m.ContainsKey("entries") ? m["entries"] as List<object> : null;
            if (entries == null) { if (m.ContainsKey("entries")) r.Errors.Add("rbi-crate.json: entries must be an array"); }
            else
            {
                foreach (var o in entries)
                {
                    var e = o as Dictionary<string, object>;
                    string p = e != null && e.ContainsKey("path") ? e["path"] as string : null;
                    string sha = e != null && e.ContainsKey("sha256") ? e["sha256"] as string : null;
                    object size = e != null && e.ContainsKey("size") ? e["size"] : null;
                    if (p == null || sha == null || !(size is long)) { r.Errors.Add("rbi-crate.json: an entry lacks path, size or sha256"); continue; }
                    string why = PathProblem(p);
                    if (why != null) { r.Errors.Add("rbi-crate.json: unsafe path " + p + " (" + why + ")"); continue; }
                    if (sha.Length != 64 || sha.Any(c => !((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')))) { r.Errors.Add("rbi-crate.json: bad sha256 for " + p); continue; }
                    if ((long)size < 0) { r.Errors.Add("rbi-crate.json: negative size for " + p); continue; }
                    if (listed.ContainsKey(p)) { r.Errors.Add("rbi-crate.json: path listed twice: " + p); continue; }
                    listed[p] = new KeyValuePair<long, string>((long)size, sha);
                }
            }
            if (r.Errors.Count != before && entries == null) return;
            r.Manifest = m;
            r.Name = m.ContainsKey("name") ? m["name"] as string : "(no name)";
            r.Kind = kind ?? "generic";
            r.Description = m.ContainsKey("description") ? m["description"] as string : null;
            r.Created = m.ContainsKey("created") ? m["created"] as string : "?";
            var by = m.ContainsKey("createdBy") ? m["createdBy"] as Dictionary<string, object> : null;
            if (by != null && by.ContainsKey("tool")) r.CreatedBy = by["tool"] + (by.ContainsKey("version") ? " " + by["version"] : "");
        }

        static readonly string[] RbiKinds = { "generic", "quill-doc", "project-archive", "mc-backup", "rice-pack", "vrc-bundle" };

        // rbi's earlier format 2, and the unsigned crates of rbi 2.1 (which can leave sizes out: the ZIP's size is used)
        static void ReadLegacy(Dictionary<string, object> m, Report r, Dictionary<string, KeyValuePair<long, string>> listed,
                               Dictionary<string, ZipArchiveEntry> byName)
        {
            if (!"rbi-crate".Equals(m.ContainsKey("format") ? m["format"] : null)) { r.Errors.Add("Not an rbi crate manifest"); return; }
            var files = m.ContainsKey("files") ? m["files"] as List<object> : null;
            if (files != null)
            {
                foreach (var o in files)
                {
                    var f = o as Dictionary<string, object>;
                    string p = f != null && f.ContainsKey("path") ? f["path"] as string : null;
                    string sha = f != null && f.ContainsKey("sha256") ? f["sha256"] as string : null;
                    if (p == null || sha == null) { r.Errors.Add("A legacy files[] item is incomplete"); continue; }
                    var cp = "files/" + p;
                    if (PathProblem(cp) != null) { if (!byName.ContainsKey(cp)) r.Errors.Add("Unsafe path in manifest: " + p); continue; }
                    ZipArchiveEntry ze;
                    long size = f.ContainsKey("bytes") && f["bytes"] is long ? (long)f["bytes"] : (byName.TryGetValue(cp, out ze) ? ze.Length : 0);
                    if (listed.ContainsKey(cp)) { r.Errors.Add("rbi-crate.json: path listed twice: " + p); continue; }
                    listed[cp] = new KeyValuePair<long, string>(size, sha.ToLowerInvariant());
                }
            }
            r.Manifest = m;
            r.Name = m.ContainsKey("label") ? m["label"] as string : "Unlabelled crate";
            r.Kind = "project-archive (legacy rbi crate)";
            r.Created = m.ContainsKey("packedAt") ? m["packedAt"] as string : "?";
            r.CreatedBy = m.ContainsKey("packedBy") ? m["packedBy"] as string : "rbi";
        }

        static string Hash(ZipArchiveEntry z, long expected, out long size, out bool tooLong)
        {
            size = 0;
            tooLong = false;
            using (var sha = SHA256.Create())
            using (var s = z.Open())
            {
                var buf = new byte[65536];
                int n;
                while ((n = s.Read(buf, 0, buf.Length)) > 0)
                {
                    size += n;
                    if (size > expected) { tooLong = true; break; }
                    sha.TransformBlock(buf, 0, n, null, 0);
                }
                sha.TransformFinalBlock(new byte[0], 0, 0);
                return ToHex(sha.Hash);
            }
        }

        // ------------------------------------------------------------------------------------------- extract

        public static ExtractResult Extract(string cratePath, Report report, List<string> paths, string targetFull, bool allowTampered)
        {
            return Extract(cratePath, report, paths, targetFull, allowTampered, false);
        }

        /// <param name="overwrite">replace files that already exist; when false they are kept and listed in Kept</param>
        public static ExtractResult Extract(string cratePath, Report report, List<string> paths, string targetFull, bool allowTampered, bool overwrite)
        {
            if (report == null || report.Manifest == null) throw new InvalidOperationException("the crate has no valid manifest");
            if (!report.Verified && !allowTampered) throw new InvalidOperationException("the crate failed verification");
            var result = new ExtractResult();
            Directory.CreateDirectory(targetFull);
            var root = Path.GetFullPath(targetFull).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar) + Path.DirectorySeparatorChar;
            var status = new Dictionary<string, FileResult>(StringComparer.Ordinal);
            foreach (var f in report.Files) if (!status.ContainsKey(f.Path)) status[f.Path] = f;
            bool windows = Environment.OSVersion.Platform == PlatformID.Win32NT;
            // Windows and macOS disks ignore case: README.txt and Readme.txt are one file there
            var writtenHere = new HashSet<string>(windows || Application.platform == RuntimePlatform.OSXEditor
                ? StringComparer.OrdinalIgnoreCase : StringComparer.Ordinal);
            using (var fs = File.OpenRead(cratePath))
            using (var zip = new ZipArchive(fs, ZipArchiveMode.Read, false, new UTF8Encoding(false)))
            {
                foreach (var p in paths)
                {
                    FileResult fr;
                    if (!status.TryGetValue(p, out fr) || !fr.Listed) { result.Refused.Add(p + " (not listed)"); continue; }
                    if (PathProblem(p) != null) { result.Refused.Add(p + " (unsafe path)"); continue; }
                    if (fr.Status != "OK" && !allowTampered) { result.Refused.Add(p + " (" + fr.Status + ")"); continue; }
                    string winWhy = windows ? WindowsProblem(p) : null;
                    if (winWhy != null) { result.Refused.Add(p + " (" + winWhy + ")"); continue; }
                    var rel = p.Substring("files/".Length).Replace('/', Path.DirectorySeparatorChar);
                    string outPath;
                    try { outPath = Path.GetFullPath(Path.Combine(root, rel)); }
                    catch (Exception) { result.Refused.Add(p + " (not a valid file name on this system)"); continue; }
                    if (!outPath.StartsWith(root, StringComparison.Ordinal)) { result.Refused.Add(p + " (would land outside the folder)"); continue; }
                    if (writtenHere.Contains(outPath)) { result.Refused.Add(p + " (another file in this crate has the same name here, differing only in case)"); continue; }
                    if (File.Exists(outPath) && !overwrite) { result.Kept.Add(p); continue; }
                    var entry = zip.GetEntry(p);
                    if (entry == null) { result.Refused.Add(p + " (missing)"); continue; }
                    var tmp = outPath + ".rbipart";
                    try
                    {
                        Directory.CreateDirectory(Path.GetDirectoryName(outPath));
                        string sha;
                        long size = 0;
                        long cap = allowTampered ? MaxTotalBytes : fr.Size;
                        using (var hasher = SHA256.Create())
                        using (var src = entry.Open())
                        using (var dst = File.Create(tmp))
                        {
                            var buf = new byte[65536];
                            int n;
                            while ((n = src.Read(buf, 0, buf.Length)) > 0)
                            {
                                size += n;
                                if (size > cap) break;
                                hasher.TransformBlock(buf, 0, n, null, 0);
                                dst.Write(buf, 0, n);
                            }
                            hasher.TransformFinalBlock(new byte[0], 0, 0);
                            sha = ToHex(hasher.Hash);
                        }
                        if (!allowTampered && (size != fr.Size || sha != fr.Sha256)) { result.Refused.Add(p + " (changed since it was verified)"); continue; }
                        if (File.Exists(outPath)) File.Delete(outPath);
                        File.Move(tmp, outPath);
                        writtenHere.Add(outPath);
                        result.Written++;
                    }
                    catch (IOException e)
                    {
                        result.Refused.Add(p + " (" + e.Message + ")");
                    }
                    catch (UnauthorizedAccessException e)
                    {
                        result.Refused.Add(p + " (" + e.Message + ")");
                    }
                    finally
                    {
                        if (File.Exists(tmp)) File.Delete(tmp);
                    }
                }
            }
            return result;
        }

        // ------------------------------------------------------------------------------------------- pack

        /// <summary>Writes a crate atomically (to OUT.tmp, verified, then moved) and returns the file count.</summary>
        public static int Pack(string output, string kind, string name, string description, List<string> tags,
                               Dictionary<string, object> meta, SortedDictionary<string, string> files)
        {
            if (files.Count == 0) throw new InvalidOperationException("nothing to pack");
            if (files.Count > 65000) throw new InvalidOperationException("too many files for this tool (65,000 at most)");
            var entries = new List<object>();
            foreach (var kv in files)
            {
                if (PathProblem(kv.Key) != null) throw new InvalidOperationException("unsafe name " + kv.Key);
                var info = new FileInfo(kv.Value);
                if (info.Length > 0xFFFFFFFFL) throw new InvalidOperationException(kv.Key + " is over 4 GB, too big for this tool");
                string sha;
                using (var s = File.OpenRead(kv.Value))
                using (var h = SHA256.Create()) sha = ToHex(h.ComputeHash(s));
                var e = new Dictionary<string, object>
                {
                    { "path", kv.Key }, { "size", info.Length }, { "sha256", sha },
                    { "mtime", info.LastWriteTimeUtc.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", CultureInfo.InvariantCulture) }
                };
                entries.Add(e);
            }
            var manifest = new Dictionary<string, object>
            {
                { "specVersion", "1.0" }, { "kind", kind }, { "id", Guid.NewGuid().ToString() }, { "name", name }
            };
            if (!string.IsNullOrEmpty(description)) manifest["description"] = description;
            manifest["created"] = DateTime.UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", CultureInfo.InvariantCulture);
            manifest["createdBy"] = new Dictionary<string, object> { { "tool", "RBI Crate Unity tool" }, { "version", "1.0.0" } };
            if (tags != null && tags.Count > 0) manifest["tags"] = tags.Cast<object>().ToList();
            if (meta != null && meta.Count > 0) manifest["meta"] = meta;
            manifest["entries"] = entries;
            var manifestBytes = new UTF8Encoding(false).GetBytes(MiniJson.Serialize(manifest) + "\n");

            var tmp = output + ".tmp";
            if (File.Exists(tmp)) File.Delete(tmp);
            try
            {
                using (var fs = new FileStream(tmp, FileMode.CreateNew, FileAccess.ReadWrite))
                {
                    var w = new ZipWriter(fs);
                    w.AddStored("mimetype", Encoding.ASCII.GetBytes(MediaType), false);
                    w.AddDeflated("rbi-crate.json", new MemoryStream(manifestBytes), DateTime.UtcNow);
                    foreach (var kv in files)
                    {
                        using (var src = File.OpenRead(kv.Value)) w.AddDeflated(kv.Key, src, File.GetLastWriteTime(kv.Value));
                    }
                    w.Finish("RBI crate (.rbicrate v1.0): https://edx-x11.github.io/rbicrate/");
                    fs.Flush(true);
                }
                var check = Verify(tmp);
                if (!check.Verified) throw new InvalidOperationException("the new crate failed its own check: " + string.Join("; ", check.Errors.Take(3)));
                if (File.Exists(output))
                {
                    try { File.Replace(tmp, output, null); }
                    catch (PlatformNotSupportedException) { File.Delete(output); File.Move(tmp, output); }
                }
                else File.Move(tmp, output);
            }
            finally
            {
                if (File.Exists(tmp)) File.Delete(tmp);
            }
            return files.Count;
        }

        /// <summary>A minimal ZIP writer: STORED or DEFLATED entries, no extra fields, no ZIP64.</summary>
        sealed class ZipWriter
        {
            readonly FileStream fs;
            readonly MemoryStream central = new MemoryStream();
            int count;

            public ZipWriter(FileStream fs) { this.fs = fs; }

            public void AddStored(string name, byte[] data, bool utf8Flag)
            {
                uint crc = Crc32.Compute(data, 0, data.Length, 0);
                long offset = fs.Position;
                var nameBytes = Encoding.UTF8.GetBytes(name);
                ushort flags = (ushort)(utf8Flag ? 0x0800 : 0);
                // the mimetype keeps a fixed 1980 time so it never needs an extended-time extra field
                WriteLocal(nameBytes, flags, 0, 0x0000, 0x0021, crc, (uint)data.Length, (uint)data.Length);
                fs.Write(data, 0, data.Length);
                AddCentral(nameBytes, flags, 0, 0x0000, 0x0021, crc, (uint)data.Length, (uint)data.Length, offset);
            }

            public void AddDeflated(string name, Stream src, DateTime time)
            {
                long offset = fs.Position;
                var nameBytes = Encoding.UTF8.GetBytes(name);
                ushort dosTime, dosDate;
                Dos(time, out dosTime, out dosDate);
                WriteLocal(nameBytes, 0x0800, 8, dosTime, dosDate, 0, 0, 0);
                long dataStart = fs.Position;
                uint crc = 0;
                long size = 0;
                using (var deflate = new DeflateStream(fs, System.IO.Compression.CompressionLevel.Optimal, true))
                {
                    var buf = new byte[65536];
                    int n;
                    while ((n = src.Read(buf, 0, buf.Length)) > 0)
                    {
                        crc = Crc32.Compute(buf, 0, n, crc);
                        size += n;
                        deflate.Write(buf, 0, n);
                    }
                }
                long end = fs.Position;
                long csize = end - dataStart;
                if (size > 0xFFFFFFFFL || csize > 0xFFFFFFFFL || offset > 0xFFFFFFFFL) throw new InvalidOperationException("crate over 4 GB: use the RBI Crate desktop app");
                fs.Position = offset + 14;
                WriteU32(fs, crc);
                WriteU32(fs, (uint)csize);
                WriteU32(fs, (uint)size);
                fs.Position = end;
                AddCentral(nameBytes, 0x0800, 8, dosTime, dosDate, crc, (uint)csize, (uint)size, offset);
            }

            void WriteLocal(byte[] name, ushort flags, ushort method, ushort time, ushort date, uint crc, uint csize, uint size)
            {
                WriteU32(fs, 0x04034b50);
                WriteU16(fs, 20);
                WriteU16(fs, flags);
                WriteU16(fs, method);
                WriteU16(fs, time);
                WriteU16(fs, date);
                WriteU32(fs, crc);
                WriteU32(fs, csize);
                WriteU32(fs, size);
                WriteU16(fs, (ushort)name.Length);
                WriteU16(fs, 0); // no extra field
                fs.Write(name, 0, name.Length);
            }

            void AddCentral(byte[] name, ushort flags, ushort method, ushort time, ushort date, uint crc, uint csize, uint size, long offset)
            {
                WriteU32(central, 0x02014b50);
                WriteU16(central, 20);
                WriteU16(central, 20);
                WriteU16(central, flags);
                WriteU16(central, method);
                WriteU16(central, time);
                WriteU16(central, date);
                WriteU32(central, crc);
                WriteU32(central, csize);
                WriteU32(central, size);
                WriteU16(central, (ushort)name.Length);
                WriteU16(central, 0);
                WriteU16(central, 0);
                WriteU16(central, 0);
                WriteU16(central, 0);
                WriteU32(central, 0);
                WriteU32(central, (uint)offset);
                central.Write(name, 0, name.Length);
                count++;
            }

            public void Finish(string comment)
            {
                long cdOffset = fs.Position;
                central.Position = 0;
                central.CopyTo(fs);
                long cdSize = fs.Position - cdOffset;
                var c = Encoding.UTF8.GetBytes(comment);
                WriteU32(fs, 0x06054b50);
                WriteU16(fs, 0);
                WriteU16(fs, 0);
                WriteU16(fs, (ushort)count);
                WriteU16(fs, (ushort)count);
                WriteU32(fs, (uint)cdSize);
                WriteU32(fs, (uint)cdOffset);
                WriteU16(fs, (ushort)c.Length);
                fs.Write(c, 0, c.Length);
            }

            static void Dos(DateTime t, out ushort time, out ushort date)
            {
                if (t.Year < 1980) t = new DateTime(1980, 1, 1);
                if (t.Year > 2107) t = new DateTime(2107, 12, 31);
                time = (ushort)((t.Hour << 11) | (t.Minute << 5) | (t.Second / 2));
                date = (ushort)(((t.Year - 1980) << 9) | (t.Month << 5) | t.Day);
            }

            static void WriteU16(Stream s, ushort v) { s.WriteByte((byte)v); s.WriteByte((byte)(v >> 8)); }
            static void WriteU32(Stream s, uint v) { s.WriteByte((byte)v); s.WriteByte((byte)(v >> 8)); s.WriteByte((byte)(v >> 16)); s.WriteByte((byte)(v >> 24)); }
        }

        static class Crc32
        {
            static readonly uint[] Table = MakeTable();

            static uint[] MakeTable()
            {
                var t = new uint[256];
                for (uint i = 0; i < 256; i++)
                {
                    uint c = i;
                    for (int k = 0; k < 8; k++) c = (c & 1) != 0 ? 0xEDB88320u ^ (c >> 1) : c >> 1;
                    t[i] = c;
                }
                return t;
            }

            public static uint Compute(byte[] data, int offset, int count, uint crc)
            {
                uint c = crc ^ 0xFFFFFFFFu;
                for (int i = offset; i < offset + count; i++) c = Table[(c ^ data[i]) & 0xff] ^ (c >> 8);
                return c ^ 0xFFFFFFFFu;
            }
        }

        // ------------------------------------------------------------------------------------------- small helpers

        public static string PathProblem(string p)
        {
            if (string.IsNullOrEmpty(p)) return "empty";
            if (p.IndexOf('\\') >= 0) return "backslash";
            if (p.StartsWith("/")) return "absolute path";
            if (p.Length >= 2 && p[1] == ':') return "drive letter";
            if (!p.StartsWith("files/", StringComparison.Ordinal) || p.Length == 6 || p.EndsWith("/")) return "not a file under files/";
            foreach (var seg in p.Split('/'))
            {
                if (seg.Length == 0) return "empty segment";
                if (seg == ".." || seg == ".") return "path traversal";
                if (seg.Length >= 2 && seg[1] == ':') return "drive letter";
            }
            if (p.Any(c => c < 0x20)) return "control character";
            return null;
        }

        static readonly string[] WindowsDevices = { "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5", "com6",
            "com7", "com8", "com9", "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9" };

        /// <summary>Why a crate path can't be a file on Windows (fine in a crate, legal on Linux and macOS), or null.</summary>
        public static string WindowsProblem(string p)
        {
            var rel = p.StartsWith("files/", StringComparison.Ordinal) ? p.Substring(6) : p;
            foreach (var seg in rel.Split('/'))
            {
                foreach (var c in seg) if ("<>:\"|?*".IndexOf(c) >= 0) return "the name has a character Windows doesn't allow (" + c + ")";
                if (seg.EndsWith(".") || seg.EndsWith(" ")) return "Windows doesn't allow a name that ends with a dot or a space";
                int dot = seg.IndexOf('.');
                var stem = (dot < 0 ? seg : seg.Substring(0, dot)).Trim().ToLowerInvariant();
                if (Array.IndexOf(WindowsDevices, stem) >= 0) return "\"" + seg + "\" is a reserved device name on Windows";
            }
            return null;
        }

        static bool HasTraversal(string n)
        {
            if (n.StartsWith("/") || n.IndexOf('\\') >= 0 || (n.Length >= 2 && n[1] == ':')) return true;
            return n.Split('/').Any(s => s == "..");
        }

        static byte[] ReadAll(Stream s, int max)
        {
            using (var ms = new MemoryStream())
            {
                var buf = new byte[8192];
                int n;
                while ((n = s.Read(buf, 0, buf.Length)) > 0)
                {
                    if (ms.Length + n > max) throw new InvalidOperationException("rbi-crate.json is too large");
                    ms.Write(buf, 0, n);
                }
                return ms.ToArray();
            }
        }

        static string ToHex(byte[] b)
        {
            var sb = new StringBuilder(b.Length * 2);
            foreach (var x in b) sb.Append(x.ToString("x2", CultureInfo.InvariantCulture));
            return sb.ToString();
        }
    }

    /// <summary>A small JSON reader and writer for manifests (Unity's JsonUtility can't do free-form objects).</summary>
    public static class MiniJson
    {
        public static object Parse(string s)
        {
            int i = 0;
            Ws(s, ref i);
            var v = Value(s, ref i, 0);
            Ws(s, ref i);
            if (i != s.Length) throw new FormatException("text after the JSON value at " + i);
            return v;
        }

        static void Ws(string s, ref int i) { while (i < s.Length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++; }

        static object Value(string s, ref int i, int depth)
        {
            if (depth > 256) throw new FormatException("nested too deeply");
            if (i >= s.Length) throw new FormatException("unexpected end");
            char c = s[i];
            if (c == '{')
            {
                var d = new Dictionary<string, object>(StringComparer.Ordinal);
                i++; Ws(s, ref i);
                if (i < s.Length && s[i] == '}') { i++; return d; }
                while (true)
                {
                    Ws(s, ref i);
                    if (i >= s.Length || s[i] != '"') throw new FormatException("expected a key at " + i);
                    var k = Str(s, ref i);
                    Ws(s, ref i);
                    if (i >= s.Length || s[i] != ':') throw new FormatException("expected ':' at " + i);
                    i++; Ws(s, ref i);
                    if (d.ContainsKey(k)) throw new FormatException("duplicate key " + k);
                    d[k] = Value(s, ref i, depth + 1);
                    Ws(s, ref i);
                    if (i < s.Length && s[i] == ',') { i++; continue; }
                    if (i < s.Length && s[i] == '}') { i++; return d; }
                    throw new FormatException("expected ',' or '}' at " + i);
                }
            }
            if (c == '[')
            {
                var l = new List<object>();
                i++; Ws(s, ref i);
                if (i < s.Length && s[i] == ']') { i++; return l; }
                while (true)
                {
                    Ws(s, ref i);
                    l.Add(Value(s, ref i, depth + 1));
                    Ws(s, ref i);
                    if (i < s.Length && s[i] == ',') { i++; continue; }
                    if (i < s.Length && s[i] == ']') { i++; return l; }
                    throw new FormatException("expected ',' or ']' at " + i);
                }
            }
            if (c == '"') return Str(s, ref i);
            if (string.CompareOrdinal(s, i, "true", 0, 4) == 0) { i += 4; return true; }
            if (string.CompareOrdinal(s, i, "false", 0, 5) == 0) { i += 5; return false; }
            if (string.CompareOrdinal(s, i, "null", 0, 4) == 0) { i += 4; return null; }
            int start = i;
            if (c == '-') i++;
            while (i < s.Length && "0123456789.eE+-".IndexOf(s[i]) >= 0) i++;
            var num = s.Substring(start, i - start);
            if (num.Length == 0) throw new FormatException("unexpected character at " + start);
            long lv;
            if (num.IndexOfAny(new[] { '.', 'e', 'E' }) < 0 && long.TryParse(num, NumberStyles.AllowLeadingSign, CultureInfo.InvariantCulture, out lv)) return lv;
            return double.Parse(num, NumberStyles.Float, CultureInfo.InvariantCulture);
        }

        static string Str(string s, ref int i)
        {
            var sb = new StringBuilder();
            i++;
            while (true)
            {
                if (i >= s.Length) throw new FormatException("unterminated string");
                char c = s[i++];
                if (c == '"') return sb.ToString();
                if (c < 0x20) throw new FormatException("control character in string");
                if (c != '\\') { sb.Append(c); continue; }
                if (i >= s.Length) throw new FormatException("bad escape");
                char e = s[i++];
                switch (e)
                {
                    case '"': sb.Append('"'); break;
                    case '\\': sb.Append('\\'); break;
                    case '/': sb.Append('/'); break;
                    case 'b': sb.Append('\b'); break;
                    case 'f': sb.Append('\f'); break;
                    case 'n': sb.Append('\n'); break;
                    case 'r': sb.Append('\r'); break;
                    case 't': sb.Append('\t'); break;
                    case 'u':
                        if (i + 4 > s.Length) throw new FormatException("bad \\u escape");
                        sb.Append((char)int.Parse(s.Substring(i, 4), NumberStyles.HexNumber, CultureInfo.InvariantCulture));
                        i += 4;
                        break;
                    default: throw new FormatException("bad escape \\" + e);
                }
            }
        }

        public static string Serialize(object v)
        {
            var sb = new StringBuilder();
            Write(sb, v, 0);
            return sb.ToString();
        }

        static void Write(StringBuilder sb, object v, int indent)
        {
            var d = v as Dictionary<string, object>;
            if (d != null)
            {
                if (d.Count == 0) { sb.Append("{}"); return; }
                sb.Append("{\n");
                int n = 0;
                foreach (var kv in d)
                {
                    sb.Append(' ', (indent + 1) * 2);
                    Quote(sb, kv.Key);
                    sb.Append(": ");
                    Write(sb, kv.Value, indent + 1);
                    if (++n < d.Count) sb.Append(',');
                    sb.Append('\n');
                }
                sb.Append(' ', indent * 2).Append('}');
                return;
            }
            var l = v as System.Collections.IList;
            if (l != null && !(v is string))
            {
                if (l.Count == 0) { sb.Append("[]"); return; }
                sb.Append("[\n");
                for (int i = 0; i < l.Count; i++)
                {
                    sb.Append(' ', (indent + 1) * 2);
                    Write(sb, l[i], indent + 1);
                    if (i < l.Count - 1) sb.Append(',');
                    sb.Append('\n');
                }
                sb.Append(' ', indent * 2).Append(']');
                return;
            }
            if (v == null) sb.Append("null");
            else if (v is string) Quote(sb, (string)v);
            else if (v is bool) sb.Append((bool)v ? "true" : "false");
            else if (v is long || v is int) sb.Append(Convert.ToInt64(v, CultureInfo.InvariantCulture).ToString(CultureInfo.InvariantCulture));
            else if (v is double || v is float) sb.Append(Convert.ToDouble(v, CultureInfo.InvariantCulture).ToString("R", CultureInfo.InvariantCulture));
            else Quote(sb, v.ToString());
        }

        static void Quote(StringBuilder sb, string s)
        {
            sb.Append('"');
            foreach (var c in s)
            {
                switch (c)
                {
                    case '"': sb.Append("\\\""); break;
                    case '\\': sb.Append("\\\\"); break;
                    case '\n': sb.Append("\\n"); break;
                    case '\r': sb.Append("\\r"); break;
                    case '\t': sb.Append("\\t"); break;
                    default:
                        if (c < 0x20) sb.Append("\\u").Append(((int)c).ToString("x4", CultureInfo.InvariantCulture));
                        else sb.Append(c);
                        break;
                }
            }
            sb.Append('"');
        }
    }
}
