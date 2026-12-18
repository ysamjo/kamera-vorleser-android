package de.stegmann.kameravorleser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

public final class TinyVocaMorphology {
    private static final class Suffix {
        final String text;
        final List<TinyVocaSymbols.Phone> phones;

        Suffix(String text, List<TinyVocaSymbols.Phone> phones) {
            this.text = text;
            this.phones = phones;
        }
    }

    private static final class Fuge {
        final String text;
        final List<TinyVocaSymbols.Phone> phones;

        Fuge(String text, List<TinyVocaSymbols.Phone> phones) {
            this.text = text;
            this.phones = phones;
        }
    }

    private static final List<Suffix> SUFFIXES = Arrays.asList(
            new Suffix("schaften", p("ʃ", "a", "f", "t", "ə", "n")),
            new Suffix("schaft", p("ʃ", "a", "f", "t")),
            new Suffix("keiten", p("k", "aɪ", "t", "ə", "n")),
            new Suffix("heiten", p("h", "aɪ", "t", "ə", "n")),
            new Suffix("ungen", p("ʊ", "ŋ", "ə", "n")),
            new Suffix("innen", p("ɪ", "n", "ə", "n")),
            new Suffix("liche", p("l", "ɪ", "ç", "ə")),
            new Suffix("lichen", p("l", "ɪ", "ç", "ə", "n")),
            new Suffix("licher", p("l", "ɪ", "ç", "ɐ")),
            new Suffix("liches", p("l", "ɪ", "ç", "ə", "s")),
            new Suffix("lichem", p("l", "ɪ", "ç", "ə", "m")),
            new Suffix("ische", p("ɪ", "ʃ", "ə")),
            new Suffix("ischen", p("ɪ", "ʃ", "ə", "n")),
            new Suffix("ischer", p("ɪ", "ʃ", "ɐ")),
            new Suffix("isches", p("ɪ", "ʃ", "ə", "s")),
            new Suffix("keit", p("k", "aɪ", "t")),
            new Suffix("heit", p("h", "aɪ", "t")),
            new Suffix("lich", p("l", "ɪ", "ç")),
            new Suffix("isch", p("ɪ", "ʃ")),
            new Suffix("chen", p("ç", "ə", "n")),
            new Suffix("lein", p("l", "aɪ", "n")),
            new Suffix("bare", p("b", "aː", "ʁ", "ə")),
            new Suffix("baren", p("b", "aː", "ʁ", "ə", "n")),
            new Suffix("bar", p("b", "aː", "ɐ")),
            new Suffix("ung", p("ʊ", "ŋ")),
            new Suffix("ige", p("ɪ", "ɡ", "ə")),
            new Suffix("igen", p("ɪ", "ɡ", "ə", "n")),
            new Suffix("iger", p("ɪ", "ɡ", "ɐ")),
            new Suffix("iges", p("ɪ", "ɡ", "ə", "s")),
            new Suffix("ig", p("ɪ", "ç")),
            new Suffix("in", p("ɪ", "n")),
            new Suffix("ern", p("ɐ", "n")),
            new Suffix("en", p("ə", "n")),
            new Suffix("er", p("ɐ")),
            new Suffix("es", p("ə", "s")),
            new Suffix("em", p("ə", "m")),
            new Suffix("te", p("t", "ə")),
            new Suffix("ten", p("t", "ə", "n")),
            new Suffix("st", p("s", "t")),
            new Suffix("e", p("ə")),
            new Suffix("n", p("n")),
            new Suffix("s", p("s")),
            new Suffix("t", p("t"))
    );

    private static final List<Fuge> FUGEN = Arrays.asList(
            new Fuge("", p()),
            new Fuge("s", p("s")),
            new Fuge("es", p("ə", "s")),
            new Fuge("n", p("n")),
            new Fuge("en", p("ə", "n")),
            new Fuge("er", p("ɐ")),
            new Fuge("e", p("ə"))
    );

