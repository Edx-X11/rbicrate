package xyz.etworks.rbicrate.app.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.InsetsUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.prefs.Preferences;

/**
 * The E_DX Rose (dark) and E_DX Rose Dawn (light) themes, with the exact tokens from Edx-X11/E_DX-Rose.
 *
 * <p>Standard Swing components get their colours from {@link UIManager}; custom components read
 * {@link #p()} when they paint. Components with a fixed role (a card background, a muted caption) are tagged with
 * {@link #bg} / {@link #fg}, so {@link #toggle()} can recolour every open window in place.
 */
public final class RoseTheme {

    /** One palette: backgrounds (night), text (petal), accents (bloom) and signal colours. */
    public record Palette(String name, boolean dark,
                          Color night0, Color night1, Color night2, Color night3, Color night4,
                          Color petal0, Color petal1, Color petal2, Color petal3,
                          Color bloom0, Color bloom1, Color bloom2,
                          Color clear, Color sunset, Color thunder, Color storm, Color mist, Color rain, Color lilac) {

        /** Text drawn on a bloom0 button. */
        public Color onAccent() {
            return dark ? night0 : new Color(0xfff4f6);
        }
    }

    /** E_DX Rose: the dark default. */
    public static final Palette ROSE = new Palette("E_DX Rose", true,
            c(0x0f080c), c(0x160c12), c(0x24131b), c(0x331a26), c(0x4a2735),
            c(0x9e8c99), c(0xb9a0a7), c(0xf1dfe3), c(0xfff4f6),
            c(0xc46b78), c(0xe7a3ad), c(0xf3c1c9),
            c(0x8fd6a5), c(0xf0a359), c(0xec7a98), c(0xc45478), c(0x78c2c0), c(0x6694d9), c(0xb9a0f0));

    /** E_DX Rose Dawn: the light variant. */
    public static final Palette DAWN = new Palette("E_DX Rose Dawn", false,
            c(0xefe2e5), c(0xfbf4f5), c(0xf5e9ec), c(0xecd9de), c(0xdcc0c7),
            c(0x725a68), c(0x5c4452), c(0x3a2430), c(0x22121a),
            c(0x933f53), c(0x9e475c), c(0x8a3449),
            c(0x26704a), c(0x8d520d), c(0xae3249), c(0xb0365e), c(0x24706e), c(0x3461ad), c(0x7350b8));

    private static final String BG = "rose.bg";
    private static final String FG = "rose.fg";
    private static final Preferences PREFS = Preferences.userRoot().node("xyz/etworks/rbicrate");
    private static final List<Runnable> LISTENERS = new ArrayList<>();
    private static Palette current = ROSE;

    public static final String UI_FAMILY = pick("Source Sans 3", "Segoe UI", "Inter", "Noto Sans", "Cantarell", "DejaVu Sans", Font.SANS_SERIF);
    public static final String HEADING_FAMILY = pick("Gelasio", "Georgia", "Noto Serif", "DejaVu Serif", Font.SERIF);
    public static final String MONO_FAMILY = pick("Anonymous Pro", "JetBrains Mono", "Cascadia Mono", "Consolas", "Menlo", "DejaVu Sans Mono", Font.MONOSPACED);

    private RoseTheme() {
    }

    private static Color c(int rgb) {
        return new Color(rgb);
    }

    private static String pick(String... families) {
        Set<String> have;
        try {
            have = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        } catch (RuntimeException | Error e) {
            have = Set.of();
        }
        for (String f : families) if (have.contains(f)) return f;
        return families[families.length - 1];
    }

    /** The palette in use. */
    public static Palette p() {
        return current;
    }

    public static Font ui(float size) {
        return new Font(UI_FAMILY, Font.PLAIN, Math.round(size));
    }

    public static Font uiBold(float size) {
        return new Font(UI_FAMILY, Font.BOLD, Math.round(size));
    }

    public static Font heading(float size) {
        return new Font(HEADING_FAMILY, Font.BOLD, Math.round(size));
    }

