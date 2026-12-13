package xyz.etworks.rbicrate.app.ui;

import xyz.etworks.rbicrate.Bytes;
import xyz.etworks.rbicrate.CrateEntry;
import xyz.etworks.rbicrate.CrateJson;
import xyz.etworks.rbicrate.CratePaths;
import xyz.etworks.rbicrate.CrateReader;
import xyz.etworks.rbicrate.MediaTypes;
import xyz.etworks.rbicrate.VerificationReport;

import javax.imageio.ImageIO;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.concurrent.ExecutionException;

/**
 * Shows the selected file: line-numbered text, code, JSON and Markdown; scaled images with their size; a hex
 * peek at anything else; or the formatted {@code rbi-crate.json}. The header has the file's SHA-256 and a copy
 * button.
 */
public final class PreviewPane extends JPanel {
    private static final long serialVersionUID = 1L;

    private static final int TEXT_LIMIT = 2 << 20;
    private static final int IMAGE_LIMIT = 64 << 20;

    private final JLabel title = Widgets.bold("Nothing selected", 15, RoseTheme.Palette::petal2);
    private final JLabel subtitle = Widgets.label(" ", 12, RoseTheme.Palette::petal1);
    private final JLabel hash = Widgets.mono(" ", 12, RoseTheme.Palette::petal1);
    private final Widgets.Badge status = new Widgets.Badge("", RoseTheme.Palette::petal1);
    private final Widgets.RoseButton copy = Widgets.quiet("Copy SHA-256");
    private final CardLayout cards = new CardLayout();
    private final JPanel body = Widgets.clear(cards);
    private final JTextArea text = new JTextArea();
    private final ImageView image = new ImageView();
    private final JLabel message = Widgets.label("", 14, RoseTheme.Palette::petal1);
    private String currentSha;
    private SwingWorker<?, ?> worker;
    private int generation;

    public PreviewPane() {
        super(new BorderLayout(0, 10));
        setOpaque(false);

        JPanel head = Widgets.card(new BorderLayout(10, 4));
        JPanel titles = Widgets.clear(null);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JPanel titleRow = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        titleRow.add(title);
        titleRow.add(Box.createHorizontalStrut(10));
        titleRow.add(status);
        titleRow.setAlignmentX(LEFT_ALIGNMENT);
        subtitle.setAlignmentX(LEFT_ALIGNMENT);
        hash.setAlignmentX(LEFT_ALIGNMENT);
        titles.add(titleRow);
        titles.add(Box.createVerticalStrut(3));
        titles.add(subtitle);
        titles.add(Box.createVerticalStrut(3));
        titles.add(hash);
        head.add(titles, BorderLayout.CENTER);
        JPanel right = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        right.add(copy);
        head.add(right, BorderLayout.EAST);
        copy.setEnabled(false);
        copy.addActionListener(e -> {
            if (currentSha == null) return;
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(currentSha), null);
            copy.setText("Copied");
            javax.swing.Timer t = new javax.swing.Timer(1400, ev -> copy.setText("Copy SHA-256"));
            t.setRepeats(false);
            t.start();
        });
        status.setVisible(false);
        add(head, BorderLayout.NORTH);

        text.setEditable(false);
        text.setFont(RoseTheme.mono(13));
        text.setTabSize(4);
        text.setMargin(new Insets(8, 10, 8, 10));
        RoseTheme.bg(text, RoseTheme.Palette::night2);
        RoseTheme.fg(text, RoseTheme.Palette::petal2);
        JScrollPane textScroll = Widgets.scroll(text);
        textScroll.setRowHeaderView(new LineNumbers(text));
        textScroll.setBorder(RoseTheme.line(0));

        JPanel msg = Widgets.clear(new java.awt.GridBagLayout());
        msg.add(message);
        JScrollPane imgScroll = Widgets.scroll(image);
        imgScroll.setBorder(RoseTheme.line(0));

