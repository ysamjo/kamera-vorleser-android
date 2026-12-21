package de.stegmann.kameravorleser;

/**
 * Rechnet normalisierte ImageAnalysis-Koordinaten [0..1] entsprechend
 * PreviewView.ScaleType.FILL_CENTER in sichtbare PreviewView-Koordinaten [0..1] um.
 */
final class PreviewCoordinates {
    private PreviewCoordinates() {}

    static float[] toPreviewFraction(float frameX, float frameY,
            int frameWidth, int frameHeight, int viewWidth, int viewHeight) {
        if (frameWidth <= 0 || frameHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) {
            return new float[]{frameX, frameY};
        }
        float frameRatio = frameWidth / (float) frameHeight;
        float viewRatio = viewWidth / (float) viewHeight;
        float visibleX = 1f;
        float visibleY = 1f;
        if (viewRatio > frameRatio) {
            visibleY = frameRatio / viewRatio;
        } else if (frameRatio > viewRatio) {
            visibleX = viewRatio / frameRatio;
        }
        float cropX = (1f - visibleX) * 0.5f;
        float cropY = (1f - visibleY) * 0.5f;
        return new float[]{(frameX - cropX) / visibleX, (frameY - cropY) / visibleY};
    }
}
