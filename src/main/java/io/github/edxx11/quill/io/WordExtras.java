package io.github.edxx11.quill.io;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * What's in a document that EDX Quill can't keep when it saves, found before anybody saves over the only copy.
 *
 * @param lost what saving would drop, in words, such as "text boxes"
 */
public record WordExtras(List<String> lost) {

    public static final WordExtras NONE = new WordExtras(List.of());

    public WordExtras {
        lost = List.copyOf(lost);
    }

    /** Whether saving over the file would lose something. */
    public boolean any() {
        return !lost.isEmpty();
    }

    /** Everything that would go, as a sentence's worth: "columns, charts and equations". */
    public String list() {
        if (lost.size() < 2) return String.join("", lost);
        return String.join(", ", lost.subList(0, lost.size() - 1)) + " and " + lost.getLast();
    }

    public static WordExtras of(byte[] file, Formats.Kind kind) {
        if (kind != Formats.Kind.DOCX && kind != Formats.Kind.ODT) return NONE;
        Set<String> lost = new LinkedHashSet<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            long total = 0;
            Set<String> objects = new LinkedHashSet<>();   // OpenDocument: things made by other programs, and which are equations
            Set<String> equations = new LinkedHashSet<>();
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.endsWith("vbaProject.bin")) lost.add("macros");
                if (n.startsWith("word/embeddings/")) lost.add("embedded files");
                if (n.equals("word/document.xml") || n.equals("content.xml")) {
                    byte[] b = zip.readNBytes(256 * 1024 * 1024);
                    if ((total += b.length) >= 256L * 1024 * 1024) break;
                    if (n.equals("content.xml")) scanOdt(b, lost, objects);
                    else scanWord(b, lost);
                } else if (n.matches("[^/]+/content\\.xml") && new String(zip.readNBytes(2000), java.nio.charset.StandardCharsets.UTF_8).contains("<math")) {
                    equations.add(n.substring(0, n.indexOf('/')));
                }
            }
            if (!equations.containsAll(objects)) lost.add("charts or other objects");
        } catch (IOException | XMLStreamException | RuntimeException e) {
            return NONE;   // a file too damaged for this is the reader's to complain about
        }
        return new WordExtras(new ArrayList<>(lost));
    }

    private static void scanWord(byte[] data, Set<String> lost) throws XMLStreamException {
        XMLStreamReader x = DocxReader.xml(data);
        Set<String> papers = new LinkedHashSet<>();   // the sizes and margins there are: one of each is normal
        Set<String> edges = new LinkedHashSet<>();
        int cells = 0;
        boolean rows = false;   // inside a row's properties
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("tc")) cells--;
            if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("trPr")) rows = false;
            if (ev != XMLStreamConstants.START_ELEMENT) continue;
            switch (x.getLocalName()) {
                case "rPrChange", "pPrChange", "tblPrChange", "sectPrChange" -> lost.add("tracked formatting");
                case "trPr" -> rows = true;
                case "ins", "del" -> {
                    if (rows) lost.add("tracked table rows");
                }
                case "tbl" -> {
                    if (cells > 0) lost.add("tables inside tables");
                }
                case "tc" -> cells++;
                case "cols" -> {
                    String same = x.getAttributeValue(DocxWriter.W, "equalWidth");
                    String n = x.getAttributeValue(DocxWriter.W, "num");
                    if ("0".equals(same) || "false".equals(same)) lost.add("columns of different widths");
                    else if (n != null && n.matches("[5-9]|\\d\\d+")) lost.add("more than four columns");
                }
                case "chart" -> lost.add("charts");
                case "relIds" -> lost.add("diagrams");
                case "txbxContent" -> lost.add("text boxes");
                case "dropDownList", "comboBox", "checkbox", "ffData" -> lost.add("form fields");
                case "pgSz", "pgMar" -> {
                    StringBuilder b = new StringBuilder(x.getLocalName());
                    for (String k : new String[]{"w", "h", "left", "right", "top", "bottom"}) b.append(' ').append(x.getAttributeValue(DocxWriter.W, k));
                    papers.add(b.toString());
                }
                case "headerReference", "footerReference" -> {
                    edges.add(x.getLocalName() + " " + x.getAttributeValue(DocxWriter.W, "type") + " " + x.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id"));
                    String t = x.getAttributeValue(DocxWriter.W, "type");
                    if ("first".equals(t) || "even".equals(t)) lost.add("different headers on some pages");
                }
                default -> {
                }
            }
        }
        if (papers.size() > 2) lost.add("parts with their own page setup");
        if (edges.stream().filter(e -> e.contains(" default ")).count() > 2) lost.add("parts with their own headers");
    }

    private static void scanOdt(byte[] data, Set<String> lost, Set<String> objects) throws XMLStreamException {
        XMLStreamReader x = DocxReader.xml(data);
        int cells = 0;
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("table-cell")) cells--;
            if (ev != XMLStreamConstants.START_ELEMENT) continue;
            switch (x.getLocalName()) {
                case "format-change" -> lost.add("tracked formatting");
                case "table" -> {
                    if (cells > 0) lost.add("tables inside tables");
                }
                case "table-cell" -> cells++;
                case "columns" -> {
                    for (int i = 0; i < x.getAttributeCount(); i++) {
                        if (x.getAttributeLocalName(i).equals("column-count") && x.getAttributeValue(i).matches("[5-9]|\\d\\d+")) lost.add("more than four columns");
                    }
                }
                case "text-box" -> lost.add("text boxes");
                case "object" -> objects.add(String.valueOf(x.getAttributeValue("http://www.w3.org/1999/xlink", "href")).replaceFirst("^\\./", "").replaceFirst("/$", ""));
                default -> {
                }
            }
        }
    }
}
