#include <jni.h>
#include <android/log.h>

#include "llama.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#define LL_TAG "VP2Llama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LL_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LL_TAG, __VA_ARGS__)

namespace {

std::mutex gMutex;
std::atomic<bool> gCancel{false};
std::atomic<bool> gBackendInited{false};

llama_model* gModel = nullptr;
llama_context* gCtx = nullptr;
std::string gLoadedPath;
std::string gModelDesc;
int32_t gThreads = 4;
std::vector<llama_token> gLastTokens;

bool abortCallback(void* /*data*/) {
    return gCancel.load(std::memory_order_relaxed);
}

std::string jstringToUtf8(JNIEnv* env, jstring jstr) {
    if (!jstr) return "";
    jsize len = env->GetStringLength(jstr);
    if (len == 0) return "";
    const jchar* chars = env->GetStringChars(jstr, nullptr);
    if (!chars) return "";

    std::string out;
    out.reserve(static_cast<size_t>(len) * 2);
    for (jsize i = 0; i < len; ++i) {
        uint32_t w1 = chars[i];
        if (w1 >= 0xD800 && w1 <= 0xDBFF && i + 1 < len) {
            uint32_t w2 = chars[i + 1];
            if (w2 >= 0xDC00 && w2 <= 0xDFFF) {
                uint32_t cp = 0x10000 + (((w1 - 0xD800) << 10) | (w2 - 0xDC00));
                out.push_back(static_cast<char>(0xF0 | ((cp >> 18) & 0x07)));
                out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
                out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
                out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
                ++i;
                continue;
            }
        }
        if (w1 < 0x80) {
            out.push_back(static_cast<char>(w1));
        } else if (w1 < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (w1 >> 6)));
            out.push_back(static_cast<char>(0x80 | (w1 & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xE0 | (w1 >> 12)));
            out.push_back(static_cast<char>(0x80 | ((w1 >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (w1 & 0x3F)));
        }
    }
    env->ReleaseStringChars(jstr, chars);
    return out;
}

jstring utf8ToJstring(JNIEnv* env, const std::string& utf8) {
    if (utf8.empty()) return env->NewStringUTF("");
    std::vector<jchar> u16;
    u16.reserve(utf8.size());
    const auto* p = reinterpret_cast<const uint8_t*>(utf8.data());
    size_t n = utf8.size();
    size_t i = 0;
    while (i < n) {
        uint32_t cp = 0;
        uint8_t b = p[i];
        if (b < 0x80) {
            cp = b;
            i += 1;
        } else if ((b & 0xE0) == 0xC0 && i + 1 < n) {
            cp = ((b & 0x1F) << 6) | (p[i + 1] & 0x3F);
            i += 2;
        } else if ((b & 0xF0) == 0xE0 && i + 2 < n) {
            cp = ((b & 0x0F) << 12) | ((p[i + 1] & 0x3F) << 6) | (p[i + 2] & 0x3F);
            i += 3;
        } else if ((b & 0xF8) == 0xF0 && i + 3 < n) {
            cp = ((b & 0x07) << 18) | ((p[i + 1] & 0x3F) << 12) |
                 ((p[i + 2] & 0x3F) << 6) | (p[i + 3] & 0x3F);
            i += 4;
        } else {
            cp = '?';
            i += 1;
        }
        if (cp <= 0xFFFF) {
            u16.push_back(static_cast<jchar>(cp));
        } else {
            uint32_t v = cp - 0x10000;
            u16.push_back(static_cast<jchar>(0xD800 + (v >> 10)));
            u16.push_back(static_cast<jchar>(0xDC00 + (v & 0x3FF)));
        }
    }
    return env->NewString(u16.data(), static_cast<jsize>(u16.size()));
}

void unloadLocked() {
    if (gCtx) {
        llama_free(gCtx);
        gCtx = nullptr;
    }
    if (gModel) {
        llama_model_free(gModel);
        gModel = nullptr;
    }
    gLoadedPath.clear();
    gModelDesc.clear();
    gLastTokens.clear();
}

std::string formatChatPrompt(
    const llama_model* model,
    const std::string& systemPrompt,
    const std::string& userPrompt
) {
    const char* tmpl = llama_model_chat_template(model, nullptr);
    std::vector<llama_chat_message> msgs;
    if (!systemPrompt.empty()) {
        msgs.push_back({"system", systemPrompt.c_str()});
    }
    msgs.push_back({"user", userPrompt.c_str()});

    std::string formatted;
    if (tmpl && tmpl[0] != '\0') {
        std::vector<char> buf(systemPrompt.size() + userPrompt.size() + 1024);
        int32_t len = llama_chat_apply_template(
            tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int32_t>(buf.size())
        );
        if (len > static_cast<int32_t>(buf.size())) {
            buf.resize(static_cast<size_t>(len) + 16);
            len = llama_chat_apply_template(
                tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int32_t>(buf.size())
            );
        }
        if (len > 0) {
            formatted.assign(buf.data(), static_cast<size_t>(len));
        }
    }

    if (formatted.empty()) {
        // Fallback ChatML template
        if (!systemPrompt.empty()) {
            formatted += "<|im_start|>system\n" + systemPrompt + "<|im_end|>\n";
        }
        formatted += "<|im_start|>user\n" + userPrompt + "<|im_end|>\n<|im_start|>assistant\n";
    }

    // Force Qwen3 non-thinking mode by prefilling empty think block so token 1 is Vietnamese prose
    bool isNoThink = (systemPrompt.find("/no_think") != std::string::npos) ||
                     (userPrompt.find("/no_think") != std::string::npos) ||
                     (gModelDesc.find("qwen3") != std::string::npos) ||
                     (gModelDesc.find("Qwen3") != std::string::npos);
    if (isNoThink && formatted.find("<think>") == std::string::npos) {
        formatted += "<think>\n\n</think>\n";
    }
    return formatted;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeLoadModel(
    JNIEnv* env, jobject /*thiz*/,
    jstring modelPath, jint nCtx, jint nThreads
) {
    std::string path = jstringToUtf8(env, modelPath);
    if (path.empty()) return JNI_FALSE;

    std::lock_guard<std::mutex> lock(gMutex);
    if (gModel && gCtx && gLoadedPath == path) {
        gThreads = std::max(1, std::min(8, static_cast<int>(nThreads)));
        int32_t batchThreads = std::min(8, std::max(gThreads, gThreads + 2));
        llama_set_n_threads(gCtx, gThreads, batchThreads);
        return JNI_TRUE;
    }

    unloadLocked();
    if (!gBackendInited.exchange(true)) {
        llama_backend_init();
    }

    auto t0 = std::chrono::steady_clock::now();
    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;
    mparams.load_mode = LLAMA_LOAD_MODE_MMAP;

    LOGI("Loading model: %s", path.c_str());
    gModel = llama_model_load_from_file(path.c_str(), mparams);
    if (!gModel) {
        LOGE("llama_model_load_from_file failed for %s", path.c_str());
        return JNI_FALSE;
    }

    gThreads = std::max(1, std::min(8, static_cast<int>(nThreads)));
    int32_t batchThreads = std::min(8, std::max(gThreads, gThreads + 2));
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(std::max(512, std::min(4096, static_cast<int>(nCtx))));
    cparams.n_batch = 512;
    cparams.n_threads = gThreads;
    cparams.n_threads_batch = batchThreads;
    cparams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
    cparams.type_k = GGML_TYPE_Q8_0;
    cparams.type_v = GGML_TYPE_Q8_0;
    cparams.no_perf = true;
    cparams.abort_callback = abortCallback;
    cparams.abort_callback_data = nullptr;

    gCtx = llama_init_from_model(gModel, cparams);
    if (!gCtx) {
        LOGE("llama_init_from_model failed");
        unloadLocked();
        return JNI_FALSE;
    }

    char descBuf[256] = {0};
    llama_model_desc(gModel, descBuf, sizeof(descBuf));
    gModelDesc = descBuf;
    gLoadedPath = path;

    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0).count();
    LOGI("LOADED desc='%s' nCtx=%u threads=%d loadMs=%lld",
         gModelDesc.c_str(), cparams.n_ctx, gThreads, static_cast<long long>(ms));
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeUnloadModel(
    JNIEnv* /*env*/, jobject /*thiz*/
) {
    gCancel.store(true, std::memory_order_relaxed);
    std::lock_guard<std::mutex> lock(gMutex);
    unloadLocked();
    gCancel.store(false, std::memory_order_relaxed);
    LOGI("UNLOADED model");
}

JNIEXPORT jboolean JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeIsLoaded(
    JNIEnv* /*env*/, jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gMutex);
    return (gModel != nullptr && gCtx != nullptr) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeGetModelDesc(
    JNIEnv* env, jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gMutex);
    return utf8ToJstring(env, gModelDesc);
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeGetLoadedPath(
    JNIEnv* env, jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gMutex);
    return utf8ToJstring(env, gLoadedPath);
}

JNIEXPORT void JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeRequestCancel(
    JNIEnv* /*env*/, jobject /*thiz*/
) {
    gCancel.store(true, std::memory_order_relaxed);
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeGenerateChat(
    JNIEnv* env, jobject /*thiz*/,
    jstring systemPrompt, jstring userPrompt,
    jint maxTokens, jfloat temperature
) {
    std::string sysStr = jstringToUtf8(env, systemPrompt);
    std::string usrStr = jstringToUtf8(env, userPrompt);

    std::lock_guard<std::mutex> lock(gMutex);
    if (!gModel || !gCtx) {
        return env->NewStringUTF("");
    }
    gCancel.store(false, std::memory_order_relaxed);

    auto t0 = std::chrono::steady_clock::now();
    const llama_vocab* vocab = llama_model_get_vocab(gModel);
    std::string prompt = formatChatPrompt(gModel, sysStr, usrStr);

    int32_t maxPromptTokens = 1024;
    std::vector<llama_token> tokens(static_cast<size_t>(prompt.size()) + 16);
    int32_t nTokens = llama_tokenize(
        vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
        tokens.data(), static_cast<int32_t>(tokens.size()),
        true, true
    );
    if (nTokens < 0) {
        tokens.resize(static_cast<size_t>(-nTokens) + 8);
        nTokens = llama_tokenize(
            vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            tokens.data(), static_cast<int32_t>(tokens.size()),
            true, true
        );
    }
    if (nTokens <= 0) {
        LOGE("llama_tokenize failed");
        return env->NewStringUTF("");
    }
    if (nTokens > maxPromptTokens) nTokens = maxPromptTokens;
    tokens.resize(static_cast<size_t>(nTokens));

    // Reuse matching KV-cache prefix across consecutive paragraphs
    llama_memory_t mem = llama_get_memory(gCtx);
    int32_t commonPrefix = 0;
    int32_t maxPrefix = static_cast<int32_t>(std::min(gLastTokens.size(), tokens.size()));
    while (commonPrefix < maxPrefix &&
           commonPrefix < nTokens - 1 &&
           gLastTokens[static_cast<size_t>(commonPrefix)] == tokens[static_cast<size_t>(commonPrefix)]) {
        commonPrefix++;
    }
    if (commonPrefix > 0) {
        if (!llama_memory_seq_rm(mem, 0, commonPrefix, -1)) {
            llama_memory_clear(mem, false);
            commonPrefix = 0;
        }
    } else {
        llama_memory_clear(mem, false);
    }

    const int32_t limit = std::max(32, std::min(1024, static_cast<int>(maxTokens)));
    LOGI("GEN_START promptTok=%d reusedTok=%d maxTok=%d threads=%d temp=%.2f",
         nTokens, commonPrefix, limit, gThreads, temperature);

    const int32_t nBatch = 512;
    for (int32_t pos = commonPrefix; pos < nTokens; pos += nBatch) {
        if (gCancel.load(std::memory_order_relaxed)) {
            gLastTokens.clear();
            llama_memory_clear(mem, false);
            return env->NewStringUTF("");
        }
        int32_t cur = std::min(nBatch, nTokens - pos);
        llama_batch batch = llama_batch_get_one(tokens.data() + pos, cur);
        if (llama_decode(gCtx, batch) != 0) {
            LOGE("llama_decode prompt failed at pos=%d", pos);
            gLastTokens.clear();
            llama_memory_clear(mem, false);
            return env->NewStringUTF("");
        }
    }
    gLastTokens = tokens;
    auto tPrompt = std::chrono::steady_clock::now();
    auto promptMs = std::chrono::duration_cast<std::chrono::milliseconds>(tPrompt - t0).count();
    LOGI("PROMPT_DONE promptTok=%d reusedTok=%d ms=%lld",
         nTokens, commonPrefix, static_cast<long long>(promptMs));

    auto sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(
        llama_vocab_n_tokens(vocab), 64, 1.05f, 0.0f, 0.0f
    ));
    if (temperature <= 0.01f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.85f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(42));
    }

    std::string output;
    output.reserve(static_cast<size_t>(maxTokens) * 4);
    int32_t genCount = 0;
    char pieceBuf[128];

    for (int32_t i = 0; i < limit; ++i) {
        if (gCancel.load(std::memory_order_relaxed)) break;
        llama_token tok = llama_sampler_sample(smpl, gCtx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;

        int32_t pLen = llama_token_to_piece(vocab, tok, pieceBuf, sizeof(pieceBuf), 0, false);
        if (pLen > 0) {
            output.append(pieceBuf, static_cast<size_t>(pLen));
        }

        genCount++;
        llama_batch nextBatch = llama_batch_get_one(&tok, 1);
        if (llama_decode(gCtx, nextBatch) != 0) break;
    }

    llama_sampler_free(smpl);

    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0).count();
    double tps = ms > 0 ? (genCount * 1000.0 / static_cast<double>(ms)) : 0.0;
    std::string preview = output.substr(0, std::min<size_t>(output.size(), 140));
    for (char& ch : preview) {
        if (ch == '\n' || ch == '\r') ch = ' ';
    }
    LOGI("GEN promptTok=%d reusedTok=%d genTok=%d ms=%lld tokPerSec=%.2f cancelled=%d out='%s'",
         nTokens, commonPrefix, genCount, static_cast<long long>(ms), tps,
         gCancel.load(std::memory_order_relaxed) ? 1 : 0, preview.c_str());

    return utf8ToJstring(env, output);
}

} // extern "C"
