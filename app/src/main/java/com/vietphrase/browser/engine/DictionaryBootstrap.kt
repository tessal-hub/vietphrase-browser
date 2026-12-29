package com.vietphrase.browser.engine

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

data class BootstrapReport(
    val loaded: Boolean,
    val recompiled: Boolean,
    val compileMs: Long,
    val mmapLoadMs: Long,
    val stats: EngineStats,
    val sourceLabel: String = "Bộ FULL QuickTranslator + OpenCC",
    val error: String? = null
)

object DictionaryBootstrap {
    private const val DICT_VERSION = "v5_vp22_full_polish_2"
    const val PREFS_NAME = "vp_dict_prefs"
    const val KEY_VERSION = "sample_version"
    const val KEY_SOURCE_LABEL = "source_label"
    private const val FULL_PACK_ASSET = "dict/full_pack.zip"
    private const val T2S_ASSET = "dict/ts_characters.txt"

    fun dictsDir(context: Context): File = File(context.filesDir, "dicts").apply { mkdirs() }

    fun getSourceLabel(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_SOURCE_LABEL, "Bộ FULL QuickTranslator + OpenCC")
            ?: "Bộ FULL QuickTranslator + OpenCC"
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
        val installedVersion = prefs.getString(KEY_VERSION, null)
        val needCompile = forceRecompile ||
            installedVersion != DICT_VERSION ||
            !vpVpd.exists() || !gnVpd.exists() || !paVpd.exists() || !lnTxt.exists() || !t2sTxt.exists()

        var compileMs = 0L
        if (needCompile) {
            val t0 = SystemClock.elapsedRealtime()
            val stageDir = File(context.cacheDir, "full_pack_stage").apply {
                deleteRecursively()
                mkdirs()
            }
            try {
                onProgress("Đang copy bảng Phồn → Giản (OpenCC)...", 0.08f)
                copyAsset(context, T2S_ASSET, t2sTxt)

                onProgress("Đang giải nén bộ từ điển FULL...", 0.18f)
                var vpSrc: File? = null
                var gnSrc: File? = null
                var paSrc: File? = null
                var lnSrc: File? = null

                context.assets.open(FULL_PACK_ASSET).use { raw ->
                    ZipInputStream(raw).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                                val lower = name.lowercase()
                                val out = File(stageDir, name)
                                out.outputStream().use { zis.copyTo(it) }
                                when {
                                    lower.contains("luatnhan") -> lnSrc = out
                                    lower.contains("phienam") -> paSrc = out
                                    lower.contains("name") -> gnSrc = out
                                    lower.contains("vietphrase") -> vpSrc = out
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }

                onProgress("Đang biên dịch VietPhrase (400k+ mục) → .vpd...", 0.42f)
                val cVp = vpSrc?.let { engine.nativeCompileTxtToVpd(it.absolutePath, vpVpd.absolutePath, true) } ?: -1L
                onProgress("Đang biên dịch Names chung → .vpd...", 0.68f)
                val cGn = gnSrc?.let { engine.nativeCompileTxtToVpd(it.absolutePath, gnVpd.absolutePath, false) } ?: -1L
                onProgress("Đang biên dịch Phiên Âm → .vpd...", 0.84f)
                val cPa = paSrc?.let { engine.nativeCompileTxtToVpd(it.absolutePath, paVpd.absolutePath, false) } ?: -1L
                lnSrc?.copyTo(lnTxt, overwrite = true)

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
                    .putString(KEY_VERSION, DICT_VERSION)
                    .putString(KEY_SOURCE_LABEL, "Bộ FULL QuickTranslator + OpenCC")
                    .apply()
            } finally {
                stageDir.deleteRecursively()
            }
        }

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

        BootstrapReport(
            loaded = ok,
            recompiled = needCompile,
            compileMs = compileMs,
            mmapLoadMs = mmapLoadMs,
            stats = engine.getStats(),
            sourceLabel = getSourceLabel(context),
            error = if (ok) null else "nativeLoadLayers returned false"
        )
    }

    private fun copyAsset(context: Context, assetPath: String, target: File) {
        context.assets.open(assetPath).use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }
}
