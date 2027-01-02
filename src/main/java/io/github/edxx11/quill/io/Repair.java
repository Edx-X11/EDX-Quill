package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Block;
import io.github.edxx11.quill.model.Doc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Gets what can be had out of a damaged Word or OpenDocument file: one cut short while copying, with a bad patch in the
 * middle, or with characters in it that XML doesn't allow. Nothing here is used on a file that opens normally.
 */
final class Repair {
    private static final int MOST = 512 * 1024 * 1024;
    private static final int DEEPEST = 300;

    /** What the usual prefixes stand for, for when the line that says so is lost. */
    private static final Map<String, String> SPACES = new HashMap<>();

    static {
        String odf = "urn:oasis:names:tc:opendocument:xmlns:";
        for (String p : new String[]{"office", "text", "style", "table", "meta"}) SPACES.put(p, odf + p + ":1.0");
        SPACES.put("draw", odf + "drawing:1.0");
        SPACES.put("fo", odf + "xsl-fo-compatible:1.0");
        SPACES.put("svg", odf + "svg-compatible:1.0");
        SPACES.put("xlink", "http://www.w3.org/1999/xlink");
        SPACES.put("dc", "http://purl.org/dc/elements/1.1/");
        SPACES.put("w", "http://schemas.openxmlformats.org/wordprocessingml/2006/main");
        SPACES.put("r", "http://schemas.openxmlformats.org/officeDocument/2006/relationships");
        SPACES.put("wp", "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing");
        SPACES.put("a", "http://schemas.openxmlformats.org/drawingml/2006/main");
        SPACES.put("pic", "http://schemas.openxmlformats.org/drawingml/2006/picture");
        SPACES.put("m", "http://schemas.openxmlformats.org/officeDocument/2006/math");
        SPACES.put("cp", "http://schemas.openxmlformats.org/package/2006/metadata/core-properties");
    }

    /** Things that can't be straight inside another of their kind, and what makes it all right again. */
    private static final Map<String, Set<String>> ALONE = Map.of(
            "w:p", Set.of("w:tc", "w:txbxContent", "w:body"), "w:r", Set.of("w:p", "w:tc", "w:txbxContent"), "w:t", Set.of("w:r"),
            "w:tc", Set.of("w:tbl"), "w:tr", Set.of("w:tbl"),
            "text:p", Set.of("table:table-cell", "draw:text-box", "text:note-body", "office:annotation"), "text:h", Set.of("table:table-cell", "draw:text-box"));

    /** Elements that hold words and nothing else. */
    private static final Set<String> WORDS = Set.of("w:t", "w:delText", "w:instrText", "w:delInstrText", "m:t", "a:t", "dc:title", "dc:creator", "cp:keywords", "wp:align", "wp:posOffset");

    /** The document's own outer tags, closed only once all its paragraphs have been. */
    private static final Set<String> OUTER = Set.of("w:document", "w:body", "office:document-content", "office:body", "office:text");

    private Repair() {
    }

