package io.github.edxx11.quill.math;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A bit of XML: just enough of it for an equation. Names are without their prefixes. */
public record Xml(String space, String name, Map<String, String> attributes, List<Xml> children, String text) {

    public static final String WORD_MATH = "http://schemas.openxmlformats.org/officeDocument/2006/math";
    public static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final int DEEPEST = 400;

    /** Reads the element {@code x} is at the start of, up to its end. */
    public static Xml read(XMLStreamReader x) throws XMLStreamException {
        return read(x, 0);
    }

    private static Xml read(XMLStreamReader x, int depth) throws XMLStreamException {
        if (depth > DEEPEST) throw new XMLStreamException("An equation has too much inside one another");
        String space = x.getNamespaceURI() == null ? "" : x.getNamespaceURI();
        // the strict kind of Word file has other addresses for the same things
        if (space.endsWith("/officeDocument/math")) space = WORD_MATH;
        else if (space.endsWith("/wordprocessingml/main")) space = WORD;
        String name = x.getLocalName();
        Map<String, String> a = new LinkedHashMap<>();
        for (int i = 0; i < x.getAttributeCount(); i++) {
            String of = x.getAttributeNamespace(i);
            a.put((of != null && of.endsWith("/namespace") ? "xml:" : "") + x.getAttributeLocalName(i), x.getAttributeValue(i));
        }
        List<Xml> in = new ArrayList<>();
        StringBuilder t = new StringBuilder();
        while (x.hasNext()) {
            switch (x.next()) {
                case XMLStreamConstants.START_ELEMENT -> in.add(read(x, depth + 1));
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> t.append(x.getText());
                case XMLStreamConstants.END_ELEMENT -> {
                    return new Xml(space, name, a, in, in.isEmpty() ? t.toString() : "");
                }
                default -> {
                    // comments and the like
                }
            }
        }
        throw new XMLStreamException("An equation has no end");
    }

    /** Reads a piece of text that's one XML element, or returns null if it isn't. */
    public static Xml parse(String s) {
        try {
            XMLInputFactory f = XMLInputFactory.newInstance();
            f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            XMLStreamReader x = f.createXMLStreamReader(new StringReader(s));
            while (x.hasNext()) if (x.next() == XMLStreamConstants.START_ELEMENT) return read(x);
            return null;
        } catch (XMLStreamException | RuntimeException e) {
            return null;
        }
    }

    Xml child(String n) {
        for (Xml c : children) if (c.name.equals(n)) return c;
        return null;
    }

    String get(String attribute) {
        return attributes.get(attribute);
    }

    /** The w and m parts of a Word equation as text, the same way every time. The root says what the prefixes mean. */
    public String wordText() {
        StringBuilder b = new StringBuilder();
        word(b, true);
        return b.toString();
    }

    private void word(StringBuilder b, boolean root) {
        String p = space.equals(WORD_MATH) ? "m" : space.equals(WORD) ? "w" : null;
        if (p == null) return;
        b.append('<').append(p).append(':').append(name);
        if (root) b.append(" xmlns:m=\"").append(WORD_MATH).append("\" xmlns:w=\"").append(WORD).append('"');
        attributes.forEach((k, v) -> b.append(' ').append(k.startsWith("xml:") ? k : p + ":" + k).append("=\"").append(escape(v)).append('"'));
        if (children.isEmpty() && text.isEmpty()) {
            b.append("/>");
            return;
        }
        b.append('>');
        // between elements there's only layout; the words are in the innermost
        if (children.isEmpty()) b.append(escape(text));
        for (Xml c : children) c.word(b, false);
        b.append("</").append(p).append(':').append(name).append('>');
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().forEach(c -> {
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                default -> {
                    if (c >= 32 && c != 0xFFFE && c != 0xFFFF && !(c >= 0xD800 && c < 0xE000) || c == '\t' || c == '\n') b.appendCodePoint(c);
                }
            }
        });
        return b.toString();
    }
}
