package xyz.etworks.rbicrate.app;

import xyz.etworks.rbicrate.CrateEntry;
import xyz.etworks.rbicrate.CrateJson;
import xyz.etworks.rbicrate.CrateManifest;
import xyz.etworks.rbicrate.CrateReader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Word and heading counts for a {@code quill-doc} crate's main document, read from EDX Quill JSON, a .docx
 * or plain text (in that order of preference).
 *
 * @param file     the crate path it was read from
 * @param title    the document title, or {@code null}
 * @param words    number of words
 * @param headings heading texts, in order (up to 50)
 */
public record QuillSummary(String file, String title, int words, List<String> headings) {

    private static final int MAX_BYTES = 32 << 20;
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}'’\\-]*");

    /** The file to open in EDX Quill: meta.primaryFile, else the first .quill.json, .docx or .txt. */
    public static String primaryFile(CrateManifest m) {
        String p = m.metaString("primaryFile");
        if (p != null && m.entry(p) != null) return p;
        for (String ext : List.of(".quill.json", ".docx", ".txt", ".md")) {
            for (CrateEntry e : m.entries()) {
                if (e.path().toLowerCase(Locale.ROOT).endsWith(ext)) return e.path();
            }
        }
        return null;
    }

    /** Reads the summary, or returns {@code null} when the crate has no readable document. */
    public static QuillSummary of(CrateReader crate) {
        CrateManifest m = crate.manifest();
        if (m == null) return null;
        List<String> order = new ArrayList<>();
        String primary = primaryFile(m);
        if (primary != null) order.add(primary);
        for (String ext : List.of(".quill.json", ".docx", ".txt", ".md")) {
            for (CrateEntry e : m.entries()) if (e.path().toLowerCase(Locale.ROOT).endsWith(ext) && !order.contains(e.path())) order.add(e.path());
        }
        for (String path : order) {
            try {
                byte[] data = crate.read(path, MAX_BYTES);
                String lower = path.toLowerCase(Locale.ROOT);
                QuillSummary s;
                if (lower.endsWith(".json")) s = fromQuillJson(path, data);
                else if (lower.endsWith(".docx")) s = fromDocx(path, data);
                else s = fromText(path, new String(data, StandardCharsets.UTF_8));
                if (s != null) return s;
            } catch (IOException | RuntimeException ignored) {
                // try the next copy
            }
        }
        return null;
    }

    static QuillSummary fromQuillJson(String path, byte[] data) {
        Object root = CrateJson.parse(new String(data, StandardCharsets.UTF_8));
        if (!(root instanceof Map<?, ?> doc) || !"edx-quill".equals(doc.get("format"))) return null;
        String title = doc.get("meta") instanceof Map<?, ?> meta && meta.get("title") instanceof String t ? t : null;
        int[] words = {0};
        List<String> headings = new ArrayList<>();
        if (doc.get("body") instanceof List<?> body) walkBlocks(body, words, headings);
        return new QuillSummary(path, title, words[0], headings);
    }

    private static void walkBlocks(List<?> blocks, int[] words, List<String> headings) {
        for (Object o : blocks) {
            if (!(o instanceof Map<?, ?> b)) continue;
            if ("table".equals(b.get("type")) && b.get("rows") instanceof List<?> rows) {
                for (Object row : rows) if (row instanceof List<?> cells) for (Object cell : cells) if (cell instanceof List<?> ps) walkBlocks(ps, words, headings);
                continue;
            }
            StringBuilder text = new StringBuilder();
            if (b.get("runs") instanceof List<?> runs) {
                for (Object r : runs) if (r instanceof Map<?, ?> run && run.get("text") instanceof String t) text.append(t);
            }
            words[0] += countWords(text);
            Object style = b.get("style");
            if (style instanceof String s && (s.startsWith("Heading") || s.equals("Title")) && headings.size() < 50 && !text.isEmpty()) {
                headings.add(text.toString().strip());
            }
        }
    }

    static QuillSummary fromDocx(String path, byte[] data) throws IOException {
        String xml = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry z;
            while ((z = zip.getNextEntry()) != null) {
                if (z.getName().equals("word/document.xml")) {
                    xml = new String(zip.readNBytes(MAX_BYTES), StandardCharsets.UTF_8);
                    break;
                }
            }
        }
        if (xml == null) return null;
        int words = 0;
        List<String> headings = new ArrayList<>();
        Matcher para = Pattern.compile("<w:p[ >].*?</w:p>", Pattern.DOTALL).matcher(xml);
        Pattern text = Pattern.compile("<w:t(?: [^>]*)?>([^<]*)</w:t>");
        Pattern style = Pattern.compile("<w:pStyle w:val=\"(Heading\\d|Title)\"");
        while (para.find()) {
            String p = para.group();
            StringBuilder sb = new StringBuilder();
            Matcher t = text.matcher(p);
            while (t.find()) sb.append(unescape(t.group(1)));
            words += countWords(sb);
            if (style.matcher(p).find() && headings.size() < 50 && !sb.isEmpty()) headings.add(sb.toString().strip());
        }
        return new QuillSummary(path, null, words, headings);
    }

    static QuillSummary fromText(String path, String text) {
        List<String> headings = new ArrayList<>();
        for (String line : text.split("\\R")) {
            if (line.startsWith("#") && headings.size() < 50) headings.add(line.replaceFirst("^#+\\s*", ""));
        }
        return new QuillSummary(path, null, countWords(text), headings);
    }

    static int countWords(CharSequence s) {
        int n = 0;
        Matcher m = WORD.matcher(s);
        while (m.find()) n++;
        return n;
    }

    private static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }
}
