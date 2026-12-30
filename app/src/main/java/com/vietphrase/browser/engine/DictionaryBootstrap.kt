package com.vietphrase.browser.engine

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

data class BootstrapReport(
    val loaded: Boolean,
    val recompiled: Boolean,
    val compileMs: Long,
    val mmapLoadMs: Long,
    val stats: EngineStats,
    val sourceLabel: String = "Bộ cơ bản (tích hợp)",
    val error: String? = null
)

object DictionaryBootstrap {
    private const val DICT_VERSION = "v6_vp22_clean_names_2"
    private const val SAMPLE_VERSION = "v6_vp22_lite_sample_2"
    const val PREFS_NAME = "vp_dict_prefs"
    const val KEY_VERSION = "sample_version"
    const val KEY_SOURCE_LABEL = "source_label"
    const val FULL_PACK_DOWNLOAD_URL =
        "https://github.com/tessal-hub/vietphrase-browser/releases/download/dict-pack-v5/full_pack.zip"
    // SHA-256 of the dict-pack-v5/full_pack.zip release asset (GitHub API digest).
    const val FULL_PACK_SHA256 =
        "100a58b6303bd3bc6199ee8b1afc2af665dfd3fec99ab1b664deab32a72c5d36"
    const val NAMES_SOURCE_FILE = "names_source.txt"

    fun namesSourceFile(context: Context): File = File(dictsDir(context), NAMES_SOURCE_FILE)
    private const val FULL_PACK_ASSET = "dict/full_pack.zip"
    private const val T2S_ASSET = "dict/ts_characters.txt"
    private const val SAMPLE_VP_ASSET = "dict/sample_vietphrase.txt"
    private const val SAMPLE_GN_ASSET = "dict/sample_global_names.txt"
    private const val SAMPLE_PA_ASSET = "dict/sample_phienam.txt"
    private const val SAMPLE_LN_ASSET = "dict/sample_luatnhan.txt"

    fun dictsDir(context: Context): File = File(context.filesDir, "dicts").apply { mkdirs() }

    fun isFullPackInstalled(context: Context): Boolean {
        val vpVpd = File(dictsDir(context), "vietphrase.vpd")
        return vpVpd.exists() && vpVpd.length() > 2_000_000L
    }

