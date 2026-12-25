package de.stegmann.kameravorleser;

import org.junit.Test;
import static org.junit.Assert.*;

public class StoryCompanionLinesTest {
    @Test public void rescuesFirstLineDirectlyAboveConfirmedSecondLine() {
        // Echte 1280x720-Geometrie: Zeile 1 knapp oberhalb von vy=0.74, Zeile 2 sicher in der Blase.
        StoryTextAssembler.Line line1 = new StoryTextAssembler.Line(
                "Schon wild... Ich bin ja so, ne?", 330, 482, 820, 508);
        StoryTextAssembler.Line line2 = new StoryTextAssembler.Line(
                "Da sehen mich die meisten einfach nicht.", 330, 520, 910, 546);
        assertTrue(StoryCompanionLines.isCompanionOf(line1, line2, 1280));
    }

    @Test public void rejectsPlainSpeakerLabelsAboveDialogue() {
        assertTrue(StoryCompanionLines.isPlainSpeakerLabel("Flunschlik", 180, 1280));
        assertTrue(StoryCompanionLines.isPlainSpeakerLabel("Flunschlik:", 190, 1280));
        assertTrue(StoryCompanionLines.isPlainSpeakerLabel("Flunschlik：", 190, 1280));
        assertTrue(StoryCompanionLines.isPlainSpeakerLabel("Professor Tangoloss", 320, 1280));
        StoryTextAssembler.Line speaker = new StoryTextAssembler.Line(
                "Flunschlik", 330, 452, 510, 476);
        StoryTextAssembler.Line speakerColon = new StoryTextAssembler.Line(
                "Flunschlik:", 330, 452, 520, 476);
        StoryTextAssembler.Line line1 = new StoryTextAssembler.Line(
                "Schon wild... Ich bin ja so, ne?", 330, 486, 820, 512);
        assertFalse(StoryCompanionLines.isCompanionOf(speaker, line1, 1280));
        assertFalse(StoryCompanionLines.isCompanionOf(speakerColon, line1, 1280));
    }

    @Test public void acceptsShortFirstLineWithPunctuationOrDialogueWords() {
        StoryTextAssembler.Line anchor = new StoryTextAssembler.Line(
                "Komm mal kurz herüber.", 330, 520, 740, 546);
        StoryTextAssembler.Line punctuated = new StoryTextAssembler.Line(
                "Oh, hallo!", 330, 482, 470, 508);
        StoryTextAssembler.Line dialogueWords = new StoryTextAssembler.Line(
                "Du bist", 330, 482, 440, 508);
        assertFalse(StoryCompanionLines.isPlainSpeakerLabel("Oh, hallo!", 140, 1280));
        assertFalse(StoryCompanionLines.isPlainSpeakerLabel("Du bist", 110, 1280));
        assertTrue(StoryCompanionLines.isCompanionOf(punctuated, anchor, 1280));
        assertTrue(StoryCompanionLines.isCompanionOf(dialogueWords, anchor, 1280));
    }

    @Test public void rejectsFarAwayOrMismatchedSizeOrUnalignedLines() {
        StoryTextAssembler.Line anchor = new StoryTextAssembler.Line(
                "Da sehen mich die meisten einfach nicht.", 330, 520, 910, 546);
        // Zu weit oberhalb (HUD/Menü).
        StoryTextAssembler.Line farAbove = new StoryTextAssembler.Line(
                "Was für ein schöner Tag!", 330, 400, 760, 426);
        assertFalse(StoryCompanionLines.isCompanionOf(farAbove, anchor, 1280));
        // Deutlich andere Schrifthöhe.
        StoryTextAssembler.Line tiny = new StoryTextAssembler.Line(
                "Was für ein schöner Tag!", 330, 494, 620, 508);
        assertFalse(StoryCompanionLines.isCompanionOf(tiny, anchor, 1280));
        StoryTextAssembler.Line huge = new StoryTextAssembler.Line(
                "Was für ein schöner Tag!", 330, 466, 800, 508);
        assertFalse(StoryCompanionLines.isCompanionOf(huge, anchor, 1280));
        // Horizontal nicht ausgerichtet / nicht überlappend.
        StoryTextAssembler.Line shiftedRight = new StoryTextAssembler.Line(
                "Oh, wirklich!", 940, 482, 1140, 508);
        assertFalse(StoryCompanionLines.isCompanionOf(shiftedRight, anchor, 1280));
    }

    @Test public void rescuesHorizontallySplitFragmentOnSameRow() {
        StoryTextAssembler.Line left = new StoryTextAssembler.Line(
                "Aber du...", 330, 520, 490, 546);
        StoryTextAssembler.Line right = new StoryTextAssembler.Line(
                "Du schon. Dann komm!", 515, 522, 820, 548);
        assertTrue(StoryCompanionLines.isCompanionOf(right, left, 1280));
        assertTrue(StoryCompanionLines.isCompanionOf(left, right, 1280));
        StoryTextAssembler.Line farRight = new StoryTextAssembler.Line(
                "Du schon. Dann komm!", 800, 522, 1100, 548);
        assertFalse(StoryCompanionLines.isCompanionOf(farRight, left, 1280));
    }

    @Test public void inwardSampleBoxShiftsDownAndClampsToFrameHeight() {
        int[] shifted = StoryCompanionLines.inwardSampleBox(330, 480, 820, 508, 720);
        assertArrayEquals(new int[]{330, 487, 820, 515}, shifted);

        int[] clamped = StoryCompanionLines.inwardSampleBox(330, 700, 820, 719, 720);
        assertEquals(330, clamped[0]);
        assertEquals(820, clamped[2]);
        assertEquals(719, clamped[3]);
        assertTrue(clamped[1] < clamped[3]);
    }
}
