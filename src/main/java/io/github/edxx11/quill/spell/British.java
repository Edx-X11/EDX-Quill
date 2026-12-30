package io.github.edxx11.quill.spell;

import java.util.Map;
import java.util.function.Predicate;

/** British spellings of words in an American list: colour, organise, centre, travelled, grey. */
final class British {

    /** Endings and letters that differ, British first. Each is tried anywhere in the word. */
    private static final String[][] PATTERNS = {{"our", "or"}, {"isation", "ization"}, {"isational", "izational"}, {"ise", "ize"}, {"ising", "izing"},
            {"yse", "yze"}, {"ysing", "yzing"}, {"tre", "ter"}, {"bre", "ber"}, {"ogue", "og"}, {"lled", "led"}, {"lling", "ling"}, {"ller", "ler"}, {"llor", "lor"},
            {"llist", "list"}, {"llery", "lry"}, {"ence", "ense"}, {"ae", "e"}, {"oe", "e"}, {"ould", "old"}, {"ph", "f"}, {"dgement", "dgment"},
            {"lment", "llment"}, {"lful", "llful"}, {"tred", "tered"}, {"tring", "tering"}, {"eable", "able"}, {"pped", "ped"}, {"pping", "ping"}};

    private static final Map<String, String> WORDS = Map.ofEntries(Map.entry("grey", "gray"), Map.entry("tyre", "tire"), Map.entry("kerb", "curb"),
            Map.entry("cheque", "check"), Map.entry("programme", "program"), Map.entry("aluminium", "aluminum"), Map.entry("storey", "story"),
            Map.entry("sceptic", "skeptic"), Map.entry("plough", "plow"), Map.entry("pyjama", "pajama"), Map.entry("draught", "draft"),
            Map.entry("licence", "license"), Map.entry("practise", "practice"), Map.entry("cosy", "cozy"), Map.entry("cosi", "cozi"), Map.entry("maths", "math"),
            Map.entry("mum", "mom"), Map.entry("whilst", "while"), Map.entry("amongst", "among"), Map.entry("learnt", "learned"), Map.entry("spelt", "spelled"),
            Map.entry("dreamt", "dreamed"), Map.entry("burnt", "burned"), Map.entry("axe", "ax"), Map.entry("moustache", "mustache"),
            Map.entry("artefact", "artifact"), Map.entry("ageing", "aging"), Map.entry("carat", "karat"), Map.entry("jewellery", "jewelry"),
            Map.entry("marvellous", "marvelous"), Map.entry("woollen", "woolen"), Map.entry("skilful", "skillful"), Map.entry("wilful", "willful"),
            Map.entry("fulfil", "fulfill"), Map.entry("enrol", "enroll"), Map.entry("instil", "instill"), Map.entry("distil", "distill"),
            Map.entry("speciality", "specialty"), Map.entry("mollusc", "mollusk"), Map.entry("manoeuvre", "maneuver"), Map.entry("yoghurt", "yogurt"),
            Map.entry("tonne", "ton"), Map.entry("acknowledgement", "acknowledgment"));

    private British() {
    }

    /** Whether swapping British letters for American ones makes a word the list has. */
    static boolean passes(String word, Predicate<String> known) {
        for (var e : WORDS.entrySet()) {
            // with whatever ending follows: greyer, tyres, cheques
            if (word.startsWith(e.getKey()) && known.test(e.getValue() + word.substring(e.getKey().length()))) return true;
        }
        for (String[] p : PATTERNS) {
            for (int i = word.indexOf(p[0]); i >= 0; i = word.indexOf(p[0], i + 1)) {
                // at least two letters before it: "our" isn't a spelling of "or"
                if (i < (p[0].length() == 2 ? 0 : p[0].equals("ould") ? 1 : 2)) continue;
                if (p[0].equals("ph") && !word.startsWith("sulph")) continue;
                if (p[0].equals("eable") && !word.matches(".*(size|like|sale|love|move|name)able.*")) continue;
                if (p[0].startsWith("pp") && !word.matches(".*(worshipp|kidnapp).*")) continue;
                if ((p[0].equals("ence")) && !word.matches("(def|off|pret)ence.*")) continue;
                if (p[0].equals("ould") && !word.matches("(m|sm)ould.*")) continue;
                if (known.test(word.substring(0, i) + p[1] + word.substring(i + p[0].length()))) return true;
            }
        }
        return false;
    }
}
