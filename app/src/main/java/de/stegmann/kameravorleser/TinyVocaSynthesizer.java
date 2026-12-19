package de.stegmann.kameravorleser;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Lokaler ONNX-Synthesizer für Kartoffel-TinyVoca-v0.4 (24 kHz Mono-PCM, 73 deutsche Stimmen).
 * Reines Java + ONNX Runtime ohne Android-Abhängigkeiten — vollständig per JVM-Tests verifizierbar.
 */
final class TinyVocaSynthesizer implements Closeable {
    static final int SAMPLE_RATE = 24000;
    private static final int HIDDEN_DIM = 320;
    private static final int MEL_BINS = 80;
    private static final int MAX_TOKENS = 500;
    private static final int MAX_FRAMES = 2800;
    private static final int INTER_SENTENCE_SILENCE_SAMPLES = SAMPLE_RATE * 12 / 100; // 120 ms
    private static final int FADE_SAMPLES = SAMPLE_RATE * 2 / 1000; // 2 ms Anti-Click-Fade
    private static final int STREAM_CHUNK_SAMPLES = 2400; // 100 ms pro Write-Block
    private static final float TARGET_PEAK = 0.92f;
    private static final long FLOW_SEED = 1234L;

    private final OrtEnvironment env;
    private final OrtSession encoderSession;
    private final OrtSession decoderSession;
    private final OrtSession vocoderSession;
    private final TinyVocaOnnxG2p onnxG2p;
    private final TinyVocaPhonemizer phonemizer;
    private boolean closed;

