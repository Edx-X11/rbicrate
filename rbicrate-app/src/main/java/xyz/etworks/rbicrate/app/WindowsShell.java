package xyz.etworks.rbicrate.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * The Explorer "Pack into .rbicrate" entry for folders, kept in the current user's registry
 * ({@code HKCU\Software\Classes\Directory\shell\RBICrate.Pack}), so no administrator rights are needed.
 * The installed app adds it on first start; {@code --unregister-shell} removes it.
 */
public final class WindowsShell {

    static final String KEY = "HKCU\\Software\\Classes\\Directory\\shell\\RBICrate.Pack";

    private WindowsShell() {
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    /** The installed launcher (RBI Crate.exe), or {@code null} when running from a plain jar or the portable zip. */
    public static Path installedLauncher() {
        Path exe = ProcessHandle.current().info().command().map(Path::of).orElse(null);
        if (exe == null) return null;
        String name = exe.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.equals("java.exe") || name.equals("javaw.exe")) return null;
        // the console launcher (rbicrate.exe) sits next to the window one
        Path gui = exe.resolveSibling("RBI Crate.exe");
        if (!Files.isRegularFile(gui)) return null;
        if (Files.exists(gui.resolveSibling("app").resolve("portable.txt"))) return null;
        return gui;
    }

    /** The command the registry entry currently runs, or {@code null} if there is none. */
    public static String registeredCommand() {
        try {
            String out = run(List.of("reg", "query", KEY + "\\command", "/ve"));
            for (String line : out.split("\\R")) {
                int i = line.indexOf("REG_SZ");
                if (i >= 0) return line.substring(i + 6).strip();
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    static String commandFor(Path exe) {
        return "\"" + exe + "\" --pack-gui \"%1\"";
    }

    /**
     * Adds or updates the entry for {@code exe}. The values hold quotes, which Java can't pass to reg.exe as
     * arguments intact, so they go through a .reg file and {@code reg import}.
     */
    public static void register(Path exe) throws IOException {
        Path file = Files.createTempFile("rbicrate-explorer-", ".reg");
        try {
            // reg import reads UTF-16LE with a byte order mark, which keeps any non-English folder names intact
            Files.writeString(file, "\uFEFF" + regFile(exe), StandardCharsets.UTF_16LE);
            run(List.of("reg", "import", file.toString()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /** The .reg file that adds the entry. */
    static String regFile(Path exe) {
        String hive = "HKEY_CURRENT_USER" + KEY.substring("HKCU".length());
        return "Windows Registry Editor Version 5.00\r\n\r\n"
                + "[" + hive + "]\r\n"
                + "@=" + regString("Pack into .rbicrate") + "\r\n"
                + "\"Icon\"=" + regString("\"" + exe + "\",0") + "\r\n\r\n"
                + "[" + hive + "\\command]\r\n"
                + "@=" + regString(commandFor(exe)) + "\r\n";
    }

    private static String regString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    public static void unregister() throws IOException {
        try {
            run(List.of("reg", "delete", KEY, "/f"));
        } catch (IOException e) {
            if (registeredCommand() != null) throw e; // a missing key is fine
        }
    }

    /** Called when the installed app starts: adds the entry, or points it at this copy, quietly. */
    public static void ensureRegistered() {
        if (!isWindows()) return;
        Path exe = installedLauncher();
        if (exe == null) return;
        try {
            if (!commandFor(exe).equals(registeredCommand())) register(exe);
        } catch (IOException ignored) {
            // the menu entry is a convenience; failing to add it must not stop the app
        }
    }

    private static String run(List<String> cmd) throws IOException {
        Process p = new ProcessBuilder(new ArrayList<>(cmd)).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        try {
            if (!p.waitFor(20, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("reg did not finish");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
        if (p.exitValue() != 0) throw new IOException(String.join(" ", cmd.subList(0, 2)) + " failed: " + out.strip());
        return out;
    }
}
