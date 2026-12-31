#include <jni.h>
#include <algorithm>
#include <memory>
#include <string>
#include <vector>
#include "llama.h"

namespace {
constexpr int context_size = 4608;
constexpr int batch_size = 32;
constexpr int max_output = 512;

// A single Kotlin mutex owns the handle. Return to Kotlin after each small
// prefill batch or generated token so a cancelled flow stops before teardown.
struct Session {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    llama_batch_ext *batch = nullptr;
    llama_sampler *sampler = nullptr;
    std::vector<llama_token> input;
    int position = 0;

    ~Session() {
        if (sampler) llama_sampler_free(sampler);
        if (batch) llama_batch_ext_free(batch);
        if (ctx) llama_free(ctx);
        if (model) llama_model_free(model);
    }

    bool decode(const llama_token *tokens, int count) {
        llama_batch_ext_clear(batch);
        for (int i = 0; i < count; ++i) {
            const int idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
            const llama_pos pos = position + i;
            if (idx < 0 || !llama_batch_ext_set_pos(batch, idx, &pos)) return false;
        }
        if (!llama_batch_ext_set_output_logits(batch, count - 1, true) ||
            llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) return false;
        position += count;
        return true;
    }
};

void quiet(ggml_log_level, const char *, void *) {}
} // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM *, void *) {
    llama_log_set(quiet, nullptr);
    llama_backend_init();
    return JNI_VERSION_1_6;
}

#define JNI_METHOD(name) Java_org_apagar_shared_data_service_LlamaNative_##name

extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(open)(JNIEnv *env, jobject, jstring path, jint threads) try {
    auto s = std::make_unique<Session>();
    auto params = llama_model_default_params();
    params.n_gpu_layers = 0;
    const char *file = env->GetStringUTFChars(path, nullptr);
    if (!file) return 0;
    s->model = llama_model_load_from_file(file, params);
    env->ReleaseStringUTFChars(path, file);
    if (!s->model) return 0;
    auto config = llama_context_default_params();
    config.n_ctx = context_size;
    config.n_batch = config.n_ubatch = batch_size;
    config.n_threads = config.n_threads_batch = threads;
    s->ctx = llama_init_from_model(s->model, config);
    if (!s->ctx) return 0;
    s->batch = llama_batch_ext_init(s->ctx);
    s->sampler = llama_sampler_init_greedy();
    if (!s->batch || !s->sampler) return 0;
    return reinterpret_cast<jlong>(s.release());
} catch (...) { return 0; }

extern "C" JNIEXPORT void JNICALL JNI_METHOD(close)(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<Session *>(handle);
}

// Only template fragments (even indices) may introduce control tokens.
extern "C" JNIEXPORT jint JNICALL JNI_METHOD(start)(JNIEnv *env, jobject, jlong handle, jobjectArray parts) try {
    auto &s = *reinterpret_cast<Session *>(handle);
    llama_memory_clear(llama_get_memory(s.ctx), true);
    llama_sampler_reset(s.sampler);
    s.position = 0;
    s.input.resize(context_size - max_output);
    int offset = 0;
    const auto vocab = llama_model_get_vocab(s.model);
    for (int i = 0; i < env->GetArrayLength(parts); ++i) {
        auto part = static_cast<jbyteArray>(env->GetObjectArrayElement(parts, i));
        if (!part) return 0;
        std::string bytes(env->GetArrayLength(part), '\0');
        env->GetByteArrayRegion(part, 0, bytes.size(), reinterpret_cast<jbyte *>(bytes.data()));
        env->DeleteLocalRef(part);
        if (env->ExceptionCheck()) return 0;
        const int n = llama_tokenize(vocab, bytes.data(), bytes.size(), s.input.data() + offset,
                                     s.input.size() - offset, i == 0, i % 2 == 0);
        if (n < 0) return -1;
        offset += n;
    }
    s.input.resize(offset);
    return offset;
} catch (...) { return 0; }

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(prefill)(JNIEnv *, jobject, jlong handle) try {
    auto &s = *reinterpret_cast<Session *>(handle);
    const int n = std::min(batch_size, static_cast<int>(s.input.size()) - s.position);
    if (n <= 0 || !s.decode(s.input.data() + s.position, n)) return -1;
    return s.position;
} catch (...) { return -1; }

// UTF-8 characters can span tokens. The caller assembles bytes before decoding.
extern "C" JNIEXPORT jbyteArray JNICALL JNI_METHOD(next)(JNIEnv *env, jobject, jlong handle) try {
    auto &s = *reinterpret_cast<Session *>(handle);
    const auto vocab = llama_model_get_vocab(s.model);
    const auto token = llama_sampler_sample(s.sampler, s.ctx, -1);
    if (llama_vocab_is_eog(vocab, token)) return env->NewByteArray(0);
    char buf[4096];
    const int n = llama_token_to_piece(vocab, token, buf, sizeof(buf), 0, true);
    if (n <= 0 || !s.decode(&token, 1)) return nullptr;
    jbyteArray result = env->NewByteArray(n);
    if (result) env->SetByteArrayRegion(result, 0, n, reinterpret_cast<jbyte *>(buf));
    return result;
} catch (...) { return nullptr; }
