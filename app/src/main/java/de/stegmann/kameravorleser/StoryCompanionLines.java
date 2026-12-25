package de.stegmann.kameravorleser;

import java.util.regex.Pattern;

/** Geometrie- und Filterregeln zur Rettung oberer/benachbarter Dialogzeilen derselben Sprechblase. */
final class StoryCompanionLines {
    private static final float SPEAKER_MAX_WIDTH_RATIO = 0.36f;
    private static final int MIN_SPEAKER_NAME_LENGTH = 2;
    private static final int MAX_SPEAKER_NAME_LENGTH = 28;
    private static final int MAX_SPEAKER_NAME_WORDS = 3;
    private static final Pattern PUNCTUATION = Pattern.compile("[.!?,…;:]");

    private StoryCompanionLines() {}

    /** Reine Namensschilder dürfen nicht als Dialogzeilen gerettet werden. */
    static boolean isPlainSpeakerLabel(String text, int boxWidth, int frameWidth) {
        if (text == null || frameWidth <= 0 || boxWidth >= frameWidth * SPEAKER_MAX_WIDTH_RATIO) {
            return false;
        }
        String trimmed = text.trim().replaceFirst("[：:]+$", "");
        if (PUNCTUATION.matcher(trimmed).find()) return false;
        if (!BubbleAppearance.isCharacterLabel(trimmed)) return false;
        String normalized = TextRules.normalize(trimmed);
        return normalized.length() >= MIN_SPEAKER_NAME_LENGTH
                && normalized.length() <= MAX_SPEAKER_NAME_LENGTH
                && normalized.split("\\s+").length <= MAX_SPEAKER_NAME_WORDS;
    }

    /** Prüft, ob {@code candidate} geometrisch zur selben Dialogblase wie {@code anchor} gehört. */
    static boolean isCompanionOf(StoryTextAssembler.Line candidate, StoryTextAssembler.Line anchor,
            int frameWidth) {
        if (candidate == null || anchor == null || frameWidth <= 0) return false;
        if (isPlainSpeakerLabel(candidate.text, candidate.right - candidate.left, frameWidth)) {
            return false;
        }
        int anchorHeight = anchor.height();
        int candidateHeight = candidate.height();
        if (anchorHeight <= 0 || candidateHeight <= 0) return false;
        if (candidateHeight < anchorHeight * 0.65f || candidateHeight > anchorHeight * 1.45f) {
            return false;
        }
        int avgHeight = Math.max(1, (candidateHeight + anchorHeight) / 2);

        // Fall A: direkt oberhalb einer bestätigten Dialogzeile (typischer 2-/3-Zeilen-Dialog).
        int gap = anchor.top - candidate.bottom;
        if (candidate.centerY() < anchor.centerY()
                && gap >= -Math.round(avgHeight * 0.35f)
                && gap <= Math.round(avgHeight * 1.8f)) {
            int maxLeftDelta = Math.max(Math.round(frameWidth * 0.12f), avgHeight * 4);
            boolean leftAligned = Math.abs(candidate.left - anchor.left) <= maxLeftDelta;
            boolean overlapsWithLeftBound = candidate.right > anchor.left
                    && candidate.left < anchor.right
                    && candidate.left >= anchor.left - maxLeftDelta;
            if (leftAligned || overlapsWithLeftBound) return true;
        }

        // Fall B: selbe visuelle Zeile neben dem Anker (horizontal geteilte OCR-Zeile).
        if (Math.abs(candidate.centerY() - anchor.centerY()) < avgHeight * 0.5f) {
            int maxRowGap = Math.round(frameWidth * 0.15f);
            boolean toRight = candidate.left >= anchor.right - avgHeight
                    && candidate.left - anchor.right <= maxRowGap;
            boolean toLeft = anchor.left >= candidate.right - avgHeight
                    && anchor.left - candidate.right <= maxRowGap;
            if (toRight || toLeft) return true;
        }
        return false;
    }

    /** Verschiebt die Abtastbox nach unten ins Blaseninnere, weg vom oberen Rand/Namens-Pill. */
    static int[] inwardSampleBox(int left, int top, int right, int bottom, int frameHeight) {
        int maxY = Math.max(0, frameHeight - 1);
        int height = Math.max(1, bottom - top);
        int shift = Math.max(1, height / 4);
        int shiftedTop = Math.min(top + shift, Math.max(0, maxY - 1));
        int shiftedBottom = Math.min(bottom + shift, maxY);
        if (shiftedBottom <= shiftedTop) {
            shiftedBottom = Math.min(maxY, shiftedTop + 1);
            if (shiftedBottom <= shiftedTop) shiftedTop = Math.max(0, shiftedBottom - 1);
        }
        return new int[]{left, shiftedTop, right, shiftedBottom};
    }
}