        body.add(msg, "message");
        body.add(textScroll, "text");
        body.add(imgScroll, "image");
        add(body, BorderLayout.CENTER);
        clear("Select a file to preview it.");
    }

    /** Shows a message and no file. */
    public void clear(String why) {
        generation++;
        title.setText("Nothing selected");
        subtitle.setText(" ");
        hash.setText(" ");
        status.setVisible(false);
        currentSha = null;
        copy.setEnabled(false);
        message.setText(why);
        cards.show(body, "message");
    }

    /** Shows the manifest, formatted. */
    public void showManifest(CrateReader crate) {
        generation++;
        title.setText("rbi-crate.json");
        status.setVisible(false);
        currentSha = null;
        copy.setEnabled(false);
        if (crate.manifest() == null) {
            subtitle.setText("Manifest inspector: the manifest is missing or broken");
            hash.setText(" ");
            text.setText(crate.report().toText());
        } else {
            subtitle.setText("Manifest inspector · " + crate.manifest().entries().size() + " entries · spec "
                    + crate.manifest().specVersion() + (crate.report().isLegacy() ? " (converted from a legacy rbi crate)" : ""));
            hash.setText("id " + crate.manifest().id());
            text.setText(crate.manifest().toJson());
        }
        text.setCaretPosition(0);
        cards.show(body, "text");
    }

    /** Shows one file of the crate. */
    public void show(CrateReader crate, String path, VerificationReport.EntryResult result) {
        int gen = ++generation;
        if (worker != null) worker.cancel(true);
        CrateEntry e = result == null ? null : result.expected();
        title.setText(CratePaths.fileName(path));
        String type = e != null && e.mediaType() != null ? e.mediaType() : MediaTypes.guess(path);
        long size = e != null ? e.size() : result != null ? result.actualSize() : -1;
        subtitle.setText(CratePaths.toRelative(path) + (size >= 0 ? " · " + Bytes.human(size) : "") + (type != null ? " · " + type : "")
                + (e != null && e.mtime() != null ? " · modified " + e.mtime() : ""));
        VerificationReport.Status st = result == null ? VerificationReport.Status.NOT_CHECKED : result.status();
        status.setVisible(true);
        status.set(statusText(st), statusColor(st));
        currentSha = e != null ? e.sha256() : result != null ? result.actualSha256() : null;
        if (st == VerificationReport.Status.HASH_MISMATCH && result.actualSha256() != null) {
            hash.setText("<html>listed <span style='font-family:monospace'>" + e.sha256() + "</span><br>found&nbsp; <span style='font-family:monospace'>"
                    + result.actualSha256() + "</span></html>");
        } else {
            hash.setText(currentSha == null ? "SHA-256 unknown (not listed in the manifest)" : "SHA-256  " + currentSha);
        }
        copy.setEnabled(currentSha != null);
        if (st == VerificationReport.Status.MISSING_ENTRY || st == VerificationReport.Status.UNSAFE_PATH) {
            message.setText(st == VerificationReport.Status.MISSING_ENTRY ? "This file is listed in the manifest but missing from the crate."
                    : "This entry has an unsafe path and is never read or extracted.");
            cards.show(body, "message");
            return;
        }
        message.setText("Loading…");
        cards.show(body, "message");
        boolean isImage = MediaTypes.isImage(path);
        int limit = isImage ? IMAGE_LIMIT : TEXT_LIMIT;
        worker = new SwingWorker<Object, Void>() {
            @Override
            protected Object doInBackground() throws Exception {
                byte[] data = crate.read(path, limit + 1);
                if (isImage) {
                    if (data.length > limit) return "This image is larger than " + Bytes.human(limit) + ", too big to preview.";
                    BufferedImage img = ImageIO.read(new ByteArrayInputStream(data));
                    return img == null ? "This image format can't be previewed." : img;
                }
                boolean cut = data.length > limit;
                byte[] shown = cut ? java.util.Arrays.copyOf(data, limit) : data;
                String s = decode(shown);
                if (s == null) return new Hex(hexDump(shown, 4096), data.length);
                if (!cut && path.toLowerCase(java.util.Locale.ROOT).endsWith(".json")) {
                    try {
                        s = CrateJson.write(CrateJson.parse(s.startsWith("\uFEFF") ? s.substring(1) : s));
                    } catch (RuntimeException ignored) {
                        // show it as it is
                    }
                }
                return cut ? s + "\n\n… (preview stops at " + Bytes.human(limit) + ")" : s;
            }

            @Override
            protected void done() {
                if (gen != generation || isCancelled()) return;
                try {
                    Object r = get();
                    if (r instanceof BufferedImage img) {
                        image.set(img);
                        subtitle.setText(subtitle.getText() + " · " + img.getWidth() + " × " + img.getHeight() + " px");
                        cards.show(body, "image");
                    } else if (r instanceof Hex h) {
                        text.setText("Binary file: the first " + Math.min(4096, h.size) + " bytes\n\n" + h.dump);
                        text.setCaretPosition(0);
                        cards.show(body, "text");
                    } else if (r instanceof String s && isImage) {
                        message.setText(s);
                        cards.show(body, "message");
                    } else {
                        text.setText((String) r);
                        text.setCaretPosition(0);
                        cards.show(body, "text");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    message.setText("Couldn't read this file: " + ex.getCause().getMessage());
                    cards.show(body, "message");
                }
            }
        };
        worker.execute();
    }

    private record Hex(String dump, int size) {
    }

    static String statusText(VerificationReport.Status s) {
        return switch (s) {
            case OK -> "VERIFIED";
            case HASH_MISMATCH -> "HASH MISMATCH";
            case SIZE_MISMATCH -> "SIZE MISMATCH";
            case MISSING_ENTRY -> "MISSING";
            case UNTRACKED_ENTRY -> "UNTRACKED";
            case UNSAFE_PATH -> "UNSAFE PATH";
            case NOT_CHECKED -> "NOT CHECKED";
        };
    }

    static java.util.function.Function<RoseTheme.Palette, java.awt.Color> statusColor(VerificationReport.Status s) {
        return switch (s) {
            case OK -> RoseTheme.Palette::clear;
            case UNTRACKED_ENTRY, NOT_CHECKED -> RoseTheme.Palette::sunset;
            case UNSAFE_PATH, MISSING_ENTRY -> RoseTheme.Palette::storm;
            default -> RoseTheme.Palette::thunder;
        };
    }

    /** UTF-8 text, or {@code null} if the bytes look binary. */
    static String decode(byte[] data) {
        int n = Math.min(data.length, 8192);
        for (int i = 0; i < n; i++) if (data[i] == 0) return null;
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            // may be cut in the middle of a character at the preview limit, or Latin-1
            return new String(data, StandardCharsets.ISO_8859_1);
        }
    }

    static String hexDump(byte[] data, int max) {
        StringBuilder sb = new StringBuilder();
        HexFormat hf = HexFormat.of();
        int n = Math.min(max, data.length);
        for (int off = 0; off < n; off += 16) {
            sb.append(String.format("%08x  ", off));
            StringBuilder ascii = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                if (off + i < n) {
                    byte b = data[off + i];
                    sb.append(hf.toHexDigits(b)).append(' ');
                    ascii.append(b >= 32 && b < 127 ? (char) b : '.');
                } else {
                    sb.append("   ");
                }
                if (i == 7) sb.append(' ');
            }
            sb.append(" |").append(ascii).append("|\n");
        }
        return sb.toString();
    }

    /** Line numbers beside a non-wrapping text area. */
    static final class LineNumbers extends JComponent {
        private static final long serialVersionUID = 1L;
        private final JTextArea area;

        LineNumbers(JTextArea area) {
            this.area = area;
            setFont(RoseTheme.mono(12));
            area.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { revalidate(); repaint(); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { revalidate(); repaint(); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { repaint(); }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            int lines = Math.max(1, area.getLineCount());
            FontMetrics fm = getFontMetrics(getFont());
            int digits = Math.max(3, String.valueOf(lines).length());
            return new Dimension(fm.charWidth('0') * digits + 22, area.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Widgets.smooth(g);
            RoseTheme.Palette p = RoseTheme.p();
            g2.setColor(p.night1());
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(p.night4());
            g2.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            FontMetrics afm = area.getFontMetrics(area.getFont());
            int lineH = afm.getHeight();
            int top = area.getInsets().top;
            java.awt.Rectangle clip = g.getClipBounds();
            int first = Math.max(0, (clip.y - top) / lineH);
            int last = Math.min(area.getLineCount() - 1, (clip.y + clip.height - top) / lineH + 1);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(p.petal0());
            for (int i = first; i <= last; i++) {
                String s = String.valueOf(i + 1);
                int y = top + i * lineH + afm.getAscent();
                g2.drawString(s, getWidth() - 10 - fm.stringWidth(s), y);
            }
            g2.dispose();
        }
    }

    /** An image scaled to fit on a soft checkerboard, never blown up past 4×. */
    static final class ImageView extends JComponent {
        private static final long serialVersionUID = 1L;
        private BufferedImage img;

        void set(BufferedImage img) {
            this.img = img;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, 200);
        }

        @Override
        protected void paintComponent(Graphics g) {
            RoseTheme.Palette p = RoseTheme.p();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(p.night2());
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (img == null) {
                g2.dispose();
                return;
            }
            int pad = 16;
            double scale = Math.min(4.0, Math.min((getWidth() - pad * 2) / (double) img.getWidth(), (getHeight() - pad * 2) / (double) img.getHeight()));
            int w = Math.max(1, (int) (img.getWidth() * scale));
            int h = Math.max(1, (int) (img.getHeight() * scale));
            int x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
            int cell = 10;
            for (int yy = y; yy < y + h; yy += cell) {
                for (int xx = x; xx < x + w; xx += cell) {
                    g2.setColor(((xx - x) / cell + (yy - y) / cell) % 2 == 0 ? p.night3() : p.night2());
                    g2.fillRect(xx, yy, Math.min(cell, x + w - xx), Math.min(cell, y + h - yy));
                }
            }
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, scale >= 2 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.drawImage(img, x, y, w, h, null);
            g2.setColor(p.night4());
            g2.drawRect(x - 1, y - 1, w + 1, h + 1);
            g2.dispose();
        }
    }
}
