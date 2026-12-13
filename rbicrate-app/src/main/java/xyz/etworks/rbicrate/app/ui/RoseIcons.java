package xyz.etworks.rbicrate.app.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Icons drawn in code, so they stay sharp at any scale and follow the palette. */
public final class RoseIcons {

    /** Status marks used in the file tree and banner. */
    public enum Glyph { CHECK, CROSS, WARN, DOT }

    private RoseIcons() {
    }

    /** Draws a status mark centred on (cx, cy) in a circle of the given size. */
    public static void statusGlyph(Graphics2D g, Glyph glyph, int cx, int cy, int size, Color color) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float r = size / 2f;
        g2.setColor(color);
        g2.setStroke(new BasicStroke(Math.max(1.6f, size / 9f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (glyph == Glyph.DOT) {
            g2.fill(new java.awt.geom.Ellipse2D.Float(cx - r / 2.5f, cy - r / 2.5f, r / 1.25f, r / 1.25f));
            g2.dispose();
            return;
        }
        if (glyph == Glyph.WARN) {
            Path2D tri = new Path2D.Float();
            tri.moveTo(cx, cy - r * 0.9f);
            tri.lineTo(cx + r * 0.95f, cy + r * 0.75f);
            tri.lineTo(cx - r * 0.95f, cy + r * 0.75f);
            tri.closePath();
            g2.draw(tri);
            g2.drawLine(cx, Math.round(cy - r * 0.3f), cx, Math.round(cy + r * 0.2f));
            g2.fillOval(Math.round(cx - 1.2f), Math.round(cy + r * 0.42f), 3, 3);
            g2.dispose();
            return;
        }
        g2.draw(new java.awt.geom.Ellipse2D.Float(cx - r + 1, cy - r + 1, size - 2, size - 2));
        Path2D path = new Path2D.Float();
        if (glyph == Glyph.CHECK) {
            path.moveTo(cx - r * 0.45f, cy + r * 0.02f);
            path.lineTo(cx - r * 0.1f, cy + r * 0.36f);
            path.lineTo(cx + r * 0.48f, cy - r * 0.32f);
        } else {
            path.moveTo(cx - r * 0.35f, cy - r * 0.35f);
            path.lineTo(cx + r * 0.35f, cy + r * 0.35f);
            path.moveTo(cx + r * 0.35f, cy - r * 0.35f);
            path.lineTo(cx - r * 0.35f, cy + r * 0.35f);
        }
        g2.draw(path);
        g2.dispose();
    }

    /** A status icon for lists and trees, coloured from the palette when painted. */
    public static Icon status(Glyph glyph, Function<RoseTheme.Palette, Color> role, int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                statusGlyph((Graphics2D) g, glyph, x + size / 2, y + size / 2, size, role.apply(RoseTheme.p()));
            }

            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
        };
    }

    /** A folder outline. */
    public static Icon folder(int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = Widgets.smooth(g);
                g2.setColor(RoseTheme.p().sunset());
                g2.setStroke(new BasicStroke(1.4f));
                float s = size;
                Path2D p = new Path2D.Float();
                p.moveTo(x + 1, y + s * 0.25f);
                p.lineTo(x + s * 0.4f, y + s * 0.25f);
                p.lineTo(x + s * 0.5f, y + s * 0.38f);
                p.lineTo(x + s - 1, y + s * 0.38f);
                p.lineTo(x + s - 1, y + s * 0.85f);
                p.lineTo(x + 1, y + s * 0.85f);
                p.closePath();
                g2.draw(p);
                g2.dispose();
            }

            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
        };
    }

    /**
     * The RBI Crate app icon: a night1 tile holding a slatted crate in bloom1, sealed with a clear check mark.
     * Drawn the same as {@code packaging/icons/rbicrate.svg}.
     */
    public static BufferedImage appIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float u = size / 256f;
        g.scale(u, u);
        // tile
        g.setColor(new Color(0x160c12));
        g.fill(new RoundRectangle2D.Float(8, 8, 240, 240, 56, 56));
        g.setColor(new Color(0x4a2735));
        g.setStroke(new BasicStroke(4));
        g.draw(new RoundRectangle2D.Float(10, 10, 236, 236, 52, 52));
        // crate body
        Color bloom = new Color(0xe7a3ad);
        Color deep = new Color(0xc46b78);
        g.setColor(new Color(0x24131b));
        g.fill(new RoundRectangle2D.Float(52, 64, 152, 136, 14, 14));
        g.setStroke(new BasicStroke(12, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(bloom);
        g.draw(new RoundRectangle2D.Float(52, 64, 152, 136, 14, 14));
        // slats and brace
        g.setStroke(new BasicStroke(8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(deep);
        g.drawLine(58, 109, 198, 109);
        g.drawLine(58, 155, 198, 155);
        g.drawLine(66, 190, 190, 74);
        // seal
        g.setColor(new Color(0x160c12));
        g.fillOval(150, 150, 84, 84);
        g.setColor(new Color(0x8fd6a5));
        g.fillOval(158, 158, 68, 68);
        g.setColor(new Color(0x160c12));
        g.setStroke(new BasicStroke(10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D check = new Path2D.Float();
        check.moveTo(176, 192);
        check.lineTo(188, 204);
        check.lineTo(209, 180);
        g.draw(check);
        g.dispose();
        return img;
    }

    /** The app icon at several sizes, for window decorations. */
    public static List<BufferedImage> appIcons() {
        List<BufferedImage> list = new ArrayList<>();
        for (int s : new int[]{16, 24, 32, 48, 64, 128, 256}) list.add(appIcon(s));
        return list;
    }
}
