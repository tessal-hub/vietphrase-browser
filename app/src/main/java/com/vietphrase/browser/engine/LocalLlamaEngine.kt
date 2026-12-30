package com.vietphrase.browser.engine

import android.util.Log

data class LlamaGenStats(
    val promptTokens: Int = 0,
    val reusedTokens: Int = 0,
    val genTokens: Int = 0,
    val promptMs: Long = 0L,
    val totalMs: Long = 0L,
    val stopReason: String = ""
) {
    val tokensPerSec: Double
        get() = if (totalMs > 0L && genTokens > 0) genTokens * 1000.0 / totalMs.toDouble() else 0.0

    val decodeTokensPerSec: Double
        get() {
            val decodeMs = (totalMs - promptMs).coerceAtLeast(1L)
            return if (genTokens > 0) genTokens * 1000.0 / decodeMs.toDouble() else 0.0
        }
}

/**
 * Lazy-loaded JNI wrapper for libvp_llama.so (llama.cpp CPU arm64-v8a).
 * Zero startup cost when offline LLM is not used.
 */
class LocalLlamaEngine {
    companion object {
        private const val TAG = "VP2Llama"
        const val DEFAULT_PARAGRAPH_TIMEOUT_MS = 25_000

        internal fun parseStats(raw: String): LlamaGenStats {
            if (raw.isBlank()) return LlamaGenStats()
            val parts = raw.split('|')
            if (parts.size < 6) return LlamaGenStats()
            return LlamaGenStats(
                promptTokens = parts[0].toIntOrNull() ?: 0,
                reusedTokens = parts[1].toIntOrNull() ?: 0,
                genTokens = parts[2].toIntOrNull() ?: 0,
                promptMs = parts[3].toLongOrNull() ?: 0L,
                totalMs = parts[4].toLongOrNull() ?: 0L,
                stopReason = parts[5]
            )
        }
    }

    @Volatile
    private var libLoaded = false

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    var lastStats: LlamaGenStats = LlamaGenStats()
        private set

    @Synchronized
    private fun ensureLibLoaded(): Boolean {
        if (libLoaded) return true
        return try {
            System.loadLibrary("vp_llama")
            libLoaded = true
            lastError = null
            true
        } catch (t: UnsatisfiedLinkError) {
            lastError = "Chưa nạp được libvp_llama.so (chỉ hỗ trợ thiết bị arm64-v8a): ${t.message}"
            Log.e(TAG, lastError ?: "load failed")
            false
        }
    }

    private external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int): Boolean
    private external fun nativeUnloadModel()
    private external fun nativeIsLoaded(): Boolean
    private external fun nativeGetModelDesc(): String
    private external fun nativeGetLoadedPath(): String
    private external fun nativeGetLastStats(): String
    private external fun nativeRequestCancel()
    private external fun nativeGenerateChat(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        timeoutMs: Int
    ): String

    fun loadModel(modelPath: String, nCtx: Int = 768, nThreads: Int = 4): Boolean {
        if (!ensureLibLoaded()) return false
        return try {
            val ok = nativeLoadModel(modelPath, nCtx.coerceIn(512, 4096), nThreads.coerceIn(1, 6))
            if (!ok) lastError = "Không nạp được model (thiếu RAM hoặc file GGUF lỗi): $modelPath"
            else lastError = null
            ok
        } catch (t: Throwable) {
            lastError = t.message ?: "Lỗi nạp model"
            Log.e(TAG, "loadModel error", t)
            false
        }
    }

    fun unloadModel() {
        if (!libLoaded) return
        try {
            nativeUnloadModel()
        } catch (t: Throwable) {
            Log.w(TAG, "unloadModel error: ${t.message}")
        }
    }

    fun isLoaded(): Boolean = libLoaded && runCatching { nativeIsLoaded() }.getOrDefault(false)

    fun getLoadedPath(): String = if (!libLoaded) "" else runCatching { nativeGetLoadedPath() }.getOrDefault("")

    fun getModelDesc(): String = if (!libLoaded) "" else runCatching { nativeGetModelDesc() }.getOrDefault("")

    fun requestCancel() {
        if (!libLoaded) return
        runCatching { nativeRequestCancel() }
    }

    fun generateChat(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 320,
        temperature: Float = 0.25f,
        timeoutMs: Int = DEFAULT_PARAGRAPH_TIMEOUT_MS
    ): String {
        if (!ensureLibLoaded()) return ""
        return try {
            val out = nativeGenerateChat(
                systemPrompt,
                userPrompt,
                maxTokens.coerceIn(24, 512),
                temperature.coerceIn(0f, 1.5f),
                timeoutMs.coerceIn(3_000, 60_000)
            )
            lastStats = runCatching { parseStats(nativeGetLastStats()) }.getOrDefault(LlamaGenStats())
            lastError = when (lastStats.stopReason) {
                "timeout", "timeout_prompt" -> "Quá thời gian chờ (${timeoutMs / 1000}s)"
                "decode_err", "decode_prompt_err" -> "Lỗi suy luận model cục bộ"
                "not_loaded" -> "Model offline chưa được nạp vào RAM"
                else -> null
            }
            out
        } catch (t: Throwable) {
            lastError = t.message ?: "Lỗi suy luận"
            Log.e(TAG, "generateChat error", t)
            ""
        }
    }
}
