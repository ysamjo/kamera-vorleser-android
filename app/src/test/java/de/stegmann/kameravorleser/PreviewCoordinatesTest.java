package de.stegmann.kameravorleser;

import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewCoordinatesTest {
    @Test public void identicalAspectRatiosStayUnchanged() {
        float[] mapped = PreviewCoordinates.toPreviewFraction(0.50f, 0.72f, 1280, 720, 1920, 1080);
        assertEquals(0.50f, mapped[0], 0.0001f);
        assertEquals(0.72f, mapped[1], 0.0001f);
    }

    @Test public void pixel10ProWidePreviewMapsDialogueIntoPokopiaZone() {
        float[] cy69 = PreviewCoordinates.toPreviewFraction(0.50f, 0.69f, 1280, 720, 2410, 1080);
        assertEquals(0.50f, cy69[0], 0.0001f);
        assertEquals(0.7385f, cy69[1], 0.001f);
        assertFalse(GameProfile.POKOPIA.inZone(cy69[0], cy69[1]));

        float[] bottom705 = PreviewCoordinates.toPreviewFraction(0.50f, 0.705f, 1280, 720, 2410, 1080);
        assertEquals(0.7573f, bottom705[1], 0.001f);
        assertTrue(GameProfile.POKOPIA.inZone(bottom705[0], bottom705[1]));

        float[] cy73 = PreviewCoordinates.toPreviewFraction(0.50f, 0.73f, 1280, 720, 2410, 1080);
        assertEquals(0.7887f, cy73[1], 0.001f);
        assertTrue(GameProfile.POKOPIA.inZone(cy73[0], cy73[1]));

        float[] speakerCenter = PreviewCoordinates.toPreviewFraction(0.35f, 0.64f, 1280, 720, 2410, 1080);
        float[] speakerBottom = PreviewCoordinates.toPreviewFraction(0.35f, 0.655f, 1280, 720, 2410, 1080);
        assertEquals(0.6757f, speakerCenter[1], 0.001f);
        assertEquals(0.6946f, speakerBottom[1], 0.001f);
        assertFalse(GameProfile.POKOPIA.inZone(speakerCenter[0], speakerCenter[1]));
        assertFalse(GameProfile.POKOPIA.inZone(speakerBottom[0], speakerBottom[1]));
    }

    @Test public void narrowerViewCropsHorizontalSymmetrically() {
        // 16:9 frame on 4:3 view -> visibleX = (4/3) / (16/9) = 0.75, cropX = 0.125
        float[] leftEdge = PreviewCoordinates.toPreviewFraction(0.125f, 0.80f, 1280, 720, 1200, 900);
        float[] rightEdge = PreviewCoordinates.toPreviewFraction(0.875f, 0.80f, 1280, 720, 1200, 900);
        float[] center = PreviewCoordinates.toPreviewFraction(0.50f, 0.80f, 1280, 720, 1200, 900);
        assertEquals(0f, leftEdge[0], 0.0001f);
        assertEquals(1f, rightEdge[0], 0.0001f);
        assertEquals(0.50f, center[0], 0.0001f);
        assertEquals(0.80f, center[1], 0.0001f);
    }

    @Test public void invalidOrZeroDimensionsFallBackToFrameCoordinates() {
        float[] zeroView = PreviewCoordinates.toPreviewFraction(0.42f, 0.75f, 1280, 720, 0, 1080);
        assertEquals(0.42f, zeroView[0], 0.0001f);
        assertEquals(0.75f, zeroView[1], 0.0001f);

        float[] zeroFrame = PreviewCoordinates.toPreviewFraction(0.42f, 0.75f, 0, 720, 2410, 1080);
        assertEquals(0.42f, zeroFrame[0], 0.0001f);
        assertEquals(0.75f, zeroFrame[1], 0.0001f);

        float[] negative = PreviewCoordinates.toPreviewFraction(0.42f, 0.75f, 1280, -1, 2410, 1080);
        assertEquals(0.42f, negative[0], 0.0001f);
        assertEquals(0.75f, negative[1], 0.0001f);
    }
}
