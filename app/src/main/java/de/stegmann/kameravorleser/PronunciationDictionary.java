package de.stegmann.kameravorleser;

import java.text.Normalizer;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Lokales Wörterbuch; verändert ausschließlich den gesprochenen Text. */
final class PronunciationDictionary {
    private static final Map<String, String> pronunciationDict = createDictionary();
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

        return dict;
    }

    static String apply(String text) {
        // OCR kann Umlaute als Basisbuchstabe + kombinierendes Zeichen liefern.
        // NFC erhält ä, ö, ü und ß für die deutsche TTS-Engine.
        String result = repairOcrUmlauts(Normalizer.normalize(text, Normalizer.Form.NFC));
        for (Map.Entry<String, String> entry : pronunciationDict.entrySet()) {
            // Case-insensitive Ersetzung mit Wortgrenzen
            result = result.replaceAll("(?iu)(?<![\\p{L}\\p{N}_])" + Pattern.quote(entry.getKey())
                    + "(?![\\p{L}\\p{N}_])", Matcher.quoteReplacement(entry.getValue()));
        }
        return result;
    }

    /**
     * Ersetzt typische ML-Kit-OCR-Diakritika-Verwechslungen bei deutschen Umlauten.
     * Französische Akzente auf e/E bleiben unverändert (Pokémon, Pokéball, Pokédex).
     */
    static String repairOcrUmlauts(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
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

    private static char mapOcrUmlaut(char ch) {
        switch (ch) {
            case 'Ã': case 'Â': case 'Å': case 'À': case 'Á': case 'Ā': case 'Ă':
                return 'Ä';
            case 'ã': case 'â': case 'å': case 'à': case 'á': case 'ā': case 'ă':
                return 'ä';
            case 'Õ': case 'Ô': case 'Ò': case 'Ó': case 'Ō': case 'Ŏ':
                return 'Ö';
            case 'õ': case 'ô': case 'ò': case 'ó': case 'ō': case 'ŏ':
                return 'ö';
            case 'Ũ': case 'Û': case 'Ù': case 'Ú': case 'Ů': case 'Ū': case 'Ŭ':
                return 'Ü';
            case 'ũ': case 'û': case 'ù': case 'ú': case 'ů': case 'ū': case 'ŭ':
                return 'ü';
            default:
                return ch;
        }
    }

    static String addNaturalPauses(String text) {
        return text.replace(" - ", " – ").replace("...", "…");
    }
}
