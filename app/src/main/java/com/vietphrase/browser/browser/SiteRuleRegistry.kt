package com.vietphrase.browser.browser

import android.content.Context
import android.net.Uri
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SiteRule(
    val name: String,
    val hostPatterns: List<String>,
    val titleSelector: String = "h1",
    val contentSelector: String = "",
    val removeSelectors: List<String> = emptyList(),
    val prevSelector: String = "",
    val nextSelector: String = "",
    val extraCss: String = ""
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("name", name)
        put("hostPatterns", JSONArray(hostPatterns))
        put("titleSelector", titleSelector)
        put("contentSelector", contentSelector)
        put("removeSelectors", JSONArray(removeSelectors))
        put("prevSelector", prevSelector)
        put("nextSelector", nextSelector)
        put("extraCss", extraCss)
    }
}

class SiteRuleRegistry(context: Context) {
    private val appContext = context.applicationContext
    private val customFile = File(appContext.filesDir, "site_rules_custom.json")

    @Volatile
    private var rules: List<SiteRule> = emptyList()

    init {
        reload()
    }

    val ruleCount: Int get() = rules.size

    fun reload() {
        val merged = LinkedHashMap<String, SiteRule>()
        runCatching {
            val builtIn = appContext.assets.open("site_rules.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            for (r in parseRulesJson(builtIn)) {
                merged[r.name.lowercase()] = r
            }
        }.onFailure {
            Log.e(TAG, "Failed to load built-in site_rules.json: ${it.message}")
        }
        if (customFile.exists() && customFile.length() > 2) {
            runCatching {
                val custom = customFile.readText(Charsets.UTF_8)
                for (r in parseRulesJson(custom)) {
                    merged[r.name.lowercase()] = r
                }
            }.onFailure {
                Log.w(TAG, "Ignoring invalid site_rules_custom.json: ${it.message}")
            }
        }
        rules = merged.values.toList()
        Log.i(TAG, "Loaded ${rules.size} site extraction rules")
    }

    fun matchForUrl(url: String): SiteRule? {
        if (url.isBlank()) return null
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return null
        return matchHost(host, rules)
    }

    fun toJsonString(rule: SiteRule?): String = rule?.toJsonObject()?.toString() ?: "null"

    fun importCustomRules(jsonText: String): Int {
        val parsed = parseRulesJson(jsonText)
        if (parsed.isEmpty()) return 0
        customFile.writeText(jsonText, Charsets.UTF_8)
        reload()
        return parsed.size
    }

    fun resetCustomRules() {
        if (customFile.exists()) customFile.delete()
        reload()
    }

    companion object {
        private const val TAG = "VP2SiteRules"

        fun parseRulesJson(jsonText: String): List<SiteRule> {
            val arr = JSONArray(jsonText.trim())
            val out = ArrayList<SiteRule>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                val hostsArr = obj.optJSONArray("hostPatterns") ?: continue
                val hosts = ArrayList<String>(hostsArr.length())
                for (j in 0 until hostsArr.length()) {
                    val h = hostsArr.optString(j, "").trim().lowercase()
                    if (h.isNotEmpty()) hosts.add(h)
                }
                if (name.isEmpty() || hosts.isEmpty()) continue
                val remArr = obj.optJSONArray("removeSelectors")
                val remList = ArrayList<String>()
                if (remArr != null) {
                    for (j in 0 until remArr.length()) {
                        val s = remArr.optString(j, "").trim()
                        if (s.isNotEmpty()) remList.add(s)
                    }
                }
                out.add(
                    SiteRule(
                        name = name,
                        hostPatterns = hosts,
                        titleSelector = obj.optString("titleSelector", "h1"),
                        contentSelector = obj.optString("contentSelector", ""),
                        removeSelectors = remList,
                        prevSelector = obj.optString("prevSelector", ""),
                        nextSelector = obj.optString("nextSelector", ""),
                        extraCss = obj.optString("extraCss", "")
                    )
                )
            }
            return out
        }

        fun matchHost(rawHost: String, rules: List<SiteRule>): SiteRule? {
            val host = rawHost.trim().lowercase().removePrefix("www.")
            if (host.isEmpty()) return null
            for (rule in rules) {
                for (pattern in rule.hostPatterns) {
                    val p = pattern.lowercase().removePrefix("www.")
                    if (host == p || host.endsWith(".$p")) {
                        return rule
                    }
                }
            }
            return null
        }
    }
}
