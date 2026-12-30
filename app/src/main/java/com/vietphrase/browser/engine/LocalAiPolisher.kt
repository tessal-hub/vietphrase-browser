package com.vietphrase.browser.engine

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class LocalAiPolisher(
    private val llama: LocalLlamaEngine,
    private val config: AiPolishConfig,
    private val callbackDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
) {
    companion object {
        private const val TAG = "VP2AiPerf"
        const val DEFAULT_N_CTX = 896
        const val DEFAULT_PARAGRAPH_TIMEOUT_MS = 25_000

        internal fun computeMaxTokens(chineseLen: Int): Int =
            (chineseLen * 1.7 + 28).toInt().coerceIn(56, 360)

        internal fun countCjkChars(s: String): Int {
            var c = 0
            for (ch in s) {
                val code = ch.code
                if (code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF) c++
            }
            return c
        }

        internal fun cjkRatio(s: String): Float {
            if (s.isEmpty()) return 1f
            var cjk = 0
            var letters = 0
            for (ch in s) {
                val code = ch.code
                if (code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF) cjk++
                if (ch.isLetter()) letters++
            }
            return if (letters == 0) 0f else cjk.toFloat() / letters.toFloat()
        }

        internal fun isMostlyCjk(s: String): Boolean {
            if (s.isBlank()) return true
            return cjkRatio(s) > 0.40f
        }

        internal fun cleanModelOutput(raw: String, singleParagraph: Boolean = true): String {
            var s = raw.trim()
            if (s.isEmpty()) return ""

            // Remove completed <think>...</think> blocks
            s = s.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "").trim()
            // Remove unclosed trailing <think>... if cut off by maxTokens/timeout
            val openThink = s.indexOf("<think>", ignoreCase = true)
            if (openThink >= 0) {
                s = s.substring(0, openThink).trim()
            }
            s = s.replace(Regex("</?think>", RegexOption.IGNORE_CASE), "").trim()

            // Strip chat/special stop tokens if any slipped through
            val stopMarkers = listOf("<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|end|>", "</s>", "<|im_start|>")
            for (marker in stopMarkers) {
                val idx = s.indexOf(marker)
                if (idx >= 0) s = s.substring(0, idx).trim()
            }

            // Strip markdown code fences (with optional language tag)
            if (s.startsWith("```")) {
                s = s.replaceFirst(Regex("^```[a-zA-Z0-9_-]*\\s*"), "")
                if (s.endsWith("```")) s = s.removeSuffix("```")
                s = s.trim()
            }

            // Strip accidental editor/translation prefixes
            val prefixRegex = Regex(
                "^(?:Mượt|Bản dịch|Bản biên tập|Kết quả|Tiếng Việt|Dịch|Translation|Vietnamese|Output)\\s*[:：]\\s*",
                RegexOption.IGNORE_CASE
            )
            s = s.replace(prefixRegex, "").trim()

            // If single-paragraph translation has trailing commentary after a blank line, keep prose only
            if (singleParagraph) {
                val parts = s.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size > 1) {
                    val noteRegex = Regex("^(?:Lưu ý|Giải thích|Ghi chú|Note|中文|原文|注|解释|说明)\\s*[:：]?", RegexOption.IGNORE_CASE)
                    val first = parts[0]
                    val restLooksLikeNote = parts[1].let { noteRegex.containsMatchIn(it) || isMostlyCjk(it) }
                    s = if (restLooksLikeNote) {
                        first
                    } else {
                        parts.filterNot { noteRegex.containsMatchIn(it) || isMostlyCjk(it) }
                            .joinToString(" ")
                            .ifBlank { first }
                    }
                }
            }

            // Normalize stray full-width Chinese punctuation
            s = s.replace("，", ", ")
                .replace("。", ".")
                .replace("：", ": ")
                .replace("；", "; ")
                .replace("！", "!")
                .replace("？", "?")
                .replace("「", "\"")
                .replace("」", "\"")
                .replace("『", "\"")
                .replace("』", "\"")
            s = s.replace(Regex("[ \\t]{2,}"), " ")
            s = s.replace(Regex("\\s+([,.!?:;])"), "$1")
            return s.trim()
        }
    }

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

    private val isTranslateGemmaModel: Boolean
        get() {
            val low = (modelLabel + " " + llama.getModelDesc()).lowercase()
            return low.contains("translategemma") || low.contains("gemma")
        }

    suspend fun ensureModelLoaded(nCtx: Int = DEFAULT_N_CTX): Result<Unit> = withContext(Dispatchers.IO) {
        val path = config.localModelPath.trim()
        if (path.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Chưa cài model AI offline (.gguf). Vào Tủ → Từ điển để tải model hoặc chọn Gemini API.")
            )
        }
        val f = File(path)
        if (!f.exists() || !f.isFile) {
            return@withContext Result.failure(
                IllegalStateException("Không tìm thấy file model ${f.name}. Vui lòng tải lại ở Tủ → Từ điển.")
            )
        }
        if (f.length() < 10_000_000L) {
            return@withContext Result.failure(
                IllegalStateException("File model ${f.name} tải chưa xong hoặc bị lỗi. Hãy xóa và tải lại.")
            )
        }
        if (llama.isLoaded() && llama.getLoadedPath() == path) {
            return@withContext Result.success(Unit)
        }
        val ok = llama.loadModel(path, nCtx = nCtx, nThreads = config.localThreads)
        if (ok) Result.success(Unit)
        else Result.failure(IllegalStateException(llama.lastError ?: "Không nạp được model offline (kiểm tra RAM trống)"))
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
        onProgressStatus: suspend (String) -> Unit = {},
        onChunkDone: suspend (
            updatedParagraphs: List<String>,
            doneChunks: Int,
            totalChunks: Int,
            bindingsSoFar: Int
        ) -> Unit
    ): ProgressivePolishSummary = withContext(Dispatchers.IO) {
        if (origParagraphs.isEmpty()) {
            return@withContext ProgressivePolishSummary(
                paragraphs = fallbackVpParagraphs,
                usedAiChunks = 0,
                totalChunks = 0,
                totalBindings = 0,
                fallbackReason = "Không có đoạn văn để dịch"
            )
        }

        if (!llama.isLoaded() || llama.getLoadedPath() != config.localModelPath.trim()) {
            withContext(callbackDispatcher) {
                onProgressStatus("Đang nạp model $modelLabel vào RAM...")
            }
        }

        val loadRes = ensureModelLoaded(nCtx = DEFAULT_N_CTX)
        if (loadRes.isFailure) {
            val errMsg = loadRes.exceptionOrNull()?.message ?: "Không nạp được model offline"
            Log.e(TAG, "Local model load failed: $errMsg")
            return@withContext ProgressivePolishSummary(
                paragraphs = fallbackVpParagraphs,
                usedAiChunks = 0,
                totalChunks = 1,
                totalBindings = 0,
                fallbackReason = errMsg
            )
        }

        val result = ArrayList(fallbackVpParagraphs)
        val totalChunks = ((origParagraphs.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        var usedChunks = 0
        var totalBindings = 0
        var totalGenTokens = 0
        var totalGenMs = 0L
        var consecutiveHardFailures = 0
        var lastError: String? = null
        val useHyMt = isHyMtModel
        val useQwen3 = isQwen3Model
        val useGemma = isTranslateGemmaModel
        var prevTranslatedTail = ""

        withContext(callbackDispatcher) {
            onProgressStatus("Dịch AI ($modelLabel): đang bắt đầu 0/$totalChunks...")
        }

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
                    withContext(callbackDispatcher) {
                        onThermalNotice(notice)
                        onProgressStatus(notice)
                    }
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

            // Fast-path: skip paragraphs with zero Chinese characters (separators, numbers, English lines)
            if (countCjkChars(simpZh) == 0) {
                usedChunks++
                val snap = ArrayList(result)
                withContext(callbackDispatcher) {
                    onChunkDone(snap, c + 1, totalChunks, totalBindings)
                }
                continue
            }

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

            val (sysPrompt, userPrompt) = when {
                useHyMt -> buildHyMtPrompt(simpZh, preset, termPairs)
                useGemma -> buildTranslateGemmaPrompt(simpZh, preset, termPairs, prevTranslatedTail)
                else -> buildInstructPrompt(simpZh, joinedVp, preset, termPairs, useQwen3, prevTranslatedTail)
            }

            val maxTok = computeMaxTokens(simpZh.length)
            val rawOut = llama.generateChat(
                systemPrompt = sysPrompt,
                userPrompt = userPrompt,
                maxTokens = maxTok,
                temperature = if (useHyMt) 0.0f else 0.20f,
                timeoutMs = DEFAULT_PARAGRAPH_TIMEOUT_MS
            )
            val stats = llama.lastStats
            totalGenTokens += stats.genTokens
            totalGenMs += stats.totalMs

            if (cancelFlag.get() || stats.stopReason == "cancelled") {
                lastError = "Đã dừng theo yêu cầu"
                break
            }

            val cleaned = cleanModelOutput(rawOut, singleParagraph = (sliceZh.size == 1))
            val maxAllowedChars = (joinedVp.length * 3.5).toInt().coerceAtLeast(280)
            val tooLong = cleaned.length > maxAllowedChars
            val mostlyCjk = isMostlyCjk(cleaned)
            val timedOutIncomplete = (stats.stopReason == "timeout" || stats.stopReason == "timeout_prompt") &&
                cleaned.length < (joinedVp.length * 0.65).toInt()
            val repeatIncomplete = stats.stopReason == "repeat_loop" &&
                cleaned.length < (joinedVp.length * 0.45).toInt()

            if (cleaned.isNotBlank() && !mostlyCjk && !tooLong && !timedOutIncomplete && !repeatIncomplete) {
                consecutiveHardFailures = 0
                if (sliceZh.size == 1) {
                    val outPara = cleaned.replace(Regex("\\s*\\n+\\s*"), " ").trim()
                    result[from] = outPara
                    prevTranslatedTail = outPara.takeLast(110)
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
                        lastError = "Model lệch số đoạn ở cụm ${c + 1}"
                        Log.w(TAG, "Local chunk ${c + 1}/$totalChunks REJECTED: paragraph count mismatch")
                    }
                }
                Log.i(
                    TAG,
                    "Local chunk ${c + 1}/$totalChunks OK zhLen=${simpZh.length} maxTok=$maxTok genTok=${stats.genTokens} reused=${stats.reusedTokens} ms=${stats.totalMs} tps=${String.format(Locale.US, "%.1f", stats.tokensPerSec)} stop=${stats.stopReason}"
                )
            } else {
                val rejectReason = when {
                    stats.stopReason == "timeout" || stats.stopReason == "timeout_prompt" ->
                        "Đoạn ${c + 1} quá thời gian (25s), giữ VP 2.2"
                    stats.stopReason == "decode_err" || stats.stopReason == "decode_prompt_err" ->
                        "Lỗi suy luận đoạn ${c + 1}"
                    cleaned.isBlank() ->
                        llama.lastError ?: "Model trả về chuỗi rỗng ở đoạn ${c + 1}"
                    repeatIncomplete ->
                        "Model lặp từ ở đoạn ${c + 1}, giữ VP 2.2"
                    tooLong ->
                        "Bản dịch AI quá dài (${cleaned.length}/$maxAllowedChars ký tự), giữ VP 2.2"
                    else ->
                        "Model giữ lại quá nhiều chữ Hán (${(cjkRatio(cleaned) * 100).toInt()}%), giữ VP 2.2"
                }
                lastError = rejectReason
                Log.w(
                    TAG,
                    "Local chunk ${c + 1}/$totalChunks REJECTED reason='$rejectReason' zhLen=${simpZh.length} outLen=${cleaned.length} cjk=${String.format(Locale.US, "%.2f", cjkRatio(cleaned))} stop=${stats.stopReason} ms=${stats.totalMs}"
                )

                val isHardFailure = cleaned.isBlank() ||
                    stats.stopReason.startsWith("timeout") ||
                    stats.stopReason.startsWith("decode")
                if (isHardFailure) {
                    consecutiveHardFailures++
                    if (consecutiveHardFailures >= 3) {
                        lastError = "Dừng sớm sau 3 đoạn lỗi liên tiếp ($rejectReason)"
                        Log.e(TAG, "Aborting local polish early after 3 consecutive hard failures")
                        break
                    }
                } else {
                    consecutiveHardFailures = 0
                }
            }

            val speedLabel = if (stats.tokensPerSec > 0.05) {
                " (${String.format(Locale.US, "%.1f", stats.tokensPerSec)} tok/s)"
            } else ""
            val statusLine = "Dịch AI: đoạn ${c + 1}/$totalChunks$speedLabel"
            val snap = ArrayList(result)
            withContext(callbackDispatcher) {
                onChunkDone(snap, c + 1, totalChunks, totalBindings)
                onProgressStatus(statusLine)
            }
        }

        val avgTps = if (totalGenMs > 0L && totalGenTokens > 0) {
            totalGenTokens * 1000.0 / totalGenMs.toDouble()
        } else 0.0

        ProgressivePolishSummary(
            paragraphs = result,
            usedAiChunks = usedChunks,
            totalChunks = totalChunks,
            totalBindings = totalBindings,
            fallbackReason = if (usedChunks < totalChunks) lastError else null,
            avgTokensPerSec = avgTps
        )
    }

    /**
     * Fixed core pronoun mappings per preset. Always emitted first in the exact same order
     * so llama.cpp reuses the KV cache prefix across every paragraph in the chapter.
     */
    private fun fixedPronounHeaderFor(preset: AiGenrePreset): List<Pair<String, String>> = when (preset) {
        AiGenrePreset.XIANXIA -> listOf(
            "他" to "hắn",
            "她" to "nàng",
            "你" to "ngươi",
            "我" to "ta"
        )
        AiGenrePreset.WUXIA -> listOf(
            "他" to "hắn",
            "她" to "nàng",
            "你" to "các hạ",
            "我" to "tại hạ"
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
            "你" to "anh",
            "我" to "tôi"
        )
    }

    private fun presetDomainGlossaryFor(preset: AiGenrePreset): List<Pair<String, String>> = when (preset) {
        AiGenrePreset.XIANXIA -> listOf(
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
            "法师" to "pháp sư",
            "妖魔" to "yêu ma",
            "初阶" to "sơ cấp",
            "中阶" to "trung cấp",
            "高阶" to "cao cấp",
            "战将" to "Chiến Tướng",
            "统领" to "Thống Lĩnh",
            "委托" to "ủy thác",
            "外援" to "viện binh",
            "单刷" to "đơn thương độc đấu"
        )
        AiGenrePreset.WUXIA -> listOf(
            "老者" to "lão giả",
            "宗主" to "chưởng môn",
            "江湖" to "giang hồ",
            "内力" to "nội lực",
            "轻功" to "khinh công",
            "长剑" to "trường kiếm",
            "挑衅" to "khiêu khích",
            "比试" to "tỷ thí"
        )
        AiGenrePreset.URBAN -> listOf(
            "系统" to "Hệ thống",
            "法师" to "pháp sư",
            "妖魔" to "yêu ma",
            "协会" to "hiệp hội",
            "委托" to "ủy thác",
            "外援" to "người hỗ trợ",
            "炒作" to "thổi phồng",
            "水货" to "kẻ bất tài",
            "本事" to "bản lĩnh",
            "挑衅" to "khiêu khích",
            "比试" to "so tài",
            "副本" to "phó bản"
        )
        AiGenrePreset.SCIFI -> listOf(
            "星际" to "liên sao",
            "飞船" to "phi thuyền",
            "机甲" to "cơ giáp",
            "系统" to "Hệ thống",
            "协会" to "hiệp hội",
            "委托" to "nhiệm vụ"
        )
    }

    /**
     * Native Tencent HY-MT1.5 prompt format with KV-cache-stable fixed pronoun prefix
     * followed by paragraph-specific StoryNames & domain terms.
     */
    internal fun buildHyMtPrompt(
        sourceZh: String,
        preset: AiGenrePreset,
        terms: Map<String, String>
    ): Pair<String, String> {
        val fixedPronouns = fixedPronounHeaderFor(preset)
        val fixedKeys = fixedPronouns.mapTo(HashSet()) { it.first }

        val dynamicTerms = LinkedHashMap<String, String>()
        for ((zh, vi) in terms) {
            if (!fixedKeys.contains(zh)) dynamicTerms[zh] = vi
        }
        for ((zh, vi) in presetDomainGlossaryFor(preset)) {
            if (sourceZh.contains(zh) && !dynamicTerms.containsKey(zh) && !fixedKeys.contains(zh)) {
                dynamicTerms[zh] = vi
            }
        }

        val styleRule = when (preset) {
            AiGenrePreset.XIANXIA -> "请使用自然流畅的越南语玄幻/仙侠小说风格翻译。"
            AiGenrePreset.WUXIA -> "请使用自然流畅的越南语武侠小说风格翻译。"
            AiGenrePreset.URBAN -> "请使用自然地道的现代越南语小说口语与叙述风格翻译。"
            AiGenrePreset.SCIFI -> "请使用清晰准确的现代越南语科幻小说风格翻译。"
        }

        val sb = StringBuilder()
        sb.append("参考下面的翻译：\n")
        for ((zh, vi) in fixedPronouns) {
            sb.append(zh).append(" 翻译成 ").append(vi).append('\n')
        }
        dynamicTerms.entries.take(12).forEach { (zh, vi) ->
            sb.append(zh).append(" 翻译成 ").append(vi).append('\n')
        }
        sb.append("\n将以下文本翻译为越南语，")
        sb.append(styleRule)
        sb.append("只输出翻译结果，不要额外解释：\n\n")
        sb.append(sourceZh)
        return "" to sb.toString()
    }

    /**
     * TranslateGemma-4B-IT prompt format: crisp role + direct source-to-target constraint + glossary.
     */
    internal fun buildTranslateGemmaPrompt(
        sourceZh: String,
        preset: AiGenrePreset,
        terms: Map<String, String>,
        prevContextTail: String = ""
    ): Pair<String, String> {
        val styleHint = when (preset) {
            AiGenrePreset.XIANXIA -> "Vietnamese Xuanhuan/Xianxia literary style (ta/ngươi/hắn/nàng)."
            AiGenrePreset.WUXIA -> "Vietnamese Wuxia literary style (tại hạ/các hạ/hắn/nàng)."
            AiGenrePreset.URBAN -> "Natural modern Vietnamese web-novel style (tôi/cậu/anh ta/cô ấy)."
            AiGenrePreset.SCIFI -> "Crisp modern Vietnamese sci-fi style."
        }
        val sys = "You are a professional Chinese (Simplified) to Vietnamese novel translator.\n" +
            "Style: $styleHint\n" +
            "Translate accurately into natural, idiomatic Vietnamese prose. Keep character names intact. Output ONLY the Vietnamese translation."

        val dynamicTerms = LinkedHashMap<String, String>()
        dynamicTerms.putAll(terms)
        for ((zh, vi) in presetDomainGlossaryFor(preset)) {
            if (sourceZh.contains(zh) && !dynamicTerms.containsKey(zh)) {
                dynamicTerms[zh] = vi
            }
        }
        val ctxLine = if (prevContextTail.isNotBlank()) "Previous sentence (context only, do not translate): $prevContextTail\n" else ""
        val termLine = if (dynamicTerms.isNotEmpty()) {
            "Glossary: " + dynamicTerms.entries.take(12).joinToString("; ") { "${it.key} -> ${it.value}" } + "\n"
        } else ""
        val user = "${ctxLine}${termLine}Text to translate:\n$sourceZh"
        return sys to user
    }

    /**
     * Instruct prompt (Qwen2.5 / Qwen3 / general GGUF):
     * System prompt is 100% static per preset so KV cache reuses the entire system block on every paragraph.
     */
    internal fun buildInstructPrompt(
        sourceZh: String,
        vpDraft: String,
        preset: AiGenrePreset,
        terms: Map<String, String>,
        isQwen3: Boolean,
        prevContextTail: String = ""
    ): Pair<String, String> {
        val styleHint = when (preset) {
            AiGenrePreset.XIANXIA ->
                "Style: Vietnamese Xianxia/Fantasy novel prose (hán-việt mượt; use ta/ngươi/hắn/nàng, never anh ta/bạn)."
            AiGenrePreset.WUXIA ->
                "Style: Vietnamese Wuxia novel prose (tại hạ/các hạ/hắn/nàng)."
            AiGenrePreset.URBAN ->
                "Style: Natural modern Vietnamese novel prose (tôi/cậu/hắn/cô ấy)."
            AiGenrePreset.SCIFI ->
                "Style: Clear modern Vietnamese sci-fi novel prose."
        }
        val noThink = if (isQwen3) "/no_think\n" else ""
        val sys = "${noThink}Translate Chinese web-novel text into natural, idiomatic Vietnamese.\n" +
            "$styleHint\nUse the reference draft and context only to preserve pronoun flow and terms. Output ONLY the Vietnamese translation, no Chinese, no explanations."

        val dynamicTerms = LinkedHashMap<String, String>()
        dynamicTerms.putAll(terms)
        for ((zh, vi) in presetDomainGlossaryFor(preset)) {
            if (sourceZh.contains(zh) && !dynamicTerms.containsKey(zh)) {
                dynamicTerms[zh] = vi
            }
        }
        val ctxLine = if (prevContextTail.isNotBlank()) "Prev context: $prevContextTail\n" else ""
        val termLine = if (dynamicTerms.isNotEmpty()) {
            "Terms: " + dynamicTerms.entries.take(12).joinToString("; ") { "${it.key}=${it.value}" } + "\n"
        } else ""
        val draftLine = if (vpDraft.isNotBlank() && vpDraft.length <= 220) "Ref draft: $vpDraft\n" else ""
        val user = "${ctxLine}${termLine}${draftLine}Chinese:\n$sourceZh"
        return sys to user
    }

    private fun splitBackToParagraphs(text: String, expectedCount: Int): List<String>? {
        if (expectedCount <= 1) return listOf(text.replace(Regex("\\n+"), " ").trim())
        val byBlank = text.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
        if (byBlank.size == expectedCount) return byBlank
        val byLine = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (byLine.size == expectedCount) return byLine
        return null
    }
}
