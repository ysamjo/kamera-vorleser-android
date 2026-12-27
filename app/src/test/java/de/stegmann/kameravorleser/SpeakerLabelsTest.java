package de.stegmann.kameravorleser;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
import static de.stegmann.kameravorleser.StoryTextAssembler.Line;

public class SpeakerLabelsTest {
    @Test public void fluctuatingNamesKeepTheSpeakerWhileTheTextBecomesStable() {
        SpeakerLabels.Tracker speakers = new SpeakerLabels.Tracker("Erzähler");
        DialogueStability stability = new DialogueStability();
        String text = "Achtung! Einsturzgefährdete Felsformation!";
        assertEquals("Bisasam", speakers.observe(text, "Bisasam"));
        assertFalse(stability.accept(text, 1000));
        assertEquals("Bisasam", speakers.observe(text, "Bisasarn"));
        assertTrue(stability.accept(text, 1000 + DialogueStability.SENTENCE_END_QUIET_MS));
        assertTrue(speakers.waitForName());
        assertEquals("Bisasam", speakers.observe(text, null));
        assertEquals("Bisasam", speakers.observe(text, "Bisasarn"));
        assertFalse(speakers.waitForName());
        assertEquals("Bisasam", speakers.observe(text, "Bisasam"));
    }

    @Test public void confirmedNameAndNewDialogueCanChangeTheSpeaker() {
        SpeakerLabels.Tracker speakers = new SpeakerLabels.Tracker("Erzähler");
        assertEquals("Bisasam", speakers.observe("Oh!", "Bisasam"));
        assertEquals("Bisasam", speakers.observe("Oh!", "Glumanda"));
        assertEquals("Glumanda", speakers.observe("Oh!", "Glumanda"));
        assertEquals("Schiggy", speakers.observe("Ich habe Wasser gefunden.", "Schiggy"));
        assertEquals("Erzähler", speakers.observe("Da hinten leuchtet ein Kristall.", null));
    }

    @Test public void lateNameGetsOneFrameBeforeSpeechAndCannotRestartTheSameText() {
        SpeakerLabels.Tracker speakers = new SpeakerLabels.Tracker("Erzähler");
        assertEquals("Erzähler", speakers.observe("Oh!", null));
        assertEquals("Erzähler", speakers.observe("Oh!", "Pikachu"));
        assertTrue(speakers.waitForName());
        assertEquals("Pikachu", speakers.observe("Oh!", "Pikachu"));
        assertFalse(speakers.waitForName());
        speakers.markSent();
        assertEquals("Pikachu", speakers.observe("Oh!", "Glumanda"));
        assertEquals("Pikachu", speakers.observe("Oh!", "Glumanda"));
        speakers.reset();
        assertEquals("Glumanda", speakers.observe("Oh!", "Glumanda"));
    }

    private final Line story = new Line("Schön, dass du hier bist!", 220, 800, 800, 840);

    @Test public void acceptsNameInsideStoryRoiAndWiderThanOldLimit() {
        Line label = new Line("Professor Tangoloss", 220, 750, 650, 780);
        assertEquals("Professor Tangoloss", SpeakerLabels.above(Arrays.asList(label, story), story, 1000, 1000));
    }

    @Test public void combinesSplitProfessorLabel() {
        Line title = new Line("Professor", 220, 710, 370, 735);
        Line name = new Line("Tangoloss", 220, 745, 420, 770);
        assertEquals("Professor Tangoloss", SpeakerLabels.above(Arrays.asList(name, title, story), story, 1000, 1000));
        Line sameRow = new Line("Tangoloss", 390, 710, 550, 735);
        assertEquals("Professor Tangoloss", SpeakerLabels.above(Arrays.asList(title, sameRow, story), story, 1000, 1000));
    }

    @Test public void rejectsActionSentenceAndTextBelowDialogue() {
        assertNull(SpeakerLabels.above(Arrays.asList(new Line("A Weiter", 220, 750, 350, 780),
                new Line("Ich helfe dir", 220, 750, 450, 780),
                new Line("Evoli", 220, 850, 300, 880)), story, 1000, 1000));
    }

