// CI check for packaging/unity/RbiCrateEditorWindow.cs, built without Unity (C# 9, as Unity 2022.3 uses).
//   pack DIR OUT.rbicrate     pack a folder the way the Unity tool does
//   verify CRATE              verify a crate; exit 0 if verified, 1 if not
//   extract CRATE DIR         extract every listed file
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;

static class Program
{
    static int Main(string[] args)
    {
        switch (args[0])
        {
            case "pack":
            {
                var root = Path.GetFullPath(args[1]);
                var files = new SortedDictionary<string, string>(StringComparer.Ordinal);
                foreach (var f in Directory.GetFiles(root, "*", SearchOption.AllDirectories))
                    files["files/" + f.Substring(root.Length + 1).Replace('\\', '/')] = f;
                int n = RBI.CrateFile.Pack(args[2], "vrc-bundle", "CI bundle", "made by the Unity tool's code",
                    new List<string> { "ci" }, new Dictionary<string, object> { { "unityVersion", "2022.3.22f1" } }, files);
                Console.WriteLine("packed " + n);
                return 0;
            }
            case "verify":
            {
                var r = RBI.CrateFile.Verify(args[1]);
                Console.WriteLine((r.Verified ? "VERIFIED" : "TAMPERED") + " " + r.Name + " (" + r.Kind + "), " + r.Files.Count + " files");
                foreach (var e in r.Errors) Console.WriteLine("  x " + e);
                return r.Verified ? 0 : 1;
            }
            case "extract":
            {
                var r = RBI.CrateFile.Verify(args[1]);
                var res = RBI.CrateFile.Extract(args[1], r, r.Files.Where(f => f.Listed).Select(f => f.Path).ToList(), args[2], false);
                Console.WriteLine("extracted " + res.Written + ", refused " + res.Refused.Count);
                return res.Refused.Count == 0 ? 0 : 1;
            }
            default:
                Console.Error.WriteLine("unknown command");
                return 2;
        }
    }
}
