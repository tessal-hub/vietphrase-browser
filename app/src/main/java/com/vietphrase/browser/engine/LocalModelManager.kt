package com.vietphrase.browser.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val description: String,
    val isRecommended: Boolean = false,
    val isTranslationSpecialist: Boolean = false
)

object LocalModelManager {
    val CATALOG: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "hy_mt_1_8b",
            displayName = "HY-MT1.5-1.8B (Q4_K_M · RAM 6 GB)",
            fileName = "HY-MT1.5-1.8B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/tencent/HY-MT1.5-1.8B-GGUF/resolve/main/HY-MT1.5-1.8B-Q4_K_M.gguf",
            approxSizeMb = 1081,
            description = "Khuyên dùng RAM 6 GB · Tencent chính chủ, chạy nhanh ~5 tok/s (~1.1 GB RAM)",
            isRecommended = true,
            isTranslationSpecialist = true
        ),
        LocalModelSpec(
            id = "hy_mt_1_8b_q6k",
            displayName = "HY-MT1.5-1.8B (Q6_K · RAM 6 GB nét hơn)",
            fileName = "HY-MT1.5-1.8B-Q6_K.gguf",
            downloadUrl = "https://huggingface.co/tencent/HY-MT1.5-1.8B-GGUF/resolve/main/HY-MT1.5-1.8B-Q6_K.gguf",
            approxSizeMb = 1406,
            description = "Tencent chính chủ · Lượng tử Q6_K giữ nghĩa chuẩn hơn Q4 (~1.5 GB RAM)",
            isTranslationSpecialist = true
        ),
        LocalModelSpec(
            id = "hy_mt_1_8b_q8",
            displayName = "HY-MT1.5-1.8B (Q8_0 · Chuẩn 8-bit)",
            fileName = "HY-MT1.5-1.8B-Q8_0.gguf",
            downloadUrl = "https://huggingface.co/tencent/HY-MT1.5-1.8B-GGUF/resolve/main/HY-MT1.5-1.8B-Q8_0.gguf",
            approxSizeMb = 1820,
            description = "Tencent chính chủ · Độ chính xác gần bản gốc FP16, cho máy RAM 6–8 GB",
            isTranslationSpecialist = true
        ),
        LocalModelSpec(
            id = "translategemma_4b",
            displayName = "TranslateGemma-4B-IT (Q4_K_M · RAM 8 GB+)",
            fileName = "translategemma-4b-it.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/translategemma-4b-it-GGUF/resolve/main/translategemma-4b-it.Q4_K_M.gguf",
            approxSizeMb = 2375,
            description = "Chuyên dịch của Google (Gemma 3 4B) · Văn phong tự nhiên hơn 1.8B (~3.2 GB RAM)",
            isTranslationSpecialist = true
        ),
        LocalModelSpec(
            id = "qwen3_4b",
            displayName = "Qwen3-4B (Q4_K_M · RAM 8 GB+)",
            fileName = "Qwen3-4B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
            approxSizeMb = 2382,
            description = "Alibaba chính chủ · Hiểu ngữ cảnh & tiếng lóng hiện đại/Qidian tốt (~3.2 GB RAM)"
        ),
        LocalModelSpec(
            id = "qwen25_3b",
            displayName = "Qwen2.5-3B-Instruct (Q4_K_M · RAM 8 GB+)",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
            approxSizeMb = 2007,
            description = "Alibaba chính chủ · Cân bằng giữa tốc độ và ngữ cảnh (~2.7 GB RAM)"
        ),
        LocalModelSpec(
            id = "hy_mt_7b",
            displayName = "HY-MT1.5-7B (Q4_K_M · RAM 12 GB+)",
            fileName = "HY-MT1.5-7B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/tencent/HY-MT1.5-7B-GGUF/resolve/main/HY-MT1.5-7B-Q4_K_M.gguf",
            approxSizeMb = 4410,
            description = "Tencent Flagship 7B · Chất lượng tiệm cận cloud, chỉ dành cho máy RAM 12 GB+",
            isTranslationSpecialist = true
        )
    )

    fun modelsDir(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }

    fun fileForSpec(context: Context, spec: LocalModelSpec): File =
        File(modelsDir(context), spec.fileName)

    fun partFileForSpec(context: Context, spec: LocalModelSpec): File =
        File(modelsDir(context), "${spec.fileName}.part")

    fun listInstalledFiles(context: Context): List<File> =
        modelsDir(context).listFiles { f -> f.isFile && f.name.endsWith(".gguf", ignoreCase = true) && f.length() > 10_000_000L }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun deleteModel(file: File): Boolean {
        return try {
            if (file.exists()) file.delete() else true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun downloadModel(
        context: Context,
        spec: LocalModelSpec,
        cancelFlag: AtomicBoolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val target = fileForSpec(context, spec)
        val part = partFileForSpec(context, spec)
        if (target.exists() && target.length() > 50_000_000L) {
            return@withContext Result.success(target)
        }

        val existing = if (part.exists()) part.length() else 0L
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(spec.downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "VietPhraseBrowser/2.2")
                if (existing > 0L) {
                    setRequestProperty("Range", "bytes=$existing-")
                }
            }

            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                if (code == 416) {
                    // Range already complete
                    if (part.exists()) part.renameTo(target)
                    return@withContext if (target.exists()) Result.success(target)
                    else Result.failure(IllegalStateException("HTTP 416"))
                }
                return@withContext Result.failure(IllegalStateException("HTTP $code khi tải ${spec.displayName}"))
            }

            val isResume = (code == HttpURLConnection.HTTP_PARTIAL && existing > 0L)
            val contentLen = conn.contentLengthLong
            val totalBytes = if (contentLen > 0L) {
                if (isResume) existing + contentLen else contentLen
            } else {
                spec.approxSizeMb.toLong() * 1024L * 1024L
            }

            var downloaded = if (isResume) existing else 0L
            onProgress(downloaded, totalBytes)

            conn.inputStream.use { input ->
                FileOutputStream(part, isResume).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var lastReportMs = 0L
                    while (!cancelFlag.get()) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 200L) {
                            lastReportMs = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (cancelFlag.get()) {
                return@withContext Result.failure(IllegalStateException("Đã tạm dừng tải"))
            }

            if (part.exists() && part.length() > 10_000_000L) {
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                onProgress(target.length(), target.length())
                Result.success(target)
            } else {
                Result.failure(IllegalStateException("File tải về chưa hoàn tất"))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            var fileName = "custom_model.gguf"
            var totalBytes = -1L
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                        if (!c.isNull(1)) totalBytes = c.getLong(1)
                    }
                }
            if (!fileName.endsWith(".gguf", ignoreCase = true)) {
                fileName = "$fileName.gguf"
            }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            val target = File(modelsDir(context), safeName)
            val tmp = File(modelsDir(context), "$safeName.part")

            var copied = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp, false).use { output ->
                    val buf = ByteArray(128 * 1024)
                    var lastReportMs = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        copied += n
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 200L) {
                            lastReportMs = now
                            onProgress(copied, totalBytes.coerceAtLeast(copied))
                        }
                    }
                    output.flush()
                }
            } ?: return@withContext Result.failure(IllegalStateException("Không mở được file .gguf"))

            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            Result.success(target)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
