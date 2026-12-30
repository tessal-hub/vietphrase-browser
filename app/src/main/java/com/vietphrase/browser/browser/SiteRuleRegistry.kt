package com.vietphrase.browser.browser

import android.content.Context
import android.net.Uri
import android.util.Log
import com.vietphrase.browser.engine.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class SiteRule(
    val name: String,
    val hostPatterns: List<String>,
    val titleSelector: String = "h1",
    val contentSelector: String = "",
    val removeSelectors: List<String> = emptyList(),
    val prevSelector: String = "",
    val nextSelector: String = "",
    val tocSelector: String = "",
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
        put("tocSelector", tocSelector)
        put("extraCss", extraCss)
    }
}

class SiteRuleRegistry(context: Context) {
    private val appContext = context.applicationContext
    private val customFile = File(appContext.filesDir, "site_rules_custom.json")
    private val remoteFile = File(appContext.filesDir, "site_rules_remote.json")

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
        // Precedence: built-in < remote (OTA) < user-imported custom.
        if (remoteFile.exists() && remoteFile.length() > 2) {
            runCatching {
                val remote = remoteFile.readText(Charsets.UTF_8)
                for (r in parseRulesJson(remote)) {
                    merged[r.name.lowercase()] = r
                }
            }.onFailure {
                Log.w(TAG, "Ignoring invalid site_rules_remote.json: ${it.message}")
            }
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

    fun importRemoteRules(jsonText: String): Int {
        val parsed = parseRulesJson(jsonText)
        if (parsed.isEmpty()) return 0
        remoteFile.writeText(jsonText, Charsets.UTF_8)
        reload()
        return parsed.size
    }

    fun resetRemoteRules() {
        if (remoteFile.exists()) remoteFile.delete()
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
                        tocSelector = obj.optString("tocSelector", ""),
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

/**
 * Downloads versioned site rules from a dedicated GitHub Release
 * (tag [REMOTE_RULES_VERSION], assets site_rules.json + site_rules.sha256)
 * so extraction fixes ship without a new APK. Bump both constants when
 * publishing a new rules-only release.
 */
object SiteRulesUpdater {
    const val REMOTE_RULES_VERSION = "site-rules-v1"
    private const val RULES_URL =
        "https://github.com/tessal-hub/vietphrase-browser/releases/download/$REMOTE_RULES_VERSION/site_rules.json"
    private const val SHA_URL =
        "https://github.com/tessal-hub/vietphrase-browser/releases/download/$REMOTE_RULES_VERSION/site_rules.sha256"
    private const val PREFS = "vp_site_rules_prefs"
    private const val KEY_VERSION = "remote_version"

    fun remoteVersion(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VERSION, "") ?: ""

    /** Returns true when new rules were downloaded and applied. */
    suspend fun updateIfNeeded(
        context: Context,
        registry: SiteRuleRegistry,
        force: Boolean = false
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            if (!force && remoteVersion(context) == REMOTE_RULES_VERSION) {
                return@runCatching false
            }
            val rulesBytes = httpGetBytes(RULES_URL)
            val expectedSha = httpGetBytes(SHA_URL)
                .toString(Charsets.UTF_8)
                .trim().split(Regex("\\s+")).firstOrNull()?.lowercase()
                ?: error("Thiếu file site_rules.sha256")
            require(expectedSha.matches(Regex("[0-9a-f]{64}"))) { "SHA-256 không hợp lệ" }
            val actualSha = UpdateManager.sha256Hex(rulesBytes)
            require(actualSha.equals(expectedSha, ignoreCase = true)) {
                "Sai SHA-256 của site_rules.json, hủy cập nhật"
            }
            val jsonText = rulesBytes.toString(Charsets.UTF_8)
            val count = registry.importRemoteRules(jsonText)
            require(count > 0) { "site_rules.json không hợp lệ" }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_VERSION, REMOTE_RULES_VERSION).apply()
            true
        }
    }

    private fun httpGetBytes(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "VietPhraseBrowser-SiteRules")
        }
        try {
            val code = conn.responseCode
            require(code in 200..299) { "HTTP $code" }
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }
}
