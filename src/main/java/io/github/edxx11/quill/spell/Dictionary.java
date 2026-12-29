package io.github.edxx11.quill.spell;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A Hunspell dictionary (the .aff and .dic pair LibreOffice and Firefox use): checks words with their endings and
 * beginnings, and suggests corrections. Compound-word rules aren't read, so languages that join words freely
 * (German, Dutch) will question some long ones.
 */
public final class Dictionary {

    private record Affix(String strip, String add, Pattern condition, boolean cross, String more) {
    }

    private enum Flags { CHAR, LONG, NUM }

    /** Words with their flags; a word listed twice has both sets. */
    private final Map<String, String> words = new HashMap<>(120_000);
    private final Map<String, List<Affix>> suffixes = new HashMap<>();
    private final Map<String, List<Affix>> prefixes = new HashMap<>();
    /** Affixes by the text they add, so a lookup only tries ones the word really has. */
    private final Map<String, List<Map.Entry<String, Affix>>> byEnd = new HashMap<>();
    private final Map<String, List<Map.Entry<String, Affix>>> byStart = new HashMap<>();
    private final List<String[]> replacements = new ArrayList<>();
    private final List<String> aliases = new ArrayList<>();
    private Flags flagKind = Flags.CHAR;
    private String forbidden = "";
    private String noSuggest = "";
    private String onlyWithAffix = "";
    private String letters = "esianrtolcdugmphbyfvkwzxjq'";
    private int longestAffix = 1;
    /** Whether British spellings count too: the built-in English list is American at heart. */
    private final boolean british;

    private Dictionary(boolean british) {
        this.british = british;
    }

    /** The English that comes with EDX Quill: British and American spellings both pass. */
    public static Dictionary english() throws IOException {
        try (InputStream aff = Dictionary.class.getResourceAsStream("/spelling/en.aff"); InputStream dic = Dictionary.class.getResourceAsStream("/spelling/en.dic")) {
            if (aff == null || dic == null) throw new IOException("The English dictionary is missing from this copy of EDX Quill.");
            Dictionary d = load(aff.readAllBytes(), dic.readAllBytes(), true);
            // everyday words younger than the list, or left out of it
            for (String w : "ok okay wifi emoji emojis selfie selfies podcast podcasts blog blogs vlog hashtag hashtags app apps wiki wikis login logins signup dropdown dropdowns screenshot screenshots".split(" ")) d.words.putIfAbsent(w, "");
            return d;
        }
    }

    /** A dictionary from its .dic file; the .aff beside it says how words change. */
    public static Dictionary open(Path dic) throws IOException {
        Path aff = dic.resolveSibling(dic.getFileName().toString().replaceFirst("(?i)\\.dic$", ".aff"));
        return load(Files.isRegularFile(aff) ? Files.readAllBytes(aff) : new byte[0], Files.readAllBytes(dic), false);
    }

    static Dictionary load(byte[] aff, byte[] dic, boolean british) {
        Dictionary d = new Dictionary(british);
        Charset cs = StandardCharsets.UTF_8;
        for (String line : new String(aff, StandardCharsets.ISO_8859_1).split("\\R")) {
            if (!line.startsWith("SET ")) continue;
            try {
                cs = Charset.forName(line.substring(4).strip().replace("microsoft-cp", "windows-"));
            } catch (IllegalArgumentException ignored) {
                // an encoding Java doesn't know: UTF-8 is the likeliest
            }
        }
        d.readAffixes(new String(aff, cs));
        d.readWords(new String(dic, cs));
        return d;
    }

    private void readAffixes(String text) {
        for (String raw : text.split("\\R")) {
            String[] f = raw.strip().split("\\s+");
            if (f.length < 2) continue;
            switch (f[0]) {
                case "FLAG" -> flagKind = switch (f[1]) {
                    case "long" -> Flags.LONG;
                    case "num" -> Flags.NUM;
                    default -> Flags.CHAR;
                };
                case "TRY" -> letters = f[1].toLowerCase(Locale.ROOT).codePoints().distinct().collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
                case "FORBIDDENWORD" -> forbidden = f[1];
                case "NOSUGGEST" -> noSuggest = f[1];
                case "NEEDAFFIX", "ONLYINCOMPOUND" -> onlyWithAffix = f[1];
                case "AF" -> aliases.add(f[1]);
                case "REP" -> {
                    if (f.length >= 3) replacements.add(new String[]{f[1].replace("_", " "), f[2].replace("_", " ")});
                }
                case "SFX", "PFX" -> {
                    if (f.length < 5) break;   // the header line of a group: its cross-product letter is read below
                    boolean suffix = f[0].equals("SFX");
                    String add = f[3];
                    String more = "";
                    int slash = add.indexOf('/');
                    if (slash >= 0) {
                        more = add.substring(slash + 1);
                        add = add.substring(0, slash);
                    }
                    if (add.equals("0")) add = "";
                    String strip = f[2].equals("0") ? "" : f[2];
                    Pattern cond = null;
                    if (!f[4].equals(".")) {
                        try {
                            cond = Pattern.compile(suffix ? f[4] + "$" : "^" + f[4]);
                        } catch (java.util.regex.PatternSyntaxException e) {
                            break;
                        }
                    }
                    Affix a = new Affix(strip, add, cond, crossing.getOrDefault(f[0] + f[1], true), more);
                    (suffix ? suffixes : prefixes).computeIfAbsent(f[1], k -> new ArrayList<>()).add(a);
                    (suffix ? byEnd : byStart).computeIfAbsent(add, k -> new ArrayList<>()).add(Map.entry(f[1], a));
                    longestAffix = Math.max(longestAffix, add.length());
                }
                default -> {
                }
            }
            if ((f[0].equals("SFX") || f[0].equals("PFX")) && f.length == 4) crossing.put(f[0] + f[1], f[2].equals("Y"));
        }
    }

