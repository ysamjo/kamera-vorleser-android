package de.stegmann.kameravorleser;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lokaler Offline-Streaming-Player für NeuTTS Mini 1 (GGUF + 3 deutsche Stimmen, 24 kHz PCM).
 * Queue und MediaPlayer laufen auf dem Main Thread; Modell-Entpacken, GGML-Streaming und AudioTrack
 * auf dem einzelnen Worker-Thread.
 */
final class NeuTtsSpeechPlayer {
    private static final String CACHE_PROVIDER = "neutts-mini-1";
    private static final long NEUTTS_CACHE_MAX_BYTES = 80L * 1024L * 1024L;

    interface Listener {
        void status(String id, String status);
        void finished(String id, boolean failed, boolean partiallyPlayed);
    }

    interface ReadyCallback {
        void onResult(boolean ready, String errorMessage);
    }

    private static final class Pending {
        final String id;
        final String text;
        final String voiceName;
        final float speed;
        final float volume;
        final long queuedAt = SystemClock.elapsedRealtime();
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        Future<?> work;
        PcmSpeechOutput pcmOutput;

        Pending(String id, String text, String voiceName, float speed, float volume) {
            this.id = id;
            this.text = text;
            this.voiceName = voiceName;
            this.speed = speed;
            this.volume = volume;
        }
    }

    private final Context appContext;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final SpeechAudioCache speechCache;
    private final Listener listener;
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private NeuTtsSynthesizer synthesizer;
    private Pending active;
    private MediaPlayer player;
    private boolean closed;

    NeuTtsSpeechPlayer(Context context, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.speechCache = new SpeechAudioCache(new File(appContext.getFilesDir(), "neutts-cache"),
                NEUTTS_CACHE_MAX_BYTES);
        this.listener = listener;
    }

    static boolean isSupportedOnDevice() {
        if (Build.VERSION.SDK_INT < 24) return false;
        for (String abi : Build.SUPPORTED_64_BIT_ABIS) {
            if ("arm64-v8a".equals(abi)) return true;
        }
        return false;
    }

    /** Entpackt Assets und lädt NeuTTS Mini 1 im Hintergrund, bevor der erste Dialog ankommt. */
    void warmup(ReadyCallback callback) {
        if (closed) {
            main.post(() -> callback.onResult(false, "NeuTTS ist geschlossen"));
            return;
        }
        if (!isSupportedOnDevice()) {
            main.post(() -> callback.onResult(false, "Benötigt Android 7.0 (API 24) auf 64-Bit-ARM"));
            return;
        }
        worker.execute(() -> {
            Thread.interrupted();
            long startedAt = SystemClock.elapsedRealtime();
            try {
                ensureSynthesizer();
                Log.i("PokopiaTts", "NeuTTS Mini 1 bereit in "
                        + (SystemClock.elapsedRealtime() - startedAt) + " ms");
                main.post(() -> {
                    if (!closed) callback.onResult(true, null);
                });
            } catch (Throwable error) {
                Log.w("PokopiaTts", "NeuTTS-Start fehlgeschlagen", error);
                String msg = error.getMessage() == null ? "Modell konnte nicht geladen werden" : error.getMessage();
                main.post(() -> {
                    if (!closed) callback.onResult(false, msg);
                });
            }
        });
    }

    /** Gibt native GGML-Modelle beim Wechsel auf eine andere Engine sofort frei. */
    void releaseSynthesizer() {
        stop();
        if (closed) return;
        worker.execute(() -> {
            Thread.interrupted();
            if (synthesizer != null) {
                synthesizer.close();
                synthesizer = null;
            }
        });
    }

    boolean speak(String id, String text, String voiceName, float speed, float volume) {
        boolean empty = text == null || text.trim().isEmpty();
        int activeCount = active == null ? 0 : 1;
        if (closed || !isSupportedOnDevice() || empty || pending.size() + activeCount >= 2) {
            Log.w("PokopiaTts", "NeuTTS.speak abgelehnt: closed=" + closed
                    + " supported=" + isSupportedOnDevice()
                    + " empty=" + empty
                    + " active=" + activeCount
                    + " pending=" + pending.size());
            return false;
        }
        String safeVoice = NeuTtsVoiceCatalog.isKnownVoice(voiceName)
                ? voiceName : NeuTtsVoiceCatalog.DEFAULT_VOICE;
        pending.add(new Pending(id, text, safeVoice, speed, volume));
        next();
        return true;
    }

