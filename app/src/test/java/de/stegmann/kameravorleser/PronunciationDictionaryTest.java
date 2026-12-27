package de.stegmann.kameravorleser;
import org.junit.Test;
import static org.junit.Assert.*;
public class PronunciationDictionaryTest {
    @Test public void replacesNamesWithUnicodeCaseAndPunctuation() {
        assertEquals("Piekatschu, Pokemohn! Ho Oh?", PronunciationDictionary.apply("PIKACHU, POKÉMON! Ho-Oh?"));
        assertEquals("Ewoli und Glurahk", PronunciationDictionary.apply("Evoli und Glurak"));
    }
    @Test public void germanUmlautsRemainGermanAndDecomposedOcrIsNormalized() {
        assertEquals("Schön, dass du zurück bist! Äpfel, Öl, Übermut und Straße.",
                PronunciationDictionary.apply("Schön, dass du zurück bist! Äpfel, Öl, Übermut und Straße."));
    }

    @Test public void doesNotReplaceInsideOtherWords() {
        String original = "Pokémonwelt Äevoli evoliÄ evoli2 _evoli";
        assertEquals(original, PronunciationDictionary.apply(original));
    }
    @Test public void preservesOrdinarySentencesAndOnlyConvertsPauseMarks() {
        assertEquals("Hallo, du! Komm; bitte.", PronunciationDictionary.addNaturalPauses("Hallo, du! Komm; bitte."));
        assertEquals("Hallo – du …", PronunciationDictionary.addNaturalPauses("Hallo - du ..."));
        assertEquals("", PronunciationDictionary.apply(""));
    }

    @Test public void repairsOcrUmlautDiacriticsForGermanSpeech() {
        assertEquals("Säckchen", PronunciationDictionary.apply("Sãckchen"));
        assertEquals("Ändern", PronunciationDictionary.apply("Ãndern"));
        assertEquals("schön", PronunciationDictionary.apply("schõn"));
        assertEquals("Hauptmenü", PronunciationDictionary.apply("Hauptmenů"));
        assertEquals("Hauptmenü", PronunciationDictionary.apply("Hauptmenú"));
        assertEquals("ÄÖÜ äöü", PronunciationDictionary.apply("ÅÔÛ áòū"));
        assertEquals("Ø 5 cm", PronunciationDictionary.apply("Ø 5 cm"));
        assertEquals("Pokémonwelt", PronunciationDictionary.apply("Pokémonwelt"));
    }

    @Test public void repairsOcrLeadingLConfusionsWithoutBreakingUppercaseOrUnits() {
        assertEquals("Ich Ist Ihr Ihre Ihrem Ihren Ihrer Ihres",
                PronunciationDictionary.apply("lch lst lhr lhre lhrem lhren lhrer lhres"));
        assertEquals("Ihm Ihn Ihnen Immer Ins Idee Ideen Irgendwie",
                PronunciationDictionary.apply("lhm lhn lhnen lmmer lns ldee ldeen lrgendwie"));
        assertEquals("LCH LST 5 lm ln lachen",
                PronunciationDictionary.apply("LCH LST 5 lm ln lachen"));
    }

    @Test public void normalizesInterjectionsAndExtendedOcrDiacriticsAndLigatures() {
        assertEquals("hm hm... hm! hm hm",
                PronunciationDictionary.apply("hmm Hmmm... hmmmm! hmhm"));
        assertEquals("hm... hm puh! hm",
                PronunciationDictionary.apply("Hrm... mhm Pfff! hm"));
        assertEquals("Kräften Kräften schön",
                PronunciationDictionary.apply("Krǎften Krąften schǒn"));
        assertEquals("finden fliegen treffen stark",
                PronunciationDictionary.apply("ﬁnden ﬂiegen treﬀen ﬅark"));
        assertEquals("Kräften gekräftet",
                PronunciationDictionary.apply("craften gecraftet"));
    }

    @Test public void repairsCommonDroppedUmlautWordsPreservingCase() {
        assertEquals("müde Müde kräften Kräften",
                PronunciationDictionary.apply("mude Mude kraften Kraften"));
        assertEquals("Über Öffnen müde, Kräften!",
                PronunciationDictionary.apply("Uber Offnen mude, Kraften!"));
        assertEquals("zurück natürlich glücklich können über",
                PronunciationDictionary.apply("zuruck naturlich glucklich konnen uber"));
        assertEquals("MUDE UBER MuDe schon wurde konnte",
                PronunciationDictionary.apply("MUDE UBER MuDe schon wurde konnte"));
    }
}
