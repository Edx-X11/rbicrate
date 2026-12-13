package xyz.etworks.rbicrate.app;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Finds an installed EDX Quill and opens a document in it. */
public final class QuillLauncher {

    private QuillLauncher() {
    }

    /** The command that starts EDX Quill on this computer, or {@code null} if none was found. */
    public static List<String> findQuill() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");
        if (os.contains("win")) {
            List<Path> candidates = new ArrayList<>();
            String local = System.getenv("LOCALAPPDATA");
            String pf = System.getenv("ProgramFiles");
            if (local != null) {
                candidates.add(Path.of(local, "EDX Quill", "EDX Quill.exe"));
                candidates.add(Path.of(local, "Programs", "EDX Quill", "EDX Quill.exe"));
            }
            if (pf != null) candidates.add(Path.of(pf, "EDX Quill", "EDX Quill.exe"));
            for (Path p : candidates) if (Files.isRegularFile(p)) return List.of(p.toString());
            return onPath("edx-quill.exe");
        }
        if (os.contains("mac")) {
            for (Path app : List.of(Path.of("/Applications/EDX Quill.app"), Path.of(home, "Applications", "EDX Quill.app"))) {
                if (Files.isDirectory(app)) return List.of("open", "-a", app.toString());
            }
            return null;
        }
        for (Path p : List.of(Path.of("/opt/edx-quill/bin/edx-quill"), Path.of("/snap/bin/edx-quill"))) {
            if (Files.isExecutable(p)) return List.of(p.toString());
        }
        List<String> path = onPath("edx-quill");
        if (path != null) return path;
        for (Path dir : List.of(Path.of("/var/lib/flatpak/app/io.github.Edx_X11.EDX_Quill"),
                Path.of(home, ".local/share/flatpak/app/io.github.Edx_X11.EDX_Quill"))) {
            if (Files.isDirectory(dir)) return List.of("flatpak", "run", "io.github.Edx_X11.EDX_Quill");
        }
        return null;
    }

    private static List<String> onPath(String exe) {
        String path = System.getenv("PATH");
        if (path == null) return null;
        for (String dir : path.split(File.pathSeparator)) {
            if (dir.isBlank()) continue;
            Path p = Path.of(dir, exe);
            if (Files.isExecutable(p)) return List.of(p.toString());
        }
        return null;
    }

    /**
     * Opens {@code file} in EDX Quill. Returns false when EDX Quill isn't installed (the caller can point to its
     * website); when the system has another app for the file type, that is used as a fallback only if
     * {@code fallbackToDesktop}.
     */
    public static boolean open(Path file, boolean fallbackToDesktop) throws IOException {
        List<String> cmd = findQuill();
        if (cmd != null) {
            List<String> full = new ArrayList<>(cmd);
            full.add(file.toAbsolutePath().toString());
            new ProcessBuilder(full).inheritIO().start();
            return true;
        }
        if (fallbackToDesktop && Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(file.toFile());
            return true;
        }
        return false;
    }

    /** A folder under the user's home for files opened from crates (Flatpak apps can't see /tmp). */
    public static Path openFolder(String crateId) throws IOException {
        String xdg = System.getenv("XDG_CACHE_HOME");
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Path base;
        if (os.contains("win") && System.getenv("LOCALAPPDATA") != null) base = Path.of(System.getenv("LOCALAPPDATA"), "RBI Crate", "opened");
        else if (os.contains("mac")) base = Path.of(System.getProperty("user.home"), "Library", "Caches", "RBI Crate", "opened");
        else base = (xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(System.getProperty("user.home"), ".cache")).resolve("rbicrate/opened");
        return Files.createDirectories(base.resolve(crateId.replaceAll("[^A-Za-z0-9-]", "")));
    }
}
