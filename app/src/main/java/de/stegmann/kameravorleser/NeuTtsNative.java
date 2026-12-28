package de.stegmann.kameravorleser;

/**
 * JNI-Brücke zur nativen NeuTTS-Mini-1-Bibliothek (libneutts_jni.so -> libneutts.so).
 */
final class NeuTtsNative {
    interface AudioChunkCallback {
        /**
         * Wird für jeden erzeugten 24-kHz-PCM16-Block auf dem Synthese-Thread aufgerufen.
         * @return {@code true} zum Fortfahren, {@code false} zum sofortigen Abbruch.
         */
        boolean onChunk(short[] pcm, int count);
    }

    private static volatile boolean loaded;
    private static volatile UnsatisfiedLinkError loadError;

    private NeuTtsNative() {}

    static synchronized void ensureLoaded() {
        if (loaded) return;
        if (loadError != null) throw loadError;
        try {
            System.loadLibrary("neutts_jni");
            loaded = true;
        } catch (UnsatisfiedLinkError error) {
            loadError = error;
            throw error;
        }
    }

    static native long nativeOpenModel(String backbonePath, String decoderPath, String dataDir, int threads);

    static native void nativeCloseModel(long modelHandle);

    static native long nativeOpenVoice(long modelHandle, String voicePath, String transcript, String language);

    static native void nativeCloseVoice(long voiceHandle);

    static native int nativeSynthesizeStream(
            long modelHandle, long voiceHandle, String text, String language, long seed, AudioChunkCallback callback);

    static native String nativeVersion();
}