    public static Font mono(float size) {
        return new Font(MONO_FAMILY, Font.PLAIN, Math.round(size));
    }

    /** Loads the saved choice (dark unless the user picked Dawn) and sets up Swing. Call before any window. */
    public static void install() {
        current = "dawn".equals(PREFS.get("theme", "rose")) ? DAWN : ROSE;
        System.setProperty("awt.useSystemAAFontSettings", "lcd");
        System.setProperty("swing.aatext", "true");
        applyDefaults();
    }

    /** Switches between Rose and Rose Dawn, saves the choice and recolours every window. */
    public static void toggle() {
        set(current.dark() ? DAWN : ROSE);
    }

    public static void set(Palette palette) {
        current = palette;
        PREFS.put("theme", palette.dark() ? "rose" : "dawn");
        applyDefaults();
        for (Window w : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(w);
            refresh(w);
            w.repaint();
        }
        for (Runnable r : List.copyOf(LISTENERS)) r.run();
    }

    /** Runs {@code r} after every theme change. */
    public static void onChange(Runnable r) {
        LISTENERS.add(r);
    }

    /** Tags a component's background with a palette role and applies it now. */
    public static <T extends JComponent> T bg(T c, Function<Palette, Color> role) {
        c.putClientProperty(BG, role);
        c.setBackground(role.apply(current));
        return c;
    }

    /** Tags a component's text colour with a palette role and applies it now. */
    public static <T extends JComponent> T fg(T c, Function<Palette, Color> role) {
        c.putClientProperty(FG, role);
        c.setForeground(role.apply(current));
        return c;
    }

    /** Re-applies tagged roles under {@code root}. */
    @SuppressWarnings("unchecked")
    public static void refresh(Component root) {
        if (root instanceof JComponent j) {
            Object b = j.getClientProperty(BG);
            if (b instanceof Function<?, ?> f) j.setBackground(((Function<Palette, Color>) f).apply(current));
            Object fgr = j.getClientProperty(FG);
            if (fgr instanceof Function<?, ?> f) j.setForeground(((Function<Palette, Color>) f).apply(current));
            if (j.getBorder() instanceof RoseBorder) j.repaint();
        }
        if (root instanceof Container ct) for (Component ch : ct.getComponents()) refresh(ch);
    }

    /** A 1-pixel night4 line border with padding; it picks up the palette when painted. */
    public static javax.swing.border.Border line(int pad) {
        return new RoseBorder(pad);
    }

