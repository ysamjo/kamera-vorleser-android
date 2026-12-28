# Umsetzung und Validierung

## 28.12.2026 · Integrierte Offline-Streaming-TTS mit NeuTTS Mini 1 (1.10 / Code 18)

**NeuTTS Mini 1** (`neuphonic/neutts-mini-1`, `NeuTTS Open License 1.1`, 24 kHz Streaming, 3 native deutsche Stimmen `felix`/`lena`/`jonas`) wurde zusätzlich neben **Kartoffel-TinyVoca-v0.4** als wählbare Offline-Engine integriert:

- **Native Android-Runtime (`app/libs/neutts.aar`, 9,4 MB):** Aus `neuphonic/neutts` v2.0.0 mit NDK `28.2.13676358`, `ANDROID_API=23`, `arm64-v8a` (3 GGML-CPU-Tiers `baseline`/`a11`/`a13`), 16-KB-Page-Alignment und `NEUTTS_TELEMETRY_URL=""` (kein `TelemetryProvider`, vollständig offline) gebaut.
- **JNI-Brücke & Java-Player:** `app/src/main/cpp/neutts_jni.c` (`NEUTTS_TELEMETRY=0`, `opts.telemetry = 0`, 16-KB-Linkerflag, Streaming-Callback mit sofortigem Abbruch), `NeuTtsNative`, `NeuTtsModelStore` (atomares Entpacken aus `assets/neutts/` + `neutts-data/`), `NeuTtsVoiceCatalog` (3 DE-Stimmen + Pokopia-/Hyrule-Rollen), `NeuTtsSynthesizer` (satzweises Streaming unterhalb des 30-s-Limits, `neutts_voice_close` vor `neutts_model_close`) und `NeuTtsSpeechPlayer` (80-MB-WAV-Cache, `PcmSpeechOutput` inkl. `PlaybackParams`-Tempo mit 1,0×-Fallback).
- **UI & Engine-Wechsel:** `MainActivity` bietet unter `STIMME` und in der Engine-Auswahl nun **NeuTTS Mini 1** neben **Kartoffel TinyVoca**, **Fish Audio / Google Cloud** und **Android-TTS**; beim Wechsel wird die jeweils andere native Engine sofort freigegeben (`releaseSynthesizer()`).
- **Gated Modellgewichte:** `neutts-backbone-q8_0.gguf` (~52 MB) und `neutts-decoder-q8_0.gguf` (~29 MB) bleiben per `.gitignore` außerhalb von Git und werden für lokale Builds über `scripts/fetch-neutts-models.sh` (`HF_TOKEN` nach Lizenz-Akzeptanz) nach `app/src/main/assets/neutts/` geladen und in die lokale APK gebündelt.
- **Prüfung:** Gradle (`assembleDebug`, `lintDebug`, `testDebugUnitTest`, `assembleDebugAndroidTest`) mit 0 Lint-Fehlern und 0 `Aligned16KB`-Warnungen; separates Read-only-Review durch Gemini Neon durchgeführt und alle 5 Befunde behoben.
- **Offene Prüfgrenzen:** Bundling der `.gguf`-Gewichte (erfordert `HF_TOKEN`), On-Device-Synthese, Hörabnahme und Rollout auf das Pixel 10 Pro stehen nach dem Modell-Download noch aus.

## 27.12.2026 · Fehlende OCR-Umlautpunkte wiederherstellen (mude→müde, Kraften→Kräften)

- **Befund:** Bei kleiner Spielschrift lässt ML Kit gelegentlich beide Umlautpunkte komplett weg (z. B. `mude` statt `müde`, `Kraften` statt `Kräften`). In `TinyVocaPhonemizer` wurde `Kraften` bisher über `TinyVocaMorphology` als `kraft` + `en` (`k ʁ ˈa f t ə n`) zusammengesetzt, `mude` fiel auf `m uː d ə`. Ein Audit über alle `4.528` eindeutigen Wörter im Pokopia-Korpus, die `25` Golden-G2P-Sätze und Pokémon-/Zelda-Namen zeigte `0` Kollisionen bei eindeutiger 1-Umlaut-Wiederherstellung.
- **Umsetzung:**
  - `TinyVocaPhonemizer.recoverDroppedUmlaut(lower)`: läuft nach `known(lower)` und **vor** `TinyVocaMorphology.derive(...)`. Ersetzt bei unbekannten Wörtern (≥ 3 Zeichen, ohne Apostroph) genau ein `a→ä`, `o→ö` oder `u→ü` und übernimmt die Phoneme nur bei exakt **einem** eindeutigen Treffer in `known(...)` (Ergebnis landet im bestehenden 4096er LRU-Cache; `isWord(...)` bleibt unverändert).
  - `PronunciationDictionary.repairDroppedUmlauts(text)`: in `repairOcr(text)` ergänzt, damit auch lokales Android-TTS und `CloudSpeechRequest` `29` häufige eindeutige Umlautverluste (`mude`→`müde`, `kraften`→`kräften`, `kraftig*`, `zuruck`, `konnen`, `mussen`, `durfen`, `naturlich`, `glucklich`, `wunderschon`, `uber*`, `spater`, `fruh*`, `moglich`, `unmoglich`, `plotzlich`, `gefuhl`, `erzahlen`, `fuhlen`, `kummern`, `wunschen`, `offnen`, `gonnen`) case-preserving korrigieren; ALL-CAPS (`MUDE`, `UBER`) bleiben unberührt.
- **Tests:** `TinyVocaPhonemizerTest.recoversUniqueDroppedOcrUmlautsWithoutAffectingValidWordsOrPokemon`, `PronunciationDictionaryTest.repairsCommonDroppedUmlautWordsPreservingCase` und `CloudSpeechTest` ergänzt; Gradle-Prüfung (`assembleDebug`, `lintDebug`, `testDebugUnitTest`).
- **Offene Prüfgrenzen:** Live-Kamera-/Hörabnahme und datenerhaltender Rollout auf das Pixel 10 Pro (zuletzt offline in `adb devices -l`) stehen aus.

## 27.12.2026 · Zweite Zeile absichern & OCR-/Interjektions-Reparaturen

- **Befunde:**
  - **Fehlende 2. Zeile nach Update PR #31:** (1) Von `2.520` Einträgen in `files/story-pack/index.jsonl` sind `962` einzeilig (`text == first_line`) und `581` ohne abschließendes Satzzeichen abgeschnitten; seit der Offline-Freischaltung von Early-Prefix konnten solche unvollständigen Einträge schon nach 80 ms nur Zeile 1 starten und Zeile 2 per `awaitsOverlappingSpeech` blockieren (`1.287` saubere mehrzeilige Einträge mit Satzendezeichen bleiben zulässig). (2) `SENTENCE_END_QUIET_MS = 70 ms` und `NO_PUNCTUATION_QUIET_MS = 240 ms` waren für Pokopias Pause vor Zeile 2 zu knapp.
  - **`Ich` → `l c h`:** Serifenloses `I` wird von ML Kit als kleines `l` verlesen (`lch`, `lst`, `lhr…`); `TinyVocaNormalizer` buchstabiert unbekannte vokallose Kurzwörter (`ɛ l ts eː h aː`).
  - **`hmmm` → `h m m`:** `hm` ist im Lexikon (`h ˈə m`), `hmm`/`hmmm`/`hrm`/`hmhm`/`mhm`/`pfff` jedoch nicht → wurden buchstabiert.
  - **`kräften`:** Im TinyVoca-Lexikon ist `kräften` korrekt als `k ʁ ˈɛ f t ə n` hinterlegt; fehlende OCR-Diakritika (z. B. `Krǎften`), Ligaturen (`ﬀ/ﬁ/ﬂ/ﬅ`) sowie das Lehnwort `craften` (`k ʁ aː f t ə n`) können jedoch falsch klingen.
- **Umsetzung:**
  - `DialogueStability`: `ANALYSIS_INTERVAL_MS = 80 ms` beibehalten; `SENTENCE_END_QUIET_MS` `70 → 150 ms`, `NO_PUNCTUATION_QUIET_MS` `240 → 310 ms`.
  - `StoryAudioIndex.matchEarlyPrefix`: verlangt `isCompleteMultiLineEntry(...)` (echter Folgetext ≥ 5 Zeichen und ≥ 1 zusätzliches Wort sowie Satzendezeichen `.!?…`); `matchFull` bleibt unverändert.
  - `PronunciationDictionary`: `repairOcrUmlauts` um weitere a/o/u-Diakritika (`ǎ/ą/ȧ/ạ`, `ǒ/ǫ/ȯ/ọ`, `ǔ/ų/ụ` inkl. Großbuchstaben) und Ligaturen (`ﬀ/ﬁ/ﬂ/ﬃ/ﬄ/ﬅ/ﬆ`) erweitert; neues case-sensitives `repairOcrLeadingL` (`lch`→`Ich`, `lst`→`Ist`, `lhr*`→`Ihr*`, `lhm`/`lhn*`/`lmmer`/`lns`/`ldee*`/`lrgend*`), `repairOcr`, Interjektions-Normalisierung (`hmm`/`hmmm`/`hrm`/`mhm`→`hm`, `hmhm`→`hm hm`, `pfff`→`puh`) sowie `craften`→`Kräften`, `gecraftet`→`gekräftet`.
  - `CloudSpeechRequest`: nutzt jetzt `PronunciationDictionary.repairOcr(text)`.
- **Tests:** `DialogueStabilityTest`, `SpeakerLabelsTest`, `StoryAudioIndexTest`, `PronunciationDictionaryTest`, `TinyVocaPhonemizerTest` und `CloudSpeechTest` angepasst/ergänzt; Gradle-Prüfung (`assembleDebug`, `lintDebug`, `testDebugUnitTest`).
- **Offene Prüfgrenzen:** Zum Prüfzeitpunkt war das Pixel 10 Pro nicht per ADB erreichbar (`adb devices -l` zeigte nur den Google TV Streamer). Live-Kamera-/Hörabnahme (zweite Zeile, `Ich`, `hmmm` und Klangprüfung von `Kräften` vs. `craften`) sowie der datenerhaltende `adb install -r`-Rollout stehen aus.

## 26.12.2026 · Früherer Vorlesestart & Pre-Erkennung im Offline-/TinyVoca-Modus

- **Befund:** Auf dem Pixel 10 Pro ist TinyVoca aktiv (`cloudSpeechEnabled = false`), obwohl das komplette Hauptstory-Pack (`Domtendo #1–#28`, `2.520` Einträge) unter `files/story-pack/` liegt und geladen wird. Da alle Story-Pack-Lookups in `MainActivity` an `cloudSpeechEnabled` gekoppelt waren, blieb die Pre-Erkennung (Early-Prefix) im TinyVoca-Modus ungenutzt. Zudem nutzte `applyAnalysis` für `DialogueStability` `analysis.now` (nach ML Kit) statt `frameStartedAt`; bei schwankender ML-Kit-Laufzeit konnte ein zweiter Frame knapp unter `120 ms` fallen und unnötig auf einen dritten Frame warten.
- **Umsetzung:**
  - `DialogueStability`: `ANALYSIS_INTERVAL_MS` `120 → 80 ms`, `SENTENCE_END_QUIET_MS` `120 → 70 ms` (bewusst unter `ANALYSIS_INTERVAL_MS` als Jitter-Schutz) und `NO_PUNCTUATION_QUIET_MS` `420 → 240 ms`. Zwei identische OCR-Frames bleiben Pflicht.
  - `MainActivity.applyAnalysis`: `clearPendingStoryIfStale`, `dialogueStability.accept` und `earlyPrefixStability.accept` nutzen jetzt `frameStartedAt`.
  - Pre-Erkennung (`StoryAudioIndex.matchEarlyPrefix`) läuft im `POKOPIA`-Profil nun auch ohne Cloud-TTS (`submitEarlyPreRecognizedText` spricht den vorerkannten Volltext über TinyVoca/lokales TTS und sperrt ihn per `DialogueHistory`). Im Cloud-Modus bleibt die `.ogg`-Wiedergabe unverändert; die Cloud-Volltext-Lookups (`applyAnalysis`, `readNow`) prüfen nun ebenfalls `gameProfile == GameProfile.POKOPIA`.
- **Tests:** `DialogueStabilityTest` (inkl. Jitter-Schutz-Assertion `ANALYSIS_INTERVAL_MS > SENTENCE_END_QUIET_MS`) und `StoryAudioIndexTest.offlineEarlyPrefixWithUncertainSpeakerPreventsDuplicateAfterConfirmation` ergänzt; Build, Lint und Unit-Tests per Gradle geprüft.
- **Offene Prüfgrenzen:** Reale Live-Kamera- und Hörabnahme vor der Switch 2 für Early-Prefix-Frühstart, Typewriter-Ruhezeit (`240 ms` ohne Satzzeichen) und tatsächliche Startlatenz auf dem Pixel 10 Pro steht nach Rollout aus.

## 25.12.2026 · OCR-Umlaut-Diakritika vor TTS reparieren

- **Befund:** Im TinyVoca-Lexikon (`lexicon.dlex`) sind `ändern` (`ˈɛ n d ɐ n`) und `schön` (`ʃ ˈøː n`) exakt hinterlegt. Im Live-Logcat traten jedoch ML-Kit-Verlesungen wie `Sãckchen`, `Hauptmenú` und `Hauptmenů` auf; `TinyVocaNormalizer` (`DE_WORD = [A-Za-zÄÖÜäöüß]`) überspringt solche Zeichen, sodass Wörter zerfallen oder buchstabiert werden.
- **Umsetzung:** `PronunciationDictionary.repairOcrUmlauts(...)` ersetzt typische Diakritika-Verwechslungen auf `a`/`o`/`u` (Groß-/Kleinschreibung) direkt nach `NFC`-Normalisierung in `ä`/`ö`/`ü` (`ÃÂÅÀÁĀĂ`→`Ä`, `ÕÔÒÓŌŎ`→`Ö`, `ŨÛÙÚŮŪŬ`→`Ü` inkl. Kleinbuchstaben) — für TinyVoca, lokales Android-TTS und via `CloudSpeechRequest` auch für Cloud-TTS. `Ø`/`ø` (Durchmesser/Durchschnitt), Akzente auf `e`/`E` (`Pokémon`, `Pokéball`, `Pokédex`) und `TinyVocaNormalizer` bleiben unverändert.
- **Tests:** `PronunciationDictionaryTest.repairsOcrUmlautDiacriticsForGermanSpeech` und `TinyVocaPhonemizerTest.phonemizesAendernAndSchoenAndRepairedOcrUmlauts`.
- **Offene Prüfgrenzen:** Hörabnahme mit realen Dialogen (insbesondere `ändern`/`schön` und gewählter TinyVoca-Stimme) auf dem Pixel 10 Pro steht nach Rollout aus.

