package com.vietphrase.browser.data

import android.content.Context
import android.util.Base64
import com.vietphrase.browser.engine.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remoteFile: String = "vietphrase_sync.json"
)

/**
 * Simple WebDAV backup sync compatible with Nextcloud, OwnCloud, Koofr, Synology NAS, etc.
 * Credentials are stored strictly locally in SharedPreferences and sent only to the configured URL.
 */
object WebDavSyncManager {
    private const val PREFS_NAME = "vp_webdav_prefs"
    private const val KEY_URL = "server_url"
    private const val KEY_USER = "username"
    private const val KEY_PASS = "password"
    private const val KEY_FILE = "remote_file"

    fun loadConfig(context: Context): WebDavConfig {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WebDavConfig(
            serverUrl = p.getString(KEY_URL, "") ?: "",
            username = p.getString(KEY_USER, "") ?: "",
            password = SecretStore.decrypt(context, p.getString(KEY_PASS, "") ?: ""),
            remoteFile = (p.getString(KEY_FILE, "vietphrase_sync.json") ?: "vietphrase_sync.json").ifBlank { "vietphrase_sync.json" }
        )
    }

    fun saveConfig(context: Context, cfg: WebDavConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_URL, cfg.serverUrl.trim())
            .putString(KEY_USER, cfg.username.trim())
            .putString(KEY_PASS, SecretStore.encrypt(context, cfg.password))
            .putString(KEY_FILE, cfg.remoteFile.trim().ifBlank { "vietphrase_sync.json" })
            .apply()
    }

    fun buildTargetUrl(serverUrl: String, remoteFile: String): String {
        val base = serverUrl.trim().trimEnd('/')
        val file = remoteFile.trim().trimStart('/').ifBlank { "vietphrase_sync.json" }
        if (base.isEmpty()) return ""
        return if (base.endsWith(".json", ignoreCase = true)) base else "$base/$file"
    }

    suspend fun uploadJson(config: WebDavConfig, json: String): Result<String> = withContext(Dispatchers.IO) {
        val target = buildTargetUrl(config.serverUrl, config.remoteFile)
        if (!target.startsWith("http://") && !target.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("URL WebDAV phải bắt đầu bằng http:// hoặc https://"))
        }
        runCatching {
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 20_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                applyAuth(this, config)
            }
            try {
                val bytes = json.toByteArray(Charsets.UTF_8)
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("WebDAV PUT lỗi HTTP $code")
                }
                "Đã đồng bộ lên WebDAV (${bytes.size / 1024} KB)"
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadJson(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        val target = buildTargetUrl(config.serverUrl, config.remoteFile)
        if (!target.startsWith("http://") && !target.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("URL WebDAV phải bắt đầu bằng http:// hoặc https://"))
        }
        runCatching {
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 20_000
                applyAuth(this, config)
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("WebDAV GET lỗi HTTP $code")
                }
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun applyAuth(conn: HttpURLConnection, config: WebDavConfig) {
        if (config.username.isNotBlank() || config.password.isNotBlank()) {
            val raw = "${config.username}:${config.password}".toByteArray(Charsets.UTF_8)
            val encoded = Base64.encodeToString(raw, Base64.NO_WRAP)
            conn.setRequestProperty("Authorization", "Basic $encoded")
        }
    }
}
