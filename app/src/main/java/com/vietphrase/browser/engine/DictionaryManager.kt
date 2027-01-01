package com.vietphrase.browser.engine

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

enum class DictLayerType(val label: String) {
    VIETPHRASE("VietPhrase"),
    GLOBAL_NAMES("Names chung"),
    PHIEN_AM("Phiên Âm"),
    LUAT_NHAN("Luật Nhân")
}

data class DictImportSummary(
    val sourceName: String,
    val importedLayers: List<String>,
    val totalEntries: Long,
    val elapsedMs: Long,
    val error: String? = null
)

object DictionaryManager {

    private fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
                } ?: fallback
        } catch (_: Throwable) {
            fallback
        }
    }

    private val BACKUP_FILES = listOf(
        "vietphrase.vpd", "global_names.vpd", "phienam.vpd", "luatnhan.txt", "ts_characters.txt",
        DictionaryBootstrap.NAMES_SOURCE_FILE
    )

    fun backupDir(dictDir: File): File = File(dictDir, "dict_backup")

    fun hasDictBackup(dictDir: File): Boolean =
        File(backupDir(dictDir), "latest").listFiles()?.isNotEmpty() == true

    /** Snapshots the current layer files (latest only) before an import overwrites them. */
    fun backupDictFiles(dictDir: File, onlyNames: Set<String>? = null) {
        val sources = BACKUP_FILES.filter { onlyNames == null || it in onlyNames }
            .map { File(dictDir, it) }.filter { it.exists() }
        if (sources.isEmpty()) return
        val target = File(backupDir(dictDir), "latest").apply { deleteRecursively(); mkdirs() }
        sources.forEach { it.copyTo(File(target, it.name), overwrite = true) }
    }

    fun restoreDictBackup(dictDir: File): Boolean {
        val src = File(backupDir(dictDir), "latest")
        if (!src.exists()) return false
        var any = false
        src.listFiles()?.forEach { it.copyTo(File(dictDir, it.name), overwrite = true); any = true }
        return any
    }

    suspend fun restoreBackup(context: Context, engine: NativeVietPhraseEngine): Boolean =
        withContext(Dispatchers.IO) {
            val dictDir = DictionaryBootstrap.dictsDir(context)
            if (!restoreDictBackup(dictDir)) return@withContext false
            engine.nativeLoadLayers(
                File(dictDir, "vietphrase.vpd").absolutePath,
                File(dictDir, "global_names.vpd").absolutePath,
                File(dictDir, "phienam.vpd").absolutePath
            )
            engine.nativeLoadLuatNhan(File(dictDir, "luatnhan.txt").absolutePath)
            DictionaryBootstrap.setSourceLabel(context, "Khôi phục từ bản sao lưu trước khi nhập")
            true
        }

    suspend fun importQuickTranslatorZip(
        context: Context,
        uri: Uri,
        engine: NativeVietPhraseEngine,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (message: String, progress: Float) -> Unit
    ): DictImportSummary = withContext(Dispatchers.IO) {
        val t0 = SystemClock.elapsedRealtime()
        val displayName = resolveDisplayName(context, uri, "quicktranslator.zip")
        val dictDir = DictionaryBootstrap.dictsDir(context)
        val stageDir = File(context.cacheDir, "dict_import_stage").apply {
            deleteRecursively()
            mkdirs()
        }

        val extractedVp = mutableListOf<File>()
        val extractedNames = mutableListOf<File>()
        val extractedPa = mutableListOf<File>()
        val extractedLn = mutableListOf<File>()

        try {
            onProgress("Đang giải nén $displayName...", 0.1f)
            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                ZipInputStream(rawIn).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (cancelFlag.get()) {
                            return@withContext DictImportSummary(displayName, emptyList(), 0, SystemClock.elapsedRealtime() - t0, "Đã hủy nhập từ điển")
                        }
                        if (!entry.isDirectory) {
                            val baseName = entry.name.substringAfterLast('/').substringAfterLast('\\')
                            val lower = baseName.lowercase()
                            if (lower.endsWith(".txt") && !baseName.contains("..")) {
                                val outFile = File(stageDir, "${System.nanoTime()}_${baseName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                                outFile.outputStream().use { out -> zis.copyTo(out) }
                                when {
                                    lower.contains("luatnhan") -> extractedLn.add(outFile)
                                    lower.contains("phienam") -> extractedPa.add(outFile)
                                    lower.contains("name") -> extractedNames.add(outFile)
                                    lower.contains("vietphrase") -> extractedVp.add(outFile)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: return@withContext DictImportSummary(displayName, emptyList(), 0, 0, "Không mở được file zip")

            if (extractedVp.isEmpty() && extractedNames.isEmpty() && extractedPa.isEmpty() && extractedLn.isEmpty()) {
                return@withContext DictImportSummary(
                    displayName, emptyList(), 0,
                    SystemClock.elapsedRealtime() - t0,
                    "Không tìm thấy VietPhrase / Names / PhienAm / LuatNhan (.txt) trong gói zip"
                )
            }

            val imported = mutableListOf<String>()
            var totalEntries = 0L

            backupDictFiles(dictDir, buildSet {
                if (extractedVp.isNotEmpty()) add("vietphrase.vpd")
                if (extractedNames.isNotEmpty()) {
                    add("global_names.vpd")
                    add(DictionaryBootstrap.NAMES_SOURCE_FILE)
                }
                if (extractedPa.isNotEmpty()) add("phienam.vpd")
                if (extractedLn.isNotEmpty()) add("luatnhan.txt")
            })

            if (cancelFlag.get()) {
                return@withContext DictImportSummary(displayName, imported, totalEntries, SystemClock.elapsedRealtime() - t0, "Đã hủy nhập từ điển")
            }
            if (extractedVp.isNotEmpty()) {
                // Prefer full VietPhrase.txt over VietPhraseOneMeaning.txt when both are present
                val chosen = extractedVp.firstOrNull { !it.name.lowercase().contains("onemeaning") }
                    ?: extractedVp.first()
                onProgress("Đang biên dịch VietPhrase → .vpd...", 0.35f)
                val vpVpd = File(dictDir, "vietphrase.vpd")
                val count = engine.nativeCompileTxtToVpd(chosen.absolutePath, vpVpd.absolutePath, true)
                if (count < 0) return@withContext DictImportSummary(displayName, imported, totalEntries, SystemClock.elapsedRealtime() - t0, "Lỗi biên dịch VietPhrase (code=$count)")
                imported.add("VP ($count)")
                totalEntries += count
            }

            if (cancelFlag.get()) {
                return@withContext DictImportSummary(displayName, imported, totalEntries, SystemClock.elapsedRealtime() - t0, "Đã hủy nhập từ điển")
            }
            if (extractedNames.isNotEmpty()) {
                onProgress("Đang gộp & biên dịch Names → .vpd...", 0.62f)
                val mergedNames = File(stageDir, "merged_names.txt")
                mergeTxtFilesUtf8(extractedNames, mergedNames)
                val gnVpd = File(dictDir, "global_names.vpd")
                val count = engine.nativeCompileTxtToVpd(mergedNames.absolutePath, gnVpd.absolutePath, false)
                if (count < 0) return@withContext DictImportSummary(displayName, imported, totalEntries, SystemClock.elapsedRealtime() - t0, "Lỗi biên dịch Names (code=$count)")
                runCatching { mergedNames.copyTo(File(dictDir, DictionaryBootstrap.NAMES_SOURCE_FILE), overwrite = true) }
                imported.add("Names ($count)")
                totalEntries += count
            }

            if (cancelFlag.get()) {
                return@withContext DictImportSummary(displayName, imported, totalEntries, SystemClock.elapsedRealtime() - t0, "Đã hủy nhập từ điển")
            }
            if (extractedPa.isNotEmpty()) {
                onProgress("Đang biên dịch Phiên Âm → .vpd...", 0.8f)
                val paVpd = File(dictDir, "phienam.vpd")
                val count = engine.nativeCompileTxtToVpd(extractedPa.first().absolutePath, paVpd.absolutePath, false)
                if (count < 0) return@withContext DictImportSummary(displayName, imported, totalEntries, SystemClock.elapsedRealtime() - t0, "Lỗi biên dịch Phiên Âm (code=$count)")
                imported.add("H-V ($count)")
                totalEntries += count
            }

            if (extractedLn.isNotEmpty()) {
                onProgress("Đang nạp Luật Nhân...", 0.9f)
                val lnTarget = File(dictDir, "luatnhan.txt")
                extractedLn.first().copyTo(lnTarget, overwrite = true)
                val rules = engine.nativeLoadLuatNhan(lnTarget.absolutePath)
                imported.add("Luật Nhân ($rules)")
            }

            onProgress("Đang ánh xạ mmap vào bộ nhớ...", 0.96f)
            engine.nativeLoadLayers(
                File(dictDir, "vietphrase.vpd").absolutePath,
                File(dictDir, "global_names.vpd").absolutePath,
                File(dictDir, "phienam.vpd").absolutePath
            )
            DictionaryBootstrap.setSourceLabel(context, displayName)
            onProgress("Hoàn tất!", 1f)

            DictImportSummary(
                sourceName = displayName,
                importedLayers = imported,
                totalEntries = totalEntries,
                elapsedMs = SystemClock.elapsedRealtime() - t0
            )
        } catch (t: Throwable) {
            DictImportSummary(
                sourceName = displayName,
                importedLayers = emptyList(),
                totalEntries = 0,
                elapsedMs = SystemClock.elapsedRealtime() - t0,
                error = t.message ?: "Lỗi giải nén zip"
            )
        } finally {
            stageDir.deleteRecursively()
        }
    }

    suspend fun importSingleTxt(
        context: Context,
        uri: Uri,
        layer: DictLayerType,
        engine: NativeVietPhraseEngine,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (message: String, progress: Float) -> Unit
    ): DictImportSummary = withContext(Dispatchers.IO) {
        val t0 = SystemClock.elapsedRealtime()
        val displayName = resolveDisplayName(context, uri, "${layer.name.lowercase()}.txt")
        val dictDir = DictionaryBootstrap.dictsDir(context)
        val tmpTxt = File(context.cacheDir, "single_import_${System.nanoTime()}.txt")

        try {
            onProgress("Đang đọc $displayName...", 0.2f)
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmpTxt.outputStream().use { out -> input.copyTo(out) }
            } ?: return@withContext DictImportSummary(displayName, emptyList(), 0, 0, "Không đọc được file")

            if (cancelFlag.get()) {
                return@withContext DictImportSummary(displayName, emptyList(), 0, SystemClock.elapsedRealtime() - t0, "Đã hủy nhập từ điển")
            }
            backupDictFiles(dictDir, when (layer) {
                DictLayerType.VIETPHRASE -> setOf("vietphrase.vpd")
                DictLayerType.GLOBAL_NAMES ->
                    setOf("global_names.vpd", DictionaryBootstrap.NAMES_SOURCE_FILE)
                DictLayerType.PHIEN_AM -> setOf("phienam.vpd")
                DictLayerType.LUAT_NHAN -> setOf("luatnhan.txt")
            })

            val count: Long
            when (layer) {
                DictLayerType.VIETPHRASE -> {
                    onProgress("Đang biên dịch VietPhrase → .vpd...", 0.55f)
                    val vpd = File(dictDir, "vietphrase.vpd")
                    count = engine.nativeCompileTxtToVpd(tmpTxt.absolutePath, vpd.absolutePath, true)
                }
                DictLayerType.GLOBAL_NAMES -> {
                    onProgress("Đang biên dịch Names → .vpd...", 0.55f)
                    val vpd = File(dictDir, "global_names.vpd")
                    count = engine.nativeCompileTxtToVpd(tmpTxt.absolutePath, vpd.absolutePath, false)
                    runCatching { tmpTxt.copyTo(File(dictDir, DictionaryBootstrap.NAMES_SOURCE_FILE), overwrite = true) }
                }
                DictLayerType.PHIEN_AM -> {
                    onProgress("Đang biên dịch Phiên Âm → .vpd...", 0.55f)
                    val vpd = File(dictDir, "phienam.vpd")
                    count = engine.nativeCompileTxtToVpd(tmpTxt.absolutePath, vpd.absolutePath, false)
                }
                DictLayerType.LUAT_NHAN -> {
                    onProgress("Đang nạp Luật Nhân...", 0.7f)
                    val lnTarget = File(dictDir, "luatnhan.txt")
                    tmpTxt.copyTo(lnTarget, overwrite = true)
                    count = engine.nativeLoadLuatNhan(lnTarget.absolutePath).toLong()
                }
            }

            if (count < 0) {
                return@withContext DictImportSummary(
                    displayName, emptyList(), 0,
                    SystemClock.elapsedRealtime() - t0,
                    "Biên dịch thất bại (code=$count)"
                )
            }

            if (layer != DictLayerType.LUAT_NHAN) {
                onProgress("Đang mmap lại từ điển...", 0.9f)
                engine.nativeLoadLayers(
                    File(dictDir, "vietphrase.vpd").absolutePath,
                    File(dictDir, "global_names.vpd").absolutePath,
                    File(dictDir, "phienam.vpd").absolutePath
                )
            }

            DictionaryBootstrap.setSourceLabel(context, "Tùy chỉnh · $displayName")
            onProgress("Hoàn tất!", 1f)

            DictImportSummary(
                sourceName = displayName,
                importedLayers = listOf("${layer.label} ($count)"),
                totalEntries = count,
                elapsedMs = SystemClock.elapsedRealtime() - t0
            )
        } catch (t: Throwable) {
            DictImportSummary(
                displayName, emptyList(), 0,
                SystemClock.elapsedRealtime() - t0,
                t.message ?: "Lỗi nhập file"
            )
        } finally {
            tmpTxt.delete()
        }
    }

    fun parseNamesTxtStream(input: InputStream): List<Pair<String, String>> {
        val raw = input.readBytes()
        val text = decodeUtfAuto(raw)
        val out = ArrayList<Pair<String, String>>()
        text.lineSequence().forEach { line ->
            val trimmed = line.trim().removePrefix("\uFEFF")
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//")) return@forEach
            val eq = trimmed.indexOf('=')
            if (eq <= 0) return@forEach
            val zh = trimmed.substring(0, eq).trim()
            val viRaw = trimmed.substring(eq + 1).trim()
            val vi = viRaw.substringBefore('/').trim()
            if (zh.isNotEmpty() && vi.isNotEmpty()) {
                out.add(zh to vi)
            }
        }
        return out
    }

    fun formatNamesTxt(pairs: List<Pair<String, String>>): String = buildString {
        for ((zh, vi) in pairs) {
            append(zh).append('=').append(vi).append("\r\n")
        }
    }

    private fun mergeTxtFilesUtf8(files: List<File>, target: File) {
        target.bufferedWriter(Charsets.UTF_8).use { writer ->
            for (f in files) {
                val text = decodeUtfAuto(f.readBytes())
                writer.write(text)
                if (!text.endsWith('\n')) writer.write("\n")
            }
        }
    }

    internal fun decodeUtfAuto(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16LE"))
        }
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) 3 else 0
        return String(bytes, offset, bytes.size - offset, Charsets.UTF_8)
    }
}