    fun getSourceLabel(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_SOURCE_LABEL, "Bộ cơ bản (tích hợp)")
            ?: "Bộ cơ bản (tích hợp)"
    }

    fun setSourceLabel(context: Context, label: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOURCE_LABEL, label)
            .apply()
    }

    suspend fun initialize(
        context: Context,
        engine: NativeVietPhraseEngine,
        forceRecompile: Boolean = false,
        onProgress: (message: String, progress: Float) -> Unit = { _, _ -> }
    ): BootstrapReport = withContext(Dispatchers.IO) {
        val dictDir = dictsDir(context)
        val vpVpd = File(dictDir, "vietphrase.vpd")
        val gnVpd = File(dictDir, "global_names.vpd")
        val paVpd = File(dictDir, "phienam.vpd")
        val lnTxt = File(dictDir, "luatnhan.txt")
        val t2sTxt = File(dictDir, "ts_characters.txt")

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasBundledFull = runCatching {
            context.assets.open(FULL_PACK_ASSET).use { true }
        }.getOrDefault(false)
        val savedVersion = prefs.getString(KEY_VERSION, null)
        val versionOutdated = if (hasBundledFull) {
            savedVersion != DICT_VERSION
        } else {
            !isFullPackInstalled(context) && savedVersion != SAMPLE_VERSION
        }
        val allCompiledExist = vpVpd.exists() && gnVpd.exists() && paVpd.exists() && lnTxt.exists() && t2sTxt.exists()
        val needCompile = forceRecompile || !allCompiledExist || versionOutdated

        var compileMs = 0L
        if (needCompile) {
            val t0 = SystemClock.elapsedRealtime()
            val stageDir = File(context.cacheDir, "full_pack_stage").apply {
                deleteRecursively()
                mkdirs()
            }
            try {
                onProgress("Đang copy bảng Phồn → Giản (OpenCC)...", 0.10f)
                copyAsset(context, T2S_ASSET, t2sTxt)

                val vpSrc: File
                val gnSrc: File
                val paSrc: File
                val lnSrc: File
                val installedLabel: String
                val installedVer: String

                if (hasBundledFull) {
                    onProgress("Đang giải nén bộ từ điển FULL...", 0.22f)
                    val extracted = extractPackZip(context.assets.open(FULL_PACK_ASSET), stageDir)
                    vpSrc = extracted.vp ?: error("Thiếu VietPhrase.txt")
                    gnSrc = extracted.gn ?: error("Thiếu Names.txt")
                    paSrc = extracted.pa ?: error("Thiếu PhienAm.txt")
                    lnSrc = extracted.ln ?: error("Thiếu LuatNhan.txt")
                    installedLabel = "Bộ FULL QuickTranslator + OpenCC"
                    installedVer = DICT_VERSION
                } else {
                    onProgress("Đang nạp bộ từ điển cơ bản tích hợp...", 0.25f)
                    vpSrc = File(stageDir, "vietphrase.txt").also { copyAsset(context, SAMPLE_VP_ASSET, it) }
                    gnSrc = File(stageDir, "names.txt").also { copyAsset(context, SAMPLE_GN_ASSET, it) }
                    paSrc = File(stageDir, "phienam.txt").also { copyAsset(context, SAMPLE_PA_ASSET, it) }
                    lnSrc = File(stageDir, "luatnhan.txt").also { copyAsset(context, SAMPLE_LN_ASSET, it) }
                    installedLabel = "Bộ cơ bản (tích hợp) — Tải FULL để có 628k mục"
                    installedVer = SAMPLE_VERSION
                }

                onProgress("Đang biên dịch VietPhrase → .vpd...", 0.45f)
                val cVp = engine.nativeCompileTxtToVpd(vpSrc.absolutePath, vpVpd.absolutePath, true)
                onProgress("Đang biên dịch Names chung → .vpd...", 0.68f)
                val cGn = engine.nativeCompileTxtToVpd(gnSrc.absolutePath, gnVpd.absolutePath, false)
                onProgress("Đang biên dịch Phiên Âm → .vpd...", 0.84f)
                val cPa = engine.nativeCompileTxtToVpd(paSrc.absolutePath, paVpd.absolutePath, false)
                lnSrc.copyTo(lnTxt, overwrite = true)
                // Retained source for reverse (Vi->Zh) lookup; see ReverseDictionary.
                runCatching { gnSrc.copyTo(File(dictDir, NAMES_SOURCE_FILE), overwrite = true) }

                compileMs = SystemClock.elapsedRealtime() - t0
                if (cVp < 0 || cGn < 0 || cPa < 0) {
                    return@withContext BootstrapReport(
                        loaded = false,
                        recompiled = true,
                        compileMs = compileMs,
                        mmapLoadMs = 0,
                        stats = EngineStats(),
                        sourceLabel = getSourceLabel(context),
                        error = "Compile failed: vp=$cVp gn=$cGn pa=$cPa"
                    )
                }

                prefs.edit()
                    .putString(KEY_VERSION, installedVer)
                    .putString(KEY_SOURCE_LABEL, installedLabel)
                    .apply()
            } catch (t: Throwable) {
                return@withContext BootstrapReport(
                    loaded = false,
                    recompiled = true,
                    compileMs = SystemClock.elapsedRealtime() - t0,
                    mmapLoadMs = 0,
                    stats = EngineStats(),
                    sourceLabel = getSourceLabel(context),
                    error = t.message
                )
            } finally {
                stageDir.deleteRecursively()
            }
        }

        loadCompiledAndReport(context, engine, needCompile, compileMs, onProgress)
    }

    suspend fun downloadAndInstallFullPack(
        context: Context,
        engine: NativeVietPhraseEngine,
        url: String = FULL_PACK_DOWNLOAD_URL,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (message: String, progress: Float) -> Unit = { _, _ -> }
    ): BootstrapReport = withContext(Dispatchers.IO) {
        val dictDir = dictsDir(context)
        val vpVpd = File(dictDir, "vietphrase.vpd")
        val gnVpd = File(dictDir, "global_names.vpd")
        val paVpd = File(dictDir, "phienam.vpd")
        val lnTxt = File(dictDir, "luatnhan.txt")
        val t2sTxt = File(dictDir, "ts_characters.txt")

        val t0 = SystemClock.elapsedRealtime()
        // Keep the .part file across attempts so an interrupted download resumes.
        val stageDir = File(context.cacheDir, "full_pack_dl").apply { mkdirs() }
        val zipFile = File(stageDir, "full_pack.zip")
        val partFile = File(stageDir, "full_pack.zip.part")
        var installSucceeded = false
        try {
            if (cancelFlag.get()) error("Đã hủy tải bộ từ điển FULL")
            onProgress("Đang kết nối GitHub Releases...", 0.04f)
            downloadWithRedirects(url, partFile, cancelFlag) { bytesRead, total ->
                val pct = if (total > 0) (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.25f
                val mb = "%.1f".format(bytesRead / (1024.0 * 1024.0))
                val totalMb = if (total > 0) "/${"%.1f".format(total / (1024.0 * 1024.0))} MB" else " MB"
                onProgress("Đang tải từ điển FULL ($mb$totalMb)...", 0.05f + pct * 0.45f)
            }
            if (url == FULL_PACK_DOWNLOAD_URL &&
                !UpdateManager.sha256Hex(partFile).equals(FULL_PACK_SHA256, ignoreCase = true)
            ) {
                partFile.delete()
                error("Sai mã SHA-256 của gói từ điển, file tải về bị hỏng")
            }
            if (zipFile.exists()) zipFile.delete()
            if (!partFile.renameTo(zipFile)) {
                partFile.copyTo(zipFile, overwrite = true)
                partFile.delete()
            }

            onProgress("Đang giải nén bộ từ điển FULL...", 0.54f)
            copyAsset(context, T2S_ASSET, t2sTxt)
            val extracted = extractPackZip(zipFile.inputStream(), stageDir)
            val vpSrc = extracted.vp ?: error("Thiếu VietPhrase.txt trong gói")
            val gnSrc = extracted.gn ?: error("Thiếu Names.txt trong gói")
            val paSrc = extracted.pa ?: error("Thiếu PhienAm.txt trong gói")
            val lnSrc = extracted.ln ?: error("Thiếu LuatNhan.txt trong gói")

            onProgress("Đang biên dịch VietPhrase (628k mục) → .vpd...", 0.64f)
            val cVp = engine.nativeCompileTxtToVpd(vpSrc.absolutePath, vpVpd.absolutePath, true)
            onProgress("Đang biên dịch Names chung → .vpd...", 0.78f)
            val cGn = engine.nativeCompileTxtToVpd(gnSrc.absolutePath, gnVpd.absolutePath, false)
            onProgress("Đang biên dịch Phiên Âm → .vpd...", 0.88f)
            val cPa = engine.nativeCompileTxtToVpd(paSrc.absolutePath, paVpd.absolutePath, false)
            lnSrc.copyTo(lnTxt, overwrite = true)
            runCatching { gnSrc.copyTo(File(dictDir, NAMES_SOURCE_FILE), overwrite = true) }

            if (cVp < 0 || cGn < 0 || cPa < 0) {
                return@withContext BootstrapReport(
                    loaded = false,
                    recompiled = true,
                    compileMs = SystemClock.elapsedRealtime() - t0,
                    mmapLoadMs = 0,
                    stats = EngineStats(),
                    sourceLabel = getSourceLabel(context),
                    error = "Lỗi biên dịch: vp=$cVp gn=$cGn pa=$cPa"
                )
            }

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_VERSION, DICT_VERSION)
                .putString(KEY_SOURCE_LABEL, "Bộ FULL QuickTranslator + OpenCC (GitHub Pack)")
                .apply()

            installSucceeded = true
            loadCompiledAndReport(
                context,
                engine,
                recompiled = true,
                compileMs = SystemClock.elapsedRealtime() - t0,
                onProgress = onProgress
            )
        } catch (t: Throwable) {
            BootstrapReport(
                loaded = false,
                recompiled = false,
                compileMs = SystemClock.elapsedRealtime() - t0,
                mmapLoadMs = 0,
                stats = engine.getStats(),
                sourceLabel = getSourceLabel(context),
                error = if (cancelFlag.get()) "Đã hủy tải bộ từ điển FULL"
                else "Lỗi tải bộ FULL: ${t.message ?: "không rõ"}"
            )
        } finally {
            // On cancel/failure keep the .part file so the next attempt resumes.
            if (installSucceeded) stageDir.deleteRecursively()
        }
    }

    private fun loadCompiledAndReport(
        context: Context,
        engine: NativeVietPhraseEngine,
        recompiled: Boolean,
        compileMs: Long,
        onProgress: (message: String, progress: Float) -> Unit
    ): BootstrapReport {
        val dictDir = dictsDir(context)
        val vpVpd = File(dictDir, "vietphrase.vpd")
        val gnVpd = File(dictDir, "global_names.vpd")
        val paVpd = File(dictDir, "phienam.vpd")
        val lnTxt = File(dictDir, "luatnhan.txt")
        val t2sTxt = File(dictDir, "ts_characters.txt")

        onProgress("Đang ánh xạ mmap từ điển vào RAM...", 0.94f)
        val tLoad0 = SystemClock.elapsedRealtimeNanos()
        val ok = engine.nativeLoadLayers(
            vpVpd.absolutePath,
            gnVpd.absolutePath,
            paVpd.absolutePath
        )
        engine.nativeLoadLuatNhan(lnTxt.absolutePath)
        engine.nativeLoadT2S(t2sTxt.absolutePath)
        val mmapLoadMs = (SystemClock.elapsedRealtimeNanos() - tLoad0) / 1_000_000L
        onProgress("Sẵn sàng!", 1f)

        return BootstrapReport(
            loaded = ok,
            recompiled = recompiled,
            compileMs = compileMs,
            mmapLoadMs = mmapLoadMs,
            stats = engine.getStats(),
            sourceLabel = getSourceLabel(context),
            error = if (ok) null else "nativeLoadLayers returned false"
        )
    }

    private data class ExtractedPack(
        val vp: File? = null,
        val gn: File? = null,
        val pa: File? = null,
        val ln: File? = null
    )

    private fun extractPackZip(input: java.io.InputStream, stageDir: File): ExtractedPack {
        var vp: File? = null
        var gn: File? = null
        var pa: File? = null
        var ln: File? = null
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                    val lower = name.lowercase()
                    val out = File(stageDir, name)
                    out.outputStream().use { zis.copyTo(it) }
                    when {
                        lower.contains("luatnhan") -> ln = out
                        lower.contains("phienam") -> pa = out
                        lower.contains("name") -> gn = out
                        lower.contains("vietphrase") -> vp = out
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return ExtractedPack(vp, gn, pa, ln)
    }

    private fun downloadWithRedirects(
        startUrl: String,
        target: File,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onBytes: (read: Long, total: Long) -> Unit
    ) {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects < 6) {
            if (cancelFlag.get()) error("Đã hủy tải bộ từ điển FULL")
            val existing = if (target.exists()) target.length() else 0L
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "VietPhraseBrowser/2.4")
                if (existing > 0L) setRequestProperty("Range", "bytes=$existing-")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: error("Redirect không có Location")
                conn.disconnect()
                currentUrl = loc
                redirects++
                continue
            }
            if (code == 416 && existing > 0L) {
                // Range already complete on a previous attempt.
                conn.disconnect()
                onBytes(existing, existing)
                return
            }
            if (code !in 200..299) {
                conn.disconnect()
                error("HTTP $code")
            }
            val isResume = code == 206 && existing > 0L
            val contentLen = conn.contentLengthLong
            val total = when {
                contentLen <= 0L -> 0L
                isResume -> existing + contentLen
                else -> contentLen
            }
            try {
                conn.inputStream.use { input ->
                    FileOutputStream(target, isResume).use { output ->
                        val buf = ByteArray(16_384)
                        var readTotal = if (isResume) existing else 0L
                        var lastEmit = 0L
                        onBytes(readTotal, total)
                        while (true) {
                            if (cancelFlag.get()) error("Đã hủy tải bộ từ điển FULL")
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                onBytes(readTotal, total)
                            }
                        }
                        if (cancelFlag.get()) error("Đã hủy tải bộ từ điển FULL")
                        onBytes(readTotal, total)
                    }
                }
            } finally {
                conn.disconnect()
            }
            return
        }
        error("Quá nhiều redirect")
    }

    private fun copyAsset(context: Context, assetPath: String, target: File) {
        context.assets.open(assetPath).use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }
}
