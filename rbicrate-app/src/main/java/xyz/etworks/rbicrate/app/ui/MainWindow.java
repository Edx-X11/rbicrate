package xyz.etworks.rbicrate.app.ui;

import xyz.etworks.rbicrate.app.AppInfo;
import xyz.etworks.rbicrate.app.WindowsShell;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.WindowConstants;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The RBI Crate window: a top bar with the three modes and the theme switch, and the mode in view below it. */
public final class MainWindow extends JFrame {
    private static final long serialVersionUID = 1L;

    private final CardLayout cards = new CardLayout();
    private final JPanel body = Widgets.clear(cards);
    private final ViewerPanel viewer = new ViewerPanel(this);
    private final PackerPanel packer = new PackerPanel(this);
    private final DiffPanel diffPanel = new DiffPanel(this);
    private final Widgets.RoseButton viewTab = new Widgets.RoseButton("Viewer", Widgets.Kind.TAB);
    private final Widgets.RoseButton packTab = new Widgets.RoseButton("Packer", Widgets.Kind.TAB);
    private final Widgets.RoseButton diffTab = new Widgets.RoseButton("Compare", Widgets.Kind.TAB);
    private final JLabel busy = Widgets.label(" ", 12.5f, RoseTheme.Palette::petal1);

    private MainWindow() {
        super(AppInfo.NAME);
        setIconImages(RoseIcons.appIcons());
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(980, 640));
        setSize(new Dimension(1240, 820));
        setLocationRelativeTo(null);

        JPanel root = Widgets.panel(new BorderLayout(), RoseTheme.Palette::night1);
        setContentPane(root);