    @Test public void shortDialogueIsNotMistakenForLongerProfessorLabel() {
        assertTrue(SpeakerLabels.hasDialogueWords("Hallo!"));
        assertFalse(SpeakerLabels.hasDialogueWords("Professor Tangoloss"));
        assertEquals("Hallo!", DialogueText.withoutSpeaker("Professor Tangoloss: Hallo!", "Professor Tangoloss"));
    }

    @Test public void combinedProfessorPrefixAndSplitTitleHaveSameIdentity() {
        assertEquals("Professor Tangoloss", SpeakerLabels.inlineName("Professor Tangoloss: Schön, dass du da bist!"));
        assertEquals("Professor Tangoloss", SpeakerLabels.canonicalName("Tangoloss:"));
        assertNull(SpeakerLabels.inlineName("Ich habe Professor Tangoloss gesehen."));
    }

    @Test public void recognizesTopmostPlainSpeakerLabelInsideStoryLines() {
        Line garstella = new Line("Garstella", 380, 486, 520, 510);
        Line garstellaLine1 = new Line("Verwandelst d-du dich auch?", 380, 522, 820, 548);
        assertTrue(SpeakerLabels.isTopmostSpeakerInStory(
                garstella, Arrays.asList(garstella, garstellaLine1), 1280));

        Line robball = new Line("Robball", 380, 482, 500, 506);
        Line robballLine1 = new Line("Du willst mit mir reisen?", 380, 518, 760, 544);
        Line robballLine2 = new Line("Klar komm ich mit!", 380, 554, 680, 580);
        assertTrue(SpeakerLabels.isTopmostSpeakerInStory(
                robball, Arrays.asList(robball, robballLine1, robballLine2), 1280));

        Line knirfishColon = new Line("Knirfish:", 380, 486, 515, 510);
        assertTrue(SpeakerLabels.isTopmostSpeakerInStory(
                knirfishColon, Arrays.asList(knirfishColon, garstellaLine1), 1280));
    }

    @Test public void rejectsSingleLineDialogueWordsAndNonTopmostLabels() {
        Line single = new Line("Garstella", 380, 486, 520, 510);
        assertFalse(SpeakerLabels.isTopmostSpeakerInStory(single, Arrays.asList(single), 1280));

        Line punctuated = new Line("Oh, hallo!", 380, 486, 510, 510);
        Line dialogueWords = new Line("Du bist", 380, 486, 490, 510);
        Line lowerLine = new Line("Komm mal kurz herüber.", 380, 522, 760, 548);
        assertFalse(SpeakerLabels.isTopmostSpeakerInStory(
                punctuated, Arrays.asList(punctuated, lowerLine), 1280));
        assertFalse(SpeakerLabels.isTopmostSpeakerInStory(
                dialogueWords, Arrays.asList(dialogueWords, lowerLine), 1280));

        Line topDialogue = new Line("Hallo du!", 380, 486, 520, 510);
        Line belowSpeaker = new Line("Robball", 380, 522, 500, 546);
        assertFalse(SpeakerLabels.isTopmostSpeakerInStory(
                belowSpeaker, Arrays.asList(topDialogue, belowSpeaker), 1280));

        // Horizontal gesplittete erste Zeile darf nicht als Namensschild gelöscht werden.
        Line leftFragment = new Line("Bisasam", 380, 486, 500, 510);
        Line rightFragment = new Line("läuft weg!", 520, 486, 700, 510);
        assertFalse(SpeakerLabels.isTopmostSpeakerInStory(
                leftFragment, Arrays.asList(leftFragment, rightFragment, lowerLine), 1280));

        // Zwei reine Namensschild-Fragmente ohne echte Dialogzeile darunter.
        Line title = new Line("Professor", 380, 486, 500, 510);
        Line surname = new Line("Tangoloss", 380, 522, 520, 546);
        assertFalse(SpeakerLabels.isTopmostSpeakerInStory(
                title, Arrays.asList(title, surname), 1280));
    }
}
