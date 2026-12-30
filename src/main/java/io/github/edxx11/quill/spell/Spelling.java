package io.github.edxx11.quill.spell;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Spell checking for the editor: the chosen dictionary, words added by hand, and finding mistakes in text. */
public final class Spelling {

    /** The dictionary that comes with EDX Quill. */
    public static final String ENGLISH = "English (UK and US)";

    /** Words: letters with apostrophes inside. */
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}]+(?:['\u2019][\\p{L}\\p{M}]+)*");
    /** Things that aren't prose: addresses, file names, things_like_this. */
    private static final Pattern SKIP = Pattern.compile("\\S*(?:://|www\\.|@\\S+\\.|\\\\|_)\\S*|\\b\\w+\\.\\w{2,5}\\b(?=\\s|$)");

    /** A word that looks wrong, by its place in the text. */
    public record Mistake(int start, int end, String word) {
    }

    private final Path personalFile;
    private final Set<String> personal = ConcurrentHashMap.newKeySet();
    private final Set<String> ignored = ConcurrentHashMap.newKeySet();
    private final Map<String, Boolean> seen = new ConcurrentHashMap<>();
    private volatile Dictionary dictionary;

    /** @param folder where words added by hand are kept (personal-dictionary.txt) */
    public Spelling(Path folder) {
        personalFile = folder.resolve("personal-dictionary.txt");
        try {
            if (Files.isRegularFile(personalFile)) for (String w : Files.readAllLines(personalFile, StandardCharsets.UTF_8)) if (!w.isBlank()) personal.add(w.strip());
        } catch (IOException e) {
            // unreadable: start with none
        }
    }

    /** Loads a dictionary by the name {@link #available} gives it. Takes a moment: not for the Swing thread. */
    public void use(String name) throws IOException {
        Path p = name.equals(ENGLISH) ? null : available().get(name);
        dictionary = p == null ? Dictionary.english() : Dictionary.open(p);
        seen.clear();
    }

    public boolean ready() {
        return dictionary != null;
    }

    public boolean knows(String word) {
        Dictionary d = dictionary;
        if (d == null || word.length() < 2) return true;
        if (personal.contains(word) || personal.contains(word.toLowerCase(Locale.ROOT)) || ignored.contains(word)) return true;
        if (seen.size() > 50_000) seen.clear();
        return seen.computeIfAbsent(word, d::knows);
    }

    public List<String> suggest(String word) {
        Dictionary d = dictionary;
        return d == null ? List.of() : d.suggest(word, 6);
    }

    public void add(String word) {
        if (!personal.add(word)) return;
        try {
            Files.createDirectories(personalFile.getParent());
            Files.write(personalFile, personal.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            // it still counts until EDX Quill closes
        }
    }

    /** Accepts a word until EDX Quill closes. */
    public void ignore(String word) {
        ignored.add(word);
    }

    /** The mistakes in a paragraph. Words with digits, in capitals, or that are part of an address are left alone. */
    public List<Mistake> check(String text) {
        List<Mistake> out = new ArrayList<>();
        if (dictionary == null) return out;
        List<int[]> skip = new ArrayList<>();
        Matcher s = SKIP.matcher(text);
        while (s.find()) skip.add(new int[]{s.start(), s.end()});
        Matcher m = WORD.matcher(text);
        next:
        while (m.find()) {
            for (int[] r : skip) if (m.start() < r[1] && m.end() > r[0]) continue next;
            boolean digit = m.start() > 0 && Character.isDigit(text.charAt(m.start() - 1)) || m.end() < text.length() && Character.isDigit(text.charAt(m.end()));
            String w = m.group();
            if (digit || w.length() > 60 || w.equals(w.toUpperCase(Locale.ROOT))) continue;
            // camelCase is a name in code, not a word
            if (!w.substring(1).equals(w.substring(1).toLowerCase(Locale.ROOT))) continue;
            if (!knows(w)) out.add(new Mistake(m.start(), m.end(), w));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------ dictionaries

    /** Every dictionary on this computer by name: EDX Quill's own first, then ones other programs installed. */
    public Map<String, Path> available() {
        Map<String, Path> out = new LinkedHashMap<>();
        out.put(ENGLISH, null);
        Map<String, Path> found = new TreeMap<>();
        Set<Path> roots = new HashSet<>();
        roots.add(personalFile.resolveSibling("dictionaries"));
        String home = System.getProperty("user.home");
        for (String p : new String[]{"/usr/share/hunspell", "/usr/share/myspell", "/usr/share/myspell/dicts", "/usr/local/share/hunspell", home + "/Library/Spelling", "/Library/Spelling",
                "/Applications/LibreOffice.app/Contents/Resources/extensions", "/usr/lib/libreoffice/share/extensions", "/opt/libreoffice/share/extensions"}) roots.add(Path.of(p));
        for (String env : new String[]{"ProgramFiles", "ProgramFiles(x86)"}) {
            String pf = System.getenv(env);
            if (pf != null) roots.add(Path.of(pf, "LibreOffice", "share", "extensions"));
        }
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> files = Files.walk(root, 3)) {
                files.filter(f -> f.toString().endsWith(".dic") && !f.getFileName().toString().startsWith("hyph")
                        && Files.isRegularFile(Path.of(f.toString().replaceFirst("\\.dic$", ".aff")))).forEach(f -> {
                    String code = f.getFileName().toString().replaceFirst("\\.dic$", "");
                    found.putIfAbsent(label(code), f);
                });
            } catch (IOException | RuntimeException e) {
                // a folder that can't be read has no dictionaries for us
            }
        }
        out.putAll(found);
        return out;
    }

    /** "de_DE_frami" as "German (Germany)". */
    static String label(String code) {
        String[] p = code.split("[_-]");
        Locale l = p.length > 1 && p[1].length() == 2 ? Locale.of(p[0], p[1].toUpperCase(Locale.ROOT)) : Locale.of(p[0]);
        String name = l.getDisplayName(Locale.ENGLISH);
        return name.equals(code) || name.isBlank() ? code : name;
    }
}
