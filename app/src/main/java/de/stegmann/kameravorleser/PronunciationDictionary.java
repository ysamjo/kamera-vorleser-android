package de.stegmann.kameravorleser;

import java.text.Normalizer;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Lokales Wörterbuch; verändert ausschließlich den gesprochenen Text. */
final class PronunciationDictionary {
    private static final String WB_START = "(?<![\\p{L}\\p{N}_])";
    private static final String WB_END = "(?![\\p{L}\\p{N}_])";
    private static final Pattern OCR_LEADING_L = Pattern.compile(
            WB_START + "(lch|lst|lhr(?:e[mnrs]?)?|lhm|lhn(?:en)?|lmmer|lns|ldeen?|"
                    + "lrgend(?:wie|was|wo|wann|etwas|jemand|wer|welche[rsmn]?))" + WB_END);
    private static final Pattern INTERJECTION_HM = Pattern.compile(
            "(?iu)" + WB_START + "(?:h+m{2,}|h{2,}m+|mhm+|h+r+m+)" + WB_END);
    private static final Pattern INTERJECTION_HMHM = Pattern.compile(
            "(?iu)" + WB_START + "hmhm+" + WB_END);
    private static final Pattern INTERJECTION_PFF = Pattern.compile(
            "(?iu)" + WB_START + "p+f{2,}" + WB_END);
    private static final Map<String, String> DROPPED_UMLAUTS = createDroppedUmlauts();
    private static final Pattern DROPPED_UMLAUT_PATTERN = createDroppedUmlautPattern();
    private static final Map<String, String> pronunciationDict = createDictionary();

