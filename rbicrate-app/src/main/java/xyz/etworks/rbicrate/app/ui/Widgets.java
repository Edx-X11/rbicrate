package xyz.etworks.rbicrate.app.ui;

import xyz.etworks.rbicrate.CrateKind;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.util.function.Function;

/** Small themed building blocks: buttons, badges, cards, labels and the integrity banner. */
public final class Widgets {

    private Widgets() {
    }

    static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g2;
    }

    // ------------------------------------------------------------------------------------------------ buttons

    /** How a {@link RoseButton} looks. */
    public enum Kind { PRIMARY, QUIET, DANGER, TAB }

    /** A rounded button painted from the palette: bloom0 for primary actions, storm for dangerous ones. */
    public static final class RoseButton extends JButton {
        private static final long serialVersionUID = 1L;
        private Kind kind;
        private boolean selected;

        public RoseButton(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(kind == Kind.PRIMARY || kind == Kind.DANGER ? RoseTheme.uiBold(13) : RoseTheme.ui(13));
            setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));
        }

        public void setKind(Kind kind) {
            this.kind = kind;
            repaint();
        }

        /** For tab-like buttons: draws the selected state. */
        public void setActive(boolean on) {
            this.selected = on;
            repaint();
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setContentAreaFilled(false);
            setBorderPainted(false);
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            RoseTheme.Palette p = RoseTheme.p();
            Graphics2D g2 = smooth(g);
            boolean hover = getModel().isRollover() && isEnabled();
            boolean down = getModel().isPressed();
            Color fill;
            Color text;
            Color line = null;
            switch (kind) {
                case PRIMARY -> {
                    fill = down ? p.bloom1() : hover ? mix(p.bloom0(), p.bloom1(), 0.35f) : p.bloom0();
                    text = p.onAccent();
                }
                case DANGER -> {
                    fill = down ? p.thunder() : hover ? mix(p.storm(), p.thunder(), 0.35f) : p.storm();
                    text = p.onAccent();
                }
                case TAB -> {
                    fill = selected ? p.night3() : hover ? p.night2() : null;
                    text = selected ? p.petal3() : hover ? p.petal2() : p.petal1();
                }
                default -> {
                    fill = down ? p.night4() : hover ? p.night3() : p.night2();
                    text = p.petal2();
                    line = p.night4();
                }
            }
            if (!isEnabled()) {
                fill = fill == null ? null : mix(fill, p.night1(), 0.55f);
                text = p.petal0();
            }
            int w = getWidth(), h = getHeight();
            if (fill != null) {
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, w - 1, h - 1, 10, 10);
            }
            if (line != null) {
                g2.setColor(line);
                g2.drawRoundRect(0, 0, w - 1, h - 1, 10, 10);
            }
            if (kind == Kind.TAB && selected) {
                g2.setColor(p.bloom1());
                g2.fillRoundRect(10, h - 3, w - 20, 3, 3, 3);
            }
            if (isFocusOwner() && kind != Kind.TAB) {
                g2.setColor(p.bloom1());
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(1, 1, w - 3, h - 3, 9, 9);
            }
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            Icon icon = getIcon();
            int iconW = icon == null ? 0 : icon.getIconWidth() + 6;
            String t = getText() == null ? "" : getText();
            int tw = fm.stringWidth(t) + iconW;
            int x = (w - tw) / 2;
            if (icon != null) icon.paintIcon(this, g2, x, (h - icon.getIconHeight()) / 2);
            g2.setColor(text);
            g2.drawString(t, x + iconW, (h - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            Insets in = getInsets();
            int iconW = getIcon() == null ? 0 : getIcon().getIconWidth() + 6;
            return new Dimension(fm.stringWidth(getText() == null ? "" : getText()) + iconW + in.left + in.right,
                    Math.max(fm.getHeight(), getIcon() == null ? 0 : getIcon().getIconHeight()) + in.top + in.bottom);
        }
    }

    public static RoseButton primary(String text) {
        return new RoseButton(text, Kind.PRIMARY);
    }

    public static RoseButton quiet(String text) {
        return new RoseButton(text, Kind.QUIET);
    }

    public static RoseButton danger(String text) {
        return new RoseButton(text, Kind.DANGER);
    }

    /** Linear mix of two colours ({@code t} = share of {@code b}). */
    public static Color mix(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    // ------------------------------------------------------------------------------------------------ badges

    /** A pill-shaped label in a signal colour, e.g. the crate kind. */
    public static final class Badge extends JComponent {
        private static final long serialVersionUID = 1L;
        private String text;
        private Function<RoseTheme.Palette, Color> role;

        public Badge(String text, Function<RoseTheme.Palette, Color> role) {
            this.text = text;
            this.role = role;
            setFont(RoseTheme.uiBold(11));
        }

        public void set(String text, Function<RoseTheme.Palette, Color> role) {
            this.text = text;
            this.role = role;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(text) + 20, fm.getHeight() + 6);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            RoseTheme.Palette p = RoseTheme.p();
            Color c = role.apply(p);
            int h = getHeight();
            g2.setColor(mix(p.night2(), c, p.dark() ? 0.18f : 0.14f));
            g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
            g2.setColor(mix(p.night2(), c, 0.55f));
            g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
            g2.setColor(c);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /** The signal colour used for each crate kind. */
    public static Function<RoseTheme.Palette, Color> kindColor(CrateKind k) {
        return switch (k) {
            case QUILL_DOC -> RoseTheme.Palette::bloom1;
            case PROJECT_ARCHIVE -> RoseTheme.Palette::rain;
            case MC_BACKUP -> RoseTheme.Palette::clear;
            case RICE_PACK -> RoseTheme.Palette::lilac;
            case VRC_BUNDLE -> RoseTheme.Palette::mist;
            default -> RoseTheme.Palette::petal1;
        };
    }

    // ------------------------------------------------------------------------------------------------ panels and labels

    /** A rounded night2 card with a night4 outline. */
    public static JPanel card(LayoutManager layout) {
        JPanel p = new JPanel(layout) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = smooth(g);
                g2.setColor(RoseTheme.p().night2());
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.setColor(RoseTheme.p().night4());
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.dispose();
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        return p;
    }

    /** A transparent panel. */
    public static JPanel clear(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    /** A panel with a themed background role. */
    public static JPanel panel(LayoutManager layout, Function<RoseTheme.Palette, Color> role) {
        JPanel p = new JPanel(layout);
        p.setOpaque(true);
        return RoseTheme.bg(p, role);
    }

    public static JLabel label(String text, float size, Function<RoseTheme.Palette, Color> role) {
        JLabel l = new JLabel(text);
        l.setFont(RoseTheme.ui(size));
        return RoseTheme.fg(l, role);
    }

    public static JLabel bold(String text, float size, Function<RoseTheme.Palette, Color> role) {
        JLabel l = new JLabel(text);
        l.setFont(RoseTheme.uiBold(size));
        return RoseTheme.fg(l, role);
    }

    public static JLabel heading(String text, float size) {
        JLabel l = new JLabel(text);
        l.setFont(RoseTheme.heading(size));
        return RoseTheme.fg(l, RoseTheme.Palette::bloom1);
    }

    /** Small upper-case caption above a group of controls. */
    public static JLabel caption(String text) {
        JLabel l = new JLabel(text.toUpperCase(java.util.Locale.ROOT));
        l.setFont(RoseTheme.uiBold(11));
        l.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        return RoseTheme.fg(l, RoseTheme.Palette::petal1);
    }

    public static JLabel mono(String text, float size, Function<RoseTheme.Palette, Color> role) {
        JLabel l = new JLabel(text);
        l.setFont(RoseTheme.mono(size));
        return RoseTheme.fg(l, role);
    }

    /** A read-only, wrapping block of text that looks like a label. */
    public static JTextArea wrapping(String text, float size, Function<RoseTheme.Palette, Color> role) {
        JTextArea t = new JTextArea(text);
        t.setEditable(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setOpaque(false);
        t.setFont(RoseTheme.ui(size));
        t.setBorder(BorderFactory.createEmptyBorder());
        t.setFocusable(false);
        return RoseTheme.fg(t, role);
    }

    public static JScrollPane scroll(JComponent c) {
        JScrollPane s = new JScrollPane(c);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getVerticalScrollBar().setUnitIncrement(16);
        s.getHorizontalScrollBar().setUnitIncrement(16);
        return s;
    }

    // ------------------------------------------------------------------------------------------------ banner

    /** The integrity banner across the top of the viewer: VERIFIED in green, TAMPERED in red, LEGACY in amber. */
    public static final class Banner extends JComponent {
        private static final long serialVersionUID = 1L;

        /** Which state the banner shows. */
        public enum State { NONE, VERIFIED, LEGACY, TAMPERED }

        private State state = State.NONE;
        private String title = "";
        private String detail = "";

        public Banner() {
            setPreferredSize(new Dimension(400, 64));
        }

        public void show(State state, String title, String detail) {
            this.state = state;
            this.title = title;
            this.detail = detail;
            setToolTipText(detail);
            repaint();
        }

        public State state() {
            return state;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (state == State.NONE) return;
            RoseTheme.Palette p = RoseTheme.p();
            Color c = switch (state) {
                case VERIFIED -> p.clear();
                case LEGACY -> p.sunset();
                default -> p.storm();
            };
            Graphics2D g2 = smooth(g);
            int w = getWidth(), h = getHeight();
            g2.setColor(mix(p.night2(), c, p.dark() ? 0.16f : 0.12f));
            g2.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
            g2.setColor(mix(p.night2(), c, 0.6f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, 14, 14);
            g2.setColor(c);
            g2.fillRoundRect(0, 0, 6, h - 1, 6, 6);
            int cx = 34, cy = h / 2;
            RoseIcons.statusGlyph(g2, state == State.VERIFIED ? RoseIcons.Glyph.CHECK
                    : state == State.LEGACY ? RoseIcons.Glyph.WARN : RoseIcons.Glyph.CROSS, cx, cy, 22, c);
            g2.setFont(RoseTheme.uiBold(17));
            g2.setColor(c);
            g2.drawString(title, 58, h / 2 - 3);
            g2.setFont(RoseTheme.ui(12.5f));
            g2.setColor(p.petal1());
            FontMetrics fm = g2.getFontMetrics();
            String d = detail;
            int max = w - 72;
            if (fm.stringWidth(d) > max) {
                while (d.length() > 1 && fm.stringWidth(d + "…") > max) d = d.substring(0, d.length() - 1);
                d = d + "…";
            }
            g2.drawString(d, 58, h / 2 + 16);
            g2.dispose();
        }
    }
}
