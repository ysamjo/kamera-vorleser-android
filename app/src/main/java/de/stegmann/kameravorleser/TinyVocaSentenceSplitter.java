package de.stegmann.kameravorleser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zerlegt längere deutsche Dialoge satzweise für kurze Startlatenz und sichere Token-Längen.
 * Schützt gängige deutsche Abkürzungen, Daten, Dezimal- und Tausenderpunkte vor Fehlsplits.
 */
final class TinyVocaSentenceSplitter {
    private static final int MAX_CLAUSE_CHARS = 180;
    private static final Set<String> ABBREVIATIONS = new HashSet<>(Arrays.asList(
            "dr", "prof", "hr", "fr", "st", "nr", "ca", "bzw", "usw", "etc",
            "str", "mio", "mrd", "tsd", "evtl", "ggf", "inkl", "exkl", "vgl",
            "chr", "jan", "feb", "mär", "apr", "jun", "jul", "aug", "sep", "sept", "okt", "nov", "dez"
    ));
    private static final Pattern MULTI_ABBR_FIRST = Pattern.compile(
            "(?iu)(?:^|[\\s(,])(?:z\\.|d\\.|u\\.|o\\.|i\\.|m\\.|v\\.|n\\.)$");
    private static final Pattern MULTI_ABBR_NEXT = Pattern.compile(
            "(?iu)^\\s*(?:b\\.|h\\.|a\\.|u\\.|v\\.|m\\.|d\\.|r\\.|e\\.|ä\\.|chr\\.)");
    private static final Pattern MULTI_ABBR_FULL = Pattern.compile(
            "(?iu)(?:^|[\\s(,])(?:z\\.\\s*b\\.|d\\.\\s*h\\.|u\\.\\s*a\\.|u\\.\\s*u\\.|u\\.\\s*v\\.\\s*m\\.|i\\.\\s*d\\.\\s*r\\.|m\\.\\s*e\\.|o\\.\\s*ä\\.|v\\.\\s*chr\\.|n\\.\\s*chr\\.)$");
    private static final Pattern TRAILING_WORD = Pattern.compile("([A-Za-zÄÖÜäöüß]+)$");

    private TinyVocaSentenceSplitter() {}

    static List<String> split(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) return result;
        String clean = text.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) return result;

        List<String> sentences = new ArrayList<>();
        int start = 0;
        int len = clean.length();
        for (int i = 0; i < len; i++) {
            char c = clean.charAt(i);
            if (!isSentenceEnd(c)) continue;
            int punctStart = i;
            // Aufeinanderfolgende Satzzeichen zusammenhalten (z. B. "?!" oder "...")
            while (i + 1 < len && (isSentenceEnd(clean.charAt(i + 1)) || isClosingQuote(clean.charAt(i + 1)))) {
                i++;
            }
            if (punctStart == i && c == '.' && isProtectedDot(clean, punctStart)) continue;
            // Nur trennen, wenn danach Ende oder Leerzeichen kommt
            if (i + 1 < len && !Character.isWhitespace(clean.charAt(i + 1))) continue;
            String chunk = clean.substring(start, i + 1).trim();
            if (!chunk.isEmpty()) sentences.add(chunk);
            start = i + 1;
            while (start < len && Character.isWhitespace(clean.charAt(start))) start++;
            i = start - 1;
        }
        if (start < len) {
            String tail = clean.substring(start).trim();
            if (!tail.isEmpty()) sentences.add(tail);
        }

        for (String sentence : sentences) {
            splitLongSentence(sentence, result);
        }
        return result;
    }

    private static void splitLongSentence(String sentence, List<String> out) {
        if (sentence.length() <= MAX_CLAUSE_CHARS) {
            out.add(sentence);
            return;
        }
        String remaining = sentence;
        while (remaining.length() > MAX_CLAUSE_CHARS) {
            int cut = findBestCut(remaining, MAX_CLAUSE_CHARS);
            String head = remaining.substring(0, cut).trim();
            if (!head.isEmpty()) out.add(head);
            remaining = remaining.substring(cut).trim();
        }
        if (!remaining.isEmpty()) out.add(remaining);
    }

    private static int findBestCut(String text, int maxLen) {
        int minLen = maxLen / 2;
        for (int i = maxLen; i >= minLen; i--) {
            char c = text.charAt(i - 1);
            if ((c == ';' || c == ':' || c == '—' || c == ',') && i < text.length() && Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        for (int i = maxLen; i >= minLen; i--) {
            if (Character.isWhitespace(text.charAt(i - 1))) return i;
        }
        return maxLen;
    }

    private static boolean isSentenceEnd(char c) {
        return c == '.' || c == '!' || c == '?' || c == '…';
    }

    private static boolean isClosingQuote(char c) {
        return c == '"' || c == '“' || c == '”' || c == '«' || c == '»' || c == ')' || c == '\'';
    }

    private static boolean isProtectedDot(String text, int dotIndex) {
        // Ziffer direkt vor dem Punkt: Datum/Ordinalzahl/Tausender/Uhrzeit (z. B. "3. Mai", "15.03.2025", "1.000")
        if (dotIndex > 0 && Character.isDigit(text.charAt(dotIndex - 1))) {
            int next = dotIndex + 1;
            if (next < text.length() && Character.isDigit(text.charAt(next))) return true;
            while (next < text.length() && Character.isWhitespace(text.charAt(next))) next++;
            if (next < text.length() && Character.isLetter(text.charAt(next))) {
                // Ordinalzahl vor Wort (z. B. "am 3. Mai", "die 1. Regel")
                int prevStart = dotIndex - 1;
                while (prevStart > 0 && Character.isDigit(text.charAt(prevStart - 1))) prevStart--;
                int digits = dotIndex - prevStart;
                if (digits <= 3) return true;
            }
        }
        // Mehrpunkt-Abkürzung wie "z. B." / "d. h." / "u. a." oder bekannte Abkürzung wie "Dr.", "Prof.", "ca."
        String prefixWithDot = text.substring(0, dotIndex + 1);
        String suffixAfterDot = dotIndex + 1 < text.length() ? text.substring(dotIndex + 1) : "";
        if ((MULTI_ABBR_FIRST.matcher(prefixWithDot).find() && MULTI_ABBR_NEXT.matcher(suffixAfterDot).find())
                || MULTI_ABBR_FULL.matcher(prefixWithDot).find()) {
            return true;
        }
        String prefix = text.substring(0, dotIndex);
        Matcher m = TRAILING_WORD.matcher(prefix);
        if (m.find()) {
            String word = m.group(1).toLowerCase(Locale.GERMAN);
            if (ABBREVIATIONS.contains(word)) return true;
        }
        return false;
    }
}