    private static void applyDefaults() {
        Palette p = current;
        try {
            MetalLookAndFeel.setCurrentTheme(new DefaultMetalTheme() {
                @Override public String getName() { return p.name(); }
                @Override protected ColorUIResource getPrimary1() { return new ColorUIResource(p.bloom0()); }
                @Override protected ColorUIResource getPrimary2() { return new ColorUIResource(p.night3()); }
                @Override protected ColorUIResource getPrimary3() { return new ColorUIResource(p.night3()); }
                @Override protected ColorUIResource getSecondary1() { return new ColorUIResource(p.night4()); }
                @Override protected ColorUIResource getSecondary2() { return new ColorUIResource(p.night3()); }
                @Override protected ColorUIResource getSecondary3() { return new ColorUIResource(p.night1()); }
                @Override protected ColorUIResource getBlack() { return new ColorUIResource(p.petal2()); }
                @Override protected ColorUIResource getWhite() { return new ColorUIResource(p.night2()); }
                @Override public FontUIResource getControlTextFont() { return new FontUIResource(ui(13)); }
                @Override public FontUIResource getUserTextFont() { return new FontUIResource(ui(13)); }
                @Override public FontUIResource getMenuTextFont() { return new FontUIResource(ui(13)); }
                @Override public FontUIResource getSystemTextFont() { return new FontUIResource(ui(13)); }
                @Override public FontUIResource getWindowTitleFont() { return new FontUIResource(uiBold(13)); }
                @Override public FontUIResource getSubTextFont() { return new FontUIResource(ui(11)); }
            });
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Exception e) {
            // Metal is always there; if not, the defaults below still help
        }
        ColorUIResource bg = new ColorUIResource(p.night1());
        ColorUIResource panel = new ColorUIResource(p.night2());
        ColorUIResource raised = new ColorUIResource(p.night3());
        ColorUIResource border = new ColorUIResource(p.night4());
        ColorUIResource ink = new ColorUIResource(p.petal2());
        ColorUIResource muted = new ColorUIResource(p.petal1());
        ColorUIResource faint = new ColorUIResource(p.petal0());
        ColorUIResource accent = new ColorUIResource(p.bloom0());
        ColorUIResource selFg = new ColorUIResource(p.petal3());
        FontUIResource font = new FontUIResource(ui(13));

        Object[] d = {
                "Panel.background", bg, "Panel.foreground", ink,
                "Label.foreground", ink, "Label.disabledForeground", faint, "Label.font", font,
                "Viewport.background", bg, "ScrollPane.background", bg, "ScrollPane.border", BorderFactory.createEmptyBorder(),
                "ScrollBarUI", RoseScrollBarUI.class.getName(), "ScrollBar.width", 12,
                "SplitPane.background", bg, "SplitPane.border", BorderFactory.createEmptyBorder(), "SplitPane.dividerSize", 6,
                "SplitPaneDivider.border", BorderFactory.createEmptyBorder(), "SplitPaneDivider.draggingColor", border,
                "TextField.background", panel, "TextField.foreground", ink, "TextField.caretForeground", accent,
                "TextField.selectionBackground", raised, "TextField.selectionForeground", selFg, "TextField.inactiveForeground", faint,
                "TextField.border", BorderFactory.createCompoundBorder(new RoseBorder(0), BorderFactory.createEmptyBorder(5, 8, 5, 8)),
                "TextField.font", font, "TextField.inactiveBackground", panel,
                "FormattedTextField.background", panel, "FormattedTextField.foreground", ink,
                "TextArea.background", panel, "TextArea.foreground", ink, "TextArea.caretForeground", accent,
                "TextArea.selectionBackground", raised, "TextArea.selectionForeground", selFg, "TextArea.font", font,
                "TextPane.background", panel, "TextPane.foreground", ink, "EditorPane.background", panel,
                "List.background", panel, "List.foreground", ink, "List.selectionBackground", raised,
                "List.selectionForeground", selFg, "List.font", font, "List.focusCellHighlightBorder", BorderFactory.createEmptyBorder(1, 1, 1, 1),
                "Tree.background", panel, "Tree.foreground", ink, "Tree.textBackground", panel, "Tree.textForeground", ink,
                "Tree.selectionBackground", raised, "Tree.selectionForeground", selFg, "Tree.selectionBorderColor", raised,
                "Tree.hash", border, "Tree.line", border, "Tree.font", font, "Tree.rowHeight", 24, "Tree.paintLines", Boolean.FALSE,
                "Tree.expandedIcon", new Chevron(true), "Tree.collapsedIcon", new Chevron(false),
                "Table.background", panel, "Table.foreground", ink, "Table.selectionBackground", raised,
                "Table.selectionForeground", selFg, "Table.gridColor", border, "Table.font", font,
                "Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder(1, 1, 1, 1),
                "TableHeader.background", bg, "TableHeader.foreground", muted, "TableHeader.font", new FontUIResource(uiBold(12)),
                "TableHeader.cellBorder", BorderFactory.createMatteBorder(0, 0, 1, 0, border),
                "ComboBox.background", panel, "ComboBox.foreground", ink, "ComboBox.selectionBackground", raised,
                "ComboBox.selectionForeground", selFg, "ComboBox.buttonBackground", panel, "ComboBox.font", font,
                "ComboBox.border", new RoseBorder(0), "ComboBox.disabledForeground", faint,
                "CheckBox.background", bg, "CheckBox.foreground", ink, "CheckBox.font", font, "CheckBox.focus", bg,
                "RadioButton.background", bg, "RadioButton.foreground", ink,
                "Button.background", raised, "Button.foreground", ink, "Button.font", font, "Button.select", border,
                "Button.focus", accent, "ToggleButton.background", raised, "ToggleButton.foreground", ink,
                "ToolTip.background", raised, "ToolTip.foreground", ink, "ToolTip.border", new RoseBorder(4), "ToolTip.font", new FontUIResource(ui(12)),
                "OptionPane.background", bg, "OptionPane.messageForeground", ink, "OptionPane.messageFont", font,
                "OptionPane.buttonFont", font,
                "PopupMenu.background", panel, "PopupMenu.border", new RoseBorder(2), "MenuItem.background", panel,
                "MenuItem.foreground", ink, "MenuItem.selectionBackground", raised, "MenuItem.selectionForeground", selFg,
                "MenuItem.acceleratorForeground", muted, "MenuItem.font", font, "MenuBar.background", bg, "MenuBar.border", BorderFactory.createEmptyBorder(),
                "Menu.background", bg, "Menu.foreground", ink, "Menu.selectionBackground", raised, "Menu.selectionForeground", selFg, "Menu.font", font,
                "CheckBoxMenuItem.background", panel, "CheckBoxMenuItem.foreground", ink, "CheckBoxMenuItem.selectionBackground", raised,
                "Separator.foreground", border, "Separator.background", bg,
                "ProgressBar.background", panel, "ProgressBar.foreground", accent, "ProgressBar.border", new RoseBorder(0),
                "ProgressBar.selectionForeground", ink, "ProgressBar.selectionBackground", ink,
                "FileChooser.listViewBackground", panel, "TitledBorder.titleColor", muted,
                "Spinner.background", panel, "Spinner.foreground", ink,
                "TabbedPane.background", bg, "TabbedPane.foreground", ink, "TabbedPane.selected", panel,
                "TabbedPane.contentAreaColor", panel, "TabbedPane.contentBorderInsets", new InsetsUIResource(0, 0, 0, 0),
        };
        UIManager.getDefaults().putDefaults(d);
    }

