package com.vietphrase.browser.service

import android.content.Context
import org.json.JSONObject

/**
 * Stores user-editable phonetic replacements so TTS pronounces proper nouns,
 * abbreviations, and Han-Viet names naturally.
 */
object TtsPronunciationStore {
    private const val PREFS_NAME = "vp_tts_pronunciation"
    private const val KEY_RULES_JSON = "rules_json"

    val defaultRules: Map<String, String> = linkedMapOf(
        "VP" to "Vê Pê",
        "AI" to "A I",
        "OK" to "ô kê",
        "..." to ", "
    )

    fun loadRules(context: Context): Map<String, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RULES_JSON, null) ?: return defaultRules
        return runCatching {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "")
                if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
            }
            if (out.isEmpty()) defaultRules else out
        }.getOrDefault(defaultRules)
    }

    fun saveRule(context: Context, from: String, to: String) {
        val f = from.trim()
        val t = to.trim()
        if (f.isEmpty() || t.isEmpty()) return
        val updated = LinkedHashMap(loadRules(context))
        updated[f] = t
        persist(context, updated)
    }

    fun deleteRule(context: Context, from: String) {
        val updated = LinkedHashMap(loadRules(context))
        updated.remove(from)
        persist(context, updated)
    }

    private fun persist(context: Context, rules: Map<String, String>) {
        val obj = JSONObject()
        rules.forEach { (k, v) -> obj.put(k, v) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RULES_JSON, obj.toString())
            .apply()
    }

    /**
     * Pure single-pass longest-key-first replacement so compound names override shorter prefixes
     * without cascading replacements inside already-replaced text.
     */
    fun applyRules(text: String, rules: Map<String, String>): String {
        if (text.isEmpty() || rules.isEmpty()) return text
        val validKeys = rules.keys.filter { it.isNotEmpty() }.sortedByDescending { it.length }
        if (validKeys.isEmpty()) return text
        val regex = Regex(validKeys.joinToString("|") { Regex.escape(it) })
        return regex.replace(text) { match -> rules[match.value] ?: match.value }
    }
}
