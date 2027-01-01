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
 * What's in a document that EDX Quill can't keep when it saves, and the changes tracked in it, found before anybody
 * saves over the only copy.
 *
 * @param lost    what saving would drop, in words, such as "text boxes"
 * @param changes how many insertions and deletions are tracked
 * @param people  who made them
 */
public record WordExtras(List<String> lost, int changes, List<String> people) {

    public static final WordExtras NONE = new WordExtras(List.of(), 0, List.of());

    /** How tracked changes are shown. */
    public enum Changes {
        /** As if every change was accepted. */
        ACCEPTED,
        /** As the document was before them. */
        ORIGINAL,
        /** Insertions underlined in green, deletions struck through in red: ordinary formatting from then on. */
        MARKED
    }

    public WordExtras {
        lost = List.copyOf(lost);
        people = List.copyOf(people);
    }

    /** Whether saving over the file would lose something. */
    public boolean any() {
        return changes > 0 || !lost.isEmpty();
    }

    /** Everything that would go, as a sentence's worth: "tracked changes, columns and equations". */
    public String list() {
        List<String> all = new ArrayList<>();
        if (changes > 0) all.add("tracked changes");
        all.addAll(lost);
        if (all.size() < 2) return String.join("", all);
        return String.join(", ", all.subList(0, all.size() - 1)) + " and " + all.getLast();
    }

    public static WordExtras of(byte[] file, Formats.Kind kind) {
        if (kind != Formats.Kind.DOCX && kind != Formats.Kind.ODT) return NONE;
        Set<String> lost = new LinkedHashSet<>();
        Set<String> people = new LinkedHashSet<>();
        int[] changes = {0};
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            long total = 0;
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.endsWith("vbaProject.bin")) lost.add("macros");
                if (n.startsWith("word/embeddings/")) lost.add("embedded files");
                if (n.equals("word/document.xml") || n.equals("content.xml")) {
                    byte[] b = zip.readNBytes(256 * 1024 * 1024);
                    if ((total += b.length) >= 256L * 1024 * 1024) break;
                    if (n.equals("content.xml")) scanOdt(b, lost, people, changes);
                    else scanWord(b, lost, people, changes);
                }
            }
        } catch (IOException | XMLStreamException | RuntimeException e) {
            return NONE;   // a file too damaged for this is the reader's to complain about
        }
        return new WordExtras(new ArrayList<>(lost), changes[0], new ArrayList<>(people));
    }

    private static void scanWord(byte[] data, Set<String> lost, Set<String> people, int[] changes) throws XMLStreamException {
        XMLStreamReader x = DocxReader.xml(data);
        int sections = 0;
        int cells = 0;
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("tc")) cells--;
            if (ev != XMLStreamConstants.START_ELEMENT) continue;
            switch (x.getLocalName()) {
                case "ins", "del", "moveFrom", "moveTo", "rPrChange", "pPrChange" -> {
                    if (!DocxWriter.W.equals(x.getNamespaceURI())) break;
                    changes[0]++;
                    String who = x.getAttributeValue(DocxWriter.W, "author");
                    if (who != null && !who.isBlank()) people.add(who.strip());
                }
                case "tbl" -> {
                    if (cells > 0) lost.add("tables inside tables");
                }
                case "tc" -> cells++;
                case "cols" -> {
                    String n = x.getAttributeValue(DocxWriter.W, "num");
                    if (n != null && !n.equals("1") && !n.equals("0")) lost.add("columns");
                }
                case "oMath" -> lost.add("equations");
                case "chart" -> lost.add("charts");
                case "relIds" -> lost.add("diagrams");
                case "txbxContent" -> lost.add("text boxes");
                case "dropDownList", "comboBox", "checkbox", "ffData" -> lost.add("form fields");
                case "sectPr" -> sections++;
                case "headerReference", "footerReference" -> {
                    String t = x.getAttributeValue(DocxWriter.W, "type");
                    if ("first".equals(t) || "even".equals(t)) lost.add("different headers on some pages");
                }
                default -> {
                }
            }
        }
        if (sections > 1) lost.add("sections with their own page setup");
    }

    private static void scanOdt(byte[] data, Set<String> lost, Set<String> people, int[] changes) throws XMLStreamException {
        XMLStreamReader x = DocxReader.xml(data);
        int cells = 0;
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("table-cell")) cells--;
            if (ev != XMLStreamConstants.START_ELEMENT) continue;
            switch (x.getLocalName()) {
                case "changed-region" -> changes[0]++;
                case "creator" -> {
                    if (changes[0] > 0) people.add(x.getElementText().strip());
                }
                case "table" -> {
                    if (cells > 0) lost.add("tables inside tables");
                }
                case "table-cell" -> cells++;
                case "columns" -> {
                    for (int i = 0; i < x.getAttributeCount(); i++) {
                        if (x.getAttributeLocalName(i).equals("column-count") && !x.getAttributeValue(i).matches("[01]")) lost.add("columns");
                    }
                }
                case "text-box" -> lost.add("text boxes");
                case "object" -> lost.add("charts, equations or other objects");
                default -> {
                }
            }
        }
        people.remove("");
    }
}