    private final Map<String, Boolean> crossing = new HashMap<>();

    private void readWords(String text) {
        boolean first = true;
        for (String line : text.split("\\R")) {
            if (first) {
                first = false;
                if (line.strip().matches("\\d+")) continue;
            }
            int tab = line.indexOf('\t');
            String entry = (tab >= 0 ? line.substring(0, tab) : line).strip();
            int morph = entry.indexOf(' ');
            if (morph > 0 && entry.indexOf(':', morph) > 0) entry = entry.substring(0, morph);   // "word po:noun"
            if (entry.isEmpty()) continue;
            int slash = entry.indexOf('/');
            while (slash > 0 && entry.charAt(slash - 1) == '\\') slash = entry.indexOf('/', slash + 1);
            String word = (slash > 0 ? entry.substring(0, slash) : entry).replace("\\/", "/");
            String flags = slash > 0 ? entry.substring(slash + 1) : "";
            if (!aliases.isEmpty() && flags.matches("\\d+")) {
                int i = Integer.parseInt(flags);
                flags = i < aliases.size() ? aliases.get(i) : "";
            }
            words.merge(word, flags, (a, b) -> flagKind == Flags.NUM && !a.isEmpty() && !b.isEmpty() ? a + "," + b : a + b);
        }
    }

    private boolean has(String flags, String flag) {
        if (flags == null || flag.isEmpty()) return false;
        return switch (flagKind) {
            case CHAR -> flags.contains(flag);
            case LONG -> {
                for (int i = 0; i + 1 < flags.length(); i += 2) if (flags.startsWith(flag, i)) yield true;
                yield false;
            }
            case NUM -> ("," + flags + ",").contains("," + flag + ",");
        };
    }

    // ----------------------------------------------------------------------------------------- checking

    /** Whether a word is spelled right. Case follows the usual rules: "Paris" needs its capital, "Table" may have one. */
    public boolean knows(String word) {
        String w = word.replace('\u2019', '\'');
        if (exact(w)) return true;
        String lower = w.toLowerCase(Locale.ROOT);
        boolean allCaps = w.length() > 1 && w.equals(w.toUpperCase(Locale.ROOT));
        boolean capital = Character.isUpperCase(w.charAt(0)) && w.substring(1).equals(lower.substring(Math.min(1, lower.length())));
        if ((capital || allCaps) && exact(lower)) return true;
        if (allCaps && exact(Character.toUpperCase(lower.charAt(0)) + lower.substring(1))) return true;
        if (w.endsWith("'s") && w.length() > 3) return knows(w.substring(0, w.length() - 2));
        if (w.endsWith("'") && w.length() > 2) return knows(w.substring(0, w.length() - 1));
        return british && (capital || allCaps || w.equals(lower)) && British.passes(lower, this::exact);
    }

    private boolean exact(String w) {
        String own = words.get(w);
        if (own != null) {
            if (has(own, forbidden)) return false;
            if (!has(own, onlyWithAffix)) return true;
        }
        if (affixed(w, null)) return true;
        for (int n = Math.min(longestAffix, w.length() - 1); n > 0; n--) {
            for (var e : byStart.getOrDefault(w.substring(0, n), List.of())) {
                Affix p = e.getValue();
                String stem = p.strip() + w.substring(n);
                if (p.condition() != null && !p.condition().matcher(stem).find()) continue;
                if (has(words.get(stem), e.getKey())) return true;
                if (p.cross() && affixed(stem, e.getKey())) return true;
            }
        }
        return false;
    }

