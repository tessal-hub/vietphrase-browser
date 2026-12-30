#include <jni.h>
#include <android/log.h>

#include "llama.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#define LL_TAG "VP2Llama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LL_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LL_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LL_TAG, __VA_ARGS__)

namespace {

std::mutex gMutex;
std::atomic<bool> gCancel{false};
std::atomic<bool> gBackendInited{false};
std::atomic<int64_t> gDeadlineMs{0};

llama_model* gModel = nullptr;
llama_context* gCtx = nullptr;
std::string gLoadedPath;
std::string gModelDesc;
int32_t gThreads = 4;
std::vector<llama_token> gLastTokens;

struct LastGenStats {
    int32_t promptTokens = 0;
    int32_t reusedTokens = 0;
    int32_t genTokens = 0;
    int64_t promptMs = 0;
    int64_t totalMs = 0;
    std::string stopReason;
};
LastGenStats gLastStats;

int64_t nowSteadyMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()
    ).count();
}

bool abortCallback(void* /*data*/) {
    if (gCancel.load(std::memory_order_relaxed)) return true;
    int64_t dl = gDeadlineMs.load(std::memory_order_relaxed);
    if (dl > 0 && nowSteadyMs() >= dl) return true;
    return false;
}

struct ScopedDeadline {
    explicit ScopedDeadline(int64_t deadlineMs) {
        gDeadlineMs.store(deadlineMs, std::memory_order_relaxed);
    }
    ~ScopedDeadline() {
        gDeadlineMs.store(0, std::memory_order_relaxed);
    }
};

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
    gLastStats = LastGenStats{};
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

bool isSpecialStopPiece(const std::string& piece) {
    static const char* kSpecialStops[] = {
        "<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|end|>",
        "</s>", "<|im_start|>", "<|assistant|>", "<|user|>", "<|eos|>"
    };
    for (const char* s : kSpecialStops) {
        if (piece.find(s) != std::string::npos) return true;
    }
    return false;
}

// Returns truncation position if a stop sequence is hit, or std::string::npos otherwise.
size_t findStopStringPos(const std::string& output) {
    static const char* kHardStops[] = {
        "<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|end|>",
        "</s>", "<|im_start|>", "<|assistant|>", "<|user|>"
    };
    for (const char* s : kHardStops) {
        size_t pos = output.find(s);
        if (pos != std::string::npos) return pos;
    }

    // Find first non-whitespace byte so leading newlines never truncate valid prose
    size_t firstContent = output.find_first_not_of(" \t\r\n");
    if (firstContent == std::string::npos) return std::string::npos;

    size_t contentLen = output.size() - firstContent;
    if (contentLen < 4) return std::string::npos;

    // Double newline after content signals end of paragraph (prevents extra invented paragraphs/notes)
    size_t dblNl = output.find("\n\n", firstContent);
    if (dblNl != std::string::npos) return dblNl;

    size_t crlfDbl = output.find("\r\n\r\n", firstContent);
    if (crlfDbl != std::string::npos) return crlfDbl;

    // Explicit line-start echo / commentary markers
    static const char* kLineStops[] = {
        "\n中文", "\n原文", "\n注：", "\n注:", "\n解释", "\n说明",
        "\nNote:", "\nLưu ý:", "\nGiải thích:", "\nTranslation:", "\nBản dịch:"
    };
    for (const char* s : kLineStops) {
        size_t pos = output.find(s, firstContent);
        if (pos != std::string::npos) return pos;
    }

    if (contentLen >= 16) {
        static const char* kInlineStops[] = {
            "中文：", "中文:", "原文：", "原文:"
        };
        for (const char* s : kInlineStops) {
            size_t pos = output.find(s, firstContent + 8);
            if (pos != std::string::npos) return pos;
        }
    }

    return std::string::npos;
}

