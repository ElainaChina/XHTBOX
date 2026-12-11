// 小海兔本地模型引擎 JNI 契约实现。
//
// 设计目标：只暴露“加载 / 模板 / 生成 / 取消 / 释放”五个动作，
// 句柄封装模型与上下文；生成在调用线程同步执行，逐 token 通过 ByteArray
// 回调给 Kotlin（避免 JNI 修改版 UTF-8 截断多字节/emoji）。
#include <jni.h>

#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define LOG_TAG "SoraLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    int n_ctx = 4096;
    std::mutex mutex;
    std::atomic<bool> cancel{false};
};

thread_local std::string g_last_error;

std::string jstring_to_utf8(JNIEnv * env, jstring value) {
    if (value == nullptr) return {};
    const jsize len = env->GetStringLength(value);
    const jchar * chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string out;
    out.reserve(static_cast<size_t>(len) * 3);
    for (jsize i = 0; i < len; ++i) {
        uint32_t cp = chars[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < len) {
            const uint32_t low = chars[i + 1];
            if (low >= 0xDC00 && low <= 0xDFFF) {
                cp = 0x10000 + ((cp - 0xD800) << 10) + (low - 0xDC00);
                ++i;
            }
        }
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }
    env->ReleaseStringChars(value, chars);
    return out;
}

void log_callback(ggml_log_level level, const char * text, void *) {
    if (text == nullptr) return;
    if (level == GGML_LOG_LEVEL_ERROR) {
        __android_log_write(ANDROID_LOG_ERROR, LOG_TAG, text);
    } else if (level == GGML_LOG_LEVEL_WARN) {
        __android_log_write(ANDROID_LOG_WARN, LOG_TAG, text);
    } else {
        __android_log_write(ANDROID_LOG_DEBUG, LOG_TAG, text);
    }
}

bool ensure_backend() {
    static std::once_flag once;
    std::call_once(once, [] {
        llama_log_set(log_callback, nullptr);
        llama_backend_init();
    });
    return true;
}

std::vector<llama_token> tokenize(const llama_vocab * vocab, const std::string & text, bool add_special) {
    const int32_t needed = -llama_tokenize(vocab, text.data(), static_cast<int32_t>(text.size()),
                                           nullptr, 0, add_special, true);
    if (needed <= 0) return {};
    std::vector<llama_token> tokens(static_cast<size_t>(needed));
    const int32_t written = llama_tokenize(vocab, text.data(), static_cast<int32_t>(text.size()),
                                           tokens.data(), needed, add_special, true);
    if (written < 0) return {};
    tokens.resize(static_cast<size_t>(written));
    return tokens;
}

std::string token_piece(const llama_vocab * vocab, llama_token token) {
    char buf[256];
    int32_t n = llama_token_to_piece(vocab, token, buf, sizeof(buf), 0, false);
    if (n >= 0) return std::string(buf, static_cast<size_t>(n));
    std::string out(static_cast<size_t>(-n), '\0');
    n = llama_token_to_piece(vocab, token, out.data(), static_cast<int32_t>(out.size()), 0, false);
    if (n < 0) return {};
    out.resize(static_cast<size_t>(n));
    return out;
}

} // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM *, void *) {
    ensure_backend();
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jstring JNICALL
Java_io_github_sadami3066_sora_localmodel_LlamaNative_nativeBackendInfo(JNIEnv * env, jobject) {
    return env->NewStringUTF("llama.cpp v1.1.1 (CPU, arm64-v8a)");
}

extern "C" JNIEXPORT jstring JNICALL
Java_io_github_sadami3066_sora_localmodel_LlamaNative_nativeLastError(JNIEnv * env, jobject) {
    return env->NewStringUTF(g_last_error.c_str());
}

