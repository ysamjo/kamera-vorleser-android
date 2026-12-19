package de.stegmann.kameravorleser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TinyVocaNormalizer {
    private static final String WB_START = "(?<![\\p{L}\\p{N}_])";
    private static final String WB_END = "(?![\\p{L}\\p{N}_])";

    private static final int CI = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final String[] MONTHS = {
            "Januar", "Februar", "März", "April", "Mai", "Juni",
            "Juli", "August", "September", "Oktober", "November", "Dezember"
    };
    private static final Map<String, String> MONTH_MAP = buildMonthMap();
    private static final String MONTH_RE = buildMonthRegex();

    private static final String[] ONES = {
            "null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun",
            "zehn", "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn",
            "achtzehn", "neunzehn"
    };
    private static final String[] TENS = {
            "", "", "zwanzig", "dreißig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig"
    };

    private static final Map<Integer, String> ORDINAL_IRREGULAR = buildOrdinalIrregular();

    private static final Set<String> DATIVE_PREP = new HashSet<>(Arrays.asList(
            "am", "zum", "vom", "im", "beim", "seit", "ab", "den", "dem", "des",
            "einem", "einen", "eines"
    ));
    private static final Set<String> WEAK_ART = new HashSet<>(Arrays.asList(
            "der", "die", "das", "eine", "dieser", "diese", "dieses",
            "jeder", "jede", "jedes", "mein", "meine", "sein", "seine", "ihr", "ihre"
    ));

    private static final Pattern COLUMNS = Pattern.compile("\\t+| {2,}");
    private static final Pattern DE_WORD = Pattern.compile("[A-Za-zÄÖÜäöüß]+(?:['-][A-Za-zÄÖÜäöüß]+)*");
    private static final Pattern BRACKET_TAG = Pattern.compile("<[^>]{1,40}>");
    private static final Pattern ELLIPSIS = Pattern.compile("\\.{3,}");
    private static final Pattern DASHES = Pattern.compile("\\s*[-—]{2,}\\s*");
    private static final Pattern HYPHEN_DASH = Pattern.compile("\\s+-\\s+");
    private static final Pattern URL_SCHEME = Pattern.compile("https?://(?:www\\.)?", CI);
    private static final Pattern WWW = Pattern.compile(WB_START + "www\\.", CI);
    private static final Pattern NUMERIC_DATE = Pattern.compile(
            "(" + WB_START + "(?:am|zum|vom|im|seit|ab|den|dem)\\s+)?"
                    + "([1-3]?\\d)\\.([01]?\\d)\\.(\\d{4})" + WB_END, CI);
    private static final Pattern NAMED_DATE = Pattern.compile(
            "(" + WB_START + "(?:am|zum|vom|im|seit|ab|den|dem|der|die|das)\\s+)?"
                    + "([1-3]?\\d)\\.\\s*(" + MONTH_RE + ")\\.?"
                    + "(?:\\s+((?:1\\d|20)\\d{2}))?" + WB_END, CI);
    private static final Pattern TIME_WITH_UHR = Pattern.compile(
            WB_START + "([0-2]?\\d)[:.]([0-5]\\d)\\s*Uhr" + WB_END);
    private static final Pattern TIME = Pattern.compile(
            WB_START + "([0-2]?\\d):([0-5]\\d)" + WB_END + "(?!:)");
    private static final Pattern CURRENCY_AFTER = Pattern.compile(
            "(\\d{1,3}(?:\\.\\d{3})+|\\d+)(?:,(\\d{1,2}))?\\s*"
                    + "(€|\\$|£|¥|" + WB_START + "(?:EUR|USD|GBP|CHF|JPY)" + WB_END + ")");
    private static final Pattern CURRENCY_BEFORE = Pattern.compile(
            "(€|\\$|£|¥)\\s*(\\d{1,3}(?:\\.\\d{3})+|\\d+)"
                    + "(?:,(\\d{1,2}))?" + WB_END);
    private static final Pattern PERCENT = Pattern.compile(
            "(-)?(\\d{1,3}(?:\\.\\d{3})+|\\d+)(?:,(\\d+))?\\s*%");
    private static final Pattern ABBR = Pattern.compile(
            WB_START + "([A-Za-zÄÖÜäöüß]{2,5})\\.(?=\\s+[A-Za-zÄÖÜäöüß0-9]|\\s*[,;:!?\\)]|$)");
    private static final Pattern NUMBER_RANGE = Pattern.compile(
            WB_START + "(\\d{1,4})\\s*[-—]\\s*(\\d{1,4})" + WB_END);
    private static final Pattern ORDINAL = Pattern.compile(
            "(" + WB_START + "(?:am|zum|vom|im|seit|ab|den|dem|des|der|die|das|"
                    + "einem|einen|eine|ein)\\s+)?(\\d{1,3})\\.(?=\\s+[A-Za-zÄÖÜäöüß])", CI);
    private static final Pattern YEARS = Pattern.compile(
            WB_START + "(Jahr|Jahre|Jahren|seit|bis|ab|um|zwischen|nach|vor|Ende|Anfang|Mitte)"
                    + "\\s+((?:1[1-9]|20)\\d{2})" + WB_END, CI);
    private static final Pattern THOUSANDS = Pattern.compile(
            WB_START + "\\d{1,3}(?:\\.\\d{3})+" + WB_END);
    private static final Pattern DECIMAL = Pattern.compile(
            "(?<![\\p{L}\\p{N}_.])(-)?(\\d{1,3}(?:\\.\\d{3})+|\\d+),(\\d+)" + WB_END);
    private static final Pattern INTEGER = Pattern.compile(
            "(?<![\\p{L}\\p{N}_])(-)?(\\d+)" + WB_END);
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private static final Map<String, String[]> CURRENCY = buildCurrency();
    private static final Set<String> INITIALISMS = buildInitialisms();
    private static final Map<String, String> SYMBOL_WORDS = buildSymbolWords();
    private static final List<Object[]> MULTI_ABBR = buildMultiAbbr();

    private final Predicate<String> isWord;
    private final Map<String, String[]> abbreviations = new LinkedHashMap<>();
    private final Map<String, String[]> units = new LinkedHashMap<>();
    private final Map<String, String[]> exactUnits = new LinkedHashMap<>();
    private final Map<String, String> endings = new LinkedHashMap<>();
    private final Map<String, String> chat = new LinkedHashMap<>();
    private final Pattern domainPattern;
    private final Pattern unitPattern;

    public TinyVocaNormalizer(File dataDir, Predicate<String> isWord) throws IOException {
        this.isWord = isWord;
        for (String[] columns : rows(new File(dataDir, "abbreviations.txt"))) {
            if (columns.length != 3) {
                throw new IllegalArgumentException("invalid abbreviations.txt row");
            }
            abbreviations.put(columns[0].toLowerCase(Locale.ROOT), new String[]{columns[1], columns[2]});
        }
        for (String[] columns : rows(new File(dataDir, "units.txt"))) {
            if (columns.length < 3) {
                throw new IllegalArgumentException("invalid units.txt row");
            }
            String[] entry = {columns[1], columns[2]};
            if (columns.length >= 4 && columns[3].equals("exact")) {
                exactUnits.put(columns[0], entry);
            } else {
                units.put(columns[0].toLowerCase(Locale.ROOT), entry);
            }
        }
        for (String[] columns : rows(new File(dataDir, "endings.txt"))) {
            endings.put(columns[0], columns.length > 1 ? columns[1] : "");
        }
        for (String[] columns : rows(new File(dataDir, "chat.txt"))) {
            chat.put(columns[0], columns.length > 1 ? columns[1] : "");
        }

        List<String> endingKeys = new ArrayList<>(endings.keySet());
        endingKeys.sort((left, right) -> Integer.compare(right.length(), left.length()));
        StringBuilder endingAlternation = new StringBuilder();
        for (int i = 0; i < endingKeys.size(); i++) {
            if (i > 0) {
                endingAlternation.append('|');
            }
            endingAlternation.append(Pattern.quote(endingKeys.get(i)));
        }
        domainPattern = Pattern.compile(
                WB_START + "([A-Za-zÄÖÜäöüß0-9_-]+)\\.(" + endingAlternation + ")" + WB_END, CI);

        Set<String> allUnits = new LinkedHashSet<>(units.keySet());
        allUnits.addAll(exactUnits.keySet());
        List<String> unitKeys = new ArrayList<>(allUnits);
        unitKeys.sort((left, right) -> Integer.compare(right.length(), left.length()));
        StringBuilder unitAlternation = new StringBuilder();
        for (int i = 0; i < unitKeys.size(); i++) {
            if (i > 0) {
                unitAlternation.append('|');
            }
            unitAlternation.append(Pattern.quote(unitKeys.get(i)));
        }
        unitPattern = Pattern.compile(
                "(-)?(\\d{1,3}(?:\\.\\d{3})+|\\d+)(?:,(\\d+))?\\s*"
                        + "(" + unitAlternation + ")(?![A-Za-zÄÖÜäöüß0-9/])", CI);
    }

    public String normalize(String text) {
        if (text == null) {
            text = "";
        }
        text = Normalizer.normalize(text, Normalizer.Form.NFC);
        text = translateQuotes(text);
        text = replaceLiteral(BRACKET_TAG, text, " ");
        text = replaceLiteral(ELLIPSIS, text, "…");
        text = replaceLiteral(DASHES, text, " — ");
        text = replaceLiteral(HYPHEN_DASH, text, " — ");

        for (Object[] entry : MULTI_ABBR) {
            Pattern pattern = (Pattern) entry[0];
            String replacement = (String) entry[1];
            text = replaceLiteral(pattern, text, replacement);
        }

        text = replaceLiteral(URL_SCHEME, text, "");
        text = replaceLiteral(WWW, text, "w w w punkt ");
        text = replace(domainPattern, text, this::replaceDomain);

        text = replace(NUMERIC_DATE, text, this::replaceNumericDate);
        text = replace(NAMED_DATE, text, this::replaceNamedDate);

        text = replace(TIME_WITH_UHR, text, this::replaceTime);
        text = replace(TIME, text, this::replaceTime);

        text = replace(CURRENCY_AFTER, text, this::replaceCurrencyAfter);
        text = replace(CURRENCY_BEFORE, text, this::replaceCurrencyBefore);

        text = replaceLiteral(Pattern.compile("(?<!\\d)1/2(?!\\d)"), text, "ein halb");
        text = replaceLiteral(Pattern.compile("(?<!\\d)1/3(?!\\d)"), text, "ein drittel");
        text = replaceLiteral(Pattern.compile("(?<!\\d)2/3(?!\\d)"), text, "zwei drittel");
        text = replaceLiteral(Pattern.compile("(?<!\\d)1/4(?!\\d)"), text, "ein viertel");
        text = replaceLiteral(Pattern.compile("(?<!\\d)3/4(?!\\d)"), text, "drei viertel");

        text = replace(PERCENT, text, this::replacePercent);
        text = replace(unitPattern, text, this::replaceUnit);
        text = replace(ABBR, text, this::replaceAbbr);

        text = replace(NUMBER_RANGE, text, this::replaceNumberRange);
        text = replace(ORDINAL, text, this::replaceOrdinal);
        text = replace(YEARS, text, this::replaceYears);
        text = replace(DECIMAL, text, this::replaceDecimal);
        text = replace(THOUSANDS, text, this::replaceThousands);
        text = replace(INTEGER, text, this::replaceInteger);

        for (Map.Entry<String, String> entry : SYMBOL_WORDS.entrySet()) {
            if (text.contains(entry.getKey())) {
                text = text.replace(entry.getKey(), " " + entry.getValue() + " ");
            }
        }
        text = replaceLiteral(WHITESPACE, text, " ");
        return pyStrip(text);
    }

    public List<Clause> clauses(String text) {
        String normalized = normalize(text);
        List<Clause> result = new ArrayList<>();
        List<Token> tokens = new ArrayList<>();
        int index = 0;
        int length = normalized.length();
        Matcher wordMatcher = DE_WORD.matcher(normalized);
        while (index < length) {
            char ch = normalized.charAt(index);
            if (isPySpace(ch)) {
                index++;
                continue;
            }
            if (TinyVocaSymbols.PUNCTUATION_SET.contains(String.valueOf(ch))) {
                boolean apostropheInsideWord = ch == '\'' && index > 0 && index + 1 < length
                        && isPyAlpha(normalized.charAt(index - 1))
                        && isPyAlpha(normalized.charAt(index + 1));
                if (!apostropheInsideWord) {
                    if (!tokens.isEmpty()) {
                        result.add(Clause.ofTokens(tokens));
                        tokens = new ArrayList<>();
                    }
                    result.add(Clause.ofPunctuation(String.valueOf(ch)));
                    index++;
                    continue;
                }
            }
            wordMatcher.region(index, length);
            if (wordMatcher.lookingAt()) {
                String rawWord = wordMatcher.group();
                index = wordMatcher.end();
                tokens.addAll(classify(rawWord));
                continue;
            }
            index++;
        }
        if (!tokens.isEmpty()) {
            result.add(Clause.ofTokens(tokens));
        }
        return result;
    }

    private List<Token> classify(String rawWord) {
        if (rawWord.indexOf('-') >= 0) {
            String low = rawWord.toLowerCase(Locale.ROOT);
            if (isWord.test(low)) {
                return Collections.singletonList(new Token("word", low));
            }
            List<Token> out = new ArrayList<>();
            for (String part : rawWord.split("-", -1)) {
                if (!part.isEmpty()) {
                    out.addAll(classify(part));
                }
            }
            return out;
        }
        String low = rawWord.toLowerCase(Locale.ROOT);
        if (chat.containsKey(low)) {
            String value = chat.get(low);
            if (value.startsWith("*")) {
                return Collections.singletonList(new Token("spell", value.substring(1).toLowerCase(Locale.ROOT)));
            }
            List<Token> out = new ArrayList<>();
            for (String word : pySplitWhitespace(value)) {
                out.add(new Token("word", word.toLowerCase(Locale.ROOT)));
            }
            return out;
        }
        if (isPyUpper(rawWord) && rawWord.length() >= 2) {
            if (INITIALISMS.contains(rawWord)) {
                return Collections.singletonList(new Token("spell", low));
            }
            if (rawWord.length() <= 5 && !isWord.test(low)) {
                return Collections.singletonList(new Token("spell", low));
            }
        }
        if (rawWord.length() == 1 && isPyAlpha(rawWord.charAt(0))) {
            return Collections.singletonList(new Token("spell", low));
        }
        if (rawWord.length() >= 2 && rawWord.length() <= 4 && !containsVowel(low) && !isWord.test(low)) {
            return Collections.singletonList(new Token("spell", low));
        }
        return Collections.singletonList(new Token("word", rawWord));
    }

    private static boolean containsVowel(String lower) {
        for (int i = 0; i < lower.length(); i++) {
            if ("aeiouyäöü".indexOf(lower.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPyUpper(String value) {
        boolean hasCased = false;
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            i += Character.charCount(codePoint);
            if (Character.isUpperCase(codePoint) || Character.isTitleCase(codePoint)) {
                hasCased = true;
            } else if (Character.isLowerCase(codePoint)) {
                return false;
            }
        }
        return hasCased;
    }

    private static boolean isPyAlpha(char ch) {
        return Character.isLetter(ch);
    }

    private static boolean isPySpace(char ch) {
        return Character.isWhitespace(ch) || Character.isSpaceChar(ch);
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

    private static String translateQuotes(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '‘':
                case '’':
                case '‚':
                case '‛':
                case '`':
                case '´':
                    out.append('\'');
                    break;
                case '“':
                case '”':
                case '„':
                case '‟':
                case '«':
                case '»':
                    out.append('"');
                    break;
                case '–':
                case '―':
                    out.append('—');
                    break;
                case '[':
                case '{':
                    out.append('(');
                    break;
                case ']':
                case '}':
                    out.append(')');
                    break;
                case '\u00a0':
                case '\u202f':
                case '\u2009':
                    out.append(' ');
                    break;
                case '\u00ad':
                    break;
                default:
                    out.append(ch);
                    break;
            }
        }
        return out.toString();
    }

    private static String replaceLiteral(Pattern pattern, String input, String replacement) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.find()) {
            return input;
        }
        StringBuffer out = new StringBuffer();
        String quoted = Matcher.quoteReplacement(replacement);
        do {
            matcher.appendReplacement(out, quoted);
        } while (matcher.find());
        matcher.appendTail(out);
        return out.toString();
    }

    private static String replace(Pattern pattern, String input, Function<Matcher, String> replacer) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.find()) {
            return input;
        }
        StringBuffer out = new StringBuffer();
        do {
            String replacement = replacer.apply(matcher);
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement == null ? "" : replacement));
        } while (matcher.find());
        matcher.appendTail(out);
        return out.toString();
    }

    private String replaceDomain(Matcher matcher) {
        String host = matcher.group(1);
        String extension = matcher.group(2).toLowerCase(Locale.ROOT);
        String mode = endings.getOrDefault(extension, "letters");
        String extensionSpoken;
        if ("letters".equals(mode)) {
            String upper = extension.toUpperCase(Locale.ROOT);
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < upper.length(); i++) {
                if (i > 0) {
                    joined.append(' ');
                }
                joined.append(upper.charAt(i));
            }
            extensionSpoken = joined.toString();
        } else {
            extensionSpoken = extension;
        }
        return host + " punkt " + extensionSpoken;
    }

    private String replaceNumericDate(Matcher matcher) {
        String pre = matcher.group(1);
        if (pre == null) {
            pre = "";
        }
        int day = Integer.parseInt(matcher.group(2));
        int month = Integer.parseInt(matcher.group(3));
        int year = Integer.parseInt(matcher.group(4));
        if (!(day >= 1 && day <= 31 && month >= 1 && month <= 12)) {
            return matcher.group(0);
        }
        String ending = DATIVE_PREP.contains(pyStrip(pre).toLowerCase(Locale.ROOT)) ? "en" : "er";
        return pre + ordinalWord(day, ending) + " " + MONTHS[month - 1] + " " + yearWords(year);
    }

    private String replaceNamedDate(Matcher matcher) {
        String pre = matcher.group(1);
        if (pre == null) {
            pre = "";
        }
        int day = Integer.parseInt(matcher.group(2));
        if (!(day >= 1 && day <= 31)) {
            return matcher.group(0);
        }
        String month = MONTH_MAP.get(matcher.group(3).toLowerCase(Locale.ROOT));
        String year = matcher.group(4);
        String preLower = pyStrip(pre).toLowerCase(Locale.ROOT);
        String ending = DATIVE_PREP.contains(preLower) ? "en" : (WEAK_ART.contains(preLower) ? "e" : "er");
        String tail = year != null ? " " + yearWords(Integer.parseInt(year)) : "";
        return pre + ordinalWord(day, ending) + " " + month + tail;
    }

    private String replaceTime(Matcher matcher) {
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        if (hour > 24 || minute > 59) {
            return matcher.group(0);
        }
        String hourWord = hour == 1 ? "ein" : cardinal(hour, false, false);
        if (minute == 0) {
            return hourWord + " Uhr";
        }
        return hourWord + " Uhr " + cardinal(minute, false, false);
    }

    private String replaceCurrencyAfter(Matcher matcher) {
        return replaceCurrency(matcher, matcher.group(3), matcher.group(1), matcher.group(2));
    }

    private String replaceCurrencyBefore(Matcher matcher) {
        return replaceCurrency(matcher, matcher.group(1), matcher.group(2), matcher.group(3));
    }

    private String replaceCurrency(Matcher matcher, String currency, String num, String cents) {
        String[] info = CURRENCY.get(currency);
        if (info == null) {
            info = CURRENCY.get(currency.toUpperCase(Locale.ROOT));
        }
        if (info == null) {
            return matcher.group(0);
        }
        String singular = info[0];
        String plural = info[1];
        long value = parseUnsignedOrNegativeOne(num.replace(".", ""));
        if (value < 0L) {
            return speakDigits(num.replace(".", "")) + " " + plural;
        }
        String main = cardinal(value, false, true) + " " + (value == 1L ? singular : plural);
        if (cents != null) {
            int centsValue = cents.length() == 1
                    ? Integer.parseInt(cents + "0")
                    : Integer.parseInt(cents);
            if (centsValue > 0) {
                return main + " " + cardinal(centsValue, false, false);
            }
        }
        return main;
    }

    private String replacePercent(Matcher matcher) {
        String negative = matcher.group(1) != null ? "minus " : "";
        String number = matcher.group(2);
        String fraction = matcher.group(3);
        if (fraction != null) {
            return negative + decimalWords(number.replace(".", ""), fraction) + " Prozent";
        }
        return negative + cardinalDigits(number.replace(".", ""), false, true) + " Prozent";
    }

    private String replaceUnit(Matcher matcher) {
        String rawUnit = matcher.group(4);
        String[] entry = exactUnits.get(rawUnit);
        if (entry == null) {
            entry = units.get(rawUnit.toLowerCase(Locale.ROOT));
        }
        if (entry == null) {
            return matcher.group(0);
        }
        String singular = entry[0];
        String plural = entry[1];
        String negative = matcher.group(1) != null ? "minus " : "";
        String number = matcher.group(2);
        String fraction = matcher.group(3);
        if (fraction != null) {
            return negative + decimalWords(number.replace(".", ""), fraction) + " " + plural;
        }
        long value = parseUnsignedOrNegativeOne(number.replace(".", ""));
        boolean feminine = singular.equals("Minute") || singular.equals("Stunde")
                || singular.equals("Sekunde") || singular.equals("Millisekunde")
                || singular.equals("Kilowattstunde");
        if (value < 0L) {
            return negative + speakDigits(number.replace(".", "")) + " " + plural;
        }
        return negative + cardinal(value, feminine, true) + " " + (value == 1L ? singular : plural);
    }

    private String replaceAbbr(Matcher matcher) {
        String raw = matcher.group(1);
        String[] entry = abbreviations.get(raw.toLowerCase(Locale.ROOT));
        if (entry == null) {
            return matcher.group(0);
        }
        return entry[1];
    }

    private String replaceNumberRange(Matcher matcher) {
        int start = Integer.parseInt(matcher.group(1));
        int end = Integer.parseInt(matcher.group(2));
        return speakNumberOrYear(start) + " bis " + speakNumberOrYear(end);
    }

    private String replaceOrdinal(Matcher matcher) {
        String pre = matcher.group(1);
        if (pre == null) {
            pre = "";
        }
        int number = Integer.parseInt(matcher.group(2));
        if (number == 0 || number > 999) {
            return matcher.group(0);
        }
        String preLower = pyStrip(pre).toLowerCase(Locale.ROOT);
        String ending;
        if (DATIVE_PREP.contains(preLower)) {
            ending = "en";
        } else if (WEAK_ART.contains(preLower)) {
            ending = "e";
        } else {
            ending = "er";
        }
        return pre + ordinalWord(number, ending);
    }

    private String replaceYears(Matcher matcher) {
        return matcher.group(1) + " " + yearWords(Integer.parseInt(matcher.group(2)));
    }

    private String replaceThousands(Matcher matcher) {
        return cardinalDigits(matcher.group(0).replace(".", ""), false, false);
    }

    private String replaceDecimal(Matcher matcher) {
        String negative = matcher.group(1) != null ? "minus " : "";
        return negative + decimalWords(matcher.group(2).replace(".", ""), matcher.group(3));
    }

    private String replaceInteger(Matcher matcher) {
        String negative = matcher.group(1) != null ? "minus " : "";
        String raw = matcher.group(2);
        long value = parseUnsignedOrNegativeOne(raw);
        if (value < 0L) {
            return negative + speakDigits(raw);
        }
        return negative + speakStandaloneInt(value);
    }

    private static String speakNumberOrYear(int n) {
        if (n >= 1900 && n <= 2099) {
            return yearWords(n);
        }
        return cardinal(n, false, false);
    }

    private static String speakStandaloneInt(long n) {
        if (n >= 1900L && n <= 1999L) {
            return yearWords((int) n);
        }
        return cardinal(n, false, false);
    }

    private static long parseUnsignedOrNegativeOne(String digits) {
        if (digits == null || digits.isEmpty() || digits.length() > 12) {
            return -1L;
        }
        try {
            long value = Long.parseLong(digits);
            return value >= 0L && value < 1_000_000_000_000L ? value : -1L;
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    private static String cardinalDigits(String digits, boolean feminine, boolean beforeNoun) {
        long value = parseUnsignedOrNegativeOne(digits);
        if (value < 0L) {
            return speakDigits(digits);
        }
        return cardinal(value, feminine, beforeNoun);
    }

    private static String speakDigits(String digits) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            char ch = digits.charAt(i);
            if (ch < '0' || ch > '9') continue;
            if (out.length() > 0) out.append(' ');
            out.append(ONES[ch - '0']);
        }
        return out.toString();
    }

    private static String cardinal(long n, boolean feminine, boolean beforeNoun) {
        if (n < 0L) {
            return "minus " + cardinal(-n, feminine, beforeNoun);
        }
        if (n == 0L) {
            return "null";
        }
        if (n == 1L) {
            if (feminine) {
                return "eine";
            }
            if (beforeNoun) {
                return "ein";
            }
            return "eins";
        }
        if (n < 20L) {
            return ONES[(int) n];
        }
        if (n < 100L) {
            int tens = (int) (n / 10L);
            int ones = (int) (n % 10L);
            if (ones == 0) {
                return TENS[tens];
            }
            String unit = ones == 1 ? "ein" : ONES[ones];
            return unit + "und" + TENS[tens];
        }
        if (n < 1000L) {
            int hundreds = (int) (n / 100L);
            long remainder = n % 100L;
            String head = hundreds == 1 ? "einhundert" : ONES[hundreds] + "hundert";
            if (remainder == 0L) {
                return head;
            }
            return head + cardinal(remainder, feminine, beforeNoun);
        }
        if (n < 1_000_000L) {
            long thousands = n / 1000L;
            long remainder = n % 1000L;
            String head = thousands == 1L
                    ? "eintausend"
                    : cardinal(thousands, false, true) + "tausend";
            if (remainder == 0L) {
                return head;
            }
            return head + cardinal(remainder, feminine, beforeNoun);
        }
        if (n < 1_000_000_000L) {
            long millions = n / 1_000_000L;
            long remainder = n % 1_000_000L;
            String head = millions == 1L
                    ? "eine Million"
                    : cardinal(millions, false, true) + " Millionen";
            if (remainder == 0L) {
                return head;
            }
            return head + " " + cardinal(remainder, feminine, beforeNoun);
        }
        if (n < 1_000_000_000_000L) {
            long billions = n / 1_000_000_000L;
            long remainder = n % 1_000_000_000L;
            String head = billions == 1L
                    ? "eine Milliarde"
                    : cardinal(billions, false, true) + " Milliarden";
            if (remainder == 0L) {
                return head;
            }
            return head + " " + cardinal(remainder, feminine, beforeNoun);
        }
        return speakDigits(Long.toString(n));
    }

    private static String yearWords(int n) {
        if (n >= 1100 && n <= 1999) {
            int century = n / 100;
            int remainder = n % 100;
            String head = cardinal(century, false, false) + "hundert";
            return remainder == 0 ? head : head + cardinal(remainder, false, false);
        }
        return cardinal(n, false, false);
    }

    private static String ordinalStem(int n) {
        String irregular = ORDINAL_IRREGULAR.get(n);
        if (irregular != null) {
            return irregular;
        }
        if (n >= 20 && n < 100) {
            return cardinal(n, false, false) + "st";
        }
        if (n >= 100) {
            int remainder = n % 100;
            if (remainder == 0) {
                return cardinal(n, false, false) + "st";
            }
            return cardinal(n - remainder, false, false) + ordinalStem(remainder);
        }
        return cardinal(n, false, false) + "t";
    }

    private static String ordinalWord(int n, String ending) {
        return ordinalStem(n) + ending;
    }

    private static String decimalWords(String integerPart, String fractionPart) {
        String lead = cardinalDigits(integerPart, false, false);
        String tail;
        if (fractionPart.length() <= 2 && !fractionPart.startsWith("0")) {
            tail = cardinal(Integer.parseInt(fractionPart), false, false);
        } else {
            tail = speakDigits(fractionPart);
        }
        return lead + " Komma " + tail;
    }

    private static List<String[]> rows(File file) throws IOException {
        List<String[]> out = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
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
        }
        return out;
    }

    private static Map<String, String> buildMonthMap() {
        Map<String, String> map = new LinkedHashMap<>();
        for (String month : MONTHS) {
            map.put(month.toLowerCase(Locale.ROOT), month);
        }
        map.put("jan", "Januar");
        map.put("feb", "Februar");
        map.put("mär", "März");
        map.put("apr", "April");
        map.put("jun", "Juni");
        map.put("jul", "Juli");
        map.put("aug", "August");
        map.put("sep", "September");
        map.put("sept", "September");
        map.put("okt", "Oktober");
        map.put("nov", "November");
        map.put("dez", "Dezember");
        return Collections.unmodifiableMap(map);
    }

    private static String buildMonthRegex() {
        List<String> keys = new ArrayList<>(MONTH_MAP.keySet());
        keys.sort((left, right) -> Integer.compare(right.length(), left.length()));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                out.append('|');
            }
            out.append(keys.get(i));
        }
        return out.toString();
    }

    private static Map<Integer, String> buildOrdinalIrregular() {
        Map<Integer, String> map = new HashMap<>();
        map.put(1, "erst");
        map.put(2, "zweit");
        map.put(3, "dritt");
        map.put(4, "viert");
        map.put(5, "fünft");
        map.put(6, "sechst");
        map.put(7, "siebt");
        map.put(8, "acht");
        map.put(9, "neunt");
        map.put(10, "zehnt");
        map.put(11, "elft");
        map.put(12, "zwölft");
        map.put(13, "dreizehnt");
        map.put(14, "vierzehnt");
        map.put(15, "fünfzehnt");
        map.put(16, "sechzehnt");
        map.put(17, "siebzehnt");
        map.put(18, "achtzehnt");
        map.put(19, "neunzehnt");
        return Collections.unmodifiableMap(map);
    }

    private static Map<String, String[]> buildCurrency() {
        Map<String, String[]> map = new HashMap<>();
        map.put("€", new String[]{"Euro", "Euro", "Cent", "Cent"});
        map.put("EUR", new String[]{"Euro", "Euro", "Cent", "Cent"});
        map.put("$", new String[]{"Dollar", "Dollar", "Cent", "Cent"});
        map.put("USD", new String[]{"Dollar", "Dollar", "Cent", "Cent"});
        map.put("£", new String[]{"Pfund", "Pfund", "Pence", "Pence"});
        map.put("GBP", new String[]{"Pfund", "Pfund", "Pence", "Pence"});
        map.put("CHF", new String[]{"Schweizer Franken", "Schweizer Franken", "Rappen", "Rappen"});
        map.put("¥", new String[]{"Yen", "Yen", "", ""});
        map.put("JPY", new String[]{"Yen", "Yen", "", ""});
        return Collections.unmodifiableMap(map);
    }

    private static Set<String> buildInitialisms() {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
                "ARD", "ZDF", "NDR", "WDR", "SWR", "MDR", "BR", "HR", "RBB", "SR", "ORF", "SRF",
                "SPD", "CDU", "CSU", "FDP", "AFD", "BSW", "EU", "USA", "UN", "UNO", "WHO", "EZB", "IWF",
                "BKA", "BND", "LKA", "BGH", "BGB", "STGB", "DSGVO", "GMBH", "AG", "KG", "OHG", "UG",
                "PKW", "LKW", "ICE", "DB", "ADAC", "TÜV", "DEKRA", "IHK", "DAX", "BIP", "MWST",
                "KI", "AI", "IT", "PC", "CPU", "GPU", "RAM", "SSD", "HDD", "USB", "HDMI", "PDF",
                "URL", "HTTP", "HTTPS", "HTML", "CSS", "API", "SDK", "CLI", "LLM", "NLP", "TTS", "ASR",
                "GPS", "SMS", "MMS", "PIN", "TAN", "IBAN", "BIC", "NFC", "QR", "LED", "LCD", "OLED",
                "TV", "HD", "UHD", "DVD", "CD", "LP", "DJ", "VIP", "FAQ", "DIY", "DNA", "RNA", "HIV",
                "CO2", "H2O", "SCP", "RPG", "FPS", "NPC", "PVP", "CEO", "CTO", "CFO", "COO", "PR", "HR",
                "NRW", "DDR", "BRD", "NS", "SS", "SA", "RAF", "CIA", "FBI", "NSA", "NASA", "ESA"
        )));
    }

    private static Map<String, String> buildSymbolWords() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("&", "und");
        map.put("+", "plus");
        map.put("=", "gleich");
        map.put("%", "Prozent");
        map.put("×", "mal");
        map.put("÷", "geteilt durch");
        map.put("±", "plus minus");
        map.put("©", "Copyright");
        map.put("§", "Paragraph");
        map.put("°", "Grad");
        map.put("≥", "größer gleich");
        map.put("≤", "kleiner gleich");
        map.put("≠", "ungleich");
        map.put("≈", "ungefähr");
        map.put("∞", "unendlich");
        map.put("€", "Euro");
        map.put("$", "Dollar");
        map.put("£", "Pfund");
        map.put("@", "ät");
        return Collections.unmodifiableMap(map);
    }

    private static List<Object[]> buildMultiAbbr() {
        List<Object[]> list = new ArrayList<>();
        list.add(new Object[]{Pattern.compile(WB_START + "z\\.\\s*B\\.", CI), "zum Beispiel"});
        list.add(new Object[]{Pattern.compile(WB_START + "d\\.\\s*h\\.", CI), "das heißt"});
        list.add(new Object[]{Pattern.compile(WB_START + "u\\.\\s*a\\.", CI), "unter anderem"});
        list.add(new Object[]{Pattern.compile(WB_START + "u\\.\\s*U\\.", CI), "unter Umständen"});
        list.add(new Object[]{Pattern.compile(WB_START + "u\\.\\s*v\\.\\s*m\\.", CI), "und vieles mehr"});
        list.add(new Object[]{Pattern.compile(WB_START + "i\\.\\s*d\\.\\s*R\\.", CI), "in der Regel"});
        list.add(new Object[]{Pattern.compile(WB_START + "m\\.\\s*E\\.", CI), "meines Erachtens"});
        list.add(new Object[]{Pattern.compile(WB_START + "o\\.\\s*ä\\.", CI), "oder ähnlich"});
        list.add(new Object[]{Pattern.compile(WB_START + "v\\.\\s*Chr\\.", CI), "vor Christus"});
        list.add(new Object[]{Pattern.compile(WB_START + "n\\.\\s*Chr\\.", CI), "nach Christus"});
        list.add(new Object[]{Pattern.compile(WB_START + "Chr\\.", CI), "Christus"});
        list.add(new Object[]{Pattern.compile(WB_START + "Co\\.", CI), "Co"});
        return Collections.unmodifiableList(list);
    }

    public static final class Token {
        public final String kind;
        public final String value;

        public Token(String kind, String value) {
            this.kind = kind;
            this.value = value;
        }
    }

    public static final class Clause {
        public final boolean punctuation;
        public final String symbol;
        public final List<Token> tokens;

        private Clause(boolean punctuation, String symbol, List<Token> tokens) {
            this.punctuation = punctuation;
            this.symbol = symbol;
            this.tokens = tokens;
        }

        public static Clause ofPunctuation(String symbol) {
            return new Clause(true, symbol, Collections.emptyList());
        }

        public static Clause ofTokens(List<Token> tokens) {
            return new Clause(false, null, tokens);
        }
    }
}
