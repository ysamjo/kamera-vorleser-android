package de.stegmann.kameravorleser;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TinyVocaNormalizerTest {
    private static TinyVocaNormalizer normalizer;

    @BeforeClass
    public static void setUp() throws Exception {
        File dataDir = new File(TinyVocaLexiconTest.assetDir(), "dizione");
        normalizer = new TinyVocaNormalizer(dataDir, word -> true);
    }

    @Test
    public void keepsKommaInDecimalWithThousandsSeparator() {
        String spoken = normalizer.normalize("1.234,56");
        assertEquals("eintausendzweihundertvierunddreißig Komma sechsundfünfzig", spoken);
    }

    @Test
    public void speaksPlainDecimalsAndThousands() {
        assertEquals("drei Komma vierzehn", normalizer.normalize("3,14"));
        assertEquals("eintausendzweihundertdreiunddreißig", normalizer.normalize("1.233"));
        assertEquals("minus eins Komma fünf", normalizer.normalize("-1,5"));
    }

    @Test
    public void speaksTimeWithUhrAndLeavesSecondsChainAlone() {
        assertEquals("zwölf Uhr vierunddreißig", normalizer.normalize("12:34 Uhr"));
        String chain = normalizer.normalize("12:34:56");
        assertFalse(chain.contains("Uhr"));
        assertTrue(chain.contains("zwölf"));
    }

    @Test
    public void speaksDatesMonthsAndYears() {
        assertEquals("am dritten Mai zweitausendvierundzwanzig", normalizer.normalize("am 3. Mai 2024"));
        assertEquals("erster Januar zweitausendvierundzwanzig", normalizer.normalize("1.1.2024"));
        assertEquals("neunzehnhundertfünfundneunzig", normalizer.normalize("1995"));
    }

    @Test
    public void speaksCurrencyAndPercent() {
        assertEquals("fünf Euro", normalizer.normalize("5 €"));
        assertEquals("ein Euro", normalizer.normalize("1 €"));
        assertEquals("zwei Euro fünfzig", normalizer.normalize("2,50 €"));
        assertEquals("zwölf Komma fünf Prozent", normalizer.normalize("12,5 %"));
        assertEquals("minus drei Prozent", normalizer.normalize("-3 %"));
    }

    @Test
    public void speaksUnitsAbbreviationsAndRanges() {
        assertEquals("drei Kilogramm", normalizer.normalize("3 kg"));
        assertEquals("zwei Kilometer", normalizer.normalize("2 km"));
        assertEquals("eine Minute", normalizer.normalize("1 min"));
        assertEquals("circa fünf", normalizer.normalize("ca. 5"));
        assertEquals("zum Beispiel", normalizer.normalize("z.B."));
        assertEquals("zwanzig bis dreißig", normalizer.normalize("20-30"));
        assertEquals("zweiter Platz", normalizer.normalize("2. Platz"));
    }

    @Test
    public void speaksSymbolsDomainsAndChatWords() {
        assertEquals("A und B", normalizer.normalize("A & B"));
        assertEquals("example punkt D E", normalizer.normalize("example.de"));
        assertEquals("zwei plus drei gleich fünf", normalizer.normalize("2 + 3 = 5"));

        TinyVocaNormalizer.Clause clause = normalizer.clauses("lol").get(0);
        assertEquals(1, clause.tokens.size());
        assertEquals("spell", clause.tokens.get(0).kind);
        assertEquals("lol", clause.tokens.get(0).value);
    }
}
