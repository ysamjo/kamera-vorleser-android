package de.stegmann.kameravorleser;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Kuratierte deutsche Stimmen- und Rollenzuordnung für NeuTTS Mini 1.
 * Reines Java ohne Android-Abhängigkeiten.
 */
final class NeuTtsVoiceCatalog {
    static final String DEFAULT_VOICE = "felix";
    static final String LANGUAGE = "de";

    static final class VoiceSpec {
        final String id;
        final String label;
        final String assetFile;
        final String transcript;

        VoiceSpec(String id, String label, String assetFile, String transcript) {
            this.id = id;
            this.label = label;
            this.assetFile = assetFile;
            this.transcript = transcript;
        }
    }

    private static final List<VoiceSpec> SPECS = Collections.unmodifiableList(Arrays.asList(
            new VoiceSpec("felix", "felix · Klar männlich (bereinigt)", "voices/felix.mtv",
                    "Man darf gespannt sein, was aus der Tastatur werden wird, wenn etwas"),
            new VoiceSpec("lena", "lena · Klar weiblich", "voices/lena.mtv",
                    "Partikeln – Neutronen und Protonen."),
            new VoiceSpec("jonas", "jonas · Ruhig männlich · Erzähler", "voices/jonas.mtv",
                    "jeden, vom König bis zum einfachen Bürger.")
    ));

    private static final List<String> VOICE_IDS = Collections.unmodifiableList(Arrays.asList(
            "felix", "lena", "jonas"
    ));

    /** 15 Pokopia-Rollen (Slots 0..14 analog PokopiaVoiceCatalog) auf die 3 nativen DE-Stimmen verteilt. */
    static final String[] POKOPIA_ROLE_VOICES = {
            "felix", // 0: Erzähler / System
            "lena",  // 1: Pikachu / Pichu
            "lena",  // 2: Evoli / Togepi / Pummeluff
            "jonas", // 3: Professor Tangoloss
            "jonas", // 4: Scherox / Machollo / Tinkmaster
            "lena",  // 5: Schlappchu
            "felix", // 6: Glumanda / Glutexo / Glurak
            "lena",  // 7: Bisasam / Bisaknosp
            "jonas", // 8: Mooslaxo / Relaxo / Chef Dente
            "felix", // 9: DJ Rotom / Porygon
            "lena",  // 10: Plinfa / kleine Vögel & Insekten
            "felix", // 11: Schiggy / Mauzi / freche Figuren
            "lena",  // 12: Felori / Mew / elegante Figuren
            "jonas", // 13: Onix / Stahlos / massive Figuren
            "felix"  // 14: Gengar / Geister / Farbeagle
    };

    private static final Map<String, VoiceSpec> BY_ID;
    private static final Map<String, String> EXTRA_CHARACTER_VOICES;

    static {
        Map<String, VoiceSpec> byId = new HashMap<>();
        for (VoiceSpec spec : SPECS) {
            byId.put(spec.id, spec);
        }
        BY_ID = Collections.unmodifiableMap(byId);

        Map<String, String> extra = new HashMap<>();
        extra.put("zelda", "lena");
        extra.put("prinzessin zelda", "lena");
        extra.put("princess zelda", "lena");
        extra.put("link", "felix");
        extra.put("ganondorf", "jonas");
        extra.put("impa", "lena");
        extra.put("navi", "lena");
        extra.put("salia", "lena");
        extra.put("saria", "lena");
        extra.put("deku baum", "jonas");
        extra.put("darunia", "jonas");
        extra.put("ruto", "lena");
        EXTRA_CHARACTER_VOICES = Collections.unmodifiableMap(extra);
    }

    private NeuTtsVoiceCatalog() {}

    static List<String> voices() {
        return VOICE_IDS;
    }

    static List<VoiceSpec> specs() {
        return SPECS;
    }

    static boolean isKnownVoice(String voice) {
        return voice != null && BY_ID.containsKey(voice);
    }

    static VoiceSpec specFor(String voice) {
        VoiceSpec spec = voice == null ? null : BY_ID.get(voice);
        return spec != null ? spec : BY_ID.get(DEFAULT_VOICE);
    }

    static String labelFor(String voice) {
        return specFor(voice).label;
    }

    /**
     * Wählt deterministisch eine deutsche NeuTTS-Stimme für Sprecher + Modus.
     * Bei deaktivierten Figureneffekten wird immer die gewählte Grundstimme genutzt.
     */
    static String choose(String speaker, boolean characterEffects, String preferredVoice,
                         VoiceAssignments assignments, int fallbackSlot) {
        String baseVoice = isKnownVoice(preferredVoice) ? preferredVoice : DEFAULT_VOICE;
        if (!characterEffects) return baseVoice;

        String fixed = fixedRoleVoice(speaker, baseVoice);
        if (fixed != null) {
            if (assignments != null && !fixed.equals(baseVoice)) {
                assignments.put(speaker, fixed);
            }
            return fixed;
        }
        if (assignments != null) {
            return assignments.choose(speaker, VOICE_IDS, fallbackSlot);
        }
        return VOICE_IDS.get(Math.floorMod(fallbackSlot, VOICE_IDS.size()));
    }

    /** Liest die erwartete Stimme für das UI-Label ohne {@code assignments} zu verändern. */
    static String peek(String speaker, boolean characterEffects, String preferredVoice,
                       VoiceAssignments assignments, int fallbackSlot) {
        String baseVoice = isKnownVoice(preferredVoice) ? preferredVoice : DEFAULT_VOICE;
        if (!characterEffects) return baseVoice;

        String fixed = fixedRoleVoice(speaker, baseVoice);
        if (fixed != null) return fixed;

        if (assignments != null) {
            String key = TextRules.normalize(speaker == null ? "" : speaker);
            Map<String, String> assigned = assignments.snapshot();
            String existing = assigned.get(key);
            if (VOICE_IDS.contains(existing)) return existing;
            String preferred = VOICE_IDS.get(Math.floorMod(fallbackSlot, VOICE_IDS.size()));
            if (!assigned.containsValue(preferred)) return preferred;
            String best = preferred;
            int least = Integer.MAX_VALUE;
            for (String voice : VOICE_IDS) {
                int uses = 0;
                for (Map.Entry<String, String> entry : assigned.entrySet()) {
                    if (!entry.getKey().equals(key) && voice.equals(entry.getValue())) uses++;
                }
                if (uses < least) { best = voice; least = uses; }
            }
            return best;
        }
        return VOICE_IDS.get(Math.floorMod(fallbackSlot, VOICE_IDS.size()));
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
