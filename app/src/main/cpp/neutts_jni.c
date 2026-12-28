#include <jni.h>
#include <math.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "neutts.h"

#define STREAM_BUF_SAMPLES 4096

typedef struct {
    JNIEnv *env;
    jobject callback;
    jmethodID on_chunk_method;
    jshortArray java_buf;
    jshort c_buf[STREAM_BUF_SAMPLES];
    int cancelled;
} stream_ctx;

static void throw_state(JNIEnv *env, const char *fallback) {
    if ((*env)->ExceptionCheck(env)) return;
    const char *err = neutts_last_error();
    const char *msg = (err != NULL && err[0] != '\0') ? err : fallback;
    jclass ex = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (ex != NULL) {
        (*env)->ThrowNew(env, ex, msg);
        (*env)->DeleteLocalRef(env, ex);
    }
}

static int on_audio_chunk(const float *samples, size_t n_samples, void *user) {
    stream_ctx *ctx = (stream_ctx *)user;
    if (ctx == NULL || samples == NULL || ctx->cancelled || (*ctx->env)->ExceptionCheck(ctx->env)) {
        return 0;
    }
    size_t offset = 0;
    while (offset < n_samples) {
        size_t chunk = n_samples - offset;
        if (chunk > STREAM_BUF_SAMPLES) chunk = STREAM_BUF_SAMPLES;
        for (size_t i = 0; i < chunk; i++) {
            float v = samples[offset + i];
            if (isnan(v)) v = 0.0f;
            else if (v > 1.0f) v = 1.0f;
            else if (v < -1.0f) v = -1.0f;
            int scaled = (int)lrintf(v * 32767.0f);
            if (scaled > 32767) scaled = 32767;
            else if (scaled < -32768) scaled = -32768;
            ctx->c_buf[i] = (jshort)scaled;
        }
        (*ctx->env)->SetShortArrayRegion(ctx->env, ctx->java_buf, 0, (jsize)chunk, ctx->c_buf);
        jboolean keep_going = (*ctx->env)->CallBooleanMethod(
                ctx->env, ctx->callback, ctx->on_chunk_method, ctx->java_buf, (jint)chunk);
        if ((*ctx->env)->ExceptionCheck(ctx->env) || keep_going == JNI_FALSE) {
            ctx->cancelled = 1;
            return 0;
        }
        offset += chunk;
    }
    return 1;
}

JNIEXPORT jlong JNICALL
Java_de_stegmann_kameravorleser_NeuTtsNative_nativeOpenModel(
        JNIEnv *env, jclass clazz, jstring jBackbone, jstring jDecoder, jstring jDataDir, jint threads) {
    (void)clazz;
    if (jBackbone == NULL || jDecoder == NULL || jDataDir == NULL) {
        throw_state(env, "NeuTTS-Modellpfade fehlen");
        return 0;
    }
    const char *backbone = (*env)->GetStringUTFChars(env, jBackbone, NULL);
    const char *decoder = (*env)->GetStringUTFChars(env, jDecoder, NULL);
    const char *data_dir = (*env)->GetStringUTFChars(env, jDataDir, NULL);
    if (backbone == NULL || decoder == NULL || data_dir == NULL) {
        if (backbone) (*env)->ReleaseStringUTFChars(env, jBackbone, backbone);
        if (decoder) (*env)->ReleaseStringUTFChars(env, jDecoder, decoder);
        if (data_dir) (*env)->ReleaseStringUTFChars(env, jDataDir, data_dir);
        return 0;
    }

    setenv("NEUTTS_TELEMETRY", "0", 1);

    neutts_options opts = neutts_options_default();
    opts.n_threads = (int)threads;
    opts.data_dir = data_dir;
    opts.neural_engine = NEUTTS_NEURAL_ENGINE_OFF;
    opts.telemetry = 0;

    neutts_model *model = NULL;
    neutts_status st = neutts_model_open(backbone, decoder, &opts, &model);

    (*env)->ReleaseStringUTFChars(env, jBackbone, backbone);
    (*env)->ReleaseStringUTFChars(env, jDecoder, decoder);
    (*env)->ReleaseStringUTFChars(env, jDataDir, data_dir);

    if (st != NEUTTS_OK || model == NULL) {
        if (model != NULL) neutts_model_close(model);
        throw_state(env, "NeuTTS-Modell konnte nicht geöffnet werden");
        return 0;
    }
    return (jlong)(intptr_t)model;
}

JNIEXPORT void JNICALL
Java_de_stegmann_kameravorleser_NeuTtsNative_nativeCloseModel(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    if (handle != 0) {
        neutts_model_close((neutts_model *)(intptr_t)handle);
    }
}

