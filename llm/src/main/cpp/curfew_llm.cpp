#include <jni.h>

#include <android/log.h>

#include <algorithm>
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

extern "C" JNIEXPORT jstring JNICALL
Java_studio_hypertext_curfew_llm_LlamaModel_nativeComplete(
    JNIEnv *env, jobject, jlong handle, jstring prompt, jstring grammar, jint max_tokens) {
    auto *session = reinterpret_cast<Session *>(handle);
    std::lock_guard<std::mutex> guard(session->lock);
    const llama_vocab *vocab = llama_model_get_vocab(session->model);
    const std::string text = chat_prompt(session->model, utf8(env, prompt));

    const int32_t needed = -llama_tokenize(vocab, text.c_str(), text.size(), nullptr, 0, true, true);
    if (needed <= 0 || needed + max_tokens > kContextTokens) {
        LOGW("prompt of %d tokens does not fit", needed);
        return nullptr;
    }
    std::vector<llama_token> tokens(needed);
    llama_tokenize(vocab, text.c_str(), text.size(), tokens.data(), needed, true, true);

    llama_memory_clear(llama_get_memory(session->context), true);
    llama_sampler *sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler *rules = llama_sampler_init_grammar(vocab, utf8(env, grammar).c_str(), "root");
    if (rules == nullptr) {
        llama_sampler_free(sampler);
        LOGW("grammar did not parse");
        return nullptr;
    }
    llama_sampler_chain_add(sampler, rules);
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());

    llama_batch_ext *batch = llama_batch_ext_init(session->context);
    set_tokens(batch, tokens.data(), needed, 0);
    llama_pos position = needed;
    std::string answer;
    bool failed = false;
    for (int i = 0; i < max_tokens; ++i) {
        if (llama_process(session->context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            failed = true;
            break;
        }
        const llama_token next = llama_sampler_sample(sampler, session->context, -1);
        if (llama_vocab_is_eog(vocab, next)) break;
        char piece[64];
        const int32_t length = llama_token_to_piece(vocab, next, piece, sizeof(piece), 0, false);
        if (length > 0) answer.append(piece, length);
        set_tokens(batch, &next, 1, position++);
    }
    llama_batch_ext_free(batch);
    llama_sampler_free(sampler);
    if (failed) return nullptr;
    return env->NewStringUTF(answer.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_studio_hypertext_curfew_llm_LlamaModel_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto *session = reinterpret_cast<Session *>(handle);
    llama_free(session->context);
    llama_model_free(session->model);
    delete session;
}