extern "C" JNIEXPORT jlong JNICALL
Java_io_github_sadami3066_sora_localmodel_LlamaNative_nativeLoadModel(
        JNIEnv * env, jobject, jstring jpath, jint n_ctx, jint n_threads) {
    ensure_backend();
    g_last_error.clear();
    const std::string path = jstring_to_utf8(env, jpath);
    if (path.empty()) {
        g_last_error = "模型路径为空";
        return 0;
    }
    auto * engine = new Engine();
    engine->n_ctx = std::max(512, static_cast<int>(n_ctx));

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;
    engine->model = llama_model_load_from_file(path.c_str(), mparams);
    if (engine->model == nullptr) {
        g_last_error = "模型加载失败：" + path;
        delete engine;
        return 0;
    }
    engine->vocab = llama_model_get_vocab(engine->model);

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(engine->n_ctx);
    cparams.n_batch = static_cast<uint32_t>(std::min(engine->n_ctx, 512));
    cparams.n_threads = std::max(1, static_cast<int>(n_threads));
    cparams.n_threads_batch = cparams.n_threads;
    engine->ctx = llama_init_from_model(engine->model, cparams);
    if (engine->ctx == nullptr) {
        g_last_error = "上下文初始化失败（内存不足或参数不支持）";
        llama_model_free(engine->model);
        delete engine;
        return 0;
    }
    LOGI("model loaded: %s n_ctx=%d threads=%d", path.c_str(), engine->n_ctx, cparams.n_threads);
    return reinterpret_cast<jlong>(engine);
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_sadami3066_sora_localmodel_LlamaNative_nativeFreeModel(JNIEnv *, jobject, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine == nullptr) return;
    // 先置取消位，避免生成线程长时间持锁导致释放被阻塞。
    engine->cancel.store(true);
    {
        std::lock_guard<std::mutex> lock(engine->mutex);
        if (engine->ctx != nullptr) llama_free(engine->ctx);
        if (engine->model != nullptr) llama_model_free(engine->model);
        engine->ctx = nullptr;
        engine->model = nullptr;
    }
    delete engine;
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_sadami3066_sora_localmodel_LlamaNative_nativeCancel(JNIEnv *, jobject, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine != nullptr) engine->cancel.store(true);
}

extern "C" JNIEXPORT jstring JNICALL
Java_io_github_sadami3066_sora_localmodel_LlamaNative_nativeApplyChatTemplate(
        JNIEnv * env, jobject, jlong handle, jobjectArray roles, jobjectArray contents,
        jboolean add_assistant, jboolean thinking) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    g_last_error.clear();
    if (engine == nullptr || engine->model == nullptr) {
        g_last_error = "引擎未加载";
        return env->NewStringUTF("");
    }
    const jsize count = roles == nullptr ? 0 : env->GetArrayLength(roles);
    std::vector<std::string> role_store(static_cast<size_t>(count));
    std::vector<std::string> content_store(static_cast<size_t>(count));
    std::vector<llama_chat_message> messages(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto jrole = static_cast<jstring>(env->GetObjectArrayElement(roles, i));
        auto jcontent = static_cast<jstring>(env->GetObjectArrayElement(contents, i));
        role_store[i] = jstring_to_utf8(env, jrole);
        content_store[i] = jstring_to_utf8(env, jcontent);
        messages[i] = {role_store[i].c_str(), content_store[i].c_str()};
        env->DeleteLocalRef(jrole);
        env->DeleteLocalRef(jcontent);
    }
    const char * model_tmpl = llama_model_chat_template(engine->model, nullptr);
    std::string chosen = model_tmpl != nullptr ? std::string(model_tmpl) : std::string("chatml");
    int32_t needed = llama_chat_apply_template(chosen.c_str(), messages.data(), messages.size(),
                                               add_assistant == JNI_TRUE, nullptr, 0);
    if (needed < 0) {
        g_last_error = "模型聊天模板不受支持，已回退 ChatML";
        chosen = "chatml";
        needed = llama_chat_apply_template(chosen.c_str(), messages.data(), messages.size(),
                                           add_assistant == JNI_TRUE, nullptr, 0);
        if (needed < 0) {
            g_last_error = "聊天模板应用失败";
            return env->NewStringUTF("");
        }
    }
    std::string out(static_cast<size_t>(needed), '\0');
    llama_chat_apply_template(chosen.c_str(), messages.data(), messages.size(),
                              add_assistant == JNI_TRUE, out.data(), static_cast<int32_t>(out.size()));

    // 思考开关真正生效的位置（参照 IRIDIS engine::format_prompt）：
    // llama_chat_apply_template 不跑 jinja、也不传 enable_thinking，光在消息里写 /no_think
    // 对 Qwen3 这类模板无效——模型照旧先输出一大段思考，max_tokens 被吃光，
    // 客户端看到的就是「一直停在正在深度思考」。这里直接改提示词结尾：
    //   · 关闭思考：预填一个空的思考块，模型必须接着写正文；
    //   · 打开思考：模板带 enable_thinking 的小模型默认不思考，补一个  thinking 开头。
    const bool assistant_tail =
            out.size() >= 10 && out.compare(out.size() - 10, 10, "assistant\n") == 0;
    const bool template_thinks = chosen.find(" thinking") != std::string::npos;
    const bool template_has_switch = chosen.find("enable_thinking") != std::string::npos;
    if (assistant_tail && template_thinks) {
        if (thinking != JNI_TRUE) {
            out += " thinking\n\n\n\n";
        } else if (template_has_switch) {
            out += " thinking\n";
        }
    }
    return env->NewStringUTF(out.c_str());
}

