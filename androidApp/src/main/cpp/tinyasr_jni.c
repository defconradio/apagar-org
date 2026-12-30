#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"
#include "tinylid.h"

#define JNI(name) Java_org_apagar_shared_data_service_TinyNative_##name

typedef struct {
    tinyasr_models *models;
    tinyasr_session *session;
} Recording;

JNIEXPORT jstring JNICALL JNI(detect)(JNIEnv *env, jobject self, jbyteArray model, jbyteArray vad,
                                      jfloatArray pcm, jint count, jboolean final) {
    if (count < 1 || count > (*env)->GetArrayLength(env, pcm)) return NULL;
    jbyte *data = (*env)->GetByteArrayElements(env, model, NULL);
    if (!data) return NULL;
    TinylidModel *lid = tinylid_load((uint8_t *)data, (*env)->GetArrayLength(env, model));
    (*env)->ReleaseByteArrayElements(env, model, data, JNI_ABORT);
    if (!lid) return NULL;
    jstring result = NULL;
    jbyte *v = (*env)->GetByteArrayElements(env, vad, NULL);
    if (!v) goto end;
    int status = tinylid_set_vad(lid, (uint8_t *)v, (*env)->GetArrayLength(env, vad));
    (*env)->ReleaseByteArrayElements(env, vad, v, JNI_ABORT);
    if (status != 0) goto end;
    jfloat *audio = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!audio) goto end;
    char lang[32];
    float probability = 0;
    status = tinylid_detect(lid, audio, count, "es,en", lang, sizeof lang, &probability);
    (*env)->ReleaseFloatArrayElements(env, pcm, audio, JNI_ABORT);
    if (status >= 0) {
        int selected = status == 1 && (final || count >= 48000 || probability >= 0.7f);
        result = (*env)->NewStringUTF(env, selected ? lang : "");
    }
end:
    tinylid_free(lid);
    return result;
}

JNIEXPORT jlong JNICALL JNI(open)(JNIEnv *env, jobject self, jstring path, jstring vad, jboolean english) {
    const char *weights = (*env)->GetStringUTFChars(env, path, NULL);
    if (!weights) return 0;
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    tinyasr_models *models = v ? tinyasr_load_file(weights, v, NULL, 0) : NULL;
    if (v) (*env)->ReleaseStringUTFChars(env, vad, v);
    (*env)->ReleaseStringUTFChars(env, path, weights);
    if (!models) return 0;
    Recording *r = calloc(1, sizeof *r);
    if (r) {
        r->models = models;
        r->session = tinyasr_session_new(models, english ? "en" : "es", NULL, 4, 0, NULL, 0);
        if (r->session) return (jlong)(intptr_t)r;
        free(r);
    }
    tinyasr_free(models);
    return 0;
}

// Copy the UTF-8 events before the next call invalidates the session's buffer.
JNIEXPORT jbyteArray JNICALL JNI(push)(JNIEnv *env, jobject self, jlong handle, jfloatArray pcm, jint count) {
    Recording *r = (Recording *)(intptr_t)handle;
    const char *json;
    if (!r) return NULL;
    if (pcm) {
        if (count < 1 || count > (*env)->GetArrayLength(env, pcm)) return NULL;
        jfloat *audio = (*env)->GetFloatArrayElements(env, pcm, NULL);
        if (!audio) return NULL;
        json = tinyasr_session_push(r->session, audio, count);
        (*env)->ReleaseFloatArrayElements(env, pcm, audio, JNI_ABORT);
    } else {
        json = tinyasr_session_finish(r->session);
    }
    if (!json) return NULL;
    jsize len = (jsize)strlen(json);
    jbyteArray bytes = (*env)->NewByteArray(env, len);
    if (bytes) (*env)->SetByteArrayRegion(env, bytes, 0, len, (const jbyte *)json);
    return bytes;
}

JNIEXPORT void JNICALL JNI(close)(JNIEnv *env, jobject self, jlong handle) {
    Recording *r = (Recording *)(intptr_t)handle;
    if (!r) return;
    tinyasr_session_free(r->session);
    tinyasr_free(r->models);
    free(r);
}