// Detects repeating n-gram token loops (period 1..16).
// Returns number of trailing repeated tokens to trim (> 0 means loop detected).
size_t detectRepetitionTrimCount(const std::vector<llama_token>& genTokens) {
    const size_t n = genTokens.size();
    if (n < 6) return 0;

    // Period 1: same token repeated 6 times in a row
    {
        bool match = true;
        llama_token last = genTokens[n - 1];
        for (size_t k = 2; k <= 6; ++k) {
            if (genTokens[n - k] != last) {
                match = false;
                break;
            }
        }
        if (match) return 5;
    }

    // Period 2..4: repeated 4 consecutive times
    for (size_t p = 2; p <= 4; ++p) {
        if (n < p * 4) continue;
        bool match = true;
        for (size_t i = 0; i < p * 3; ++i) {
            if (genTokens[n - 1 - i] != genTokens[n - 1 - i - p]) {
                match = false;
                break;
            }
        }
        if (match) return p * 3;
    }

    // Period 5..16: repeated 3 consecutive times
    for (size_t p = 5; p <= 16; ++p) {
        if (n < p * 3) continue;
        bool match = true;
        for (size_t i = 0; i < p * 2; ++i) {
            if (genTokens[n - 1 - i] != genTokens[n - 1 - i - p]) {
                match = false;
                break;
            }
        }
        if (match) return p * 2;
    }

    return 0;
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
        gThreads = std::max(1, std::min(6, static_cast<int>(nThreads)));
        int32_t batchThreads = std::min(6, std::max(gThreads, 4));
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

    gThreads = std::max(1, std::min(6, static_cast<int>(nThreads)));
    int32_t batchThreads = std::min(6, std::max(gThreads, 4));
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
    LOGI("LOADED desc='%s' nCtx=%u threads=%d batchThreads=%d loadMs=%lld",
         gModelDesc.c_str(), cparams.n_ctx, gThreads, batchThreads, static_cast<long long>(ms));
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

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_LocalLlamaEngine_nativeGetLastStats(
    JNIEnv* env, jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gMutex);
    std::string packed = std::to_string(gLastStats.promptTokens) + "|" +
                         std::to_string(gLastStats.reusedTokens) + "|" +
                         std::to_string(gLastStats.genTokens) + "|" +
                         std::to_string(gLastStats.promptMs) + "|" +
                         std::to_string(gLastStats.totalMs) + "|" +
                         gLastStats.stopReason;
    return utf8ToJstring(env, packed);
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
    jint maxTokens, jfloat temperature, jint timeoutMs
) {
    std::string sysStr = jstringToUtf8(env, systemPrompt);
    std::string usrStr = jstringToUtf8(env, userPrompt);

    std::lock_guard<std::mutex> lock(gMutex);
    gLastStats = LastGenStats{};
    if (!gModel || !gCtx) {
        gLastStats.stopReason = "not_loaded";
        return env->NewStringUTF("");
    }
    gCancel.store(false, std::memory_order_relaxed);

    const int64_t startMs = nowSteadyMs();
    const int64_t budgetMs = std::max<int64_t>(3000, std::min<int64_t>(60000, static_cast<int64_t>(timeoutMs)));
    const int64_t deadlineMs = startMs + budgetMs;
    ScopedDeadline deadlineGuard(deadlineMs);

    const llama_vocab* vocab = llama_model_get_vocab(gModel);
    std::string prompt = formatChatPrompt(gModel, sysStr, usrStr);

    const int32_t ctxSize = static_cast<int32_t>(llama_n_ctx(gCtx));
    const int32_t maxPromptTokens = std::max(128, ctxSize - 64);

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
        gLastStats.stopReason = "tokenize_err";
        return env->NewStringUTF("");
    }
    if (nTokens > maxPromptTokens) {
        LOGW("Prompt truncated from %d to %d tokens (nCtx=%d)", nTokens, maxPromptTokens, ctxSize);
        nTokens = maxPromptTokens;
    }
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

    const int32_t roomLeft = std::max(16, ctxSize - nTokens - 4);
    const int32_t limit = std::min(std::max(16, std::min(512, static_cast<int>(maxTokens))), roomLeft);
    LOGI("GEN_START promptTok=%d reusedTok=%d maxTok=%d nCtx=%d threads=%d temp=%.2f timeoutMs=%lld",
         nTokens, commonPrefix, limit, ctxSize, gThreads, temperature, static_cast<long long>(budgetMs));

    const int32_t nBatch = 512;
    for (int32_t pos = commonPrefix; pos < nTokens; pos += nBatch) {
        if (gCancel.load(std::memory_order_relaxed)) {
            gLastTokens.clear();
            llama_memory_clear(mem, false);
            gLastStats.promptTokens = nTokens;
            gLastStats.reusedTokens = commonPrefix;
            gLastStats.totalMs = nowSteadyMs() - startMs;
            gLastStats.stopReason = "cancelled";
            return env->NewStringUTF("");
        }
        if (nowSteadyMs() >= deadlineMs) {
            gLastTokens.clear();
            llama_memory_clear(mem, false);
            gLastStats.promptTokens = nTokens;
            gLastStats.reusedTokens = commonPrefix;
            gLastStats.totalMs = nowSteadyMs() - startMs;
            gLastStats.stopReason = "timeout_prompt";
            LOGW("GEN_TIMEOUT during prompt prefill (%lld ms)", static_cast<long long>(gLastStats.totalMs));
            return env->NewStringUTF("");
        }
        int32_t cur = std::min(nBatch, nTokens - pos);
        llama_batch batch = llama_batch_get_one(tokens.data() + pos, cur);
        if (llama_decode(gCtx, batch) != 0) {
            bool wasTimeout = (nowSteadyMs() >= deadlineMs);
            bool wasCancel = gCancel.load(std::memory_order_relaxed);
            LOGE("llama_decode prompt failed at pos=%d cancel=%d timeout=%d", pos, wasCancel ? 1 : 0, wasTimeout ? 1 : 0);
            gLastTokens.clear();
            llama_memory_clear(mem, false);
            gLastStats.promptTokens = nTokens;
            gLastStats.reusedTokens = commonPrefix;
            gLastStats.totalMs = nowSteadyMs() - startMs;
            gLastStats.stopReason = wasCancel ? "cancelled" : (wasTimeout ? "timeout_prompt" : "decode_prompt_err");
            return env->NewStringUTF("");
        }
    }
    gLastTokens = tokens;
    const int64_t promptMs = nowSteadyMs() - startMs;
    LOGI("PROMPT_DONE promptTok=%d reusedTok=%d ms=%lld",
         nTokens, commonPrefix, static_cast<long long>(promptMs));

    // Apply top_k BEFORE penalties so repeat-penalty scans only 16-40 candidates instead of full 152k vocab
    auto sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
    if (temperature <= 0.01f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(16));
        llama_sampler_chain_add(smpl, llama_sampler_init_penalties(
            llama_vocab_n_tokens(vocab), 48, 1.06f, 0.0f, 0.0f
        ));
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(smpl, llama_sampler_init_penalties(
            llama_vocab_n_tokens(vocab), 48, 1.08f, 0.0f, 0.0f
        ));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.85f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(42));
    }

    const llama_token eosTok = llama_vocab_eos(vocab);
    const llama_token eotTok = llama_vocab_eot(vocab);

    std::string output;
    output.reserve(static_cast<size_t>(limit) * 4);
    std::vector<llama_token> genTokens;
    genTokens.reserve(static_cast<size_t>(limit));
    std::vector<size_t> pieceOffsets;
    pieceOffsets.reserve(static_cast<size_t>(limit));

    int32_t genCount = 0;
    std::string stopReason = "max_tokens";
    char pieceBuf[128];

    for (int32_t i = 0; i < limit; ++i) {
        if (gCancel.load(std::memory_order_relaxed)) {
            stopReason = "cancelled";
            break;
        }
        if (nowSteadyMs() >= deadlineMs) {
            stopReason = "timeout";
            break;
        }

        llama_token tok = llama_sampler_sample(smpl, gCtx, -1);
        if (llama_vocab_is_eog(vocab, tok) || tok == eosTok || (eotTok != LLAMA_TOKEN_NULL && tok == eotTok)) {
            stopReason = "eog";
            break;
        }

        pieceOffsets.push_back(output.size());
        int32_t pLen = llama_token_to_piece(vocab, tok, pieceBuf, sizeof(pieceBuf), 0, false);
        if (pLen > 0) {
            output.append(pieceBuf, static_cast<size_t>(pLen));
        } else if (pLen == 0) {
            // Check if this is an unmarked special stop token (e.g. <|im_end|> in custom GGUFs)
            int32_t spLen = llama_token_to_piece(vocab, tok, pieceBuf, sizeof(pieceBuf), 0, true);
            if (spLen > 0) {
                std::string sp(pieceBuf, static_cast<size_t>(spLen));
                if (isSpecialStopPiece(sp)) {
                    stopReason = "special_stop";
                    break;
                }
            }
        }

        genTokens.push_back(tok);
        genCount++;

        // Check explicit stop strings (chat markers, \n\n, Chinese echo/commentary)
        size_t stopPos = findStopStringPos(output);
        if (stopPos != std::string::npos) {
            output.resize(stopPos);
            stopReason = "stop_str";
            break;
        }

        // Check repeating n-gram token loop and trim repeated tail immediately
        size_t trimToks = detectRepetitionTrimCount(genTokens);
        if (trimToks > 0 && trimToks < pieceOffsets.size()) {
            output.resize(pieceOffsets[pieceOffsets.size() - trimToks]);
            stopReason = "repeat_loop";
            LOGW("GEN_REPEAT_ABORT genTok=%d trimmedTok=%zu", genCount, trimToks);
            break;
        }

        if (i + 1 >= limit) {
            stopReason = "max_tokens";
            break;
        }

        llama_batch nextBatch = llama_batch_get_one(&tok, 1);
        if (llama_decode(gCtx, nextBatch) != 0) {
            if (gCancel.load(std::memory_order_relaxed)) {
                stopReason = "cancelled";
            } else if (nowSteadyMs() >= deadlineMs) {
                stopReason = "timeout";
            } else {
                stopReason = "decode_err";
                gLastTokens.clear();
                llama_memory_clear(mem, false);
            }
            break;
        }
    }

    llama_sampler_free(smpl);

    const int64_t totalMs = nowSteadyMs() - startMs;
    gLastStats.promptTokens = nTokens;
    gLastStats.reusedTokens = commonPrefix;
    gLastStats.genTokens = genCount;
    gLastStats.promptMs = promptMs;
    gLastStats.totalMs = totalMs;
    gLastStats.stopReason = stopReason;

    double tps = totalMs > 0 ? (genCount * 1000.0 / static_cast<double>(totalMs)) : 0.0;
    std::string preview = output.substr(0, std::min<size_t>(output.size(), 140));
    for (char& ch : preview) {
        if (ch == '\n' || ch == '\r') ch = ' ';
    }
    LOGI("GEN promptTok=%d reusedTok=%d genTok=%d promptMs=%lld totalMs=%lld tokPerSec=%.2f stop=%s out='%s'",
         nTokens, commonPrefix, genCount, static_cast<long long>(promptMs),
         static_cast<long long>(totalMs), tps, stopReason.c_str(), preview.c_str());

    return utf8ToJstring(env, output);
}

} // extern "C"