    private TinyVocaMorphology() {
    }

    private static List<TinyVocaSymbols.Phone> p(String... phones) {
        List<TinyVocaSymbols.Phone> out = new ArrayList<>(phones.length);
        for (String phone : phones) {
            out.add(new TinyVocaSymbols.Phone(phone, 0));
        }
        return out;
    }

    private static List<TinyVocaSymbols.Phone> demote(List<TinyVocaSymbols.Phone> phones) {
        List<TinyVocaSymbols.Phone> out = new ArrayList<>(phones.size());
        for (TinyVocaSymbols.Phone phone : phones) {
            int stress = phone.stress == 1 ? 2 : phone.stress;
            out.add(new TinyVocaSymbols.Phone(phone.phone, stress));
        }
        return out;
    }

    private static List<TinyVocaSymbols.Phone> ensurePrimary(List<TinyVocaSymbols.Phone> phones) {
        for (TinyVocaSymbols.Phone phone : phones) {
            if (phone.stress == 1) {
                return new ArrayList<>(phones);
            }
        }
        List<TinyVocaSymbols.Phone> out = new ArrayList<>(phones);
        for (int i = 0; i < out.size(); i++) {
            TinyVocaSymbols.Phone phone = out.get(i);
            if (TinyVocaSymbols.VOWEL_SET.contains(phone.phone)
                    && !phone.phone.equals("ə") && !phone.phone.equals("ɐ")) {
                out.set(i, new TinyVocaSymbols.Phone(phone.phone, 1));
                return out;
            }
        }
        return out;
    }

    private static List<TinyVocaSymbols.Phone> joinSeam(
            List<TinyVocaSymbols.Phone> left,
            List<TinyVocaSymbols.Phone> right) {
        if (left.isEmpty() || right.isEmpty()) {
            List<TinyVocaSymbols.Phone> out = new ArrayList<>(left.size() + right.size());
            out.addAll(left);
            out.addAll(right);
            return out;
        }
        List<TinyVocaSymbols.Phone> leftCopy = new ArrayList<>(left);
        TinyVocaSymbols.Phone lastLeft = leftCopy.get(leftCopy.size() - 1);
        TinyVocaSymbols.Phone firstRight = right.get(0);
        if (lastLeft.phone.equals(firstRight.phone) && !TinyVocaSymbols.VOWEL_SET.contains(lastLeft.phone)) {
            leftCopy.remove(leftCopy.size() - 1);
        }
        List<TinyVocaSymbols.Phone> out = new ArrayList<>(leftCopy.size() + right.size());
        out.addAll(leftCopy);
        out.addAll(right);
        return out;
    }

