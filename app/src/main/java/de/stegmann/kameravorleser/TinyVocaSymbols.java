package de.stegmann.kameravorleser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TinyVocaSymbols {
    public static final String PAD = "<pad>";
    public static final String BOS = "<bos>";
    public static final String EOS = "<eos>";
    public static final String SP = "<sp>";
    public static final String UNK = "<unk>";

    public static final String[] SPECIALS = {PAD, BOS, EOS, SP, UNK};

    public static final String[] PUNCTUATION = {
            ",", ".", "?", "!", ";", ":", "\"", "'", "(", ")", "—", "…"
    };

    public static final String[] CONSONANTS = {
            "p", "b", "t", "d", "k", "ɡ",
            "f", "v", "s", "z", "ʃ", "ʒ", "ç", "x", "h",
            "pf", "ts", "tʃ", "dʒ",
            "m", "n", "ŋ",
            "l", "ʁ", "j", "w"
    };

    public static final String[] VOWELS = {
            "a", "ɛ", "ɪ", "ɔ", "ʊ", "ʏ", "œ",
            "aː", "eː", "ɛː", "iː", "oː", "uː", "yː", "øː",
            "e", "i", "o", "u", "y", "ø",
            "ə", "ɐ",
            "aɪ", "aʊ", "ɔɪ",
            "ɑ̃", "ɛ̃", "ɔ̃", "œ̃"
    };

    public static final String[] PHONES = concatenate(CONSONANTS, VOWELS);
    public static final String[] SYMBOLS = concatenate(SPECIALS, PUNCTUATION, PHONES);

    public static final Set<String> PHONE_SET = setOf(PHONES);
    public static final Set<String> VOWEL_SET = setOf(VOWELS);
    public static final Set<String> PUNCTUATION_SET = setOf(PUNCTUATION);
    public static final Set<String> VOICELESS_SET = setOf(
            "p", "t", "k", "f", "s", "ʃ", "ç", "x", "h", "pf", "ts", "tʃ"
    );

    private static final Map<String, Integer> SYMBOL_TO_ID = new HashMap<>();

    static {
        for (int i = 0; i < SYMBOLS.length; i++) {
            SYMBOL_TO_ID.put(SYMBOLS[i], i);
        }
    }

    private TinyVocaSymbols() {
    }

    public static int symbolId(String symbol) {
        Integer id = SYMBOL_TO_ID.get(symbol);
        if (id == null) {
            throw new IllegalArgumentException("unknown symbol: " + symbol);
        }
        return id;
    }

    private static String[] concatenate(String[]... parts) {
        int size = 0;
        for (String[] part : parts) {
            size += part.length;
        }
        String[] out = new String[size];
        int offset = 0;
        for (String[] part : parts) {
            System.arraycopy(part, 0, out, offset, part.length);
            offset += part.length;
        }
        return out;
    }

    private static Set<String> setOf(String... values) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));
    }

    public static final class Phone {
        public final String phone;
        public final int stress;

        public Phone(String phone, int stress) {
            this.phone = phone;
            this.stress = stress;
        }

        public static Phone of(String phone, int stress) {
            return new Phone(phone, stress);
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Phone)) {
                return false;
            }
            Phone that = (Phone) other;
            return stress == that.stress && phone.equals(that.phone);
        }

        @Override
        public int hashCode() {
            return 31 * phone.hashCode() + stress;
        }

        @Override
        public String toString() {
            return (stress == 1 ? "ˈ" : stress == 2 ? "ˌ" : "") + phone;
        }
    }

    public static final class Phonemized {
        public final String[] symbols;
        public final long[] ids;
        public final long[] stress;
        public final String[] unknown;

        public Phonemized(String[] symbols, long[] ids, long[] stress, String[] unknown) {
            this.symbols = symbols;
            this.ids = ids;
            this.stress = stress;
            this.unknown = unknown;
        }

        public int length() {
            return ids.length;
        }

        @Override
        public String toString() {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < symbols.length; i++) {
                if (i > 0) {
                    out.append(' ');
                }
                if (i < stress.length) {
                    if (stress[i] == 1) {
                        out.append('ˈ');
                    } else if (stress[i] == 2) {
                        out.append('ˌ');
                    }
                }
                out.append(symbols[i]);
            }
            return out.toString();
        }
    }

    public static final class Piece {
        public final boolean punctuation;
        public final String punctuationSymbol;
        public final List<List<Phone>> words;

        public Piece(String punctuationSymbol) {
            this.punctuation = true;
            this.punctuationSymbol = punctuationSymbol;
            this.words = Collections.emptyList();
        }

        public Piece(List<List<Phone>> words) {
            this.punctuation = false;
            this.punctuationSymbol = null;
            this.words = words;
        }

        public static Piece ofPunctuation(String punctuationSymbol) {
            return new Piece(punctuationSymbol);
        }

        public static Piece ofWords(List<List<Phone>> words) {
            return new Piece(words);
        }
    }

    public static List<Phone> parseSpaceSeparated(String text) {
        List<Phone> phones = new ArrayList<>();
        if (text == null) {
            return phones;
        }
        String stripped = text.trim();
        if (stripped.isEmpty()) {
            return phones;
        }
        for (String unit : stripped.split("\\s+")) {
            if (unit.isEmpty()) {
                continue;
            }
            int stress = 0;
            char first = unit.charAt(0);
            if (first == 'ˈ') {
                stress = 1;
            } else if (first == 'ˌ') {
                stress = 2;
            }
            String phone = stress == 0 ? unit : unit.substring(1);
            if (!PHONE_SET.contains(phone)) {
                throw new IllegalArgumentException("'" + phone + "' is not a phone of the German inventory");
            }
            if (stress != 0 && !VOWEL_SET.contains(phone)) {
                throw new IllegalArgumentException("stress mark on the consonant '" + phone + "'");
            }
            phones.add(new Phone(phone, stress));
        }
        return phones;
    }

    public static List<Phone> settleStress(List<Phone> phones) {
        List<Phone> out = new ArrayList<>(phones.size());
        for (Phone phone : phones) {
            int stress = VOWEL_SET.contains(phone.phone) ? phone.stress : 0;
            out.add(new Phone(phone.phone, stress));
        }
        boolean seenPrimary = false;
        for (int i = 0; i < out.size(); i++) {
            Phone phone = out.get(i);
            if (phone.stress == 1) {
                if (seenPrimary) {
                    out.set(i, new Phone(phone.phone, 2));
                } else {
                    seenPrimary = true;
                }
            }
        }
        return out;
    }

    public static Phonemized tokenize(List<Piece> pieces) {
        List<String> symbols = new ArrayList<>();
        List<Integer> stress = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        symbols.add(BOS);
        stress.add(0);
        for (Piece piece : pieces) {
            if (piece.punctuation) {
                if (!symbols.get(symbols.size() - 1).equals(piece.punctuationSymbol)) {
                    symbols.add(piece.punctuationSymbol);
                    stress.add(0);
                }
                continue;
            }
            for (List<Phone> word : piece.words) {
                String previous = symbols.get(symbols.size() - 1);
                if (PHONE_SET.contains(previous) || UNK.equals(previous)) {
                    symbols.add(SP);
                    stress.add(0);
                }
                for (Phone phone : word) {
                    if (PHONE_SET.contains(phone.phone)) {
                        symbols.add(phone.phone);
                        stress.add(phone.stress);
                    } else {
                        unknown.add(phone.phone);
                        symbols.add(UNK);
                        stress.add(0);
                    }
                }
            }
        }
        symbols.add(EOS);
        stress.add(0);
        boolean pronounceable = false;
        for (String symbol : symbols) {
            if (PHONE_SET.contains(symbol) || UNK.equals(symbol)) {
                pronounceable = true;
                break;
            }
        }
        if (!pronounceable) {
            throw new NothingToPronounceException("the text has nothing to pronounce");
        }
        String[] symbolArray = symbols.toArray(new String[0]);
        long[] ids = new long[symbolArray.length];
        long[] stressArray = new long[stress.size()];
        for (int i = 0; i < symbolArray.length; i++) {
            ids[i] = symbolId(symbolArray[i]);
            stressArray[i] = stress.get(i);
        }
        return new Phonemized(symbolArray, ids, stressArray, unknown.toArray(new String[0]));
    }

    public static final class NothingToPronounceException extends IllegalArgumentException {
        public NothingToPronounceException(String message) {
            super(message);
        }
    }
}