## 25.12.2026 · Story-Zone und Blasenabtastung für Handheld-Kameraposition erweitert (KAV-09)

- **Live-Logcat-Befund (25.12.2026, 10:55):** Beim normalen Halten vor TV/Switch lagen echte weiße Pokopia-Sprechblasen (`Corasonn`: `"Ach, natürlich...! Man isst…"`, `"das Innere!"`, `"Oh! Für dieses hier zum Beis…"`) bei `cx = 0.18–0.31`, `vy = 0.69–0.73` und wurden gegen die enge `POKOPIA`-Zone (`cx = 0.21–0.79`, `cy = 0.74–0.98`) als `OUT` verworfen.
- **Umsetzung:**
  - `GameProfile.POKOPIA`: auf `cx ∈ [0.10, 0.90]`, `cy ∈ [0.54, 0.98]` (`minCompanionY = 0.44f`) erweitert; `grayNeedsSpeakerLabel` bleibt `true`.
  - `GameProfile.GENERIC_LOWER_THIRD`: auf `cx ∈ [0.08, 0.92]`, `cy ∈ [0.45, 0.98]` (`minCompanionY = 0.35f`) erweitert (umfasst `POKOPIA` weiterhin vollständig).
  - `BubbleAppearance.sampleRegion(...)` klemmt nur dann an `0.21*w` / `0.79*w`, wenn die Zeile selbst darin liegt; weiter außen gefilmte Zeilen erhalten einen `lineHeight`-Rand um ihren eigenen Text. `isCharacterLabel(...)` schließt zusätzlich `details`, `tageszeit`, `wetter`, `größe` und `habitat` aus.
  - `activity_main.xml`: goldene Story-Zone an `POKOPIA` angeglichen (`0.54`, `0.10–0.90`).
- **Tests:** `GameProfileTest`, `PreviewCoordinatesTest` und `BubbleAppearanceTest` angepasst/ergänzt; historische 16:9-Referenztests in `BubbleReferenceTest` bleiben unverändert grün.
- **Offene Prüfgrenzen:** Live-Kamera- und Hörabnahme im Handheld-Abstand (weiße Dialoge + Habitat-/Menü-Abweisung) auf dem Pixel 10 Pro steht nach Rollout aus.

## 25.12.2026 · Pokémon-Namensschild in der Story-Zone nicht mitvorlesen

- **Live-Logcat-Befund (25.12.2026, 10:36–10:37):** Fiel das Namensschild (`Garstella`, `Knirfish`, `Robball` bei `cy = 0.68–0.69`, `vy = 0.73–0.74`) selbst in `isInStoryRegion` + `bubbleSurface`, landete es in `storyLines`. `detectSpeaker` verwarf den Treffer von `detectSpeakerNearStory` wegen `if (!isStoryLine) return relative;`, sodass `detectedSpeaker` `null` blieb und der Name mitvorgelesen wurde (`lines=2 speaker=null txt="Garstella Verwandelst d-du d…"`).
- **Umsetzung:**
  - `SpeakerLabels.isTopmostSpeakerInStory(candidate, storyLines, frameWidth)` bestätigt reine Namensschilder (via `StoryCompanionLines.isPlainSpeakerLabel`) auch innerhalb von `storyLines`, sofern sie ganz oben stehen und mindestens eine Dialogzeile darunter liegt.
  - `MainActivity.detectSpeaker(...)` wählt als `reference` bevorzugt die oberste/linkste Nicht-Namensschild-Zeile und lässt den Treffer aus `detectSpeakerNearStory(...)` (bereinigt um abschließende `:`/`：`) zu, wenn `isTopmostSpeakerInStory` greift; das anschließende `storyLines.removeIf(...)` entfernt den Namen zuverlässig und ordnet die Pokémon-Stimme zu. `isShortSpeakerName(...)` delegiert konsistent an `StoryCompanionLines.isPlainSpeakerLabel(...)`.
- **Tests:** Zwei neue Tests in `SpeakerLabelsTest` (`recognizesTopmostPlainSpeakerLabelInsideStoryLines`, `rejectsSingleLineDialogueWordsAndNonTopmostLabels`).
- **Offene Prüfgrenzen:** Live-Kamera- und Hörabnahme mit `Garstella`/`Knirfish`/`Robball`-Dialogen auf dem Pixel 10 Pro steht nach Rollout aus.

## 25.12.2026 · Feste Systemstimme für blaue Pokopia-Dialoge

- **Befund:** Blaue Pokopia-Systemboxen durchliefen wie helle Tierdialoge `detectSpeaker(...)` und `speakerTracker.observe(...)`, sodass OCR-Text oberhalb der Box oder die vorherige Figur die Systemstimme verdrängen konnten.
- **Umsetzung:**
  - `BubbleAppearance.isSystemBlue(int[] pixels)` trennt dunkelblaue Systemboxen (`b > 70`, `b > r + 40`, `b > g + 16`, Median-Helligkeit `≤ 165`) von kühl-bläulich gefilmten weißen Tierdialogen (`RGB(200, 215, 248)` o. ä.).
  - `MainActivity` trägt `systemBlue` über `SurfaceSample`, `OcrLine` und `RescueCandidate` mit. Im `POKOPIA`-Profil erhalten vollständig systemblaue Dialoge fest `NARRATOR` (`Erzähler`), setzen `speakerTracker` zurück und entfernen keine Zeile als vermeintliches Namensschild; `speakerUncertain` bleibt dabei `false`. `GENERIC_LOWER_THIRD` und weiße/kühl-bläuliche Tierdialoge behalten die normale Sprechererkennung.
- **Tests:** `BubbleAppearanceTest.systemBlueDistinguishesDarkSystemBoxFromCoolWhiteDialogue` sowie `isSystemBlue`-Prüfungen in `BubbleReferenceTest` für `BLUE`- und `GRAY`-Referenzframes (100 % und 80 % Belichtung).
- **Offene Prüfgrenzen:** Live-Kamera- und Hörabnahme mit echten blauen Systemdialogen und kühl gefilmten Tierdialogen auf dem Pixel 10 Pro steht nach Rollout aus.

## 25.12.2026 · Erste Dialogzeile oberhalb der Story-Zone-Kante mitnehmen (KAV-09)

- **Live-Logcat-Befund auf dem Pixel 10 Pro (`2410×1080`, `PokopiaTts`):** Bei 2-zeiligen Pokopia-Dialogen (z. B. `Flunschlik`: „Schon wild… Ich bin ja so, …“ / „Da sehen mich die meisten…“) lag Zeile 1 im `1280×720`-Analysebild bei `cy ≈ 0.69` → nach `PreviewCoordinates.toPreviewFraction` exakt auf der oberen Kante `vy = 0.74` von `GameProfile.POKOPIA`. Schon minimale Kamerabewegung oder `row 0` im oberen Blasenrand/Namens-Pill ließ Zeile 1 als `outsideZone`/`surfaceNone` fallen, sodass Zeile 2 stabil wurde und allein vorgelesen wurde (`lines=1`, `Dialog angenommen`).
- **Umsetzung:**
  - `GameProfile.inCompanionZone(...)` erweitert die Suchzone ausschließlich für Begleitzeilen um `0.10` nach oben (`POKOPIA`: `0.64–0.98`, `GENERIC_LOWER_THIRD`: `0.45–0.98`); `inZone(...)` bleibt unverändert.
  - Neue Android-freie Klasse `StoryCompanionLines`: prüft geometrische Zugehörigkeit (gleiche Schriftgröße, direkt oberhalb oder selbe visuelle Zeile), schließt reine Namensschilder (`isPlainSpeakerLabel`) aus und bietet `inwardSampleBox(...)` gegen Rand-/Namens-Pill-Treffer in `row 0`.
  - `MainActivity.analyze(...)` rettet nach dem ersten Durchlauf nur Kandidaten, die an eine bereits bestätigte `OcrLine` passen und dieselbe bestätigte `Surface` (`BLUE`/`GRAY`/`OUTLINED`) teilen; gerettete `GRAY`-Zeilen werden weiterhin in `grayLines` geführt und `detectSpeaker(...)` läuft erst danach. `OCR-Story` loggt zusätzlich `rescued=` sowie bei `lines=1` mit verworfenen Zeilen `out=`, `none=` und `samples=[...]`.
- **Tests:** `StoryCompanionLinesTest` (6 Tests) und `GameProfileTest.companionZoneExtendsUpwardWithoutChangingPrimaryZone`; Debug-Build, Lint und Unit-Tests per Gradle geprüft.
- **Offene Prüfgrenzen:** Live-Kamera- und Hörabnahme mit mehrzeiligen Pokopia-Dialogen auf dem Pixel 10 Pro nach Rollout steht unmittelbar aus; Unit-Tests ersetzen keinen realen Kameratest.

## 21.12.2026 · Story-Zone-Mapping (`fillCenter`), dynamisches `aboveY` & OCR-Diagnose-Logging (KAV-09 / KAV-16)

- **Gerätebefund auf dem Pixel 10 Pro (`2410×1080`, `2.23:1`, TinyVoca aktiv):** `Probehören` synthetisierte und spielte beide Test-WAVs erfolgreich lokal ab (`files/tinyvoca-cache/`), während echte Pokopia-Dialoge (`Zirpeise`, `Gierspenst`, `Dieses Habitat …`) im `1280×720`-Analysebild bei `cy = 0.68–0.73` lagen und wegen des vertikalen `PreviewView.FILL_CENTER`-Crops gegen `minCenterY = 0.74` als `outside` verworfen wurden.
- **Umsetzung:**
  - `PreviewCoordinates.toPreviewFraction(...)` bildet `ImageAnalysis`-Koordinaten über `FILL_CENTER` exakt auf sichtbare `PreviewView`-Koordinaten ab; `MainActivity` hält die Preview-Größe thread-safe als atomaren `volatile Size`-Snapshot (`OnLayoutChangeListener`) und prüft Zentrum sowie Zeilenunterkante gegen `gameProfile.inZone(...)`.
  - `BubbleAppearance.sampleRegion(...)` setzt `aboveY` dynamisch oberhalb der Zeile (`Math.min(0.68*h, Math.max(0, top - Math.max(3*lineHeight, 0.09*h)))`), damit höher liegende Dialogzeilen ihren Kontrast oberhalb der Blase messen; alle 16:9-Referenz-Fixtures bleiben unverändert (`aboveY = 734`).
  - Kompaktes lokales `Log.d`/`Log.i`/`Log.w` unter Tag `"PokopiaTts"` für OCR-Filter, Skip-Gründe und TinyVoca-Warmup/Ablehnungen.
- **Offene Prüfgrenzen:** Live-Bestätigung mit echtem Pokopia-Dialog vor der Kamera auf dem Pixel 10 Pro nach Rollout steht unmittelbar aus; Unit-Tests ersetzen keine reale Kamera-/Hörabnahme.

## 18.12.2026 · Integrierte Offline-TTS mit Kartoffel-TinyVoca-v0.4 (1.9 / Code 17)

**Kartoffel-TinyVoca-v0.4** (`SebastianBodza/Kartoffel-TinyVoca-v0.4`, CC-BY-4.0, 73 saubere deutsche Stimmen, 24 kHz) wurde komplett offline in die Android-APK integriert — ohne Cloud, ohne Server und ohne `espeak-ng`:

- **ONNX-Export & Assets (`50,5 MB` unter `app/src/main/assets/tinyvoca/`):** `encoder.onnx` (15,4 MB, MatMul-INT8), `decoder.onnx` (25,0 MB, MatMul-INT8 inkl. 2-Step Rectified Flow), `vocoder.onnx` (4,2 MB, FP16-Gewichte), `g2p.onnx` (1,2 MB, FP16-Gewichte) sowie das front-kodierte zlib-geblockte Lexikon `lexicon.dlex` (4,7 MB, 699.944 Wörter) und die kleinen `dizione`-Regeltabellen.
- **Reiner Java-17-Port von `dizione`:** `TinyVocaSymbols`, `TinyVocaLexicon` (LRU-Blockcache), `TinyVocaMorphology`, `TinyVocaNormalizer` (inkl. überlaufgeschützter Zahlen-/OCR-Ziffernverarbeitung), `TinyVocaPhonemizer` (4096er LRU-Wortcache) und `TinyVocaOnnxG2p`.
- **Android-Runtime & 16-KB-Alignment:** `onnxruntime-android:1.21.1` (16-KB-Page-aligned für `arm64-v8a` / Pixel 10 Pro; `minSdk 23` bleibt über `tools:overrideLibrary` und Laufzeitprüfung `SDK_INT >= 24` erhalten). `TinyVocaModelStore`, `TinyVocaSynthesizer`, `TinyVocaSpeechPlayer` (eigener 80-MB-WAV-Cache, idempotentes `close()`, `releaseSynthesizer()` bei Engine-Wechsel) und `TinyVocaVoiceCatalog` (73 Stimmen, 15 Pokopia- + Hyrule-Rollen).
- **Verifiziert:**
  - **25/25 Golden-G2P-Tests** (100 % identische Token-IDs und Stress-Vektoren wie Python `dizione`).
  - **End-to-End JVM-ONNX-Synthese** (`TinyVocaSynthesizerTest`): `4,83 s` deutsches 24-kHz-Audio in `181 ms` (`26,7×` Echtzeit auf Mac-CPU), inkl. dynamischer Satzlängen, Stimmenwechsel und 15-stelliger Ziffernfolge.
  - **Vollständige Gradle-Matrix** (`assembleDebug`, `assembleRelease`, `bundleDebug`, `bundleRelease`, `lintDebug`, `lintRelease`, `testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebugAndroidTest`): **156 Unit-Tests** ohne Fehler/Skips, **0 Lint-Fehler** und **0 `Aligned16KB`-Warnungen**.
  - **Separates Multi-CLI-Review** (Read-only via `free-pi-cli`): alle 4 Blocker und priorisierte Minors behoben und mit Regressionstests abgesichert.
- **Offene Prüfgrenzen:** Zum Prüfzeitpunkt war kein Android-Gerät per ADB verbunden; On-Device-Synthesedauer, Hörabnahme und `TinyVocaOfflineTest` auf dem Pixel 10 Pro stehen noch aus (`ANDROID_SERIAL=<Gerät> ./scripts/test-device.sh`).

## 25.11.2026 · Zelda-Design bei bestätigtem Sprecher (1.6.8 / Code 15)

