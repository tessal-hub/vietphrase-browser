package com.vietphrase.browser.browser

import com.vietphrase.browser.engine.ConvertMode
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import org.json.JSONObject

data class ResolvedSelection(
    val origParagraph: String,
    val zhStart: Int,
    val zhEnd: Int,
    val initialVi: String,
    val isConverted: Boolean
) {
    val zhSlice: String
        get() = if (origParagraph.isNotEmpty() && zhStart in 0..zhEnd && zhEnd <= origParagraph.length) {
            origParagraph.substring(zhStart, zhEnd)
        } else {
            ""
        }
}

object SelectionNameResolver {
    fun resolve(
        engine: NativeVietPhraseEngine,
        rawEvalJson: String,
        useV2Mode: Boolean
    ): ResolvedSelection? {
        val obj = parseEvalJson(rawEvalJson) ?: return null
        val selectedText = obj.optString("selectedText", "").trim()
        val origParagraph = obj.optString("origParagraph", "")
        val viStart = obj.optInt("viStart", 0)
        val viEnd = obj.optInt("viEnd", 0)
        val isConverted = obj.optBoolean("isConverted", false)

        if (selectedText.isEmpty() && origParagraph.isEmpty()) return null

        // If user selected raw Chinese text directly (convert OFF), use it as-is
        if (!isConverted && containsCjk(selectedText)) {
            val idx = origParagraph.indexOf(selectedText)
            val s = if (idx >= 0) idx else 0
            val e = if (idx >= 0) idx + selectedText.length else selectedText.length
            return ResolvedSelection(
                origParagraph = if (origParagraph.isNotEmpty()) origParagraph else selectedText,
                zhStart = s,
                zhEnd = e,
                initialVi = "",
                isConverted = false
            )
        }

        val modeFlags = if (useV2Mode) ConvertMode.DEFAULT_V2 else ConvertMode.CLASSIC_FMM
        val aligned = engine.convertAligned(origParagraph, modeFlags)

        // Locate selection range inside freshly aligned Vietnamese output (prefer exact selectedText match near viStart)
        val matchIdx = findClosestOccurrence(aligned.text, selectedText, viStart)
        val targetStart = if (matchIdx >= 0) matchIdx else viStart.coerceIn(0, aligned.text.length)
        val targetEnd = if (matchIdx >= 0) {
            matchIdx + selectedText.length
        } else {
            viEnd.coerceIn(targetStart, aligned.text.length)
        }

        val overlapping = aligned.spans.filter { sp ->
            sp.viEnd > targetStart && sp.viStart < targetEnd && containsCjk(sp.zh)
        }

        val (zhS, zhE) = if (overlapping.isNotEmpty()) {
            val minS = overlapping.minOf { it.zhStart }.coerceIn(0, origParagraph.length)
            val maxE = overlapping.maxOf { it.zhEnd }.coerceIn(minS, origParagraph.length)
            minS to maxE
        } else {
            // Fallback: pick first CJK span or full origParagraph trimmed
            val fallbackStart = 0
            val fallbackEnd = origParagraph.length.coerceAtMost(4)
            fallbackStart to fallbackEnd
        }

        return ResolvedSelection(
            origParagraph = origParagraph,
            zhStart = zhS,
            zhEnd = zhE,
            initialVi = selectedText,
            isConverted = isConverted
        )
    }

    private fun parseEvalJson(raw: String): JSONObject? {
        if (raw.isBlank() || raw == "null") return null
        return try {
            // evaluateJavascript returns a JSON literal (sometimes double-quoted string)
            val trimmed = raw.trim()
            if (trimmed.startsWith("{")) {
                JSONObject(trimmed)
            } else if (trimmed.startsWith("\"")) {
                val inner = JSONObject("{\"v\":$trimmed}").getString("v")
                JSONObject(inner)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun findClosestOccurrence(haystack: String, needle: String, hintOffset: Int): Int {
        if (needle.isEmpty()) return -1
        var bestIdx = -1
        var bestDist = Int.MAX_VALUE
        var from = 0
        while (from <= haystack.length - needle.length) {
            val idx = haystack.indexOf(needle, from, ignoreCase = true)
            if (idx < 0) break
            val dist = kotlin.math.abs(idx - hintOffset)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = idx
            }
            from = idx + 1
        }
        return bestIdx
    }

    private fun containsCjk(s: String): Boolean {
        for (ch in s) {
            val code = ch.code
            if (code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0xF900..0xFAFF) {
                return true
            }
        }
        return false
    }
}