        // ------------------------------------------------ top bar
        JPanel top = Widgets.panel(new BorderLayout(), RoseTheme.Palette::night0);
        top.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, RoseTheme.p().night3()),
                BorderFactory.createEmptyBorder(8, 18, 8, 14)));
        JPanel brand = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 8, 0));
        brand.add(new JLabel(new javax.swing.ImageIcon(RoseIcons.appIcon(28))));
        JLabel name = new JLabel(AppInfo.NAME);
        name.setFont(RoseTheme.heading(17));
        RoseTheme.fg(name, RoseTheme.Palette::petal2);
        brand.add(name);
        brand.add(Box.createHorizontalStrut(18));
        for (Widgets.RoseButton t : new Widgets.RoseButton[]{viewTab, packTab, diffTab}) brand.add(t);
        viewTab.addActionListener(e -> showCard("view"));
        packTab.addActionListener(e -> showCard("pack"));
        diffTab.addActionListener(e -> showCard("diff"));
        top.add(brand, BorderLayout.WEST);

        JPanel right = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.add(busy);
        Widgets.RoseButton open = Widgets.quiet("Open…");
        open.setToolTipText("Open a .rbicrate (Ctrl+O)");
        open.addActionListener(e -> chooseAndOpen());
        right.add(open);
        Widgets.RoseButton theme = new Widgets.RoseButton("", Widgets.Kind.QUIET);
        theme.setIcon(new ThemeIcon());
        theme.setBorder(BorderFactory.createEmptyBorder(7, 9, 7, 9));
        theme.setToolTipText("Switch between E_DX Rose and Rose Dawn (Ctrl+Shift+L)");
        theme.addActionListener(e -> RoseTheme.toggle());
        right.add(theme);
        top.add(right, BorderLayout.EAST);
        root.add(top, BorderLayout.NORTH);

        body.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        body.add(viewer, "view");
        body.add(packer, "pack");
        body.add(diffPanel, "diff");
        root.add(body, BorderLayout.CENTER);
        showCard("view");

        // drop crates anywhere to view them; other files go to the packer
        TransferHandler drop = new TransferHandler() {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean canImport(TransferSupport s) {
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            public boolean importData(TransferSupport s) {
                try {
                    @SuppressWarnings("unchecked")
                    List<File> files = (List<File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    open(files.stream().map(File::toPath).toList());
                    return true;
                } catch (Exception e) {
                    return false;
                }
            }
        };
        root.setTransferHandler(drop);
        viewer.setTransferHandler(drop);

        int mod = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_O, mod), "open", this::chooseAndOpen);
        bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_L, mod | KeyEvent.SHIFT_DOWN_MASK), "theme", RoseTheme::toggle);
        bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_1, mod), "view", () -> showCard("view"));
        bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_2, mod), "pack", () -> showCard("pack"));
        bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_3, mod), "diff", () -> showCard("diff"));

        RoseTheme.onChange(() -> top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, RoseTheme.p().night3()), BorderFactory.createEmptyBorder(8, 18, 8, 14))));

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                viewer.closeCrate();
                System.exit(0);
            }
        });
    }

    private static void bind(JComponent c, KeyStroke ks, String name, Runnable r) {
        c.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ks, name);
        c.getActionMap().put(name, new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    /** Starts the app on the Swing thread: {@code mode} is "view" (open files), "pack" (pack them) or null. */
    public static void launch(List<Path> files, String mode) {
        SwingUtilities.invokeLater(() -> {
            RoseTheme.install();
            MainWindow w = new MainWindow();
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_FILE)) {
                // macOS: double-clicking a crate while the app runs, or to start it
                Desktop.getDesktop().setOpenFileHandler(ev -> SwingUtilities.invokeLater(
                        () -> w.open(ev.getFiles().stream().map(File::toPath).toList())));
            }
            w.setVisible(true);
            if ("pack".equals(mode) && !files.isEmpty()) {
                w.showPacker();
                w.packer.addPaths(files);
            } else if (!files.isEmpty()) {
                w.open(files);
            }
            Thread t = new Thread(WindowsShell::ensureRegistered, "explorer-menu");
            t.setDaemon(true);
            t.start();
        });
    }

    /** Opens crates in the viewer; anything else goes to the packer. */
    public void open(List<Path> paths) {
        List<Path> others = new ArrayList<>();
        Path crate = null;
        for (Path p : paths) {
            if (Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".rbicrate") && crate == null) crate = p;
            else others.add(p);
        }
        if (crate != null) openCrate(crate);
        if (!others.isEmpty()) {
            if (crate == null) showPacker();
            packer.addPaths(others);
        }
    }

    public void openCrate(Path crate) {
        showCard("view");
        viewer.open(crate);
    }

    public void chooseAndOpen() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Open a crate");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("RBI crates (*.rbicrate)", "rbicrate"));
        if (viewer.crate() != null) fc.setCurrentDirectory(viewer.crate().path().toAbsolutePath().getParent().toFile());
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) openCrate(fc.getSelectedFile().toPath());
    }

    public void showPacker() {
        showCard("pack");
    }

    public void reseal(Path crate, boolean force) {
        showCard("pack");
        packer.loadForReseal(crate, force);
    }

    public void showDiff(Path crate, Path other) {
        showCard("diff");
        diffPanel.set(crate, other);
    }

    private void showCard(String card) {
        cards.show(body, card);
        viewTab.setActive(card.equals("view"));
        packTab.setActive(card.equals("pack"));
        diffTab.setActive(card.equals("diff"));
    }

    public void setCrateTitle(Path crate) {
        setTitle(crate.getFileName() + " · " + AppInfo.NAME);
    }

    /** Shows a short status in the top bar while work runs; {@code null} clears it. */
    public void setBusy(String text) {
        busy.setText(text == null ? " " : text);
        setCursor(text == null ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
    }

    public void error(String title, String message) {
        JOptionPane.showMessageDialog(this, "<html><body style='width:380px'>" + (message == null ? "" : message
                .replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>")) + "</body></html>", title, JOptionPane.ERROR_MESSAGE);
    }

    /** A moon in Rose (switch to Dawn) and a sun in Dawn (switch to Rose). */
    private static final class ThemeIcon implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = Widgets.smooth(g);
            RoseTheme.Palette p = RoseTheme.p();
            g2.setColor(p.bloom1());
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (p.dark()) {
                Path2D moon = new Path2D.Float();
                moon.append(new Ellipse2D.Float(x + 2, y + 2, 14, 14), false);
                java.awt.geom.Area a = new java.awt.geom.Area(moon);
                a.subtract(new java.awt.geom.Area(new Ellipse2D.Float(x + 7, y - 1, 13, 13)));
                g2.draw(a);
            } else {
                g2.draw(new Ellipse2D.Float(x + 5, y + 5, 8, 8));
                for (int i = 0; i < 8; i++) {
                    double ang = Math.PI / 4 * i;
                    int cx = x + 9, cy = y + 9;
                    g2.drawLine((int) Math.round(cx + Math.cos(ang) * 6.5), (int) Math.round(cy + Math.sin(ang) * 6.5),
                            (int) Math.round(cx + Math.cos(ang) * 8.5), (int) Math.round(cy + Math.sin(ang) * 8.5));
                }
            }
            g2.dispose();
        }

        @Override public int getIconWidth() { return 18; }
        @Override public int getIconHeight() { return 18; }
    }
}