Bei bestätigtem, normalisiertem Sprecher `Zelda` wechseln Kopfzeile, Emblem,
Dialogkarte, Story-Zone, Statusflächen und Bedienelemente zu einem grün-goldenen
Hyrule-Design. Die Kopfzeile zeigt `HYRULE`, das Emblem die Triforce. Ein einzelner
abweichender OCR-Sprecherkandidat löst keinen Wechsel aus; die bestehende
Sprecherplausibilisierung bleibt maßgeblich. Ohne Zelda oder bei einem anderen
Sprecher wird das normale Pokopia-Design vollständig wiederhergestellt. Layout,
Kamera, OCR, TTS und Bediensemantik bleiben unverändert.

Drei JVM-Tests prüfen Normalisierung, den stabilen Sprecher sowie den Normalzustand.
Der UI-Test durchläuft denselben produktiven OCR-Sprecherpfad mit kontrollierten
Sprecherkandidaten. Er vergleicht gerenderte Hintergründe, Embleme und Akzente und
prüft Titel, Farben, Kontrast, Barrierefreiheit, Einzelabweichung, Bestätigung,
Wechsel zu Pikachu, neuen Dialog ohne Label sowie den Reset über Pause. Cloud-TTS
und lokale Sprachausgabe werden für den Test isoliert; vorhandene Einstellungen
werden vollständig wiederhergestellt. Die Kamera darf starten, jedoch laufen
sämtliche Assertions synchron auf dem Main Thread, sodass asynchron gepostete
OCR-Ergebnisse nicht zwischen die Messungen gelangen können. Die vollständige
Debug-/Release-Matrix für APKs, Bundles, Lint und Unit-Tests war erfolgreich: je
**130 Unit-Tests** ohne Fehler, Errors oder Skips; Lint je **0 Fehler und 59
Warnungen**, ohne neue Baseline oder Unterdrückung. Die gesamte
Instrumentation-Suite bestand auf dem Android-34-Emulator mit **13/13 Tests und
0 Skips**. Normalansicht und Zelda-Ansicht wurden dort auch visuell geprüft.

Der datenerhaltende Rollout auf das bestätigte Pixel 10 Pro steht noch aus, da es
zum Prüfzeitpunkt nicht per WLAN-ADB erreichbar war. Die Erkennung eines echten
Zelda-Namensschilds vor laufender Kamera und die subjektive Gestaltungsabnahme sind
weiterhin offen; der UI-Test ersetzt diese Geräteabnahme nicht.

## 24.11.2026 · Vollständige Hauptstory (Domtendo #1–#28) mit Fish Audio

Nach Wegfall der YouTube-Bot-Prüfung wurden die fehlenden Hauptstory-Folgen `#20–#28` nachgezogen und das kombinierte Pack über inhaltsbewusstes Resume (`load_previous_index` / `select_render_todo` in `scripts/story-pack/render_pack.py`) in `Archiv/story-pack/pack-pokopia-fish` erweitert:

- **Vollständige Hauptstory-Extraktion (`#1–#28`):** Alle `28` Hauptstory-Folgen (`Domtendo #1–#28`, bis Story-Ende) mit `0` OCR-Fehlern extrahiert; Videos nach Extraktion gelöscht.
- **Bereinigter Gesamtkorpus & Inkrementeller Fish-Lauf (`s2.1-pro-free`):** `2.942` Rohdialoge → `77` Rauschen entfernt, `345` Duplikate zusammengeführt → **`2.520` eindeutige Dialoge** (`162.871` Zeichen) über **`13` aktive Pokopia-Rollen** aus dem `15`-Stimmen-Katalog (`Erzähler / System` 1462, `Professor Tangoloss` 559, `Schiggy & Flinke` 165, `Scherox & Handwerker` 68, `DJ Rotom & Technik` 52, `Bisasam-Linie` 51, `Driftlon & Geister` 43, `Onix & Legendäre` 26, `Relaxo & Gemütliche` 25, `Felori & Elegante` 25, `Plinfa & Kleine` 22, `Glumanda-Linie` 16, `Schlappchu` 6). Dabei wurden `1.585` unveränderte `.ogg`-Dateien wiederverwendet und `935` neue bzw. geänderte Einträge gerendert (`0` Fehler, `22/22` Python-Unit-Tests).
- **Audio-Umfang & Stichprobe:** `2.520` Opus-Dateien ohne Temp-Reste (**`41,45 MB` Audio** / `43.464.007` Bytes, `47 MB` Paketordner); `ffprobe` bestätigte 48-kHz-Opus (`dlg_1600.ogg` `2,88 s`, `dlg_2520.ogg` `6,97 s`).
- **Geräte-Rollout & Kaltstart (`Pixel_10_Pro`):** `push-pack.sh` übertrug alle `2.520` Einträge per `run-as` nach `files/story-pack/` (`2.520` Indexzeilen + `2.520` `.ogg`-Dateien bestätigt, Keystore/`no_backup` unberührt); beim App-Kaltstart bestätigte Logcat **`D PokopiaTts: Story-Pack geladen: 2520 Einträge`**.
- **Offene Grenzen:** Postgame-/DLC-Livestreams (`#29–#34`) bleiben optional außen vor; die reale Live-Kamera-/Hörabnahme (Early-Prefix-Frühstart + Cache-Treffer) direkt vor der Switch 2 steht noch aus.

## 23.11.2026 · Produktives 19-Folgen-Story-Pack mit Fish Audio

Mit bereitgestelltem Fish-Audio-Zugang (nur per Umgebungsvariable übergeben, nicht gespeichert) wurden alle `1.594` eindeutigen Dialoge aus Domtendo `#1–#19` in `Archiv/story-pack/pack-pokopia-fish` gerendert:

- **Modell & Umfang:** Im 3-Dialog-Smoke-Test (`--limit 3`) lief `drama-3`; beim Gesamtlauf über `1.594` Dialoge (`99.825` Zeichen, `10` aktive Rollen aus dem `15`-Stimmen-Katalog) griff der automatische HTTP-402-Fallback auf `s2.1-pro-free` (`3` wiederverwendet, `1.591` neu gerendert, `0` Fehler).
- **Audio-Ausgabe & Stichprobe:** `index.jsonl` und `audio/` umfassen jeweils `1.594` Einträge ohne Temp-Reste (`26,23 MB` Audio / `27.508.155` Bytes, `30 MB` Paketordner); `ffprobe` bestätigte 48-kHz-Opus (`dlg_0001.ogg` `4,00 s`, `dlg_0010.ogg` `8,55 s`, `dlg_1594.ogg` `5,34 s`).
- **Gerätestatus (`Pixel_10_Pro`):** Nach erneutem WLAN-ADB-Connect (`adb-5C230DLCH003RC-wFPUab._adb-tls-connect._tcp`) übertrug `push-pack.sh` das vollständige `pack-pokopia-fish` per `run-as` ohne Keystore-Eingriff (`1.594` Zeilen in `files/story-pack/index.jsonl` und `1.594` `.ogg`-Dateien in `files/story-pack/audio/` auf dem Gerät bestätigt). `am force-stop` und `am start -n de.stegmann.kameravorleser/.MainActivity` liefen anschließend an; vor der 4 Sekunden später angesetzten `logcat -d`-Auslese trennte sich WLAN-ADB jedoch erneut, sodass der `Story-Pack geladen`-Logeintrag für dieses Paket noch nicht ausgelesen werden konnte.
- **Verbleibende Grenzen:** Bestätigter Logcat-Kaltstartnachweis für `pack-pokopia-fish`, Nachreichen der Folgen `#20–#28` nach lösbarer YouTube-Bot-Prüfung sowie reale Live-Kamera-/Hörabnahme vor der Switch 2.

## 23.11.2026 · 19-Folgen-Story-Pack (Domtendo #1–#19) und Playlist-Batch-Pipeline

Für den Ausbau über mehrere Episoden wurden `scripts/story-pack/extract_script.py` (`--delete-video`, `try...finally`-Cleanup für `frames/`), der resumable Playlist-Runner `scripts/story-pack/extract_playlist.py` sowie `scripts/story-pack/render_pack.py` (Bigram-/Exakt-Deduplizierung, Fish-Audio-Retry/Backoff und `role_counts`) erweitert und mit `21/21` Python-Unit-Tests geprüft:

