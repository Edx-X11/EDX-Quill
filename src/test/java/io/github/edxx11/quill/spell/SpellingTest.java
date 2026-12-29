package io.github.edxx11.quill.spell;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SpellingTest {

    @TempDir
    Path folder;

    private Spelling english() throws IOException {
        Spelling s = new Spelling(folder);
        s.use(Spelling.ENGLISH);
        return s;
    }

    @Test
    void britishAndAmerican() throws IOException {
        Spelling s = english();
        for (String w : ("the quick document documents editing unhappily Glasgow colour colours coloured favourite organise organised organisation organisations analyse centre theatre "
                + "travelled travelling traveller cancelled labelled catalogue dialogue grey greyer tyre tyres cheque programme aluminium storey defence offence licence practise "
                + "jewellery mould moustache behaviour neighbourhood honour encyclopaedia manoeuvre skilful enrolment fulfil judgement ageing litre metre fibre calibre "
                + "whilst learnt plough pyjamas sulphur don't it's they've dog's dogs' Paris TABLE Table color organize center").split(" ")) {
            assertTrue(s.knows(w), w);
        }
        for (String w : "teh recieve seperate definately becuase wierd tommorow paris documnet colur untill adress speling organisse centr foure ise houre".split(" ")) {
            assertFalse(s.knows(w), w);
        }
    }

    @Test
    void suggestions() throws IOException {
        Spelling s = english();
        for (String[] p : new String[][]{{"teh", "the"}, {"recieve", "receive"}, {"seperate", "separate"}, {"definately", "definitely"}, {"becuase", "because"}, {"paris", "Paris"},
                {"Documnet", "Document"}, {"adress", "address"}, {"colur", "colour"}, {"alot", "a lot"}, {"tommorow", "tomorrow"}}) {
            assertTrue(s.suggest(p[0]).contains(p[1]), p[0] + " -> " + s.suggest(p[0]));
        }
    }

    @Test
    void findsMistakesButNotAddresses() throws IOException {
        Spelling s = english();
        String text = "Teh site https://etwrks.xyz/abot and me@exmple.com, file_nme, camelCase, 3rd, NASAA; it isnt freind's.";
        List<String> wrong = s.check(text).stream().map(Spelling.Mistake::word).toList();
        assertEquals(List.of("Teh", "isnt", "freind's"), wrong);
        var first = s.check(text).getFirst();
        assertEquals("Teh", text.substring(first.start(), first.end()));
    }

    @Test
    void addedWordsStay() throws IOException {
        Spelling s = english();
        assertFalse(s.knows("RBIndustries".toLowerCase()));
        s.add("rbindustries");
        assertTrue(s.knows("Rbindustries"));
        Spelling again = english();
        assertTrue(again.knows("rbindustries"));
        assertEquals("rbindustries", Files.readString(folder.resolve("personal-dictionary.txt")).strip());
    }

    @Test
    void readsHunspellFlagsAndCharsets() {
        String aff = "SET ISO8859-1\nFLAG num\nPFX 10 Y 1\nPFX 10 0 un .\nSFX 20 Y 2\nSFX 20 y ies [^aeiou]y\nSFX 20 0 s [aeiou]y\n";
        Dictionary d = Dictionary.load(aff.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1), "3\ncaf\u00e9\nparty/10,20\nday/20\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1), false);
        for (String w : List.of("caf\u00e9", "party", "parties", "unparty", "unparties", "days")) assertTrue(d.knows(w), w);
        for (String w : List.of("partys", "daies", "unday", "cafe")) assertFalse(d.knows(w), w);
    }
}
