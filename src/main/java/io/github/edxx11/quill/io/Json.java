package io.github.edxx11.quill.io;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small JSON reader and writer, so EDX Quill needs no libraries.
 *
 * <p>Reading gives {@code Map<String, Object>} (in file order), {@code List<Object>}, {@code String},
 * {@code Long} (whole numbers that fit), {@code Double}, {@code Boolean} or {@code null}. Writing accepts
 * the same types plus any {@link Number} and {@link CharSequence}.
 */
public final class Json {

    private Json() {
    }

    /** Thrown for text that isn't valid JSON, with the position of the problem. */
    public static final class JsonException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        public JsonException(String message, int position) {
            super(message + " (at character " + position + ")");
        }
    }

    // ------------------------------------------------------------------ writing

    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        write(sb, value, 0);
        return sb.append('\n').toString();
    }

    private static void write(StringBuilder sb, Object v, int indent) {
        switch (v) {
            case null -> sb.append("null");
            case Boolean b -> sb.append(b);
            case Double d when d.isNaN() || d.isInfinite() -> sb.append("null");
            case Float f when f.isNaN() || f.isInfinite() -> sb.append("null");
            case Number n -> sb.append(n);
            case CharSequence s -> quote(sb, s.toString());
            case Map<?, ?> m -> {
                if (m.isEmpty()) {
                    sb.append("{}");
                    return;
                }
                sb.append("{\n");
                int i = 0;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    pad(sb, indent + 1);
                    quote(sb, String.valueOf(e.getKey()));
                    sb.append(": ");
                    write(sb, e.getValue(), indent + 1);
                    sb.append(++i < m.size() ? ",\n" : "\n");
                }
                pad(sb, indent);
                sb.append('}');
            }
            case Iterable<?> list -> {
                List<Object> items = new ArrayList<>();
                list.forEach(items::add);
                if (items.isEmpty()) {
                    sb.append("[]");
                    return;
                }
                boolean simple = items.stream().allMatch(x -> x == null || x instanceof Number || x instanceof Boolean
                        || (x instanceof CharSequence cs && cs.length() < 40));
                if (simple) {
                    sb.append('[');
                    for (int i = 0; i < items.size(); i++) {
                        if (i > 0) sb.append(", ");
                        write(sb, items.get(i), indent);
                    }
                    sb.append(']');
                    return;
                }
                sb.append("[\n");
                for (int i = 0; i < items.size(); i++) {
                    pad(sb, indent + 1);
                    write(sb, items.get(i), indent + 1);
                    sb.append(i + 1 < items.size() ? ",\n" : "\n");
                }
                pad(sb, indent);
                sb.append(']');
            }
            default -> quote(sb, v.toString());
        }
    }

    private static void pad(StringBuilder sb, int indent) {
        sb.append("  ".repeat(indent));
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------------ reading

    public static Object parse(String text) {
        if (text == null) {
            throw new JsonException("No text", 0);
        }
        Reader r = new Reader(text);
        r.space();
        Object v = r.value(0);
        r.space();
        if (r.pos < text.length()) {
            throw new JsonException("Unexpected text after the value", r.pos);
        }
        return v;
    }

    private static final class Reader {
        private static final int MAX_DEPTH = 200;
        private final String s;
        private int pos;

        Reader(String s) {
            this.s = s;
        }

        void space() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        char peek() {
            if (pos >= s.length()) throw new JsonException("Unexpected end of text", pos);
            return s.charAt(pos);
        }

        void expect(char c) {
            if (peek() != c) throw new JsonException("Expected '" + c + "' but found '" + peek() + "'", pos);
            pos++;
        }

        Object value(int depth) {
            if (depth > MAX_DEPTH) throw new JsonException("Nested too deeply", pos);
            char c = peek();
            return switch (c) {
                case '{' -> object(depth);
                case '[' -> array(depth);
                case '"' -> string();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> {
                    if (c == '-' || (c >= '0' && c <= '9')) yield number();
                    throw new JsonException("Unexpected character '" + c + "'", pos);
                }
            };
        }

        Object literal(String word, Object v) {
            if (!s.startsWith(word, pos)) throw new JsonException("Expected " + word, pos);
            pos += word.length();
            return v;
        }

        Map<String, Object> object(int depth) {
            expect('{');
            Map<String, Object> m = new LinkedHashMap<>();
            space();
            if (peek() == '}') {
                pos++;
                return m;
            }
            while (true) {
                space();
                String key = string();
                space();
                expect(':');
                space();
                m.put(key, value(depth + 1));
                space();
                if (peek() == ',') {
                    pos++;
                    continue;
                }
                expect('}');
                return m;
            }
        }

        List<Object> array(int depth) {
            expect('[');
            List<Object> list = new ArrayList<>();
            space();
            if (peek() == ']') {
                pos++;
                return list;
            }
            while (true) {
                space();
                list.add(value(depth + 1));
                space();
                if (peek() == ',') {
                    pos++;
                    continue;
                }
                expect(']');
                return list;
            }
        }

        String string() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = peek();
                pos++;
                if (c == '"') return sb.toString();
                if (c < 0x20) throw new JsonException("Control character in a string", pos - 1);
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                char e = peek();
                pos++;
                switch (e) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (pos + 4 > s.length()) throw new JsonException("Short \\u escape", pos);
                        try {
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw new JsonException("Bad \\u escape", pos);
                        }
                        pos += 4;
                    }
                    default -> throw new JsonException("Bad escape \\" + e, pos - 1);
                }
            }
        }

        Object number() {
            int start = pos;
            if (peek() == '-') pos++;
            digits();
            boolean decimal = false;
            if (pos < s.length() && s.charAt(pos) == '.') {
                decimal = true;
                pos++;
                digits();
            }
            if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                decimal = true;
                pos++;
                if (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) pos++;
                digits();
            }
            String n = s.substring(start, pos);
            if (!decimal) {
                try {
                    return Long.parseLong(n);
                } catch (NumberFormatException tooBig) {
                    // falls through to double
                }
            }
            return Double.parseDouble(n);
        }

        void digits() {
            int start = pos;
            while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            if (pos == start) throw new JsonException("Expected a digit", pos);
        }
    }

    // ------------------------------------------------------------------ helpers for reading maps

    /** A string field, or {@code fallback} when it's missing or not a string. */
    public static String str(Map<?, ?> m, String key, String fallback) {
        return m.get(key) instanceof String s ? s : fallback;
    }

    /** A list of strings, skipping anything that isn't one. */
    public static List<String> strings(Map<?, ?> m, String key) {
        if (!(m.get(key) instanceof List<?> l)) return List.of();
        return l.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }
}
