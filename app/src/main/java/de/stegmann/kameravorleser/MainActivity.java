package de.stegmann.kameravorleser;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.pm.ResolveInfo;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.media.AudioManager;
import android.media.Image;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Size;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.view.ScaleGestureDetector;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.ZoomState;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.android.material.button.MaterialButton;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import static de.stegmann.kameravorleser.TextRules.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONException;

public class MainActivity extends AppCompatActivity {
    private static final long ANALYSIS_INTERVAL_MS = DialogueStability.ANALYSIS_INTERVAL_MS;
    private static final int MAX_REMEMBERED_LINES = 500;
    private static final String KEY_DIALOGUE_HISTORY = "dialogueHistoryV2";
    private static final int MAX_QUEUED_UTTERANCES = 2;
    private static final float SPEAKER_TOP_RATIO = 0.70f;
    private static final float SPEAKER_BOTTOM_RATIO = 0.81f;
    private static final String NARRATOR = "Erzähler";
    private static final String PREFS_NAME = "KameraVorleserPrefs";
    private static final String KEY_SOUNDS_ENABLED = "soundsEnabled";
    private static final String KEY_GAME_PROFILE = "gameProfileV1";
    private static final String THORSTEN_ENGINE = "com.k2fsa.sherpa.onnx.tts.engine";
    private static final String THORSTEN_SETUP = "thorstenEngineConfiguredV1";
    private static final String THORSTEN_DOWNLOAD = "https://k2-fsa.github.io/sherpa/onnx/tts/apk-engine.html";
    private static final String TINYVOCA_ENGINE = "de.stegmann.kameravorleser.tinyvoca";
    private static final String TINYVOCA_SETUP = "tinyVocaConfiguredV1";
    private static final String KEY_TINYVOCA_VOICE = "tinyVocaVoiceV1";
    private static final String NEUTTS_ENGINE = "de.stegmann.kameravorleser.neutts";
    private static final String KEY_NEUTTS_VOICE = "neuTtsVoiceV1";

    // OCR & Text-Erkennungs-Schwellwerte
    private static final int MIN_SPEAKER_NAME_LENGTH = 2;
    private static final int MAX_SPEAKER_NAME_LENGTH = 28;
    private static final int MAX_SPEAKER_NAME_WORDS = 3;

    // UI-Region-Schwellwerte
    private static final float SPEAKER_MAX_CENTER_X = 0.62f; // Speaker-Namen maximal bei 62% horizontal
    private static final float SPEAKER_MAX_WIDTH = 0.36f; // Speaker-Namen maximal 36% Bildbreite
    private static final float STORY_GAP_MAX_HEIGHT_RATIO = 0.14f; // Max Abstand Speaker->Story: 14% Bildhöhe
    private static final float STORY_GAP_MAX_HORIZONTAL_RATIO = 0.25f; // Max horizontaler Abstand: 25%

    private PreviewView previewView;
    private volatile Size previewSize = new Size(0, 0);
    private TextView statusText;
    private TextView speakerText;
    private TextView recognizedText;
    private TextView confidenceText;
    private View dialoguePanel;
    private TextView readNowHint;
    private MaterialButton pauseButton;
    private MaterialButton zoomButton;
    private Camera camera;

    private final AtomicBoolean ocrBusy = new AtomicBoolean(false);
    private final SpeechQueue speechQueue = new SpeechQueue();
    private final DialogueHistory dialogueHistory = new DialogueHistory(MAX_REMEMBERED_LINES);
    private final List<Voice> germanVoices = new ArrayList<>();
    private ExecutorService cameraExecutor;
    private ExecutorService analysisExecutor = Executors.newSingleThreadExecutor();
    private TextRecognizer textRecognizer;
    private TextToSpeech textToSpeech;
    private CloudSpeechPlayer cloudPlayer;
    private TinyVocaSpeechPlayer tinyVocaPlayer;
    private NeuTtsSpeechPlayer neuTtsPlayer;
    private CloudCredentials cloudCredentials;
    private boolean cloudSpeechEnabled;
    private String fishKey = "", googleKey = "";
    private long nextCloudAttemptAt;
    private String interruptedDialogueKey;
    private final VoiceAssignments cloudFishAssignments = new VoiceAssignments();
    private final VoiceAssignments cloudGoogleAssignments = new VoiceAssignments();
    private final VoiceAssignments tinyVocaAssignments = new VoiceAssignments();
    private final VoiceAssignments neuTtsAssignments = new VoiceAssignments();
    private String selectedTinyVocaVoice = TinyVocaVoiceCatalog.DEFAULT_VOICE;
    private String selectedNeuTtsVoice = NeuTtsVoiceCatalog.DEFAULT_VOICE;
    private volatile boolean ttsReady = false;
    private volatile boolean paused = false;
    private volatile boolean foreground = false;
    private volatile boolean destroyed = false;
    private final AtomicInteger analysisGeneration = new AtomicInteger();
    private volatile long lastAnalysisAt = 0L;
    private String currentSpeaker = NARRATOR;
    private ZeldaTheme.Style speakerTheme = ZeldaTheme.Style.NORMAL;
    private boolean statusIsGood = true;
    private String readableDialogue;
    private boolean readableSystemDialogue;
    private String lastSkipLog = "";
    private long lastSkipLogAt = 0L;
    private final SpeakerLabels.Tracker speakerTracker = new SpeakerLabels.Tracker(NARRATOR);
    private final DialogueStability dialogueStability = new DialogueStability();
    private final StoryAudioIndex.PrefixStability earlyPrefixStability = new StoryAudioIndex.PrefixStability();
    private volatile StoryAudioIndex storyAudioIndex = StoryAudioIndex.empty();
    private float speechRate = 1.0f;
    private boolean characterEffects;
    private String cachedSpeaker = "";
    private float cachedPitch = 1.0f;
    private float cachedRate = 1.0f;
    private float volume = 0.8f;
    private int speechGeneration;
    private String selectedEngine = "";
    private String selectedVoice = "";
    private volatile int speechDialogsOpen;
    private volatile boolean previewSpeech;
    private volatile boolean cameraSwitchPending;
    private boolean cameraSwitchReady;
    private Runnable pendingCameraChange;
    private final VoiceSelection voiceSelection = new VoiceSelection();
    private ProcessCameraProvider cameraProvider;
    private CameraInfo standardCamera;
    private CameraInfo wideCamera;

    private String previousSpeaker = "";

    // Erkennungsprofil: POKOPIA = bewährte Literale, GENERIC_LOWER_THIRD = unteres Drittel (Zelda-like Spiele)
    private volatile GameProfile gameProfile = GameProfile.POKOPIA;

    // Dialog & Satzfluss-Tracking (Wachstum, Klick-Erweiterung, Duplikatvermeidung)
    private String lastSpokenNormalized = "";
    private String lastSpokenSpeaker = "";

    // Sound feedback
    private boolean soundsEnabled = true;
    private ToneGenerator toneGenerator;

    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    showStatus("Kamerazugriff wird benötigt", false);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Edge-to-Edge & Immersive Statusleiste im Querformat
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        hideSystemBars();

        setContentView(R.layout.activity_main);

        // Window Insets Listener: Verhindert, dass HUD-Elemente jemals über Statusleiste,
        // Kamera-Notch (DisplayCutout) oder Navigationsleiste ragen
        View mainRoot = findViewById(R.id.mainRoot);
        ViewCompat.setOnApplyWindowInsetsListener(mainRoot, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );

            View topPanel = findViewById(R.id.topPanel);
            if (topPanel != null) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) topPanel.getLayoutParams();
                lp.topMargin = insets.top + dpToPx(8);
                lp.leftMargin = insets.left + dpToPx(12);
                lp.rightMargin = insets.right + dpToPx(12);
                topPanel.setLayoutParams(lp);
            }

            View dialogPanel = findViewById(R.id.dialogPanel);
            if (dialogPanel != null) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) dialogPanel.getLayoutParams();
                lp.leftMargin = insets.left + dpToPx(16);
                dialogPanel.setLayoutParams(lp);
            }

            View controlPanel = findViewById(R.id.controlPanel);
            if (controlPanel != null) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) controlPanel.getLayoutParams();
                lp.rightMargin = insets.right + dpToPx(14);
                controlPanel.setLayoutParams(lp);
            }

            return windowInsets;
        });

        previewView = findViewById(R.id.previewView);
        previewSize = new Size(previewView.getWidth(), previewView.getHeight());
        previewView.addOnLayoutChangeListener((v, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) ->
                previewSize = new Size(right - left, bottom - top));
        statusText = findViewById(R.id.statusText);
        speakerText = findViewById(R.id.speakerText);
        recognizedText = findViewById(R.id.recognizedText);
        confidenceText = findViewById(R.id.confidenceText);
        dialoguePanel = findViewById(R.id.dialogPanel);
        readNowHint = findViewById(R.id.readNowHint);
        dialoguePanel.setOnClickListener(view -> readNow());
        setReadableDialogue(null);
        pauseButton = findViewById(R.id.pauseButton);
        zoomButton = findViewById(R.id.zoomButton);
        zoomButton.setOnClickListener(view -> showCameraPicker());
        findViewById(R.id.speechButton).setOnClickListener(view -> showSpeechSettings());
        setupPinchToZoom();
        SeekBar speedSeekBar = findViewById(R.id.speedSeekBar);
        SeekBar volumeSeekBar = findViewById(R.id.volumeSeekBar);
        Button repeatButton = findViewById(R.id.repeatButton);
        MaterialButton soundsToggleButton = findViewById(R.id.soundsToggleButton);

        cameraExecutor = Executors.newSingleThreadExecutor();
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        cloudCredentials = new CloudCredentials(this);
        cloudPlayer = new CloudSpeechPlayer(this, new CloudSpeechPlayer.Listener() {
            @Override public void status(String id, String message) {
                if (foreground && !destroyed && speechQueue.contains(id)) showStatus(message, true);
            }
            @Override public void finished(String id, boolean failed, boolean partiallyPlayed) {
                finishSpeech(id, failed, partiallyPlayed);
            }
        });
        tinyVocaPlayer = new TinyVocaSpeechPlayer(this, new TinyVocaSpeechPlayer.Listener() {
            @Override public void status(String id, String message) {
                if (foreground && !destroyed && speechQueue.contains(id)) showStatus(message, true);
            }
            @Override public void finished(String id, boolean failed, boolean partiallyPlayed) {
                finishSpeech(id, failed, partiallyPlayed);
            }
        });
        neuTtsPlayer = new NeuTtsSpeechPlayer(this, new NeuTtsSpeechPlayer.Listener() {
            @Override public void status(String id, String message) {
                if (foreground && !destroyed && speechQueue.contains(id)) showStatus(message, true);
            }
            @Override public void finished(String id, boolean failed, boolean partiallyPlayed) {
                finishSpeech(id, failed, partiallyPlayed);
            }
        });
        new Thread(() -> {
            StoryAudioIndex loaded = StoryAudioIndex.load(new java.io.File(getFilesDir(), "story-pack"));
            if (!destroyed) {
                storyAudioIndex = loaded;
                android.util.Log.d("PokopiaTts", "Story-Pack geladen: " + loaded.size() + " Einträge");
            }
        }, "StoryPackLoader").start();

        // Load sound preference
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        loadDialogueHistory(prefs);
        // Einmaliger Wechsel auch für bestehende Installationen; spätere manuelle Wahl bleibt erhalten.
        boolean hadThorstenSetup = prefs.getBoolean(THORSTEN_SETUP, false);
        boolean hadCloudSetup = prefs.getBoolean("cloudSpeechConfiguredV1", false);
        if (!hadThorstenSetup) {
            prefs.edit().putString("speechEngine", THORSTEN_ENGINE)
                    .putString("speechVoice:" + THORSTEN_ENGINE, "")
                    .putBoolean("characterEffects", false).putBoolean(THORSTEN_SETUP, true).apply();
        }
        if (!hadCloudSetup) {
            prefs.edit().putBoolean("cloudSpeechConfiguredV1", true)
                    .putBoolean("cloudSpeechEnabled", false)
                    .putBoolean(TINYVOCA_SETUP, true)
                    .putString("speechEngine", TINYVOCA_ENGINE)
                    .putBoolean("characterEffects", true).apply();
        }
        CloudVoiceSettings.migrate(prefs);
        restoreCloudAssignments(prefs, "cloudFishAssignments", cloudFishAssignments);
        restoreCloudAssignments(prefs, "cloudGoogleAssignments", cloudGoogleAssignments);
        restoreCloudAssignments(prefs, "tinyVocaAssignments", tinyVocaAssignments);
        restoreCloudAssignments(prefs, "neuTtsAssignments", neuTtsAssignments);
        selectedTinyVocaVoice = prefs.getString(KEY_TINYVOCA_VOICE, TinyVocaVoiceCatalog.DEFAULT_VOICE);
        if (!TinyVocaVoiceCatalog.isCleanVoice(selectedTinyVocaVoice)) {
            selectedTinyVocaVoice = TinyVocaVoiceCatalog.DEFAULT_VOICE;
        }
        selectedNeuTtsVoice = prefs.getString(KEY_NEUTTS_VOICE, NeuTtsVoiceCatalog.DEFAULT_VOICE);
        if (!NeuTtsVoiceCatalog.isKnownVoice(selectedNeuTtsVoice)) {
            selectedNeuTtsVoice = NeuTtsVoiceCatalog.DEFAULT_VOICE;
        }
        soundsEnabled = prefs.getBoolean(KEY_SOUNDS_ENABLED, true);
        speechRate = prefs.getFloat("speechRate", 1.0f);
        volume = prefs.getFloat("volume", 0.8f);
        if (Float.isNaN(speechRate) || Float.isInfinite(speechRate)) speechRate = 1.0f;
        if (Float.isNaN(volume) || Float.isInfinite(volume)) volume = 0.8f;
        speechRate = Math.max(0.75f, Math.min(1.75f, speechRate));
        volume = Math.max(0f, Math.min(1f, volume));
        speedSeekBar.setProgress(Math.round((speechRate - 0.75f) * 100));
        volumeSeekBar.setProgress(Math.round(volume * 100));
        characterEffects = prefs.getBoolean("characterEffects", false);
        selectedEngine = prefs.getString("speechEngine", "");
        gameProfile = "generic".equals(prefs.getString(KEY_GAME_PROFILE, "pokopia"))
                ? GameProfile.GENERIC_LOWER_THIRD : GameProfile.POKOPIA;
        startSpeechEngine(selectedEngine);

        // Initialize tone generator for audio feedback
        toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 50);

        // Update sounds toggle button state
        updateSoundsToggleButton(soundsToggleButton);
        soundsToggleButton.setOnClickListener(view -> {
            toggleSounds();
            updateSoundsToggleButton(soundsToggleButton);
        });

        pauseButton.setOnClickListener(view -> {
            paused = !paused;
            invalidateAnalysis();
            pauseButton.setText(paused ? "WEITER" : "PAUSE");
            pauseButton.setIconResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
            if (paused) {
                stopSpeech();
                showStatus("Pausiert", false);
            } else {
                showStatus(ttsReady ? "Suche Text …" : "Sprachausgabe unter STIMME einrichten", ttsReady);
            }
        });

        repeatButton.setOnClickListener(view -> {
            invalidateAnalysis();
            stopSpeech();
            interruptedDialogueKey = null;
            // Nur die sichtbare Zeile erneut zulassen, die Historie bleibt erhalten.
            dialogueHistory.allowRepeat(currentSpeaker, recognizedText.getText().toString());
            resetLastSpoken();
            showStatus("Aktueller Dialog kann erneut gelesen werden", true);
        });

        speedSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;

                speechRate = 0.75f + (progress / 100f);
                prefs.edit().putFloat("speechRate", speechRate).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        volumeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                volume = progress / 100f;
                prefs.edit().putFloat("volume", volume).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void startSpeechEngine(String engine) {
        ttsReady = false;
        invalidateAnalysis();
        stopSpeech();
        if (textToSpeech != null) textToSpeech.shutdown();
        textToSpeech = null;
        germanVoices.clear();
        cachedSpeaker = "";
        voiceSelection.reset();
        int generation = ++speechGeneration;
        selectedEngine = engine;
        selectedVoice = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString("speechVoice:" + engine, "");
        SharedPreferences cloudPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        cloudSpeechEnabled = cloudPrefs.getBoolean("cloudSpeechEnabled", true);
        if (cloudSpeechEnabled) {
            if (tinyVocaPlayer != null) tinyVocaPlayer.releaseSynthesizer();
            if (neuTtsPlayer != null) neuTtsPlayer.releaseSynthesizer();
            try {
                String[] keys = cloudCredentials.read();
                fishKey = keys[0]; googleKey = keys[1];
                boolean fishConfigured = !fishKey.isEmpty() && !CloudVoiceProfiles.parse(
                        cloudPrefs.getString("cloudFishVoices", CloudVoiceProfiles.FISH_DEFAULTS), true).isEmpty();
                ttsReady = fishConfigured || !googleKey.isEmpty();
                String cloudStatus = !ttsReady ? "Fish Audio / Google unter STIMME einrichten"
                        : !fishConfigured ? "Nur Google-Backup konfiguriert · Fish Audio fehlt"
                        : googleKey.isEmpty() ? "Fish Audio konfiguriert · Google-Backup fehlt"
                        : "Fish Audio → Google-Backup konfiguriert";
                showStatus(cloudStatus, ttsReady);
            } catch (Exception error) { showStatus("Cloud-Zugänge unter STIMME prüfen", false); }
            return;
        }
        if (NEUTTS_ENGINE.equals(engine)) {
            if (tinyVocaPlayer != null) tinyVocaPlayer.releaseSynthesizer();
            showStatus("NeuTTS Mini 1 wird geladen …", true);
            neuTtsPlayer.warmup((ready, errorMessage) -> {
                if (destroyed || generation != speechGeneration) return;
                ttsReady = ready;
                if (ready) {
                    showStatus(paused ? "Pausiert" : "NeuTTS Mini 1 bereit · 3 DE-Stimmen offline", true);
                } else {
                    showStatus("NeuTTS nicht verfügbar: " + errorMessage, false);
                }
            });
            return;
        }
        if (TINYVOCA_ENGINE.equals(engine)) {
            if (neuTtsPlayer != null) neuTtsPlayer.releaseSynthesizer();
            showStatus("Kartoffel TinyVoca wird geladen …", true);
            tinyVocaPlayer.warmup((ready, errorMessage) -> {
                if (destroyed || generation != speechGeneration) return;
                ttsReady = ready;
                if (ready) {
                    showStatus(paused ? "Pausiert" : "Kartoffel TinyVoca bereit · 73 Stimmen offline", true);
                } else {
                    showStatus("TinyVoca nicht verfügbar: " + errorMessage, false);
                }
            });
            return;
        }
        if (tinyVocaPlayer != null) tinyVocaPlayer.releaseSynthesizer();
        if (neuTtsPlayer != null) neuTtsPlayer.releaseSynthesizer();
        // Der Android-Konstruktor kann bei fehlendem Paket sonst auf die Systemengine ausweichen.
        if (!engine.isEmpty() && installedEngines().stream().noneMatch(info -> info.name.equals(engine))) {
            showStatus(engine.equals(THORSTEN_ENGINE)
                    ? "Thorsten-Engine fehlt · STIMME → Thorsten einrichten"
                    : "Gewählte Sprachengine fehlt · bitte unter STIMME auswählen", false);
            return;
        }
        showStatus("Sprachengine wird geladen …", true);
        // Ein synchroner oder veralteter Init darf niemals eine andere Engine konfigurieren.
        textToSpeech = new TextToSpeech(this, status ->
                new android.os.Handler(getMainLooper()).post(() -> {
                    if (!destroyed && generation == speechGeneration) initializeSpeech(status);
                }), engine.isEmpty() ? null : engine);
    }

    private boolean isTinyVocaActive() {
        return !cloudSpeechEnabled && TINYVOCA_ENGINE.equals(selectedEngine);
    }

    private boolean isNeuTtsActive() {
        return !cloudSpeechEnabled && NEUTTS_ENGINE.equals(selectedEngine);
    }

    private void showSpeechSettings() {
        invalidateAnalysis();
        stopSpeech();
        String[] choices = {
                "NeuTTS Mini 1 (Offline, Streaming) aktivieren",
                "NeuTTS-Grundstimme auswählen (" + selectedNeuTtsVoice + ")",
                "Kartoffel TinyVoca (Offline, 73 Stimmen) aktivieren",
                "TinyVoca-Grundstimme auswählen (" + selectedTinyVocaVoice + ")",
                "Fish Audio + Google-Backup einrichten",
                "Probehören: Umlaute und Sprecherwechsel",
                "Figureneffekte: " + (characterEffects ? "EIN" : "AUS"),
                "Normales Sprechtempo (1,0×)",
                "Lokale Sprachengine auswählen",
                "Deutsche Offline-Stimme auswählen",
                "Thorsten einrichten / aktivieren",
                "Story-Zone: Pokopia / Weitere Spiele (unteres Drittel)"
        };
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Sprachausgabe")
                .setItems(choices, (d, which) -> {
                    if (which == 0) {
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                                .putBoolean("cloudSpeechEnabled", false)
                                .putString("speechEngine", NEUTTS_ENGINE).apply();
                        startSpeechEngine(NEUTTS_ENGINE);
                    } else if (which == 1) {
                        showNeuTtsVoicePicker();
                    } else if (which == 2) {
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                                .putBoolean("cloudSpeechEnabled", false)
                                .putString("speechEngine", TINYVOCA_ENGINE)
                                .putBoolean(TINYVOCA_SETUP, true).apply();
                        startSpeechEngine(TINYVOCA_ENGINE);
                    } else if (which == 3) {
                        showTinyVocaVoicePicker();
                    } else if (which == 4) {
                        showSpeechDialog(CloudSpeechSettingsDialog.create(this,
                                getSharedPreferences(PREFS_NAME, MODE_PRIVATE), cloudCredentials, () -> {
                                    nextCloudAttemptAt = 0;
                                    startSpeechEngine(selectedEngine);
                                }));
                    } else if (which == 5) previewVoices();
                    else if (which == 6) {
                        characterEffects = !characterEffects;
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                                .putBoolean("characterEffects", characterEffects).apply();
                        cachedSpeaker = "";
                        voiceSelection.reset();
                        showStatus(characterEffects ? "Figureneffekte eingeschaltet" : "Figureneffekte ausgeschaltet", true);
                    } else if (which == 7) {
                        speechRate = 1f;
                        ((SeekBar) findViewById(R.id.speedSeekBar)).setProgress(25);
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putFloat("speechRate", 1f).apply();
                        cachedSpeaker = "";
                        showStatus("Sprechtempo auf 1,0× gesetzt", true);
                    } else if (which == 8) showEnginePicker();
                    else if (which == 9) {
                        if (isNeuTtsActive()) showNeuTtsVoicePicker();
                        else if (isTinyVocaActive()) showTinyVocaVoicePicker();
                        else showVoicePicker();
                    } else if (which == 10) setupThorsten();
                    else showGameProfilePicker();
                }).setNegativeButton("Schließen", null).create();
        showSpeechDialog(dialog);
    }

    private void showNeuTtsVoicePicker() {
        List<String> voices = NeuTtsVoiceCatalog.voices();
        String[] labels = new String[voices.size()];
        int checked = 0;
        for (int i = 0; i < voices.size(); i++) {
            String voice = voices.get(i);
            labels[i] = NeuTtsVoiceCatalog.labelFor(voice);
            if (voice.equals(selectedNeuTtsVoice)) checked = i;
        }
        showSpeechDialog(new AlertDialog.Builder(this)
                .setTitle("NeuTTS-Grundstimme (3 DE-Stimmen offline)")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    stopSpeech();
                    selectedNeuTtsVoice = voices.get(which);
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString(KEY_NEUTTS_VOICE, selectedNeuTtsVoice)
                            .putBoolean("cloudSpeechEnabled", false)
                            .putString("speechEngine", NEUTTS_ENGINE).apply();
                    cachedSpeaker = "";
                    if (!isNeuTtsActive()) {
                        startSpeechEngine(NEUTTS_ENGINE);
                    } else {
                        showStatus("NeuTTS-Grundstimme: " + selectedNeuTtsVoice, true);
                    }
                    dialog.dismiss();
                }).setNegativeButton("Abbrechen", null).create());
    }

    private void showTinyVocaVoicePicker() {
        List<String> voices = TinyVocaVoiceCatalog.cleanVoices();
        String[] labels = new String[voices.size()];
        int checked = 0;
        for (int i = 0; i < voices.size(); i++) {
            String voice = voices.get(i);
            labels[i] = TinyVocaVoiceCatalog.labelFor(voice);
            if (voice.equals(selectedTinyVocaVoice)) checked = i;
        }
        showSpeechDialog(new AlertDialog.Builder(this)
                .setTitle("TinyVoca-Grundstimme (73 Stimmen offline)")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    stopSpeech();
                    selectedTinyVocaVoice = voices.get(which);
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString(KEY_TINYVOCA_VOICE, selectedTinyVocaVoice)
                            .putBoolean("cloudSpeechEnabled", false)
                            .putString("speechEngine", TINYVOCA_ENGINE)
                            .putBoolean(TINYVOCA_SETUP, true).apply();
                    cachedSpeaker = "";
                    if (!isTinyVocaActive()) {
                        startSpeechEngine(TINYVOCA_ENGINE);
                    } else {
                        showStatus("TinyVoca-Grundstimme: " + selectedTinyVocaVoice, true);
                    }
                    dialog.dismiss();
                }).setNegativeButton("Abbrechen", null).create());
    }

    private void showGameProfilePicker() {
        String[] choices = {"Pokopia (Standard)",
                "Weitere Spiele – Sprechblasen im unteren Drittel (z. B. Zelda Ocarina of Time)"};
        int checked = gameProfile == GameProfile.GENERIC_LOWER_THIRD ? 1 : 0;
        showSpeechDialog(new AlertDialog.Builder(this).setTitle("Story-Erkennungsprofil")
                .setSingleChoiceItems(choices, checked, (dialog, which) -> {
                    gameProfile = which == 1 ? GameProfile.GENERIC_LOWER_THIRD : GameProfile.POKOPIA;
                    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                            .putString(KEY_GAME_PROFILE, which == 1 ? "generic" : "pokopia").apply();
                    dialog.dismiss();
                }).setNegativeButton("Schließen", null).create());
    }

    private void showSpeechDialog(AlertDialog dialog) {
        speechDialogsOpen++;
        dialog.setOnDismissListener(d -> {
            speechDialogsOpen--;
            invalidateAnalysis();
        });
        dialog.show();
    }

    private List<TextToSpeech.EngineInfo> installedEngines() {
        List<TextToSpeech.EngineInfo> engines = new ArrayList<>();
        for (ResolveInfo resolved : getPackageManager().queryIntentServices(
                new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)) {
            if (resolved.serviceInfo == null || !resolved.serviceInfo.enabled) continue;
            String name = resolved.serviceInfo.packageName;
            if (engines.stream().anyMatch(info -> info.name.equals(name))) continue;
            TextToSpeech.EngineInfo info = new TextToSpeech.EngineInfo();
            info.name = name;
            info.label = resolved.loadLabel(getPackageManager()).toString();
            engines.add(info);
        }
        return engines;
    }

    private void setupThorsten() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString("speechEngine", THORSTEN_ENGINE).putBoolean("characterEffects", false).apply();
        characterEffects = false;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean("cloudSpeechEnabled", false).apply();
        startSpeechEngine(THORSTEN_ENGINE);
        if (textToSpeech != null) return;
        showSpeechDialog(new AlertDialog.Builder(this).setTitle("Deutsche Thorsten-Engine installieren")
                .setMessage("Auf der offiziellen Downloadseite die Engine-APK für vits-piper-de_DE-thorsten-high und dein Gerät installieren. Danach hier erneut aktivieren. Die Sprachdaten sind in dieser Engine-APK enthalten; das Modellarchiv allein reicht nicht. Alle Sprachberechnungen laufen anschließend auf dem Gerät.")
                .setPositiveButton("Downloadseite öffnen", (dialog, which) -> {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(THORSTEN_DOWNLOAD))); }
                    catch (ActivityNotFoundException error) { showStatus("Kein Browser zum Öffnen der Downloadseite vorhanden", false); }
                }).setNegativeButton("Schließen", null).create());
    }

    private void showEnginePicker() {
        List<TextToSpeech.EngineInfo> engines = installedEngines();
        engines.sort(Comparator.comparing(info -> info.label));
        String[] labels = new String[engines.size() + 3];
        labels[0] = "NeuTTS Mini 1 (integriert, Streaming offline)";
        labels[1] = "Kartoffel TinyVoca (integriert, 73 Stimmen offline)";
        labels[2] = "Android-Standard";
        int checked = NEUTTS_ENGINE.equals(selectedEngine) ? 0
                : (TINYVOCA_ENGINE.equals(selectedEngine) ? 1 : (selectedEngine.isEmpty() ? 2 : -1));
        for (int i = 0; i < engines.size(); i++) {
            labels[i + 3] = engines.get(i).label;
            if (engines.get(i).name.equals(selectedEngine)) checked = i + 3;
        }
        showSpeechDialog(new AlertDialog.Builder(this).setTitle("Lokale Sprachengines")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    String engine = which == 0 ? NEUTTS_ENGINE
                            : (which == 1 ? TINYVOCA_ENGINE : (which == 2 ? "" : engines.get(which - 3).name));
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString("speechEngine", engine)
                            .putBoolean("cloudSpeechEnabled", false).apply();
                    startSpeechEngine(engine);
                    dialog.dismiss();
                }).setNegativeButton("Abbrechen", null).create());
    }

    private void showVoicePicker() {
        if (!ttsReady || germanVoices.isEmpty()) {
            showSpeechDialog(new AlertDialog.Builder(this).setTitle("Offline-Stimme fehlt")
                    .setMessage("Bitte deutsche Sprachdaten in den Android-Einstellungen der gewählten Engine installieren oder eine andere Engine wählen.")
                    .setPositiveButton("OK", null).create());
            return;
        }
        String[] labels = new String[germanVoices.size() + 1];
        labels[0] = "Automatisch nach Qualität";
        int checked = 0;
        for (int i = 0; i < germanVoices.size(); i++) {
            labels[i + 1] = germanVoices.get(i).getName();
            if (germanVoices.get(i).getName().equals(selectedVoice)) checked = i + 1;
        }
        showSpeechDialog(new AlertDialog.Builder(this).setTitle("Offline-Grundstimme · gleichwertige Stimmen wechseln")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    stopSpeech();
                    selectedVoice = which == 0 ? "" : germanVoices.get(which - 1).getName();
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString("speechVoice:" + selectedEngine, selectedVoice).apply();
                    cachedSpeaker = "";
                    voiceSelection.reset();
                    dialog.dismiss();
                }).setNegativeButton("Abbrechen", null).create());
    }

    private void previewVoices() {
        if (!ttsReady || !foreground) {
            showStatus(cloudSpeechEnabled ? "Bitte zuerst Fish / Google unter STIMME einrichten"
                    : isNeuTtsActive() ? "NeuTTS Mini 1 wird noch geladen – bitte kurz warten"
                    : isTinyVocaActive() ? "TinyVoca wird noch geladen – bitte kurz warten"
                    : "Bitte zuerst eine deutsche Offline-Stimme auswählen", false);
            return;
        }
        stopSpeech();
        previewSpeech = true;
        previewVoice("Pikachu", "Schön, dass du zurück bist! Äpfel, Öl und süße Grüße.", true);
    }

    private void previewVoice(String speaker, String text, boolean first) {
        if (cloudSpeechEnabled) {
            if (!submitCloudSpeech(text, speaker, first ? "preview:first" : "preview:last")) previewSpeech = false;
            return;
        }
        if (isNeuTtsActive()) {
            if (!submitNeuTtsSpeech(text, speaker, first ? "preview:first" : "preview:last")) previewSpeech = false;
            return;
        }
        if (isTinyVocaActive()) {
            if (!submitTinyVocaSpeech(text, speaker, first ? "preview:first" : "preview:last")) previewSpeech = false;
            return;
        }
        applyVoiceForSpeaker(speaker);
        if (!ttsReady) { previewSpeech = false; return; }
        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume);
        boolean accepted = speechQueue.submit(first ? "preview:first" : "preview:last", id ->
                textToSpeech.speak(text, TextToSpeech.QUEUE_ADD, params, id) == TextToSpeech.SUCCESS);
        if (!accepted) {
            previewSpeech = false;
            showStatus("Probehören fehlgeschlagen", false);
        }
    }

    private void initializeSpeech(int status) {
        if (destroyed) return;
        if (status != TextToSpeech.SUCCESS) {
            showStatus("Sprachausgabe ist nicht verfügbar", false);
            return;
        }

        int languageResult = textToSpeech.setLanguage(Locale.GERMANY);
        ttsReady = languageResult >= TextToSpeech.LANG_AVAILABLE;
        if (ttsReady) {
            loadGermanVoices();
            ttsReady = !germanVoices.isEmpty()
                    && textToSpeech.setVoice(germanVoices.get(0)) == TextToSpeech.SUCCESS;
        }
        textToSpeech.setSpeechRate(speechRate);
        textToSpeech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {
                runOnUiThread(() -> {
                    if (!destroyed && foreground && !paused && speechQueue.contains(id)) {
                        showStatus("Lese vor …", true);
                    }
                });
            }
            @Override public void onDone(String id) { finishSpeech(id, false); }
            @Override public void onError(String id) { finishSpeech(id, true); }
            @Override public void onStop(String id, boolean interrupted) { finishSpeech(id, true); }
        });

        if (!ttsReady) showStatus("Deutsche Offline-Stimme fehlt – bitte in Android installieren", false);
        else showStatus(paused ? "Pausiert" : selectedEngine.equals(THORSTEN_ENGINE)
                ? "sherpa-onnx Offline-Engine bereit" : "Sprachausgabe bereit", true);
    }

    private void stopSpeech() {
        previewSpeech = false;
        // Unterbrochene Zeilen sind nicht vollständig vorgelesen und dürfen erneut starten.
        for (String key : speechQueue.drain()) {
            dialogueHistory.finish(key, false);
            if (key.equals(DialogueHistory.key(lastSpokenSpeaker, lastSpokenNormalized))) {
                resetLastSpoken();
            }
        }
        // Vor stop() entwerten: Engines dürfen sofort oder später zurückrufen.
        if (cloudPlayer != null) cloudPlayer.stop();
        if (tinyVocaPlayer != null) tinyVocaPlayer.stop();
        if (neuTtsPlayer != null) neuTtsPlayer.stop();
        if (textToSpeech != null) textToSpeech.stop();
    }

    private void resetLastSpoken() {
        lastSpokenNormalized = "";
        lastSpokenSpeaker = "";
    }

    private void finishSpeech(String id, boolean failed) {
        finishSpeech(id, failed, false);
    }

    private void finishSpeech(String id, boolean failed, boolean partiallyPlayed) {
        new android.os.Handler(getMainLooper()).post(() -> {
            String key = speechQueue.finish(id);
            if (key == null || destroyed) return;
            if (key.startsWith("preview:")) {
                if (!failed && key.equals("preview:first") && previewSpeech && foreground) {
                    previewVoice("Bisasam", "Ich höre dich. Die Bäume blühen wunderschön.", false);
                } else {
                    previewSpeech = false;
                    cachedSpeaker = "";
                    showStatus(failed ? "Probehören fehlgeschlagen" : "Probehören beendet", !failed);
                }
                return;
            }
            if (dialogueHistory.finish(key, !failed)) saveDialogueHistory();
            if (failed) {
                if (partiallyPlayed) interruptedDialogueKey = key;
                else if (cloudSpeechEnabled) nextCloudAttemptAt = android.os.SystemClock.elapsedRealtime() + 10000L;
                if (key.equals(DialogueHistory.key(lastSpokenSpeaker, lastSpokenNormalized))) {
                    resetLastSpoken();
                }
            }
            if (foreground && !paused && speechQueue.size() == 0) {
                if (partiallyPlayed) {
                    showInterruptedSpeech();
                    return;
                }
                showStatus(failed ? (cloudSpeechEnabled
                        ? "Sprachausgabe fehlgeschlagen · Zugang/Netz prüfen; neuer Versuch in 10 s"
                        : "Sprachausgabe fehlgeschlagen – versuche erneut") : "Suche Text …", !failed);
            }
        });
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                if (destroyed) return;
                cameraProvider = future.get();
                List<CameraInfo> backCameras = CameraSelector.DEFAULT_BACK_CAMERA
                        .filter(cameraProvider.getAvailableCameraInfos());
                standardCamera = backCameras.get(0);
                wideCamera = null;
                for (CameraInfo info : backCameras) {
                    if (info.getIntrinsicZoomRatio() < .95f && (wideCamera == null
                            || info.getIntrinsicZoomRatio() < wideCamera.getIntrinsicZoomRatio())) {
                        wideCamera = info;
                    }
                }
                bindCamera(standardCamera, 1f);
                if (ttsReady) showStatus("Suche Text …", true);
            } catch (Exception error) {
                showStatus("Kamera konnte nicht gestartet werden", false);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void invalidateAnalysis() {
        analysisGeneration.incrementAndGet();
        dialogueStability.reset();
        earlyPrefixStability.reset();
        speakerTracker.reset();
        applySpeakerTheme(NARRATOR);
        setReadableDialogue(null);
        lastAnalysisAt = 0L;
    }

    private boolean acceptsFrame(int generation) {
        return !destroyed && foreground && !paused && speechDialogsOpen == 0 && !previewSpeech && !cameraSwitchPending
                && generation == analysisGeneration.get();
    }

    @androidx.annotation.OptIn(markerClass = androidx.camera.core.ExperimentalGetImage.class)
    private void analyzeFrame(@NonNull ImageProxy imageProxy) {
        int generation = analysisGeneration.get();
        long now = android.os.SystemClock.elapsedRealtime();
        if (!acceptsFrame(generation) || now - lastAnalysisAt < ANALYSIS_INTERVAL_MS
                || !ocrBusy.compareAndSet(false, true)) {
            imageProxy.close();
            return;
        }
        lastAnalysisAt = now;
        // Ein einziger Abschluss besitzt Frame und Busy-Flag, auch bei synchronen Fehlern.
        FrameRelease release = new FrameRelease(() -> {
            try { imageProxy.close(); }
            finally {
                ocrBusy.set(false);
                if (destroyed) textRecognizer.close();
                else new android.os.Handler(getMainLooper()).post(this::completeCameraChangeWhenIdle);
            }
        });
        try {
            if (!acceptsFrame(generation) || imageProxy.getImage() == null) {
                release.close();
                return;
            }
            int rotation = imageProxy.getImageInfo().getRotationDegrees();
            InputImage image = InputImage.fromMediaImage(imageProxy.getImage(), rotation);
            int width = rotation == 90 || rotation == 270 ? imageProxy.getHeight() : imageProxy.getWidth();
            int height = rotation == 90 || rotation == 270 ? imageProxy.getWidth() : imageProxy.getHeight();
            textRecognizer.process(image).addOnCompleteListener(ContextCompat.getMainExecutor(this), task -> {
                if (!acceptsFrame(generation)) {
                    release.close();
                    return;
                }
                if (!task.isSuccessful()) {
                    showStatus("Texterkennung fehlgeschlagen – versuche erneut", false);
                    release.close();
                    return;
                }
                analysisExecutor.execute(() -> {
                    RecognitionAnalysis analysis = null;
                    try {
                        if (acceptsFrame(generation)) {
                            analysis = analyze(task.getResult(), imageProxy, rotation, width, height);
                        }
                    } catch (RuntimeException error) {
                        android.util.Log.w("PokopiaTts", "OCR-Postverarbeitung fehlgeschlagen", error);
                        showStatus("Text konnte nicht verarbeitet werden – versuche erneut", false);
                    } finally {
                        if (analysis != null) {
                            final RecognitionAnalysis finalAnalysis = analysis;
                            runOnUiThread(() -> applyAnalysis(finalAnalysis, now, release));
                        } else {
                            release.close();
                        }
                    }
                });
            });
        } catch (RuntimeException error) {
            release.close();
            runOnUiThread(() -> {
                if (acceptsFrame(generation)) showStatus("Texterkennung fehlgeschlagen – versuche erneut", false);
            });
        }
    }

    private RecognitionAnalysis analyze(Text result, ImageProxy imageProxy, int rotation,
            int frameWidth, int frameHeight) {
        // Worker: die teure Rechnung pro Frame läuft hier, damit die Main-Loop frei bleibt.
        long now = android.os.SystemClock.elapsedRealtime();
        if (result.getText().isBlank()) {
            return new RecognitionAnalysis(new ArrayList<OcrLine>(), null, "", "", "", 0f, 0, true, false, now);
        }

        List<OcrLine> storyLines = new ArrayList<>();
        List<OcrLine> grayLines = new ArrayList<>();
        List<RescueCandidate> rescueCandidates = new ArrayList<>();

        // OCR-Konfidenz berechnen (Durchschnitt aller TextLines)
        float totalConfidence = 0f;
        int confidenceCount = 0;
        int totalLines = 0;
        int outsideZone = 0;
        int surfaceNone = 0;
        int filteredOther = 0;
        int sampleCount = 0;
        StringBuilder samples = new StringBuilder();
        for (Text.TextBlock block : result.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                totalLines++;
                String visible = line.getText().trim().replaceAll("\\s+", " ");
                Rect box = line.getBoundingBox();
                String normalized = normalize(visible);
                boolean passesBaseFilter = passesBaseStoryFilter(visible, normalized);
                if (!isInStoryRegion(box, frameWidth, frameHeight)) {
                    outsideZone++;
                    sampleCount = appendFilterSample(samples, sampleCount, box,
                            frameWidth, frameHeight, "OUT", visible);
                    if (passesBaseFilter && isInCompanionRegion(box, frameWidth, frameHeight)) {
                        rescueCandidates.add(new RescueCandidate(visible, normalized, box,
                                line.getConfidence(), BubbleAppearance.Surface.NONE, false, false));
                    }
                    continue;
                }
                SurfaceSample sample = bubbleSurface(imageProxy, box, rotation);
                BubbleAppearance.Surface surface = sample.surface;
                if (surface == BubbleAppearance.Surface.NONE) {
                    surfaceNone++;
                    sampleCount = appendFilterSample(samples, sampleCount, box,
                            frameWidth, frameHeight, "NONE", visible);
                    if (passesBaseFilter) {
                        rescueCandidates.add(new RescueCandidate(visible, normalized, box,
                                line.getConfidence(), BubbleAppearance.Surface.NONE, false, true));
                    }
                    continue;
                }
                if (!passesBaseFilter) {
                    filteredOther++;
                    sampleCount = appendFilterSample(samples, sampleCount, box,
                            frameWidth, frameHeight, surface.name(), visible);
                    continue;
                }
                OcrLine storyLine = new OcrLine(visible, normalized, box, surface, sample.systemBlue);
                storyLines.add(storyLine);
                if (surface == BubbleAppearance.Surface.GRAY) grayLines.add(storyLine);
                // Konfidenz aus der TextLine sammeln (TextBlock hat keine getConfidence() Methode)
                Float lineConfidence = line.getConfidence();
                if (lineConfidence != null) {
                    totalConfidence += lineConfidence;
                    confidenceCount++;
                }
            }
        }

        int rescued = 0;
        if (!storyLines.isEmpty() && !rescueCandidates.isEmpty()) {
            rescueCandidates.sort(Comparator
                    .comparingInt((RescueCandidate c) -> c.box.bottom).reversed()
                    .thenComparingInt(c -> c.box.left));
            boolean[] done = new boolean[rescueCandidates.size()];
            for (int pass = 0; pass < 2; pass++) {
                boolean changed = false;
                for (int i = 0; i < rescueCandidates.size(); i++) {
                    if (done[i]) continue;
                    RescueCandidate candidate = rescueCandidates.get(i);
                    StoryTextAssembler.Line candidateLine = new StoryTextAssembler.Line(
                            candidate.visible, candidate.box.left, candidate.box.top,
                            candidate.box.right, candidate.box.bottom);
                    List<OcrLine> geometricAnchors = null;
                    for (OcrLine anchor : storyLines) {
                        if (anchor.box == null) continue;
                        StoryTextAssembler.Line anchorLine = new StoryTextAssembler.Line(
                                anchor.visible, anchor.box.left, anchor.box.top,
                                anchor.box.right, anchor.box.bottom);
                        if (StoryCompanionLines.isCompanionOf(candidateLine, anchorLine, frameWidth)) {
                            if (geometricAnchors == null) geometricAnchors = new ArrayList<>();
                            geometricAnchors.add(anchor);
                        }
                    }
                    if (geometricAnchors == null) continue;
                    BubbleAppearance.Surface surface = candidate.surface;
                    boolean systemBlue = candidate.systemBlue;
                    if (surface == BubbleAppearance.Surface.NONE && !candidate.originalSampled) {
                        SurfaceSample sample = bubbleSurface(imageProxy, candidate.box, rotation);
                        surface = sample.surface;
                        systemBlue = sample.systemBlue;
                        candidate.originalSampled = true;
                    }
                    if (surface == BubbleAppearance.Surface.NONE) {
                        int[] shifted = StoryCompanionLines.inwardSampleBox(
                                candidate.box.left, candidate.box.top,
                                candidate.box.right, candidate.box.bottom, frameHeight);
                        SurfaceSample sample = bubbleSurface(imageProxy,
                                new Rect(shifted[0], shifted[1], shifted[2], shifted[3]), rotation);
                        surface = sample.surface;
                        systemBlue = sample.systemBlue;
                    }
                    if (surface == BubbleAppearance.Surface.NONE) {
                        done[i] = true;
                        continue;
                    }
                    candidate.surface = surface;
                    candidate.systemBlue = systemBlue;
                    boolean matchesSurface = false;
                    for (OcrLine anchor : geometricAnchors) {
                        if (anchor.surface == surface) {
                            matchesSurface = true;
                            break;
                        }
                    }
                    if (!matchesSurface) continue;
                    OcrLine rescuedLine = new OcrLine(candidate.visible, candidate.normalized,
                            candidate.box, surface, systemBlue);
                    storyLines.add(rescuedLine);
                    if (surface == BubbleAppearance.Surface.GRAY) grayLines.add(rescuedLine);
                    if (candidate.confidence != null) {
                        totalConfidence += candidate.confidence;
                        confidenceCount++;
                    }
                    done[i] = true;
                    rescued++;
                    changed = true;
                }
                if (!changed) break;
            }
        }

        boolean systemDialogue = gameProfile == GameProfile.POKOPIA && isAllSystemBlue(storyLines);
        String detectedSpeaker = systemDialogue
                ? NARRATOR : detectSpeaker(result, storyLines, frameWidth, frameHeight);
        // Im POKOPIA-Profil sind graue Welt-/Menüflächen ohne zugehöriges Namenschild kein Tierdialog.
        int grayDropped = 0;
        if (gameProfile.grayNeedsSpeakerLabel()
                && !BubbleAppearance.isCharacterLabel(detectedSpeaker)) {
            grayDropped = grayLines.size();
            for (OcrLine gray : grayLines) {
                sampleCount = appendFilterSample(samples, sampleCount, gray.box,
                        frameWidth, frameHeight, "GRAY", gray.visible);
            }
            storyLines.removeAll(grayLines);
        }
        if (!systemDialogue && grayDropped > 0
                && gameProfile == GameProfile.POKOPIA && isAllSystemBlue(storyLines)) {
            systemDialogue = true;
            detectedSpeaker = NARRATOR;
        }
        if (!systemDialogue && detectedSpeaker != null) {
            String labelKey = normalize(detectedSpeaker);
            storyLines.removeIf(line -> line.normalized.equals(labelKey));
        }

        List<StoryTextAssembler.Line> assembledLines = toAssemblerLines(storyLines);
        String visibleStory = DialogueText.withoutSpeaker(
                StoryTextAssembler.assemble(assembledLines), detectedSpeaker);
        String visibleFirstLine = DialogueText.withoutSpeaker(
                StoryTextAssembler.firstLine(assembledLines), detectedSpeaker);
        String normalizedStory = normalize(visibleStory);
        android.util.Log.d("PokopiaTts", "OCR-Postverarbeitung "
                + (android.os.SystemClock.elapsedRealtime() - now) + " ms");
        String profileName = gameProfile == GameProfile.GENERIC_LOWER_THIRD ? "generic" : "pokopia";
        if (storyLines.isEmpty() && totalLines > 0) {
            android.util.Log.d("PokopiaTts", "OCR-Filter: total=" + totalLines
                    + " outside=" + outsideZone
                    + " surfNone=" + surfaceNone
                    + " other=" + filteredOther
                    + " grayDrop=" + grayDropped
                    + " profile=" + profileName
                    + " frame=" + frameWidth + "x" + frameHeight
                    + " rot=" + rotation
                    + " samples=[" + samples + "]");
        } else if (!storyLines.isEmpty()) {
            StringBuilder storyLog = new StringBuilder("OCR-Story: lines=")
                    .append(storyLines.size())
                    .append(" speaker=").append(detectedSpeaker)
                    .append(" grayDrop=").append(grayDropped);
            if (systemDialogue) storyLog.append(" system=true");
            if (rescued > 0) storyLog.append(" rescued=").append(rescued);
            storyLog.append(" profile=").append(profileName)
                    .append(" txt=\"").append(clipLog(visibleStory, 28)).append("\"");
            if (storyLines.size() == 1 && (outsideZone > 0 || surfaceNone > 0)) {
                storyLog.append(" out=").append(outsideZone)
                        .append(" none=").append(surfaceNone)
                        .append(" samples=[").append(samples).append("]");
            }
            android.util.Log.d("PokopiaTts", storyLog.toString());
        }
        return new RecognitionAnalysis(storyLines, detectedSpeaker, visibleStory, visibleFirstLine,
                normalizedStory, totalConfidence, confidenceCount, false, systemDialogue, now);
    }

    private void applyAnalysis(RecognitionAnalysis analysis, long frameStartedAt,
            FrameRelease release) {
        try {
            if (!acceptsFrame(analysisGeneration.get())) return;
            long now = analysis.now;
            if (analysis.confidenceCount > 0) {
                int percent = Math.round(analysis.confidenceSum / analysis.confidenceCount * 100);
                confidenceText.setText("OCR: " + percent + "%");
                confidenceText.setVisibility(View.VISIBLE);
            }
            if (analysis.resultBlank) {
                clearPendingStoryIfStale(frameStartedAt);
                confidenceText.setVisibility(View.GONE);
                return;
            }
            if (analysis.storyLines.isEmpty()) {
                clearPendingStoryIfStale(frameStartedAt);
                applySpeakerTheme(NARRATOR);
                setReadableDialogue(null);
                speakerText.setText("BEREIT");
                recognizedText.setText("Warte auf Pokopia-Dialog …");
                confidenceText.setVisibility(View.GONE);
                if (ttsReady && speechQueue.size() == 0 && now >= nextCloudAttemptAt) {
                    showStatus("Suche Text …", true);
                }
                return;
            }
            if (analysis.visibleStory.isBlank()) {
                logSkip("visibleStory.isBlank");
                clearPendingStoryIfStale(frameStartedAt);
                return;
            }
            if (analysis.systemDialogue) {
                speakerTracker.reset();
                currentSpeaker = NARRATOR;
                applySpeakerTheme(NARRATOR);
            } else {
                updateSpeakerFromOcr(analysis.visibleStory, analysis.detectedSpeaker);
            }
            // Ohne Namenschild ist der Sprecher nicht sicher. Dann darf dieselbe
            // Zeile nicht erneut starten, nur weil sie unter einem anderen Namen liegt.
            boolean speakerUncertain = !analysis.systemDialogue
                    && analysis.detectedSpeaker == null
                    && normalize(currentSpeaker).equals(normalize(NARRATOR));

            speakerText.setText(
                    currentSpeaker.toUpperCase(Locale.GERMAN)
                            + "  ·  "
                            + voiceProfileLabel(voiceProfileFor(normalize(currentSpeaker)))
            );
            recognizedText.setText(analysis.visibleStory);

            if (isNonStoryNotification(analysis.normalizedStory)
                    || !TextRules.hasDialogueText(analysis.normalizedStory)) {
                logSkip("filtered notification/no-dialogue speaker=" + currentSpeaker
                        + " txt=\"" + clipLog(analysis.visibleStory, 28) + "\"");
                dialogueStability.reset();
                earlyPrefixStability.reset();
                setReadableDialogue(null);
                speakerText.setText("SYSTEMMELDUNG");
                if (ttsReady && speechQueue.size() == 0) showStatus("Ignoriert", true);
                return;
            }

            setReadableDialogue(analysis.visibleStory, analysis.systemDialogue);
            boolean stable = dialogueStability.accept(analysis.visibleStory, frameStartedAt);
            if (!ttsReady) {
                logSkip("ttsNotReady engine=" + selectedEngine + " cloud=" + cloudSpeechEnabled);
                return;
            }
            boolean idle = speechQueue.size() == 0;
            boolean waitingForName = false;
            if (gameProfile == GameProfile.POKOPIA && storyAudioIndex.size() > 0 && !stable) {
                if (earlyPrefixStability.accept(analysis.visibleFirstLine, frameStartedAt)) {
                    StoryAudioIndex.Match early = storyAudioIndex.matchEarlyPrefix(
                            currentSpeaker, analysis.visibleFirstLine, speakerUncertain);
                    if (early != null) {
                        waitingForName = speakerTracker.waitForName();
                        if (!waitingForName && trySpeakStoryPack(early, speakerUncertain, frameStartedAt)) {
                            return;
                        }
                    }
                }
            }
            if (!stable) {
                logSkip("unstable stable=false waitName=" + waitingForName
                        + " speaker=" + currentSpeaker);
                if (idle) showStatus("Prüfe Dialog …", true);
                return;
            }
            if (speakerTracker.waitForName()) {
                logSkip("unstable stable=true waitName=true speaker=" + currentSpeaker);
                if (idle) showStatus("Prüfe Dialog …", true);
                return;
            }

            if (interruptedDialogueKey != null) {
                boolean sameInterrupted = DialogueHistory.matches(
                        interruptedDialogueKey, DialogueHistory.key(currentSpeaker, analysis.normalizedStory));
                if (!sameInterrupted && speakerUncertain) {
                    int sep = interruptedDialogueKey.indexOf('\u001f');
                    if (sep >= 0) {
                        sameInterrupted = DialogueHistory.matches(interruptedDialogueKey,
                                interruptedDialogueKey.substring(0, sep) + "\u001f" + analysis.normalizedStory);
                    }
                }
                if (sameInterrupted) {
                    logSkip("interruptedDialogueKey speaker=" + currentSpeaker);
                    if (idle) showInterruptedSpeech();
                    return;
                }
                interruptedDialogueKey = null;
            }

            if (speakerUncertain
                    ? dialogueHistory.wasSpokenAnywhere(analysis.normalizedStory)
                    : dialogueHistory.wasSpoken(currentSpeaker, analysis.normalizedStory)) {
                logSkip("wasSpoken uncertain=" + speakerUncertain + " speaker=" + currentSpeaker);
                if (idle) showStatus("Bereits vorgelesen · zum Wiederholen tippen", true);
                return;
            }

            // Scroll-Erweiterungen warten auf onDone: erst dann ist der alte Teil wirklich gehört.
            if (speakerUncertain
                    ? dialogueHistory.awaitsOverlappingSpeechAnywhere(analysis.normalizedStory)
                    : dialogueHistory.awaitsOverlappingSpeech(currentSpeaker, analysis.normalizedStory)) {
                logSkip("awaitsOverlappingSpeech uncertain=" + speakerUncertain + " speaker=" + currentSpeaker);
                return;
            }
            String unread = speakerUncertain
                    ? dialogueHistory.unreadTextAnywhere(analysis.visibleStory)
                    : dialogueHistory.unreadText(currentSpeaker, analysis.visibleStory);
            if (unread.isBlank()) {
                logSkip("unread.isBlank uncertain=" + speakerUncertain + " speaker=" + currentSpeaker);
                if (idle) showStatus("Bereits vorgelesen · zum Wiederholen tippen", true);
                return;
            }
            if (cloudSpeechEnabled && gameProfile == GameProfile.POKOPIA && storyAudioIndex.size() > 0) {
                StoryAudioIndex.Match full = storyAudioIndex.matchFull(currentSpeaker, analysis.visibleStory, speakerUncertain);
                if (full != null && TextRules.similarEnough(normalize(unread), full.entry.textNorm)) {
                    String effectiveSpeaker = speakerUncertain ? full.entry.speaker : currentSpeaker;
                    if (speechQueue.size() < MAX_QUEUED_UTTERANCES
                            || !normalize(effectiveSpeaker).equals(cachedSpeaker)) {
                        if (submitStoryPack(full, effectiveSpeaker)) {
                            android.util.Log.d("PokopiaTts", "Story-Pack angenommen (Volltext), Frame bis Übergabe "
                                    + (android.os.SystemClock.elapsedRealtime() - frameStartedAt) + " ms");
                        }
                    }
                    return;
                }
            }
            if (waitingForCloudRetry(now)) {
                logSkip("waitingForCloudRetry speaker=" + currentSpeaker);
                return;
            }

            // Neuen Dialog vollständig und flüssig sprechen
            if (speechQueue.size() < MAX_QUEUED_UTTERANCES
                    || !normalize(currentSpeaker).equals(cachedSpeaker)) {
                if (!submitDialogue(unread, analysis.normalizedStory)) {
                    logSkip("submitDialogue=false engine=" + selectedEngine
                            + " cloud=" + cloudSpeechEnabled
                            + " ttsReady=" + ttsReady
                            + " paused=" + paused
                            + " fg=" + foreground);
                    return;
                }
                android.util.Log.d("PokopiaTts", "Dialog angenommen, Frame bis Übergabe "
                        + (android.os.SystemClock.elapsedRealtime() - frameStartedAt) + " ms");
            } else {
                logSkip("queueFull queueSize=" + speechQueue.size()
                        + " cachedSpeaker=" + cachedSpeaker
                        + " speaker=" + currentSpeaker);
            }
        } catch (RuntimeException error) {
            android.util.Log.w("PokopiaTts", "Analyse-Apply fehlgeschlagen", error);
            showStatus("Text konnte nicht verarbeitet werden – versuche erneut", false);
        } finally {
            release.close();
        }
    }

    private void logSkip(String reason) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!reason.equals(lastSkipLog) || now - lastSkipLogAt >= 1500L) {
            lastSkipLog = reason;
            lastSkipLogAt = now;
            android.util.Log.d("PokopiaTts", "Dialog-Skip: " + reason);
        }
    }

    private int appendFilterSample(StringBuilder samples, int sampleCount, Rect box,
            int frameWidth, int frameHeight, String surface, String visible) {
        if (sampleCount >= 2 || box == null || frameHeight <= 0
                || box.centerY() < frameHeight * 0.45f) {
            return sampleCount;
        }
        float cx = frameWidth > 0 ? box.centerX() / (float) frameWidth : -1f;
        float cy = box.centerY() / (float) frameHeight;
        Size view = previewSize;
        float vy = PreviewCoordinates.toPreviewFraction(
                cx, cy, frameWidth, frameHeight, view.getWidth(), view.getHeight())[1];
        if (samples.length() > 0) samples.append("; ");
        samples.append(String.format(Locale.ROOT, "cx=%.2f cy=%.2f vy=%.2f surf=%s txt=\"%s\"",
                cx, cy, vy, surface, clipLog(visible, 28)));
        return sampleCount + 1;
    }

    private static String clipLog(String text, int maxLen) {
        if (text == null) return "";
        String clean = text.replace('\n', ' ').replace('\r', ' ');
        return clean.length() <= maxLen ? clean : clean.substring(0, maxLen) + "…";
    }

    private static final class RecognitionAnalysis {
        final List<OcrLine> storyLines;
        final String detectedSpeaker;
        final String visibleStory;
        final String visibleFirstLine;
        final String normalizedStory;
        final float confidenceSum;
        final int confidenceCount;
        final boolean resultBlank;
        final boolean systemDialogue;
        final long now;

        RecognitionAnalysis(List<OcrLine> storyLines, String detectedSpeaker, String visibleStory,
                String visibleFirstLine, String normalizedStory, float confidenceSum,
                int confidenceCount, boolean resultBlank, boolean systemDialogue, long now) {
            this.storyLines = storyLines;
            this.detectedSpeaker = detectedSpeaker;
            this.visibleStory = visibleStory;
            this.visibleFirstLine = visibleFirstLine;
            this.normalizedStory = normalizedStory;
            this.confidenceSum = confidenceSum;
            this.confidenceCount = confidenceCount;
            this.resultBlank = resultBlank;
            this.systemDialogue = systemDialogue;
            this.now = now;
        }
    }

    private void applyStatusColor() {
        int color = !statusIsGood ? R.color.coral
                : speakerTheme == ZeldaTheme.Style.ZELDA ? R.color.zelda_green_light : R.color.leaf;
        statusText.setTextColor(ContextCompat.getColor(this, color));
    }

    void updateSpeakerFromOcr(String visibleStory, String detectedSpeaker) {
        currentSpeaker = speakerTracker.observe(visibleStory, detectedSpeaker);
        applySpeakerTheme(currentSpeaker);
    }

    void applySpeakerTheme(String speaker) {
        ZeldaTheme.Style next = ZeldaTheme.forSpeaker(speaker);
        if (next == speakerTheme) return;
        speakerTheme = next;
        boolean zelda = next == ZeldaTheme.Style.ZELDA;
        int ink = zelda ? R.color.zelda_ink : R.color.navy_ink;
        int accent = zelda ? R.color.zelda_gold : R.color.gold;
        int secondary = zelda ? R.color.zelda_green_light : R.color.sky;

        findViewById(R.id.topPanel).setBackgroundResource(
                zelda ? R.drawable.hud_background_zelda : R.drawable.hud_background);
        findViewById(R.id.cameraShade).setBackgroundResource(
                zelda ? R.drawable.camera_shade_zelda : R.drawable.camera_shade);
        findViewById(R.id.storyRegion).setBackgroundResource(
                zelda ? R.drawable.story_region_background_zelda : R.drawable.story_region_background);
        findViewById(R.id.storyRegionLabel).setBackgroundResource(
                zelda ? R.drawable.story_label_background_zelda : R.drawable.story_label_background);
        findViewById(R.id.controlPanel).setBackgroundResource(
                zelda ? R.drawable.control_panel_background_zelda : R.drawable.control_panel_background);
        findViewById(R.id.dialogPanel).setBackgroundResource(
                zelda ? R.drawable.dialog_card_background_zelda : R.drawable.dialog_card_background);
        dialoguePanel.setForeground(
                zelda ? getDrawable(R.drawable.dialog_card_action_ripple_zelda)
                        : getDrawable(R.drawable.dialog_card_action_ripple));
        findViewById(R.id.statusText).setBackgroundResource(
                zelda ? R.drawable.status_background_zelda : R.drawable.status_background);
        findViewById(R.id.appEmblem).setBackgroundResource(
                zelda ? R.drawable.emblem_background_zelda : R.drawable.emblem_background);
        ((ImageView) findViewById(R.id.appIcon)).setImageResource(
                zelda ? R.drawable.ic_triforce : R.drawable.ic_pikachu);
        findViewById(R.id.appIcon).setContentDescription(getString(
                zelda ? R.string.app_icon_description_hyrule : R.string.app_icon_description_pokopia));
        ((ImageView) findViewById(R.id.storyZoneIcon)).setColorFilter(
                getColor(zelda ? R.color.zelda_gold : R.color.navy_ink));
        ((TextView) findViewById(R.id.storyZoneText)).setTextColor(getColor(ink));
        ((TextView) findViewById(R.id.appTitleText)).setText(
                zelda ? R.string.app_title_hyrule : R.string.app_title_pokopia);
        ((TextView) findViewById(R.id.appTitleText)).setTextColor(getColor(accent));
        ((TextView) findViewById(R.id.appSubtitleText)).setTextColor(getColor(secondary));
        ((TextView) findViewById(R.id.speakerText)).setBackgroundResource(
                zelda ? R.drawable.speaker_chip_background_zelda : R.drawable.speaker_chip_background);
        recognizedText.setTextColor(getColor(ink));
        readNowHint.setTextColor(getColor(ink));
        confidenceText.setTextColor(getColor(ink));

        for (int id : new int[]{R.id.speechButton, R.id.zoomButton, R.id.pauseButton}) {
            ((MaterialButton) findViewById(id)).setBackgroundTintList(getColorStateList(accent));
        }
        ((MaterialButton) findViewById(R.id.repeatButton)).setBackgroundTintList(
                getColorStateList(zelda ? R.color.zelda_green : R.color.blue));
        SeekBar speed = findViewById(R.id.speedSeekBar);
        speed.setProgressTintList(getColorStateList(accent));
        speed.setThumbTintList(getColorStateList(accent));
        SeekBar volume = findViewById(R.id.volumeSeekBar);
        volume.setProgressTintList(getColorStateList(secondary));
        volume.setThumbTintList(getColorStateList(secondary));
        updateSoundsToggleButton(findViewById(R.id.soundsToggleButton));
        applyStatusColor();
    }

    private void setReadableDialogue(String text) {
        setReadableDialogue(text, false);
    }

    private void setReadableDialogue(String text, boolean systemDialogue) {
        readableDialogue = ttsReady ? text : null;
        readableSystemDialogue = readableDialogue != null && systemDialogue;
        boolean available = readableDialogue != null;
        if (dialoguePanel.isClickable() == available) return;
        dialoguePanel.setClickable(available);
        dialoguePanel.setFocusable(available);
        ViewCompat.setScreenReaderFocusable(dialoguePanel, available);
        readNowHint.setVisibility(available ? View.VISIBLE : View.GONE);
        if (available) {
            ViewCompat.replaceAccessibilityAction(dialoguePanel, AccessibilityActionCompat.ACTION_CLICK,
                    getString(R.string.read_now), (view, arguments) -> view.performClick());
        } else {
            ViewCompat.removeAccessibilityAction(dialoguePanel, AccessibilityActionCompat.ACTION_CLICK.getId());
        }
    }

    private void readNow() {
        String text = readableDialogue;
        if (text == null || !ttsReady || !acceptsFrame(analysisGeneration.get())) {
            logSkip("readNow abort textNull=" + (text == null)
                    + " ttsReady=" + ttsReady
                    + " accepts=" + acceptsFrame(analysisGeneration.get()));
            return;
        }
        String normalized = normalize(text);
        if (DialogueHistory.key(currentSpeaker, normalized).equals(speechQueue.firstKey())) {
            logSkip("readNow abort sameFirstKey speaker=" + currentSpeaker);
            return;
        }

        boolean speakerUncertain = !readableSystemDialogue
                && normalize(currentSpeaker).equals(normalize(NARRATOR));
        if (cloudSpeechEnabled && gameProfile == GameProfile.POKOPIA && storyAudioIndex.size() > 0) {
            StoryAudioIndex.Match packMatch = storyAudioIndex.matchFull(currentSpeaker, text, speakerUncertain);
            if (packMatch != null) {
                stopSpeech();
                String effectiveSpeaker = speakerUncertain ? packMatch.entry.speaker : currentSpeaker;
                if (submitStoryPack(packMatch, effectiveSpeaker)) {
                    interruptedDialogueKey = null;
                    android.util.Log.d("PokopiaTts", "Dialog manuell angenommen (Story-Pack)");
                }
                return;
            }
        }
        if (waitingForCloudRetry(android.os.SystemClock.elapsedRealtime())) return;

        // Ein bewusster Tipp darf bereits gehörten Text sofort erneut vorlesen.
        stopSpeech();
        if (submitDialogue(text, normalized)) {
            interruptedDialogueKey = null;
            android.util.Log.d("PokopiaTts", "Dialog manuell angenommen");
        } else {
            logSkip("readNow submitDialogue=false engine=" + selectedEngine
                    + " cloud=" + cloudSpeechEnabled
                    + " ttsReady=" + ttsReady
                    + " paused=" + paused
                    + " fg=" + foreground);
        }
    }

    private boolean trySpeakStoryPack(StoryAudioIndex.Match match, boolean speakerUncertain, long frameStartedAt) {
        String effectiveSpeaker = speakerUncertain ? match.entry.speaker : currentSpeaker;
        String effectiveKey = DialogueHistory.key(effectiveSpeaker, match.entry.textNorm);
        boolean idle = speechQueue.size() == 0;
        if (interruptedDialogueKey != null) {
            if (DialogueHistory.matches(interruptedDialogueKey, effectiveKey)) {
                if (idle) showInterruptedSpeech();
                return true;
            }
            interruptedDialogueKey = null;
        }
        boolean alreadySpoken = speakerUncertain
                ? dialogueHistory.wasSpokenAnywhere(match.entry.textNorm)
                : dialogueHistory.wasSpoken(effectiveSpeaker, match.entry.textNorm);
        if (alreadySpoken) {
            if (idle) showStatus("Bereits vorgelesen · zum Wiederholen tippen", true);
            return true;
        }
        boolean awaitsOverlap = speakerUncertain
                ? dialogueHistory.awaitsOverlappingSpeechAnywhere(match.entry.textNorm)
                : dialogueHistory.awaitsOverlappingSpeech(effectiveSpeaker, match.entry.textNorm);
        if (awaitsOverlap) return true;
        if (speechQueue.size() < MAX_QUEUED_UTTERANCES
                || !normalize(effectiveSpeaker).equals(cachedSpeaker)) {
            boolean accepted = cloudSpeechEnabled
                    ? submitStoryPack(match, effectiveSpeaker)
                    : submitEarlyPreRecognizedText(match, effectiveSpeaker);
            if (!accepted) return false;
            android.util.Log.d("PokopiaTts", (cloudSpeechEnabled
                    ? "Story-Pack angenommen (Frühstart), Frame bis Übergabe "
                    : "Story-Pack Frühstart (Offline-TTS), Frame bis Übergabe ")
                    + (android.os.SystemClock.elapsedRealtime() - frameStartedAt) + " ms");
            return true;
        }
        return false;
    }

    private boolean submitStoryPack(StoryAudioIndex.Match match, String speaker) {
        if (!ttsReady || paused || !foreground || destroyed || !cloudSpeechEnabled) return false;
        if (speechQueue.size() > 0 && !normalize(speaker).equals(cachedSpeaker)) stopSpeech();
        String source = match.earlyPrefix ? "Story-Pack · Frühstart" : "Story-Pack";
        String historyKey = DialogueHistory.key(speaker, match.entry.textNorm);
        boolean accepted = speechQueue.submit(historyKey, id ->
                cloudPlayer.speakLocalFile(id, match.audioFile, source, volume));
        if (!accepted) return false;
        cachedSpeaker = normalize(speaker);
        dialogueHistory.begin(historyKey);
        speakerTracker.markSent();
        lastSpokenNormalized = match.entry.textNorm;
        lastSpokenSpeaker = normalize(speaker);
        return true;
    }

    private boolean submitEarlyPreRecognizedText(StoryAudioIndex.Match match, String speaker) {
        if (!ttsReady || paused || !foreground || destroyed || cloudSpeechEnabled) return false;
        if (speechQueue.size() == 0) {
            showStatus("Frühstart · Text vorerkannt …", true);
        }
        if (!speak(match.entry.text, speaker, match.entry.textNorm)) return false;
        speakerTracker.markSent();
        lastSpokenNormalized = match.entry.textNorm;
        lastSpokenSpeaker = normalize(speaker);
        return true;
    }

    private void showInterruptedSpeech() {
        showStatus(getString(R.string.read_interrupted), false);
    }

    private boolean waitingForCloudRetry(long now) {
        if (!cloudSpeechEnabled || now >= nextCloudAttemptAt) return false;
        if (speechQueue.size() == 0) {
            showStatus("Sprachausgabe fehlgeschlagen · Zugang/Netz prüfen; neuer Versuch in "
                    + ((nextCloudAttemptAt - now + 999) / 1000) + " s", false);
        }
        return true;
    }

    private boolean submitDialogue(String text, String normalizedStory) {
        if (speechQueue.size() == 0 && !cloudSpeechEnabled) {
            showStatus("Übergabe an Sprachausgabe …", true);
        }
        if (!speak(text, currentSpeaker, normalizedStory)) return false;
        speakerTracker.markSent();
        lastSpokenNormalized = normalizedStory;
        lastSpokenSpeaker = normalize(currentSpeaker);
        return true;
    }

    private boolean speak(String text, String speaker, String dialogueKey) {
        if (!ttsReady || paused || !foreground || destroyed) return false;
        if (cloudSpeechEnabled) {
            if (android.os.SystemClock.elapsedRealtime() < nextCloudAttemptAt) return false;
            if (speechQueue.size() > 0 && !normalize(speaker).equals(cachedSpeaker)) stopSpeech();
            String key = DialogueHistory.key(speaker, dialogueKey);
            if (!submitCloudSpeech(text, speaker, key)) return false;
            dialogueHistory.begin(key);
            return true;
        }
        if (isNeuTtsActive()) {
            if (speechQueue.size() > 0 && !normalize(speaker).equals(cachedSpeaker)) stopSpeech();
            String key = DialogueHistory.key(speaker, dialogueKey);
            if (!submitNeuTtsSpeech(text, speaker, key)) return false;
            playNewTextSound();
            dialogueHistory.begin(key);
            return true;
        }
        if (isTinyVocaActive()) {
            if (speechQueue.size() > 0 && !normalize(speaker).equals(cachedSpeaker)) stopSpeech();
            String key = DialogueHistory.key(speaker, dialogueKey);
            if (!submitTinyVocaSpeech(text, speaker, key)) return false;
            playNewTextSound();
            dialogueHistory.begin(key);
            return true;
        }
        // Aussprache-Wörterbuch anwenden
        String corrected = PronunciationDictionary.apply(text);

        // Satzmelodie und Betonung übernimmt die Engine; keine Satzzeichen-Pitchsprünge.

        // Natürliche Pausen einfügen
        String withPauses = PronunciationDictionary.addNaturalPauses(corrected);

        if (withPauses.length() > TextToSpeech.getMaxSpeechInputLength()) {
            showStatus("Dialog ist für die Sprachausgabe zu lang", false);
            return false;
        }

        // Neue Figur: veraltete Warteschlangen-Einträge dürfen nicht die neue Stimme erben.
        if (speechQueue.size() > 0 && !normalize(speaker).equals(cachedSpeaker)) {
            stopSpeech();
        }
        applyVoiceForSpeaker(speaker);
        if (!ttsReady) return false;

        // Audio-Feedback bei neuem Text
        playNewTextSound();

        // Lautstärke über Bundle setzen
        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume);

        boolean accepted = speechQueue.submit(DialogueHistory.key(speaker, dialogueKey), id -> textToSpeech.speak(
                withPauses, TextToSpeech.QUEUE_ADD, params, id) == TextToSpeech.SUCCESS);
        if (!accepted) {
            showStatus("Sprachausgabe fehlgeschlagen – versuche erneut", false);
            return false;
        }
        dialogueHistory.begin(DialogueHistory.key(speaker, dialogueKey));
        return true;
    }

    private boolean submitNeuTtsSpeech(String text, String speaker, String historyKey) {
        String speakerKey = normalize(speaker);
        if (!speakerKey.equals(previousSpeaker) && !previousSpeaker.isEmpty()) {
            playSpeakerChangeSound();
        }
        previousSpeaker = speakerKey;

        VoiceProfile profile = voiceProfileFor(speakerKey);
        String voice = NeuTtsVoiceCatalog.choose(speaker, characterEffects,
                selectedNeuTtsVoice, neuTtsAssignments, profile.voiceSlot);
        String spokenText = PronunciationDictionary.addNaturalPauses(PronunciationDictionary.apply(text));
        boolean accepted = speechQueue.submit(historyKey, id ->
                neuTtsPlayer.speak(id, spokenText, voice, speechRate, volume));
        if (accepted) {
            cachedSpeaker = speakerKey;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putString("neuTtsAssignments", new org.json.JSONObject(neuTtsAssignments.snapshot()).toString())
                    .apply();
        }
        return accepted;
    }

    private boolean submitTinyVocaSpeech(String text, String speaker, String historyKey) {
        String speakerKey = normalize(speaker);
        if (!speakerKey.equals(previousSpeaker) && !previousSpeaker.isEmpty()) {
            playSpeakerChangeSound();
        }
        previousSpeaker = speakerKey;

        VoiceProfile profile = voiceProfileFor(speakerKey);
        String voice = TinyVocaVoiceCatalog.choose(speaker, characterEffects,
                selectedTinyVocaVoice, tinyVocaAssignments, profile.voiceSlot);
        String spokenText = PronunciationDictionary.addNaturalPauses(PronunciationDictionary.apply(text));
        boolean accepted = speechQueue.submit(historyKey, id ->
                tinyVocaPlayer.speak(id, spokenText, voice, speechRate, volume));
        if (accepted) {
            cachedSpeaker = speakerKey;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putString("tinyVocaAssignments", new org.json.JSONObject(tinyVocaAssignments.snapshot()).toString())
                    .apply();
        }
        return accepted;
    }

    private boolean submitCloudSpeech(String text, String speaker, String historyKey) {
        try {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            VoiceProfile profile = voiceProfileFor(normalize(speaker));
            List<String> fishVoices = CloudVoiceProfiles.parse(
                    prefs.getString("cloudFishVoices", CloudVoiceProfiles.FISH_DEFAULTS), true);
            String fishVoice = CloudVoiceRouting.choose(speaker, fishVoices,
                    cloudFishAssignments, profile.voiceSlot);
            String googleVoice = cloudGoogleAssignments.choose(speaker, CloudVoiceProfiles.parse(
                    prefs.getString("cloudGoogleVoices", CloudVoiceProfiles.GOOGLE_DEFAULTS), false), profile.voiceSlot);
            CloudSpeechRequest request = new CloudSpeechRequest(text, fishVoice == null ? "" : fishVoice,
                    googleVoice == null ? "de-DE-Chirp3-HD-Charon" : googleVoice,
                    characterEffects ? CloudVoiceRouting.direction(speaker, fishVoices,
                            profile.pitch, profile.rateFactor) : "",
                    speechRate);
            boolean accepted = speechQueue.submit(historyKey, id ->
                    cloudPlayer.speak(id, request, fishKey, googleKey, volume));
            if (accepted) {
                cachedSpeaker = normalize(speaker);
                prefs.edit().putString("cloudFishAssignments", new org.json.JSONObject(cloudFishAssignments.snapshot()).toString())
                        .putString("cloudGoogleAssignments", new org.json.JSONObject(cloudGoogleAssignments.snapshot()).toString()).apply();
            }
            return accepted;
        } catch (IllegalArgumentException error) {
            showStatus(error.getMessage(), false);
            return false;
        }
    }

    private void restoreCloudAssignments(SharedPreferences prefs, String key, VoiceAssignments assignments) {
        try {
            org.json.JSONObject saved = new org.json.JSONObject(prefs.getString(key, "{}"));
            java.util.Iterator<String> speakers = saved.keys();
            while (speakers.hasNext()) {
                String speaker = speakers.next();
                assignments.put(speaker, saved.getString(speaker));
            }
        } catch (org.json.JSONException ignored) { /* Ungültige Zuordnungen neu vergeben. */ }
    }

    private static final class SpeakerMatch {
        final String text;
        final Rect box;

        SpeakerMatch(String text, Rect box) {
            this.text = text;
            this.box = box;
        }
    }

    private String detectSpeaker(
            Text result,
            List<OcrLine> storyLines,
            int frameWidth,
            int frameHeight
    ) {
        List<StoryTextAssembler.Line> assembled = toAssemblerLines(storyLines);
        OcrLine reference = null;
        for (OcrLine line : storyLines) {
            if (line.box == null) continue;
            if (StoryCompanionLines.isPlainSpeakerLabel(line.visible, line.box.width(), frameWidth)) {
                continue;
            }
            if (reference == null) {
                reference = line;
                continue;
            }
            int rowTolerance = Math.max(1, Math.min(line.box.height(), reference.box.height()) / 2);
            int verticalDelta = line.box.centerY() - reference.box.centerY();
            if (verticalDelta < -rowTolerance
                    || (Math.abs(verticalDelta) <= rowTolerance && line.box.left < reference.box.left)) {
                reference = line;
            }
        }
        if (reference == null) {
            for (OcrLine line : storyLines) {
                if (line.box == null) continue;
                if (reference == null
                        || line.visible.length() > reference.visible.length()
                        || line.box.width() > reference.box.width() * 1.25f) {
                    reference = line;
                }
            }
        }

        if (reference != null && reference.box != null) {
            SpeakerMatch relative = detectSpeakerNearStory(result, reference, frameWidth, frameHeight);
            if (relative != null) {
                String cleanRelative = relative.text.replaceFirst("[：:]+$", "").trim();
                OcrLine matchedStoryLine = findStoryLineByBox(storyLines, relative.box);
                if (matchedStoryLine == null) return cleanRelative;
                if (SpeakerLabels.isTopmostSpeakerInStory(
                        new StoryTextAssembler.Line(matchedStoryLine.visible,
                                matchedStoryLine.box.left, matchedStoryLine.box.top,
                                matchedStoryLine.box.right, matchedStoryLine.box.bottom),
                        assembled, frameWidth)) {
                    return cleanRelative;
                }
            }
        }

        String best = null;
        int bestTop = Integer.MIN_VALUE;
        for (Text.TextBlock block : result.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect box = line.getBoundingBox();
                String candidate = line.getText().trim().replaceAll("\\s+", " ");
                if (!isSpeakerLabel(box, frameWidth, frameHeight, candidate)) continue;
                OcrLine matchedStoryLine = findStoryLineByBox(storyLines, box);
                if (matchedStoryLine != null && !SpeakerLabels.isTopmostSpeakerInStory(
                        new StoryTextAssembler.Line(matchedStoryLine.visible,
                                matchedStoryLine.box.left, matchedStoryLine.box.top,
                                matchedStoryLine.box.right, matchedStoryLine.box.bottom),
                        assembled, frameWidth)) {
                    continue;
                }
                if (box != null && box.top > bestTop) {
                    bestTop = box.top;
                    best = candidate.replaceFirst("[：:]+$", "").trim();
                }
            }
        }
        return best;
    }

    private static OcrLine findStoryLineByBox(List<OcrLine> storyLines, Rect box) {
        if (box == null) return null;
        for (OcrLine storyLine : storyLines) {
            if (storyLine.box != null && storyLine.box.equals(box)) return storyLine;
        }
        return null;
    }

    private SpeakerMatch detectSpeakerNearStory(
            Text result,
            OcrLine storyReference,
            int frameWidth,
            int frameHeight
    ) {
        SpeakerMatch best = null;
        int smallestGap = Integer.MAX_VALUE;
        for (Text.TextBlock block : result.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect box = line.getBoundingBox();
                String candidate = line.getText().trim().replaceAll("\\s+", " ");
                if (box == null || !isShortSpeakerName(candidate, box, frameWidth)) continue;

                int gap = storyReference.box.top - box.bottom;
                int horizontalDistance = Math.abs(box.left - storyReference.box.left);
                if (gap < -storyReference.box.height()
                        || gap > frameHeight * STORY_GAP_MAX_HEIGHT_RATIO
                        || horizontalDistance > frameWidth * STORY_GAP_MAX_HORIZONTAL_RATIO) {
                    continue;
                }
                if (normalize(candidate).equals(storyReference.normalized)) continue;
                if (gap < smallestGap) {
                    smallestGap = gap;
                    best = new SpeakerMatch(candidate, box);
                }
            }
        }
        return best;
    }

    private boolean isShortSpeakerName(String text, Rect box, int frameWidth) {
        return box != null
                && StoryCompanionLines.isPlainSpeakerLabel(text, box.width(), frameWidth);
    }

    private boolean isSpeakerLabel(Rect box, int frameWidth, int frameHeight, String text) {
        if (box == null || text.length() < MIN_SPEAKER_NAME_LENGTH
                || text.length() > MAX_SPEAKER_NAME_LENGTH) return false;
        int words = normalize(text).split("\\s+").length;
        float centerY = box.centerY() / (float) frameHeight;
        float centerX = box.centerX() / (float) frameWidth;
        float width = box.width() / (float) frameWidth;
        return words <= MAX_SPEAKER_NAME_WORDS
                && centerY >= SPEAKER_TOP_RATIO
                && centerY < SPEAKER_BOTTOM_RATIO
                && centerX < SPEAKER_MAX_CENTER_X
                && width < SPEAKER_MAX_WIDTH
                && BubbleAppearance.isCharacterLabel(text);
    }

    private boolean passesBaseStoryFilter(String visible, String normalized) {
        return (normalized.length() >= 3 || TextRules.hasDialogueText(normalized))
                && !isActionLabel(visible)
                && !isNonStoryNotification(normalized);
    }

    private boolean isInStoryRegion(Rect box, int frameWidth, int frameHeight) {
        if (box == null || frameWidth <= 0 || frameHeight <= 0) return false;
        Size view = previewSize;
        int viewWidth = view.getWidth();
        int viewHeight = view.getHeight();
        float[] viewCenter = PreviewCoordinates.toPreviewFraction(
                box.centerX() / (float) frameWidth, box.centerY() / (float) frameHeight,
                frameWidth, frameHeight, viewWidth, viewHeight);
        if (gameProfile.inZone(viewCenter[0], viewCenter[1])) return true;
        float[] viewBottom = PreviewCoordinates.toPreviewFraction(
                box.centerX() / (float) frameWidth, box.bottom / (float) frameHeight,
                frameWidth, frameHeight, viewWidth, viewHeight);
        return gameProfile.inZone(viewBottom[0], viewBottom[1]);
    }

    private boolean isInCompanionRegion(Rect box, int frameWidth, int frameHeight) {
        if (box == null || frameWidth <= 0 || frameHeight <= 0) return false;
        Size view = previewSize;
        int viewWidth = view.getWidth();
        int viewHeight = view.getHeight();
        float[] viewCenter = PreviewCoordinates.toPreviewFraction(
                box.centerX() / (float) frameWidth, box.centerY() / (float) frameHeight,
                frameWidth, frameHeight, viewWidth, viewHeight);
        if (gameProfile.inCompanionZone(viewCenter[0], viewCenter[1])) return true;
        float[] viewBottom = PreviewCoordinates.toPreviewFraction(
                box.centerX() / (float) frameWidth, box.bottom / (float) frameHeight,
                frameWidth, frameHeight, viewWidth, viewHeight);
        return gameProfile.inCompanionZone(viewBottom[0], viewBottom[1]);
    }







    private void clearPendingStoryIfStale(long now) {
        if (dialogueStability.absent(now)) {
            earlyPrefixStability.reset();
            speakerTracker.reset();
            interruptedDialogueKey = null;
            applySpeakerTheme(NARRATOR);
            setReadableDialogue(null);
        }
    }

    private static boolean isAllSystemBlue(List<OcrLine> lines) {
        if (lines == null || lines.isEmpty()) return false;
        for (OcrLine line : lines) {
            if (!line.systemBlue) return false;
        }
        return true;
    }

    @androidx.annotation.OptIn(markerClass = androidx.camera.core.ExperimentalGetImage.class)
    private SurfaceSample bubbleSurface(ImageProxy imageProxy, Rect box, int rotation) {
        Image mediaImage = imageProxy.getImage();
        if (mediaImage == null || box == null || mediaImage.getPlanes().length < 3) {
            return SurfaceSample.NONE;
        }

        Image.Plane yPlane = mediaImage.getPlanes()[0];
        Image.Plane uPlane = mediaImage.getPlanes()[1];
        Image.Plane vPlane = mediaImage.getPlanes()[2];
        ByteBuffer yBuffer = yPlane.getBuffer();
        ByteBuffer uBuffer = uPlane.getBuffer();
        ByteBuffer vBuffer = vPlane.getBuffer();
        int rawWidth = imageProxy.getWidth();
        int rawHeight = imageProxy.getHeight();
        int uprightWidth = rotation == 90 || rotation == 270 ? rawHeight : rawWidth;
        int uprightHeight = rotation == 90 || rotation == 270 ? rawWidth : rawHeight;

        int[] pixels = new int[BubbleAppearance.ROWS * BubbleAppearance.COLUMNS];
        java.util.Arrays.fill(pixels, -1);
        int[] above = new int[BubbleAppearance.COLUMNS];
        java.util.Arrays.fill(above, -1);
        BubbleAppearance.SampleRegion region = BubbleAppearance.sampleRegion(
                box.left, box.top, box.right, box.bottom, uprightWidth, uprightHeight);

        for (int row = 0; row <= BubbleAppearance.ROWS; row++) {
            int uprightY = region.y(row);
            for (int column = 0; column < BubbleAppearance.COLUMNS; column++) {
                int uprightX = region.x(column);
                int[] raw = toRawCoordinates(uprightX, uprightY, rotation, rawWidth, rawHeight);
                int rawX = raw[0];
                int rawY = raw[1];
                if (rawX < 0 || rawY < 0 || rawX >= rawWidth || rawY >= rawHeight) continue;

                int yIndex = rawY * yPlane.getRowStride() + rawX * yPlane.getPixelStride();
                int uvX = rawX / 2;
                int uvY = rawY / 2;
                int uIndex = uvY * uPlane.getRowStride() + uvX * uPlane.getPixelStride();
                int vIndex = uvY * vPlane.getRowStride() + uvX * vPlane.getPixelStride();
                if (yIndex >= yBuffer.limit() || uIndex >= uBuffer.limit() || vIndex >= vBuffer.limit()) {
                    continue;
                }

                int y = (yBuffer.get(yIndex) & 0xff) - 16;
                int u = (uBuffer.get(uIndex) & 0xff) - 128;
                int v = (vBuffer.get(vIndex) & 0xff) - 128;
                int red = clamp((298 * y + 409 * v + 128) >> 8);
                int green = clamp((298 * y - 100 * u - 208 * v + 128) >> 8);
                int blueValue = clamp((298 * y + 516 * u + 128) >> 8);
                int pixel = (red << 16) | (green << 8) | blueValue;
                if (row == BubbleAppearance.ROWS) above[column] = pixel;
                else pixels[row * BubbleAppearance.COLUMNS + column] = pixel;
            }
        }
        BubbleAppearance.Surface surface = BubbleAppearance.classifyDialogue(pixels, above, () ->
                hasCompactOutline(box, rotation, rawWidth, rawHeight, yPlane, yBuffer));
        boolean systemBlue = surface == BubbleAppearance.Surface.BLUE
                && BubbleAppearance.isSystemBlue(pixels);
        return new SurfaceSample(surface, systemBlue);
    }

    private boolean hasCompactOutline(Rect box, int rotation, int rawWidth, int rawHeight,
            Image.Plane yPlane, ByteBuffer yBuffer) {
        int rowStride = yPlane.getRowStride();
        int pixelStride = yPlane.getPixelStride();
        int origin, stepX, stepY;
        switch (rotation) {
            case 90:
                origin = (rawHeight - 1) * rowStride;
                stepX = -rowStride;
                stepY = pixelStride;
                break;
            case 180:
                origin = (rawHeight - 1) * rowStride + (rawWidth - 1) * pixelStride;
                stepX = -pixelStride;
                stepY = -rowStride;
                break;
            case 270:
                origin = (rawWidth - 1) * pixelStride;
                stepX = rowStride;
                stepY = -pixelStride;
                break;
            default:
                origin = 0;
                stepX = pixelStride;
                stepY = rowStride;
        }
        int uprightWidth = rotation == 90 || rotation == 270 ? rawHeight : rawWidth;
        int uprightHeight = rotation == 90 || rotation == 270 ? rawWidth : rawHeight;
        return BubbleAppearance.hasCompactOutline(box.left, box.top, box.right, box.bottom,
                uprightWidth, uprightHeight, (x, y) -> {
                    int index = origin + x * stepX + y * stepY;
                    return index < 0 || index >= yBuffer.limit() ? -1 : yBuffer.get(index) & 0xff;
                });
    }

    private int[] toRawCoordinates(
            int uprightX,
            int uprightY,
            int rotation,
            int rawWidth,
            int rawHeight
    ) {
        switch (rotation) {
            case 90:
                return new int[]{uprightY, rawHeight - 1 - uprightX};
            case 180:
                return new int[]{rawWidth - 1 - uprightX, rawHeight - 1 - uprightY};
            case 270:
                return new int[]{rawWidth - 1 - uprightY, uprightX};
            default:
                return new int[]{uprightX, uprightY};
        }
    }

    private int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private void loadGermanVoices() {
        List<Voice> allGerman = new ArrayList<>();
        if (textToSpeech.getVoices() == null) return;
        for (Voice voice : textToSpeech.getVoices()) {
            Locale locale = voice.getLocale();
            if (locale == null || !"de".equals(locale.getLanguage())
                    || voice.isNetworkConnectionRequired()
                    || (voice.getFeatures() != null && voice.getFeatures().contains(
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) continue;
            allGerman.add(voice);
        }
        if (allGerman.stream().anyMatch(voice -> "DE".equalsIgnoreCase(voice.getLocale().getCountry()))) {
            allGerman.removeIf(voice -> !"DE".equalsIgnoreCase(voice.getLocale().getCountry()));
        }
        // Stimmen derselben Sprachregion nach Qualität und Latenz sortieren.
        allGerman.sort(Comparator
                .comparingInt((Voice voice) -> "DE".equalsIgnoreCase(voice.getLocale().getCountry()) ? 0 : 1)
                .thenComparing(Comparator.comparingInt(Voice::getQuality).reversed())
                .thenComparingInt(Voice::getLatency)
                .thenComparing(Voice::getName));
        germanVoices.clear();
        germanVoices.addAll(allGerman);
        if (germanVoices.stream().noneMatch(voice -> voice.getName().equals(selectedVoice))) {
            selectedVoice = "";
        }
    }

    private void applyVoiceForSpeaker(String speaker) {
        String key = normalize(speaker);
        VoiceProfile profile = voiceProfileFor(key);

        // Check for speaker change and play sound
        if (!key.equals(previousSpeaker) && !previousSpeaker.isEmpty()) {
            playSpeakerChangeSound();
        }
        previousSpeaker = key;

        float targetPitch = SpeakerVoice.pitch(key, profile.pitch, characterEffects);
        float targetRate = SpeakerVoice.rate(key, profile.rateFactor, speechRate, characterEffects);

        // Voice-Caching: Nur ändern wenn wirklich nötig
        boolean needsUpdate = !cachedSpeaker.equals(key)
                || Float.compare(cachedPitch, targetPitch) != 0
                || Float.compare(cachedRate, targetRate) != 0;

        if (needsUpdate) {
            if (!germanVoices.isEmpty()) {
                int preferred = 0; // Automatik beginnt bei der bestbewerteten Stimme.
                for (int i = 0; i < germanVoices.size(); i++) {
                    if (germanVoices.get(i).getName().equals(selectedVoice)) { preferred = i; break; }
                }
                int[] qualities = new int[germanVoices.size()];
                for (int i = 0; i < qualities.length; i++) qualities[i] = germanVoices.get(i).getQuality();
                int voiceIndex = voiceSelection.select(key, preferred, qualities);
                if (textToSpeech.setVoice(germanVoices.get(voiceIndex)) != TextToSpeech.SUCCESS) {
                    ttsReady = false;
                    showStatus("Offline-Stimme konnte nicht geladen werden", false);
                    return;
                }
            }

            if (textToSpeech.setPitch(targetPitch) != TextToSpeech.SUCCESS
                    || textToSpeech.setSpeechRate(targetRate) != TextToSpeech.SUCCESS) {
                ttsReady = false;
                showStatus("Stimmprofil konnte nicht eingestellt werden", false);
                return;
            }

            cachedSpeaker = key;
            cachedPitch = targetPitch;
            cachedRate = targetRate;
        }
    }

    private float getSpeakerRate(String speakerKey, VoiceProfile profile) {
        return SpeakerVoice.rate(speakerKey, profile.rateFactor, speechRate, characterEffects);
    }

    private VoiceProfile voiceProfileFor(String speaker) {
        if (speaker.isBlank() || speaker.equals(normalize(NARRATOR))) {
            return new VoiceProfile(0, 0.98f, 0.96f);
        }

        if (matchesAny(speaker, "professor", "tangoloss", "tangrowth")) {
            return new VoiceProfile(3, 0.80f, 0.90f); // warm, erfahren
        }
        if (matchesAny(speaker, "schlappchu", "peakychu")) {
            return new VoiceProfile(1, 1.18f, 1.05f); // lebhafte Partnerin
        }
        if (matchesAny(speaker, "chef dente")) {
            return new VoiceProfile(0, 0.90f, 0.98f); // herzlich und genussfreudig
        }
        if (matchesAny(speaker, "tinkmaster")) {
            return new VoiceProfile(4, 0.98f, 1.06f); // selbstbewusst und tatkräftig
        }
        if (matchesAny(speaker, "dj rotom")) {
            return new VoiceProfile(4, 1.02f, 1.13f); // besonders lebhaft-elektronisch
        }
        if (matchesAny(speaker, "schiggy", "squirtle")) {
            return new VoiceProfile(2, 1.16f, 1.06f); // fröhlich und aufgeweckt
        }
        if (matchesAny(speaker, "bisasam", "bulbasaur")) {
            return new VoiceProfile(4, 1.07f, 0.99f); // jung, ruhig und freundlich
        }
        if (matchesAny(speaker, "glumanda", "charmander")) {
            return new VoiceProfile(4, 1.12f, 1.07f); // warm und energiegeladen
        }
        if (matchesAny(speaker, "plinfa", "piplup")) {
            return new VoiceProfile(2, 1.21f, 1.03f); // klein und stolz
        }
        if (matchesAny(speaker, "felori", "sprigatito")) {
            return new VoiceProfile(2, 1.14f, 0.97f); // weich und gelassen
        }
        if (matchesAny(speaker, "pikachu", "pichu")) {
            return new VoiceProfile(1, 1.28f, 1.12f); // sehr hell, energetisch und ikonisch
        }
        if (matchesAny(speaker, "mooslaxo", "mosslax")) {
            return new VoiceProfile(0, 0.68f, 0.76f); // besonders schläfrig, träge und weich
        }
        if (matchesAny(speaker, "mooslaxo", "mosslax", "relaxo", "dragoran", "lapras",
                "bisaflor", "turtok", "chelterrar", "altaria", "wailord")) {
            return new VoiceProfile(0, 0.76f, 0.88f); // groß, weich und gemütlich
        }
        if (matchesAny(speaker, "onix", "stahlos", "meistagrif", "stalobor", "geowaz",
                "rihorn", "rizeros", "despotar", "volcanion", "groudon")) {
            return new VoiceProfile(0, 0.66f, 0.86f); // massiv und tief
        }
        if (matchesAny(speaker, "mewtu", "mewtwo", "entei", "raikou", "zapdos", "lavados",
                "ho oh", "lugia", "rayquaza", "dialga", "palkia")) {
            return new VoiceProfile(0, 0.72f, 0.88f); // ruhig und autoritär
        }
        if (matchesAny(speaker, "suicune", "mew", "celebi", "guardevoir", "galagladi",
                "vulnona", "milotic", "arktos")) {
            return new VoiceProfile(1, 1.00f, 0.92f); // ruhig und elegant
        }
        if (matchesAny(speaker, "driftlon", "drifloon", "nebulak", "alpollo", "gengar",
                "traunfugil", "zwirrlicht", "lichtel", "mimigma", "kryppuk")) {
            return new VoiceProfile(4, 0.82f, 0.86f); // geisterhaft - tiefer und mysteriöser
        }
        if (matchesAny(speaker, "rotom", "porygon", "magnetilo", "magneton", "metagross",
                "genesect", "golbit", "golgantes")) {
            return new VoiceProfile(3, 0.88f, 1.12f); // technisch - robotischer und präziser
        }
        if (matchesAny(speaker, "scherox", "scizor", "sichlor", "scyther", "praktibalk", "timburr", "rotomurf",
                "drilbur", "machollo", "maschock", "machomei", "panzaeron")) {
            return new VoiceProfile(4, 0.84f, 0.98f); // rau und tatkräftig
        }
        if (matchesAny(speaker, "mauzi", "meowth", "karpador", "magikarp", "unratütox",
                "trubbish", "schlaraffel", "greedent", "kleptifux")) {
            return new VoiceProfile(2, 1.10f, 1.08f); // frech und komisch
        }
        if (matchesAny(speaker, "farbeagle", "smeargle", "meister farbeagle", "smearguru")) {
            return new VoiceProfile(2, 1.02f, 0.96f); // kreativ und gelassen
        }
        if (matchesAny(speaker, "evoli", "eevee", "togepi", "emolga", "dedenne",
                "pummeluff", "wuffels", "hoppspross", "knospi", "mobai", "riolu")) {
            return new VoiceProfile(2, 1.18f, 1.06f); // klein, jung und lebhaft
        }
        if (matchesAny(speaker, "meikro", "rookidee", "staralili", "taubsi", "habitak",
                "waumpel", "raupy", "hornliu", "wommel")) {
            return new VoiceProfile(3, 1.30f, 1.14f); // sehr klein, piepsig und flink
        }

        // Auch noch nicht bekannte Figuren behalten anhand ihres Namens dauerhaft
        // ein klar unterscheidbares, Pokémon-typisches Profil.
        switch (Math.floorMod(speaker.hashCode(), 5)) {
            case 0:
                return new VoiceProfile(0, 0.65f, 0.84f); // sehr tief und langsam
            case 1:
                return new VoiceProfile(1, 0.82f, 0.92f); // tief und gemütlich
            case 2:
                return new VoiceProfile(2, 1.05f, 1.02f); // neutral-freundlich
            case 3:
                return new VoiceProfile(3, 1.20f, 1.11f); // hell und lebhaft
            default:
                return new VoiceProfile(4, 1.28f, 1.16f); // sehr hell und quirlig
        }
    }

    private float effectiveRate(VoiceProfile profile) {
        return getSpeakerRate(normalize(currentSpeaker), profile);
    }

    private String voiceProfileLabel(VoiceProfile profile) {
        if (cloudSpeechEnabled) return characterEffects ? "FIGURENSTIMME · FISH / CHIRP" : "FISH / CHIRP";
        if (isNeuTtsActive()) {
            String voice = NeuTtsVoiceCatalog.peek(currentSpeaker, characterEffects,
                    selectedNeuTtsVoice, neuTtsAssignments, profile.voiceSlot);
            return (characterEffects ? "FIGURENSTIMME · NEUTTS (" : "NEUTTS (") + voice + ")";
        }
        if (isTinyVocaActive()) {
            String voice = TinyVocaVoiceCatalog.peek(currentSpeaker, characterEffects,
                    selectedTinyVocaVoice, tinyVocaAssignments, profile.voiceSlot);
            return (characterEffects ? "FIGURENSTIMME · TINYVOCA (" : "TINYVOCA (") + voice + ")";
        }
        if (!characterEffects) return "ORIGINALSTIMME";
        float pitch = SpeakerVoice.pitch(normalize(currentSpeaker), profile.pitch, true);
        if (pitch <= 0.88f) return "SEHR TIEF";
        if (pitch <= 0.96f) return "TIEF";
        if (pitch >= 1.20f) return "SEHR HELL";
        if (pitch >= 1.08f) return "HELL";
        if (effectiveRate(profile) >= speechRate * 1.08f) return "FLOTT";
        return "SANFT";
    }

    private boolean matchesAny(String speaker, String... names) {
        for (String name : names) {
            if (speaker.equals(name)
                    || speaker.startsWith(name + " ")
                    || speaker.endsWith(" " + name)) {
                return true;
            }
        }
        return false;
    }

    private static final class SurfaceSample {
        static final SurfaceSample NONE = new SurfaceSample(BubbleAppearance.Surface.NONE, false);
        final BubbleAppearance.Surface surface;
        final boolean systemBlue;

        SurfaceSample(BubbleAppearance.Surface surface, boolean systemBlue) {
            this.surface = surface;
            this.systemBlue = systemBlue;
        }
    }

    private static final class OcrLine {
        final String visible;
        final String normalized;
        final Rect box;
        final BubbleAppearance.Surface surface;
        final boolean systemBlue;

        OcrLine(String visible, String normalized, Rect box, BubbleAppearance.Surface surface,
                boolean systemBlue) {
            this.visible = visible;
            this.normalized = normalized;
            this.box = box;
            this.surface = surface;
            this.systemBlue = systemBlue;
        }
    }

    private static final class RescueCandidate {
        final String visible;
        final String normalized;
        final Rect box;
        final Float confidence;
        BubbleAppearance.Surface surface;
        boolean systemBlue;
        boolean originalSampled;

        RescueCandidate(String visible, String normalized, Rect box, Float confidence,
                BubbleAppearance.Surface surface, boolean systemBlue, boolean originalSampled) {
            this.visible = visible;
            this.normalized = normalized;
            this.box = box;
            this.confidence = confidence;
            this.surface = surface;
            this.systemBlue = systemBlue;
            this.originalSampled = originalSampled;
        }
    }

    private static final class VoiceProfile {
        final int voiceSlot;
        final float pitch;
        final float rateFactor;

        VoiceProfile(int voiceSlot, float pitch, float rateFactor) {
            this.voiceSlot = voiceSlot;
            this.pitch = pitch;
            this.rateFactor = rateFactor;
        }
    }

    private List<StoryTextAssembler.Line> toAssemblerLines(List<OcrLine> lines) {
        List<StoryTextAssembler.Line> input = new ArrayList<>();
        if (lines != null) for (OcrLine line : lines) {
            if (line != null && line.box != null) {
                input.add(new StoryTextAssembler.Line(line.visible, line.box.left,
                        line.box.top, line.box.right, line.box.bottom));
            }
        }
        return input;
    }

    private void loadDialogueHistory(SharedPreferences prefs) {
        List<String> saved = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(KEY_DIALOGUE_HISTORY, "[]"));
            for (int i = 0; i < array.length(); i++) {
                String key = array.optString(i, "");
                if (!key.isEmpty()) saved.add(key);
            }
        } catch (JSONException ignored) {
            // Beschädigte Einstellungen dürfen die Kamera nicht blockieren.
        }
        dialogueHistory.restore(saved);
    }

    private void saveDialogueHistory() {
        JSONArray array = new JSONArray();
        for (String key : dialogueHistory.snapshot()) array.put(key);
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_DIALOGUE_HISTORY, array.toString()).apply();
    }

    private void showStatus(String message, boolean good) {
        statusText.setText("●  " + message);
        statusIsGood = good;
        applyStatusColor();
    }

    // === Sound Feedback ===

    private void playNewTextSound() {
        if (!soundsEnabled || toneGenerator == null) return;
        // Short pleasant chime: C6 note (1047 Hz) for 80ms
        toneGenerator.startTone(ToneGenerator.TONE_CDMA_KEYPAD_VOLUME_KEY_LITE, 80);
    }

    private void playSpeakerChangeSound() {
        if (!soundsEnabled || toneGenerator == null) return;
        // Short whoosh/blip: two-tone sound
        toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 100);
    }

    private void toggleSounds() {
        soundsEnabled = !soundsEnabled;
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_SOUNDS_ENABLED, soundsEnabled).apply();
    }

    private void updateSoundsToggleButton(MaterialButton button) {
        if (soundsEnabled) {
            button.setText("EIN");
            button.setIconResource(R.drawable.ic_volume);
            button.setBackgroundTintList(getColorStateList(
                    speakerTheme == ZeldaTheme.Style.ZELDA ? R.color.zelda_gold : R.color.gold));
        } else {
            button.setText("AUS");
            button.setIconResource(R.drawable.ic_volume_off);
            button.setBackgroundTintList(getColorStateList(R.color.navy_light));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        hideSystemBars();
        // Nach externer Installation ohne Activity-Neustart die gewünschte Engine erneut versuchen.
        if (!cloudSpeechEnabled && !TINYVOCA_ENGINE.equals(selectedEngine)
                && !NEUTTS_ENGINE.equals(selectedEngine) && textToSpeech == null && !selectedEngine.isEmpty()
                && installedEngines().stream().anyMatch(info -> info.name.equals(selectedEngine))) {
            startSpeechEngine(selectedEngine);
        }
    }

    @Override
    protected void onPause() {
        foreground = false;
        invalidateAnalysis();
        stopSpeech();
        super.onPause();
    }

    private void hideSystemBars() {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsetsCompat.Type.statusBars());
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void bindCamera(CameraInfo info, float ratio) {
        invalidateAnalysis();
        if (camera != null) camera.getCameraInfo().getZoomState().removeObservers(this);
        cameraProvider.unbindAll();
        camera = null;
        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(previewView.getSurfaceProvider());
        ImageAnalysis analysis = new ImageAnalysis.Builder()
                .setTargetResolution(new Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
        analysis.setAnalyzer(cameraExecutor, this::analyzeFrame);
        camera = cameraProvider.bindToLifecycle(this, info.getCameraSelector(), preview, analysis);
        Camera bound = camera;
        camera.getCameraInfo().getZoomState().observe(this, state -> {
            if (state != null && camera == bound) {
                zoomButton.setText(String.format(Locale.GERMAN, "%.1f×",
                        state.getZoomRatio() * info.getIntrinsicZoomRatio()));
            }
        });
        setCameraZoom(ratio);
    }

    private void setCameraZoom(float ratio) {
        if (camera == null) return;
        Camera bound = camera;
        ListenableFuture<Void> zoom = bound.getCameraControl().setZoomRatio(ratio);
        zoom.addListener(() -> {
            try { zoom.get(); }
            catch (Exception error) {
                if (!destroyed && camera == bound) showStatus("Zoom konnte nicht eingestellt werden", false);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void showCameraPicker() {
        if (camera == null || standardCamera == null || cameraSwitchPending) return;
        ZoomState state = standardCamera.getZoomState().getValue();
        if (state == null) return;
        List<Float> ratios = CameraZoom.presets(state.getMinZoomRatio(), state.getMaxZoomRatio());
        boolean separateWide = state.getMinZoomRatio() >= 1f && wideCamera != null;
        List<String> labels = new ArrayList<>();
        if (separateWide) labels.add(String.format(Locale.GERMAN, "%.1f× · Weitwinkel",
                wideCamera.getIntrinsicZoomRatio()));
        for (float ratio : ratios) labels.add(String.format(Locale.GERMAN, "%.1f×%s", ratio,
                ratio < 1f ? " · Weitwinkel" : ""));
        String title = !separateWide && state.getMinZoomRatio() >= 1f
                ? "Kamera · kein Weitwinkel freigegeben" : "Kamera und Zoom";
        new AlertDialog.Builder(this).setTitle(title)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    CameraInfo target = separateWide && which == 0 ? wideCamera : standardCamera;
                    float ratio = separateWide && which == 0 ? 1f : ratios.get(which - (separateWide ? 1 : 0));
                    requestCameraChange(target, ratio);
                }).setNegativeButton("Schließen", null).show();
    }

    private void requestCameraChange(CameraInfo target, float ratio) {
        cameraSwitchPending = true;
        cameraSwitchReady = false;
        invalidateAnalysis();
        pendingCameraChange = () -> {
            CameraInfo previous = camera.getCameraInfo();
            ZoomState previousZoom = previous.getZoomState().getValue();
            float previousRatio = previousZoom == null ? 1f : previousZoom.getZoomRatio();
            try {
                if (previous.equals(target)) setCameraZoom(ratio);
                else bindCamera(target, ratio);
            } catch (RuntimeException error) {
                try { bindCamera(previous, previousRatio); }
                catch (RuntimeException ignored) { camera = null; }
                showStatus("Kamerawechsel fehlgeschlagen", false);
            }
        };
        // Erst nach allen bereits angenommenen Analyzer-Aufrufen und dem ML-Kit-Abschluss
        // entbinden. ImageProxy und Bilddaten bleiben bis FrameRelease gültig.
        cameraExecutor.execute(() -> new android.os.Handler(getMainLooper()).post(() -> {
            cameraSwitchReady = true;
            completeCameraChangeWhenIdle();
        }));
    }

    private void completeCameraChangeWhenIdle() {
        if (destroyed || !cameraSwitchReady || ocrBusy.get() || pendingCameraChange == null) return;
        Runnable change = pendingCameraChange;
        pendingCameraChange = null;
        try { change.run(); }
        finally { cameraSwitchPending = false; cameraSwitchReady = false; }
    }

    private void setupPinchToZoom() {
        ScaleGestureDetector scaleGestureDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        if (camera == null || cameraSwitchPending) return true;
                        ZoomState zoomState = camera.getCameraInfo().getZoomState().getValue();
                        if (zoomState == null) return true;
                        float currentRatio = zoomState.getZoomRatio();
                        float delta = detector.getScaleFactor();
                        float newRatio = Math.max(zoomState.getMinZoomRatio(),
                                Math.min(zoomState.getMaxZoomRatio(), currentRatio * delta));
                        setCameraZoom(newRatio);
                        return true;
                    }
                });
        previewView.setOnTouchListener((v, event) -> {
            scaleGestureDetector.onTouchEvent(event);
            return true;
        });
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        foreground = false;
        invalidateAnalysis();
        super.onDestroy();
        stopSpeech();
        if (cloudPlayer != null) cloudPlayer.close();
        if (tinyVocaPlayer != null) tinyVocaPlayer.close();
        if (neuTtsPlayer != null) neuTtsPlayer.close();
        if (textToSpeech != null) textToSpeech.shutdown();
        if (textRecognizer != null && !ocrBusy.get()) textRecognizer.close();
        if (cameraExecutor != null) cameraExecutor.shutdown();
        if (analysisExecutor != null) analysisExecutor.shutdownNow();
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
    }
}