    /** The document in a damaged file, or null if there's nothing worth having. */
    static Doc read(byte[] data) {
        try {
            Map<String, byte[]> parts = unzip(data);
            if (parts.isEmpty()) return null;
            byte[] list = parts.get("META-INF/manifest.xml");
            if (list != null && new String(list, StandardCharsets.UTF_8).contains("encryption-data")) return null;
            // the text, by what's in it, if its name was what got damaged
            if (!parts.containsKey("word/document.xml") && !parts.containsKey("content.xml")) for (var e : List.copyOf(parts.entrySet())) {
                String s = new String(e.getValue(), StandardCharsets.UTF_8);
                if (s.contains("<w:body")) parts.put("word/document.xml", e.getValue());
                else if (s.contains("<office:text")) parts.put("content.xml", e.getValue());
            }
            boolean word = parts.containsKey("word/document.xml");
            if (!word && !parts.containsKey("content.xml")) return null;
            String main = word ? "word/document.xml" : "content.xml";
            parts.replaceAll((n, b) -> n.endsWith(".xml") || n.endsWith(".rels") ? xml(b, n.equals(main)) : b);
            parts.values().removeIf(b -> b.length == 0);
            if (!parts.containsKey(main)) return null;
            Doc doc;
            try {
                doc = word ? DocxReader.read(parts) : OdtReader.read(parts);
            } catch (IOException | RuntimeException e) {
                // something beside the text is past mending (the styles, the lists): the words matter more
                parts.keySet().removeIf(n -> n.endsWith(".xml") && !n.equals(main));
                doc = word ? DocxReader.read(parts) : OdtReader.read(parts);
            }
            // the damage can leave everything after it inside something that isn't shown: then the words alone are better
            List<Block> plain = words(new String(parts.get(main), StandardCharsets.UTF_8), word);
            if (new Doc(doc.meta(), plain).plainText().length() > 2 * doc.plainText().length()) doc = new Doc(doc.meta(), plain);
            return empty(doc.body()) ? null : doc;
        } catch (IOException | RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    /** Just the words, a paragraph for each. */
    private static List<Block> words(String s, boolean word) {
        List<Block> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean text = false;
        for (int i = 0; i < s.length(); ) {
            if (s.charAt(i) != '<') {
                int to = s.indexOf('<', i);
                if (to < 0) to = s.length();
                if (text) b.append(s, i, to);
                i = to;
                continue;
            }
            int end = s.indexOf('>', i);
            if (end < 0) break;
            String tag = s.substring(i + 1, end);
            i = end + 1;
            int n = name(tag, tag.startsWith("/") ? 1 : 0);
            String what = tag.substring(0, n);
            if (word ? what.equals("w:p") || what.equals("/w:p") : what.matches("/?text:[ph]")) {
                if (!b.toString().isBlank()) out.add(Block.Para.of(plain(b.toString()).strip()));
                b.setLength(0);
                text = !word && !what.startsWith("/");
            } else if (word) text = what.equals("w:t");
            else if (what.equals("text:s") || what.equals("text:tab")) b.append(' ');
        }
        if (!b.toString().isBlank()) out.add(Block.Para.of(plain(b.toString()).strip()));
        return out;
    }

    private static String plain(String s) {
        return HtmlText.decode(s).replaceAll("\\s+", " ");
    }

    private static boolean empty(List<Block> body) {
        for (Block b : body) {
            if (b instanceof Block.Para p && !p.text().isBlank()) return false;
            if (b instanceof Block.Table t) for (var row : t.rows()) for (var cell : row) if (!empty(new ArrayList<>(cell))) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------- zip

    /** Every file in a zip that can be got out, even in part: the list at its end isn't needed. */
    static Map<String, byte[]> unzip(byte[] d) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        long total = 0;
        for (int i = 0; i + 30 < d.length; i++) {
            if (d[i] != 'P' || d[i + 1] != 'K' || d[i + 2] != 3 || d[i + 3] != 4) continue;
            int method = two(d, i + 8);
            int packed = two(d, i + 18) | two(d, i + 20) << 16;
            int nameLength = two(d, i + 26);
            int start = i + 30 + nameLength + two(d, i + 28);
            if (nameLength == 0 || nameLength > 1000 || start >= d.length) continue;
            String name = new String(d, i + 30, nameLength, StandardCharsets.UTF_8);
            byte[] file = null;
            int end = i + 4;
            if (method == 0) {
                int to = packed > 0 && packed <= d.length - start ? start + packed : next(d, start);
                file = java.util.Arrays.copyOfRange(d, start, to);
                end = to;
            } else if (method == 8) {
                Inflater f = new Inflater(true);
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[1 << 15];
                try {
                    f.setInput(d, start, d.length - start);
                    int n;
                    while ((n = f.inflate(buf)) > 0) {
                        b.write(buf, 0, n);
                        if ((total += n) > MOST) throw new IOException("Too big");
                    }
                    if (f.finished()) end = d.length - f.getRemaining();
                } catch (DataFormatException e) {
                    // the rest of this one is lost, but not what came out just before
                    b.write(buf, 0, (int) Math.max(0, Math.min(buf.length, f.getBytesWritten() - b.size())));
                } finally {
                    f.end();
                }
                file = b.toByteArray();
            }
            if (file != null && file.length > 0 && (!out.containsKey(name) || out.get(name).length < file.length)) out.put(name, file);
            // on past it only if something starts there: junk can unpack too, and run on over the files after it
            if (end + 1 < d.length && d[end] == 'P' && d[end + 1] == 'K') i = Math.max(i, end - 1);
        }
        return out;
    }

    private static int two(byte[] d, int i) {
        return d[i] & 255 | (d[i + 1] & 255) << 8;
    }

    private static int next(byte[] d, int i) {
        for (; i + 4 <= d.length; i++) if (d[i] == 'P' && d[i + 1] == 'K' && (d[i + 2] == 3 && d[i + 3] == 4 || d[i + 2] == 1 && d[i + 3] == 2)) return i;
        return d.length;
    }

    // ------------------------------------------------------------------------------------------- xml

    /** The same XML with every tag closed and nothing in it that XML doesn't allow. */
    static byte[] xml(byte[] data, boolean main) {
        // one bad byte mustn't turn every accent in the document into two other letters
        boolean wide = data.length > 1 && (data[0] & 255) >= 0xFE && (data[1] & 255) >= 0xFE;
        String s = wide ? new String(data, StandardCharsets.UTF_16) : new String(data, StandardCharsets.UTF_8);
        StringBuilder b = new StringBuilder(s.length() + 200).append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        List<String> open = new ArrayList<>();
        List<Set<String>> known = new ArrayList<>();
        int lastPara = Math.max(Math.max(s.lastIndexOf("<w:p>"), s.lastIndexOf("<w:p ")), Math.max(s.lastIndexOf("<text:p"), s.lastIndexOf("<text:h")));
        int i = 0;
        boolean done = false;
        while (i < s.length() && !done) {
            char c = s.charAt(i);
            if (c != '<') {
                int to = s.indexOf('<', i);
                if (to < 0) to = s.length();
                if (!open.isEmpty()) words(s, i, to, b);
                i = to;
                continue;
            }
            if (s.startsWith("<![CDATA[", i)) {
                int to = s.indexOf("]]>", i);
                if (!open.isEmpty()) b.append(DocxWriter.text(s.substring(i + 9, to < 0 ? s.length() : to)));
                i = to < 0 ? s.length() : to + 3;
                continue;
            }
            if (s.startsWith("<!--", i) && s.indexOf("-->", i) > 0) {
                i = s.indexOf("-->", i) + 3;
                continue;
            }
            // a tag ends at its >, unless another starts first
            int to = i + 1;
            char quote = 0;
            while (to < s.length()) {
                char q = s.charAt(to);
                if (q == '<' || quote == 0 && q == '>') break;
                if (quote != 0 ? q == quote : q == '"' || q == '\'') quote = quote == 0 ? q : 0;
                to++;
            }
            if ((to >= s.length() || s.charAt(to) == '<') && quote != 0) {
                int gt = s.indexOf('>', i);   // a quote is missing
                if (gt > 0 && gt < to) to = gt;
            }
            boolean whole = to < s.length() && s.charAt(to) == '>';
            String tag = s.substring(i + 1, to);
            i = whole ? to + 1 : to;
            if (!whole || tag.startsWith("?") || tag.startsWith("!")) continue;
            if (tag.startsWith("/")) {
                String n = tag.substring(1).strip();
                int at = open.lastIndexOf(n);
                if (at < 0 || OUTER.contains(n) && i <= lastPara) continue;   // nothing to close, or closing it would lose what's still to come
                close(b, open, known, at);
                done = open.isEmpty();
                continue;
            }
            boolean empty = tag.endsWith("/");
            int p = name(tag, 0);
            if (p == 0) continue;
            String n = tag.substring(0, p);
            if (!open.isEmpty() && WORDS.contains(open.getLast())) close(b, open, known, open.size() - 1);
            if (main) for (String o : above(n, open)) {
                // the document's own outer tags are lost: put them back
                Set<String> here = new HashSet<>(open.isEmpty() ? Set.of("xml", "xmlns") : known.getLast());
                String space = o.substring(0, o.indexOf(':'));
                b.append('<').append(o).append(here.add(space) ? " xmlns:" + space + "=\"" + SPACES.get(space) + "\">" : ">");
                open.add(o);
                known.add(here);
            }
            Set<String> ends = ALONE.get(n);
            if (ends != null) {
                int at = open.lastIndexOf(n);
                if (at >= 0 && open.subList(at + 1, open.size()).stream().noneMatch(ends::contains)) close(b, open, known, at);
            }
            if (open.size() >= DEEPEST) continue;
            Map<String, String> attrs = attributes(tag, p);
            Set<String> here = new HashSet<>(open.isEmpty() ? Set.of("xml", "xmlns") : known.getLast());
            attrs.replaceAll((k, v) -> k.startsWith("xmlns:") && SPACES.containsKey(k.substring(6)) ? SPACES.get(k.substring(6)) : v);
            attrs.entrySet().removeIf(e -> e.getKey().startsWith("xmlns:") && e.getValue().isBlank());
            for (String k : attrs.keySet()) if (k.startsWith("xmlns:")) here.add(k.substring(6));
            List<String> names = new ArrayList<>(attrs.keySet());
            names.add(n);
            for (String k : names) {
                int colon = k.indexOf(':');
                if (colon > 0 && here.add(k.substring(0, colon))) attrs.put("xmlns:" + k.substring(0, colon), SPACES.getOrDefault(k.substring(0, colon), "urn:lost:" + k.substring(0, colon)));
            }
            b.append('<').append(n);
            attrs.forEach((k, v) -> {
                b.append(' ').append(k).append("=\"");
                words(v, 0, v.length(), b);
                b.append('"');
            });
            if (empty) b.append("/>");
            else {
                b.append('>');
                open.add(n);
                known.add(here);
            }
            if (empty && open.isEmpty()) break;
        }
        if (!done) close(b, open, known, 0);
        if (b.indexOf("<", 5) < 0) return new byte[0];
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** The outer tags missing around an element at the top of a document's main part. */
    private static List<String> above(String n, List<String> open) {
        boolean odf = n.startsWith("office:") || n.startsWith("text:") || n.startsWith("table:") || n.startsWith("draw:");
        if (!odf && !n.startsWith("w:")) return List.of();
        List<String> path = odf ? List.of("office:document-content", "office:body", "office:text") : List.of("w:document", "w:body");
        if (open.size() >= path.size()) return List.of();
        for (int i = 0; i < open.size(); i++) if (!open.get(i).equals(path.get(i))) return List.of();
        int to = path.indexOf(n);
        if (to < 0) to = odf ? n.startsWith("office:") ? 1 : n.startsWith("text:list-style") ? 1 : path.size() : n.equals("w:background") ? 1 : path.size();
        return to <= open.size() ? List.of() : path.subList(open.size(), to);
    }

    private static void close(StringBuilder b, List<String> open, List<Set<String>> known, int down) {
        while (open.size() > down) {
            b.append("</").append(open.removeLast()).append('>');
            known.removeLast();
        }
    }

    /** Where the name that starts at {@code i} ends. */
    private static int name(String s, int i) {
        int from = i;
        boolean colon = false;
        for (; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean letter = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_';
            boolean first = i == from || s.charAt(i - 1) == ':';
            if (c == ':' && !first && !colon) colon = true;
            else if (!letter && (first || !(c >= '0' && c <= '9' || c == '-' || c == '.'))) break;
        }
        return i > from && s.charAt(i - 1) == ':' ? from : i;
    }

    private static Map<String, String> attributes(String s, int i) {
        Map<String, String> out = new LinkedHashMap<>();
        while (i < s.length()) {
            int to = name(s, i);
            if (to == i || i > 0 && !Character.isWhitespace(s.charAt(i - 1))) {
                i++;
                continue;
            }
            String n = s.substring(i, to);
            i = to;
            while (i < s.length() && (Character.isWhitespace(s.charAt(i)) || s.charAt(i) == '=')) i++;
            if (i >= s.length() || s.charAt(i) != '"' && s.charAt(i) != '\'') continue;
            int end = s.indexOf(s.charAt(i), i + 1);
            if (end < 0) break;
            out.putIfAbsent(n, s.substring(i + 1, end));
            i = end + 1;
        }
        return out;
    }

    /** Text or an attribute's value, with what's wrong in it put right. */
    private static void words(String s, int i, int to, StringBuilder b) {
        for (; i < to; i++) {
            char c = s.charAt(i);
            if (c == '&') {
                int semi = s.indexOf(';', i);
                String e = semi > 0 && semi < to && semi - i < 12 ? s.substring(i + 1, semi) : "";
                if (Set.of("amp", "lt", "gt", "quot", "apos").contains(e)) b.append('&').append(e).append(';');
                else if (e.matches("#x?[0-9a-fA-F]+")) {
                    try {
                        int n = e.startsWith("#x") ? Integer.parseInt(e.substring(2), 16) : Integer.parseInt(e.substring(1));
                        String one = Character.toString(n);
                        if (DocxWriter.storable(one, 0)) b.append("&#").append(n).append(';');
                    } catch (IllegalArgumentException x) {
                        // a number that's no character
                    }
                } else {
                    b.append("&amp;");
                    continue;
                }
                i = semi;
            } else if (DocxWriter.storable(s, i)) {
                if (c == '<') b.append("&lt;");
                else if (c == '>') b.append("&gt;");
                else if (c == '"') b.append("&quot;");
                else b.append(c);
            }
        }
    }
}