    /** The tree's open/closed marker: a small chevron in petal1. */
    static final class Chevron implements javax.swing.Icon, javax.swing.plaf.UIResource {
        private final boolean open;

        Chevron(boolean open) {
            this.open = open;
        }

        @Override
        public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(current.petal1());
            g2.setStroke(new java.awt.BasicStroke(1.6f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            java.awt.geom.Path2D p = new java.awt.geom.Path2D.Float();
            if (open) {
                p.moveTo(x + 3, y + 5);
                p.lineTo(x + 6, y + 8);
                p.lineTo(x + 9, y + 5);
            } else {
                p.moveTo(x + 4.5f, y + 3);
                p.lineTo(x + 7.5f, y + 6);
                p.lineTo(x + 4.5f, y + 9);
            }
            g2.draw(p);
            g2.dispose();
        }

        @Override public int getIconWidth() { return 12; }
        @Override public int getIconHeight() { return 12; }
    }

    /** A rounded-feeling 1px border in night4 (bloom0 when the component has focus). */
    static final class RoseBorder extends javax.swing.border.AbstractBorder {
        private static final long serialVersionUID = 1L;
        private final int pad;

        RoseBorder(int pad) {
            this.pad = pad;
        }

        @Override
        public void paintBorder(Component c, java.awt.Graphics g, int x, int y, int w, int h) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(c.hasFocus() && c instanceof javax.swing.text.JTextComponent ? current.bloom0() : current.night4());
            g2.drawRoundRect(x, y, w - 1, h - 1, 8, 8);
            g2.dispose();
        }

        @Override
        public java.awt.Insets getBorderInsets(Component c) {
            return new java.awt.Insets(1 + pad, 1 + pad, 1 + pad, 1 + pad);
        }

        @Override
        public java.awt.Insets getBorderInsets(Component c, java.awt.Insets insets) {
            insets.set(1 + pad, 1 + pad, 1 + pad, 1 + pad);
            return insets;
        }
    }
}
