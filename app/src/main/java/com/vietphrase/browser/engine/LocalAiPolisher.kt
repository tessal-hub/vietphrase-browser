package com.vietphrase.browser.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class LocalAiPolisher(
    private val llama: LocalLlamaEngine,
    private val config: AiPolishConfig
) {
    private val modelLabel: String
        get() = File(config.localModelPath).name.ifBlank { "Local GGUF" }

    private val isHyMtModel: Boolean
        get() {
            val low = (modelLabel + " " + llama.getModelDesc()).lowercase()
            return low.contains("hy-mt") || low.contains("hymt") || low.contains("hunyuan")
        }

    private val isQwen3Model: Boolean
        get() {
            val low = (modelLabel + " " + llama.getModelDesc()).lowercase()
            return low.contains("qwen3")
        }

    suspend fun ensureModelLoaded(nCtx: Int = 768): Result<Unit> = withContext(Dispatchers.IO) {
        val path = config.localModelPath.trim()
        if (path.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Chưa chọn file model .gguf"))
        }
        val f = File(path)
        if (!f.exists() || f.length() < 10_000_000L) {
            return@withContext Result.failure(IllegalStateException("File model không tồn tại: ${f.name}"))
        }
        if (llama.isLoaded() && llama.getLoadedPath() == path) {
            return@withContext Result.success(Unit)
        }
        val ok = llama.loadModel(path, nCtx = nCtx, nThreads = config.localThreads)
        if (ok) Result.success(Unit)
        else Result.failure(IllegalStateException(llama.lastError ?: "Không nạp được model offline"))
    }

    suspend fun polishParagraphsProgressively(
        vpEngine: NativeVietPhraseEngine,
        origParagraphs: List<String>,
        fallbackVpParagraphs: List<String>,
        preset: AiGenrePreset = config.genrePreset,
        storyNamesHint: List<Pair<String, String>> = emptyList(),
        chunkSize: Int = 1,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        thermalLevelProvider: () -> ThermalLevel = { ThermalLevel.NORMAL },
        onThermalNotice: suspend (String) -> Unit = {},
        onChunkDone: suspend (
            updatedParagraphs: List<String>,
            doneChunks: Int,
            totalChunks: Int,
            bindingsSoFar: Int
        ) -> Unit
    ): ProgressivePolishSummary = withContext(Dispatchers.IO) {
        val loadRes = ensureModelLoaded()
        if (loadRes.isFailure) {
            return@withContext ProgressivePolishSummary(
                paragraphs = fallbackVpParagraphs,
                usedAiChunks = 0,
                totalChunks = 1,
                totalBindings = 0,
                fallbackReason = loadRes.exceptionOrNull()?.message ?: "Không nạp được model"
            )
        }

        val result = ArrayList(fallbackVpParagraphs)
        val totalChunks = ((origParagraphs.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        var usedChunks = 0
        var totalBindings = 0
        var lastError: String? = null
        val useHyMt = isHyMtModel
        val useQwen3 = isQwen3Model

        for (c in 0 until totalChunks) {
            if (cancelFlag.get()) {
                lastError = "Đã dừng theo yêu cầu"
                break
            }

            if (c > 0) {
                val tLevel = thermalLevelProvider()
                val cooldownMs = ThermalGuard.recommendedCooldownMs(tLevel)
                if (cooldownMs > 0L) {
                    val notice = if (tLevel == ThermalLevel.SEVERE) {
                        "Máy đang nóng, tạm nghỉ ${cooldownMs / 1000.0}s bảo vệ CPU..."
                    } else {
                        "Máy hơi ấm, tự nghỉ ngắn bảo vệ CPU..."
                    }
                    onThermalNotice(notice)
                    delay(cooldownMs)
                    if (cancelFlag.get()) {
                        lastError = "Đã dừng theo yêu cầu"
                        break
                    }
                }
            }

            val from = c * chunkSize
            val to = (from + chunkSize).coerceAtMost(origParagraphs.size)
            val sliceZh = origParagraphs.subList(from, to)
            val sliceVp = fallbackVpParagraphs.subList(from, to)

            val joinedZh = sliceZh.joinToString("\n")
            val simpZh = vpEngine.toSimplified(joinedZh)
            val joinedVp = sliceVp.joinToString("\n")
            val locked = vpEngine.lockNames(simpZh)
            val termPairs = LinkedHashMap<String, String>()
            for (b in locked.bindings) {
                termPairs[b.zh] = b.vi
            }
            for ((k, v) in storyNamesHint) {
                val simpK = vpEngine.toSimplified(k)
                if (simpZh.contains(simpK) || joinedZh.contains(k)) termPairs[simpK] = v
            }
            totalBindings += termPairs.size

            val (sysPrompt, userPrompt) = if (useHyMt) {
                buildHyMtPrompt(simpZh, preset, termPairs)
            } else {
                buildInstructPrompt(simpZh, joinedVp, preset, termPairs, useQwen3)
            }

            val maxTok = (joinedZh.length * 2 + 48).coerceIn(96, 384)
            val rawOut = llama.generateChat(
                systemPrompt = sysPrompt,
                userPrompt = userPrompt,
                maxTokens = maxTok,
                temperature = if (useHyMt) 0.0f else 0.20f
            )

            if (cancelFlag.get()) {
                lastError = "Đã dừng theo yêu cầu"
                break
            }

            val cleaned = cleanModelOutput(rawOut)
            val tooLong = cleaned.length > (joinedVp.length * 3.5).toInt().coerceAtLeast(240)
            if (cleaned.isNotBlank() && !isMostlyCjk(cleaned) && !tooLong) {
                if (sliceZh.size == 1) {
                    result[from] = cleaned.replace(Regex("\\s*\\n+\\s*"), " ").trim()
                    usedChunks++
                } else {
                    val parsed = splitBackToParagraphs(cleaned, sliceZh.size)
                    if (parsed != null) {
                        for (i in sliceZh.indices) {
                            val candidate = parsed[i].trim()
                            if (candidate.isNotEmpty() && !isMostlyCjk(candidate)) {
                                result[from + i] = candidate
                            }
                        }
                        usedChunks++
                    } else {
                        lastError = "Model gộp/lệch số đoạn ở cụm ${c + 1}"
                    }
                }
            } else if (cleaned.isBlank()) {
                lastError = llama.lastError ?: "Model trả về chuỗi rỗng"
            } else if (tooLong) {
                lastError = "Bản dịch AI quá dài, giữ VP 2.2 đoạn ${c + 1}"
            } else {
                lastError = "Model trả về nhiều chữ Trung gốc"
            }

            onChunkDone(ArrayList(result), c + 1, totalChunks, totalBindings)
        }

        ProgressivePolishSummary(
            paragraphs = result,
            usedAiChunks = usedChunks,
            totalChunks = totalChunks,
            totalBindings = totalBindings,
            fallbackReason = if (usedChunks < totalChunks) lastError else null
        )
    }

    private fun presetGlossaryFor(preset: AiGenrePreset): List<Pair<String, String>> = when (preset) {
        AiGenrePreset.XIANXIA -> listOf(
            "他" to "hắn",
            "她" to "nàng",
            "你" to "ngươi",
            "我" to "ta",
            "他们" to "bọn họ",
            "我们" to "chúng ta",
            "老人" to "lão nhân",
            "老者" to "lão giả",
            "宗主" to "tông chủ",
            "长老" to "trưởng lão",
            "弟子" to "đệ tử",
            "前辈" to "tiền bối",
            "晚辈" to "vãn bối",
            "道友" to "đạo hữu",
            "师父" to "sư phụ",
            "师兄" to "sư huynh",
            "师姐" to "sư tỷ",
            "修炼一途" to "con đường tu luyện",
            "修炼" to "tu luyện",
            "突破" to "đột phá",
            "境界" to "cảnh giới",
            "根基" to "căn cơ",
            "灵气" to "linh khí",
            "灵力" to "linh lực",
            "功法" to "công pháp",
            "法宝" to "pháp bảo",
            "丹药" to "đan dược",
            "长剑" to "trường kiếm",
            "雷电" to "lôi điện"
        )
        AiGenrePreset.WUXIA -> listOf(
            "他" to "hắn",
            "她" to "nàng",
            "你" to "các hạ",
            "我" to "tại hạ",
            "老人" to "lão giả",
            "宗主" to "chưởng môn",
            "江湖" to "giang hồ",
            "内力" to "nội lực",
            "轻功" to "khinh công",
            "长剑" to "trường kiếm"
        )
        AiGenrePreset.URBAN -> listOf(
            "他" to "anh ta",
            "她" to "cô ấy",
            "你" to "cậu",
            "我" to "tôi"
        )
        AiGenrePreset.SCIFI -> listOf(
            "他" to "anh ta",
            "她" to "cô ấy",
            "星际" to "liên sao",
            "飞船" to "phi thuyền",
            "机甲" to "cơ giáp"
        )
    }

    /**
     * Native Tencent HY-MT1.5 prompt format with StoryNames + preset terminology intervention.
     */
    private fun buildHyMtPrompt(
        sourceZh: String,
        preset: AiGenrePreset,
        terms: Map<String, String>
    ): Pair<String, String> {
        val merged = LinkedHashMap<String, String>()
        merged.putAll(terms)
        for ((zh, vi) in presetGlossaryFor(preset)) {
            if (sourceZh.contains(zh) && !merged.containsKey(zh)) {
                merged[zh] = vi
            }
        }

        val sb = StringBuilder()
        if (merged.isNotEmpty()) {
            sb.append("参考下面的翻译：\n")
            merged.entries.take(20).forEach { (zh, vi) ->
                sb.append(zh).append(" 翻译成 ").append(vi).append('\n')
            }
            sb.append('\n')
        }
        sb.append("将以下文本翻译为越南语，注意只需要输出翻译后的结果，不要额外解释：\n\n")
        sb.append(sourceZh)
        return "" to sb.toString()
    }

    private fun buildInstructPrompt(
        sourceZh: String,
        @Suppress("UNUSED_PARAMETER") vpDraft: String,
        preset: AiGenrePreset,
        terms: Map<String, String>,
        isQwen3: Boolean
    ): Pair<String, String> {
        val merged = LinkedHashMap<String, String>()
        merged.putAll(terms)
        for ((zh, vi) in presetGlossaryFor(preset)) {
            if (sourceZh.contains(zh) && !merged.containsKey(zh)) {
                merged[zh] = vi
            }
        }
        val styleHint = when (preset) {
            AiGenrePreset.XIANXIA ->
                "Style: Vietnamese Xianxia novel prose (hán-việt mượt; use ta/ngươi/hắn/nàng, never anh ta/bạn)."
            AiGenrePreset.WUXIA ->
                "Style: Vietnamese Wuxia novel prose (tại hạ/các hạ/hắn/ta)."
            AiGenrePreset.URBAN ->
                "Style: Natural modern Vietnamese novel prose."
            AiGenrePreset.SCIFI ->
                "Style: Clear, modern Vietnamese sci-fi novel prose."
        }
        val termLine = if (merged.isNotEmpty()) {
            "\nTerms: " + merged.entries.take(18).joinToString("; ") { "${it.key}=${it.value}" }
        } else ""
        val noThink = if (isQwen3) "/no_think\n" else ""
        val sys = "${noThink}Translate Chinese web-novel text into natural, literary Vietnamese. " +
            "$styleHint$termLine\nOutput ONLY the Vietnamese translation, no Chinese, no notes."
        val user = "Translate to Vietnamese:\n$sourceZh"
        return sys to user
    }

    private fun cleanModelOutput(raw: String): String {
        var s = raw.trim()
        s = s.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "").trim()
        s = s.replace(Regex("</?think>", RegexOption.IGNORE_CASE), "").trim()
        if (s.startsWith("```") && s.endsWith("```")) {
            s = s.removePrefix("```").removeSuffix("```").trim()
        }
        // Strip accidental editor prefixes if model echoes them
        val prefixRegex = Regex("^(?:Mượt|Bản dịch|Bản biên tập|Kết quả|Tiếng Việt|Dịch)\\s*[:：]\\s*", RegexOption.IGNORE_CASE)
        s = s.replace(prefixRegex, "").trim()
        // Normalize stray full-width Chinese punctuation
        s = s.replace("，", ", ")
            .replace("。", ".")
            .replace("：", ": ")
            .replace("；", "; ")
            .replace("！", "!")
            .replace("？", "?")
        s = s.replace(Regex("[ \\t]{2,}"), " ")
        s = s.replace(Regex("\\s+([,.!?:;])"), "$1")
        return s.trim()
    }

    private fun splitBackToParagraphs(text: String, expectedCount: Int): List<String>? {
        if (expectedCount <= 1) return listOf(text.replace(Regex("\\n+"), " ").trim())
        val byBlank = text.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
        if (byBlank.size == expectedCount) return byBlank
        val byLine = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (byLine.size == expectedCount) return byLine
        return null
    }

    private fun isMostlyCjk(s: String): Boolean {
        if (s.isEmpty()) return true
        var cjk = 0
        var letters = 0
        for (ch in s) {
            val code = ch.code
            if (code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF) cjk++
            if (ch.isLetter()) letters++
        }
        return letters > 0 && (cjk.toFloat() / letters.toFloat()) > 0.35f
    }
}