    private void next() {
        if (active != null || closed || pending.isEmpty()) return;
        Pending item = pending.remove();
        active = item;
        listener.status(item.id, "Erzeuge Offline-Sprache · NeuTTS (" + item.voiceName + ")");
        item.pcmOutput = new PcmSpeechOutput(item.volume, item.speed, item.cancelled::get, () -> {
            Log.d("PokopiaTts", "NeuTTS (" + item.voiceName + ") · erster Ton nach "
                    + (SystemClock.elapsedRealtime() - item.queuedAt) + " ms");
            main.post(() -> {
                if (active == item && !item.cancelled.get()) {
                    listener.status(item.id, "Lese vor · NeuTTS (" + item.voiceName + ")");
                }
            });
        });

        item.work = worker.submit(() -> {
            Thread.interrupted();
            long startedAt = SystemClock.elapsedRealtime();
            try {
                // WAV wird bei 1.0x gespeichert; Wiedergabetempo wird beim Abspielen angewendet.
                File cached = speechCache.lookupWav(CACHE_PROVIDER, item.voiceName, "", 1.0f, item.text);
                if (cached != null) {
                    if (item.cancelled.get()) return;
                    Log.d("PokopiaTts", "NeuTTS-Cache · Treffer nach "
                            + (SystemClock.elapsedRealtime() - item.queuedAt) + " ms");
                    main.post(() -> playCached(item, cached));
                    return;
                }
                NeuTtsSynthesizer synth = ensureSynthesizer();
                if (item.cancelled.get()) return;

                SpeechAudioCache.PcmRecorder recorder = speechCache.openWavRecorder(
                        CACHE_PROVIDER, item.voiceName, "", 1.0f, item.text);
                boolean emitted;
                try (PcmSpeechOutput output = item.pcmOutput;
                     SpeechAudioCache.PcmRecorder tee = recorder) {
                    emitted = synth.synthesizeToSink(item.text, item.voiceName,
                            (samples, count) -> {
                                output.write(samples, count);
                                if (tee != null) tee.write(samples, count);
                            }, item.cancelled::get);
                    if (emitted && tee != null && !item.cancelled.get()) {
                        tee.commit();
                    }
                    if (emitted && !item.cancelled.get()) {
                        Log.d("PokopiaTts", "NeuTTS (" + item.voiceName + ") · Synthese fertig in "
                                + (SystemClock.elapsedRealtime() - startedAt) + " ms");
                        output.awaitPlaybackEnd();
                    }
                }
                if (item.cancelled.get()) return;
                boolean failed = !emitted;
                main.post(() -> {
                    if (active == item && !item.cancelled.get()) {
                        finish(item, failed);
                    }
                });
            } catch (Throwable error) {
                if (item.cancelled.get()) return;
                Log.w("PokopiaTts", "NeuTTS-Ausgabe fehlgeschlagen", error);
                main.post(() -> {
                    if (active == item && !item.cancelled.get()) {
                        finish(item, true);
                    }
                });
            }
        });
    }

    private void playCached(Pending item, File wavFile) {
        if (closed || active != item || item.cancelled.get()) return;
        MediaPlayer media = new MediaPlayer();
        player = media;
        try {
            media.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            media.setDataSource(wavFile.getAbsolutePath());
            media.setVolume(item.volume, item.volume);
            media.setOnPreparedListener(p -> {
                if (active == item && player == p && !item.cancelled.get()) {
                    try {
                        float clampedSpeed = Math.max(0.75f, Math.min(1.75f, item.speed));
                        if (Math.abs(clampedSpeed - 1.0f) >= 0.02f) {
                            try {
                                PlaybackParams params = p.getPlaybackParams();
                                params.setSpeed(clampedSpeed);
                                p.setPlaybackParams(params);
                            } catch (IllegalArgumentException | IllegalStateException ignored) {
                                // Gerät unterstützt PlaybackParams-Tempo für Cache-WAV nicht: 1,0x nutzen.
                            }
                        }
                        p.start();
                        listener.status(item.id, "Lese vor · NeuTTS Cache (" + item.voiceName + ")");
                    } catch (RuntimeException error) {
                        finish(item, true);
                    }
                }
            });
            media.setOnCompletionListener(p -> {
                if (active == item && player == p) finish(item, false);
            });
            media.setOnErrorListener((p, what, extra) -> {
                if (active == item && player == p) finish(item, true);
                return true;
            });
            media.prepareAsync();
        } catch (Exception error) {
            finish(item, true);
        }
    }

    private void finish(Pending item, boolean failed) {
        boolean partial = failed && item.pcmOutput != null && item.pcmOutput.started();
        releasePlayer();
        active = null;
        listener.finished(item.id, failed, partial);
        next();
    }

    void stop() {
        for (Pending item : pending) item.cancelled.set(true);
        pending.clear();
        if (active != null) {
            active.cancelled.set(true);
            if (active.pcmOutput != null) active.pcmOutput.stop();
            if (active.work != null) active.work.cancel(true);
            active = null;
        }
        releasePlayer();
    }

    void close() {
        if (closed) return;
        closed = true;
        stop();
        worker.execute(() -> {
            Thread.interrupted();
            if (synthesizer != null) {
                synthesizer.close();
                synthesizer = null;
            }
        });
        worker.shutdown();
    }

    private void releasePlayer() {
        if (player != null) {
            try { player.reset(); } catch (RuntimeException ignored) { /* Aufräumen */ }
            player.release();
            player = null;
        }
    }

    private NeuTtsSynthesizer ensureSynthesizer() throws IOException {
        if (synthesizer != null) return synthesizer;
        File dir = NeuTtsModelStore.ensureExtracted(appContext);
        synthesizer = new NeuTtsSynthesizer(dir);
        return synthesizer;
    }
}
