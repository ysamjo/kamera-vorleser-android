package de.stegmann.kameravorleser;

import org.junit.Test;
import static org.junit.Assert.*;

public class DialogueStabilityTest {
    @Test public void completeSentenceStartsAfterTwoFramesAt70Milliseconds() {
        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Hallo, mein Freund!", 1000));
        assertFalse(stability.accept("Hallo, mein Freund!", 1000 + DialogueStability.SENTENCE_END_QUIET_MS - 1));
        assertTrue(stability.accept("Hallo, mein Freund!", 1000 + DialogueStability.SENTENCE_END_QUIET_MS));
    }

    @Test public void analysisIntervalExceedsSentenceEndQuietTimeToAvoidThirdFrame() {
        assertEquals(80L, DialogueStability.ANALYSIS_INTERVAL_MS);
        assertEquals(70L, DialogueStability.SENTENCE_END_QUIET_MS);
        assertEquals(240L, DialogueStability.NO_PUNCTUATION_QUIET_MS);
        assertTrue(DialogueStability.ANALYSIS_INTERVAL_MS > DialogueStability.SENTENCE_END_QUIET_MS);

        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Los geht's!", 1000));
        assertTrue(stability.accept("Los geht's!", 1000 + DialogueStability.ANALYSIS_INTERVAL_MS));
    }

    @Test public void unfinishedTypingWaitsAndGrowthResetsQuietTime() {
        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Wir gehen", 1000));
        assertFalse(stability.accept("Wir gehen", 1080));
        assertFalse(stability.accept("Wir gehen zum", 1240));
        assertFalse(stability.accept("Wir gehen zum", 1320));
        assertFalse(stability.accept("Wir gehen zum Baum.", 1400));
        assertTrue(stability.accept("Wir gehen zum Baum.", 1400 + DialogueStability.SENTENCE_END_QUIET_MS));
    }

    @Test public void missingPunctuationDoesNotBlockForever() {
        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Komm mit", 1000));
        assertFalse(stability.accept("Komm mit", 1000 + DialogueStability.NO_PUNCTUATION_QUIET_MS - 1));
        assertTrue(stability.accept("Komm mit", 1000 + DialogueStability.NO_PUNCTUATION_QUIET_MS));
    }

    @Test public void ocrChangesAndNegationMustBeConfirmedAgain() {
        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Ich helfe dir!", 1000));
        assertFalse(stability.accept("Ich helfe nicht!", 1080));
        assertTrue(stability.accept("Ich helfe nicht!", 1160));
        assertFalse(stability.accept("Ich helfe nichl!", 1240));
    }

    @Test public void absenceResetAndLongFrameGapRequireFreshConfirmation() {
        DialogueStability stability = new DialogueStability();
        stability.accept("Hallo!", 1000);
        stability.absent(1800);
        assertFalse(stability.accept("Hallo!", 1900));
        assertTrue(stability.accept("Hallo!", 1980));
        stability.reset();
        assertFalse(stability.accept("Hallo!", 2060));
        assertFalse(stability.accept("Hallo!", 4120));
    }

    @Test public void slowPositiveFramesStillConfirmTheSameText() {
        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Achtung! Einsturzgefährdete Felsformation!", 1000));
        assertTrue(stability.accept("Achtung! Einsturzgefährdete Felsformation!", 1850));
        assertFalse(stability.accept("Achtung! Einsturzgefährdete Felsformation! Weiter geht es.", 2700));
    }
}
