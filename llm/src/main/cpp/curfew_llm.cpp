#include <jni.h>

#include <android/log.h>

#include <algorithm>
#include <cmath>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"

#define LOG_TAG "CurfewLlm"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int kContextTokens = 1024;
constexpr int kMaxThreads = 4;

struct Session {
    llama_model *model = nullptr;
    llama_context *context = nullptr;
    std::mutex lock;
};

std::string utf8(JNIEnv *env, jstring value) {
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

std::string chat_prompt(const llama_model *model, const std::string &user) {
    const char *tmpl = llama_model_chat_template(model, nullptr);
    if (tmpl == nullptr) return user;
    llama_chat_message message{"user", user.c_str()};
    std::vector<char> buffer(user.size() * 2 + 256);
    int32_t length = llama_chat_apply_template(tmpl, &message, 1, true, buffer.data(), buffer.size());
    if (length > static_cast<int32_t>(buffer.size())) {
        buffer.resize(length);
        length = llama_chat_apply_template(tmpl, &message, 1, true, buffer.data(), buffer.size());
    }
    return length < 0 ? user : std::string(buffer.data(), length);
}

void set_tokens(llama_batch_ext *batch, const llama_token *tokens, int32_t count, llama_pos first) {
    llama_batch_ext_clear(batch);
    for (int32_t i = 0; i < count; ++i) {
        const int32_t index = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos position = first + i;
        llama_batch_ext_set_pos(batch, index, &position);
    }
    llama_batch_ext_set_output_logits(batch, count - 1, true);
}

}  // namespace

extern "C" JNIEXPORT void JNICALL
Java_studio_hypertext_curfew_llm_LlamaRuntime_nativeInit(JNIEnv *env, jobject, jstring library_dir) {
    ggml_backend_load_all_from_path(utf8(env, library_dir).c_str());
    llama_backend_init();
}

extern "C" JNIEXPORT jlong JNICALL
Java_studio_hypertext_curfew_llm_LlamaModel_nativeLoad(JNIEnv *env, jobject, jstring path) {
    llama_model_params model_params = llama_model_default_params();
    llama_model *model = llama_model_load_from_file(utf8(env, path).c_str(), model_params);
    if (model == nullptr) return 0;

    llama_context_params context_params = llama_context_default_params();
    context_params.n_ctx = kContextTokens;
    context_params.n_batch = kContextTokens;
    const int threads = std::clamp(static_cast<int>(std::thread::hardware_concurrency()) - 2, 1, kMaxThreads);
    context_params.n_threads = threads;
    context_params.n_threads_batch = threads;
    llama_context *context = llama_init_from_model(model, context_params);
    if (context == nullptr) {
        llama_model_free(model);
        return 0;
    }
    auto *session = new Session();
    session->model = model;
    session->context = context;
    return reinterpret_cast<jlong>(session);
}

// Runs the prompt once and compares the logits of the first token of [first] and [second] at
// the start of the model's answer. Returns the probability of [first] between the two, or -1.
extern "C" JNIEXPORT jfloat JNICALL
Java_studio_hypertext_curfew_llm_LlamaModel_nativeScore(
    JNIEnv *env, jobject, jlong handle, jstring prompt, jstring first, jstring second) {
    auto *session = reinterpret_cast<Session *>(handle);
    std::lock_guard<std::mutex> guard(session->lock);
    const llama_vocab *vocab = llama_model_get_vocab(session->model);
    const std::string text = chat_prompt(session->model, utf8(env, prompt));

    const int32_t needed = -llama_tokenize(vocab, text.c_str(), text.size(), nullptr, 0, true, true);
    if (needed <= 0 || needed > kContextTokens) {
        LOGW("prompt of %d tokens does not fit", needed);
        return -1.0f;
    }
    std::vector<llama_token> tokens(needed);
    llama_tokenize(vocab, text.c_str(), text.size(), tokens.data(), needed, true, true);

    const auto first_token = [&](const std::string &word) {
        llama_token token = LLAMA_TOKEN_NULL;
        llama_tokenize(vocab, word.c_str(), word.size(), &token, 1, false, false);
        return token;
    };
    const llama_token yes = first_token(utf8(env, first));
    const llama_token no = first_token(utf8(env, second));
    if (yes == LLAMA_TOKEN_NULL || no == LLAMA_TOKEN_NULL || yes == no) return -1.0f;

    llama_memory_clear(llama_get_memory(session->context), true);
    llama_batch_ext *batch = llama_batch_ext_init(session->context);
    set_tokens(batch, tokens.data(), needed, 0);
    const int32_t status = llama_process(session->context, LLAMA_PROCESS_TYPE_DECODE, batch);
    llama_batch_ext_free(batch);
    if (status != 0) return -1.0f;

    const float *logits = llama_get_logits_ith(session->context, -1);
    const double top = std::max(logits[yes], logits[no]);
    const double a = std::exp(logits[yes] - top);
    const double b = std::exp(logits[no] - top);
    return static_cast<jfloat>(a / (a + b));
}

extern "C" JNIEXPORT void JNICALL
Java_studio_hypertext_curfew_llm_LlamaModel_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto *session = reinterpret_cast<Session *>(handle);
    llama_free(session->context);
    llama_model_free(session->model);
    delete session;
}
