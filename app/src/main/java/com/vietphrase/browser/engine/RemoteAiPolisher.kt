package com.vietphrase.browser.engine

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException

data class ProgressivePolishSummary(
    val paragraphs: List<String>,
    val usedAiChunks: Int,
    val totalChunks: Int,
    val totalBindings: Int,
    val fallbackReason: String? = null,
    val avgTokensPerSec: Double = 0.0
)

class RemoteApiException(
    val userMessageVi: String,
    val isFatal: Boolean,
    val httpCode: Int = 0
) : IllegalStateException(userMessageVi)

class RemoteAiPolisher(
    private val config: AiPolishConfig,
    private val callbackDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
) : TextPolisher {
    companion object {
        private const val TAG = "VP2AiPerf"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 25_000

        internal fun stripThinkingAndFences(raw: String): String {
            var s = raw.trim()
            s = s.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "").trim()
            val openThink = s.indexOf("<think>", ignoreCase = true)
            if (openThink >= 0) {
                s = s.substring(0, openThink).trim()
            }
            if (s.startsWith("```")) {
                s = s.replaceFirst(Regex("^```[a-zA-Z0-9_-]*\\s*"), "")
                if (s.endsWith("```")) s = s.removeSuffix("```")
                s = s.trim()
            }
            return s
        }

        internal fun extractErrorDetail(body: String): String {
            if (body.isBlank()) return ""
            return try {
                val obj = JSONObject(body)
                val errObj = obj.optJSONObject("error")
                val msg = errObj?.optString("message", "")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("message", "").takeIf { it.isNotBlank() }
                    ?: body
                msg.replace(Regex("\\s+"), " ").trim().take(180)
            } catch (_: Throwable) {
                body.replace(Regex("\\s+"), " ").trim().take(180)
            }
        }

        internal fun classifyHttpError(code: Int, body: String, model: String): RemoteApiException {
            val detail = extractErrorDetail(body)
            val suffix = if (detail.isNotBlank()) ": $detail" else ""
            return when (code) {
                400 -> RemoteApiException(
                    userMessageVi = "Yêu cầu API không hợp lệ (HTTP 400)$suffix",
                    isFatal = true,
                    httpCode = code
                )
                401, 403 -> RemoteApiException(
                    userMessageVi = "API key không hợp lệ hoặc bị từ chối (HTTP $code). Kiểm tra lại API key.",
                    isFatal = true,
                    httpCode = code
                )
                404 -> RemoteApiException(
                    userMessageVi = "Không tìm thấy model '$model' (HTTP 404). Kiểm tra lại tên model.",
                    isFatal = true,
                    httpCode = code
                )
                429 -> RemoteApiException(
                    userMessageVi = "Quá giới hạn tốc độ / hết hạn mức API (HTTP 429). Vui lòng thử lại sau.",
                    isFatal = true,
                    httpCode = code
                )
                in 500..599 -> RemoteApiException(
                    userMessageVi = "Máy chủ AI đang gặp lỗi (HTTP $code)$suffix",
                    isFatal = false,
                    httpCode = code
                )
                else -> RemoteApiException(
                    userMessageVi = "Lỗi API (HTTP $code)$suffix",
                    isFatal = code in 400..499,
                    httpCode = code
                )
            }
        }

        internal fun classifyThrowable(t: Throwable): RemoteApiException {
            if (t is RemoteApiException) return t
            return when (t) {
                is UnknownHostException, is ConnectException, is NoRouteToHostException -> RemoteApiException(
                    userMessageVi = "Không kết nối được máy chủ AI. Kiểm tra lại kết nối mạng.",
                    isFatal = true
                )
                is SSLException -> RemoteApiException(
                    userMessageVi = "Lỗi bảo mật SSL khi kết nối máy chủ AI.",
                    isFatal = true
                )
                is SocketTimeoutException -> RemoteApiException(
                    userMessageVi = "Máy chủ AI phản hồi quá lâu (hết thời gian chờ).",
                    isFatal = false
                )
                else -> RemoteApiException(
                    userMessageVi = t.message?.take(180) ?: "Lỗi gọi API AI",
                    isFatal = false
                )
            }
        }

        /**
         * Resiliently restores [VP_N0]..[VP_Nk] placeholders even if the LLM drops brackets or inserts a space,
         * and accepts chunks where the LLM already wrote the exact Vietnamese name directly.
         */
        internal fun restoreLockedNames(candidate: String, bindings: List<NameBinding>): String? {
            if (bindings.isEmpty()) return candidate
            var restored = candidate
            var missingCount = 0
            for (b in bindings) {
                if (restored.contains(b.token)) {
                    restored = restored.replace(b.token, b.vi)
                    continue
                }
                // Handle minor bracket/space drift like "VP_N0" or "[VP_N 0]"
                val numMatch = Regex("\\[VP_N(\\d+)]").matchEntire(b.token)
                val looseRegex = if (numMatch != null) {
                    val idx = numMatch.groupValues[1]
                    Regex("\\[?\\s*VP_N\\s*$idx\\s*]?")
                } else null
                if (looseRegex != null && looseRegex.containsMatchIn(restored)) {
                    restored = restored.replace(looseRegex, Regex.escapeReplacement(b.vi))
                    continue
                }
                // If model already emitted the exact Vietnamese name directly, don't reject!
                if (b.vi.isNotBlank() && restored.contains(b.vi, ignoreCase = true)) {
                    continue
                }
                missingCount++
            }
            // Reject only if a majority of locked names were lost (or single binding lost completely)
            val maxAllowedMissing = if (bindings.size <= 2) 0 else (bindings.size / 3)
            return if (missingCount > maxAllowedMissing) null else restored
        }

        /**
         * Locks StoryNames / multi-char GlobalNames directly inside the Simplified Chinese paragraph
         * so remote LLMs (Gemini / DeepSeek / GPT) translate directly from rich Chinese source
         * rather than guessing from a rough VietPhrase draft.
         */
        internal fun lockChineseWithBindings(
            simpZh: String,
            bindings: List<NameBinding>
        ): String {
            if (bindings.isEmpty() || simpZh.isEmpty()) return simpZh
            var out = simpZh
            val sorted = bindings.filter { it.zh.isNotEmpty() }.sortedByDescending { it.zh.length }
            for (b in sorted) {
                if (out.contains(b.zh)) {
                    out = out.replace(b.zh, b.token)
                }
            }
            return out
        }

        /**
         * Parses numbered markers <<1>> ... <<N>> first, falling back to blank-line and newline splitting.
         */
        internal fun splitPolishedParagraphs(text: String, expectedCount: Int): List<String>? {
            val cleaned = stripThinkingAndFences(text)
            if (cleaned.isBlank()) return null
            if (expectedCount <= 1) {
                val stripped = cleaned.replaceFirst(Regex("^<<\\s*1\\s*>>\\s*"), "").trim()
                return if (stripped.isNotBlank()) listOf(stripped) else null
            }

            // 1. Try explicit <<1>> .. <<N>> markers
            val markerRegex = Regex("<<\\s*(\\d+)\\s*>>")
            val matches = markerRegex.findAll(cleaned).toList()
            if (matches.size == expectedCount) {
                val parsed = ArrayList<String>(expectedCount)
                for (i in matches.indices) {
                    val start = matches[i].range.last + 1
                    val end = if (i + 1 < matches.size) matches[i + 1].range.first else cleaned.length
                    val piece = cleaned.substring(start, end).trim()
                    if (piece.isEmpty()) {
                        parsed.clear()
                        break
                    }
                    parsed.add(piece)
                }
                if (parsed.size == expectedCount) return parsed
            }

            // Remove stray markers before fallback splitting
            val noMarkers = cleaned.replace(markerRegex, "").trim()

            // 2. Fallback: blank-line split
            val byBlank = noMarkers.split(Regex("\\n{2,}"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (byBlank.size == expectedCount) return byBlank

            // 3. Fallback: single-newline split
            val byLine = noMarkers.split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (byLine.size == expectedCount) return byLine

            return null
        }
    }

    override val id: String = "remote_${config.provider.name.lowercase()}"

    override suspend fun polish(lockedText: String, hint: PolishContext): Result<String> =
        withContext(Dispatchers.IO) {
            if (config.provider == AiProvider.LOCAL_OFFLINE) {
                return@withContext Result.failure(
                    RemoteApiException("Chế độ Offline phải dùng LocalAiPolisher", isFatal = true)
                )
            }
            if (config.apiKey.isBlank()) {
                return@withContext Result.failure(
                    RemoteApiException(
                        "Chưa nhập API key (${config.provider.label}). Vào Tủ → Từ điển để cấu hình.",
                        isFatal = true
                    )
                )
            }
            if (lockedText.isBlank()) {
                return@withContext Result.success(lockedText)
            }

            val sysPrompt = buildSystemPrompt(hint)
            try {
                val output = when (config.provider) {
                    AiProvider.GEMINI -> callGemini(sysPrompt, lockedText)
                    AiProvider.OPENAI_COMPATIBLE -> callOpenAiCompatible(sysPrompt, lockedText)
                    AiProvider.LOCAL_OFFLINE -> throw RemoteApiException(
                        "Chế độ Offline phải dùng LocalAiPolisher",
                        isFatal = true
                    )
                }
                val cleaned = stripThinkingAndFences(output)
                if (cleaned.isBlank()) {
                    Result.failure(RemoteApiException("AI trả về chuỗi rỗng", isFatal = false))
                } else {
                    Result.success(cleaned)
                }
            } catch (t: Throwable) {
                Result.failure(classifyThrowable(t))
            }
        }

    suspend fun polishParagraphsProgressively(
        engine: NativeVietPhraseEngine,
        origParagraphs: List<String>,
        fallbackVpParagraphs: List<String>,
        preset: AiGenrePreset = config.genrePreset,
        storyNamesHint: List<Pair<String, String>> = emptyList(),
        chunkSize: Int = 8,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgressStatus: suspend (String) -> Unit = {},
        onChunkDone: suspend (updatedParagraphs: List<String>, doneChunks: Int, totalChunks: Int, bindingsSoFar: Int) -> Unit
    ): ProgressivePolishSummary = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            val msg = "Chưa nhập API key (${config.provider.label}). Vào Tủ → Từ điển để cấu hình."
            return@withContext ProgressivePolishSummary(
                paragraphs = fallbackVpParagraphs,
                usedAiChunks = 0,
                totalChunks = 1,
                totalBindings = 0,
                fallbackReason = msg
            )
        }
        if (origParagraphs.isEmpty()) {
            return@withContext ProgressivePolishSummary(
                paragraphs = fallbackVpParagraphs,
                usedAiChunks = 0,
                totalChunks = 0,
                totalBindings = 0,
                fallbackReason = "Không có đoạn văn để dịch"
            )
        }

        val effectiveChunkSize = chunkSize.coerceIn(1, 12)
        val result = ArrayList(fallbackVpParagraphs)
        val totalChunks = ((origParagraphs.size + effectiveChunkSize - 1) / effectiveChunkSize).coerceAtLeast(1)
        var usedChunks = 0
        var totalBindings = 0
        var consecutiveErrors = 0
        var prevTranslatedTail = ""
        var lastError: String? = null
        val modelDisplay = config.model.ifBlank { config.provider.defaultModel }

        withContext(callbackDispatcher) {
            onProgressStatus("Đang gửi cụm 1/$totalChunks tới $modelDisplay...")
        }

        for (c in 0 until totalChunks) {
            if (cancelFlag.get()) {
                lastError = "Đã dừng theo yêu cầu"
                break
            }

            val from = c * effectiveChunkSize
            val to = (from + effectiveChunkSize).coerceAtMost(origParagraphs.size)
            val slice = origParagraphs.subList(from, to)

            // Lock names directly on Chinese source per paragraph with shared [VP_N0].. tokens
            val lockedParas = ArrayList<String>(slice.size)
            val chunkBindings = ArrayList<NameBinding>()
            val zhToToken = LinkedHashMap<String, String>()
            for (p in slice) {
                val simpZh = engine.toSimplified(p)
                val locked = engine.lockNames(simpZh)
                val mappedBindings = ArrayList<NameBinding>(locked.bindings.size)
                for (b in locked.bindings) {
                    val globalToken = zhToToken.getOrPut(b.zh) {
                        val tok = "[VP_N${chunkBindings.size}]"
                        chunkBindings.add(NameBinding(tok, b.zh, b.vi))
                        tok
                    }
                    mappedBindings.add(NameBinding(globalToken, b.zh, b.vi))
                }
                val hasCjk = simpZh.any { ch -> ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF }
                val text = if (hasCjk) lockChineseWithBindings(simpZh, mappedBindings) else p
                lockedParas.add(text)
            }
            totalBindings += chunkBindings.size

            val bodyLines = if (lockedParas.size > 1) {
                lockedParas.mapIndexed { idx, lp -> "<<${idx + 1}>> $lp" }.joinToString("\n\n")
            } else {
                lockedParas[0]
            }
            val promptBody = if (prevTranslatedTail.isNotBlank()) {
                "[Ngữ cảnh đoạn trước (chỉ tham khảo mạch truyện, KHÔNG dịch lại): $prevTranslatedTail]\n\n$bodyLines"
            } else {
                bodyLines
            }

            val t0 = System.currentTimeMillis()
            val resp = polish(
                promptBody,
                PolishContext(
                    genreHint = preset.label,
                    genreGuide = preset.styleGuide,
                    storyNamesHint = storyNamesHint.take(30),
                    lockedBindingsCount = chunkBindings.size
                )
            )
            val elapsedMs = System.currentTimeMillis() - t0

            if (cancelFlag.get()) {
                lastError = "Đã dừng theo yêu cầu"
                break
            }

            var abortFast = false
            resp.fold(
                onSuccess = { candidate ->
                    consecutiveErrors = 0
                    val restored = restoreLockedNames(candidate, chunkBindings)
                    if (restored != null) {
                        val split = splitPolishedParagraphs(restored, slice.size)
                        if (split != null && split.size == slice.size) {
                            for (i in slice.indices) {
                                result[from + i] = split[i]
                            }
                            prevTranslatedTail = split.lastOrNull()?.takeLast(140) ?: prevTranslatedTail
                            usedChunks++
                            Log.i(TAG, "Remote chunk ${c + 1}/$totalChunks OK model=$modelDisplay ms=$elapsedMs paras=${slice.size}")
                        } else {
                            lastError = "AI gộp/tách lệch số đoạn ở cụm ${c + 1}"
                            Log.w(TAG, "Remote chunk ${c + 1}/$totalChunks REJECTED: paragraph count mismatch (expected=${slice.size})")
                        }
                    } else {
                        lastError = "AI làm mất mã khóa Name ở cụm ${c + 1}"
                        Log.w(TAG, "Remote chunk ${c + 1}/$totalChunks REJECTED: missing locked name tokens (bindings=${chunkBindings.size})")
                    }
                },
                onFailure = { err ->
                    val apiErr = classifyThrowable(err)
                    lastError = apiErr.userMessageVi
                    consecutiveErrors++
                    Log.e(TAG, "Remote chunk ${c + 1}/$totalChunks FAILED fatal=${apiErr.isFatal} ms=$elapsedMs err=${apiErr.userMessageVi}")
                    if (apiErr.isFatal || consecutiveErrors >= 2) {
                        abortFast = true
                    }
                }
            )

            if (abortFast) break

            val secStr = String.format(java.util.Locale.US, "%.1f", elapsedMs / 1000.0)
            val snap = ArrayList(result)
            withContext(callbackDispatcher) {
                onChunkDone(snap, c + 1, totalChunks, totalBindings)
                onProgressStatus("Dịch AI ($modelDisplay): cụm ${c + 1}/$totalChunks (${secStr}s)")
            }
        }

        ProgressivePolishSummary(
            paragraphs = result,
            usedAiChunks = usedChunks,
            totalChunks = totalChunks,
            totalBindings = totalBindings,
            fallbackReason = if (usedChunks < totalChunks) lastError else null
        )
    }

    private fun buildSystemPrompt(hint: PolishContext): String {
        val styleLine = hint.genreGuide.ifBlank { config.genrePreset.styleGuide }
        val namesSection = if (hint.storyNamesHint.isNotEmpty()) {
            val lines = hint.storyNamesHint.take(25).joinToString(", ") { "${it.first}=${it.second}" }
            "\nThuật ngữ/Tên riêng tham khảo: $lines"
        } else ""
        val extra = if (config.customPrompt.isNotBlank()) "\n${config.customPrompt}" else ""
        return """
            Bạn là dịch giả tiểu thuyết mạng Trung -> Việt xuất sắc (giỏi Hán–Việt, thành ngữ, khẩu ngữ đối thoại và văn phong tự nhiên như bản dịch xuất bản).
            Hãy dịch trực tiếp các đoạn tiếng Trung (hoặc giữ nguyên văn cảnh nếu đã có bản nháp) sang tiếng Việt mượt mà, giàu cảm xúc, giữ trọn sắc thái và ý gốc.
            Phong cách thể loại (${hint.genreHint}): $styleLine$namesSection
            QUY TẮC BẮT BUỘC:
            1. TUYỆT ĐỐI giữ nguyên mọi mã placeholder dạng [VP_N0], [VP_N1]... đúng vị trí ngữ pháp tiếng Việt; không sửa, không xóa, không dịch mã.
            2. Giữ ĐÚNG các thẻ đánh số đoạn <<1>>, <<2>>... (nếu có) và đúng số lượng đoạn văn, ngăn cách bằng 1 dòng trống (\n\n). Không dịch lại phần [Ngữ cảnh đoạn trước].
            3. Chỉ xuất bản dịch tiếng Việt hoàn chỉnh — không chèn chữ Hán thừa, không giải thích hay bình luận thêm.$extra
        """.trimIndent()
    }

    private fun callGemini(systemPrompt: String, userText: String): String {
        val model = config.model.ifBlank { AiProvider.GEMINI.defaultModel }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${config.apiKey.trim()}"
        val genConfig = JSONObject().apply {
            put("temperature", 0.35)
            // Disable hidden chain-of-thought on 2.5-flash / 2.5-flash-lite so latency drops from ~20s to ~1-2s
            if (model.contains("2.5-flash", ignoreCase = true)) {
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }
        val safetyCategories = listOf(
            "HARM_CATEGORY_HARASSMENT",
            "HARM_CATEGORY_HATE_SPEECH",
            "HARM_CATEGORY_SEXUALLY_EXPLICIT",
            "HARM_CATEGORY_DANGEROUS_CONTENT"
        )
        val safetyArr = JSONArray().apply {
            for (cat in safetyCategories) {
                put(JSONObject().put("category", cat).put("threshold", "BLOCK_NONE"))
            }
        }
        val body = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userText)))
            }))
            put("generationConfig", genConfig)
            put("safetySettings", safetyArr)
        }

        val raw = postJson(endpoint, body.toString(), emptyMap(), model)
        val obj = JSONObject(raw)
        val candidates = obj.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val blockReason = obj.optJSONObject("promptFeedback")?.optString("blockReason", "") ?: ""
            if (blockReason.isNotBlank()) {
                throw RemoteApiException("Gemini chặn nội dung ($blockReason)", isFatal = false)
            }
            throw RemoteApiException("Gemini không trả về kết quả", isFatal = false)
        }
        val first = candidates.getJSONObject(0)
        val parts = first.optJSONObject("content")?.optJSONArray("parts")
        if (parts == null || parts.length() == 0) {
            val finishReason = first.optString("finishReason", "")
            throw RemoteApiException(
                if (finishReason.isNotBlank()) "Gemini dừng phản hồi ($finishReason)" else "Gemini trả về nội dung trống",
                isFatal = false
            )
        }
        return buildString {
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.optBoolean("thought", false)) continue
                append(part.optString("text", ""))
            }
        }
    }

    private fun callOpenAiCompatible(systemPrompt: String, userText: String): String {
        val base = config.baseUrl.trimEnd('/').ifBlank { AiProvider.OPENAI_COMPATIBLE.defaultBaseUrl }
        val endpoint = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val model = config.model.ifBlank { AiProvider.OPENAI_COMPATIBLE.defaultModel }
        val body = JSONObject().apply {
            put("model", model)
            put("temperature", 0.35)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userText))
            })
        }

        val raw = postJson(
            endpoint,
            body.toString(),
            mapOf("Authorization" to "Bearer ${config.apiKey.trim()}"),
            model
        )
        val obj = JSONObject(raw)
        val choices = obj.optJSONArray("choices")
        if (choices == null || choices.length() == 0) {
            val errMsg = obj.optJSONObject("error")?.optString("message", "") ?: ""
            throw RemoteApiException(
                if (errMsg.isNotBlank()) "Lỗi API: $errMsg" else "OpenAI API không trả về kết quả",
                isFatal = errMsg.isNotBlank()
            )
        }
        return choices.getJSONObject(0).optJSONObject("message")?.optString("content", "") ?: ""
    }

    private fun postJson(
        urlStr: String,
        jsonBody: String,
        headers: Map<String, String>,
        model: String
    ): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            for ((k, v) in headers) setRequestProperty(k, v)
        }
        try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
            if (code !in 200..299) {
                throw classifyHttpError(code, resp, model)
            }
            return resp
        } finally {
            conn.disconnect()
        }
    }
}
