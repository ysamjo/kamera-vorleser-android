package de.stegmann.kameravorleser;

import org.junit.Test;
import static org.junit.Assert.*;

public class GameProfileTest {
    @Test public void pokopiaZoneMatchesWidenedHandheldStoryRegion() {
        GameProfile pokopia = GameProfile.POKOPIA;
        assertTrue(pokopia.inZone(.5f, .80f));
        assertTrue(pokopia.inZone(.10f, .54f));
        assertTrue(pokopia.inZone(.90f, .98f));
        // Live-Logcat-Fälle (Corasonn im Handheld-Abstand)
        assertTrue(pokopia.inZone(.20f, .69f));
        assertTrue(pokopia.inZone(.30f, .70f));
        assertFalse(pokopia.inZone(.5f, .53f));
        assertFalse(pokopia.inZone(.5f, .99f));
        assertFalse(pokopia.inZone(.09f, .80f));
        assertFalse(pokopia.inZone(.91f, .80f));
    }

    @Test public void genericZoneCoversLowerHalf() {
        GameProfile generic = GameProfile.GENERIC_LOWER_THIRD;
        assertTrue(generic.inZone(.5f, .60f));
        assertTrue(generic.inZone(.08f, .45f));
        assertTrue(generic.inZone(.92f, .60f));
        assertTrue(generic.inZone(.5f, .98f));
        assertFalse(generic.inZone(.5f, .44f));
        assertFalse(generic.inZone(.5f, .99f));
        assertFalse(generic.inZone(.07f, .60f));
        assertFalse(generic.inZone(.93f, .60f));
    }

    @Test public void genericZoneIncludesThePokopiaZone() {
        for (float cx = 0.10f; cx <= 0.90f + 0.001f; cx += 0.01f) {
            assertTrue(GameProfile.GENERIC_LOWER_THIRD.inZone(cx, 0.80f));
        }
        for (float cy = 0.54f; cy <= 0.98f + 0.001f; cy += 0.01f) {
            assertTrue(GameProfile.GENERIC_LOWER_THIRD.inZone(0.5f, cy));
        }
    }

    @Test public void grayWithoutSpeakerLabelOnlyRejectedForPokopia() {
        assertTrue(GameProfile.POKOPIA.grayNeedsSpeakerLabel());
        assertFalse(GameProfile.GENERIC_LOWER_THIRD.grayNeedsSpeakerLabel());
    }

    @Test public void companionZoneExtendsUpwardWithoutChangingPrimaryZone() {
        GameProfile pokopia = GameProfile.POKOPIA;
        assertFalse(pokopia.inZone(.5f, .49f));
        assertTrue(pokopia.inCompanionZone(.5f, .44f));
        assertTrue(pokopia.inCompanionZone(.5f, .49f));
        assertTrue(pokopia.inCompanionZone(.5f, .98f));
        assertFalse(pokopia.inCompanionZone(.5f, .43f));
        assertFalse(pokopia.inCompanionZone(.5f, .99f));
        assertFalse(pokopia.inCompanionZone(.09f, .50f));

        GameProfile generic = GameProfile.GENERIC_LOWER_THIRD;
        assertFalse(generic.inZone(.5f, .40f));
        assertTrue(generic.inCompanionZone(.5f, .35f));
        assertTrue(generic.inCompanionZone(.5f, .40f));
        assertTrue(generic.inCompanionZone(.5f, .98f));
        assertFalse(generic.inCompanionZone(.5f, .34f));
        assertFalse(generic.inCompanionZone(.5f, .99f));
    }
}
