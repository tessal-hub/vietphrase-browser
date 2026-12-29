package com.vietphrase.browser.browser

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

class AdBlockEngine(context: Context) {
    companion object {
        private const val TAG = "VP2AdBlock"
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private val PATH_MARKERS = arrayOf(
            "/pagead/",
            "/cpro/ui/",
            "/adservice/",
            "popunder.js",
            "popads.js",
            "/ads/show",
            "/union/js/"
        )
    }

    private val blockedHosts: HashSet<String> = HashSet(512)
    val cosmeticCss: String

    init {
        val t0 = SystemClock.elapsedRealtime()
        try {
            context.assets.open("adblock_hosts.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim().lowercase()
                    if (line.isNotEmpty() && !line.startsWith("#")) {
                        blockedHosts.add(line)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load adblock_hosts.txt: ${t.message}")
        }
        cosmeticCss = try {
            context.assets.open("adblock_cosmetic.css").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Throwable) {
            ""
        }
        val elapsed = SystemClock.elapsedRealtime() - t0
        Log.i(TAG, "Loaded ${blockedHosts.size} adblock host rules + ${cosmeticCss.length}B cosmetic CSS in ${elapsed} ms")
    }

    val ruleCount: Int get() = blockedHosts.size

    fun shouldBlock(uri: Uri): Boolean {
        val host = uri.host?.lowercase() ?: return false
        if (host == ASSET_HOST) return false

        // O(k) domain suffix lookup without regex
        if (isHostBlocked(host)) return true

        val path = uri.path?.lowercase() ?: return false
        for (marker in PATH_MARKERS) {
            if (path.contains(marker)) return true
        }
        return false
    }

    fun isHostBlocked(rawHost: String): Boolean {
        var host = rawHost.lowercase()
        if (host.startsWith("www.")) {
            host = host.substring(4)
        }
        while (true) {
            if (blockedHosts.contains(host)) return true
            val dot = host.indexOf('.')
            if (dot < 0) break
            host = host.substring(dot + 1)
        }
        return false
    }

    fun isPopupHostBlocked(targetHost: String?, currentHost: String?): Boolean {
        if (targetHost.isNullOrBlank()) return true
        val tgt = targetHost.lowercase()
        if (isHostBlocked(tgt)) return true
        if (currentHost.isNullOrBlank()) return false
        val cur = currentHost.lowercase()
        if (tgt == cur) return false
        return rootDomain(tgt) != rootDomain(cur)
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private fun rootDomain(host: String): String {
        val parts = host.split('.')
        return if (parts.size >= 2) {
            "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        } else {
            host
        }
    }
}
