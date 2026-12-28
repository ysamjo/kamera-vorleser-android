package de.stegmann.kameravorleser;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Thread-gebundener Wrapper um NeuTTS Mini 1 (Single-Thread-Worker).
 * Hält das geöffnete GGUF-Modell und die geladenen deutschen Stimmen (.mtv) im Speicher
 * und streamt 24-kHz-PCM16-Chunks direkt an eine {@link PcmSpeechStream.Sink}.
 */
final class NeuTtsSynthesizer implements Closeable {
    private static final long DEFAULT_SEED = 42L;

    private final File modelDir;
    private final Map<String, Long> voiceHandles = new HashMap<>();
    private long modelHandle;
    private boolean closed;

    NeuTtsSynthesizer(File modelDir) throws IOException {
        this.modelDir = modelDir;
        NeuTtsNative.ensureLoaded();
        File backbone = new File(modelDir, NeuTtsModelStore.BACKBONE_FILE);
        File decoder = new File(modelDir, NeuTtsModelStore.DECODER_FILE);
        File dataDir = new File(modelDir, NeuTtsModelStore.DATA_DIR_NAME);
        if (!backbone.isFile() || !decoder.isFile() || !dataDir.isDirectory()) {
            throw new IOException("NeuTTS-Modelldateien unvollständig in " + modelDir.getAbsolutePath());
        }
        try {
            this.modelHandle = NeuTtsNative.nativeOpenModel(
                    backbone.getAbsolutePath(),
                    decoder.getAbsolutePath(),
                    dataDir.getAbsolutePath(),
                    0);
        } catch (RuntimeException error) {
            throw new IOException("NeuTTS-Modell konnte nicht geöffnet werden: " + error.getMessage(), error);
        }
        if (this.modelHandle == 0L) {
            throw new IOException("NeuTTS-Modell gab keinen gültigen Handle zurück");
        }
    }

    /**
     * Synthetisiert Text satzweise (unterhalb des 30-Sekunden-Limits von NeuTTS) im Streaming-Modus.
     * @return {@code true}, wenn mindestens ein Audioblock ausgegeben wurde.
     */
    boolean synthesizeToSink(String text, String voiceName, PcmSpeechStream.Sink sink,
                             BooleanSupplier cancelled) throws IOException {
        if (closed || modelHandle == 0L) {
            throw new IOException("NeuTTS-Synthesizer ist bereits geschlossen");
        }
        if (text == null || text.trim().isEmpty()) return false;

        NeuTtsVoiceCatalog.VoiceSpec spec = NeuTtsVoiceCatalog.specFor(voiceName);
        long voiceHandle = ensureVoiceOpen(spec);
        List<String> chunks = TinyVocaSentenceSplitter.split(text);
        if (chunks.isEmpty()) return false;

        AtomicBoolean emitted = new AtomicBoolean(false);
        AtomicReference<IOException> sinkError = new AtomicReference<>();
        for (String chunk : chunks) {
            if (cancelled.getAsBoolean()) {
                throw new InterruptedIOException("Abgebrochen");
            }
            String trimmed = chunk.trim();
            if (trimmed.isEmpty()) continue;

            try {
                NeuTtsNative.nativeSynthesizeStream(
                        modelHandle,
                        voiceHandle,
                        trimmed,
                        NeuTtsVoiceCatalog.LANGUAGE,
                        DEFAULT_SEED,
                        (pcm, count) -> {
                            if (cancelled.getAsBoolean()) return false;
                            if (count <= 0) return true;
                            try {
                                sink.write(pcm, count);
                                emitted.set(true);
                                return true;
                            } catch (IOException error) {
                                sinkError.set(error);
                                return false;
                            }
                        });
            } catch (RuntimeException error) {
                if (cancelled.getAsBoolean()) {
                    throw new InterruptedIOException("Abgebrochen");
                }
                throw new IOException("NeuTTS-Synthese fehlgeschlagen: " + error.getMessage(), error);
            }

            if (sinkError.get() != null) {
                throw sinkError.get();
            }
            if (cancelled.getAsBoolean()) {
                throw new InterruptedIOException("Abgebrochen");
            }
        }
        return emitted.get();
    }

    private long ensureVoiceOpen(NeuTtsVoiceCatalog.VoiceSpec spec) throws IOException {
        Long existing = voiceHandles.get(spec.id);
        if (existing != null && existing != 0L) return existing;

        File voiceFile = new File(modelDir, spec.assetFile);
        if (!voiceFile.isFile()) {
            throw new IOException("NeuTTS-Stimmendatei fehlt: " + spec.assetFile);
        }
        long handle;
        try {
            handle = NeuTtsNative.nativeOpenVoice(
                    modelHandle,
                    voiceFile.getAbsolutePath(),
                    spec.transcript,
                    NeuTtsVoiceCatalog.LANGUAGE);
        } catch (RuntimeException error) {
            throw new IOException("NeuTTS-Stimme konnte nicht geladen werden: " + error.getMessage(), error);
        }
        if (handle == 0L) {
            throw new IOException("NeuTTS-Stimme gab keinen gültigen Handle zurück: " + spec.id);
        }
        voiceHandles.put(spec.id, handle);
        return handle;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        // Laut neutts.h müssen Stimmen immer vor dem Modell geschlossen werden.
        for (Long handle : voiceHandles.values()) {
            if (handle != null && handle != 0L) {
                NeuTtsNative.nativeCloseVoice(handle);
            }
        }
        voiceHandles.clear();
        if (modelHandle != 0L) {
            NeuTtsNative.nativeCloseModel(modelHandle);
            modelHandle = 0L;
        }
    }
}
