package com.vietphrase.browser.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

data class UpdateInfo(
    val version: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val digest: String?,
    val releaseNotes: String
)

object UpdateManager {
    const val RELEASES_API =
        "https://api.github.com/repos/tessal-hub/vietphrase-browser/releases?per_page=20"
    private const val USER_AGENT = "VietPhraseBrowser-OTA"
    private const val PREFS_NAME = "vp_update_prefs"
    private const val KEY_LAST_AUTO_CHECK = "last_auto_check_ms"
    private const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val UPDATES_DIR = "updates"
    private const val APK_MIME = "application/vnd.android.package-archive"
    private val TAG_VERSION_REGEX = Regex("""^v?(\d+(?:\.\d+)+)$""")
    private val FULL_ASSET_REGEX = Regex("""(?i)(^|[-_])full([-_.]|$)""")

    // ---- Pure helpers (unit-tested on JVM) ----

    fun isNewerVersion(latest: String, current: String): Boolean {
        val a = versionParts(latest)
        val b = versionParts(current)
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun versionParts(raw: String): List<Int> {
        val match = Regex("""\d+(?:\.\d+)*""").find(raw) ?: return emptyList()
        return match.value.split('.').mapNotNull { it.toIntOrNull() }
    }

    fun findUpdate(releasesJson: String, currentVersion: String, isFullFlavor: Boolean): UpdateInfo? {
        val releases = runCatching { JSONArray(releasesJson) }.getOrNull() ?: return null
        for (i in 0 until releases.length()) {
            val rel = releases.optJSONObject(i) ?: continue
            if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) continue
            val tag = rel.optString("tag_name", "").trim()
            val version = TAG_VERSION_REGEX.matchEntire(tag)?.groupValues?.get(1) ?: continue
            if (!isNewerVersion(version, currentVersion)) continue
            val asset = selectApkAsset(rel.optJSONArray("assets") ?: JSONArray(), isFullFlavor) ?: continue
            val url = asset.optString("browser_download_url", "")
            if (url.isBlank()) continue
            return UpdateInfo(
                version = version,
                assetName = asset.optString("name", "update.apk"),
                downloadUrl = url,
                sizeBytes = asset.optLong("size", 0L),
                digest = asset.optString("digest", "")
                    .takeIf { it.startsWith("sha256:", ignoreCase = true) },
                releaseNotes = rel.optString("body", "")
            )
        }
        return null
    }

    fun selectApkAsset(assets: JSONArray, isFullFlavor: Boolean): JSONObject? {
        val apks = (0 until assets.length())
            .mapNotNull { assets.optJSONObject(it) }
            .filter {
                it.optString("name", "").endsWith(".apk", ignoreCase = true) &&
                    it.optString("state", "uploaded") == "uploaded"
            }
        if (apks.isEmpty()) return null
        val full = apks.firstOrNull { FULL_ASSET_REGEX.containsMatchIn(it.optString("name", "")) }
        return if (isFullFlavor) {
            full ?: apks.first()
        } else {
            apks.firstOrNull { it !== full } ?: apks.first()
        }
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16_384)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex(): String =
        joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    fun verifySha256(file: File, digest: String?): Boolean {
        if (digest.isNullOrBlank()) return true
        val expected = digest.substringAfter("sha256:", digest).trim().lowercase()
        return expected.isNotEmpty() && sha256Hex(file).equals(expected, ignoreCase = true)
    }

    // ---- Android runtime ----

    fun isFullFlavor(context: Context): Boolean =
        runCatching { context.assets.open("dict/full_pack.zip").use { true } }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun packageInfo(context: Context) = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            pm.getPackageInfo(context.packageName, 0)
        }
    }.getOrNull()

    fun currentVersionName(context: Context): String =
        packageInfo(context)?.versionName.orEmpty().ifBlank { "0.0.0" }

    private fun currentVersionCode(context: Context): Long {
        val info = packageInfo(context) ?: return 0L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    fun shouldAutoCheck(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_AUTO_CHECK, 0L)
        return nowMs - last >= AUTO_CHECK_INTERVAL_MS
    }

    fun markAutoChecked(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_AUTO_CHECK, nowMs).apply()
    }

    suspend fun checkForUpdate(
        context: Context,
        currentVersion: String = currentVersionName(context)
    ): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            findUpdate(httpGetText(RELEASES_API), currentVersion, isFullFlavor(context))
        }
    }

    private fun httpGetText(url: String): String {
        var currentUrl = url
        var redirects = 0
        while (redirects <= 5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirect không có Location")
                    currentUrl = loc
                    redirects++
                    continue
                }
                if (code == 403 || code == 429) error("GitHub giới hạn truy cập (HTTP $code)")
                if (code !in 200..299) error("HTTP $code")
                return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
        error("Quá nhiều redirect")
    }

    suspend fun downloadApk(
        context: Context,
        info: UpdateInfo,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, UPDATES_DIR).apply { mkdirs() }
            val target = File(dir, "update.apk")
            if (target.exists() && target.length() == info.sizeBytes && verifySha256(target, info.digest)) {
                return@runCatching target
            }
            val part = File(dir, "update.apk.part")
            if (part.exists()) part.delete()
            downloadWithRedirects(info.downloadUrl, part, cancelFlag, onProgress)
            if (cancelFlag.get()) {
                part.delete()
                error("Đã hủy tải cập nhật")
            }
            if (!verifySha256(part, info.digest)) {
                part.delete()
                error("Sai mã SHA-256, file tải về bị hỏng")
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            target
        }
    }

    private fun downloadWithRedirects(
        startUrl: String,
        target: File,
        cancelFlag: AtomicBoolean,
        onProgress: (Long, Long) -> Unit
    ) {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects <= 5) {
            if (cancelFlag.get()) error("Đã hủy tải cập nhật")
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: error("Redirect không có Location")
                conn.disconnect()
                currentUrl = loc
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                error("HTTP $code")
            }
            val total = conn.contentLengthLong
            try {
                conn.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buf = ByteArray(16_384)
                        var readTotal = 0L
                        var lastEmit = 0L
                        while (true) {
                            if (cancelFlag.get()) error("Đã hủy tải cập nhật")
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                onProgress(readTotal, if (total > 0) total else 0L)
                            }
                        }
                        onProgress(readTotal, if (total > 0) total else readTotal)
                    }
                }
            } finally {
                conn.disconnect()
            }
            return
        }
        error("Quá nhiều redirect")
    }

    fun validateDownloadedApk(context: Context, apkFile: File): String? {
        val archive = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull() ?: return "File tải về không phải APK hợp lệ"
        if (archive.packageName != context.packageName) {
            return "APK không đúng ứng dụng (${archive.packageName})"
        }
        val newCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode.toLong()
        }
        val current = currentVersionCode(context)
        if (newCode <= current) {
            return "APK chưa tăng versionCode ($newCode ≤ $current) — bản phát hành cần tăng versionCode"
        }
        return null
    }

    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )

    fun installApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun cleanupInstalledUpdate(context: Context) {
        val apk = File(File(context.filesDir, UPDATES_DIR), "update.apk")
        if (!apk.exists()) return
        val archive = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
        }.getOrNull()
        if (archive == null) {
            apk.delete()
            return
        }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode.toLong()
        }
        if (code <= currentVersionCode(context)) {
            apk.delete()
            File(apk.parentFile, "update.apk.part").delete()
        }
    }
}
