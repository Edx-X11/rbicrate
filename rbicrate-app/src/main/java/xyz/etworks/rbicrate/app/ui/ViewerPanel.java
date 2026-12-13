package xyz.etworks.rbicrate.app.ui;

import xyz.etworks.rbicrate.Bytes;
import xyz.etworks.rbicrate.CrateEntry;
import xyz.etworks.rbicrate.CrateManifest;
import xyz.etworks.rbicrate.CratePaths;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.VerificationReport;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

/**
 * Viewer mode: the integrity banner, the crate's metadata and kind badge, a searchable file tree with a mark for
 * each file's SHA-256 check, a live preview, and extraction guarded against tampered crates.
 */
public final class ViewerPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    private final MainWindow window;
    private final Widgets.Banner banner = new Widgets.Banner();
    private final JLabel name = Widgets.heading("Open a crate", 24);
    private final Widgets.Badge kindBadge = new Widgets.Badge("", RoseTheme.Palette::petal1);
    private final JLabel facts = Widgets.label(" ", 12.5f, RoseTheme.Palette::petal1);
    private final JLabel description = Widgets.label(" ", 13.5f, RoseTheme.Palette::petal2);
    private final JLabel idLine = Widgets.mono(" ", 11.5f, RoseTheme.Palette::petal0);
    private final JPanel kindArea = Widgets.clear(new BorderLayout());
    private final JTextField search = new JTextField();
    private final DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode("files"));
    private final JTree tree = new JTree(model);
    private final PreviewPane preview = new PreviewPane();
    private final JLabel counts = Widgets.label(" ", 12.5f, RoseTheme.Palette::petal1);
    private final Widgets.RoseButton extractSelected = Widgets.quiet("Extract selected…");
    private final Widgets.RoseButton extractAll = Widgets.primary("Extract all…");
    private final Widgets.RoseButton reseal = Widgets.quiet("Re-seal…");
    private final Widgets.RoseButton compare = Widgets.quiet("Compare…");
    private final Widgets.RoseButton manifestButton = Widgets.quiet("rbi-crate.json");
    private final JPanel empty;
    private final JPanel content;
    private CrateReader crate;

    public ViewerPanel(MainWindow window) {
        super(new BorderLayout());
        this.window = window;
        setOpaque(false);

        // ------------------------------------------------ the welcome screen
        empty = Widgets.clear(new GridBagLayout());
        JPanel welcome = Widgets.card(null);
        welcome.setLayout(new BoxLayout(welcome, BoxLayout.Y_AXIS));
        welcome.setBorder(BorderFactory.createEmptyBorder(28, 36, 28, 36));
        JLabel icon = new JLabel(new javax.swing.ImageIcon(RoseIcons.appIcon(96)));
        icon.setAlignmentX(CENTER_ALIGNMENT);
        JLabel wt = Widgets.heading("Drop a .rbicrate here", 24);
        wt.setAlignmentX(CENTER_ALIGNMENT);
        JLabel ws = Widgets.label("Every file is checked against its SHA-256 the moment it opens.", 14, RoseTheme.Palette::petal1);
        ws.setAlignmentX(CENTER_ALIGNMENT);
        JPanel wb = Widgets.clear(new FlowLayout(FlowLayout.CENTER, 8, 0));
        Widgets.RoseButton open = Widgets.primary("Open a crate…");
        open.addActionListener(e -> window.chooseAndOpen());
        Widgets.RoseButton pack = Widgets.quiet("Pack files…");
        pack.addActionListener(e -> window.showPacker());
        wb.add(open);
        wb.add(pack);
        wb.setAlignmentX(CENTER_ALIGNMENT);
        welcome.add(icon);
        welcome.add(Box.createVerticalStrut(14));
        welcome.add(wt);
        welcome.add(Box.createVerticalStrut(6));
        welcome.add(ws);
        welcome.add(Box.createVerticalStrut(18));
        welcome.add(wb);
        empty.add(welcome);

        // ------------------------------------------------ the crate view
        content = Widgets.clear(new BorderLayout(0, 12));
        JPanel top = Widgets.clear(new BorderLayout(0, 10));
        top.add(banner, BorderLayout.NORTH);

        JPanel meta = Widgets.card(new BorderLayout(16, 0));
        JPanel left = Widgets.clear(null);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JPanel nameRow = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        nameRow.add(name);
        nameRow.add(Box.createHorizontalStrut(12));
        nameRow.add(kindBadge);
        for (JComponent c : new JComponent[]{nameRow, description, facts, idLine}) c.setAlignmentX(LEFT_ALIGNMENT);
        left.add(nameRow);
        left.add(Box.createVerticalStrut(4));
        left.add(description);
        left.add(Box.createVerticalStrut(6));
        left.add(facts);
        left.add(Box.createVerticalStrut(3));
        left.add(idLine);
        left.add(Box.createVerticalGlue());
        nameRow.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, nameRow.getPreferredSize().height));
        meta.add(left, BorderLayout.CENTER);
        meta.add(kindArea, BorderLayout.EAST);
        top.add(meta, BorderLayout.CENTER);
        content.add(top, BorderLayout.NORTH);

        // tree + preview
        JPanel treeSide = Widgets.clear(new BorderLayout(0, 8));
        search.setToolTipText("Filter the file list by name or path");
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { rebuildTree(); }
            @Override public void removeUpdate(DocumentEvent e) { rebuildTree(); }
            @Override public void changedUpdate(DocumentEvent e) { rebuildTree(); }
        });
        JPanel searchRow = Widgets.clear(new BorderLayout(6, 0));
        searchRow.add(Widgets.label("Search", 12.5f, RoseTheme.Palette::petal1), BorderLayout.WEST);
        searchRow.add(search, BorderLayout.CENTER);
        treeSide.add(searchRow, BorderLayout.NORTH);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.DISCONTIGUOUS_TREE_SELECTION);
        tree.setCellRenderer(new Renderer());
        tree.setRowHeight(24);
        tree.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        tree.addTreeSelectionListener(e -> onSelect());
        javax.swing.JScrollPane treeScroll = Widgets.scroll(tree);
        treeScroll.setBorder(RoseTheme.line(0));
        treeSide.add(treeScroll, BorderLayout.CENTER);
        treeSide.add(counts, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treeSide, preview);
        split.setResizeWeight(0.36);
        split.setDividerLocation(360);
        split.setOpaque(false);
        split.setBorder(BorderFactory.createEmptyBorder());
        content.add(split, BorderLayout.CENTER);

        JPanel actions = Widgets.clear(new BorderLayout());
        JPanel leftActions = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.add(manifestButton);
        leftActions.add(compare);
        leftActions.add(reseal);
        JPanel rightActions = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightActions.add(extractSelected);
        rightActions.add(extractAll);
        actions.add(leftActions, BorderLayout.WEST);
        actions.add(rightActions, BorderLayout.EAST);
        content.add(actions, BorderLayout.SOUTH);

        manifestButton.setToolTipText("Inspect the formatted manifest");
        manifestButton.addActionListener(e -> {
            tree.clearSelection();
            if (crate != null) preview.showManifest(crate);
        });
        compare.setToolTipText("Compare this crate with another crate or a folder on disk");
        compare.addActionListener(e -> {
            if (crate != null) window.showDiff(crate.path(), null);
        });
        reseal.setToolTipText("Change files or details and seal a new revision, with fresh hashes");
        reseal.addActionListener(e -> {
            if (crate != null) window.reseal(crate.path(), !crate.report().isVerified());
        });
        extractSelected.setToolTipText("Extract the files and folders selected in the list (Ctrl or Shift to pick several)");
        extractSelected.addActionListener(e -> extract(true));
        extractAll.addActionListener(e -> extract(false));
        extractSelected.setEnabled(false);

        add(empty, BorderLayout.CENTER);
        RoseTheme.onChange(() -> {
            if (crate != null && crate.manifest() != null) {
                kindArea.removeAll();
                JComponent k = KindPanels.create(crate, window);
                if (k != null) kindArea.add(k, BorderLayout.CENTER);
                kindArea.revalidate();
            }
        });
    }

    /** The crate being viewed, or {@code null}. */
    public CrateReader crate() {
        return crate;
    }

    /** Opens and verifies a crate in the background. */
    public void open(Path path) {
        window.setBusy("Verifying " + path.getFileName() + "…");
        new SwingWorker<CrateReader, Void>() {
            @Override
            protected CrateReader doInBackground() throws Exception {
                return CrateReader.open(path);
            }

            @Override
            protected void done() {
                window.setBusy(null);
                try {
                    show(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    Throwable c = e.getCause();
                    window.error("Couldn't open " + path.getFileName(), c.getMessage() == null ? c.toString() : c.getMessage());
                }
            }
        }.execute();
    }

    /** Closes the open crate. */
    public void closeCrate() {
        if (crate != null) {
            try {
                crate.close();
            } catch (IOException ignored) {
                // read-only
            }
            crate = null;
        }
    }

    private void show(CrateReader reader) {
        closeCrate();
        crate = reader;
        removeAll();
        add(content, BorderLayout.CENTER);
        VerificationReport r = reader.report();
        CrateManifest m = r.manifest();
        window.setCrateTitle(reader.path());
        long ok = r.count(VerificationReport.Status.OK);
        if (r.isVerified() && r.isLegacy()) {
            banner.show(Widgets.Banner.State.LEGACY, "VERIFIED · LEGACY CRATE",
                    "Every hash matches. Made by rbi before format v1.0: re-seal to upgrade it.");
        } else if (r.isVerified()) {
            banner.show(Widgets.Banner.State.VERIFIED, "VERIFIED",
                    ok + " of " + (m == null ? 0 : m.entries().size()) + " files match their SHA-256 · header and manifest check out"
                            + (r.warnings().isEmpty() ? "" : " · " + r.warnings().size() + " note(s)"));
        } else {
            List<VerificationReport.Issue> errors = r.errors();
            String first = errors.isEmpty() ? "" : errors.get(0).code().title() + (errors.get(0).path() == null ? "" : ": " + errors.get(0).path());
            banner.show(Widgets.Banner.State.TAMPERED, "TAMPERED",
                    errors.size() + " problem(s) · " + first + (errors.size() > 1 ? " · and " + (errors.size() - 1) + " more" : ""));
        }
        banner.setToolTipText("<html><pre>" + escape(r.toText()) + "</pre></html>");
        if (m != null) {
            name.setText(m.name());
            kindBadge.setVisible(true);
            kindBadge.set(m.kind().displayName().toUpperCase(Locale.ROOT) + " · " + m.kind().id(), Widgets.kindColor(m.kind()));
            description.setText(m.description() == null ? " " : m.description());
            description.setVisible(m.description() != null);
            StringBuilder f = new StringBuilder();
            f.append(m.entries().size()).append(m.entries().size() == 1 ? " file · " : " files · ").append(Bytes.human(m.totalSize()));
            f.append(" · created ").append(m.created().replace('T', ' ').replace("Z", " UTC"));
            if (m.modified() != null) f.append(" · re-sealed ").append(m.modified().replace('T', ' ').replace("Z", " UTC"));
            String tool = m.createdByString("tool");
            if (tool != null) {
                f.append(" · by ").append(tool);
                if (m.createdByString("version") != null) f.append(' ').append(m.createdByString("version"));
            }
            if (m.createdByString("author") != null) f.append(" (").append(m.createdByString("author")).append(')');
            facts.setText(f.toString());
            String tags = m.tags() == null || m.tags().isEmpty() ? "" : "   #" + String.join("  #", m.tags());
            idLine.setText("id " + m.id() + tags);
        } else {
            name.setText(reader.path().getFileName().toString());
            kindBadge.setVisible(false);
            description.setText("The manifest is missing or broken, so the files can't be checked.");
            description.setVisible(true);
            facts.setText(" ");
            idLine.setText(" ");
        }
        kindArea.removeAll();
        if (m != null) {
            JComponent k = KindPanels.create(reader, window);
            if (k != null) kindArea.add(k, BorderLayout.CENTER);
        }
        search.setText("");
        rebuildTree();
        long bad = r.entries().values().stream().filter(e -> !e.status().ok()).count();
        counts.setText(ok + " verified" + (bad > 0 ? " · " + bad + " with problems" : "") + "  ·  select several with Ctrl or Shift");
        if (m != null) preview.showManifest(reader);
        else preview.clear("This crate has no readable manifest.");
        boolean canExtract = m != null;
        extractAll.setEnabled(canExtract);
        extractAll.setKind(r.isVerified() ? Widgets.Kind.PRIMARY : Widgets.Kind.DANGER);
        extractAll.setText(r.isVerified() ? "Extract all…" : "Extract anyway…");
        reseal.setEnabled(m != null);
        compare.setEnabled(m != null);
        manifestButton.setEnabled(true);
        revalidate();
        repaint();
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------------------------------------------ tree

    /** A row in the tree: a file (path set) or a folder (prefix ending in /). */
    record Node(String label, String path, boolean folder, VerificationReport.EntryResult result, long size) {
        @Override
        public String toString() {
            return label;
        }
    }

    private void rebuildTree() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(new Node("files", CratePaths.FILES_PREFIX, true, null, 0));
        if (crate != null) {
            String q = search.getText().strip().toLowerCase(Locale.ROOT);
            Map<String, VerificationReport.EntryResult> results = crate.report().entries();
            Set<String> paths = new LinkedHashSet<>(results.keySet());
            if (crate.manifest() != null) for (CrateEntry e : crate.manifest().entries()) paths.add(e.path());
            List<String> sorted = new ArrayList<>(paths);
            sorted.sort(String.CASE_INSENSITIVE_ORDER);
            for (String p : sorted) {
                if (!q.isEmpty() && !p.toLowerCase(Locale.ROOT).contains(q)) continue;
                VerificationReport.EntryResult r = results.get(p);
                String rel = p.startsWith(CratePaths.FILES_PREFIX) ? p.substring(CratePaths.FILES_PREFIX.length()) : p;
                String[] parts = rel.split("/");
                DefaultMutableTreeNode at = root;
                StringBuilder prefix = new StringBuilder(CratePaths.FILES_PREFIX);
                for (int i = 0; i < parts.length - 1; i++) {
                    prefix.append(parts[i]).append('/');
                    at = child(at, parts[i], prefix.toString());
                }
                long size = r != null && r.expected() != null ? r.expected().size() : r != null ? r.actualSize() : 0;
                at.add(new DefaultMutableTreeNode(new Node(parts[parts.length - 1], p, false, r, size)));
            }
        }
        model.setRoot(root);
        int rows = 0;
        for (int i = 0; i < tree.getRowCount() && rows < 2000; i++, rows++) {
            TreePath tp = tree.getPathForRow(i);
            DefaultMutableTreeNode n = (DefaultMutableTreeNode) tp.getLastPathComponent();
            boolean filtering = !search.getText().isBlank();
            if (n.getChildCount() > 0 && (filtering || tp.getPathCount() <= 2)) tree.expandRow(i);
        }
    }

    private static DefaultMutableTreeNode child(DefaultMutableTreeNode parent, String name, String prefix) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            DefaultMutableTreeNode c = (DefaultMutableTreeNode) parent.getChildAt(i);
            if (((Node) c.getUserObject()).folder() && ((Node) c.getUserObject()).label().equals(name)) return c;
        }
        DefaultMutableTreeNode c = new DefaultMutableTreeNode(new Node(name, prefix, true, null, 0));
        parent.add(c);
        return c;
    }

    private void onSelect() {
        TreePath[] sel = tree.getSelectionPaths();
        extractSelected.setEnabled(sel != null && sel.length > 0 && crate != null && crate.manifest() != null);
        if (sel == null || sel.length != 1 || crate == null) return;
        Node n = (Node) ((DefaultMutableTreeNode) sel[0].getLastPathComponent()).getUserObject();
        if (!n.folder()) preview.show(crate, n.path(), n.result());
    }

    /** True when a folder holds any file that failed. */
    private static boolean anyBad(DefaultMutableTreeNode n) {
        for (int i = 0; i < n.getChildCount(); i++) {
            DefaultMutableTreeNode c = (DefaultMutableTreeNode) n.getChildAt(i);
            Node node = (Node) c.getUserObject();
            if (node.folder() ? anyBad(c) : node.result() == null || !node.result().status().ok()) return true;
        }
        return false;
    }

    private final class Renderer extends DefaultTreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private final Icon ok = RoseIcons.status(RoseIcons.Glyph.CHECK, RoseTheme.Palette::clear, 16);
        private final Icon bad = RoseIcons.status(RoseIcons.Glyph.CROSS, RoseTheme.Palette::thunder, 16);
        private final Icon untracked = RoseIcons.status(RoseIcons.Glyph.WARN, RoseTheme.Palette::sunset, 16);
        private final Icon folder = RoseIcons.folder(16);

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded, boolean leaf, int row, boolean focus) {
            super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, false);
            RoseTheme.Palette p = RoseTheme.p();
            DefaultMutableTreeNode dn = (DefaultMutableTreeNode) value;
            Node n = (Node) dn.getUserObject();
            setOpaque(false);
            setBackgroundNonSelectionColor(p.night2());
            setBackgroundSelectionColor(p.night3());
            setBorderSelectionColor(p.night3());
            setTextNonSelectionColor(p.petal2());
            setTextSelectionColor(p.petal3());
            setFont(RoseTheme.ui(13));
            if (n.folder()) {
                setIcon(folder);
                boolean b = anyBad(dn);
                setText(b ? "<html>" + escape(n.label()) + " <font color='" + hex(p.thunder()) + "'>●</font></html>" : n.label());
            } else {
                VerificationReport.Status s = n.result() == null ? VerificationReport.Status.NOT_CHECKED : n.result().status();
                setIcon(switch (s) {
                    case OK -> ok;
                    case UNTRACKED_ENTRY, NOT_CHECKED -> untracked;
                    default -> bad;
                });
                String size = n.size() > 0 ? Bytes.human(n.size()) : "";
                String note = s.ok() ? "" : " · " + PreviewPane.statusText(s).toLowerCase(Locale.ROOT);
                Function<RoseTheme.Palette, Color> noteColor = PreviewPane.statusColor(s);
                setText("<html>" + escape(n.label()) + "&nbsp;&nbsp;<font color='" + hex(p.petal0()) + "'>" + size + "</font>"
                        + (note.isEmpty() ? "" : "<font color='" + hex(noteColor.apply(p)) + "'>" + note + "</font>") + "</html>");
            }
            return this;
        }
    }

    static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    // ------------------------------------------------------------------------------------------------ extraction

    private void extract(boolean selectedOnly) {
        if (crate == null || crate.manifest() == null) return;
        List<String> selection = null;
        if (selectedOnly) {
            selection = new ArrayList<>();
            TreePath[] sel = tree.getSelectionPaths();
            if (sel == null) return;
            for (TreePath tp : sel) {
                Node n = (Node) ((DefaultMutableTreeNode) tp.getLastPathComponent()).getUserObject();
                selection.add(n.path());
            }
        }
        VerificationReport r = crate.report();
        boolean allowTampered = false;
        if (!r.isVerified()) {
            Object[] options = {"Extract anyway", "Cancel"};
            int choice = JOptionPane.showOptionDialog(window,
                    "<html><body style='width:380px'><b>This crate failed verification.</b><br><br>"
                            + r.errors().size() + " problem(s) were found, starting with: "
                            + escape(r.errors().get(0).code().title() + (r.errors().get(0).path() == null ? "" : " (" + r.errors().get(0).path() + ")"))
                            + ".<br><br>Its files may have been changed after it was sealed. Extract them only if you trust where the crate came from."
                            + " Untracked and unsafe entries are never extracted.</body></html>",
                    "Tampered crate", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
            if (choice != 0) return;
            allowTampered = true;
        }
        JFileChooser fc = new JFileChooser(crate.path().toAbsolutePath().getParent().toFile());
        fc.setDialogTitle(selectedOnly ? "Extract the selected files into…" : "Extract the crate into…");
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setApproveButtonText("Extract here");
        if (fc.showDialog(window, "Extract here") != JFileChooser.APPROVE_OPTION) return;
        Path target = fc.getSelectedFile().toPath();
        boolean overwrite = false;
        try {
            if (Files.isDirectory(target)) {
                try (var s = Files.list(target)) {
                    if (s.findAny().isPresent()) {
                        int c = JOptionPane.showConfirmDialog(window, "The folder isn't empty. Replace files that already exist there?",
                                "Replace existing files?", JOptionPane.YES_NO_CANCEL_OPTION);
                        if (c == JOptionPane.CANCEL_OPTION || c == JOptionPane.CLOSED_OPTION) return;
                        overwrite = c == JOptionPane.YES_OPTION;
                    }
                }
            }
        } catch (IOException ignored) {
            // the folder will be created or the extraction will report the problem
        }
        List<String> sel = selection;
        CrateReader.ExtractOptions opts = new CrateReader.ExtractOptions(allowTampered, overwrite);
        CrateReader reader = crate;
        window.setBusy("Extracting…");
        new SwingWorker<CrateReader.ExtractResult, Void>() {
            @Override
            protected CrateReader.ExtractResult doInBackground() throws Exception {
                return reader.extract(target, sel, opts);
            }

            @Override
            protected void done() {
                window.setBusy(null);
                try {
                    CrateReader.ExtractResult x = get();
                    StringBuilder sb = new StringBuilder("<html><body style='width:360px'>Extracted <b>" + x.written().size() + "</b> file(s) to "
                            + escape(target.toString()) + ".");
                    if (!x.skippedExisting().isEmpty()) sb.append("<br>Kept ").append(x.skippedExisting().size()).append(" existing file(s).");
                    if (!x.refused().isEmpty()) {
                        sb.append("<br><br><b>Not extracted:</b>");
                        x.refused().entrySet().stream().limit(8).forEach(en -> sb.append("<br>").append(escape(en.getKey())).append(": ").append(escape(en.getValue())));
                        if (x.refused().size() > 8) sb.append("<br>… and ").append(x.refused().size() - 8).append(" more");
                    }
                    sb.append("</body></html>");
                    Object[] options = {"Open folder", "Close"};
                    int c = JOptionPane.showOptionDialog(window, sb.toString(), "Extracted", JOptionPane.DEFAULT_OPTION,
                            x.clean() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.WARNING_MESSAGE, null, options, options[1]);
                    if (c == 0 && Desktop.isDesktopSupported()) Desktop.getDesktop().open(target.toFile());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException | IOException e) {
                    Throwable c = e instanceof ExecutionException ? e.getCause() : e;
                    window.error("Extraction stopped", c.getMessage());
                }
            }
        }.execute();
    }

    /** Used by kind panels: GridBag helper for label/value rows. */
    static void row(JPanel p, int y, String label, String value) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = y;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(1, 0, 1, 10);
        p.add(Widgets.label(label, 12.5f, RoseTheme.Palette::petal1), c);
        c.gridx = 1;
        c.weightx = 1;
        c.insets = new Insets(1, 0, 1, 0);
        p.add(Widgets.label(value == null ? "—" : value, 12.5f, RoseTheme.Palette::petal2), c);
    }
}
