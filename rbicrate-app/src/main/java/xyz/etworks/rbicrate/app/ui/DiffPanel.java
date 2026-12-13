package xyz.etworks.rbicrate.app.ui;

import xyz.etworks.rbicrate.Bytes;
import xyz.etworks.rbicrate.CrateDiff;
import xyz.etworks.rbicrate.CrateEntry;
import xyz.etworks.rbicrate.IgnoreRules;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

/** Diff view: two crates, or a crate and a folder, side by side: added, removed and changed files by SHA-256. */
public final class DiffPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    private final MainWindow window;
    private final JTextField left = new JTextField();
    private final JTextField right = new JTextField();
    private final JCheckBox showUnchanged = new JCheckBox("Show unchanged files", false);
    private final JLabel summary = Widgets.label("Pick a crate on the left and a crate or folder on the right.", 13, RoseTheme.Palette::petal1);
    private final Model model = new Model();
    private final JTable table = new JTable(model);
    private CrateDiff diff;

    public DiffPanel(MainWindow window) {
        super(new BorderLayout(0, 12));
        this.window = window;
        setOpaque(false);

        JPanel head = Widgets.clear(null);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        JLabel t = Widgets.heading("Compare", 22);
        t.setAlignmentX(LEFT_ALIGNMENT);
        head.add(t);
        head.add(Box.createVerticalStrut(4));
        JLabel s = Widgets.label("Match files by path and SHA-256: what was added, removed or changed since a crate was sealed.", 13, RoseTheme.Palette::petal1);
        s.setAlignmentX(LEFT_ALIGNMENT);
        head.add(s);
        head.add(Box.createVerticalStrut(10));

        JPanel pick = Widgets.card(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 0, 3, 8);
        c.gridy = 0;
        pick.add(Widgets.label("Crate", 13, RoseTheme.Palette::petal1), c);
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        pick.add(left, c);
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        Widgets.RoseButton bl = Widgets.quiet("Crate…");
        bl.addActionListener(e -> pickInto(left, false));
        pick.add(bl, c);
        c.gridy = 1;
        pick.add(Widgets.label("With", 13, RoseTheme.Palette::petal1), c);
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        pick.add(right, c);
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        JPanel rb = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 6, 0));
        Widgets.RoseButton brc = Widgets.quiet("Crate…");
        brc.addActionListener(e -> pickInto(right, false));
        Widgets.RoseButton brf = Widgets.quiet("Folder…");
        brf.addActionListener(e -> pickInto(right, true));
        rb.add(brc);
        rb.add(brf);
        pick.add(rb, c);
        c.gridy = 2;
        c.gridx = 1;
        c.anchor = GridBagConstraints.WEST;
        JPanel opts = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        showUnchanged.setOpaque(false);
        RoseTheme.fg(showUnchanged, RoseTheme.Palette::petal2);
        showUnchanged.addActionListener(e -> fill());
        opts.add(showUnchanged);
        opts.add(Box.createHorizontalStrut(16));
        opts.add(Widgets.label("Folders use the default ignore rules (.gitignore, OS junk, build caches).", 12, RoseTheme.Palette::petal0));
        pick.add(opts, c);
        c.gridx = 2;
        c.anchor = GridBagConstraints.EAST;
        Widgets.RoseButton go = Widgets.primary("Compare");
        go.addActionListener(e -> compare());
        pick.add(go, c);
        pick.setAlignmentX(LEFT_ALIGNMENT);
        head.add(pick);
        add(head, BorderLayout.NORTH);

        JPanel results = Widgets.card(new BorderLayout(0, 8));
        table.setRowHeight(26);
        table.setShowGrid(false);
        table.setIntercellSpacing(new java.awt.Dimension(0, 0));
        table.setDefaultRenderer(Object.class, new Cell());
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(90);
        table.getColumnModel().getColumn(0).setMaxWidth(110);
        table.getColumnModel().getColumn(1).setPreferredWidth(360);
        table.getColumnModel().getColumn(2).setPreferredWidth(360);
        table.setFillsViewportHeight(true);
        JScrollPane sp = Widgets.scroll(table);
        sp.setBorder(RoseTheme.line(0));
        results.add(sp, BorderLayout.CENTER);
        results.add(summary, BorderLayout.SOUTH);
        add(results, BorderLayout.CENTER);
    }

    /** Fills in the sides and compares at once when both are known. */
    public void set(Path crate, Path other) {
        if (crate != null) left.setText(crate.toString());
        if (other != null) right.setText(other.toString());
        if (crate != null && other != null) compare();
    }

    private void pickInto(JTextField field, boolean folder) {
        JFileChooser fc = new JFileChooser();
        if (!field.getText().isBlank()) fc.setSelectedFile(Path.of(field.getText()).toFile());
        fc.setFileSelectionMode(folder ? JFileChooser.DIRECTORIES_ONLY : JFileChooser.FILES_ONLY);
        if (!folder) fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("RBI crates (*.rbicrate)", "rbicrate"));
        if (fc.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) field.setText(fc.getSelectedFile().getPath());
    }

    private void compare() {
        if (left.getText().isBlank() || right.getText().isBlank()) {
            summary.setText("Pick both sides first.");
            return;
        }
        Path a = Path.of(left.getText().strip());
        Path b = Path.of(right.getText().strip());
        if (!Files.isRegularFile(a)) {
            window.error("Can't compare", a + " is not a crate file.");
            return;
        }
        if (!Files.exists(b)) {
            window.error("Can't compare", b + " does not exist.");
            return;
        }
        window.setBusy("Comparing…");
        new SwingWorker<CrateDiff, Void>() {
            @Override
            protected CrateDiff doInBackground() throws Exception {
                return CrateDiff.compare(a, b, IgnoreRules.defaults());
            }

            @Override
            protected void done() {
                window.setBusy(null);
                try {
                    diff = get();
                    table.getColumnModel().getColumn(1).setHeaderValue(diff.leftLabel());
                    table.getColumnModel().getColumn(2).setHeaderValue(diff.rightLabel() + (Files.isDirectory(b) ? "  (folder on disk)" : ""));
                    table.getTableHeader().repaint();
                    fill();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    window.error("Can't compare", e.getCause().getMessage());
                }
            }
        }.execute();
    }

    private void fill() {
        if (diff == null) return;
        List<CrateDiff.Change> shown = new ArrayList<>();
        for (CrateDiff.Change ch : diff.changes()) if (showUnchanged.isSelected() || ch.type() != CrateDiff.Type.UNCHANGED) shown.add(ch);
        model.set(shown);
        RoseTheme.Palette p = RoseTheme.p();
        summary.setText(diff.isIdentical()
                ? "<html><font color='" + ViewerPanel.hex(p.clear()) + "'>Identical:</font> " + diff.unchanged().size() + " file(s), every hash the same.</html>"
                : "<html><font color='" + ViewerPanel.hex(p.clear()) + "'>" + diff.added().size() + " added</font> · <font color='"
                + ViewerPanel.hex(p.thunder()) + "'>" + diff.removed().size() + " removed</font> · <font color='"
                + ViewerPanel.hex(p.sunset()) + "'>" + diff.modified().size() + " changed</font> · " + diff.unchanged().size() + " unchanged</html>");
    }

    private static final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private List<CrateDiff.Change> rows = List.of();

        void set(List<CrateDiff.Change> rows) {
            this.rows = rows;
            fireTableDataChanged();
        }

        CrateDiff.Change at(int r) {
            return rows.get(r);
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return 3; }

        @Override
        public String getColumnName(int c) {
            return switch (c) {
                case 0 -> "Change";
                case 1 -> "Left";
                default -> "Right";
            };
        }

        @Override
        public Object getValueAt(int r, int c) {
            CrateDiff.Change ch = rows.get(r);
            return switch (c) {
                case 0 -> switch (ch.type()) {
                    case ADDED -> "+ added";
                    case REMOVED -> "− removed";
                    case MODIFIED -> "~ changed";
                    default -> "= same";
                };
                case 1 -> side(ch.left());
                default -> side(ch.right());
            };
        }

        private static String side(CrateEntry e) {
            if (e == null) return "";
            return e.relativePath() + "   " + Bytes.human(e.size()) + " · " + e.sha256().substring(0, 12);
        }
    }

    private final class Cell extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int r, int c) {
            super.getTableCellRendererComponent(t, v, sel, false, r, c);
            RoseTheme.Palette p = RoseTheme.p();
            CrateDiff.Change ch = model.at(r);
            Function<RoseTheme.Palette, Color> role = switch (ch.type()) {
                case ADDED -> RoseTheme.Palette::clear;
                case REMOVED -> RoseTheme.Palette::thunder;
                case MODIFIED -> RoseTheme.Palette::sunset;
                default -> RoseTheme.Palette::petal0;
            };
            Color tint = role.apply(p);
            boolean emptySide = (c == 1 && ch.left() == null) || (c == 2 && ch.right() == null);
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            setFont(c == 0 ? RoseTheme.uiBold(12.5f) : RoseTheme.mono(12.5f));
            Color base = sel ? p.night3() : p.night2();
            setBackground(emptySide ? p.night1() : ch.type() == CrateDiff.Type.UNCHANGED ? base : Widgets.mix(base, tint, p.dark() ? 0.10f : 0.08f));
            setForeground(c == 0 ? tint : ch.type() == CrateDiff.Type.UNCHANGED ? p.petal1() : p.petal2());
            return this;
        }
    }
}
