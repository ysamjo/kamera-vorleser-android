package de.stegmann.kameravorleser;

import java.util.ArrayList;
import java.util.List;
import static de.stegmann.kameravorleser.StoryTextAssembler.Line;

/** Namensschild oberhalb der Dialogzeile, auch innerhalb der Story-ROI. */
final class SpeakerLabels {
    private SpeakerLabels() {}

    /** Ein einzelner abweichender Name ändert die Stimme desselben Dialogs nicht. */
    static final class Tracker {
        private final String fallback;
        private String previousText = "";
        private String previousKey = "";
        private String speaker;
        private String candidate = "";
        private boolean waitedForName;
        private boolean sent;

        Tracker(String fallback) {
            this.fallback = fallback;
            reset();
        }

        String observe(String text, String label) {
            String textKey = TextRules.normalize(text);
            boolean sameText = textKey.equals(previousKey);
            if (sent && sameText) return speaker;
            String key = label == null ? "" : TextRules.normalize(label);
            sent = false;
            if (!sameText && !DialogueText.sameDialogue(previousText, text)) {
                speaker = key.isEmpty() ? fallback : label;
                candidate = "";
                waitedForName = false;
            } else if (key.isEmpty() || key.equals(TextRules.normalize(speaker))) {
                candidate = "";
            } else if (key.equals(candidate)) {
                speaker = label;
                candidate = "";
            } else {
                candidate = key;
            }
            previousText = text;
            previousKey = textKey;
            return speaker;
        }

        boolean waitForName() {
            if (candidate.isEmpty() || waitedForName) return false;
            waitedForName = true;
            return true;
        }

        void markSent() { sent = true; }

        void reset() {
            previousText = "";
            previousKey = "";
            speaker = fallback;
            candidate = "";
            waitedForName = false;
            sent = false;
        }
    }

    static boolean hasDialogueWords(String text) {
        return text.matches(".*[.!?…].*") || TextRules.normalize(text).matches(
                ".*\\b(ich|du|wir|ihr|das|ist|sind|hallo|guten|danke|bitte|komm)\\b.*")
                || TextRules.normalize(text).length() > 28;
    }

    static String above(List<Line> lines, Line story, int width, int height) {
        Line best = null;
        for (Line line : lines) {
            String name = TextRules.normalize(line.text);
            int gap = story.top - line.bottom;
            if (name.length() < 2 || name.length() > 28 || name.split(" ").length > 3
                    || line.right - line.left > width * .50f
                    || TextRules.isActionLabel(line.text)
                    || hasDialogueWords(line.text)
                    || gap < 0 || gap > height * .14f
                    || Math.abs(line.left - story.left) > width * .25f) continue;
            if (best == null || line.bottom > best.bottom
                    || (line.bottom == best.bottom && line.left > best.left)) best = line;
        }
        if (best == null) return null;
        // OCR zerlegt ein Namensschild gelegentlich in zwei Spalten oder Zeilen.
        List<Line> label = new ArrayList<>();
        label.add(best);
        for (Line line : lines) {
            if (line == best || !TextRules.normalize(line.text).equals("professor")) continue;
            boolean sameRow = Math.abs(line.centerY() - best.centerY()) < best.height() * .5f
                    && line.right <= best.left && best.left - line.right < width * .08f;
            boolean precedingRow = line.bottom <= best.top && best.top - line.bottom < best.height()
                    && Math.abs(line.left - best.left) < width * .1f;
            if (sameRow || precedingRow) label.add(line);
        }
        return StoryTextAssembler.assemble(label).replaceFirst("[：:]+$", "").trim();
    }

    static String inlineName(String text) {
        // Ein zusammengeführtes Professor-Namensschild darf auch ohne erkannte
        // separate Box nicht in der Ausgabe landen. Nur den bekannten Präfix nehmen.
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC)
                .matches("(?isu)^\\s*professor\\s+tangoloss(?:\\s|[:：]).*") ? "Professor Tangoloss" : null;
    }

    static String canonicalName(String name) {
        String normalized = TextRules.normalize(name);
        if (normalized.equals("tangoloss") || normalized.equals("professor tangoloss")) return "Professor Tangoloss";
        return java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFC).trim().replaceFirst("[：:]+$", "");
    }

    /**
     * Prüft, ob eine bereits in der Story-ROI gelandete Zeile ein reines Namensschild
     * ganz oben oberhalb echter Dialogzeilen ist.
     */
    static boolean isTopmostSpeakerInStory(Line candidate, List<Line> storyLines, int frameWidth) {
        if (candidate == null || storyLines == null || storyLines.size() < 2 || frameWidth <= 0) {
            return false;
        }
        if (!StoryCompanionLines.isPlainSpeakerLabel(
                candidate.text, candidate.right - candidate.left, frameWidth)) {
            return false;
        }
        int tolerance = Math.max(1, candidate.height() / 2);
        boolean hasLowerDialogue = false;
        for (Line other : storyLines) {
            if (other == null) continue;
            if (other.left == candidate.left && other.top == candidate.top
                    && other.right == candidate.right && other.bottom == candidate.bottom) {
                continue;
            }
            if (other.centerY() <= candidate.centerY() + tolerance) {
                return false;
            }
            if (!StoryCompanionLines.isPlainSpeakerLabel(
                    other.text, other.right - other.left, frameWidth)) {
                hasLowerDialogue = true;
            }
        }
        return hasLowerDialogue;
    }
}
