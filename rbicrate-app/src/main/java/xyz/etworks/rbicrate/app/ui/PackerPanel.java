package xyz.etworks.rbicrate.app.ui;

import xyz.etworks.rbicrate.Bytes;
import xyz.etworks.rbicrate.CrateEntry;
import xyz.etworks.rbicrate.CrateKind;
import xyz.etworks.rbicrate.CrateManifest;
import xyz.etworks.rbicrate.CratePacker;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.IgnoreRules;
import xyz.etworks.rbicrate.VerificationReport;
import xyz.etworks.rbicrate.app.AppInfo;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.TransferHandler;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Packer and Re-Seal mode: drag files and folders in, choose the kind, write a description and tags, pick which
 * ignore rules apply, and seal. Re-sealing opens an existing crate, lets you drop or add files and edit its
 * details, and writes a new revision with fresh hashes through the same atomic write.
 */
public final class PackerPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    /** A row in the file list: a file or folder added from disk, or a file already in the crate being re-sealed. */
    record Row(Path disk, CrateEntry existing, boolean removed) {
        String label() {
            if (existing != null) return existing.relativePath();
            return disk.getFileName() == null ? disk.toString() : disk.getFileName().toString();
        }
    }

    private final MainWindow window;
    private final JLabel title = Widgets.heading("Pack a crate", 22);
    private final JLabel subtitle = Widgets.label("Drop files or folders here. Everything is hashed with SHA-256 and sealed into one .rbicrate.",
            13, RoseTheme.Palette::petal1);
    private final DefaultListModel<Row> rows = new DefaultListModel<>();
    private final JList<Row> list = new JList<>(rows);
    private final JComboBox<CrateKind> kind = new JComboBox<>(CrateKind.values());
    private final JTextField name = new JTextField();
    private final JTextArea description = new JTextArea(3, 20);
    private final JTextField tags = new JTextField();
    private final DefaultTableModel meta = new DefaultTableModel(new Object[]{"Key", "Value"}, 0);
    private final JTable metaTable = new JTable(meta);
    private final JCheckBox gitignore = new JCheckBox(".gitignore rules", true);
    private final JCheckBox osJunk = new JCheckBox("OS junk (.DS_Store, Thumbs.db…)", true);
    private final JCheckBox buildCaches = new JCheckBox("Build caches (build/, node_modules/, Library/…)", true);
    private final JTextField output = new JTextField();
    private final JProgressBar progress = new JProgressBar();
    private final JLabel progressText = Widgets.label(" ", 12, RoseTheme.Palette::petal1);
    private final JLabel listInfo = Widgets.label(" ", 12, RoseTheme.Palette::petal1);
    private final Widgets.RoseButton packButton = Widgets.primary("Pack crate");
    private final Widgets.RoseButton saveAsButton = Widgets.quiet("Save as new file…");
    private Path resealing;
    private boolean resealForce;

    public PackerPanel(MainWindow window) {
        super(new BorderLayout(16, 12));
        this.window = window;
        setOpaque(false);

        JPanel head = Widgets.clear(null);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        title.setAlignmentX(LEFT_ALIGNMENT);
        subtitle.setAlignmentX(LEFT_ALIGNMENT);
        head.add(title);
        head.add(Box.createVerticalStrut(4));
        head.add(subtitle);
        add(head, BorderLayout.NORTH);

        // ------------------------------------------------ files
        JPanel files = Widgets.card(new BorderLayout(0, 8));
        files.add(Widgets.caption("Files"), BorderLayout.NORTH);
        list.setCellRenderer(new RowRenderer());
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        list.setFixedCellHeight(26);
        list.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        list.setTransferHandler(new DropHandler());
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) toggleRemoved();
            }
        });
        JScrollPane ls = Widgets.scroll(list);
        ls.setBorder(RoseTheme.line(0));
        ls.setTransferHandler(new DropHandler());
        files.add(ls, BorderLayout.CENTER);
        JPanel fileButtons = Widgets.clear(new BorderLayout());
        JPanel fb = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 6, 0));
        Widgets.RoseButton addFiles = Widgets.quiet("Add files…");
        Widgets.RoseButton addFolder = Widgets.quiet("Add folder…");
        Widgets.RoseButton remove = Widgets.quiet("Remove");
        remove.setToolTipText("Take the selected rows out (files already in a crate can be double-clicked to keep them again)");
        addFiles.addActionListener(e -> choose(false));
        addFolder.addActionListener(e -> choose(true));
        remove.addActionListener(e -> removeSelected());
        fb.add(addFiles);
        fb.add(addFolder);
        fb.add(remove);
        fileButtons.add(fb, BorderLayout.WEST);
        fileButtons.add(listInfo, BorderLayout.SOUTH);
        listInfo.setBorder(BorderFactory.createEmptyBorder(6, 2, 0, 0));
        files.add(fileButtons, BorderLayout.SOUTH);

        // ------------------------------------------------ details
        JPanel details = Widgets.card(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.anchor = GridBagConstraints.NORTHWEST;
        int y = 0;
        c.gridy = y++;
        details.add(Widgets.caption("Kind"), c);
        kind.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                super.getListCellRendererComponent(l, v, i, sel, focus);
                if (v instanceof CrateKind k) setText(k.displayName() + "  ·  " + k.id());
                return this;
            }
        });
        kind.addActionListener(e -> suggestMeta());
        c.gridy = y++;
        details.add(kind, c);
        c.gridy = y++;
        details.add(Widgets.caption("Name"), c);
        c.gridy = y++;
        details.add(name, c);
        c.gridy = y++;
        details.add(Widgets.caption("Description"), c);
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        description.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        JScrollPane ds = Widgets.scroll(description);
        ds.setBorder(RoseTheme.line(0));
        ds.setPreferredSize(new Dimension(200, 70));
        c.gridy = y++;
        details.add(ds, c);
        c.gridy = y++;
        details.add(Widgets.caption("Tags (comma separated)"), c);
        c.gridy = y++;
        details.add(tags, c);
        c.gridy = y++;
        JPanel metaHead = Widgets.clear(new BorderLayout());
        metaHead.add(Widgets.caption("Metadata"), BorderLayout.WEST);
        JPanel mb = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 4, 4));
        Widgets.RoseButton addMeta = Widgets.quiet("+");
        addMeta.setToolTipText("Add a metadata row");
        Widgets.RoseButton delMeta = Widgets.quiet("−");
        delMeta.setToolTipText("Remove the selected metadata row");
        addMeta.addActionListener(e -> meta.addRow(new Object[]{"", ""}));
        delMeta.addActionListener(e -> {
            int r = metaTable.getSelectedRow();
            if (metaTable.isEditing()) metaTable.getCellEditor().stopCellEditing();
            if (r >= 0) meta.removeRow(r);
        });
        mb.add(addMeta);
        mb.add(delMeta);
        metaHead.add(mb, BorderLayout.EAST);
        details.add(metaHead, c);
        metaTable.setRowHeight(24);
        metaTable.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        metaTable.setFillsViewportHeight(true);
        JScrollPane ms = Widgets.scroll(metaTable);
        ms.setBorder(RoseTheme.line(0));
        ms.setPreferredSize(new Dimension(200, 110));
        c.gridy = y++;
        details.add(ms, c);
        c.gridy = y++;
        details.add(Widgets.caption("Leave out"), c);
        for (JCheckBox b : new JCheckBox[]{gitignore, osJunk, buildCaches}) {
            b.setOpaque(false);
            RoseTheme.fg(b, RoseTheme.Palette::petal2);
            b.addActionListener(e -> updateInfo());
            c.gridy = y++;
            details.add(b, c);
        }
        c.gridy = y++;
        c.weighty = 1;
        details.add(Box.createVerticalGlue(), c);

        JPanel middle = Widgets.clear(new GridLayout(1, 2, 16, 0));
        middle.add(files);
        JScrollPane detailScroll = Widgets.scroll(details);
        detailScroll.setOpaque(false);
        detailScroll.getViewport().setOpaque(false);
        middle.add(detailScroll);
        add(middle, BorderLayout.CENTER);

        // ------------------------------------------------ output and actions
        JPanel bottom = Widgets.card(new BorderLayout(10, 6));
        JPanel out = Widgets.clear(new BorderLayout(8, 0));
        out.add(Widgets.label("Save to", 13, RoseTheme.Palette::petal1), BorderLayout.WEST);
        out.add(output, BorderLayout.CENTER);
        Widgets.RoseButton browse = Widgets.quiet("Browse…");
        browse.addActionListener(e -> chooseOutput());
        out.add(browse, BorderLayout.EAST);
        bottom.add(out, BorderLayout.NORTH);
        JPanel prog = Widgets.clear(new BorderLayout(8, 0));
        progress.setPreferredSize(new Dimension(200, 8));
        progress.setBorderPainted(false);
        progress.setVisible(false);
        prog.add(progress, BorderLayout.CENTER);
        prog.add(progressText, BorderLayout.SOUTH);
        bottom.add(prog, BorderLayout.CENTER);
        JPanel act = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        saveAsButton.setVisible(false);
        saveAsButton.addActionListener(e -> {
            chooseOutput();
            if (!output.getText().isBlank() && !Path.of(output.getText()).equals(resealing)) run();
        });
        packButton.addActionListener(e -> run());
        act.add(saveAsButton);
        act.add(packButton);
        bottom.add(act, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        reset();
    }

    /** Back to an empty new crate. */
    public void reset() {
        resealing = null;
        resealForce = false;
        rows.clear();
        name.setText("");
        description.setText("");
        tags.setText("");
        meta.setRowCount(0);
        kind.setSelectedItem(CrateKind.GENERIC);
        output.setText("");
        title.setText("Pack a crate");
        subtitle.setText("Drop files or folders here. Everything is hashed with SHA-256 and sealed into one .rbicrate.");
        packButton.setText("Pack crate");
        saveAsButton.setVisible(false);
        updateInfo();
    }

    /** Adds files or folders from disk (drag and drop, the Explorer menu, or the buttons). */
    public void addPaths(List<Path> paths) {
        for (Path p : paths) {
            Path abs = p.toAbsolutePath().normalize();
            boolean dup = false;
            for (int i = 0; i < rows.size(); i++) if (abs.equals(rows.get(i).disk())) dup = true;
            if (!dup && Files.exists(abs)) rows.addElement(new Row(abs, null, false));
        }
        if (resealing == null && name.getText().isBlank() && !rows.isEmpty() && rows.get(0).disk() != null) {
            Path first = rows.get(0).disk();
            String n = first.getFileName() == null ? "crate" : first.getFileName().toString();
            if (Files.isRegularFile(first) && n.contains(".")) n = n.substring(0, n.lastIndexOf('.'));
            name.setText(n);
            if (output.getText().isBlank() && first.getParent() != null) output.setText(first.getParent().resolve(n + ".rbicrate").toString());
        }
        if (resealing == null) guessKind();
        updateInfo();
    }

    /** Loads an existing crate for re-sealing. */
    public void loadForReseal(Path crate, boolean force) {
        reset();
        try (CrateReader r = CrateReader.open(crate)) {
            CrateManifest m = r.manifest();
            if (m == null) {
                window.error("Can't re-seal", "This crate has no valid manifest.");
                return;
            }
            if (!r.report().isVerified()) {
                int c = JOptionPane.showConfirmDialog(window, "<html><body style='width:360px'><b>This crate failed verification.</b><br><br>"
                                + "Re-sealing writes fresh hashes for what is in it now, which would seal in any changes made after it was packed. "
                                + "Untracked files are dropped. Continue only if you have checked the files.</body></html>",
                        "Re-seal a tampered crate?", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (c != JOptionPane.YES_OPTION) return;
                force = true;
            }
            resealing = crate;
            resealForce = force;
            kind.setSelectedItem(m.kind());
            name.setText(m.name());
            description.setText(m.description() == null ? "" : m.description());
            tags.setText(m.tags() == null ? "" : String.join(", ", m.tags()));
            meta.setRowCount(0);
            if (m.meta() != null) {
                for (Map.Entry<String, Object> e : m.meta().entrySet()) {
                    if (e.getKey().equals("legacyFormat")) continue;
                    meta.addRow(new Object[]{e.getKey(), e.getValue() instanceof String s ? s : xyz.etworks.rbicrate.CrateJson.writeCompact(e.getValue())});
                }
            }
            for (CrateEntry e : m.entries()) {
                VerificationReport.EntryResult er = r.report().result(e.path());
                if (er != null && er.status() == VerificationReport.Status.MISSING_ENTRY) continue;
                rows.addElement(new Row(null, e, false));
            }
            output.setText(crate.toString());
            title.setText("Re-seal " + crate.getFileName());
            subtitle.setText("Add or drop files and edit the details. Re-sealing keeps the creation date and writes a new id, a modified time and fresh hashes.");
            packButton.setText("Re-seal in place");
            saveAsButton.setVisible(true);
            updateInfo();
        } catch (IOException e) {
            window.error("Can't re-seal", e.getMessage());
        }
    }

    private void guessKind() {
        if (kind.getSelectedItem() != CrateKind.GENERIC) return;
        for (int i = 0; i < rows.size(); i++) {
            Path p = rows.get(i).disk();
            if (p == null) continue;
            String n = p.getFileName() == null ? "" : p.getFileName().toString().toLowerCase(Locale.ROOT);
            if (n.endsWith(".quill.json")) {
                kind.setSelectedItem(CrateKind.QUILL_DOC);
                return;
            }
            if (Files.isDirectory(p)) {
                if (hasEnding(p, ".quill.json")) kind.setSelectedItem(CrateKind.QUILL_DOC);
                else if (Files.isRegularFile(p.resolve("server.properties"))) kind.setSelectedItem(CrateKind.MC_BACKUP);
                else if (Files.exists(p.resolve(p.getFileName() + ".meta")) || Files.isDirectory(p.resolve("Assets")) || hasMeta(p)) kind.setSelectedItem(CrateKind.VRC_BUNDLE);
                else if (Files.isDirectory(p.resolve(".git")) || Files.isRegularFile(p.resolve("build.gradle.kts"))
                        || Files.isRegularFile(p.resolve("pom.xml")) || Files.isRegularFile(p.resolve("package.json"))) kind.setSelectedItem(CrateKind.PROJECT_ARCHIVE);
                if (kind.getSelectedItem() != CrateKind.GENERIC) return;
            }
        }
    }

    private static boolean hasMeta(Path dir) {
        return hasEnding(dir, ".meta");
    }

    private static boolean hasEnding(Path dir, String ending) {
        try (var s = Files.list(dir)) {
            return s.anyMatch(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(ending));
        } catch (IOException e) {
            return false;
        }
    }

    /** Puts the usual keys for the chosen kind into the metadata table. */
    private void suggestMeta() {
        CrateKind k = (CrateKind) kind.getSelectedItem();
        if (k == null) return;
        List<String> keys = switch (k) {
            case QUILL_DOC -> List.of("primaryFile");
            case MC_BACKUP -> List.of("mcVersion", "serverSoftware", "backupType");
            case RICE_PACK -> List.of("targetOs", "desktop");
            default -> List.of();
        };
        for (String key : keys) {
            boolean have = false;
            for (int r = 0; r < meta.getRowCount(); r++) if (key.equals(meta.getValueAt(r, 0))) have = true;
            if (!have) meta.addRow(new Object[]{key, key.equals("backupType") ? "manual" : ""});
        }
    }

    private void choose(boolean folders) {
        JFileChooser fc = new JFileChooser();
        fc.setMultiSelectionEnabled(true);
        fc.setFileSelectionMode(folders ? JFileChooser.DIRECTORIES_ONLY : JFileChooser.FILES_ONLY);
        fc.setDialogTitle(folders ? "Add folders" : "Add files");
        if (fc.showDialog(window, "Add") != JFileChooser.APPROVE_OPTION) return;
        List<Path> ps = new ArrayList<>();
        for (File f : fc.getSelectedFiles()) ps.add(f.toPath());
        addPaths(ps);
    }

    private void chooseOutput() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Save the crate as");
        String current = output.getText().strip();
        if (!current.isEmpty()) fc.setSelectedFile(new File(current));
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("RBI crates (*.rbicrate)", "rbicrate"));
        if (fc.showSaveDialog(window) != JFileChooser.APPROVE_OPTION) return;
        String p = fc.getSelectedFile().getPath();
        if (!p.toLowerCase(Locale.ROOT).endsWith(".rbicrate")) p += ".rbicrate";
        output.setText(p);
    }

    private void removeSelected() {
        int[] sel = list.getSelectedIndices();
        for (int i = sel.length - 1; i >= 0; i--) {
            Row r = rows.get(sel[i]);
            if (r.existing() != null) rows.set(sel[i], new Row(null, r.existing(), true));
            else rows.remove(sel[i]);
        }
        updateInfo();
    }

    private void toggleRemoved() {
        int i = list.getSelectedIndex();
        if (i < 0) return;
        Row r = rows.get(i);
        if (r.existing() != null) rows.set(i, new Row(null, r.existing(), !r.removed()));
        updateInfo();
    }

    private void updateInfo() {
        int added = 0, kept = 0, dropped = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.disk() != null) added++;
            else if (r.removed()) dropped++;
            else kept++;
        }
        if (resealing != null) listInfo.setText(kept + " kept · " + dropped + " dropped · " + added + " added from disk · double-click a row to keep or drop it");
        else listInfo.setText(rows.isEmpty() ? "Nothing yet: drop files or folders above." : added + " item(s) · folders are walked with the rules on the right");
        packButton.setEnabled(!rows.isEmpty() && (resealing == null ? added > 0 : kept + added > 0));
    }

    private IgnoreRules rules() {
        return IgnoreRules.defaults().withGitignore(gitignore.isSelected()).withOsJunk(osJunk.isSelected()).withBuildCaches(buildCaches.isSelected());
    }

    private Map<String, Object> metaMap() {
        if (metaTable.isEditing()) metaTable.getCellEditor().stopCellEditing();
        Map<String, Object> m = new LinkedHashMap<>();
        for (int r = 0; r < meta.getRowCount(); r++) {
            String k = String.valueOf(meta.getValueAt(r, 0)).strip();
            String v = String.valueOf(meta.getValueAt(r, 1)).strip();
            if (k.isEmpty() || v.isEmpty()) continue;
            Object value = v;
            if ((v.startsWith("[") || v.startsWith("{"))) {
                try {
                    value = xyz.etworks.rbicrate.CrateJson.parse(v);
                } catch (RuntimeException ignored) {
                    // keep as text
                }
            }
            m.put(k, value);
        }
        return m;
    }

    private List<String> tagList() {
        List<String> t = new ArrayList<>();
        for (String s : tags.getText().split(",")) {
            String x = s.strip();
            if (!x.isEmpty() && !t.contains(x)) t.add(x);
        }
        return t;
    }

    private void run() {
        String out = output.getText().strip();
        if (out.isEmpty()) {
            chooseOutput();
            out = output.getText().strip();
            if (out.isEmpty()) return;
        }
        if (!out.toLowerCase(Locale.ROOT).endsWith(".rbicrate")) out += ".rbicrate";
        Path target = Path.of(out);
        boolean inPlace = resealing != null && target.toAbsolutePath().equals(resealing.toAbsolutePath());
        if (!inPlace && Files.exists(target)) {
            int c = JOptionPane.showConfirmDialog(window, target.getFileName() + " already exists. Replace it?", "Replace crate?",
                    JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (c != JOptionPane.YES_OPTION) return;
        }
        String n = name.getText().strip();
        if (n.isEmpty()) {
            String fn = target.getFileName().toString();
            n = fn.substring(0, fn.length() - ".rbicrate".length());
        }
        List<Row> snapshot = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) snapshot.add(rows.get(i));
        CrateKind k = (CrateKind) kind.getSelectedItem();
        String desc = description.getText();
        List<String> tl = tagList();
        Map<String, Object> mm = metaMap();
        IgnoreRules rules = rules();
        Path source = resealing;
        boolean force = resealForce;
        String finalName = n;

        packButton.setEnabled(false);
        saveAsButton.setEnabled(false);
        progress.setVisible(true);
        progress.setIndeterminate(true);
        progressText.setText("Collecting files…");
        new SwingWorker<CratePacker.PackResult, String[]>() {
            @Override
            protected CratePacker.PackResult doInBackground() throws Exception {
                CratePacker p = source != null ? CratePacker.reseal(source, force) : CratePacker.create();
                p.kind(k).name(finalName).description(desc).tags(tl).meta(mm);
                if (source == null) p.createdBy(AppInfo.NAME, AppInfo.version(), null);
                long diskItems = snapshot.stream().filter(r -> r.disk() != null).count();
                boolean singleFolder = diskItems == 1 && snapshot.stream().anyMatch(r -> r.disk() != null && Files.isDirectory(r.disk()));
                for (Row r : snapshot) {
                    if (r.existing() != null) {
                        if (r.removed()) p.remove(r.existing().relativePath());
                        continue;
                    }
                    Path d = r.disk();
                    if (Files.isDirectory(d)) {
                        p.addDirectory(d, singleFolder && source == null ? "" : d.getFileName().toString(), rules);
                    } else {
                        p.addFile(d, d.getFileName().toString());
                    }
                }
                if (k == CrateKind.QUILL_DOC && !mm.containsKey("primaryFile")) {
                    // EDX Quill opens the .quill.json copy best, then .docx
                    for (String ext : List.of(".quill.json", ".docx", ".txt")) {
                        String found = p.paths().stream().filter(x -> x.toLowerCase(Locale.ROOT).endsWith(ext)).findFirst().orElse(null);
                        if (found != null) {
                            p.putMeta("primaryFile", found);
                            break;
                        }
                    }
                }
                p.progress((phase, done, total, path) -> publish(new String[]{phase, String.valueOf(done), String.valueOf(total), path == null ? "" : path}));
                return p.pack(target);
            }

            @Override
            protected void process(List<String[]> chunks) {
                String[] last = chunks.get(chunks.size() - 1);
                int done = Integer.parseInt(last[1]), total = Integer.parseInt(last[2]);
                progress.setIndeterminate(false);
                progress.setMaximum(Math.max(1, total));
                progress.setValue(done);
                progressText.setText(last[0] + " " + done + "/" + total + (last[3].isEmpty() ? "" : "  " + last[3]));
            }

            @Override
            protected void done() {
                progress.setVisible(false);
                saveAsButton.setEnabled(true);
                updateInfo();
                try {
                    CratePacker.PackResult r = get();
                    progressText.setText("Sealed " + r.files() + " file(s), " + Bytes.human(r.bytes()) + " → " + r.crate().getFileName() + " · verified");
                    window.openCrate(r.crate());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    progressText.setText(" ");
                    Throwable c = e.getCause();
                    window.error(source != null ? "Re-seal failed" : "Packing failed", c.getMessage() == null ? c.toString() : c.getMessage());
                }
            }
        }.execute();
    }

    // ------------------------------------------------------------------------------------------------ list look and drops

    private final class RowRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean sel, boolean focus) {
            super.getListCellRendererComponent(l, value, index, sel, false);
            Row r = (Row) value;
            RoseTheme.Palette p = RoseTheme.p();
            setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
            setFont(RoseTheme.ui(13));
            if (r.disk() != null) {
                boolean dir = Files.isDirectory(r.disk());
                setIcon(dir ? RoseIcons.folder(16) : RoseIcons.status(RoseIcons.Glyph.DOT, RoseTheme.Palette::bloom1, 16));
                setText("<html>" + esc(r.label()) + (dir ? "/" : "") + "&nbsp;&nbsp;<font color='" + ViewerPanel.hex(p.petal0()) + "'>"
                        + esc(r.disk().getParent() == null ? "" : r.disk().getParent().toString()) + "</font>"
                        + (resealing != null ? " <font color='" + ViewerPanel.hex(p.clear()) + "'>new</font>" : "") + "</html>");
            } else if (r.removed()) {
                setIcon(RoseIcons.status(RoseIcons.Glyph.CROSS, RoseTheme.Palette::thunder, 16));
                setText("<html><strike>" + esc(r.label()) + "</strike> <font color='" + ViewerPanel.hex(p.thunder()) + "'>dropped</font></html>");
            } else {
                setIcon(RoseIcons.status(RoseIcons.Glyph.CHECK, RoseTheme.Palette::clear, 16));
                setText("<html>" + esc(r.label()) + "&nbsp;&nbsp;<font color='" + ViewerPanel.hex(p.petal0()) + "'>" + Bytes.human(r.existing().size()) + "</font></html>");
            }
            setForeground(sel ? p.petal3() : p.petal2());
            setBackground(sel ? p.night3() : p.night2());
            return this;
        }
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Accepts files and folders dropped from the file manager. */
    final class DropHandler extends TransferHandler {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean canImport(TransferSupport s) {
            return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        public boolean importData(TransferSupport s) {
            if (!canImport(s)) return false;
            try {
                @SuppressWarnings("unchecked")
                List<File> files = (List<File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                List<Path> ps = new ArrayList<>();
                for (File f : files) ps.add(f.toPath());
                addPaths(ps);
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }

    JComponent focusTarget() {
        return name;
    }
}
