package de.stegmann.kameravorleser;

import org.junit.Test;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.junit.Assert.*;

public class TinyVocaVoiceCatalogTest {

    @Test
    public void cleanVoicesExcludeBrokenF04AndContain73Voices() {
        List<String> voices = TinyVocaVoiceCatalog.cleanVoices();
        assertEquals(73, voices.size());
        assertFalse(voices.contains("f04"));
        assertFalse(TinyVocaVoiceCatalog.isCleanVoice("f04"));
        assertTrue(TinyVocaVoiceCatalog.isCleanVoice("m10"));
        assertTrue(TinyVocaVoiceCatalog.isCleanVoice("f01"));
        assertTrue(TinyVocaVoiceCatalog.isCleanVoice("s01"));
    }

    @Test
    public void curatedPokopiaRolesHaveDistinctCleanVoices() {
        Set<String> seen = new HashSet<>();
        for (String v : TinyVocaVoiceCatalog.POKOPIA_ROLE_VOICES) {
            assertTrue("Rollenstimme muss sauber sein: " + v, TinyVocaVoiceCatalog.isCleanVoice(v));
            assertTrue("Rollenstimme doppelt vergeben: " + v, seen.add(v));
        }
        assertEquals(15, seen.size());
    }

    @Test
    public void choosesCuratedRoleAndRespectsCharacterEffectsToggle() {
        VoiceAssignments assignments = new VoiceAssignments();
        assertEquals("f13", TinyVocaVoiceCatalog.choose("Pikachu", true, "m10", assignments, 0));
        assertEquals("f29", TinyVocaVoiceCatalog.choose("Schlappchu", true, "m10", assignments, 0));
        assertEquals("f02", TinyVocaVoiceCatalog.choose("Bisasam", true, "m10", assignments, 0));
        assertEquals("m20", TinyVocaVoiceCatalog.choose("Glumanda", true, "m10", assignments, 0));
        assertEquals("m04", TinyVocaVoiceCatalog.choose("Schiggy", true, "m10", assignments, 0));
        assertEquals("f24", TinyVocaVoiceCatalog.choose("Zelda", true, "m10", assignments, 0));
        assertEquals("m10", TinyVocaVoiceCatalog.choose("Erzähler", true, "m10", assignments, 0));
        assertEquals("f01", TinyVocaVoiceCatalog.choose("Erzähler", true, "f01", assignments, 0));

        // Ohne Figureneffekte immer Grundstimme
        assertEquals("f01", TinyVocaVoiceCatalog.choose("Pikachu", false, "f01", assignments, 0));
        assertEquals("m10", TinyVocaVoiceCatalog.choose("Pikachu", false, "f04", assignments, 0));
    }

    @Test
    public void unknownSpeakerGetsDeterministicCleanVoice() {
        VoiceAssignments assignments = new VoiceAssignments();
        String peekedBefore = TinyVocaVoiceCatalog.peek("UnbekannteFigurX", true, "m10", assignments, 2);
        String first = TinyVocaVoiceCatalog.choose("UnbekannteFigurX", true, "m10", assignments, 2);
        String peekedAfter = TinyVocaVoiceCatalog.peek("UnbekannteFigurX", true, "m10", assignments, 4);
        String second = TinyVocaVoiceCatalog.choose("UnbekannteFigurX", true, "m10", assignments, 4);
        assertTrue(TinyVocaVoiceCatalog.isCleanVoice(first));
        assertEquals(peekedBefore, first);
        assertEquals(first, peekedAfter);
        assertEquals(first, second);
    }

    @Test
    public void speakerIndicesMatchConfigOrdering() {
        assertEquals(0, TinyVocaVoiceCatalog.speakerIndex("f01"));
        assertEquals(33, TinyVocaVoiceCatalog.speakerIndex("m10"));
        assertEquals(51, TinyVocaVoiceCatalog.speakerIndex("s01"));
        // Ungültige / ausgeschlossene Stimme fällt auf DEFAULT_VOICE (m10 = 33) zurück
        assertEquals(33, TinyVocaVoiceCatalog.speakerIndex("f04"));
        assertEquals(33, TinyVocaVoiceCatalog.speakerIndex("does-not-exist"));
    }
}
