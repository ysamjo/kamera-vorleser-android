package de.stegmann.kameravorleser;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class TinyVocaLexiconTest {
    static File assetDir() {
        File cwd = new File(System.getProperty("user.dir"));
        File candidate = new File(cwd, "src/main/assets/tinyvoca");
        if (candidate.isDirectory()) {
            return candidate;
        }
        candidate = new File(cwd, "app/src/main/assets/tinyvoca");
        if (candidate.isDirectory()) {
            return candidate;
        }
        throw new IllegalStateException("tinyvoca assets not found from " + cwd);
    }

    @Test
    public void lookupReturnsExactLexiconPronunciations() throws Exception {
        File dlex = new File(assetDir(), "lexicon.dlex");
        try (TinyVocaLexicon lexicon = new TinyVocaLexicon(dlex)) {
            assertEquals("h a l ˈoː", lexicon.lookup("hallo"));
            assertEquals("v ˈɛ l t", lexicon.lookup("welt"));
            assertEquals("ʃ ˈøː n", lexicon.lookup("schön"));
            assertEquals("ts u ʁ ˈʏ k", lexicon.lookup("zurück"));
            assertEquals("ˈaː x ə n", lexicon.lookup("aachen"));
            assertEquals("ˈyː b ɐ", lexicon.lookup("über"));
        }
    }

    @Test
    public void lookupReturnsNullForUnknownWordsAndSurvivesManyBlocks() throws Exception {
        File dlex = new File(assetDir(), "lexicon.dlex");
        try (TinyVocaLexicon lexicon = new TinyVocaLexicon(dlex)) {
            assertNull(lexicon.lookup("definitivnichtimlexikonxyz"));
            assertNull(lexicon.lookup(""));
            String[] probes = {"apfel", "baum", "computer", "drache", "elefant", "fenster", "garten",
                    "haus", "insel", "jacke", "katze", "lampe", "maus", "nacht", "ofen", "pilz",
                    "quelle", "rose", "sonne", "tisch", "ufer", "vogel", "wolke", "xylophon",
                    "yoga", "zebra", "über", "öl", "ärger", "straße", "schön", "zeit", "zug"};
            for (String probe : probes) {
                lexicon.lookup(probe);
            }
            assertEquals("h a l ˈoː", lexicon.lookup("hallo"));
        }
    }

    @Test
    public void closeIsIdempotent() throws Exception {
        File dlex = new File(assetDir(), "lexicon.dlex");
        TinyVocaLexicon lexicon = new TinyVocaLexicon(dlex);
        assertEquals("v ˈɛ l t", lexicon.lookup("welt"));
        lexicon.close();
        lexicon.close();
    }
}
