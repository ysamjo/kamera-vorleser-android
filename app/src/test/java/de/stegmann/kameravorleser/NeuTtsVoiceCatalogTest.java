package de.stegmann.kameravorleser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NeuTtsVoiceCatalogTest {

    @Test
    public void exposesThreeGermanVoicesWithTranscripts() {
        assertEquals(3, NeuTtsVoiceCatalog.voices().size());
        assertTrue(NeuTtsVoiceCatalog.isKnownVoice("felix"));
        assertTrue(NeuTtsVoiceCatalog.isKnownVoice("lena"));
        assertTrue(NeuTtsVoiceCatalog.isKnownVoice("jonas"));
        assertFalse(NeuTtsVoiceCatalog.isKnownVoice("amelia"));
        assertFalse(NeuTtsVoiceCatalog.isKnownVoice(null));
        for (NeuTtsVoiceCatalog.VoiceSpec spec : NeuTtsVoiceCatalog.specs()) {
            assertNotNull(spec.assetFile);
            assertTrue(spec.assetFile.endsWith(".mtv"));
            assertNotNull(spec.transcript);
            assertFalse(spec.transcript.trim().isEmpty());
        }
    }

    @Test
    public void respectsPreferredVoiceWhenCharacterEffectsDisabled() {
        VoiceAssignments assignments = new VoiceAssignments();
        assertEquals("lena", NeuTtsVoiceCatalog.choose("Pikachu", false, "lena", assignments, 1));
        assertEquals("jonas", NeuTtsVoiceCatalog.choose("Zelda", false, "jonas", assignments, 2));
        assertEquals(NeuTtsVoiceCatalog.DEFAULT_VOICE,
                NeuTtsVoiceCatalog.choose("Erzähler", false, "unbekannt", assignments, 0));
    }

    @Test
    public void assignsCuratedPokopiaAndHyruleRoles() {
        VoiceAssignments assignments = new VoiceAssignments();
        assertEquals("lena", NeuTtsVoiceCatalog.choose("Pikachu", true, "felix", assignments, 1));
        assertEquals("jonas", NeuTtsVoiceCatalog.choose("Professor Tangoloss", true, "felix", assignments, 3));
        assertEquals("lena", NeuTtsVoiceCatalog.choose("Zelda", true, "felix", assignments, 0));
        assertEquals("jonas", NeuTtsVoiceCatalog.choose("Ganondorf", true, "felix", assignments, 0));
        assertEquals("jonas", NeuTtsVoiceCatalog.choose("Erzähler", true, "jonas", assignments, 0));
    }

    @Test
    public void peekDoesNotMutateAssignmentsForUnknownSpeakers() {
        VoiceAssignments assignments = new VoiceAssignments();
        String preview = NeuTtsVoiceCatalog.peek("UnbekannterWanderer", true, "felix", assignments, 2);
        assertTrue(NeuTtsVoiceCatalog.isKnownVoice(preview));
        assertTrue(assignments.snapshot().isEmpty());

        String chosen = NeuTtsVoiceCatalog.choose("UnbekannterWanderer", true, "felix", assignments, 2);
        assertEquals(preview, chosen);
        assertEquals(chosen, assignments.snapshot().get("unbekannterwanderer"));
    }

    @Test
    public void handlesNullSpeakerNullAssignmentsAndNegativeSlot() {
        assertEquals("jonas", NeuTtsVoiceCatalog.choose(null, true, "jonas", null, -5));
        assertEquals("jonas", NeuTtsVoiceCatalog.peek(null, true, "jonas", null, -5));
        String unknown = NeuTtsVoiceCatalog.choose("Fremder", true, "felix", null, -1);
        assertTrue(NeuTtsVoiceCatalog.isKnownVoice(unknown));
        assertEquals(unknown, NeuTtsVoiceCatalog.peek("Fremder", true, "felix", null, -1));
    }
}
