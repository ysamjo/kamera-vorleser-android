package de.stegmann.kameravorleser;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class TinyVocaSentenceSplitterTest {

    @Test
    public void splitsStandardGermanSentences() {
        List<String> parts = TinyVocaSentenceSplitter.split(
                "Schön, dass du zurück bist! Äpfel, Öl und süße Grüße. Kommst du mit?");
        assertEquals(Arrays.asList(
                "Schön, dass du zurück bist!",
                "Äpfel, Öl und süße Grüße.",
                "Kommst du mit?"), parts);
    }

    @Test
    public void preservesGermanAbbreviationsAndDates() {
        List<String> parts = TinyVocaSentenceSplitter.split(
                "Dr. Prof. Tangoloss kam am 3. Mai 2024 mit ca. 1.000 Beeren, z. B. Äpfeln. Alles bereit!");
        assertEquals(Arrays.asList(
                "Dr. Prof. Tangoloss kam am 3. Mai 2024 mit ca. 1.000 Beeren, z. B. Äpfeln.",
                "Alles bereit!"), parts);
    }

    @Test
    public void splitsAfterSingleLetterSentenceEnd() {
        List<String> parts = TinyVocaSentenceSplitter.split("Ich heiße A. Und dann?");
        assertEquals(Arrays.asList("Ich heiße A.", "Und dann?"), parts);
    }

    @Test
    public void splitsOverlongSingleSentenceAtClauseBoundaries() {
        String longText = "Dies ist ein sehr langer deutscher Dialogsatz, der bewusst viele Nebensätze enthält, "
                + "damit der lokale Sprachsynthesizer ihn an einem sinnvollen Komma teilen kann, "
                + "ohne die Token-Grenze zu überschreiten oder die Startlatenz unnötig zu erhöhen.";
        List<String> parts = TinyVocaSentenceSplitter.split(longText);
        assertTrue("Überlanger Satz muss geteilt werden", parts.size() >= 2);
        for (String part : parts) {
            assertTrue("Teil zu lang: " + part.length(), part.length() <= 185);
        }
    }

    @Test
    public void handlesEmptyAndBlankInput() {
        assertTrue(TinyVocaSentenceSplitter.split(null).isEmpty());
        assertTrue(TinyVocaSentenceSplitter.split("   ").isEmpty());
    }
}
