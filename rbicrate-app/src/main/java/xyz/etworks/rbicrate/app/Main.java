package xyz.etworks.rbicrate.app;

import xyz.etworks.rbicrate.Bytes;
import xyz.etworks.rbicrate.CrateDiff;
import xyz.etworks.rbicrate.CrateJson;
import xyz.etworks.rbicrate.CrateKind;
import xyz.etworks.rbicrate.CratePacker;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.IgnoreRules;
import xyz.etworks.rbicrate.VerificationReport;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Entry point: the command line, or the desktop app when given no command.
 *
 * <pre>
 * rbicrate                                  open the app
 * rbicrate FILE.rbicrate                    open a crate in the viewer
 * rbicrate --pack DIR [-o OUT] [--kind K] [--name N] ...
 * rbicrate --verify FILE [--json]           exit 0 if valid, 1 if not
 * rbicrate --diff CRATE_A CRATE_B_OR_DIR    exit 0 if identical, 1 if not
 * rbicrate --extract FILE [-o DIR] [--force]
 * </pre>
 */
public final class Main {

    /** Exit codes: 0 fine, 1 crate failed verification / crates differ, 2 usage or I/O error. */
    static final int OK = 0, FAILED = 1, ERROR = 2;

    private Main() {
    }

    public static void main(String[] args) {
        int code = run(args, System.out, System.err);
        if (code >= 0) System.exit(code);
        // negative: the window is open; let Swing keep the process alive
    }

    /** Runs a command; returns the exit code, or -1 when the desktop app was opened. */
    static int run(String[] args, PrintStream out, PrintStream err) {
        List<String> a = List.of(args);
        try {
            if (a.isEmpty()) return gui(List.of(), null);
            String first = a.get(0);
            return switch (first) {
                case "--help", "-h", "help" -> {
                    out.print(usage());
                    yield OK;
                }
                case "--version", "-v" -> {
                    out.println(AppInfo.NAME + " " + AppInfo.version());
                    yield OK;
                }
                case "--pack" -> pack(a.subList(1, a.size()), out);
                case "--verify" -> verify(a.subList(1, a.size()), out);
                case "--diff" -> diff(a.subList(1, a.size()), out);
                case "--extract" -> extract(a.subList(1, a.size()), out);
                case "--info" -> info(a.subList(1, a.size()), out);
                case "--pack-gui" -> gui(a.subList(1, a.size()).stream().map(Path::of).toList(), "pack");
                case "--register-shell" -> shell(true, out);
                case "--unregister-shell" -> shell(false, out);
                default -> {
                    if (first.startsWith("-")) throw new UsageException("Unknown option " + first);
                    yield gui(a.stream().map(Path::of).toList(), "view");
                }
            };
        } catch (UsageException e) {
            err.println("rbicrate: " + e.getMessage());
            err.println("Run rbicrate --help for the options.");
            return ERROR;
        } catch (IOException | RuntimeException e) {
            err.println("rbicrate: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
            return ERROR;
        }
    }

    static String usage() {
        return """
                RBI Crate %s: self-verifying .rbicrate archives

                Usage:
                  rbicrate                                   open the desktop app
                  rbicrate FILE.rbicrate                     open a crate in the viewer
                  rbicrate --pack DIR|FILE... [options]      make a crate
                      -o, --output OUT.rbicrate              where to write it (default: next to DIR)
                      --kind KIND                            %s
                      --name NAME                            title (default: the folder's name)
                      --description TEXT
                      --tag TAG                              repeat for more tags
                      --meta KEY=VALUE                       kind metadata, e.g. --meta mcVersion=1.21.4
                      --no-gitignore --include-junk --include-build
                                                             turn off the ignore rules
                      --force                                replace OUT if it exists
                  rbicrate --verify FILE [--json] [--quiet]  check every hash; exit 0 if valid, 1 if not
                  rbicrate --diff CRATE_A CRATE_B|DIR        added, removed and changed files; exit 0 if identical
                  rbicrate --extract FILE [-o DIR] [--only PATH]... [--overwrite] [--force]
                                                             unpack (--force: even if verification fails)
                  rbicrate --info FILE                       print the manifest as JSON
                  rbicrate --register-shell | --unregister-shell
                                                             Windows: add or remove Explorer's "Pack into .rbicrate"
                  rbicrate --version | --help

                Exit codes: 0 fine, 1 failed verification or differences found, 2 usage or file error.
                %s
                """.formatted(AppInfo.version(), CrateKind.idList(), AppInfo.WEBSITE);
    }

    // ------------------------------------------------------------------------------------------------ commands

    private static int pack(List<String> args, PrintStream out) throws IOException {
        Options o = Options.parse(args, List.of("-o", "--output", "--kind", "--name", "--description", "--tag", "--meta"),
                List.of("--no-gitignore", "--include-junk", "--include-build", "--force", "--quiet"));
        if (o.positional.isEmpty()) throw new UsageException("--pack needs a folder or files to pack");
        List<Path> inputs = o.positional.stream().map(Path::of).toList();
        for (Path p : inputs) if (!Files.exists(p)) throw new UsageException(p + " does not exist");
        Path first = inputs.get(0).toAbsolutePath().normalize();
        String baseName = first.getFileName() == null ? "crate" : first.getFileName().toString();
        if (Files.isRegularFile(first) && inputs.size() == 1) baseName = stripExtension(baseName);
        Path output = o.value("-o", "--output") != null ? Path.of(o.value("-o", "--output"))
                : (first.getParent() == null ? Path.of(baseName + ".rbicrate") : first.getParent().resolve(baseName + ".rbicrate"));
        if (!output.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".rbicrate")) {
            output = output.resolveSibling(output.getFileName() + ".rbicrate");
        }
        if (Files.exists(output) && !o.flag("--force")) {
            throw new UsageException(output + " already exists (use --force to replace it, or -o to pick another name)");
        }
        IgnoreRules rules = IgnoreRules.defaults().withGitignore(!o.flag("--no-gitignore"))
                .withOsJunk(!o.flag("--include-junk")).withBuildCaches(!o.flag("--include-build"));
        CratePacker p = CratePacker.create()
                .kind(o.value("--kind") == null ? CrateKind.GENERIC : CrateKind.parse(o.value("--kind")))
                .name(o.value("--name") == null ? baseName : o.value("--name"))
                .description(o.value("--description"))
                .tags(o.values("--tag"))
                .createdBy(AppInfo.NAME, AppInfo.version(), null);
        for (String kv : o.values("--meta")) {
            int eq = kv.indexOf('=');
            if (eq <= 0) throw new UsageException("--meta needs KEY=VALUE, got " + kv);
            p.putMeta(kv.substring(0, eq), kv.substring(eq + 1));
        }
        for (Path in : inputs) {
            if (Files.isDirectory(in)) {
                // several folders keep their names as top-level folders; one folder packs its contents
                p.addDirectory(in, inputs.size() == 1 ? "" : in.toAbsolutePath().normalize().getFileName().toString(), rules);
            } else {
                p.addFile(in, in.getFileName().toString());
            }
        }
        boolean quiet = o.flag("--quiet");
        if (!quiet) p.progress((phase, done, total, path) -> {
            if (path == null && done == total && !phase.equals("Verifying")) out.println(phase + " " + total + " file(s)... done");
        });
        CratePacker.PackResult r = p.pack(output);
        if (!quiet) {
            out.println("Packed " + r.files() + " file(s), " + Bytes.human(r.bytes()) + " -> " + r.crate());
            out.println("VERIFIED  " + r.manifest().kind().id() + "  " + r.manifest().id());
        }
        return OK;
    }

