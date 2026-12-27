package de.stegmann.kameravorleser;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class TinyVocaPhonemizer implements Closeable {
    public interface UnknownWordG2p {
        List<TinyVocaSymbols.Phone> predict(String word);
    }

    private static final class FunctionEntry {
        final String stressClass;
        final List<TinyVocaSymbols.Phone> form;
        final List<TinyVocaSymbols.Phone> finalForm;

        FunctionEntry(String stressClass, List<TinyVocaSymbols.Phone> form,
                      List<TinyVocaSymbols.Phone> finalForm) {
            this.stressClass = stressClass;
            this.form = form;
            this.finalForm = finalForm;
        }
    }

    private static final class Unit {
        List<String> words;
        List<TinyVocaSymbols.Phone> phones;
        String stressClass;
        List<TinyVocaSymbols.Phone> finalPhones;
        boolean keepStress;
        boolean attach;

        Unit(List<String> words, List<TinyVocaSymbols.Phone> phones, String stressClass,
             List<TinyVocaSymbols.Phone> finalPhones, boolean keepStress) {
            this.words = words;
            this.phones = phones;
            this.stressClass = stressClass;
            this.finalPhones = finalPhones;
            this.keepStress = keepStress;
        }
    }

    private static final Set<String> STRESS_CLASSES = new HashSet<>(Arrays.asList(
            "u", "uf", "ur", "s", "ss", "si", "pf", "p"
    ));
    private static final Pattern COLUMNS = Pattern.compile("\\t+| {2,}");

    private final TinyVocaLexicon lexicon;
    private final Map<String, List<TinyVocaSymbols.Phone>> overrides = new LinkedHashMap<>();
    private final Map<String, List<TinyVocaSymbols.Phone>> exceptions = new LinkedHashMap<>();
    private final Map<String, List<TinyVocaSymbols.Phone>> caseLexicon = new LinkedHashMap<>();
    private final Map<String, FunctionEntry> functions = new LinkedHashMap<>();
    private final Map<String, List<TinyVocaSymbols.Phone>> letters = new LinkedHashMap<>();
    private static final int MAX_WORD_CACHE_ENTRIES = 4096;
    private final Map<String, List<TinyVocaSymbols.Phone>> cache =
            new LinkedHashMap<String, List<TinyVocaSymbols.Phone>>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<TinyVocaSymbols.Phone>> eldest) {
                    return size() > MAX_WORD_CACHE_ENTRIES;
                }
            };
    private final UnknownWordG2p unknownWordG2p;
    private final TinyVocaNormalizer normalizer;

    public TinyVocaPhonemizer(File dataDir, File dlexFile, UnknownWordG2p unknownWordG2p) throws IOException {
        this.unknownWordG2p = unknownWordG2p;
        lexicon = new TinyVocaLexicon(dlexFile);
        try {
            for (String[] columns : rows(new File(dataDir, "function_words.txt"))) {
                if ((columns.length != 3 && columns.length != 4)
                        || !STRESS_CLASSES.contains(columns[1])) {
                    throw new IllegalArgumentException("invalid function_words.txt row");
                }
                List<TinyVocaSymbols.Phone> finalForm = columns.length == 4
                        ? TinyVocaSymbols.parseSpaceSeparated(columns[3])
                        : null;
                functions.put(columns[0], new FunctionEntry(
                        columns[1],
                        TinyVocaSymbols.parseSpaceSeparated(columns[2]),
                        finalForm));
            }
            for (String[] columns : rows(new File(dataDir, "exceptions.txt"))) {
                if (columns.length != 2) {
                    throw new IllegalArgumentException("invalid exceptions.txt row");
                }
                if (pySplitWhitespace(columns[0]).size() == 1) {
                    exceptions.put(columns[0].toLowerCase(Locale.ROOT),
                            TinyVocaSymbols.parseSpaceSeparated(columns[1]));
                }
            }
            for (String[] columns : rows(new File(dataDir, "letters.txt"))) {
                String pronunciation = columns.length > 1 ? columns[1] : "";
                letters.put(columns[0], TinyVocaSymbols.parseSpaceSeparated(pronunciation));
            }
            File caseFile = new File(dataDir, "case_lexicon.tsv");
            if (caseFile.exists()) {
                for (String line : readLines(caseFile)) {
                    if (line.isEmpty()) {
                        continue;
                    }
                    int tab = line.indexOf('\t');
                    if (tab < 0) {
                        throw new IllegalArgumentException("invalid case_lexicon.tsv line");
                    }
                    String key = line.substring(0, tab);
                    String value = line.substring(tab + 1);
                    caseLexicon.put(key, TinyVocaSymbols.parseSpaceSeparated(value));
                }
            }
            normalizer = new TinyVocaNormalizer(dataDir, this::isWord);
        } catch (IOException | RuntimeException error) {
            try {
                lexicon.close();
            } catch (IOException ignored) {
                // Preserve the original failure.
            }
            throw error;
        }
    }

    private boolean isWord(String word) {
        String lower = word.toLowerCase(Locale.ROOT);
        return overrides.containsKey(lower)
                || exceptions.containsKey(lower)
                || lexicon.lookup(lower) != null
                || functions.containsKey(lower);
    }

    private List<TinyVocaSymbols.Phone> known(String word) {
        List<TinyVocaSymbols.Phone> override = overrides.get(word);
        if (override != null) {
            return new ArrayList<>(override);
        }
        List<TinyVocaSymbols.Phone> exception = exceptions.get(word);
        if (exception != null) {
            return new ArrayList<>(exception);
        }
        String text = lexicon.lookup(word);
        if (text != null) {
            return TinyVocaSymbols.parseSpaceSeparated(text);
        }
        return null;
    }

    private List<TinyVocaSymbols.Phone> compoundPart(String part) {
        if (part.length() < 3) {
            return null;
        }
        return known(part);
    }

    /**
     * Stellt genau einen durch ML Kit verlorenen deutschen Umlaut (a→ä, o→ö, u→ü) wieder her,
     * sofern das Wort nicht bekannt ist und exakt ein Lexikoneintrag eindeutig passt.
     * Läuft vor Morphologie-Zerlegung, damit z. B. "Kraften" nicht als "kraft"+"en" zerfällt.
     */
    private List<TinyVocaSymbols.Phone> recoverDroppedUmlaut(String lower) {
        if (lower.length() < 3 || lower.indexOf('\'') >= 0) {
            return null;
        }
        List<TinyVocaSymbols.Phone> unique = null;
        char[] chars = lower.toCharArray();
        for (int i = 0; i < chars.length; i++) {
            char orig = chars[i];
            char umlaut;
            if (orig == 'a') umlaut = 'ä';
            else if (orig == 'o') umlaut = 'ö';
            else if (orig == 'u') umlaut = 'ü';
            else continue;
            chars[i] = umlaut;
            String candidate = new String(chars);
            FunctionEntry fn = functions.get(candidate);
            List<TinyVocaSymbols.Phone> hit = fn != null ? new ArrayList<>(fn.form) : known(candidate);
            chars[i] = orig;
            if (hit != null) {
                if (unique != null) {
                    return null;
                }
                unique = hit;
            }
        }
        return unique;
    }

    private List<TinyVocaSymbols.Phone> spell(String lettersText) {
        List<TinyVocaSymbols.Phone> out = new ArrayList<>();
        String lower = lettersText.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); ) {
            int codePoint = lower.codePointAt(i);
            i += Character.charCount(codePoint);
            String key = new String(Character.toChars(codePoint));
            List<TinyVocaSymbols.Phone> entry = letters.get(key);
            if (entry != null) {
                out.addAll(entry);
            }
        }
        if (out.isEmpty()) {
            return new ArrayList<>();
        }
        return TinyVocaSymbols.settleStress(out);
    }

    private List<TinyVocaSymbols.Phone> word(String token) {
        String lower = token.toLowerCase(Locale.ROOT);
        if (cache.containsKey(lower)) {
            return new ArrayList<>(cache.get(lower));
        }
        List<TinyVocaSymbols.Phone> phones = known(lower);
        if (phones == null) {
            phones = recoverDroppedUmlaut(lower);
        }
        if (phones == null) {
            phones = TinyVocaMorphology.derive(lower, this::known, this::compoundPart);
        }
        if (phones == null && lower.contains("'")) {
            if (lower.endsWith("'s") && lower.length() > 2) {
                String stem = lower.substring(0, lower.length() - 2);
                List<TinyVocaSymbols.Phone> base = known(stem);
                if (base == null || base.isEmpty()) {
                    base = TinyVocaMorphology.derive(stem, this::known, this::compoundPart);
                }
                if (base != null) {
                    List<TinyVocaSymbols.Phone> joined = new ArrayList<>(base);
                    joined.add(new TinyVocaSymbols.Phone("s", 0));
                    phones = joined;
                }
            }
        }
        if (phones == null && unknownWordG2p != null) {
            phones = unknownWordG2p.predict(lower);
        }
        if (phones == null || phones.isEmpty()) {
            phones = spell(lower);
        }
        phones = TinyVocaSymbols.settleStress(phones);
        cache.put(lower, phones);
        return new ArrayList<>(phones);
    }

    private List<TinyVocaSymbols.Piece> pieces(String text) {
        List<TinyVocaSymbols.Piece> out = new ArrayList<>();
        for (TinyVocaNormalizer.Clause clause : normalizer.clauses(text)) {
            if (clause.punctuation) {
                out.add(TinyVocaSymbols.Piece.ofPunctuation(clause.symbol));
                continue;
            }
            List<Unit> units = new ArrayList<>();
            int tokenIndex = 0;
            for (TinyVocaNormalizer.Token token : clause.tokens) {
                String kind = token.kind;
                String rawToken = token.value;
                String tok = rawToken.toLowerCase(Locale.ROOT);
                if (kind.equals("spell") && !overrides.containsKey(tok) && !exceptions.containsKey(tok)) {
                    List<TinyVocaSymbols.Phone> phones = spell(tok);
                    if (!phones.isEmpty()) {
                        units.add(new Unit(Collections.singletonList(tok), phones, "content", null, true));
                    }
                } else {
                    if (tokenIndex > 0 && caseLexicon.containsKey(rawToken) && !overrides.containsKey(tok)) {
                        List<TinyVocaSymbols.Phone> phones = TinyVocaSymbols.settleStress(caseLexicon.get(rawToken));
                        units.add(new Unit(Collections.singletonList(tok), phones, "content", null, false));
                    } else if (overrides.containsKey(tok) || exceptions.containsKey(tok)) {
                        units.add(new Unit(Collections.singletonList(tok), word(tok), "content", null, true));
                    } else if (functions.containsKey(tok)) {
                        FunctionEntry entry = functions.get(tok);
                        units.add(new Unit(Collections.singletonList(tok), entry.form,
                                entry.stressClass, entry.finalForm, false));
                    } else {
                        List<TinyVocaSymbols.Phone> phones = word(tok);
                        if (!phones.isEmpty()) {
                            units.add(new Unit(Collections.singletonList(tok), phones, "content", null, false));
                        }
                    }
                }
                tokenIndex++;
            }
            List<List<TinyVocaSymbols.Phone>> spoken = sentenceGroups(sentenceApply(units));
            if (!spoken.isEmpty()) {
                out.add(TinyVocaSymbols.Piece.ofWords(spoken));
            }
        }
        return out;
    }

    private static List<Unit> sentenceApply(List<Unit> units) {
        if (units.isEmpty()) {
            return new ArrayList<>();
        }
        List<Unit> out = new ArrayList<>(units);
        int lastIndex = out.size() - 1;
        for (int i = 0; i < out.size(); i++) {
            Unit unit = out.get(i);
            if (unit.keepStress) {
                continue;
            }
            if (i == lastIndex && "uf".equals(unit.stressClass) && unit.finalPhones != null) {
                unit.phones = unit.finalPhones;
            }
        }
        return out;
    }

    private static List<List<TinyVocaSymbols.Phone>> sentenceGroups(List<Unit> units) {
        List<List<TinyVocaSymbols.Phone>> out = new ArrayList<>();
        for (Unit unit : units) {
            if (unit.attach && !out.isEmpty()) {
                List<TinyVocaSymbols.Phone> merged = new ArrayList<>(out.get(out.size() - 1));
                merged.addAll(unit.phones);
                out.set(out.size() - 1, merged);
            } else {
                out.add(new ArrayList<>(unit.phones));
            }
        }
        List<List<TinyVocaSymbols.Phone>> filtered = new ArrayList<>();
        for (List<TinyVocaSymbols.Phone> group : out) {
            if (!group.isEmpty()) {
                filtered.add(group);
            }
        }
        return filtered;
    }

    public synchronized TinyVocaSymbols.Phonemized phonemize(String text) {
        return TinyVocaSymbols.tokenize(pieces(text));
    }

    @Override
    public synchronized void close() throws IOException {
        cache.clear();
        lexicon.close();
    }

    private static List<String[]> rows(File file) throws IOException {
        List<String[]> out = new ArrayList<>();
        for (String line : readLines(file)) {
            line = pyStrip(line);
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] rawColumns = COLUMNS.split(line);
            String[] columns = new String[rawColumns.length];
            for (int i = 0; i < rawColumns.length; i++) {
                columns[i] = pyStrip(rawColumns[i]);
            }
            out.add(columns);
        }
        return out;
    }

    private static List<String> readLines(File file) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    private static List<String> pySplitWhitespace(String value) {
        List<String> out = new ArrayList<>();
        String stripped = pyStrip(value);
        if (stripped.isEmpty()) {
            return out;
        }
        for (String part : stripped.split("\\s+")) {
            if (!part.isEmpty()) {
                out.add(part);
            }
        }
        return out;
    }

    private static String pyStrip(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isPySpace(value.charAt(start))) {
            start++;
        }
        while (end > start && isPySpace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isPySpace(char ch) {
        return Character.isWhitespace(ch) || Character.isSpaceChar(ch);
    }
}
