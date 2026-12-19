package de.stegmann.kameravorleser;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Kuratierte Rollen- und Stimmenzuordnung für Kartoffel-TinyVoca-v0.4 (73 saubere deutsche Stimmen).
 * Reines Java ohne Android-Abhängigkeiten.
 */
final class TinyVocaVoiceCatalog {
    static final String DEFAULT_VOICE = "m10";

    /** Exakte Sprecherliste aus config.json (Indizes 0..73; Index 3 = defektes f04 bleibt ungenutzt). */
    private static final String[] MODEL_SPEAKERS = {
            "f01", "f02", "f03", "f04", "f05", "f06", "f07", "f11", "f12", "f13",
            "f14", "f15", "f16", "f18", "f19", "f20", "f21", "f24", "f25", "f26",
            "f27", "f28", "f29", "f30", "f31", "f32",
            "m02", "m03", "m04", "m06", "m07", "m08", "m09", "m10", "m11", "m12",
            "m13", "m14", "m15", "m16", "m17", "m20", "m21", "m22", "m24", "m25",
            "m26", "m27", "m29", "m30", "m32",
            "s01", "s02", "s03", "s04", "s05", "s06", "s07", "s08", "s09", "s10",
            "s11", "s12", "s13", "s14", "s15", "s16", "s17", "s18", "s19", "s20",
            "s21", "s22", "s23"
    };

    /** 15 Pokopia-Rollen (Slots 0..14 analog PokopiaVoiceCatalog), nach Tonhöhe & Charakter abgestimmt. */
    static final String[] POKOPIA_ROLE_VOICES = {
            "m10", // 0: Erzähler / System (klar, tief, warm)
            "f13", // 1: Pikachu / Pichu (sehr hell, aufgeweckt)
            "f01", // 2: Evoli / Togepi / Pummeluff (klar, freundlich)
            "m07", // 3: Professor Tangoloss (tief, bedacht, Erzähler)
            "m16", // 4: Scherox / Machollo / Tinkmaster (kräftig, tief)
            "f29", // 5: Schlappchu (warm, erzählerisch)
            "m20", // 6: Glumanda / Glutexo / Glurak (jung, warm)
            "f02", // 7: Bisasam / Bisaknosp (sanft, warm)
            "s08", // 8: Mooslaxo / Relaxo / Chef Dente (sehr tief, gemütlich)
            "s01", // 9: DJ Rotom / Porygon (präzise, Nachrichtenstimme)
            "f28", // 10: Plinfa / kleine Vögel & Insekten (sehr hell, flink)
            "m04", // 11: Schiggy / Mauzi / freche Figuren (hell, frech)
            "f06", // 12: Felori / Mew / elegante Figuren (weich, elegant)
            "m29", // 13: Onix / Stahlos / massive Figuren (massiv, tief)
            "m22"  // 14: Gengar / Geister / Farbeagle (locker, verschmitzt)
    };

    /** Breite Auswahl sauberer Stimmen für noch unbekannte Figuren. */
    private static final List<String> FALLBACK_POOL = Collections.unmodifiableList(Arrays.asList(
            "m10", "f01", "f29", "m22", "m07", "s01", "f24", "m12",
            "f07", "m20", "f18", "m09", "f14", "s09", "f31", "m24"
    ));

    private static final List<String> CLEAN_VOICES;
    private static final Map<String, Integer> SPEAKER_INDEX;
    private static final Map<String, String> EXTRA_CHARACTER_VOICES;
    private static final Map<String, String> VOICE_DESCRIPTIONS;

    static {
        Map<String, Integer> indexMap = new HashMap<>();
        String[] clean = new String[MODEL_SPEAKERS.length - 1];
        int pos = 0;
        for (int i = 0; i < MODEL_SPEAKERS.length; i++) {
            String spk = MODEL_SPEAKERS[i];
            indexMap.put(spk, i);
            if (!"f04".equals(spk)) {
                clean[pos++] = spk;
            }
        }
        SPEAKER_INDEX = Collections.unmodifiableMap(indexMap);
        CLEAN_VOICES = Collections.unmodifiableList(Arrays.asList(clean));

        Map<String, String> extra = new HashMap<>();
        extra.put("zelda", "f24");
        extra.put("prinzessin zelda", "f24");
        extra.put("princess zelda", "f24");
        extra.put("link", "m20");
        extra.put("ganondorf", "m15");
        extra.put("impa", "f11");
        extra.put("navi", "f30");
        extra.put("salia", "f07");
        extra.put("saria", "f07");
        extra.put("deku baum", "s08");
        extra.put("darunia", "m29");
        extra.put("ruto", "f14");
        EXTRA_CHARACTER_VOICES = Collections.unmodifiableMap(extra);

        Map<String, String> desc = new HashMap<>();
        desc.put("m10", "Tief & klar · Erzähler");
        desc.put("f01", "Klar weiblich");
        desc.put("f29", "Warm · Geschichtenstimme");
        desc.put("m07", "Ruhig & tief · Erzähler");
        desc.put("m22", "Locker männlich");
        desc.put("s01", "Präzise · Nachrichtenstimme");
        desc.put("f13", "Sehr hell & lebhaft");
        desc.put("f02", "Sanft & warm weiblich");
        desc.put("f06", "Weich & elegant");
        desc.put("f24", "Klar & würdevoll");
        desc.put("f28", "Hell & aufgeweckt");
        desc.put("m04", "Hell & frech männlich");
        desc.put("m16", "Kräftig & tief");
        desc.put("m20", "Jung & warm männlich");
        desc.put("m29", "Massiv & sehr tief");
        desc.put("s08", "Gemütlich & sehr tief");
        VOICE_DESCRIPTIONS = Collections.unmodifiableMap(desc);
    }

