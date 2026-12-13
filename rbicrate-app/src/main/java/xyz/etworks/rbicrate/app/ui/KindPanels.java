package xyz.etworks.rbicrate.app.ui;

import xyz.etworks.rbicrate.CrateEntry;
import xyz.etworks.rbicrate.CrateJson;
import xyz.etworks.rbicrate.CrateManifest;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.KindChecks;
import xyz.etworks.rbicrate.app.AppInfo;
import xyz.etworks.rbicrate.app.QuillLauncher;
import xyz.etworks.rbicrate.app.QuillSummary;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;

/** The kind-specific box beside the crate's details: what the ecosystem tool that made it would want to see. */
final class KindPanels {

    private static final Set<String> SHOWN_META = Set.of("primaryFile", "mcVersion", "serverSoftware", "backupType",
            "plugins", "targetOs", "desktop", "legacyFormat");

    private KindPanels() {
    }

    static JComponent create(CrateReader crate, MainWindow window) {
        CrateManifest m = crate.manifest();
        JPanel box = new JPanel() {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {
                return new Dimension(340, super.getPreferredSize().height);
            }
        };
        box.setOpaque(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, RoseTheme.p().night4()),
                BorderFactory.createEmptyBorder(0, 16, 0, 0)));
        JPanel rows = Widgets.clear(new GridBagLayout());
        int y = 0;
        switch (m.kind()) {
            case QUILL_DOC -> {
                box.add(caption("EDX Quill document"));
                JPanel summary = Widgets.clear(new GridBagLayout());
                ViewerPanel.row(summary, 0, "Main file", shortName(QuillSummary.primaryFile(m)));
                ViewerPanel.row(summary, 1, "Words", "counting…");
                ViewerPanel.row(summary, 2, "Headings", "…");
                box.add(left(summary));
                new SwingWorker<QuillSummary, Void>() {
                    @Override
                    protected QuillSummary doInBackground() {
                        return QuillSummary.of(crate);
                    }

                    @Override
                    protected void done() {
                        try {
                            QuillSummary s = get();
                            summary.removeAll();
                            if (s == null) {
                                ViewerPanel.row(summary, 0, "Main file", "no readable document");
                            } else {
                                int r = 0;
                                if (s.title() != null) ViewerPanel.row(summary, r++, "Title", s.title());
                                ViewerPanel.row(summary, r++, "Main file", shortName(s.file()));
                                ViewerPanel.row(summary, r++, "Words", String.format(Locale.UK, "%,d", s.words()));
                                ViewerPanel.row(summary, r++, "Headings", s.headings().isEmpty() ? "none"
                                        : s.headings().size() + ": " + String.join(" · ", s.headings().subList(0, Math.min(3, s.headings().size())))
                                        + (s.headings().size() > 3 ? " …" : ""));
                            }
                            box.revalidate();
                            box.repaint();
                        } catch (InterruptedException | ExecutionException ignored) {
                            // the summary is a nicety
                        }
                    }
                }.execute();
                Widgets.RoseButton open = Widgets.primary("Open in EDX Quill");
                open.addActionListener(e -> openInQuill(crate, window));
                box.add(Box.createVerticalStrut(8));
                box.add(left(buttons(open)));
            }
            case MC_BACKUP -> {
                box.add(caption("Minecraft server backup"));
                ViewerPanel.row(rows, y++, "Minecraft", m.metaString("mcVersion"));
                ViewerPanel.row(rows, y++, "Server", m.metaString("serverSoftware"));
                String type = m.metaString("backupType");
                ViewerPanel.row(rows, y++, "Backup", type == null ? null : type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1));
                Object plugins = m.meta() == null ? null : m.meta().get("plugins");
                if (plugins instanceof List<?> l) {
                    ViewerPanel.row(rows, y++, "Plugins", l.size() + (l.isEmpty() ? "" : ": " + join(l, 3)));
                }
                long regions = m.entries().stream().filter(e -> e.path().endsWith(".mca")).count();
                ViewerPanel.row(rows, y++, "Region files", String.valueOf(regions));
                box.add(left(rows));
            }
            case PROJECT_ARCHIVE -> {
                box.add(caption(crate.report().isLegacy() ? "Project archive (rbi)" : "Project archive"));
                Map<String, Integer> top = topFolders(m);
                ViewerPanel.row(rows, y++, "Top level", top.isEmpty() ? "—" : join(new ArrayList<>(top.keySet()), 4));
                ViewerPanel.row(rows, y++, "Kinds of file", extensions(m, 4));
                box.add(left(rows));
                Widgets.RoseButton diff = Widgets.quiet("Compare with folder…");
                diff.setToolTipText("See what changed between this snapshot and the project on disk");
                diff.addActionListener(e -> {
                    JFileChooser fc = new JFileChooser(crate.path().toAbsolutePath().getParent().toFile());
                    fc.setDialogTitle("Compare with which folder?");
                    fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                    if (fc.showDialog(window, "Compare") == JFileChooser.APPROVE_OPTION) window.showDiff(crate.path(), fc.getSelectedFile().toPath());
                });
                box.add(Box.createVerticalStrut(8));
                box.add(left(buttons(diff)));
            }
            case RICE_PACK -> {
                box.add(caption("E_DX Rose rice pack"));
                ViewerPanel.row(rows, y++, "For", m.metaString("targetOs"));
                ViewerPanel.row(rows, y++, "Desktop", m.metaString("desktop"));
                ViewerPanel.row(rows, y++, "Configs", join(new ArrayList<>(topFolders(m).keySet()), 4));
                box.add(left(rows));
            }
            case VRC_BUNDLE -> {
                box.add(caption("Unity / VRChat bundle"));
                ViewerPanel.row(rows, y++, "Prefabs", count(m, ".prefab"));
                ViewerPanel.row(rows, y++, "Scripts", count(m, ".cs"));
                ViewerPanel.row(rows, y++, "Materials", count(m, ".mat"));
                ViewerPanel.row(rows, y++, ".meta files", count(m, ".meta"));
                List<String> meta = KindChecks.missingMetaFiles(m);
                ViewerPanel.row(rows, y++, "GUIDs", meta.isEmpty() ? "every asset has its .meta" : meta.get(0));
                box.add(left(rows));
                box.add(Box.createVerticalStrut(6));
                box.add(left(Widgets.label("Import with the RBI Crate Unity tool to keep GUIDs.", 12, RoseTheme.Palette::petal0)));
            }
            default -> {
                box.add(caption("Generic crate"));
                ViewerPanel.row(rows, y++, "Kinds of file", extensions(m, 5));
                box.add(left(rows));
            }
        }
        // any other meta keys, as written
        if (m.meta() != null) {
            JPanel extra = Widgets.clear(new GridBagLayout());
            int r = 0;
            for (Map.Entry<String, Object> e : m.meta().entrySet()) {
                if (SHOWN_META.contains(e.getKey()) || r >= 4) continue;
                Object v = e.getValue();
                ViewerPanel.row(extra, r++, e.getKey(), v instanceof String s ? s : CrateJson.writeCompact(v));
            }
            if (r > 0) {
                box.add(Box.createVerticalStrut(6));
                box.add(left(extra));
            }
        }
        return box;
    }

    private static JComponent caption(String text) {
        return left(Widgets.caption(text));
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        return c;
    }

    private static JPanel buttons(JComponent... bs) {
        JPanel p = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        for (JComponent b : bs) p.add(b);
        return p;
    }

    private static String shortName(String path) {
        return path == null ? null : path.substring(path.lastIndexOf('/') + 1);
    }

    private static String count(CrateManifest m, String ext) {
        return String.valueOf(m.entries().stream().filter(e -> e.path().toLowerCase(Locale.ROOT).endsWith(ext)).count());
    }

    private static String join(List<?> items, int max) {
        List<String> s = new ArrayList<>();
        for (Object o : items) {
            if (s.size() == max) break;
            s.add(o instanceof Map<?, ?> mp && mp.get("name") != null ? String.valueOf(mp.get("name")) : String.valueOf(o));
        }
        return String.join(", ", s) + (items.size() > max ? " +" + (items.size() - max) : "");
    }

    private static Map<String, Integer> topFolders(CrateManifest m) {
        Map<String, Integer> top = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (CrateEntry e : m.entries()) {
            String rel = e.relativePath();
            int slash = rel.indexOf('/');
            top.merge(slash < 0 ? rel : rel.substring(0, slash + 1), 1, Integer::sum);
        }
        return top;
    }

    private static String extensions(CrateManifest m, int max) {
        Map<String, Integer> byExt = new TreeMap<>();
        for (CrateEntry e : m.entries()) {
            String n = e.fileName();
            int dot = n.lastIndexOf('.');
            byExt.merge(dot > 0 ? n.substring(dot).toLowerCase(Locale.ROOT) : "(none)", 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> list = new ArrayList<>(byExt.entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : list) {
            if (out.size() == max) break;
            out.add(e.getKey() + " ×" + e.getValue());
        }
        return out.isEmpty() ? "—" : String.join(", ", out);
    }

    /** Extracts the main document (checked) to a cache folder and opens it in EDX Quill. */
    private static void openInQuill(CrateReader crate, MainWindow window) {
        CrateManifest m = crate.manifest();
        String primary = QuillSummary.primaryFile(m);
        if (primary == null) {
            window.error("Nothing to open", "This crate has no .quill.json, .docx or .txt document.");
            return;
        }
        if (!crate.report().isVerified()) {
            int c = JOptionPane.showConfirmDialog(window, "This crate failed verification. Open its document anyway?",
                    "Tampered crate", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (c != JOptionPane.YES_OPTION) return;
        }
        try {
            Path dir = QuillLauncher.openFolder(m.id());
            CrateReader.ExtractResult x = crate.extract(dir, List.of(primary),
                    new CrateReader.ExtractOptions(!crate.report().isVerified(), true));
            if (x.written().isEmpty()) {
                window.error("Couldn't open the document", x.refused().getOrDefault(primary, "it could not be extracted"));
                return;
            }
            if (!QuillLauncher.open(x.written().get(0), false)) {
                Object[] options = {"Get EDX Quill", "Open with another app", "Cancel"};
                int c = JOptionPane.showOptionDialog(window, "EDX Quill isn't installed on this computer.", "EDX Quill",
                        JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, options, options[0]);
                if (c == 0 && Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI.create(AppInfo.QUILL_WEBSITE));
                if (c == 1) QuillLauncher.open(x.written().get(0), true);
            }
        } catch (Exception ex) {
            window.error("Couldn't open the document", ex.getMessage());
        }
    }
}