JNIEXPORT jlong JNICALL
Java_de_stegmann_kameravorleser_NeuTtsNative_nativeOpenVoice(
        JNIEnv *env, jclass clazz, jlong modelHandle, jstring jVoicePath, jstring jTranscript, jstring jLanguage) {
    (void)clazz;
    if (modelHandle == 0 || jVoicePath == NULL || jTranscript == NULL || jLanguage == NULL) {
        throw_state(env, "NeuTTS-Stimmenparameter fehlen");
        return 0;
    }
    const char *voice_path = (*env)->GetStringUTFChars(env, jVoicePath, NULL);
    const char *transcript = (*env)->GetStringUTFChars(env, jTranscript, NULL);
    const char *language = (*env)->GetStringUTFChars(env, jLanguage, NULL);
    if (voice_path == NULL || transcript == NULL || language == NULL) {
        if (voice_path) (*env)->ReleaseStringUTFChars(env, jVoicePath, voice_path);
        if (transcript) (*env)->ReleaseStringUTFChars(env, jTranscript, transcript);
        if (language) (*env)->ReleaseStringUTFChars(env, jLanguage, language);
        return 0;
    }

    neutts_voice *voice = NULL;
    neutts_status st = neutts_voice_open(
            (neutts_model *)(intptr_t)modelHandle, voice_path, transcript, language, &voice);

    (*env)->ReleaseStringUTFChars(env, jVoicePath, voice_path);
    (*env)->ReleaseStringUTFChars(env, jTranscript, transcript);
    (*env)->ReleaseStringUTFChars(env, jLanguage, language);

    if (st != NEUTTS_OK || voice == NULL) {
        if (voice != NULL) neutts_voice_close(voice);
        throw_state(env, "NeuTTS-Stimme konnte nicht geladen werden");
        return 0;
    }
    return (jlong)(intptr_t)voice;
}

JNIEXPORT void JNICALL
Java_de_stegmann_kameravorleser_NeuTtsNative_nativeCloseVoice(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    if (handle != 0) {
        neutts_voice_close((neutts_voice *)(intptr_t)handle);
    }
}

JNIEXPORT jint JNICALL
Java_de_stegmann_kameravorleser_NeuTtsNative_nativeSynthesizeStream(
        JNIEnv *env, jclass clazz, jlong modelHandle, jlong voiceHandle,
        jstring jText, jstring jLanguage, jlong seed, jobject callback) {
    (void)clazz;
    if (modelHandle == 0 || voiceHandle == 0 || jText == NULL || jLanguage == NULL || callback == NULL) {
        throw_state(env, "NeuTTS-Syntheseparameter fehlen");
        return (jint)NEUTTS_ERR_INVALID_ARG;
    }

    jclass cbClass = (*env)->GetObjectClass(env, callback);
    jmethodID onChunk = cbClass != NULL
            ? (*env)->GetMethodID(env, cbClass, "onChunk", "([SI)Z")
            : NULL;
    if (cbClass != NULL) (*env)->DeleteLocalRef(env, cbClass);
    if (onChunk == NULL) {
        throw_state(env, "NeuTTS-Callback-Methode fehlt");
        return (jint)NEUTTS_ERR_INVALID_ARG;
    }

    jshortArray javaBuf = (*env)->NewShortArray(env, STREAM_BUF_SAMPLES);
    if (javaBuf == NULL) {
        return (jint)NEUTTS_ERR_OUT_OF_MEMORY;
    }

    const char *text = (*env)->GetStringUTFChars(env, jText, NULL);
    const char *language = (*env)->GetStringUTFChars(env, jLanguage, NULL);
    if (text == NULL || language == NULL) {
        if (text) (*env)->ReleaseStringUTFChars(env, jText, text);
        if (language) (*env)->ReleaseStringUTFChars(env, jLanguage, language);
        (*env)->DeleteLocalRef(env, javaBuf);
        return (jint)NEUTTS_ERR_OUT_OF_MEMORY;
    }

    stream_ctx ctx;
    memset(&ctx, 0, sizeof(ctx));
    ctx.env = env;
    ctx.callback = callback;
    ctx.on_chunk_method = onChunk;
    ctx.java_buf = javaBuf;

    neutts_status st = neutts_synthesize_stream(
            (neutts_model *)(intptr_t)modelHandle,
            (const neutts_voice *)(intptr_t)voiceHandle,
            text,
            language,
            (uint64_t)seed,
            on_audio_chunk,
            &ctx,
            NULL);

    (*env)->ReleaseStringUTFChars(env, jText, text);
    (*env)->ReleaseStringUTFChars(env, jLanguage, language);
    (*env)->DeleteLocalRef(env, javaBuf);

    if (st != NEUTTS_OK && !ctx.cancelled && !(*env)->ExceptionCheck(env)) {
        throw_state(env, "NeuTTS-Synthese fehlgeschlagen");
    }
    return (jint)st;
}

JNIEXPORT jstring JNICALL
Java_de_stegmann_kameravorleser_NeuTtsNative_nativeVersion(JNIEnv *env, jclass clazz) {
    (void)clazz;
    const char *v = neutts_version();
    return (*env)->NewStringUTF(env, v != NULL ? v : "unknown");
}