    /** Whether {@code w} is a listed word with an ending it may have (and, if asked, that also takes a prefix). */
    private boolean affixed(String w, String prefixFlag) {
        for (int n = Math.min(longestAffix, w.length() - 1); n >= 0; n--) {
            for (var e : byEnd.getOrDefault(w.substring(w.length() - n), List.of())) {
                Affix s = e.getValue();
                if (prefixFlag != null && !s.cross()) continue;
                String stem = w.substring(0, w.length() - n) + s.strip();
                if (s.condition() != null && !s.condition().matcher(stem).find()) continue;
                String flags = words.get(stem);
                if (has(flags, e.getKey()) && !has(flags, forbidden) && (prefixFlag == null || has(flags, prefixFlag) || has(s.more(), prefixFlag))) return true;
                // endings that take endings of their own
                if (n > 0 && flags == null) {
                    for (int m = Math.min(longestAffix, stem.length() - 1); m > 0; m--) {
                        for (var e2 : byEnd.getOrDefault(stem.substring(stem.length() - m), List.of())) {
                            if (!has(e2.getValue().more(), e.getKey())) continue;
                            String root = stem.substring(0, stem.length() - m) + e2.getValue().strip();
                            if (has(words.get(root), e2.getKey())) return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------------------- suggesting

    /** Up to {@code most} corrections, likeliest first. */
    public List<String> suggest(String word, int most) {
        String w = word.replace('\u2019', '\'');
        String lower = w.toLowerCase(Locale.ROOT);
        boolean capital = Character.isUpperCase(w.charAt(0));
        boolean allCaps = w.length() > 1 && w.equals(w.toUpperCase(Locale.ROOT));
        Set<String> out = new LinkedHashSet<>();
        // proper names written small
        String cap = Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
        if (!capital && exact(cap)) out.add(cap);
        for (String[] r : replacements) {
            String from = r[0].replaceAll("^\\^|\\$$", "");
            for (int i = lower.indexOf(from); i >= 0 && !from.isEmpty(); i = lower.indexOf(from, i + 1)) {
                if (r[0].startsWith("^") && i > 0 || r[0].endsWith("$") && i + from.length() < lower.length()) continue;
                offer(out, lower.substring(0, i) + r[1] + lower.substring(i + from.length()));
            }
        }
        // one slip of the fingers: two letters swapped, one missing, one extra, one wrong
        int n = lower.length();
        for (int i = 0; i + 1 < n; i++) offer(out, lower.substring(0, i) + lower.charAt(i + 1) + lower.charAt(i) + lower.substring(i + 2));
        for (int i = 0; i < n; i++) if (n > 2) offer(out, lower.substring(0, i) + lower.substring(i + 1));
        for (int i = 0; i <= n; i++) for (char c : letters.toCharArray()) offer(out, lower.substring(0, i) + c + lower.substring(i));
        for (int i = 0; i < n; i++) for (char c : letters.toCharArray()) offer(out, lower.substring(0, i) + c + lower.substring(i + 1));
        for (int i = 2; i < n - 1; i++) if (exact(lower.substring(0, i)) && exact(lower.substring(i))) out.add(lower.substring(0, i) + " " + lower.substring(i));
        if (out.size() < 3 && n > 3) near(out, lower);
        List<String> done = new ArrayList<>();
        for (String s : out) {
            if (s.equalsIgnoreCase(w) && s.equals(w)) continue;
            done.add(allCaps ? s.toUpperCase(Locale.ROOT) : capital ? Character.toUpperCase(s.charAt(0)) + s.substring(1) : s);
            if (done.size() >= most) break;
        }
        return done;
    }

    private void offer(Set<String> out, String s) {
        if (s.isBlank() || out.contains(s)) return;
        if (s.contains(" ")) {
            for (String part : s.split(" ")) if (part.isEmpty() || !knows(part)) return;
        } else if (!(exact(s) || british && British.passes(s, this::exact)) || has(words.get(s), noSuggest)) return;
        out.add(s);
    }

    /** Listed words two or three slips away, for spellings further off. */
    private void near(Set<String> out, String w) {
        record Hit(String word, int far) {
        }
        List<Hit> hits = new ArrayList<>();
        int limit = w.length() < 6 ? 2 : 3;
        for (var e : words.entrySet()) {
            String k = e.getKey();
            if (Math.abs(k.length() - w.length()) > 2 || Character.toLowerCase(k.charAt(0)) != w.charAt(0) || has(e.getValue(), noSuggest) || has(e.getValue(), forbidden)) continue;
            int d = distance(w, k.toLowerCase(Locale.ROOT), limit);
            if (d <= limit) hits.add(new Hit(k, d));
        }
        hits.sort(java.util.Comparator.comparingInt(Hit::far).thenComparing(h -> Math.abs(h.word().length() - w.length())).thenComparing(Hit::word));
        for (Hit h : hits.subList(0, Math.min(6, hits.size()))) out.add(h.word());
    }

    static int distance(String a, String b, int limit) {
        int[] two = new int[b.length() + 1];
        int[] one = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) one[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] now = new int[b.length() + 1];
            now[0] = i;
            int least = i;
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                now[j] = Math.min(Math.min(now[j - 1], one[j]) + 1, one[j - 1] + c);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) now[j] = Math.min(now[j], two[j - 2] + 1);
                least = Math.min(least, now[j]);
            }
            if (least > limit) return limit + 1;
            two = one;
            one = now;
        }
        return one[b.length()];
    }
}