    TinyVocaSynthesizer(File modelDir) throws IOException {
        if (modelDir == null || !modelDir.isDirectory()) {
            throw new IOException("TinyVoca-Modellordner nicht gefunden");
        }
        File dizioneDir = new File(modelDir, "dizione");
        File encoderFile = new File(modelDir, "encoder.onnx");
        File decoderFile = new File(modelDir, "decoder.onnx");
        File vocoderFile = new File(modelDir, "vocoder.onnx");
        File g2pFile = new File(modelDir, "g2p.onnx");
        File g2pJson = new File(dizioneDir, "g2p.json");
        File lexiconFile = new File(modelDir, "lexicon.dlex");

        OrtEnvironment resolvedEnv;
        try {
            resolvedEnv = OrtEnvironment.getEnvironment();
        } catch (LinkageError | RuntimeException error) {
            // Fehlende oder inkompatible ONNX-Runtime darf nicht als Error entkommen.
            throw new IOException("TinyVoca ONNX Runtime nicht verfügbar", error);
        }
        this.env = resolvedEnv;
        OrtSession enc = null;
        OrtSession dec = null;
        OrtSession voc = null;
        TinyVocaOnnxG2p g2p = null;
        TinyVocaPhonemizer ph = null;
        try {
            int cores = Runtime.getRuntime().availableProcessors();
            int threads = Math.max(2, Math.min(4, cores / 2));
            try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
                opts.setIntraOpNumThreads(threads);
                opts.setInterOpNumThreads(1);
                opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
                enc = env.createSession(encoderFile.getAbsolutePath(), opts);
                dec = env.createSession(decoderFile.getAbsolutePath(), opts);
                voc = env.createSession(vocoderFile.getAbsolutePath(), opts);
            }
            g2p = new TinyVocaOnnxG2p(env, g2pFile, g2pJson);
            ph = new TinyVocaPhonemizer(dizioneDir, lexiconFile, g2p);
            this.encoderSession = enc;
            this.decoderSession = dec;
            this.vocoderSession = voc;
            this.onnxG2p = g2p;
            this.phonemizer = ph;
        } catch (OrtException | IOException | RuntimeException error) {
            closeQuietly(ph);
            closeQuietly(g2p);
            closeQuietly(voc);
            closeQuietly(dec);
            closeQuietly(enc);
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException("TinyVoca ONNX-Sessions konnten nicht geladen werden", error);
        }
    }

    /**
     * Synthetisiert Text satzweise und streamt 24-kHz-PCM16-Blöcke direkt in {@code sink}.
     * Gibt {@code true} zurück, wenn mindestens ein Audioblock erzeugt wurde.
     */
    synchronized boolean synthesizeToSink(String text, String voiceName, float speed,
                                          PcmSpeechStream.Sink sink, BooleanSupplier cancelled)
            throws IOException {
        if (closed) throw new IOException("TinyVoca-Synthesizer ist bereits geschlossen");
        CloudFallback.check(cancelled);
        List<String> clauses = TinyVocaSentenceSplitter.split(text);
        if (clauses.isEmpty()) return false;

        int speakerId = TinyVocaVoiceCatalog.speakerIndex(voiceName);
        float clampedSpeed = Float.isFinite(speed) ? Math.max(0.75f, Math.min(1.75f, speed)) : 1.0f;
        boolean emittedAny = false;
        short[] silence = null;
        int clauseIndex = 0;

        for (String clause : clauses) {
            CloudFallback.check(cancelled);
            TinyVocaSymbols.Phonemized phonemized;
            try {
                phonemized = phonemizer.phonemize(clause);
            } catch (TinyVocaSymbols.NothingToPronounceException nothingToSay) {
                continue;
            }
            short[] pcm = synthesizePhonemes(phonemized, speakerId, clampedSpeed, FLOW_SEED + clauseIndex++, cancelled);
            if (pcm.length == 0) continue;
            if (emittedAny) {
                if (silence == null) silence = new short[INTER_SENTENCE_SILENCE_SAMPLES];
                sink.write(silence, silence.length);
            }
            streamChunks(pcm, sink, cancelled);
            emittedAny = true;
        }
        return emittedAny;
    }

    /** Bequeme Hilfsmethode für JVM-Tests: gibt die komplette 24-kHz-PCM16-Wellenform zurück. */
    synchronized short[] synthesizeToPcm(String text, String voiceName, float speed) throws IOException {
        final short[][] buffers = new short[16][];
        final int[] counts = new int[16];
        final int[] size = {0};
        final int[] totalSamples = {0};
        synthesizeToSink(text, voiceName, speed, (samples, count) -> {
            if (size[0] == buffers.length) {
                // Einfach dynamisch kopieren falls mehr als 16 Blöcke anfallen
                short[] merged = new short[totalSamples[0] + count];
                int offset = 0;
                for (int i = 0; i < size[0]; i++) {
                    System.arraycopy(buffers[i], 0, merged, offset, counts[i]);
                    offset += counts[i];
                    buffers[i] = null;
                }
                System.arraycopy(samples, 0, merged, offset, count);
                buffers[0] = merged;
                counts[0] = merged.length;
                size[0] = 1;
                totalSamples[0] = merged.length;
                return;
            }
            buffers[size[0]] = Arrays.copyOf(samples, count);
            counts[size[0]] = count;
            size[0]++;
            totalSamples[0] += count;
        }, () -> false);

        short[] out = new short[totalSamples[0]];
        int offset = 0;
        for (int i = 0; i < size[0]; i++) {
            System.arraycopy(buffers[i], 0, out, offset, counts[i]);
            offset += counts[i];
        }
        return out;
    }

    private short[] synthesizePhonemes(TinyVocaSymbols.Phonemized ph, int speakerId, float speed,
                                       long flowSeed, BooleanSupplier cancelled) throws IOException {
        CloudFallback.check(cancelled);
        int len = Math.min(ph.ids.length, MAX_TOKENS);
        if (len <= 0) return new short[0];

        long[] tokensArr = len == ph.ids.length ? ph.ids : Arrays.copyOf(ph.ids, len);
        long[] stressArr = len == ph.stress.length ? ph.stress : Arrays.copyOf(ph.stress, len);

        float[] hFlat;
        float[] styleFlat;
        long[] durArr;

        try (OnnxTensor tokT = OnnxTensor.createTensor(env, LongBuffer.wrap(tokensArr), new long[]{1, len});
             OnnxTensor strT = OnnxTensor.createTensor(env, LongBuffer.wrap(stressArr), new long[]{1, len});
             OnnxTensor spkT = OnnxTensor.createTensor(env, LongBuffer.wrap(new long[]{speakerId}), new long[]{1});
             OnnxTensor spdT = OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[]{speed}), new long[]{1})) {
            Map<String, OnnxTensor> encInputs = new HashMap<>(4);
            encInputs.put("tokens", tokT);
            encInputs.put("stress", strT);
            encInputs.put("speaker_id", spkT);
            encInputs.put("speed_scale", spdT);

            try (OrtSession.Result encOut = encoderSession.run(encInputs)) {
                hFlat = flattenFloatTensor((OnnxTensor) encOut.get(0));
                styleFlat = flattenFloatTensor((OnnxTensor) encOut.get(1));
                durArr = flattenLongTensor((OnnxTensor) encOut.get(2));
            }
        } catch (OrtException error) {
            throw new IOException("TinyVoca Encoder fehlgeschlagen", error);
        }

        CloudFallback.check(cancelled);
        LengthRegulated lr = lengthRegulate(hFlat, len, durArr);
        if (lr.frameCount <= 0) return new short[0];

        float[] noiseFlat = generateGaussianNoise(lr.frameCount * MEL_BINS, flowSeed);
        float[] melFlat;
        float[] f0Flat;
        float[] uvFlat;

        try (OnnxTensor frT = OnnxTensor.createTensor(env, FloatBuffer.wrap(lr.fr),
                new long[]{1, lr.frameCount, HIDDEN_DIM});
             OnnxTensor posT = OnnxTensor.createTensor(env, FloatBuffer.wrap(lr.posFeats),
                     new long[]{1, lr.frameCount, 4});
             OnnxTensor stT = OnnxTensor.createTensor(env, FloatBuffer.wrap(styleFlat),
                     new long[]{1, HIDDEN_DIM});
             OnnxTensor nT = OnnxTensor.createTensor(env, FloatBuffer.wrap(noiseFlat),
                     new long[]{1, lr.frameCount, MEL_BINS})) {
            Map<String, OnnxTensor> decInputs = new HashMap<>(4);
            decInputs.put("fr", frT);
            decInputs.put("pos_feats", posT);
            decInputs.put("style", stT);
            decInputs.put("noise", nT);

            try (OrtSession.Result decOut = decoderSession.run(decInputs)) {
                melFlat = flattenFloatTensor((OnnxTensor) decOut.get(0));
                f0Flat = flattenFloatTensor((OnnxTensor) decOut.get(1));
                uvFlat = flattenFloatTensor((OnnxTensor) decOut.get(2));
            }
        } catch (OrtException error) {
            throw new IOException("TinyVoca Decoder fehlgeschlagen", error);
        }

        CloudFallback.check(cancelled);
        float[] wave;
        try (OnnxTensor melT = OnnxTensor.createTensor(env, FloatBuffer.wrap(melFlat),
                new long[]{1, lr.frameCount, MEL_BINS});
             OnnxTensor f0T = OnnxTensor.createTensor(env, FloatBuffer.wrap(f0Flat),
                     new long[]{1, lr.frameCount});
             OnnxTensor uvT = OnnxTensor.createTensor(env, FloatBuffer.wrap(uvFlat),
                     new long[]{1, lr.frameCount})) {
            Map<String, OnnxTensor> vocInputs = new HashMap<>(3);
            vocInputs.put("mel", melT);
            vocInputs.put("f0", f0T);
            vocInputs.put("uv", uvT);

            try (OrtSession.Result vocOut = vocoderSession.run(vocInputs)) {
                wave = flattenFloatTensor((OnnxTensor) vocOut.get(0));
            }
        } catch (OrtException error) {
            throw new IOException("TinyVoca Vocoder fehlgeschlagen", error);
        }

        return floatWaveToPcm16(wave);
    }

    /** Exakter Port der Length-Regulation aus kartoffel_tinyvoca_v4.py. */
    static LengthRegulated lengthRegulate(float[] hFlat, int tokenCount, long[] durArr) {
        int count = Math.min(tokenCount, durArr.length);
        int totalFrames = 0;
        int[] clampedDur = new int[count];
        for (int i = 0; i < count; i++) {
            int d = (int) Math.max(0L, Math.min(durArr[i], MAX_FRAMES));
            if (totalFrames + d > MAX_FRAMES) {
                d = Math.max(0, MAX_FRAMES - totalFrames);
            }
            clampedDur[i] = d;
            totalFrames += d;
        }
        if (totalFrames == 0) {
            if (count == 0) return new LengthRegulated(new float[0], new float[0], 0);
            clampedDur[0] = 1;
            totalFrames = 1;
        }

        float[] fr = new float[totalFrames * HIDDEN_DIM];
        float[] pos = new float[totalFrames * 4];
        int frame = 0;
        for (int i = 0; i < count; i++) {
            int d = clampedDur[i];
            if (d <= 0) continue;
            int srcOffset = i * HIDDEN_DIM;
            float invD = 1.0f / (float) d;
            float logDur = (float) (Math.log1p((double) d) / 4.0);
            for (int k = 0; k < d; k++) {
                System.arraycopy(hFlat, srcOffset, fr, frame * HIDDEN_DIM, HIDDEN_DIM);
                float rel = k * invD;
                int p = frame * 4;
                pos[p] = rel;
                pos[p + 1] = 1.0f - rel;
                pos[p + 2] = (float) Math.sin(Math.PI * rel);
                pos[p + 3] = logDur;
                frame++;
            }
        }
        return new LengthRegulated(fr, pos, totalFrames);
    }

    static float[] generateGaussianNoise(int length, long seed) {
        Random rng = new Random(seed);
        float[] noise = new float[length];
        for (int i = 0; i < length; i++) {
            noise[i] = (float) rng.nextGaussian();
        }
        return noise;
    }

    static short[] floatWaveToPcm16(float[] wave) {
        if (wave == null || wave.length == 0) return new short[0];
        float peak = 0f;
        for (float v : wave) {
            if (!Float.isFinite(v)) continue;
            float abs = Math.abs(v);
            if (abs > peak) peak = abs;
        }
        float scale = peak > 1e-6f ? (TARGET_PEAK / peak) : 1.0f;
        short[] pcm = new short[wave.length];
        int fade = Math.min(FADE_SAMPLES, wave.length / 4);
        for (int i = 0; i < wave.length; i++) {
            float sample = Float.isFinite(wave[i]) ? wave[i] * scale : 0f;
            if (fade > 0) {
                if (i < fade) sample *= (float) i / (float) fade;
                else if (i >= wave.length - fade) sample *= (float) (wave.length - 1 - i) / (float) fade;
            }
            int scaled = Math.round(sample * 32767f);
            if (scaled > Short.MAX_VALUE) scaled = Short.MAX_VALUE;
            else if (scaled < Short.MIN_VALUE) scaled = Short.MIN_VALUE;
            pcm[i] = (short) scaled;
        }
        return pcm;
    }

    private static void streamChunks(short[] pcm, PcmSpeechStream.Sink sink, BooleanSupplier cancelled)
            throws IOException {
        short[] chunk = new short[Math.min(STREAM_CHUNK_SAMPLES, pcm.length)];
        int offset = 0;
        while (offset < pcm.length) {
            CloudFallback.check(cancelled);
            int n = Math.min(chunk.length, pcm.length - offset);
            System.arraycopy(pcm, offset, chunk, 0, n);
            sink.write(chunk, n);
            offset += n;
        }
    }

    private static float[] flattenFloatTensor(OnnxTensor tensor) {
        FloatBuffer buf = tensor.getFloatBuffer();
        float[] out = new float[buf.remaining()];
        buf.get(out);
        return out;
    }

    private static long[] flattenLongTensor(OnnxTensor tensor) {
        LongBuffer buf = tensor.getLongBuffer();
        long[] out = new long[buf.remaining()];
        buf.get(out);
        return out;
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        closeQuietly(phonemizer);
        closeQuietly(onnxG2p);
        closeQuietly(vocoderSession);
        closeQuietly(decoderSession);
        closeQuietly(encoderSession);
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (Exception ignored) {
            // Aufräumen beim Beenden darf keine Ausnahme weiterreichen.
        }
    }

    static final class LengthRegulated {
        final float[] fr;
        final float[] posFeats;
        final int frameCount;

        LengthRegulated(float[] fr, float[] posFeats, int frameCount) {
            this.fr = fr;
            this.posFeats = posFeats;
            this.frameCount = frameCount;
        }
    }
}