- **Playlist-Extraktion (Domtendo #1–#19):** Alle `19` Folgen vollständig und mit `0` OCR-Fehlern extrahiert (`Archiv/story-pack/domtendo-001` bis `domtendo-019`); temporäre Frames und heruntergeladene Videos wurden nach Erfolg gelöscht.
- **Bereinigtes 19-Folgen-Pack (`macos-say` + Opus 28 kbps):** `1.868` Rohdialoge → `58` Rauscheinträge entfernt, `216` Duplikate zusammengeführt → **`1.594` eindeutige Dialoge** (`99.825` Zeichen) über `10` aktive Pokopia-Rollen (`Erzähler / System` 863, `Professor Tangoloss` 438, `Schiggy & Flinke` 78, `Scherox & Handwerker` 60, `Bisasam-Linie` 51, `Driftlon & Geister` 43, `Plinfa & Kleine` 22, `Relaxo & Gemütliche` 19, `Glumanda-Linie` 16, `Schlappchu` 4), belegt **`22,35 MB` Audio** (`23.431.523` Bytes, `26 MB` Paketordner).
- **Geräteprüfung (`Pixel_10_Pro`, `adb-5C230DLCH003RC-wFPUab._adb-tls-connect._tcp`):** `push-pack.sh` übertrug per `run-as` alle `1.594` Einträge (`index.jsonl` + `audio/`) ohne Keystore-/Deinstallations-Eingriff nach `files/story-pack/`; beim App-Kaltstart bestätigte Logcat `D PokopiaTts: Story-Pack geladen: 1594 Einträge`.
- **Offene Grenzen:** Ab Folge `#20` (`yrOzR56G3ic`) verlangte YouTube eine anonyme Bot-Prüfung (`Sign in to confirm you're not a bot`), weshalb `#20–#28` ohne Umgehung pausiert wurden (resumable nachholbar über `extract_playlist.py --start 20 --end 28`). Das produktive Fish-Audio-Drama-3-Rendering bleibt mangels `FISH_API_KEY` offen; die akustische Live-Kamera-Abnahme vor der Switch 2 steht weiterhin aus.

## 22.11.2026 · Story-Pack-Renderer, Geräte-Push und Startlatenz auf dem Pixel 10 Pro

Für Meilenstein 3 wurden der Offline-/Cloud-Pack-Renderer (`scripts/story-pack/render_pack.py`), das sichere Übertragungsskript (`scripts/story-pack/push-pack.sh`) und der On-Device-Test `LocalPlaybackFastPathTest` ergänzt und auf dem **Pixel 10 Pro** (`adb-5C230DLCH003RC-wFPUab._adb-tls-connect._tcp`) verifiziert:

- **Bereinigtes Folge-1-Pack (`macos-say` + Opus 28 kbps):** Aus `162` rohen OCR-Einträgen wurden `6` Rauscheinträge gefiltert und `7` Duplikate nach Sprecher-Bereinigung zusammengeführt → **`149` Dialoge** (`9.423` Zeichen), belegt **`2,04 MB`** Audio (`2,4 MB` inkl. Index/Manifest).
- **Gerätetest per `scripts/test-device.sh` (`adb install -r` ohne Deinstallation):**
  - `LocalPlaybackFastPathTest` (2/2 bestanden in `1,21 s`): **Opus-Startlatenz `71 ms`**, **24-kHz-WAV-Startlatenz `52–54 ms`**; beide Dateien bleiben nach Wiedergabe erhalten.
  - Gesamte Instrumentation-Suite: `9/12` Tests bestanden (`BundledOcrSmokeTest` 1, `CloudVoiceSettingsTest` 3, `LocalPlaybackFastPathTest` 2, `PcmSpeechOutputTest` 3); die `3` Tests in `LifecycleSmokeTest` wurden wegen gesperrtem Bildschirm (`Assume.assumeTrue("Gerät muss wach und entsperrt sein")`) übersprungen.
- **Pack-Push & App-Start:** `push-pack.sh` übertrug alle `149` Einträge nach `files/story-pack/` ohne Keystore-Zugriff; beim Kaltstart von `MainActivity` meldete Logcat `Story-Pack geladen: 149 Einträge`.
- **Offen:** Produktives Rendern eines vollständigen Walkthroughs mit `FISH_API_KEY` (Drama 3) sowie reale Live-Kamera-Abnahme (Early-Prefix-Frühstart + Cache-Wiederholung) direkt vor der Switch 2.

## 22.11.2026 · Lokaler Story-Pack-Unterbau, Early-Prefix-Start und Audio-Cache

Für Meilenstein 2 wurde der App-Unterbau für lokale Wiedergabe ohne Cloud-Wartezeit ergänzt:

- **`StoryAudioIndex` + `StoryTextAssembler.firstLine`:** Lädt ein optionales lokales Pack unter `<filesDir>/story-pack/index.jsonl` asynchron im Hintergrund (mit Schutz gegen fehlende Audiodateien und Pfad-Traversal). Bietet exaktes/unscharfes Volltext-Matching sowie eindeutiges Early-Prefix-Matching auf Zeile 1 (mindestens 25 Zeichen oder 4 Wörter, zweifache Bestätigung via `PrefixStability`). Bei einem Frühstart trägt `MainActivity` den vollständigen Zieltext des Pack-Eintrags in `DialogueHistory` ein, damit das Fertigtippen von Zeile 2/3 keine zweite Sprachausgabe auslöst.
- **`SpeechAudioCache` + `CloudSpeechPlayer`:** Persistenter lokaler LRU-Cache unter `<filesDir>/tts-cache` (max. 150 MB). Bei Cache-Treffern oder Story-Pack-Dateien spielt `CloudSpeechPlayer` direkt lokal über `MediaPlayer` ab, ohne temporäre Cache-/Pack-Dateien bei `release()` zu löschen. Live-Fish-Streams werden parallel verlustfrei als 24-kHz-Mono-WAV mitgeschnitten und erst nach vollständigem Empfang atomar gespeichert; abgebrochene Streams verwerfen ihre temporäre Datei. Google-Backup-MP3s werden ebenfalls gecacht. Der explizit gewählte Offline-TTS-Modus (`!cloudSpeechEnabled`) bleibt unverändert.

**Verifiziert per JVM-Unit-Tests (127 Tests, 0 Fehler/Skips):**
- `StoryAudioIndexTest` (6 Tests): JSONL-Parsing mit Umlauten/Escapes, Path-Traversal- und Fehlpfad-Abwehr, Volltext-/Fuzzy-Treffer, Early-Prefix-Qualifikation und Kollisionsschutz, Zusammenspiel mit `DialogueHistory` sowie `PrefixStability`.
- `SpeechAudioCacheTest` (5 Tests): deterministische Cache-Keys, Google-MP3-Speicherung und WAV-Priorisierung, gültiger 44-Byte-WAV-Header beim PCM-Mitschnitt, Aufräumen abgebrochener Mitschnitte sowie LRU-Bereinigung.
- `StoryTextAssemblerTest` (4 Tests, davon 1 neu für `firstLine`).

**Offene Geräteprüfungen (für Meilenstein 3):** Reale `MediaPlayer`-Startlatenz auf dem Pixel, Übertragen eines gerenderten Story-Packs nach `<filesDir>/story-pack/` sowie Praxistest von Early-Prefix-Start und Live-Cache-Wiederholung vor echter Kamera.

## 20.11.2026 · OCR-Nachverarbeitung auf Worker (1.8 / Code 16)

`handleRecognizedText` wurde zerlegt, um die OCR-Postverarbeitung von Main Thread zu trennen:

- **Worker (`analysisExecutor`, SingleThreadExecutor):** `analyze()` — YUV→RGB-Sampling,
  `bubbleSurface`-Farbprüfungen pro Zeile, Sprecherkandidaten, Assembling, Confidence.
  Rückgabe: `RecognitionAnalysis`.
- **Main:** `applyAnalysis()` — `SpeakerLabels.Tracker`-Observe, UI-Updates
  (`speakerText`/`recognizedText`/`confidenceText`/Status), Stability, Historie,
  TTS-Übergabe (`submitDialogue` → `speak` → `textToSpeech.speak`).
- **Worker-Timing-Log:** `OCR-Postverarbeitung X ms` (Logtag `PokopiaTts`).
- **Frame-Lebenszyklus:** `FrameRelease` schließt nach Abschluss von `applyAnalysis`;
  bildabhängige Prüfungen laufen vor der Freigabe (KAV-05 DoA).

Akzeptanz (KAV-05): Keine spürbaren UI-Hänger bei längeren OCR-Texten; Zustandsupdates
in korrekter Reihenfolge; keine veralteten Frame-Ergebnisse nach Neustart.
Gerätetest auf Pixel 10 Pro: Analysezeit per `OCR-Postverarbeitung X ms` dokumentieren,
Reaktionszeit ("Frame → last stable text → onStart") dokumentieren, vergleichbar mit
Referenzmessungen. Definition of Done: Build (Mac/JDK 21)
`:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` sauber; `git diff --check` OK.

## 20.11.2026 · Spielprofile – Erkennung für andere Spiele mit Sprechblasen im unteren Drittel (1.7 / Code 15)

Die Story-Erkennung wurde auf weitere Spiele erweitert, in denen Sprechblasen im
unteren Drittel erscheinen (Beispiel Zelda Ocarina of Time).

- Neue Android-freie Klasse `GameProfile`:
  - `POKOPIA` (Standard): Literale wie `BubbleAppearance.inDialogueRegion`
    (Story-Zone cx ∈ [0.21, 0.79], cy ∈ [0.74, 0.98]). Verhalten unverändert.
  - `GENERIC_LOWER_THIRD`: Story-Zone cx ∈ [0.15, 0.85], cy ∈ [0.55, 0.98]
    (ungefähr unteres Drittel, kann bei Blackbars/Displayinsets nachjustiert werden);
    `grayNeedsSpeakerLabel() == false` — Graue Sprechblasen ohne Namenschild werden
    zugelassen. Hud/Menü-Überlappungen durch die vorhandenen Overlap-Regeln in
    `handleRecognizedText` weiter gelockert.
- `MainActivity`: Story-Zone kommt nun aus `gameProfile.inZone(...)`; der graue Block wird
  nur dann angesprochen, wenn `gameProfile.grayNeedsSpeakerLabel()` ist.
- Einstellung **Story-Zone: Pokopia / Weitere Spiele (unteres Drittel)** unter
  Sprachausgabe (`gameProfileV1` in `KameraVorleserPrefs`, Werte `pokopia`/`generic`).
- Lag: Änderung wirkt nur auf `isInStoryRegion`-seitig; OCR/TTS-Pfad unverändert.
  Die Langameldung des Nutzers ist als offenes Problem hinterlegt (KAV-05 erfasst die
  Reste der Lag-Messungen).
- Unit-Tests: `GameProfileTest` (Zone-Grenzen, unschwebender Inhalt: GENERIC-Zone
  enthält die POKOPIA-Zone, Rule-Switch). Ausgeführt mit JUnit 4.13.2: 13 Tests, 0 Fehler
  (mit `BubbleAppearanceTest`).
- Definition of Done: Verhalten dokumentiert (VERBESSERUNGSPLAN/VALIDIERUNG); `GameProfile`
  Android-frei und getestet (13/13 Unit-Tests); lokaler JDK-21-Compile-Check
  (kein lokales Android-SDK auf diesem Rechner, vollständiger Build auf Mac per Repo-Zweig).

**Gerätetest:** Aufnahme von Zelda Ocarina of Time (Blasen im unteren Drittel) auf Pixel 10 Pro:
Lesen im unteren Drittel prüfen, HUD-Elemente im unteren Bereich bleiben still.
Status: offen (keine gerade verfügbare Aufnahme; PATH-Generator liefert nur Pokopia).

**Nicht belegt:** Lag-Messung bei echtem Spiel; Lesbarkeit neuer Spieltexte ohne Aufnahme.

## 09.11.2026 · Kürzere Wartezeit bis zum ersten Ton (1.6.7 / Code 14)

Nach der Texterkennung blieben drei vermeidbare Posten vor dem hörbaren Start:
Fish nutzte die Standard-Latenz, jede Ausgabe baute eine neue Verbindung auf,
und ohne Guthaben lief vor jedem Dialog erneut ein HTTP-402-Versuch gegen
`drama-3`. Die Fish-Anfrage setzt jetzt `latency: balanced` und
`chunk_length: 150`; beide Werte sind dokumentierte Fish-Parameter für
niedrigere Zeit bis zum ersten Audioblock. Erfolgreich vollständig gelesene
Antworten werden nicht mehr getrennt, damit die nächste Ausgabe die
Keep-alive-Verbindung wiederverwendet. Ein einmal beobachteter HTTP-402
schaltet für die restliche Sitzung direkt auf `s2.1-pro-free`; nach einem
Neustart wird `drama-3` erneut versucht. Der neue Logeintrag
`Fish Audio · erster Ton nach … ms` misst ab Übergabe an den Player bis zum
ersten PCM-Block und trennt diese Zeit von der gesamten Wiedergabedauer.

Die Anfrage-Tests prüfen die neuen Fish-Parameter, ein neuer Regressionstest
deckt das Überspringen des wiederholten 402-Versuchs ab; der bestehende
Streaming-Test prüft jetzt, dass nur Fehlerantworten getrennt werden. Geprüft
mit `:app:assembleDebug :app:lintDebug :app:testDebugUnitTest` unter JDK 21:
Build erfolgreich, 115 Unit-Tests ohne Fehler/Skips, Lint 0 Fehler und
59 Warnungen. Die Gerätemessung der hörbaren Latenz und die akustische
Abnahme der `balanced`-Qualität stehen noch aus.

## 07.11.2026 · Keine Wiederholung ohne Namensschild (1.6.6 / Code 13)

Fehlt das Namensschild, konnte dieselbe Zeile nach einem kurzen Kamera-
Aussetzer erneut starten: Der Sprecher fiel auf die Erzählerstimme zurück,
die Historie lag aber unter dem Figurennamen. Solange kein Namensschild
erkannt wird, prüft die Wiederholungssperre deshalb den Text unabhängig vom
Sprecher. Auch Scroll-Erweiterungen warten auf das Ende der laufenden Ausgabe
und schneiden den bereits gehörten Anfang über alle Sprecher hinweg ab.
„Jetzt vorlesen“ bleibt davon unberührt und liest weiterhin bewusst erneut.

Vier neue Unit-Tests decken gleichen Text ohne Namensschild, OCR-Rauschen,
Scroll-Überlappung und die einmalige Freigabe ab. Der Mac-Build mit JDK 21
(`:app:testDebugUnitTest :app:assembleDebug`) ist erfolgreich; der
`DialogueHistoryTest` meldet 24 Tests, 0 Fehler/Skips. Die hörbare
Geräteabnahme auf dem Pixel steht aus, weil WLAN-ADB dort nicht erreichbar war.

## 07.11.2026 · Fish-Streaming und „Jetzt vorlesen“ (1.6.5 / Code 12)

Fish liefert per HTTP PCM mit 24 kHz, 16 Bit und einem Kanal. Die App gibt
die ersten Samples während des laufenden Downloads über AudioTrack aus.
Google Chirp bleibt bei fehlender Fish-Konfiguration oder einem Fish-Fehler
vor Wiedergabestart der Ersatz. Nach begonnener Wiedergabe kann ein
unterbrochener Dialog per Tipp wiederholt werden. Erst vollständig
abgespielte Dialoge werden als gehört gespeichert. [Fish Audio Streaming](https://docs.fish.audio/features/realtime-streaming)

Die Dialogkarte bietet „Jetzt vorlesen“ an, sobald ein gültiger Dialogtext
und eine betriebsbereite Sprachausgabe vorliegen. Der Tipp überspringt die
automatische Bestätigung und zieht einen wartenden Dialog vor. Ein weiterer
Tipp auf den bereits laufenden Dialog erzeugt keinen zweiten Auftrag.

Im Android-34-Emulator wurden fünf Instrumentation-Tests erfolgreich
ausgeführt, darunter eine temporäre UI-Probe mit lokalem TTS-Testdouble.
Sie prüfte Tipp, Accessibility-Aktion, Doppeltipp, Priorisierung und Pause.
Die AudioTrack-Tests bestätigten Wiedergabefortschritt vor HTTP-Ende sowie
das Abspielen kurzer Clips und kurzer Restblöcke nach einer Pufferlücke.
Die Tests verwendeten lokale Ersatzdaten. Die hörbare Latenz bei Fish und
die Live-Kameraabnahme auf dem Pixel stehen noch aus.

Debug und Release gebaut, jeweils APK, Bundle und 110 Unit-Tests.
Lint meldete jeweils 0 Fehler und 59 Warnungen. Mit der endgültigen APK
bestanden die vier eingecheckten AudioTrack-/OCR-Tests erneut im Emulator.
Das Pixel war beim Rollout-Versuch per WLAN-ADB nicht erreichbar.

## 07.11.2026 · Pikachu als App-Icon (1.6.4 / Code 11)

Launcher und Kopfzeile verwenden ein gemeinsames farbiges Pikachu-Motiv.
Für Launcher-Themes gibt es eine einfarbige Variante mit ausgesparten
Gesichtsmerkmalen. Der adaptive Vordergrund hält den Innenabstand beim
Skalieren proportional. [Android-Richtlinien für adaptive Icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)

Die Pikachu-Fassung wurde mit `adb install -r` auf dem Pixel 10 Pro installiert.
Der Render-Test für Launcher, Theme und Kopfzeile lief auf dem Pixel durch.
Die WLAN-Verbindung brach beim Abruf der Pixel-Vorschau ab. Die Sichtprüfung
erfolgte lokal aus den Vektordaten bei 128 und 48 Pixeln sowie für die
einfarbige Variante und das Emblem. Der abschließende Quellstand mit der
bereinigten Farbressource wurde als Debug- und Release-APK und -Bundle gebaut.
Je 100 Unit-Tests, Instrumentation-APK und Lint mit jeweils 0 Fehlern
und 59 Warnungen erfolgreich.

## 07.11.2026 · Porträtblase auf der Habitatkarte (1.6.3 / Code 10)

Im Nutzerfoto liest das gebündelte ML Kit beide Zeilen der kleinen
Onix-Sprechblase mit einzelnen OCR-Fehlern. Die alte Flächenprüfung verwirft
beide, weil sich das Blau der Blase kaum von der Karte darüber abhebt.
Als zusätzliche Freigabe zählen jetzt zwei schmale dunkle Konturen unmittelbar
über und unter ausreichend breiten Zeilen in der Dialogzone. Für diese
Konturform ist kein Namensschild erforderlich. Das Porträt selbst wird nicht
als Figurenname ausgewertet.

Ein temporärer Gerätetest mit der Originaldatei und den ML-Kit-Zeilengrenzen
auf dem Pixel 10 Pro bestätigt zwei freigegebene Blasenzeilen. Beide Zeilen
der Aufgabenbeschreibung liegen außerhalb der Dialogzone. Der dauerhafte
Regressionstest enthält nur RGB- und Helligkeitsmessungen aus dem Foto und
prüft zusätzlich die untere Bedienleiste und 80 Prozent Helligkeit. Die
temporäre Bildkopie wurde aus dem App-Cache entfernt. Es gab keine
Anbieteranfrage. Live-Kamera und hörbare Ausgabe stehen zur Abnahme aus.

Debug- und Release-APKs und -Bundles sowie Instrumentation-APK gebaut.
Je 100 Unit-Tests erfolgreich. Lint jeweils 0 Fehler und 59 Warnungen.
Version 1.6.3 datenerhaltend auf dem Pixel installiert und im Vordergrund
gestartet. Der abschließende synthetische OCR-Smoke-Test bestand ohne Skips.
Einstellungen und verschlüsselter Zugang waren beim finalen Update per
Prüfsumme unverändert.

## 07.11.2026 · Erkannte Dialoge an die Sprachausgabe übergeben (1.6.2 / Code 9)

Die Wortliste konnte gültige, bereits angezeigte Dialoge dauerhaft sperren.
Nach der Sprechblasenprüfung genügen zwei Buchstaben, weiterhin mit Filter für
Bedienhinweise und Systemmeldungen. Ein einzelner abweichender Name setzt die
Textprüfung nicht mehr zurück. Ein noch unbestätigtes Namensschild kann die
Übergabe einmal um einen OCR-Befund verschieben. Für bereits übergebenen,
identisch sichtbaren Text bleibt die Stimme fest. Ein neuer Dialog oder eine
Unterbrechung kann die Zuordnung wieder ändern.

Zwei positive OCR-Befunde dürfen bis zu 2 s auseinanderliegen. Bei erkannter
Abwesenheit greift weiterhin der kürzere Reset nach 700 ms. OCR läuft auch bei
fehlender oder vorübergehend ausgefallener Sprachausgabe weiter. Das HUD
unterscheidet Dialogprüfung, bereits vorgelesenen Text, Synthese und Wiedergabe.
Die Timing-Meldungen unter `PokopiaTts` enthalten Zeiten und den Anbieter.

Debug-/Release-APKs und -Bundles, Instrumentation-APK, je 99 Unit-Tests
und Lint mit jeweils 0 Fehlern und 59 Warnungen erfolgreich. Version 1.6.2
datenerhaltend auf dem Pixel 10 Pro installiert und im Vordergrund gestartet.
Ein synthetischer OCR-Gerätetest erfolgreich, 0 Skips. Einstellungen und
verschlüsselter Zugang hatten vor und nach dem Update identische Prüfsummen.
Der konkrete Dialog aus dem Spiel und die hörbare Cloud-Latenz sind mit diesen
Tests noch nicht abgenommen.

## 04.11.2026 · Tatsächliche YouTube-Dialogboxen geprüft (1.6.1 / Code 8)

Die zuvor fehlende Sichtprüfung wurde anhand zweier deutscher Spielaufnahmen
nachgeholt. Quellen, Zeitmarken, Beobachtungen und Grenzen stehen in
[DIALOGBOX_REFERENZEN.md](DIALOGBOX_REFERENZEN.md). Beide Boxformen sowie Pokédex,
Frisurenmenü, Antwortliste und Einstellungen wurden visuell geprüft.

Dabei wurden zwei reale Fehlablehnungen der Version 1.6 nachgewiesen: Der helle
Tierdialog ist überwiegend RGB 243 statt maximal 242; die blaue Box vor blaugrünem
Hintergrund unterschreitet die bisherige obere Kontrastschwelle. Weiß wird nun
zugelassen, der Mindestkontrast angepasst und die Abtastung kurzer Zeilen auf den
Dialog-Innenbereich begrenzt. Zwölf echte Farbstichproben mit manuellen Textgrenzen
sichern positive und negative Fälle, zusätzlich mit 80-%-RGB-Skalierung.

Prüfung des Code-Stands `c0002f1` auf dem Mac/JDK 21: vollständige Debug-/Release-
APKs und Bundles, Lint (je 0 Fehler, 59 Warnungen), je **95 Unit-Testmethoden** ohne
Fehler/Skips und Instrumentation-APK erfolgreich. Zwölf fokussierte Tests auch
unter Linux/JDK 21 und im separaten Read-only-Review bestanden; keine neuen Blocker.
Keine Lint-Baseline/Unterdrückung ergänzt.

Datenerhaltender Rollout auf das bestätigte Pixel 10 Pro
(`192.168.178.117:5555`, Modell `blazer`) über `scripts/test-device.sh` ausschließlich
mit `adb install -r`: **1 OCR-Gerätetest erfolgreich, 0 Skips**. Version
**1.6.1 / Code 8** danach bestätigt. Preferences und verschlüsseltes
`no_backup/cloud-tts.bin` haben vor/nach Installation und Test identische SHA-256-
Werte. Keine Deinstallation und keine Anbieter-Requests aus Tests.
Die vorherige Aussage „reale Spielaufnahmen fehlen“ gilt für den Stand 1.6;
Kamera-/Hörabnahme im laufenden Spiel bleibt auch nach dieser Sichtprüfung offen.

## 04.11.2026 · Sprechblasen, Reaktionszeit und Wiederholungen (1.6 / Code 7)

- Die untere Bildschirmzone allein gibt keinen Text mehr frei. OCR-Zeilen müssen
  in der unteren mittleren Zone liegen und seitlich sowie darüber/darunter von
  einer überwiegend blauen oder gleichmäßig grauen Fläche umgeben sein. Zusätzlich
  muss sich die Fläche von einer Stichprobenreihe oberhalb der Dialogzone abheben.
  Graue Zeilen benötigen ein aktuelles plausibles Namensschild; typische Menü-
  Überschriften und Dialogwörter werden als Namensschild abgewiesen. Schriftkanten
  werden als Ausreißer toleriert. Farbe/Geometrie sind Heuristiken, keine trainierte
  Erkennung der beiden Originalkonturen. Reale Spielaufnahmen fehlen weiterhin;
  falsch negative Fälle bei anderer Beleuchtung, Kameraposition oder fehlendem
  Namensschild sowie gleich gestaltete Beschreibungsfelder bleiben möglich.
- OCR-Abstand 180 → 120 ms. Zwei identische Befunde bleiben Pflicht. Satzenden
  benötigen 120 ms Ruhe, Text ohne Satzende 420 ms. Jede Wortänderung setzt die
  Ruhezeit zurück; die Zeitbasis ist monoton. Das verkürzt den nominellen Abstand
  um 60 ms, ist aber kein gemessener Gewinn bis zum hörbaren Sprachstart. Ein
  Typewriter kann auch nach Satzzeichen weitergehen; Cloud-Synthese/Netzwerk bleiben
  zusätzliche Latenz. Tempo-/Figurenprofile werden nicht verändert.
- Persistierte, abgeschlossene Fenster werden mehrfach am sichtbaren Anfang
  abgezogen. Überlappungen ab drei Wörtern tolerieren eine eng begrenzte OCR-
  Ziffer/Buchstabenverwechslung mit zwei exakten Ankern. Neue Inhaltswörter und
  Verneinungen bleiben erhalten. Historie bleibt sprecherbezogen (maximal 500
  Fenster), nur onDone speichert; Stop/Fehler und „Neu lesen“ behalten ihre Semantik.
- Neues Vektor-Icon mit Sprechblase, Linse und Schallbögen; adaptive Masken ab API 26
  und monochrome Variante ab API 33. Lokales ZIP vor Umbau unter Archiv/ gesichert.
- Separates Code-Review durchgeführt; Befunde zu grauen Schriftkanten, Menülabels
  und Inhaltswortänderungen mit gezielten Regressionstests bearbeitet.

Vollprüfung des Code-Stands `0293a03` (Dokumentationsstand `e107dec`) auf dem Mac
mit JDK 21 erfolgreich: Debug-/Release-APK, Debug-/Release-Bundle, Debug-/Release-
Lint, je **91 Unit-Testmethoden**, 0 Fehler/Skips, und Instrumentation-APK.
Lint jeweils **0 Fehler, 59 Warnungen** (darunter zwei zusätzliche Icon-Hinweise
zur Vektor-Rasterung vor API 24 und zum monochromen Tag in der API-26-Variante;
die API-33-Variante enthält das Tag). Keine Baseline oder Unterdrückung ergänzt.
40 fokussierte Tests zusätzlich unter Linux/JDK 21 und im separaten Review
bestanden. Lokaler Linux-Gradle-Lauf konnte mangels Android-SDK nicht bauen;
der erfolgreiche vollständige Mac-Lauf ist der Build-Nachweis.

Datenerhaltender Rollout ausschließlich auf das Pixel 10 Pro
(`192.168.178.117:5555`, bestätigt als `blazer`): App und Test-APK mit `install -r`.
Version **1.6 / Code 7** danach per Paketmanager bestätigt. Der direkte Runner
für `BundledOcrSmokeTest` meldet **1 Test erfolgreich, 0 Skips**. SHA-256 der
vollständigen Preferences-Datei und des verschlüsselten `no_backup/cloud-tts.bin`
sind vor/nach dem Lauf identisch. Keine Deinstallation oder Live-Anbieteranfrage.
Der OCR-Test verwendet synthetischen Text und prüft keine echten Kamerablasen.
Kameraabnahme mit den beiden echten Spielblasen, akustische Abnahme und
Ende-zu-Ende-Latenzmessung stehen noch aus. Automatisierte Tests senden keine
Anbieter-Requests.

## 02.11.2026 · 15 feste Figurenrollen (1.5 / Code 6)

- Fünf vorhandene Fish-Stimmen um zehn deutsche Fish-Official-Stimmen ergänzt;
  mit Ego Lite im angemeldeten Web-Katalog recherchiert. Alle IDs, Rollen und
  Beispiele stehen in [STIMMEN.md](STIMMEN.md). Keine neuen Originalstimmen-Klone
  erstellt und keine neue Behauptung zur Häufigkeit der Figuren im Spiel.
- Schlappchu/Pikachu getrennt; Bisasam, Glumanda und Schiggy erhalten eigene
  Rollen. Weitere Gruppen für gemütliche Riesen, Technik, kleine Figuren,
  elegante, massive und geisterhafte Figuren. Deutsche/englische Aliase und
  zusammengesetzte Umlaute getestet. Lokale Pitch-/Rate-Profile unverändert.
- Bekannte Rollen werden im vollständigen Standardpool anhand der ID zugeordnet,
  unabhängig von Listenreihenfolge, vorherigem Belegen durch unbekannte Figuren
  und alten gespeicherten automatischen Zuordnungen. Verwandte Figuren teilen
  bewusst eine Grundstimme; Custom-Pools behalten die bisherige Verteilung.
- Migration `pokopiaVoicesV2` erweitert nur fehlende oder alte Standardlisten.
  Eigene/leere/ungültige Listen bleiben bestehen, auch ohne V1-Marker. Nur beim
  Standard-Upgrade werden automatische Fish-Zuordnungen neu vergeben. Google-
  Einstellungen, Zugangsdaten, lokaler Modus und Dialoghistorie bleiben erhalten.
- Separates Read-only-Code-Review ohne konkrete Befunde. Regressionen für feste
  Rollen trotz belegtem Pool, Neustart/Umsortieren, Custom-Pools, Aliasgrenzen und
  Migration ergänzt; keine Anbieter-Requests aus automatisierten Tests.

### Prüfungen dieses Stands

Vollprüfung unter JDK 21: Debug-/Release-APKs, Debug-/Release-Bundles,
Debug-/Release-Lint, je **72 Unit-Testmethoden** ohne Fehler/Skip und
Instrumentation-APK erfolgreich. Beide Lint-Varianten: **0 Fehler, 57 Warnungen**;
keine Baseline eingeführt. `git diff --check` erfolgreich.

Die zehn neuen Stimmen lieferten im Fish-Web-Editor mit **Fish Audio S2.1 Pro**
kurze deutsche Rollenbeispiele (Bisasam, Schlappchu, Glumanda, Mooslaxo, Rotom,
Plinfa, Schiggy, Felori, Onix, Gengar); Player-/Download-Ergebnis im Browser sichtbar.
Das ist ein Synthesenachweis, keine akustische Abnahme und kein Nachweis für
`s2.1-pro-free` über die API. Keine Klone angelegt, kein Creator-Upgrade gebucht.

Drei neue Migrationstests auf Pixel 10 Pro / Android 17 erfolgreich, 0 Skips.
**Vorfall beim ersten Gerätelauf:** Der AGP-Aufruf `connectedDebugAndroidTest`
hat die App deinstalliert/neu installiert. Die Android-Wiederherstellung brachte
eine ältere Zweierliste zurück; `no_backup/cloud-tts.bin` und damit der Zugang
waren danach nicht vorhanden. Vorher erfasste Dialoghistorie (SHA-256/21.141 Zeichen),
Tempo, Engine und Effekt-/Cloud-Einstellung sind unverändert erhalten.
Die vor dem Rollout gelesene Fünferliste wurde bei gestoppter App wiederhergestellt.
Kein Erhalt des alten Zugangsspeichers behaupten.

Korrektur: `scripts/test-device.sh` nutzt ausschließlich `adb install -r` für
App/Test-APK und den direkten Instrumentation-Runner. AGENTS/README warnen vor
`connectedDebugAndroidTest` auf persönlichen Geräten. Separates Review fand einen
Bash-3.2-Randfall mit leeren Arrays; durch nichtleere Runner-Argumente korrigiert.
Abschluss: eigener Fish-Schlüssel „Pokopia Pixel 10 Pro“ im angemeldeten Konto
angelegt, per temporärem lokalen Hilfslauf ausschließlich über `CloudCredentials`
AES-GCM/Android-Keystore gespeichert und zurückgelesen. Der Hilfslauf sendete keine
Anbieter-Requests und ist nicht Bestandteil von Quellstand oder Test-APK. Ein
früherer Google-Backup-Zugang konnte nicht rekonstruiert werden; auf dem Gerät ist
nun Fish eingerichtet, Google muss bei Bedarf erneut eingetragen werden.

Alle zehn zusätzlichen Voice-IDs anschließend separat mit dem neuen Zugang gegen
`POST /v1/tts`, `model: s2.1-pro-free` geprüft: jeweils HTTP 200, `audio/mpeg`,
30.092–35.107 Bytes für einen kurzen deutschen Satz. Diese bewusst ausgeführte
Live-Prüfung ist vom schlüssellosen Unit-/CI-Testlauf getrennt. Keine Preis- oder
künftige Verfügbarkeitsgarantie aus dem erfolgreichen Gratis-Modell-Aufruf ableiten.

Neuen datenerhaltenden Ablauf unter macOS-Bash 3.2 auf demselben Pixel ausgeführt:
**3 Tests erfolgreich, 0 Skips**. SHA-256 des verschlüsselten Zugangsspeichers vor/nach
diesem Lauf identisch. Version 1.5 / Code 6 installiert. Die vollständige 15er-Liste
und V2-Marker wurden abschließend bei gestoppter App gespeichert und von Disk
zurückgelesen. Dialoghistorie bytegleich, Tempo 1,3 und bestehende Engine erhalten.
Die Migration selbst wurde im isolierten Test und temporären Hilfslauf geprüft.

Nach Nutzer-Entsperrung am 02.11.2026: sichtbarer Kaltstart auf Pixel 10 Pro
bestätigt (`LaunchState: COLD`, MainActivity im Vordergrund, Sperrbildschirm aus).
Hauptansicht zeigt „Suche Text …“, Sprachausgabe-Menü „Figureneffekte: EIN“.
Die echte App-Hörprobe „Umlaute und Sprecherwechsel“ wurde über die Oberfläche
mit Pikachu und anschließend Bisasam ausgelöst. Sichtbare Statusfolge:
„Erzeuge Sprache …“ → „Lese vor · Fish Audio“ → „Probehören beendet“.
Der zweite Teil wird erst nach erfolgreichem Wiedergabeabschluss des ersten
aktiviert. Beide Rollen sind gespeichert: Pikachu mit `77e3908a672a4b43b30786e52655d1bc`,
Bisasam mit `b5b77e8422b948efbf13be1e567a406c`. Weiterhin 15 Stimmen; SHA-256 von
Dialoghistorie und verschlüsseltem Zugangsspeicher vor/nach der Hörprobe identisch.
Keine Neuinstallation, Deinstallation oder Änderung von Nutzereinstellungen.

Dies bestätigt Synthese, Player-Abschluss und den technischen Sprecherwechsel
auf dem entsperrten Pixel. Subjektiver Klang und Unterscheidbarkeit wurden nicht
vom Nutzer bestätigt; der UI-Status nennt nur Fish Audio, nicht das benutzte
Fish-Modell. Echte Kamera-Namensschilder, Vorlesen im laufenden Spiel und die
API-23/26/30-Matrix bleiben gesonderte Gerätetests. Ein Web-Editor-Erfolg bestätigt
nicht den API-Free-Tarif oder dessen zukünftige Verfügbarkeit.

## 02.11.2026 · 5 Pokopia-Figurenstimmen & Slot-Zuordnung (1.4 / Code 5)

Umsetzung im Branch `feature/pokopia-5-character-voices`:

- Analyse der tatsächlichen Pokopia-Spieldialoge aus der Historie ergab fünf zentrale Figurenrollen:
  1. **Erzähler (Narrator / System / Items):** `c079932b47564fcfad0a9f6874a49df7` ("German Father" – ruhige, tiefe, sonore Erzählerstimme).
  2. **Pikachu / Schlappchu (Protagonist / Begleiterin):** `77e3908a672a4b43b30786e52655d1bc` ("Paluten 0.1" – jung, dynamisch, expressiv).
  3. **Evoli / Weibliche Gefährten:** `88b18e0d81474a0ca08e2ea6f9df5ff4` ("Christa deutsch" – klar, freundlich, natürlich).
  4. **Professor Tangoloss (Weiser Ältester / Mentor):** `3130ae7c3d844e2998978289c7c11c98` ("GERMAN WISDOM. M" – tief, bedacht, würdevoll).
  5. **Abenteurer / Kämpfer (Scherox, Machollo, Bisasam):** `9b1041732d1b4c2686d695c8bba3b149` ("EN_A1_P0_P0A" – kraftvoll, mutig, engagiert).
- Alle 5 Modelle wurden live mit dem Fish-Audio-Modell `s2.1-pro-free` verifiziert; alle liefern fehlerfrei saubere 44.1-kHz-MP3-Audiodaten.
- Standard-Konfiguration:
  - `CloudVoiceProfiles.FISH_DEFAULTS` enthält diese 5 Voice-IDs ab Werk kommagetrennt.
  - Einmalige automatische Migration (`pokopiaVoicesV1`) initialisiert bestehende und neue Installationen, setzt veraltete 2-Stimmen-Zuordnungen zurück und belässt spätere manuelle Anpassungen im STIMME-Dialog unangetastet.
- Slot-basierte Rollenverteilung in `VoiceAssignments`:
  - `choose(speaker, available, preferredSlot)` weist einer Figur bevorzugt die passende Rolle (Slot 0..4) zu, sofern diese noch frei ist, und weicht bei Belegung kollisionsfrei auf die seltenste Stimme im Pool aus.
  - Figurenbeziehungen in `voiceProfileFor`:
    - Slot 0: Erzähler / System
    - Slot 1: Pikachu, Schlappchu, Pichu
    - Slot 2: Evoli, Felori, Plinfa, Schiggy
    - Slot 3: Professor Tangoloss, Tangrowth
    - Slot 4: Abenteurer, Scherox, Machollo, Bisasam, Glumanda, Tinkmaster
- Prüfung:
  - Unit-Test `pokopiaCharacterVoicesMapToPreferredSlotsWithoutCollisions` testet stabile Slot-Zuordnungen, Wiedererkennung und kollisionsfreies Ausweichen bei Zusatzfiguren.
  - Alle Tests und Lint-Prüfungen (`./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest`) erfolgreich.

## 01.11.2026 · Fish Audio primär, Google Chirp als Backup (1.4 / Code 5)

Umsetzung im Branch `feat/fish-audio-chirp-backup`, PR:
https://github.com/ysamjo/kamera-vorleser-android/pull/3

- Nutzerauftrag ersetzt für Cloud-TTS das frühere reine Offline-Ziel. Kamera und
  ML-Kit bleiben lokal; HTTPS-Anfragen enthalten Dialogtext, keine Bilder.
  INTERNET-Berechtigung hinzugefügt. Lokale Engine weiterhin explizit wählbar.
- Fish-Anfrage: `POST https://api.fish.audio/v1/tts`, Bearer-Schlüssel,
  `model: drama-3`, deutsche Normalisierung, konfigurierbare Voice-IDs, MP3.
  Bei HTTP 402 (unzureichende API-Credits / Gratis-Paket) automatischer Ausweichversuch
  auf das kostenlose Modell `s2.1-pro-free`, bevor Google Chirp als Backup greift.
  Kurze natürliche Figurenanweisungen nur bei aktivierten Figureneffekten.
- Backup: `POST https://texttospeech.googleapis.com/v1/text:synthesize`,
  deutscher Chirp-3-HD-Stimmenpool, MP3 aus Base64, keine Fish-Regieanweisungen
  im Vorlesetext. Google-Cloud-Key als Header oder expliziter Bearer-Access-Token.
  Token-Refresh ist nicht implementiert. Projekt/API/Abrechnung muss der Nutzer
  selbst einrichten; kein Gemini-Key und kein eingebauter Anbieter-Schlüssel.
- Pro Ausgabe höchstens ein Fish- und ein Google-Versuch. Bei fehlendem Fish-Zugang
  ist Google direkt nutzbar. Ohne Google-Konfiguration kein Backup-Request.
  Nach beidseitigem Fehler zehn Sekunden Ruhezeit, keine sofortige OCR-Retry-Schleife.
  Ein Decoder-/Wiedergabefehler nach erfolgreicher Synthese löst keinen zweiten
  Syntheseversuch aus. Keine Erkennung des Provider-Freikontingents/Kostensperre.
- Netzwerk/Datei-IO auf einem Worker; Queue, UI, MediaPlayer und Historie auf dem
  Main Thread. Stop entwertet IDs, trennt HTTP, entwertet zurückkommende Ergebnisse
  und gibt MediaPlayer/MP3-Dateien frei. Ein Anbieter kann eine bereits angenommene
  abgebrochene Anfrage trotzdem berechnen. Nur Wiedergabeabschluss speichert Dialoge.
- Eigene Zugänge AES-GCM/Android Keystore, Datei im `noBackupFilesDir`.
  Schlüssel nicht in Preferences, Logs, Repository oder Backups. Redirects aus,
  feste HTTPS-Endpunkte, keine Anbieter-Fehlerpayloads angezeigt. Passworteingaben
  ohne View-State/Autofill und mit FLAG_SECURE für den Zugangsdialog.
- Temporäre Audiodateien im privaten Cache, nach Ende/Stop gelöscht; auf Neustart
  hinterlassene Dateien werden entfernt. Kein dauerhafter Audio-Cache.
- Stabile gespeicherte Figurenzuordnung auf konfigurierbare Pools. Google-Standard:
  de-DE-Chirp3-HD-Charon/Kore/Puck/Aoede. Ein Fish-Modell allein ist eine Grundstimme;
  mehrere echte Figurenstimmen brauchen mehrere eigene Voice-IDs. Natürliche
  Regieanweisungen garantieren keine bestimmte Tonhöhe.
- NFC-Umlaute/JSON-Escaping erhalten; 5000 UTF-8-Bytes je Dialog, keine Kürzung.
  Die Eingabegrenze berücksichtigt im Google-Pfad den reinen Dialogtext.

### Prüfungen und Grenzen

Acht neue Unit-Testmethoden decken Primary/Backup-Reihenfolge, fehlende Anbieter,
Fehler und Abbruch während Requests, späten Erfolg nach Stop, deutsche Zeichen,
JSON-Escaping, UTF-8-Grenzen und Stimmenpools ab. Sie verwenden Fake-Anbieter,
keine Schlüssel, echten Dialoge oder kostenpflichtigen Requests.

Der erste CI-Lauf 41289583830 scheiterte an schon im Ausgangsstand vorhandenen
Merge-Fehlern: zwei `DialogueHistory.unreadText`-Methoden und veraltete
SpeakerVoice-Overload-Aufrufe. Für die aktive Completion-basierte Historie bleibt
nur die Variante erhalten, die vollständig gehörte Texte abschneidet. Wrapper und
zugehörige Profiltests nutzen die bereits vorhandene zurückhaltende Figurenlogik.
Keine zusätzliche Satzzeichen-/Emotion-Multiplikation im lokalen Modus.

CI-Lauf 41289818178 auf `da0b0c3` erfolgreich: Debug-/Release-APKs, beide
App-Bundles, beide Lint-Varianten, alle 62 Unit-Testmethoden je Variante und
Instrumentation-APK. Acht davon sind die neuen Cloud-Regressionen.
Der abschließende Stand liest AtomicFile direkt, damit dessen Backup-Recovery
auch bei zwischenzeitlich fehlender Hauptdatei greifen kann. Aktueller Status
und Prüfberichte dieses Abschlussstands stehen in PR #3. Die CI führt
Debug/Release-APK, beide Bundles, beide Lint-/Unit-Test-Varianten und den
Instrumentation-APK-Bau aus. Instrumentation wird dort ohne Gerät nicht ausgeführt.
In dieser Arbeitsumgebung fehlen ein funktionsfähiges JDK/Android-SDK und ein
angeschlossenes Telefon; kein lokaler Gradle-Build und keine Installation.
`git diff --check` erfolgreich.

**Noch nicht nachgewiesen:** echte Fish-/Google-Authentifizierung mit eigenen
Zugängen, Provider-Quoten/Fehler, hörbarer deutscher Klang und Umlautaussprache,
Latenz, verschlüsselte Zugangswiederherstellung am Gerät, Pause/Sprecherwechsel
während realem HTTP/MediaPlayer sowie kleine Displays/TalkBack für den Dialog.
Die vorhandenen lokalen TTS- und Kamera-Gerätelücken bleiben offen.

Quellen:
https://docs.fish.audio/api-reference/endpoint/openapi-v1/text-to-speech
https://docs.cloud.google.com/text-to-speech/docs/chirp3-hd
https://docs.cloud.google.com/text-to-speech/docs/reference/rest/v1/text/synthesize


## 30.10.2026 · Umstellung auf sherpa-onnx / Piper Thorsten high

Aktueller Stand nach der ausdrücklichen Wahl dieser Engine:

- Einmalige Migration der Engine-Präferenz auf
  `com.k2fsa.sherpa.onnx.tts.engine`, auch für bestehende Installationen.
  Figureneffekte werden bei der Umstellung deaktiviert; ein späterer manueller
  Enginewechsel bleibt erhalten. Vorhandenes Nutzertempo bleibt unverändert.
- Fehlende gewählte Pakete werden vor dem TTS-Konstruktor erkannt, damit der
  Konstruktor in diesem Fall nicht automatisch die Systemengine verwendet.
  Keine Sprache und ein Installationshinweis statt falscher Bereitschaft.
  Das ist kein Nachweis gegen jeden internen Android-Fallback bei einem zwar
  installierten, aber defekten Dienst. Bei installiertem Paket bleibt der
  Android-TTS-Konstruktor mit expliziter Engine-Auswahl zuständig.
- STIMME enthält „Thorsten einrichten / aktivieren“ und die offizielle
  Downloadübersicht im externen Browser. Keine Bild-/Textübertragung durch die
  App. Die Engine-Auswahl wird unabhängig von einem laufenden TTS-Objekt über
  Androids Dienstauflösung gefüllt und funktioniert auch ohne installierte Engine.
- Rückkehr nach Installation versucht eine zuvor fehlende Engine erneut.
  Fehler-/Bereitschaftsanzeigen werden nicht mehr durch normale OCR-Ergebnisse
  ohne betriebsbereite TTS überschrieben.

### Tatsächlich erzeugte und geprüfte APKs

- App: Version 1.3 / Code 4, `app/build/outputs/apk/debug/app-debug.apk`.
  **Gradle 9.5.0/JDK 21: assembleDebug und testDebugUnitTest erfolgreich.**
  Alle 46 JUnit-Testmethoden bestanden. Der frühere Speicherplatzengpass war
  behoben; der bestehende Cache wurde als APFS-Kopie in einen beschreibbaren
  temporären Gradle-Cache übernommen.
- Engine: über die offizielle Downloadübersicht ermittelte ARM64-APK,
  sherpa-onnx 1.13.8 (Code 20260910), Paket
  `com.k2fsa.sherpa.onnx.tts.engine`. Signatur mit `apksigner verify` erfolgreich,
  Zertifikat SHA-256 `030a90bdd6e4c5eef1e161acfa6455a912c45cb2423b64df449ca88fdee097bb`.
  Signaturprüfung belegt Integrität, keine unabhängige Bewertung des Codes.
  AAPT-Metadaten und Modellassets geprüft: `de_DE-thorsten-high.onnx`,
  Modellkonfiguration Sprache de_DE, eSpeak-Stimme de, **ein Sprecher**.
  Dateiprüfsumme SHA-256:
  `9b2ffc5d40fdfcf2b78f146976b44a09726ba2d971a1cec32bcf77892d6e1bbb`.
  Lokale Datei: `app/build/outputs/tts-engine/thorsten-high-arm64.apk`.
- Das zusammengeführte App-Manifest und die Engine-APK haben keine
  INTERNET-Berechtigung. Die App benötigt weiterhin die Kamera-Berechtigung.
- Lint zunächst offline an fehlenden Android-Test-Abhängigkeiten gescheitert.
  Erneuter Aufruf für lintDebug/assembleDebugAndroidTest mit Netzwerk scheitert
  beim Google-Maven-Zugriff (`dl.google.com: nodename nor servname provided, or not known`).
  Deshalb **kein erfolgreicher aktueller Lint-/Instrumentation-APK-Build**.
  Neuer Instrumentation-Fall für einmalige Migration, fehlende Engine und
  weiterhin nutzbare Einstellungen ergänzt, aber nicht gebaut/ausgeführt.
- `git diff --check` erfolgreich. `adb devices -l` und `adb mdns services`
  zeigen keine Geräte. **Keine Installation und kein Gerätetest durchgeführt.**
  Subjektiver Klang, Umlaute, Latenz und Flugmodus bleiben am Gerät zu bestätigen.

Der Engine-Paketname ist für verschiedene sherpa-Modell-APKs gleich. Die App
kann allein anhand dieses Namens nicht nachweisen, dass eine fremde bestehende
Installation ebenfalls Thorsten enthält. Die bereitgestellte und geprüfte APK
enthält das gewünschte Modell. Nur ein Sprecher bedeutet auch, dass natürliche
unterschiedliche Figurenstimmen mit dieser einzelnen APK nicht verfügbar sind.

Quelle der heruntergeladenen Engine:
https://huggingface.co/csukuangfj2/sherpa-onnx-apk/resolve/main/tts-engine-new/1.13.8/sherpa-onnx-1.13.8-arm64-v8a-deu-tts-engine-vits-piper-de_DE-thorsten-high.apk


## 30.10.2026 · Originalklang statt automatischer Stimmverzerrung (Version 1.3)

Auf Rückmeldung zur weiterhin schlechten Stimme wurde der aktive Ausgabepfad
geprüft. Die Version davor variierte Tonhöhe/Tempo pro Figur und Satzzeichen
und konnte bei Sprecherwechseln auf schlechter bewertete Grundstimmen wechseln.
Das sind mögliche Klangursachen; ohne angeschlossenes Gerät ist die tatsächlich
installierte Version oder Engine nicht feststellbar.

- Standard: Originaltonhöhe 1,0 und ausschließlich das vom Nutzer gewählte Tempo.
  Neue Einstellungen starten bei 1,0×; gespeicherte Tempi werden erhalten.
  Das Stimmenmenü bietet einen expliziten Rücksetzer auf 1,0×.
- Bestehende Figurenprofile sind über eine lokal gespeicherte Option einschaltbar;
  diese ist auch für vorhandene Installationen standardmäßig aus. Automatische
  Satzzeichen-Pitch-/Temposprünge entfallen in beiden Modi. Anzeige und Hörprobe
  verwenden denselben Modus wie echte Dialoge.
- Die Automatik beginnt mit der bestbewerteten Offline-Stimme. Beim Wechsel
  werden nur Stimmen mindestens derselben gemeldeten Qualität zugelassen.
  Eine manuelle Grundstimme definiert entsprechend die Mindestqualität.
  Bei nur einer geeigneten Stimme bleibt die Grundstimme gleich. Weiterhin
  ausschließlich installierte deutsche Offline-Stimmen, bevorzugt de-DE.
- Versionsnummer auf 1.3 / Code 4 erhöht, um den nächsten Build identifizieren
  zu können. Noch keine Aussage über eine Installation dieser Version.

Prüfung: 46 lokale JUnit-Testmethoden mit JDK 21/JUnit 4.13.2 direkt ausgeführt,
alle bestanden. Neue Regressionen prüfen unverzerrte Ausgabe über alle
Figurenprofile und Reglerwerte sowie das Vermeiden schlechterer Grundstimmen.
Der reguläre Wrapper konnte den vorhandenen Cache nicht beschreiben. Direkter
Gradle-9.5.0-Start mit beschreibbarem Cache gelang, scheiterte aber vor der
Projektkonfiguration an `No space left on device` beim Erzeugen der Gradle-API-JAR.
Die Systemplatte hatte nur etwa 170 MB frei. Keine fremden Dateien gelöscht.
Build/Lint und APK-Erstellung deshalb nicht abgeschlossen.

ADB ist erreichbar; `adb devices -l` zeigte eine leere Geräteliste. Keine APK
installiert, kein Hörtest oder Flugmodus-/Kamera-Gerätetest durchgeführt.
Natürlichkeit und Umlautaussprache der tatsächlich verwendeten Engine bleiben
unbestätigt. Unterschiedliche Stimmen nach Engine-Qualitätswert sind kein Beleg
für hörbar bessere Stimmen.

Die folgenden Abschnitte sind historische Prüfprotokolle früherer Versionen.

Stand: 08.10.2026. Basis: `3ad0ea9`.

## Stabilität (KAV-01 bis KAV-04)

- Core-Library-Desugaring 2.1.5 für Java-APIs; API 23 bleibt Mindestversion.
- VIBRATE-Berechtigung und API-26-Prüfung mit älterem Fallback, Hardware-Prüfung bleibt erhalten.
- Geometrischer Zusammenbau nutzt sortierte Reihen; Silbentrennung nur zwischen Reihen.
- Expliziter ML-Kit-Abschluss behandelt Erfolg, Fehler und Abbruch; auch synchrone
  Fehler geben das Bild frei. Generationen verwerfen Ergebnisse nach Pause/Weiter,
  Wiederholen, Hintergrundwechsel und Zerstörung. Recognizer wird erst nach einem
  laufenden Frame geschlossen. Nachverarbeitung bleibt vorerst auf dem Main Thread.
- Tests: 40 deterministische Permutationen einer synthetischen Geometrie,
  Silbentrennung, leere/ungültige Zeilen, einmalige Freigabe einschließlich Fehlerfall.
  Diese Permutationen sind **kein** Datensatz aus 30–50 repräsentativen Spieldialogen.

## Noch erforderliche Validierung

API 23/26/30: echte Kamera-/TTS-Smoke-Tests fehlen. Reale Pokopia-Referenzdialoge,
Flugmodus mit installierter deutscher Offline-Stimme, Vibration ohne Hardware,
ML-Kit-Fehlerinjektion und Rotation sind bisher nicht am Gerät validiert.
Synthetische Unit-Tests belegen keine reale Erkennungsqualität oder Latenz.

## Bewusst offene Planaufgaben

KAV-05 (Worker-Nachverarbeitung), KAV-07/08 (Dialog-/Sprecherzustände), KAV-09
(ROI-Transformation/Kalibrierung) benötigen repräsentative Kamera-Fixtures und
Gerätevergleiche vor Änderungen an Erkennungsschwellen oder Zustandssemantik.
KAV-12 wird nur schrittweise umgesetzt. KAV-14 repräsentativer Referenzdatensatz, KAV-16 Diagnoseoberfläche/Leistungsmessungen bleiben offen.

Erster Stabilitätsstand: Debug-Build, Lint (0 Fehler, 50 bestehende Warnungen) und
5 JUnit-Tests erfolgreich unter JDK 21. Keine Lint-Baseline oder Fehlersuppression.

## TTS-Warteschlange (KAV-06)

Eindeutige IDs ersetzen den Zähler. Sämtliche Queue-Zustände und Callbacks laufen
auf dem Main Thread. Stop entwertet IDs vor dem Engine-Aufruf; verspätete und
doppelte Callbacks werden ignoriert. `onStop` wird behandelt. Synchron abgelehnte
Ausgaben werden nicht als gelesen gespeichert; asynchrone Fehler geben den
zugehörigen Dialog für einen neuen Versuch frei.
Policy bleibt erhalten: maximal zwei Ausgaben, neue Dialoge per QUEUE_ADD;
Wachstum eines gerade gesprochenen Dialogs ersetzt diesen durch den Gesamttext.
Pause/Neu lesen/Hintergrund stoppen die Queue; bereits angenommene Dialoge bleiben
wie bisher gemerkt, bis Neu lesen oder die bestehende Gedächtnisfrist greift.
Drei Queue-Regressionstests prüfen verspätete/doppelte Callbacks und 50 schnelle
Abbruch-/Neustartfolgen. Echte Engine-Fehler und akustische Sprecherwechsel offen.

TTS-Stand: Debug-Build, Lint und alle 8 JUnit-Tests erfolgreich.

## CI und Repository-Hygiene (KAV-15)

GitHub Actions: Push auf main, Pull Requests und manueller Start; JDK 21,
SDK 36, Wrapper 9.5.0, Debug-Build/Lint/JUnit; Berichte und APK als Artefakte.
Lokale .DS_Store-/Drive-Backup-Dateien aus Git entfernt und ignoriert.
Release-Minifizierung bleibt unverändert. Lokales Sicherungs-ZIP vor der
Extraktion: `Archiv/KameraVorleser_v1.2_vor_stabilisierung.zip` (Basis 3ad0ea9).

## Sprachqualität und Einstellungen (KAV-10/11/13, teilweise KAV-12)

Netzwerkstimmen und als nicht installiert markierte Stimmen werden ausgeschlossen.
Vorhandene Qualität-/Namenssortierung bleibt deterministisch; fehlende Offline-
Stimme führt zu einem Installationshinweis. Pitch-/Rate-Profile bleiben unverändert.
Das Wörterbuch ist extrahiert, doppelte Schlüssel entfernt, Regex-Schlüssel und
Ersetzungen sicher maskiert; Unicode-Wortgrenzen schützen fremde Wörter.
Wirkungslose Pausenersetzungen entfernt. Drei Tests prüfen Namen, Wortgrenzen und
Satzzeichen. Tempo/Lautstärke werden gespeichert und initial mit Reglern abgeglichen.
Akustische Qualität und Flugmodus-Test offen; vollständige Accessibility-/
String-Ressourcen-Überarbeitung und Story-Zonen-Persistenz nicht umgesetzt.

Sprachqualitätsstand: Debug-Build, Lint und alle 11 JUnit-Tests erfolgreich.

Erster CI-Lauf scheiterte vor Gradle: setup-android verlangte das entfernte SDK-
Paket `tools`. Pakete nun explizit auf `platform-tools` begrenzt; SDK 36 und
Build-Tools werden danach gezielt installiert.

Zweiter CI-Befund: `gradle-daemon-jvm.properties` erzwang JetBrains-JDK und tote
Download-URLs. Die Datei verlangt jetzt herstellerneutral JDK 21; lokal und in
CI wird das vorhandene JDK verwendet. Lokaler Build/Lint/11 Tests bestanden.

## Testbasis und Gerät (KAV-12/14, Teilumsetzung)

`TextRules` extrahiert Normalisierung, Levenshtein, Ähnlichkeit, Aktions- und
Benachrichtigungsfilter ohne Änderung ihrer Schwellen. 34 synthetische Textfälle
(16 Dialoge, 12 Aktionshinweise, 6 Meldungen) und Grenzfalltests ergänzt.
Insgesamt 15 JUnit-Testmethoden erfolgreich. Debug-APK, Test-APK und Lint bestanden.
Diese Fälle sind keine repräsentativen Pokopia-OCR-Fixtures mit Bounding-Boxes.

Pixel 10 Pro, per WLAN-ADB, gemeldete API 37: App und Instrumentation installiert.
`BundledOcrSmokeTest` bestanden, synthetischer deutscher Text mit gebündeltem
ML Kit erkannt. Die INTERNET-Berechtigung wurde explizit aus dem zusammengeführten
Manifest entfernt; damit kann die App keine eigenen Internetverbindungen öffnen.
Das beweist weder einen Flugmodus-Hörtest noch die Offline-Fähigkeit jeder TTS-Engine.

Zwei erste Lifecycle-/Einstellungstests scheiterten an der Gerätesperre
(`RESUMED` erwartet, `STOPPED` beobachtet). Die Tests prüfen diesen Umgebungszustand
jetzt vorab und melden ihn als übersprungen. Erfolgreicher entsperrter Lauf noch offen.
Kein bestandenes Lifecycle-Testergebnis aus dem OCR-Test oder Build ableiten.
CI kompiliert auch die Instrumentation; sie führt diese ohne Gerät nicht aus.

Abschlussprüfung: Auch synchrone Exceptions der TTS-Engine geben ihre Ausgabe-ID
frei, damit kein Queue-Platz dauerhaft blockiert bleibt. Lint derzeit 0 Fehler,
53 Warnungen (u. a. vorhandene Layout-/Übersetzungs-/Versionshinweise).

Der zusätzliche Queue-Test simuliert Ablehnung und synchrone Engine-Exception
neben einer bestehenden Ausgabe. Alle 15 Unit-Tests, Lint und beide APK-Builds bestanden.

## Abschließendes Ergebnis

Code-Stand: `7a94ada`, alle Implementierungscommits auf `main` gepusht.
[GitHub-Actions-Lauf 37814138924](https://github.com/ysamjo/kamera-vorleser-android/actions/runs/37814138924)
**erfolgreich**: Linux/JDK 21, Debug-APK, Android Lint, 15 JUnit-Tests und
Instrumentation-APK-Build. Berichte und Debug-APK sind dort als Artefakte abrufbar.
CI führt die Instrumentation ohne Android-Gerät nicht aus.

Die abschließende App- und Test-APK sind auf dem Pixel 10 Pro installiert.
OCR-Geräte-Smoke-Test bestanden; entsperrte Lifecycle-/Reglertests bleiben offen,
da während dieser Sitzung keine Entsperrbestätigung vorlag. API-23/26/30-Matrix,
reale Pokopia-Kameradialoge, akustische Qualität und Flugmodus-Hörtest bleiben offen.

CI-Wartungshinweise ohne Buildfehler: verwendete Actions melden Node-20-/
setup-java-v4-Abkündigungen; der Runner führt sie erfolgreich unter Node 24 aus.
Ein Wechsel der Action-Hauptversionen wurde nicht mit den Stabilitätsfixes vermischt.

Technische Referenzen: [Java-API-Desugaring](https://developer.android.com/studio/write/java8-support),
[VibrationEffect ab API 26](https://developer.android.com/reference/android/os/VibrationEffect).

## Dialogstimmen, Umlaute und Dialoggedächtnis (Oktober 2026)

- Dialoge werden in einer auf 500 Einträge begrenzten Historie aus Sprecher und
  normalisiertem Text gespeichert; JSON liegt ausschließlich in lokalen App-Einstellungen.
  Die bisherige 60-Sekunden-Verfallszeit entfällt.
- Derselbe Text mit einem anderen Sprecher bleibt sprechbar. Bei manueller Wiederholung
  wird nur die sichtbare Zeile freigegeben. Unterbrochene/fehlgeschlagene TTS-Ausgaben
  werden aus der Historie entfernt und können erneut gesprochen werden.
- Erkannte Namenspräfixe wie „Pikachu: Hallo“ werden aus dem Vorlesetext entfernt;
  die Sprecheranzeige bleibt erhalten.
- Sprecherwechsel leeren veraltete TTS-Ausgaben, bevor die neue lokale Offline-Stimme
  mit eigenem Pitch/Tempo angewendet wird. Extreme Pitch-/Rate-Werte wurden begrenzt.
  Deutsche de-DE-Stimmen erhalten bei gleichwertiger Offline-Verfügbarkeit Vorrang.
- Deutsche Zeichen werden für die TTS in NFC normalisiert. Das behebt Unicode-
  Kombinationen aus der OCR, garantiert aber keine gute Aussprache einer fehlerhaften
  oder qualitativ schwachen Android-TTS-Engine.
- Neue JUnit-Regressionstests decken Sprechertrennung, Deduplizierung, Neustart-
  Wiederherstellung, manuelles Neu-Lesen, Namensentfernung, Umlaute und TTS-Abbruch ab.
- **Nicht am Gerät verifiziert:** reales Pokopia-OCR-Namensschild, akustische Qualität
  einzelner deutscher Offline-Stimmen, Timing bei raschem Dialogwechsel und
  Wiederherstellung der Einstellungen auf einem Testgerät. Diese Prüfungen bleiben offen.


## PR #1: erneute Codeprüfung am 24.10.2026

Geprüfter Ausgangsstand: `c5fceb6189691952fb829e29806ec807fb07d8bf`.
Der über GitHub abgerufene PR wurde auf der lokalen Basis rekonstruiert;
der komplette Git-Tree stimmt mit `139d45060f018466891be83594e6791f798df795`
überein (einschließlich Symlinks). Alle 11 geänderten Dateien sowie die
angebundenen Kamera-, TTS-, Text- und Lifecycle-Pfade wurden gelesen.
Der angegebene Actions-Lauf `40069308661` war erfolgreich; er prüft den alten
PR-Stand und belegt keine Validierung der nachstehenden Korrekturen.

### Befunde und Korrekturen

| Priorität | Befund | Korrektur |
| --- | --- | --- |
| P1 | Bereits eingereihte Sprache wurde dauerhaft als gelesen gespeichert; ein Prozessabbruch ließ ungehörte Dialoge verschwinden. | Laufende Dialoge bleiben flüchtig; erst `onDone` speichert abgeschlossene Dialoge. Fehler und Stop entfernen nur laufende Einträge. |
| P1 | „Neu lesen“ löschte einen exakten Schlüssel, während die Duplikatsuche ähnliche OCR-Texte weiter blockierte. | Einmalige, ebenfalls OCR-tolerante Freigabe; abgeschlossene Historie bleibt auch bei Abbruch einer Wiederholung erhalten. |
| P1 | Erweiterung konnte vor der Historienprüfung erneut gesprochen werden. | Historie zuerst prüfen; echte zusätzliche Wörter bleiben neue Dialogteile. |
| P1 | Bei voller Queue erreichte ein neuer Sprecher den Abbruchpfad nicht. | Stabile Sprecherwechsel stoppen die alte Queue vor der Duplikat- und Kapazitätsprüfung. |
| P1 | Gleicher Text konnte die Stabilitätszählung über Sprecherwechsel hinweg übernehmen; fehlendes Schild übernahm beim neuen Dialog die vorige Stimme. | Sprecherwechsel entwerten die Analyse; bei abweichendem Dialog ohne Schild Erzähler verwenden. |
| P1 | Sieben Namensvariationen und Pitch-Clamping führten zu gleichen Figurenprofilen. | Stabile Variation in Tonhöhe und Tempo, unabhängig von Java-Hashcode-Kollisionen; Variation bleibt an Profilgrenzen erhalten. |
| P1 | Skalierung gespeicherter, begrenzter Tempi war nicht reversibel und ignorierte Teile des Reglers. | Tempo direkt aus aktuellem Regler und Figurenprofil berechnen; alte Raten-Einstellungen werden nicht mehr verwendet. |
| P1 | Nach 900 Zeichen abgeschnittener Text wurde als vollständig gelesen gespeichert. | Keine stille Abschneidung; oberhalb des Engine-Limits Hinweis und keine Speicherung. |
| P2 | NFC erst bei TTS ließ zerlegte Umlaute in Sprecherkennung und Historie beschädigen. | NFC auch beim Vergleichen und Entfernen von Namenspräfixen. ä, ö, ü, ß bleiben erhalten. |
| P2 | `restore` verwarf lange, zuvor gespeicherte Dialoge über 1200 Zeichen. | Schlüssel bis 8192 Zeichen zulassen; Langtext-Restore getestet. |
| P2 | Kurze zusätzliche Wörter einschließlich Verneinungen konnten als OCR-Rauschen verschwinden. | Unscharfer Vergleich nur bei gleicher Wortanzahl; bewusste Präfix-Erkennung bleibt erhalten. |
| P2 | `setPitch`/`setSpeechRate`-Fehler wurden ignoriert; Init und synchrone Abschluss-Callbacks konnten Zustand zu früh ändern. | Rückgabewerte prüfen; Initialisierung und Abschluss immer in den Main-Thread-Handler stellen. |
| P2 | Auswahl mehrerer Voice-Slots konnte trotz vorhandener de-DE-Stimme auf andere deutsche Regionen wechseln. | Bei vorhandenen de-DE-Offline-Stimmen nur diese verwenden. |

### Lokale Prüfungen

- 36 JUnit-Testmethoden erfolgreich mit JDK 21/JUnit 4.13.2, direkt per `javac`
  und `JUnitCore` ausgeführt. Sämtliche vorhandenen Unit-Testklassen enthalten;
  keine Netzwerkzugriffe. Neue Fälle prüfen laufende/abgeschlossene Historie,
  Wiederholung nach OCR-Abweichung und Abbruch, Neustart-Snapshots, lange Texte,
  Umlaute, fehlende Namensschilder und Verneinungen.
- Stimmenprüfung: pro Kombination von sechs Basisprofilen und drei Reglerwerten
  1100 synthetische Namen ohne identische Pitch-/Rate-Paare; zusätzlich bekannte
  Namen sowie die Java-Hashcode-Kollision `Aa`/`BB`. Das ist kein Hörtest und
  keine vollständige Liste aller Pokémon.
- Alle Android-Java-Quellen mit SDK-36-`android.jar`, lokal vorhandenen
  Abhängigkeits-JARs und bestehendem `R.jar` kompiliert. Dies ersetzt weder
  Gradle noch Ressourcenverarbeitung, Desugaring, APK-Bau oder Lint.
- `git diff --check` erfolgreich.
- Vollständiger Gradle-Aufruf versucht: Debug-/Release-APK, beide App-Bundles,
  beide Lint-/JUnit-Varianten und Instrumentation-APK. Zunächst verhindert der
  schreibgeschützte Gradle-Cache den Start. Mit beschreibbarem Cache fehlt
  Gradle 9.5; Download scheitert mit `UnknownHostException: services.gradle.org`.
  Vorhandenes Gradle 9.6 scheitert schon vor der Projektkonfiguration an
  `SocketException: Operation not permitted` im File-Lock-Dienst.
- CI-Aufruf auf sämtliche oben genannten Varianten erweitert. Ergebnis des
  neuen Laufs separat festhalten; der alte erfolgreiche Lauf reicht nicht aus.

### Tatsächlicher Installations- und Gerätestatus

`adb devices -l` wurde versucht. Der ADB-Daemon kann in dieser Sitzung den
lokalen Listener nicht öffnen: `could not install *smartsocket* listener:
Operation not permitted`. Es gibt daher **keine bestätigte Geräteliste**;
daraus folgt nicht, dass das Pixel physisch getrennt ist.

**Keine APK installiert. Keine App-Daten gelöscht. Kein anderes Gerät benutzt.**
Der ursprüngliche Ordner `/Users/family/Developer/kamera-vorleser-android` ist
in dieser Sitzung nur lesbar und bleibt auf `main`/`f3c2bfa`; Änderungen entstehen
in `/tmp/pokopia-review` und werden auf dem bestehenden PR-Branch veröffentlicht.

| Gerätetest auf Pixel 10 | Ergebnis dieser Sitzung |
| --- | --- |
| Modell/Seriennummer per ADB bestätigen | Blockiert |
| APK mit `adb -s <bestätigte-ID> install -r` aktualisieren | Nicht durchgeführt |
| Reale Kamera und Pokopia-OCR | Nicht durchgeführt |
| Schnelle Sprecherwechsel und akustisch unterscheidbare Stimmen | Nicht durchgeführt |
| Deutsche Aussprache inklusive ä/ö/ü/ß und Flugmodus | Nicht durchgeführt |
| Pause/Weiter, Neu lesen, Neustart und gespeichertes Dialoggedächtnis | Nicht durchgeführt |
| `connectedDebugAndroidTest` | Blockiert; kein Instrumentation-Ergebnis |

### Verbleibende Grenzen

- Gleiche Figurenprofile mit kleinen numerischen Abweichungen garantieren keine
  hörbar einzigartige Stimme: Die installierte Engine kann Werte quantisieren.
  Die Engine stellt nur endlich viele lokale Grundstimmen bereit.
- Geometrische Namensschild-/ROI-Erkennung und Typewriter-Ruhezeiten benötigen
  weiterhin reale Kamera-Fixtures. Fehlende oder falsch erkannte Namen können
  keinem zuverlässigen Pokémon-Profil zugeordnet werden. Zwei völlig gleiche
  Dialoge ohne unterscheidbares Schild lassen sich nicht sicher zuordnen.
- Unscharfe OCR-Erkennung kann weiterhin ähnlich geschriebene, aber inhaltlich
  verschiedene Sätze derselben Wortanzahl gleichsetzen. Bei Bedarf „Neu lesen“.
- Gedächtnis bleibt auf die letzten 500 abgeschlossenen Dialoge begrenzt.
  Ältere Einträge können erneut gesprochen werden. Ein Absturz unmittelbar
  zwischen hörbarem Ende und persistiertem TTS-Abschluss kann eine Wiederholung
  verursachen; es gibt keine atomare Transaktion zwischen Lautsprecher und Disk.
- Ältere PR-Versionen bereits fälschlich gespeicherte Queue-Einträge lassen sich
  rückwirkend nicht von tatsächlich gehörten Einträgen unterscheiden.
- API-23/26/30-Kompatibilität und subjektive Natürlichkeit sind ohne Gerätetests
  nicht nachgewiesen. Keine Freigabe als vollständig am Pixel getestet ableiten.

Zusätzlicher Randfall der Abschlussprüfung: Die alte Erweiterungslogik zählte
nur durch Leerzeichen getrennte Wörter. Bei `Hallo!Wie geht es?` nach `Hallo!`
verschwand dadurch „Wie“; bei Erweiterung des letzten Worts konnte die Ausgabe
ganz ausfallen. `DialogueText.extensionSuffix` zählt nun Unicode-Wörter und
liest bei fehlender Wortgrenze den vollständigen Text. Eigener Regressionstest.


CI-Nachprüfung: Lauf [40077860630](https://github.com/ysamjo/kamera-vorleser-android/actions/runs/40077860630)
auf `e13e2b1` bestand mit Debug-/Release-APK, Debug-/Release-App-Bundles,
Debug-Lint, Debug-Unit-Tests und Instrumentation-APK. Das detaillierte Log zeigt,
dass die AGP-Sammelbefehle `lint` und `test` nur Debug geprüft haben.
Die CI fordert deshalb nun beide Varianten ausdrücklich an;
`android.onlyEnableUnitTestForTheTestedBuildType=false` aktiviert auch die
Release-Unit-Tests. Ergebnisse des abschließenden Laufs stehen in PR #1.


## Nutzerbefunde: Namensschild, Stimmen, Fokus und Scrollen (24.10.2026)

Ausgangsstand: PR #1 / `318518e`. Die zuvor installierte APK konnte in dieser
Sitzung nicht festgestellt werden; die dort beobachteten Fehler werden nicht
als Gerätetest des veröffentlichten PR-Stands gewertet.

- Erkennungston und Sprecherwechselton einschließlich ToneGenerator entfernt.
  Vibration und VIBRATE-Berechtigung ebenfalls entfernt, unabhängig von alten
  Sound-Einstellungen. Die bisherige Sound-Schaltfläche öffnet die Stimmenauswahl.
- Geometrische Namensschildsuche akzeptiert das Schild nun auch dann, wenn es
  selbst in der Story-ROI liegt. „Professor“ und „Tangoloss“ können aus getrennten
  OCR-Zeilen zusammengesetzt werden; beide Schreibweisen nutzen dieselbe Identität.
  Ein bekannter zusammengeführter Professor-Präfix wird ebenfalls entfernt.
  Satz-/Aktionszeilen werden nicht als Namensschild bevorzugt. Synthetische
  Geometrien ersetzen keine realen Pokopia-Kamera-Fixtures.
- Pro Sprecher wird ein echter installierter deutscher Offline-Voice-Name lokal
  gespeichert. Freie Stimmen werden zunächst separat vergeben, anschließend wird
  die bisher am wenigsten verwendete Stimme genutzt. Manuelle Auswahl pro Figur,
  Umlaut-Hörprobe und Link zu Android-TTS-Einstellungen ergänzt. Stimmennamen statt
  Listenindizes erhalten die Zuordnung auch bei geänderter Stimmenreihenfolge.
  Entfernte Stimmen werden durch eine verfügbare ersetzt. Numerische Figurenprofile
  bleiben moderat; satzzeichenabhängige Tonhöhen-/Temposprünge entfallen.
- NFC-Erhalt von ä/ö/ü/ß bleibt getestet. Die App verändert keine Umlaute in ae/oe/ue.
  Die tatsächliche deutsche Aussprache und Natürlichkeit der installierten Engine
  sind ohne Hörtest ausdrücklich nicht bestätigt. Es werden keine neuen Sprachmodelle
  oder Cloud-Stimmen mitgeliefert.
- Tippen auf die Vorschau setzt CameraX-Autofokus und Belichtungsmesspunkt; ein
  farbiger Rahmen meldet Erfolg/Fehler. Fokus bleibt bis zur nächsten Aktion bzw.
  Kamera-Unterbrechung erhalten; langes Drücken aktiviert wieder Autofokus.
  Mehrfingergesten lösen keinen Fokus-Tap aus. Hardwareprüfung auf Pixel bleibt offen.
- Scrollfenster werden mit bereits gehörten und seriell eingereihten Fenstern
  desselben Sprechers verglichen. Exakte Wortüberlappung ab drei Wörtern sowie
  Präfix-Erweiterungen geben nur den neuen Rest aus; vollständig gehörte Ausschnitte
  bleiben still. Sprecherzuordnung läuft bei gleichem/überlappendem Dialog ohne
  zeitgesteuerten Wechsel zur Erzählerstimme weiter. „Neu lesen“ gibt das sichtbare
  Fenster einmal vollständig frei. Nur onDone speichert; Fehler/Stop verwerfen auch
  abhängige Scroll-Suffixe, verspätete Callbacks bleiben wirkungslos.

Prüfung: 51 JUnit-Testmethoden direkt mit JDK 21/JUnit 4.13.2 erfolgreich,
alle Android-Java-Quellen mit SDK 36, vorhandenen Abhängigkeiten und bestehendem
R.jar kompiliert. AAPT2 hat die Ressourcen kompiliert; das ist kein vollständiger
Ressourcen-Link und kein APK-Build. `git diff --check` bestanden.
Vollständiger Gradle-Aufruf versucht; fehlende Distribution 9.5 und gesperrte
DNS-Auflösung (`services.gradle.org`) blockieren lokale Builds. CI-Ergebnis des
neuen Commits separat prüfen; ältere grüne Läufe belegen diese Änderungen nicht.

ADB erneut versucht: Listener weiterhin `Operation not permitted`. Kein Modell,
keine Seriennummer und keine installierte Version bestätigt. Keine Installation,
Deinstallation, Datenlöschung oder echte Kamera-/Hör-/Fokus-/Neustartprüfung.

Grenzen: Endlich viele Grundstimmen garantieren keine eigene natürliche Stimme
für jede Figur; unterschiedliche Pitch-/Rate-Werte garantieren keine hörbare
Einzigartigkeit. Ohne mindestens drei überlappende Wörter oder bei OCR-Fehlern in
diesem Übergang kann ein Scrollfenster vollständig erneut gelesen werden.
Sehr schnelles Scrollen bei voller Zwei-Ausgaben-Queue oder vor stabiler OCR
kann Text verlieren. Fehlende/falsch erkannte Namensschilder bleiben mehrdeutig.
API-23/26/30-Gerätematrix, Flugmodus und akustische Abnahme bleiben offen.