    public static List<TinyVocaSymbols.Phone> derive(
            String word,
            Function<String, List<TinyVocaSymbols.Phone>> lookup,
            Function<String, List<TinyVocaSymbols.Phone>> compoundLookup) {
        if (word.length() < 4) {
            return null;
        }
        if (compoundLookup != null && word.length() >= 7) {
            List<TinyVocaSymbols.Phone> result = splitCompound(word, compoundLookup, 0);
            if (result != null) {
                return result;
            }
        }

        for (Suffix suffix : SUFFIXES) {
            if (word.length() > suffix.text.length() + 2 && word.endsWith(suffix.text)) {
                String stem = word.substring(0, word.length() - suffix.text.length());
                List<TinyVocaSymbols.Phone> base = lookup.apply(stem);
                if (base == null && (suffix.text.equals("s") || suffix.text.equals("n")
                        || suffix.text.equals("t") || suffix.text.equals("st"))) {
                    continue;
                }
                if (base == null && !stem.endsWith("e")) {
                    base = lookup.apply(stem + "e");
                    if (base != null && !base.isEmpty()
                            && base.get(base.size() - 1).phone.equals("ə")) {
                        base = new ArrayList<>(base.subList(0, base.size() - 1));
                    }
                }
                if (base != null) {
                    List<TinyVocaSymbols.Phone> adjusted = new ArrayList<>(base);
                    if (!suffix.phones.isEmpty()
                            && TinyVocaSymbols.VOWEL_SET.contains(suffix.phones.get(0).phone)
                            && !adjusted.isEmpty()) {
                        String lastPhone = adjusted.get(adjusted.size() - 1).phone;
                        if (lastPhone.equals("p") && stem.endsWith("b")) {
                            adjusted.set(adjusted.size() - 1, new TinyVocaSymbols.Phone("b", 0));
                        } else if (lastPhone.equals("t") && stem.endsWith("d")) {
                            adjusted.set(adjusted.size() - 1, new TinyVocaSymbols.Phone("d", 0));
                        } else if (lastPhone.equals("k") && stem.endsWith("g")) {
                            adjusted.set(adjusted.size() - 1, new TinyVocaSymbols.Phone("ɡ", 0));
                        } else if (lastPhone.equals("s") && stem.endsWith("s")
                                && !stem.endsWith("ss")) {
                            adjusted.set(adjusted.size() - 1, new TinyVocaSymbols.Phone("z", 0));
                        }
                    }
                    return joinSeam(adjusted, suffix.phones);
                }
            }
        }

        if (compoundLookup != null && word.length() >= 6) {
            List<TinyVocaSymbols.Phone> result = splitCompound(word, compoundLookup, 0);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    private static List<TinyVocaSymbols.Phone> splitCompound(
            String word,
            Function<String, List<TinyVocaSymbols.Phone>> lookup,
            int depth) {
        if (depth > 2 || word.length() < 6) {
            return null;
        }
        boolean hasBest = false;
        int bestNoFuge = 0;
        int bestMin = 0;
        int bestHead = 0;
        List<TinyVocaSymbols.Phone> bestPhones = null;
        for (int cut = 3; cut < word.length() - 2; cut++) {
            String leftRaw = word.substring(0, cut);
            String rightRaw = word.substring(cut);
            for (Fuge fuge : FUGEN) {
                if (!fuge.text.isEmpty() && !rightRaw.startsWith(fuge.text)) {
                    continue;
                }
                String headString = rightRaw.substring(fuge.text.length());
                if (headString.length() < 3) {
                    continue;
                }
                List<TinyVocaSymbols.Phone> leftPhones = lookup.apply(leftRaw);
                if (leftPhones == null) {
                    continue;
                }
                List<TinyVocaSymbols.Phone> rightPhones = lookup.apply(headString);
                if (rightPhones == null && depth < 1 && headString.length() >= 7) {
                    rightPhones = splitCompound(headString, lookup, depth + 1);
                }
                if (rightPhones == null) {
                    continue;
                }
                int noFuge = fuge.text.isEmpty() ? 1 : 0;
                int minLength = Math.min(leftRaw.length(), headString.length());
                int headLength = headString.length();
                boolean better = !hasBest
                        || noFuge > bestNoFuge
                        || (noFuge == bestNoFuge && minLength > bestMin)
                        || (noFuge == bestNoFuge && minLength == bestMin && headLength > bestHead);
                if (better) {
                    List<TinyVocaSymbols.Phone> leftStressed = ensurePrimary(leftPhones);
                    List<TinyVocaSymbols.Phone> rightDemoted = demote(rightPhones);
                    List<TinyVocaSymbols.Phone> combined;
                    if (!fuge.phones.isEmpty()) {
                        combined = joinSeam(joinSeam(leftStressed, fuge.phones), rightDemoted);
                    } else {
                        combined = joinSeam(leftStressed, rightDemoted);
                    }
                    bestPhones = combined;
                    bestNoFuge = noFuge;
                    bestMin = minLength;
                    bestHead = headLength;
                    hasBest = true;
                }
            }
        }
        return bestPhones;
    }
}
