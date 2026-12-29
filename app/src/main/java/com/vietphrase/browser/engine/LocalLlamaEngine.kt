package com.vietphrase.browser.engine

import android.util.Log

/**
 * Lazy-loaded JNI wrapper for libvp_llama.so (llama.cpp CPU arm64-v8a).
 * Zero startup cost when offline LLM is not used.
 */
class LocalLlamaEngine {
    companion object {
        private const val TAG = "VP2Llama"
    }

    @Volatile
    private var libLoaded = false

    @Volatile
    var lastError: String? = null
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
            lastError = "Chưa nạp được libvp_llama.so: ${t.message}"
            Log.e(TAG, lastError ?: "load failed")
            false
        }
    }

    private external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int): Boolean
    private external fun nativeUnloadModel()
    private external fun nativeIsLoaded(): Boolean
    private external fun nativeGetModelDesc(): String
    private external fun nativeGetLoadedPath(): String
    private external fun nativeRequestCancel()
    private external fun nativeGenerateChat(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float
    ): String

    fun loadModel(modelPath: String, nCtx: Int = 1536, nThreads: Int = 4): Boolean {
        if (!ensureLibLoaded()) return false
        return try {
            val ok = nativeLoadModel(modelPath, nCtx.coerceIn(512, 4096), nThreads.coerceIn(1, 8))
            if (!ok) lastError = "Không nạp được model: $modelPath"
            else lastError = null
            ok
        } catch (t: Throwable) {
            lastError = t.message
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
        maxTokens: Int = 512,
        temperature: Float = 0.25f
    ): String {
        if (!ensureLibLoaded()) return ""
        return try {
            nativeGenerateChat(systemPrompt, userPrompt, maxTokens.coerceIn(32, 2048), temperature.coerceIn(0f, 1.5f))
        } catch (t: Throwable) {
            lastError = t.message
            Log.e(TAG, "generateChat error", t)
            ""
        }
    }
}
