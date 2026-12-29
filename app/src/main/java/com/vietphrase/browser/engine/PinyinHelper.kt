package com.vietphrase.browser.engine

import android.icu.text.Transliterator
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi

/**
 * Offline Hanzi -> Pinyin converter backed by Android ICU Transliterator ("Han-Latin").
 * Requires Android 10 (API 29+) with zero extra APK dependencies.
 * Handles both Simplified and Traditional Hanzi with tone marks (ā á ǎ à).
 */
object PinyinHelper {
    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    private val lock = Any()
    private val cache = LruCache<String, String>(256)
    private val spaceBeforePunctRegex = Regex("\\s+([,.;:!?\"')»])")
    private val multiSpaceRegex = Regex("\\s{2,}")

    private var cachedTransliterator: Any? = null
    private var transliteratorAttempted = false

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun getTransliterator(): Transliterator? {
        if (!transliteratorAttempted) {
            transliteratorAttempted = true
            cachedTransliterator = runCatching {
                Transliterator.getInstance("Han-Latin")
            }.getOrNull()
        }
        return cachedTransliterator as? Transliterator
    }

    private fun containsHanzi(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            if (code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0xF900..0xFAFF) {
                return true
            }
        }
        return false
    }

    fun toPinyin(text: String): String {
        if (!isSupported || text.isBlank() || !containsHanzi(text)) return ""
        cache.get(text)?.let { return it }

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            synchronized(lock) {
                val tr = getTransliterator() ?: return ""
                val raw = runCatching { tr.transliterate(text) }.getOrNull() ?: return ""
                normalizePunctuation(raw)
            }
        } else {
            ""
        }

        if (result.isNotBlank()) {
            cache.put(text, result)
        }
        return result
    }

    private fun normalizePunctuation(input: String): String {
        var s = input
            .replace("，", ", ")
            .replace("。", ". ")
            .replace("、", ", ")
            .replace("：", ": ")
            .replace("；", "; ")
            .replace("！", "! ")
            .replace("？", "? ")
            .replace("“", "\"")
            .replace("”", "\"")
            .replace("‘", "'")
            .replace("’", "'")
            .replace("（", "(")
            .replace("）", ")")
            .replace("《", "«")
            .replace("》", "»")
            .replace("——", " — ")
            .replace("……", "...")
        s = spaceBeforePunctRegex.replace(s, "$1")
        s = multiSpaceRegex.replace(s, " ")
        return s.trim()
    }
}
