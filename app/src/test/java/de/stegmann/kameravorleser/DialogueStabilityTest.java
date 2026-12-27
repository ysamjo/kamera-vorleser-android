package de.stegmann.kameravorleser;

import org.junit.Test;
import static org.junit.Assert.*;

public class DialogueStabilityTest {
    @Test public void completeSentenceStartsAfterTwoFramesAt150Milliseconds() {
        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Hallo, mein Freund!", 1000));
        assertFalse(stability.accept("Hallo, mein Freund!", 1000 + DialogueStability.SENTENCE_END_QUIET_MS - 1));
        assertTrue(stability.accept("Hallo, mein Freund!", 1000 + DialogueStability.SENTENCE_END_QUIET_MS));
    }

    @Test public void analysisIntervalRequiresSecondIntervalForSentenceEnd() {
        assertEquals(80L, DialogueStability.ANALYSIS_INTERVAL_MS);
        assertEquals(150L, DialogueStability.SENTENCE_END_QUIET_MS);
        assertEquals(310L, DialogueStability.NO_PUNCTUATION_QUIET_MS);

        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Los geht's!", 1000));
        assertFalse(stability.accept("Los geht's!", 1000 + DialogueStability.ANALYSIS_INTERVAL_MS));
        assertTrue(stability.accept("Los geht's!", 1000 + 2 * DialogueStability.ANALYSIS_INTERVAL_MS));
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
        assertFalse(stability.accept("Ich helfe nicht!", 1160));
        assertTrue(stability.accept("Ich helfe nicht!", 1240));
        assertFalse(stability.accept("Ich helfe nichl!", 1320));
    }

    @Test public void absenceResetAndLongFrameGapRequireFreshConfirmation() {
        DialogueStability stability = new DialogueStability();
        stability.accept("Hallo!", 1000);
        stability.absent(1800);
        assertFalse(stability.accept("Hallo!", 1900));
        assertFalse(stability.accept("Hallo!", 1980));
        assertTrue(stability.accept("Hallo!", 2060));
        stability.reset();
        assertFalse(stability.accept("Hallo!", 2140));
        assertFalse(stability.accept("Hallo!", 4200));
    }

    @Test public void slowPositiveFramesStillConfirmTheSameText() {
        DialogueStability stability = new DialogueStability();
        assertFalse(stability.accept("Achtung! Einsturzgefährdete Felsformation!", 1000));
        assertTrue(stability.accept("Achtung! Einsturzgefährdete Felsformation!", 1850));
        assertFalse(stability.accept("Achtung! Einsturzgefährdete Felsformation! Weiter geht es.", 2700));
    }
}