    private static Map<String, String> createDroppedUmlauts() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("mude", "müde");
        map.put("kraften", "kräften");
        map.put("kraftig", "kräftig");
        map.put("kraftige", "kräftige");
        map.put("kraftiges", "kräftiges");
        map.put("kraftigen", "kräftigen");
        map.put("zuruck", "zurück");
        map.put("konnen", "können");
        map.put("mussen", "müssen");
        map.put("durfen", "dürfen");
        map.put("naturlich", "natürlich");
        map.put("glucklich", "glücklich");
        map.put("wunderschon", "wunderschön");
        map.put("uber", "über");
        map.put("uberall", "überall");
        map.put("ubrigens", "übrigens");
        map.put("spater", "später");
        map.put("fruh", "früh");
        map.put("fruher", "früher");
        map.put("moglich", "möglich");
        map.put("unmoglich", "unmöglich");
        map.put("plotzlich", "plötzlich");
        map.put("gefuhl", "gefühl");
        map.put("erzahlen", "erzählen");
        map.put("fuhlen", "fühlen");
        map.put("kummern", "kümmern");
        map.put("wunschen", "wünschen");
        map.put("offnen", "öffnen");
        map.put("gonnen", "gönnen");
        return map;
    }

    private static Pattern createDroppedUmlautPattern() {
        StringBuilder alt = new StringBuilder();
        for (String key : DROPPED_UMLAUTS.keySet()) {
            if (alt.length() > 0) alt.append('|');
            alt.append(Pattern.quote(key));
        }
        return Pattern.compile("(?iu)" + WB_START + "(" + alt + ")" + WB_END);
    }
    private static Map<String, String> createDictionary() {
        Map<String, String> dict = new LinkedHashMap<>();

        // Basis-Begriffe
        dict.put("pokémon", "Pokemohn");
        dict.put("pokemon", "Pokemohn");
        dict.put("pokéball", "Pokeball");
        dict.put("pokeball", "Pokeball");
        dict.put("pokédex", "Pokedex");
        dict.put("pokedex", "Pokedex");
        dict.put("pokopia", "Pokohpia");

        // Starter Pokémon
        dict.put("bisasam", "Biesasam");
        dict.put("bisaknosp", "Biesaknosp");
        dict.put("bisaflor", "Biesaflor");
        dict.put("glumanda", "Glumannda");
        dict.put("glutexo", "Glutäxo");
        dict.put("glurak", "Glurahk");
        dict.put("schiggy", "Schiggie");
        dict.put("schillok", "Schillokk");
        dict.put("turtok", "Turtokk");
        dict.put("pikachu", "Piekatschu");
        dict.put("raichu", "Raichu");
        dict.put("pichu", "Piechu");

        // Häufige Pokémon
        dict.put("evoli", "Ewoli");
        dict.put("aquana", "Akwana");
        dict.put("blitza", "Blittsa");
        dict.put("flamara", "Flamara");
        dict.put("psiana", "Psieana");
        dict.put("nachtara", "Nachtara");
        dict.put("folipurba", "Folipurba");
        dict.put("glaziola", "Glatsieola");
        dict.put("feelinara", "Feelienara");
        dict.put("mewtu", "Mjutu");
        dict.put("mew", "Mju");
        dict.put("relaxo", "Rälaxo");
        dict.put("mooslaxo", "Mohslaxo");
        dict.put("dragoran", "Dragohran");
        dict.put("gengar", "Gängar");

        // Legendäre
        dict.put("arktos", "Arktohs");
        dict.put("zapdos", "Zapdohs");
        dict.put("lavados", "Lavadohs");
        dict.put("lugia", "Lugia");
        dict.put("ho-oh", "Ho Oh");
        dict.put("celebi", "Tselebi");
        dict.put("groudon", "Graudon");
        dict.put("kyogre", "Kaiogre");
        dict.put("rayquaza", "Räkwasa");
        dict.put("dialga", "Diealga");
        dict.put("palkia", "Palkia");
        dict.put("giratina", "Gieratina");

        // Figuren
        dict.put("tangoloss", "Tangoloss");
        dict.put("rotom", "Rohtom");
        dict.put("porygon", "Poriegon");

        // Bekannte Lehnwort-/Aussprache-Korrekturen
        dict.put("craften", "Kräften");
        dict.put("gecraftet", "gekräftet");

        return dict;
    }

    static String apply(String text) {
        // OCR kann Umlaute als Basisbuchstabe + kombinierendes Zeichen liefern.
        // NFC erhält ä, ö, ü und ß für die deutsche TTS-Engine.
        String result = normalizeInterjections(repairOcr(text));
        for (Map.Entry<String, String> entry : pronunciationDict.entrySet()) {
            // Case-insensitive Ersetzung mit Wortgrenzen
            result = result.replaceAll("(?iu)" + WB_START + Pattern.quote(entry.getKey())
                    + WB_END, Matcher.quoteReplacement(entry.getValue()));
        }
        return result;
    }

    static String repairOcr(String text) {
        return repairDroppedUmlauts(
                repairOcrLeadingL(repairOcrUmlauts(Normalizer.normalize(text, Normalizer.Form.NFC))));
    }

    /**
     * Ergänzt häufige eindeutige deutsche Umlaute, wenn ML Kit beide Umlautpunkte verloren hat.
     * Großbuchstaben-Akronyme (z. B. MUDE, UBER) bleiben unverändert.
     */
    static String repairDroppedUmlauts(String text) {
        Matcher matcher = DROPPED_UMLAUT_PATTERN.matcher(text);
        if (!matcher.find()) return text;
        StringBuffer out = new StringBuffer(text.length());
        do {
            String word = matcher.group(1);
            String lower = word.toLowerCase(java.util.Locale.GERMAN);
            String target = DROPPED_UMLAUTS.get(lower);
            String replacement;
            if (target == null) {
                replacement = word;
            } else if (word.equals(lower)) {
                replacement = target;
            } else if (Character.isUpperCase(word.charAt(0))
                    && word.substring(1).equals(lower.substring(1))) {
                replacement = Character.toUpperCase(target.charAt(0)) + target.substring(1);
            } else {
                replacement = word;
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        } while (matcher.find());
        matcher.appendTail(out);
        return out.toString();
    }

    /**
     * Ersetzt typische ML-Kit-Verlesungen eines serifenlosen großen I als kleines l am Wortanfang.
     * Großbuchstaben-Kürzel (z. B. LCH/LST) und Einheiten (lm/ln) bleiben unverändert.
     */
    static String repairOcrLeadingL(String text) {
        Matcher matcher = OCR_LEADING_L.matcher(text);
        if (!matcher.find()) return text;
        StringBuffer out = new StringBuffer(text.length());
        do {
            String word = matcher.group(1);
            matcher.appendReplacement(out, Matcher.quoteReplacement("I" + word.substring(1)));
        } while (matcher.find());
        matcher.appendTail(out);
        return out.toString();
    }

    private static String normalizeInterjections(String text) {
        String out = replacePattern(INTERJECTION_HMHM, text, "hm hm");
        out = replacePattern(INTERJECTION_HM, out, "hm");
        return replacePattern(INTERJECTION_PFF, out, "puh");
    }

    private static String replacePattern(Pattern pattern, String input, String replacement) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.find()) return input;
        return matcher.replaceAll(Matcher.quoteReplacement(replacement));
    }

    /**
     * Ersetzt typische ML-Kit-OCR-Diakritika-Verwechslungen bei deutschen Umlauten sowie Ligaturen.
     * Französische Akzente auf e/E bleiben unverändert (Pokémon, Pokéball, Pokédex).
     */
    static String repairOcrUmlauts(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            String ligature = mapLigature(ch);
            if (ligature != null) {
                if (out == null) {
                    out = new StringBuilder(text.length() + 4);
                    out.append(text, 0, i);
                }
                out.append(ligature);
                continue;
            }
            char replacement = mapOcrUmlaut(ch);
            if (replacement != ch) {
                if (out == null) {
                    out = new StringBuilder(text.length());
                    out.append(text, 0, i);
                }
                out.append(replacement);
            } else if (out != null) {
                out.append(ch);
            }
        }
        return out == null ? text : out.toString();
    }

    private static String mapLigature(char ch) {
        switch (ch) {
            case 'ﬀ': return "ff";
            case 'ﬁ': return "fi";
            case 'ﬂ': return "fl";
            case 'ﬃ': return "ffi";
            case 'ﬄ': return "ffl";
            case 'ﬅ':
            case 'ﬆ': return "st";
            default: return null;
        }
    }

    private static char mapOcrUmlaut(char ch) {
        switch (ch) {
            case 'Ã': case 'Â': case 'Å': case 'À': case 'Á': case 'Ā': case 'Ă':
            case 'Ǎ': case 'Ą': case 'Ȧ': case 'Ạ':
                return 'Ä';
            case 'ã': case 'â': case 'å': case 'à': case 'á': case 'ā': case 'ă':
            case 'ǎ': case 'ą': case 'ȧ': case 'ạ':
                return 'ä';
            case 'Õ': case 'Ô': case 'Ò': case 'Ó': case 'Ō': case 'Ŏ':
            case 'Ǒ': case 'Ǫ': case 'Ȯ': case 'Ọ':
                return 'Ö';
            case 'õ': case 'ô': case 'ò': case 'ó': case 'ō': case 'ŏ':
            case 'ǒ': case 'ǫ': case 'ȯ': case 'ọ':
                return 'ö';
            case 'Ũ': case 'Û': case 'Ù': case 'Ú': case 'Ů': case 'Ū': case 'Ŭ':
            case 'Ǔ': case 'Ų': case 'Ụ':
                return 'Ü';
            case 'ũ': case 'û': case 'ù': case 'ú': case 'ů': case 'ū': case 'ŭ':
            case 'ǔ': case 'ų': case 'ụ':
                return 'ü';
            default:
                return ch;
        }
    }

    static String addNaturalPauses(String text) {
        return text.replace(" - ", " – ").replace("...", "…");
    }
}