    private TinyVocaVoiceCatalog() {}

    static List<String> cleanVoices() {
        return CLEAN_VOICES;
    }

    static boolean isCleanVoice(String voice) {
        return voice != null && !"f04".equals(voice) && SPEAKER_INDEX.containsKey(voice);
    }

    static int speakerIndex(String voice) {
        Integer idx = isCleanVoice(voice) ? SPEAKER_INDEX.get(voice) : SPEAKER_INDEX.get(DEFAULT_VOICE);
        return idx == null ? 0 : idx;
    }

    static String labelFor(String voice) {
        if (!isCleanVoice(voice)) return DEFAULT_VOICE;
        String detail = VOICE_DESCRIPTIONS.get(voice);
        if (detail != null) return voice + " · " + detail;
        if (voice.startsWith("f")) return voice + " · Weiblich";
        if (voice.startsWith("m")) return voice + " · Männlich";
        return voice + " · Charakterstimme";
    }

    /**
     * Wählt deterministisch eine saubere TinyVoca-Stimme für Sprecher + Modus.
     * Bei deaktivierten Figureneffekten wird immer die gewählte Grundstimme (Standard: m10) genutzt.
     */
    static String choose(String speaker, boolean characterEffects, String preferredVoice,
                         VoiceAssignments assignments, int fallbackSlot) {
        String baseVoice = isCleanVoice(preferredVoice) ? preferredVoice : DEFAULT_VOICE;
        if (!characterEffects) return baseVoice;

        String fixed = fixedRoleVoice(speaker, baseVoice);
        if (fixed != null) {
            if (assignments != null && !fixed.equals(baseVoice)) {
                assignments.put(speaker, fixed);
            }
            return fixed;
        }
        if (assignments != null) {
            return assignments.choose(speaker, FALLBACK_POOL, fallbackSlot);
        }
        return FALLBACK_POOL.get(Math.floorMod(fallbackSlot, FALLBACK_POOL.size()));
    }

    /** Liest die erwartete Stimme für das UI-Label ohne {@code assignments} zu verändern. */
    static String peek(String speaker, boolean characterEffects, String preferredVoice,
                       VoiceAssignments assignments, int fallbackSlot) {
        String baseVoice = isCleanVoice(preferredVoice) ? preferredVoice : DEFAULT_VOICE;
        if (!characterEffects) return baseVoice;

        String fixed = fixedRoleVoice(speaker, baseVoice);
        if (fixed != null) return fixed;

        if (assignments != null) {
            String key = TextRules.normalize(speaker == null ? "" : speaker);
            Map<String, String> assigned = assignments.snapshot();
            String existing = assigned.get(key);
            if (FALLBACK_POOL.contains(existing)) return existing;
            String preferred = FALLBACK_POOL.get(Math.floorMod(fallbackSlot, FALLBACK_POOL.size()));
            if (!assigned.containsValue(preferred)) return preferred;
            String best = preferred;
            int least = Integer.MAX_VALUE;
            for (String voice : FALLBACK_POOL) {
                int uses = 0;
                for (Map.Entry<String, String> entry : assigned.entrySet()) {
                    if (!entry.getKey().equals(key) && voice.equals(entry.getValue())) uses++;
                }
                if (uses < least) { best = voice; least = uses; }
            }
            return best;
        }
        return FALLBACK_POOL.get(Math.floorMod(fallbackSlot, FALLBACK_POOL.size()));
    }

    private static String fixedRoleVoice(String speaker, String baseVoice) {
        String key = TextRules.normalize(speaker == null ? "" : speaker);
        if (key.isEmpty() || key.equals("erzähler") || key.equals("narrator") || key.equals("system")) {
            return baseVoice;
        }
        String extra = EXTRA_CHARACTER_VOICES.get(key);
        if (extra != null) return extra;
        int roleSlot = PokopiaVoiceCatalog.roleSlotFor(speaker);
        if (roleSlot == 0) return baseVoice;
        if (roleSlot > 0 && roleSlot < POKOPIA_ROLE_VOICES.length) {
            return POKOPIA_ROLE_VOICES[roleSlot];
        }
        return null;
    }
}