// 返回：0 正常完成，1 失败，2 已取消。
extern "C" JNIEXPORT jint JNICALL
Java_io_github_sadami3066_sora_localmodel_LlamaNative_nativeGenerate(
        JNIEnv * env, jobject, jlong handle, jstring jprompt, jint max_tokens,
        jfloat temperature, jfloat top_p, jint top_k, jint seed, jobject sink) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    g_last_error.clear();
    if (engine == nullptr || engine->ctx == nullptr || engine->model == nullptr) {
        g_last_error = "引擎未加载";
        return 1;
    }
    const std::string prompt = jstring_to_utf8(env, jprompt);
    if (prompt.empty()) {
        g_last_error = "提示词为空";
        return 1;
    }
    jclass sink_class = env->GetObjectClass(sink);
    jmethodID on_token = env->GetMethodID(sink_class, "onToken", "([B)V");
    if (on_token == nullptr) {
        g_last_error = "TokenSink.onToken([B)V 不存在";
        return 1;
    }

    std::lock_guard<std::mutex> lock(engine->mutex);
    engine->cancel.store(false);
    llama_memory_clear(llama_get_memory(engine->ctx), true);

    std::vector<llama_token> tokens = tokenize(engine->vocab, prompt, true);
    if (tokens.empty()) {
        g_last_error = "提示词分词为空";
        return 1;
    }
    const size_t reserve = static_cast<size_t>(std::max(32, static_cast<int>(max_tokens)));
    const size_t ctx_limit = static_cast<size_t>(engine->n_ctx);
    const size_t keep = ctx_limit > reserve + 8 ? ctx_limit - reserve - 8 : ctx_limit / 2;
    if (tokens.size() > keep) {
        tokens.erase(tokens.begin(), tokens.end() - static_cast<long>(keep));
    }

    // 分片喂入提示词：llama_decode 内部有硬断言 n_tokens <= n_batch（n_batch 此处取
    // min(n_ctx, 512)），一次性喂入超过 512 token 的 prompt 会让原生层 GGML_ASSERT
    // 直接 abort，表现为聊天一发送就闪退（ApplicationExitInfo: CRASH_NATIVE）。
    // 试运行输入短，永远碰不到这个边界，所以只有对话框会崩。
    const int32_t batch_cap = static_cast<int32_t>(
        std::max<uint32_t>(1, llama_n_batch(engine->ctx)));
    int32_t prompt_status = 0;
    for (size_t offset = 0; offset < tokens.size();
         offset += static_cast<size_t>(batch_cap)) {
        if (engine->cancel.load()) {
            prompt_status = 2;
            break;
        }
        const size_t remain = tokens.size() - offset;
        const int32_t n = static_cast<int32_t>(
            std::min<size_t>(static_cast<size_t>(batch_cap), remain));
        llama_batch batch = llama_batch_init(n, 0, 1);
        for (int32_t i = 0; i < n; ++i) {
            const size_t index = offset + static_cast<size_t>(i);
            batch.token[i] = tokens[index];
            batch.pos[i] = static_cast<llama_pos>(index);
            batch.n_seq_id[i] = 1;
            batch.seq_id[i][0] = 0;
            batch.logits[i] = (index + 1 == tokens.size()) ? 1 : 0;
        }
        batch.n_tokens = n;
        const int32_t decoded = llama_decode(engine->ctx, batch);
        llama_batch_free(batch);
        if (decoded != 0) {
            g_last_error = "提示词解码失败（上下文长度不足或模型不兼容）";
            prompt_status = 1;
            break;
        }
    }
    if (prompt_status != 0) {
        return prompt_status;
    }

    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    sparams.no_perf = true;
    llama_sampler * sampler = llama_sampler_chain_init(sparams);
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(sampler, llama_sampler_init_top_k(std::max(1, static_cast<int>(top_k))));
        llama_sampler_chain_add(sampler, llama_sampler_init_top_p(top_p, 1));
        llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(sampler, llama_sampler_init_dist(static_cast<uint32_t>(seed)));
    }

    int status = 0;
    for (int produced = 0; produced < max_tokens; ++produced) {
        if (engine->cancel.load()) {
            status = 2;
            break;
        }
        const llama_token id = llama_sampler_sample(sampler, engine->ctx, -1);
        if (llama_vocab_is_eog(engine->vocab, id)) break;
        llama_sampler_accept(sampler, id);

        const std::string piece = token_piece(engine->vocab, id);
        if (!piece.empty()) {
            jbyteArray bytes = env->NewByteArray(static_cast<jsize>(piece.size()));
            env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(piece.size()),
                                    reinterpret_cast<const jbyte *>(piece.data()));
            env->CallVoidMethod(sink, on_token, bytes);
            env->DeleteLocalRef(bytes);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                g_last_error = "token 回调异常";
                status = 1;
                break;
            }
        }
        llama_batch next = llama_batch_get_one(const_cast<llama_token *>(&id), 1);
        if (llama_decode(engine->ctx, next) != 0) {
            g_last_error = "生成解码失败";
            status = 1;
            break;
        }
    }
    llama_sampler_free(sampler);
    return status;
}
