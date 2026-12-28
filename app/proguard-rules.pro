# Keine zusätzlichen Regeln für Version 1 nötig.

# JNI-Einstiegspunkte und Streaming-Callback für NeuTTS Mini 1 bei künftiger R8-Aktivierung schützen.
-keepclasseswithmembernames class de.stegmann.kameravorleser.NeuTtsNative {
    native <methods>;
}
-keep interface de.stegmann.kameravorleser.NeuTtsNative$AudioChunkCallback {
    boolean onChunk(short[], int);
}
