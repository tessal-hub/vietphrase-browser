package com.vietphrase.browser.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class ProgressivePolishSummary(
    val paragraphs: List<String>,
    val usedAiChunks: Int,
    val totalChunks: Int,
    val totalBindings: Int,
    val fallbackReason: String? = null
)

class RemoteAiPolisher(
    private val config: AiPolishConfig
) : TextPolisher {
    override val id: String = "remote_${config.provider.name.lowercase()}"

    override suspend fun polish(lockedText: String, hint: PolishContext): Result<String> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) {
                return@withContext Result.failure(IllegalStateException("Chưa nhập API key cho AI Polish"))
            }
            if (lockedText.isBlank()) {
                return@withContext Result.success(lockedText)
            }

            val sysPrompt = buildSystemPrompt(hint)
            try {
                val output = when (config.provider) {
                    AiProvider.GEMINI -> callGemini(sysPrompt, lockedText)
                    AiProvider.OPENAI_COMPATIBLE -> callOpenAiCompatible(sysPrompt, lockedText)
                    AiProvider.LOCAL_OFFLINE -> throw IllegalStateException("Local offline provider phải dùng LocalAiPolisher")
                }
                if (output.isBlank()) {
                    Result.failure(IllegalStateException("AI trả về chuỗi rỗng"))
                } else {
                    Result.success(output.trim())
                }
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun polishParagraphsProgressively(
        engine: NativeVietPhraseEngine,
        origParagraphs: List<String>,
        fallbackVpParagraphs: List<String>,
        preset: AiGenrePreset = config.genrePreset,
        storyNamesHint: List<Pair<String, String>> = emptyList(),
        chunkSize: Int = 5,
        onChunkDone: suspend (updatedParagraphs: List<String>, doneChunks: Int, totalChunks: Int, bindingsSoFar: Int) -> Unit
    ): ProgressivePolishSummary {
        val result = ArrayList(fallbackVpParagraphs)
        val totalChunks = ((origParagraphs.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        var usedChunks = 0
        var totalBindings = 0
        var lastError: String? = null

        for (c in 0 until totalChunks) {
            val from = c * chunkSize
            val to = (from + chunkSize).coerceAtMost(origParagraphs.size)
            val slice = origParagraphs.subList(from, to)
            val locked = engine.lockNames(slice.joinToString("\n\n"))
            totalBindings += locked.bindings.size

            val resp = polish(
                locked.lockedText,
                PolishContext(
                    genreHint = preset.label,
                    genreGuide = preset.styleGuide,
                    storyNamesHint = storyNamesHint.take(30),
                    lockedBindingsCount = locked.bindings.size
                )
            )
            resp.fold(
                onSuccess = { candidate ->
                    var restored: String? = candidate
                    for (b in locked.bindings) {
                        if (restored == null || !restored.contains(b.token)) {
                            restored = null
                            break
                        }
                        restored = restored.replace(b.token, b.vi)
                    }
                    if (restored != null) {
                        val split = restored.split(Regex("\\n{2,}"))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        if (split.size == slice.size) {
                            for (i in slice.indices) {
                                result[from + i] = split[i]
                            }
                            usedChunks++
                        } else if (slice.size == 1) {
                            result[from] = restored.trim()
                            usedChunks++
                        } else {
                            // Try single-newline split if model collapsed blank lines
                            val singleSplit = restored.split('\n')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                            if (singleSplit.size == slice.size) {
                                for (i in slice.indices) {
                                    result[from + i] = singleSplit[i]
                                }
                                usedChunks++
                            } else {
                                lastError = "AI gộp/tách lệch số đoạn (${singleSplit.size}/${slice.size})"
                            }
                        }
                    } else {
                        lastError = "AI làm mất mã khóa Name"
                    }
                },
                onFailure = { err ->
                    lastError = err.message ?: "Lỗi gọi API"
                }
            )
            onChunkDone(ArrayList(result), c + 1, totalChunks, totalBindings)
        }
        return ProgressivePolishSummary(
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
            val lines = hint.storyNamesHint.take(30).joinToString(", ") { "${it.first}=${it.second}" }
            "\nThuật ngữ/Tên riêng tham khảo: $lines"
        } else ""
        val extra = if (config.customPrompt.isNotBlank()) "\n${config.customPrompt}" else ""
        return """
            Bạn là biên tập viên tiểu thuyết mạng Trung -> Việt chuyên nghiệp.
            Hãy biên tập lại văn bản convert tiếng Việt sau cho trôi chảy, tự nhiên, giữ nguyên nghĩa gốc.
            Phong cách thể loại (${hint.genreHint}): $styleLine$namesSection
            QUY TẮC BẮT BUỘC:
            1. TUYỆT ĐỐI giữ nguyên mọi mã placeholder dạng [VP_N0], [VP_N1], [VP_N2]... không sửa, không xóa, không dịch.
            2. Giữ ĐÚNG số lượng đoạn văn và ngăn cách mỗi đoạn bằng đúng 1 dòng trống (\n\n).
            3. Chỉ trả về văn bản đã biên tập, không giải thích thêm.$extra
        """.trimIndent()
    }

    private fun callGemini(systemPrompt: String, userText: String): String {
        val model = config.model.ifBlank { AiProvider.GEMINI.defaultModel }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${config.apiKey.trim()}"
        val body = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userText)))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.35)
            })
        }

        val raw = postJson(endpoint, body.toString(), mapOf())
        val obj = JSONObject(raw)
        val candidates = obj.optJSONArray("candidates")
            ?: throw IllegalStateException("Phản hồi Gemini không hợp lệ")
        if (candidates.length() == 0) throw IllegalStateException("Gemini không trả về kết quả")
        val parts = candidates.getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
        return buildString {
            for (i in 0 until parts.length()) {
                append(parts.getJSONObject(i).optString("text", ""))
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
            mapOf("Authorization" to "Bearer ${config.apiKey.trim()}")
        )
        val obj = JSONObject(raw)
        val choices = obj.optJSONArray("choices")
            ?: throw IllegalStateException("Phản hồi OpenAI API không hợp lệ")
        if (choices.length() == 0) throw IllegalStateException("OpenAI API không trả về kết quả")
        return choices.getJSONObject(0).getJSONObject("message").optString("content", "")
    }

    private fun postJson(urlStr: String, jsonBody: String, headers: Map<String, String>): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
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
                val snippet = resp.take(220)
                throw IllegalStateException("HTTP $code: $snippet")
            }
            return resp
        } finally {
            conn.disconnect()
        }
    }
}
