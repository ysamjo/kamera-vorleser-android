package de.stegmann.kameravorleser;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class BubbleAppearanceTest {
    private int[] panel(int color) {
        int[] pixels = new int[45];
        Arrays.fill(pixels, color);
        // Dunkle Schrift im Inneren der Blase darf die Flächenerkennung nicht verhindern.
        for (int col = 2; col < 7; col++) pixels[18 + col] = 0x202028;
        return pixels;
    }

    @Test public void blueAndGraySpeechBackgroundsSurviveText() {
        assertEquals(BubbleAppearance.Surface.BLUE, BubbleAppearance.classify(panel(0x407ac4)));
        assertEquals(BubbleAppearance.Surface.GRAY, BubbleAppearance.classify(panel(0xb0b4ba)));
    }

    @Test public void sceneryBlackScreensAndVaryingGrayAreRejected() {
        assertEquals(BubbleAppearance.Surface.NONE, BubbleAppearance.classify(panel(0x45944a)));
        assertEquals(BubbleAppearance.Surface.NONE, BubbleAppearance.classify(panel(0x202028)));
        assertEquals(BubbleAppearance.Surface.GRAY, BubbleAppearance.classify(panel(0xffffff)));
        int[] whiteAbove = new int[9];
        Arrays.fill(whiteAbove, 0xffffff);
        assertFalse(BubbleAppearance.hasUpperBoundary(panel(0xffffff), whiteAbove));
        int[] varying = panel(0x707070);
        for (int i = 0; i < 15; i++) varying[i] = 0xd0d0d0;
        assertEquals(BubbleAppearance.Surface.NONE, BubbleAppearance.classify(varying));
    }

    @Test public void coloredObjectMustSurroundTextOnBothSides() {
        int[] pixels = panel(0x407ac4);
        for (int row = 0; row < 5; row++) {
            pixels[row * 9] = 0x45944a;
            pixels[row * 9 + 1] = 0x45944a;
        }
        assertEquals(BubbleAppearance.Surface.NONE, BubbleAppearance.classify(pixels));
    }

    @Test public void uniformSceneryNeedsAVisibleUpperPanelBoundary() {
        int[] above = new int[9];
        Arrays.fill(above, 0x407ac4);
        assertFalse(BubbleAppearance.hasUpperBoundary(panel(0x407ac4), above));
        Arrays.fill(above, 0x45944a);
        assertTrue(BubbleAppearance.hasUpperBoundary(panel(0x407ac4), above));
        assertTrue(BubbleAppearance.hasUpperBoundary(panel(0xb0b4ba), above));
        Arrays.fill(above, -1);
        assertFalse(BubbleAppearance.hasUpperBoundary(panel(0xb0b4ba), above));
    }

    @Test public void reducedBlueContrastDoesNotLoosenWhiteMenuBoundary() {
        int[] above = new int[9];
        Arrays.fill(above, 0xdadada);
        assertFalse(BubbleAppearance.hasUpperBoundary(panel(0xf3f3f3), above));
    }

    @Test public void grayAntialiasedGlyphEdgesDoNotVetoTheBackground() {
        int[] pixels = panel(0xb0b4ba);
        pixels[20] = 0x656565;
        pixels[21] = 0x707070;
        assertEquals(BubbleAppearance.Surface.GRAY, BubbleAppearance.classify(pixels));
    }

    @Test public void descriptionHeadingIsNotAnAnimalName() {
        assertFalse(BubbleAppearance.isCharacterLabel("Lagerbestand"));
        assertFalse(BubbleAppearance.isCharacterLabel("Inventar"));
        for (String action : new String[]{"Weiter", "Zurück", "A Weiter", "Ja", "Nein"}) {
            assertFalse(action, BubbleAppearance.isCharacterLabel(action));
        }
        assertFalse(BubbleAppearance.isCharacterLabel("Hier findest du"));
        assertFalse(BubbleAppearance.isCharacterLabel(null));
        assertTrue(BubbleAppearance.isCharacterLabel("Professor Tangoloss"));
        assertTrue(BubbleAppearance.isCharacterLabel("Schlappchu"));
    }

    @Test public void coloredTextOutsideBottomBubbleRegionIsIgnored() {
        assertTrue(BubbleAppearance.inDialogueRegion(.5f, .80f));
        assertFalse(BubbleAppearance.inDialogueRegion(.5f, .40f));
        assertFalse(BubbleAppearance.inDialogueRegion(.10f, .80f));
        assertFalse(BubbleAppearance.inDialogueRegion(.90f, .80f));
        assertFalse(BubbleAppearance.inDialogueRegion(.50f, .99f));
    }

    @Test public void clippedFrameAndColorOnlyAboveTextAreRejected() {
        int[] clipped = panel(0xb0b4ba);
        for (int i = 0; i < 18; i++) clipped[i] = -1;
        assertEquals(BubbleAppearance.Surface.NONE, BubbleAppearance.classify(clipped));
        int[] above = panel(0x407ac4);
        for (int i = 36; i < 45; i++) above[i] = 0x45944a;
        assertEquals(BubbleAppearance.Surface.NONE, BubbleAppearance.classify(above));
    }

    @Test public void sampleRegionAboveYStaysAboveHigherDialogueLine() {
        // Höher sitzende Zeile (cy ≈ 0.69 in 1280x720): aboveY darf nicht in der Blase liegen.
        BubbleAppearance.SampleRegion higher = BubbleAppearance.sampleRegion(
                360, 485, 820, 510, 1280, 720);
        assertEquals(410, higher.y(5));
        assertTrue(higher.y(5) < 485 - 50);

        // Tiefe Pokopia-Standardzeile (1920x1080): bleibt exakt bei 734.
        BubbleAppearance.SampleRegion standard = BubbleAppearance.sampleRegion(
                432, 909, 617, 947, 1920, 1080);
        assertEquals(734, standard.y(5));
    }

    @Test public void systemBlueDistinguishesDarkSystemBoxFromCoolWhiteDialogue() {
        assertTrue(BubbleAppearance.isSystemBlue(panel(0x3a449f)));
        assertTrue(BubbleAppearance.isSystemBlue(panel(0x407ac4)));
        assertFalse(BubbleAppearance.isSystemBlue(panel(0xc8d7f8)));
        assertFalse(BubbleAppearance.isSystemBlue(panel(0xf3f3f3)));
        assertFalse(BubbleAppearance.isSystemBlue(panel(0x202028)));
        assertFalse(BubbleAppearance.isSystemBlue(null));
        assertFalse(BubbleAppearance.isSystemBlue(new int[10]));
        int[] clipped = panel(0x3a449f);
        for (int i = 0; i < 18; i++) clipped[i] = -1;
        assertFalse(BubbleAppearance.isSystemBlue(clipped));
    }

    @Test public void sampleRegionSurroundsOuterLinesAndRejectsPokopiaUiHeadings() {
        // Links verschobene Zeile (cx=0.20 in 1280x720): Abtastung darf nicht rechts von left starten.
        BubbleAppearance.SampleRegion leftShifted = BubbleAppearance.sampleRegion(
                180, 480, 330, 506, 1280, 720);
        assertTrue(leftShifted.x(0) < 180);
        assertTrue(leftShifted.x(8) > 330);

        // Rechts verschobene Zeile (cx=0.80 in 1280x720): Abtastung darf nicht links von right enden.
        BubbleAppearance.SampleRegion rightShifted = BubbleAppearance.sampleRegion(
                950, 480, 1100, 506, 1280, 720);
        assertTrue(rightShifted.x(0) < 950);
        assertTrue(rightShifted.x(8) > 1100);

        for (String heading : new String[]{"Details", "Tageszeit", "Wetter", "Größe", "Habitat"}) {
            assertFalse(heading, BubbleAppearance.isCharacterLabel(heading));
        }
    }
}
