package de.stegmann.kameravorleser;

import ai.onnxruntime.OrtEnvironment;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class TinyVocaPhonemizerTest {
    private static TinyVocaOnnxG2p model;
    private static TinyVocaPhonemizer phonemizer;

    private static final class GoldenCase {
        final String text;
        final String[] symbols;
        final long[] ids;
        final long[] stress;

        GoldenCase(String text, String[] symbols, long[] ids, long[] stress) {
            this.text = text;
            this.symbols = symbols;
            this.ids = ids;
            this.stress = stress;
        }
    }

    @BeforeClass
    public static void setUp() throws Exception {
        File assets = TinyVocaLexiconTest.assetDir();
        File dizione = new File(assets, "dizione");
        OrtEnvironment environment = OrtEnvironment.getEnvironment();
        model = new TinyVocaOnnxG2p(environment, new File(assets, "g2p.onnx"), new File(dizione, "g2p.json"));
        phonemizer = new TinyVocaPhonemizer(dizione, new File(assets, "lexicon.dlex"), model);
    }

    @AfterClass
    public static void tearDown() throws Exception {
        if (phonemizer != null) {
            phonemizer.close();
        }
        if (model != null) {
            model.close();
        }
    }

    @Test
    public void matchesAllTwentyFiveGoldenSentencesExactly() throws Exception {
        List<GoldenCase> golden = loadGolden();
        assertEquals(25, golden.size());
        List<String> failures = new ArrayList<>();
        for (int index = 0; index < golden.size(); index++) {
            GoldenCase expected = golden.get(index);
            TinyVocaSymbols.Phonemized actual = phonemizer.phonemize(expected.text);
            List<String> problems = new ArrayList<>();
            if (!Arrays.equals(expected.symbols, actual.symbols)) {
                problems.add("symbols expected " + Arrays.toString(expected.symbols)
                        + " but got " + Arrays.toString(actual.symbols));
            }
            if (!Arrays.equals(expected.ids, actual.ids)) {
                problems.add("ids expected " + Arrays.toString(expected.ids)
                        + " but got " + Arrays.toString(actual.ids));
            }
            if (!Arrays.equals(expected.stress, actual.stress)) {
                problems.add("stress expected " + Arrays.toString(expected.stress)
                        + " but got " + Arrays.toString(actual.stress));
            }
            if (!problems.isEmpty()) {
                failures.add("[" + index + "] " + expected.text + "\n  " + String.join("\n  ", problems));
            }
        }
        assertTrue("Golden mismatches:\n" + String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void throwsOnEmptyAndPunctuationOnlyText() {
        assertThrows(IllegalArgumentException.class, () -> phonemizer.phonemize(""));
        assertThrows(IllegalArgumentException.class, () -> phonemizer.phonemize("   "));
        assertThrows(IllegalArgumentException.class, () -> phonemizer.phonemize("!!!"));
        assertThrows(IllegalArgumentException.class, () -> phonemizer.phonemize("..."));
        assertThrows(IllegalArgumentException.class, () -> phonemizer.phonemize("…"));
    }

    @Test
    public void normalizesDecomposedUmlautsAndPreservesNfc() {
        String composed = "Schön, Äpfel, Öl, Grüße.";
        String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);
        TinyVocaSymbols.Phonemized nfc = phonemizer.phonemize(composed);
        TinyVocaSymbols.Phonemized nfd = phonemizer.phonemize(decomposed);
        assertArrayEquals(nfc.symbols, nfd.symbols);
        assertArrayEquals(nfc.ids, nfd.ids);
        assertArrayEquals(nfc.stress, nfd.stress);
    }

    @Test
    public void handlesApostropheContractions() {
        TinyVocaSymbols.Phonemized gehts = phonemizer.phonemize("geht's");
        assertArrayEquals(new String[]{"<bos>", "ɡ", "eː", "ts", "<eos>"}, gehts.symbols);
        assertArrayEquals(new long[]{0, 0, 1, 0, 0}, gehts.stress);

        TinyVocaSymbols.Phonemized gibts = phonemizer.phonemize("Gibt's");
        assertArrayEquals(new String[]{"<bos>", "ɡ", "iː", "p", "t", "s", "<eos>"}, gibts.symbols);
        assertArrayEquals(new long[]{0, 0, 1, 0, 0, 0, 0}, gibts.stress);
    }

    @Test
    public void predictsOutOfVocabularyPokemonNames() {
        TinyVocaSymbols.Phonemized zwirrlicht = phonemizer.phonemize("Zwirrlicht");
        assertArrayEquals(
                new String[]{"<bos>", "ts", "v", "ɪ", "ʁ", "l", "ɪ", "ç", "t", "<eos>"},
                zwirrlicht.symbols);
        assertArrayEquals(new long[]{0, 0, 0, 1, 0, 0, 0, 0, 0, 0}, zwirrlicht.stress);

        TinyVocaSymbols.Phonemized schlappchu = phonemizer.phonemize("Schlappchu");
        assertArrayEquals(
                new String[]{"<bos>", "ʃ", "l", "a", "p", "ç", "u", "<eos>"},
                schlappchu.symbols);
        assertArrayEquals(new long[]{0, 0, 0, 1, 0, 0, 0, 0}, schlappchu.stress);
        assertEquals(0, zwirrlicht.unknown.length);
        assertEquals(0, schlappchu.unknown.length);
    }

    @Test
    public void splitsGermanCompoundsWithLinkingElements() {
        TinyVocaSymbols.Phonemized verwaltung = phonemizer.phonemize("Krankenhausverwaltung");
        assertArrayEquals(
                new String[]{"<bos>", "k", "ʁ", "a", "ŋ", "k", "ə", "n", "h", "aʊ", "s",
                        "f", "ɛ", "ɐ", "v", "a", "l", "t", "ʊ", "ŋ", "<eos>"},
                verwaltung.symbols);
        assertArrayEquals(
                new long[]{0, 0, 0, 1, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0},
                verwaltung.stress);

        TinyVocaSymbols.Phonemized massnahmen = phonemizer.phonemize("Sicherheitsmaßnahmen");
        assertArrayEquals(
                new String[]{"<bos>", "z", "ɪ", "ç", "ɐ", "h", "aɪ", "ts", "m", "aː",
                        "s", "n", "aː", "m", "ə", "n", "<eos>"},
                massnahmen.symbols);
        assertArrayEquals(
                new long[]{0, 0, 1, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0},
                massnahmen.stress);

        TinyVocaSymbols.Phonemized tagTage = phonemizer.phonemize("Tag und Tage, Kind und Kinder");
        assertFalse(Arrays.asList(tagTage.symbols).contains("<unk>"));
    }

    @Test
    public void phonemizesAendernAndSchoenAndRepairedOcrUmlauts() {
        TinyVocaSymbols.Phonemized aendern = phonemizer.phonemize("ändern");
        assertArrayEquals(new String[]{"<bos>", "ɛ", "n", "d", "ɐ", "n", "<eos>"}, aendern.symbols);
        assertArrayEquals(new long[]{0, 1, 0, 0, 0, 0, 0}, aendern.stress);

        TinyVocaSymbols.Phonemized schoen = phonemizer.phonemize("schön");
        assertArrayEquals(new String[]{"<bos>", "ʃ", "øː", "n", "<eos>"}, schoen.symbols);
        assertArrayEquals(new long[]{0, 0, 1, 0, 0}, schoen.stress);

        TinyVocaSymbols.Phonemized repaired = phonemizer.phonemize(
                PronunciationDictionary.apply("Ãndern schõn Sãckchen Hauptmenů"));
        TinyVocaSymbols.Phonemized clean = phonemizer.phonemize("Ändern schön Säckchen Hauptmenü");
        assertArrayEquals(clean.symbols, repaired.symbols);
        assertArrayEquals(clean.ids, repaired.ids);
        assertArrayEquals(clean.stress, repaired.stress);
    }

    @Test
    public void phonemizesRepairedLeadingLInterjectionsAndKraeften() {
        TinyVocaSymbols.Phonemized ichClean = phonemizer.phonemize("Ich bin hier");
        TinyVocaSymbols.Phonemized ichRepaired = phonemizer.phonemize(
                PronunciationDictionary.apply("lch bin hier"));
        assertArrayEquals(ichClean.symbols, ichRepaired.symbols);
        assertArrayEquals(ichClean.ids, ichRepaired.ids);

        TinyVocaSymbols.Phonemized hmClean = phonemizer.phonemize("hm...");
        TinyVocaSymbols.Phonemized hmmmRepaired = phonemizer.phonemize(
                PronunciationDictionary.apply("Hmmm..."));
        TinyVocaSymbols.Phonemized hrmRepaired = phonemizer.phonemize(
                PronunciationDictionary.apply("Hrm..."));
        assertArrayEquals(hmClean.symbols, hmmmRepaired.symbols);
        assertArrayEquals(hmClean.symbols, hrmRepaired.symbols);

        TinyVocaSymbols.Phonemized kraeftenClean = phonemizer.phonemize("Kräften");
        assertArrayEquals(new String[]{"<bos>", "k", "ʁ", "ɛ", "f", "t", "ə", "n", "<eos>"},
                kraeftenClean.symbols);
        assertArrayEquals(kraeftenClean.symbols,
                phonemizer.phonemize(PronunciationDictionary.apply("Krǎften")).symbols);
        assertArrayEquals(kraeftenClean.symbols,
                phonemizer.phonemize(PronunciationDictionary.apply("craften")).symbols);
    }

    @Test
    public void recoversUniqueDroppedOcrUmlautsWithoutAffectingValidWordsOrPokemon() {
        String[][] pairs = {
                {"mude", "müde"},
                {"Kraften", "Kräften"},
                {"zuruck", "zurück"},
                {"naturlich", "natürlich"},
                {"glucklich", "glücklich"},
                {"gonnen", "gönnen"},
                {"Sackchen", "Säckchen"},
                {"Fruhling", "Frühling"},
                {"fur", "für"}
        };
        for (String[] pair : pairs) {
            TinyVocaSymbols.Phonemized recovered = phonemizer.phonemize(pair[0]);
            TinyVocaSymbols.Phonemized clean = phonemizer.phonemize(pair[1]);
            assertArrayEquals("Expected " + pair[0] + " == " + pair[1], clean.symbols, recovered.symbols);
            assertArrayEquals("Expected stress " + pair[0] + " == " + pair[1], clean.stress, recovered.stress);
        }

        // Gültige Wörter ohne Umlaut bleiben unverändert.
        assertFalse(Arrays.equals(phonemizer.phonemize("schon").symbols, phonemizer.phonemize("schön").symbols));
        assertFalse(Arrays.equals(phonemizer.phonemize("wurde").symbols, phonemizer.phonemize("würde").symbols));
        assertFalse(Arrays.equals(phonemizer.phonemize("Kraft").symbols, phonemizer.phonemize("Kräft").symbols));

        // Pokémon-/Zelda-Namen bleiben unverändert.
        assertArrayEquals(new String[]{"<bos>", "ʃ", "l", "a", "p", "ç", "u", "<eos>"},
                phonemizer.phonemize("Schlappchu").symbols);
        assertArrayEquals(new String[]{"<bos>", "ts", "v", "ɪ", "ʁ", "l", "ɪ", "ç", "t", "<eos>"},
                phonemizer.phonemize("Zwirrlicht").symbols);
        assertArrayEquals(new String[]{"<bos>", "p", "o", "k", "oː", "p", "i", "a", "<eos>"},
                phonemizer.phonemize("Pokopia").symbols);
        assertArrayEquals(new String[]{"<bos>", "ts", "ɛ", "l", "d", "a", "<eos>"},
                phonemizer.phonemize("Zelda").symbols);
    }

    private static List<GoldenCase> loadGolden() throws Exception {
        try (InputStream input = TinyVocaPhonemizerTest.class.getResourceAsStream("/tinyvoca/golden_g2p.json")) {
            assertTrue("golden_g2p.json missing", input != null);
            String json = readAll(input);
            List<GoldenCase> out = new ArrayList<>();
            Matcher objects = Pattern.compile("\\{[^{}]*\\}", Pattern.DOTALL).matcher(json);
            Pattern stringField = Pattern.compile("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"", Pattern.DOTALL);
            Pattern symbolsField = Pattern.compile("\"symbols\"\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL);
            Pattern stringItem = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"", Pattern.DOTALL);
            Pattern numbersField = Pattern.compile("\"ids\"\\s*:\\s*\\[([^\\]]*)\\]", Pattern.DOTALL);
            Pattern stressField = Pattern.compile("\"stress\"\\s*:\\s*\\[([^\\]]*)\\]", Pattern.DOTALL);
            while (objects.find()) {
                String object = objects.group();
                Matcher textMatcher = stringField.matcher(object);
                Matcher symbolsMatcher = symbolsField.matcher(object);
                Matcher idsMatcher = numbersField.matcher(object);
                Matcher stressMatcher = stressField.matcher(object);
                assertTrue(textMatcher.find());
                assertTrue(symbolsMatcher.find());
                assertTrue(idsMatcher.find());
                assertTrue(stressMatcher.find());
                String text = unescapeJson(textMatcher.group(1));
                List<String> symbols = new ArrayList<>();
                Matcher itemMatcher = stringItem.matcher(symbolsMatcher.group(1));
                while (itemMatcher.find()) {
                    symbols.add(unescapeJson(itemMatcher.group(1)));
                }
                long[] ids = parseNumbers(idsMatcher.group(1));
                long[] stress = parseNumbers(stressMatcher.group(1));
                out.add(new GoldenCase(text, symbols.toArray(new String[0]), ids, stress));
            }
            return out;
        }
    }

    private static long[] parseNumbers(String body) {
        String trimmed = body.trim();
        if (trimmed.isEmpty()) {
            return new long[0];
        }
        String[] parts = trimmed.split(",");
        long[] out = new long[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = Long.parseLong(parts[i].trim());
        }
        return out;
    }

    private static String readAll(InputStream input) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String unescapeJson(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch != '\\' || i + 1 >= value.length()) {
                out.append(ch);
                continue;
            }
            char escape = value.charAt(++i);
            switch (escape) {
                case '"':
                case '\\':
                case '/':
                    out.append(escape);
                    break;
                case 'b':
                    out.append('\b');
                    break;
                case 'f':
                    out.append('\f');
                    break;
                case 'n':
                    out.append('\n');
                    break;
                case 'r':
                    out.append('\r');
                    break;
                case 't':
                    out.append('\t');
                    break;
                case 'u':
                    int code = Integer.parseInt(value.substring(i + 1, i + 5), 16);
                    out.append((char) code);
                    i += 4;
                    break;
                default:
                    out.append(escape);
                    break;
            }
        }
        return out.toString();
    }
}