    private static int verify(List<String> args, PrintStream out) {
        Options o = Options.parse(args, List.of(), List.of("--json", "--quiet"));
        if (o.positional.size() != 1) throw new UsageException("--verify takes one crate");
        Path crate = Path.of(o.positional.get(0));
        if (!Files.exists(crate)) throw new UsageException(crate + " does not exist");
        VerificationReport r = CrateReader.verify(crate);
        if (o.flag("--json")) out.print(CrateJson.write(r.toJsonObject()));
        else if (!o.flag("--quiet")) out.print(r.toText());
        return r.isVerified() ? OK : FAILED;
    }

    private static int diff(List<String> args, PrintStream out) throws IOException {
        Options o = Options.parse(args, List.of(), List.of("--no-gitignore", "--include-junk", "--include-build", "--json"));
        if (o.positional.size() != 2) throw new UsageException("--diff takes a crate and a crate or folder");
        Path a = Path.of(o.positional.get(0));
        Path b = Path.of(o.positional.get(1));
        for (Path p : List.of(a, b)) if (!Files.exists(p)) throw new UsageException(p + " does not exist");
        IgnoreRules rules = IgnoreRules.defaults().withGitignore(!o.flag("--no-gitignore"))
                .withOsJunk(!o.flag("--include-junk")).withBuildCaches(!o.flag("--include-build"));
        CrateDiff d = CrateDiff.compare(a, b, rules);
        if (o.flag("--json")) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("left", d.leftLabel());
            m.put("right", d.rightLabel());
            m.put("identical", d.isIdentical());
            List<Object> list = new ArrayList<>();
            for (CrateDiff.Change c : d.changes()) {
                if (c.type() == CrateDiff.Type.UNCHANGED) continue;
                list.add(Map.of("path", c.path(), "type", c.type().name()));
            }
            m.put("changes", list);
            out.print(CrateJson.write(m));
        } else {
            out.print(d.toText());
        }
        return d.isIdentical() ? OK : FAILED;
    }

    private static int extract(List<String> args, PrintStream out) throws IOException {
        Options o = Options.parse(args, List.of("-o", "--output", "--only"), List.of("--force", "--overwrite"));
        if (o.positional.size() != 1) throw new UsageException("--extract takes one crate");
        Path crate = Path.of(o.positional.get(0));
        Path target = o.value("-o", "--output") != null ? Path.of(o.value("-o", "--output"))
                : crate.toAbsolutePath().resolveSibling(stripExtension(crate.getFileName().toString()));
        try (CrateReader r = CrateReader.open(crate)) {
            if (!r.report().isVerified()) {
                out.print(r.report().toText());
                if (!o.flag("--force")) {
                    out.println("Not extracted: the crate failed verification. Add --force to extract anyway.");
                    return FAILED;
                }
            }
            List<String> only = o.values("--only").stream().map(s -> s.startsWith("files/") ? s : "files/" + s).toList();
            CrateReader.ExtractResult x = r.extract(target, only.isEmpty() ? null : only,
                    new CrateReader.ExtractOptions(o.flag("--force"), o.flag("--overwrite")));
            out.println("Extracted " + x.written().size() + " file(s) to " + target.toAbsolutePath());
            if (!x.skippedExisting().isEmpty()) out.println("Kept " + x.skippedExisting().size() + " existing file(s) (use --overwrite to replace them)");
            x.refused().forEach((p, why) -> out.println("Refused " + p + ": " + why));
            return x.clean() && r.report().isVerified() ? OK : FAILED;
        }
    }

    private static int info(List<String> args, PrintStream out) throws IOException {
        if (args.size() != 1) throw new UsageException("--info takes one crate");
        try (CrateReader r = CrateReader.open(Path.of(args.get(0)))) {
            if (r.manifest() == null) {
                out.print(r.report().toText());
                return FAILED;
            }
            out.print(r.manifest().toJson());
            return r.report().isVerified() ? OK : FAILED;
        }
    }

    private static int shell(boolean add, PrintStream out) throws IOException {
        if (!WindowsShell.isWindows()) throw new UsageException("Explorer integration is only for Windows");
        if (add) {
            Path exe = WindowsShell.installedLauncher();
            if (exe == null) throw new UsageException("Run this from the installed RBI Crate (not a jar or the portable zip)");
            WindowsShell.register(exe);
            out.println("Added \"Pack into .rbicrate\" to Explorer's folder menu.");
        } else {
            WindowsShell.unregister();
            out.println("Removed \"Pack into .rbicrate\" from Explorer.");
        }
        return OK;
    }

    private static int gui(List<Path> files, String mode) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            throw new UsageException("No display: use --verify, --pack, --diff or --extract here");
        }
        xyz.etworks.rbicrate.app.ui.MainWindow.launch(files, mode);
        return -1;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    // ------------------------------------------------------------------------------------------------ options

    static final class UsageException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UsageException(String message) {
            super(message);
        }
    }

    /** Minimal option parsing: options with values, flags, and positional arguments. */
    static final class Options {
        final List<String> positional = new ArrayList<>();
        final Map<String, List<String>> values = new LinkedHashMap<>();
        final List<String> flags = new ArrayList<>();

        static Options parse(List<String> args, List<String> withValue, List<String> flagNames) {
            Options o = new Options();
            for (int i = 0; i < args.size(); i++) {
                String s = args.get(i);
                if (s.equals("--")) {
                    o.positional.addAll(args.subList(i + 1, args.size()));
                    break;
                }
                String name = s;
                String inline = null;
                if (s.startsWith("--") && s.contains("=")) {
                    name = s.substring(0, s.indexOf('='));
                    inline = s.substring(s.indexOf('=') + 1);
                }
                if (withValue.contains(name)) {
                    String v = inline;
                    if (v == null) {
                        if (i + 1 >= args.size()) throw new UsageException(name + " needs a value");
                        v = args.get(++i);
                    }
                    o.values.computeIfAbsent(name, k -> new ArrayList<>()).add(v);
                } else if (flagNames.contains(s)) {
                    o.flags.add(s);
                } else if (s.startsWith("-") && s.length() > 1) {
                    throw new UsageException("Unknown option " + s);
                } else {
                    o.positional.add(s);
                }
            }
            return o;
        }

        String value(String... names) {
            for (String n : names) {
                List<String> v = values.get(n);
                if (v != null && !v.isEmpty()) return v.get(v.size() - 1);
            }
            return null;
        }

        List<String> values(String name) {
            return values.getOrDefault(name, List.of());
        }

        boolean flag(String name) {
            return flags.contains(name);
        }
    }
}
