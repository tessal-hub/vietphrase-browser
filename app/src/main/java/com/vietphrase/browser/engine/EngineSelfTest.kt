package com.vietphrase.browser.engine

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File

data class TestCaseResult(
    val id: String,
    val title: String,
    val inputZh: String,
    val classicOutput: String,
    val v2Output: String,
    val note: String,
    val passed: Boolean
)

data class BenchmarkResult(
    val charCount: Int,
    val elapsedMs: Double,
    val rssKb: Long,
    val sampleOutputPreview: String
)

object EngineSelfTest {
    private const val TAG = "VP2SelfTest"

    val defaultStoryNames: Map<String, String> = linkedMapOf(
        "林动" to "Lâm Động",
        "绫清竹" to "Lăng Thanh Trúc"
    )

    fun runAll(engine: NativeVietPhraseEngine): List<TestCaseResult> {
        engine.setStoryNamesMap(defaultStoryNames)
        val results = mutableListOf<TestCaseResult>()

        // 1. Viterbi vs Greedy FMM: 研究生命的起源
        run {
            val zh = "研究生命的起源。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("nghiên cứu", ignoreCase = true) &&
                (v2.contains("sinh mệnh", ignoreCase = true) || v2.contains("sự sống", ignoreCase = true)) &&
                !v2.contains("nghiên cứu sinh", ignoreCase = true)
            results += TestCaseResult(
                id = "T1",
                title = "Viterbi tách từ toàn vế",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "Kỳ vọng: 'nghiên cứu' + 'sinh mệnh' (không tách thành 'nghiên cứu sinh')",
                passed = ok
            )
        }

        // 2. Careful Name priority: 1-char GlobalName 林 must NOT break 林中, while 2-char StoryName 林动 must NEVER split
        run {
            val zh = "林中，林动手持白色的长剑。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("trong rừng", ignoreCase = true) &&
                v2.contains("Lâm Động") &&
                !v2.contains("Lâm trung", ignoreCase = true) &&
                !v2.contains("Lâm động thủ", ignoreCase = true)
            results += TestCaseResult(
                id = "T2",
                title = "Name cẩn thận (林中 vs 林动)",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "Giữ 'trong rừng' & bảo vệ nguyên 'Lâm Động' không bị cắt thành 'động thủ'",
                passed = ok
            )
        }

        // 3. Multi-sense disambiguation: 他道：“你好！” & 一头黑发
        run {
            val zh = "他道：“你好！”他有一头黑发。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("nói:", ignoreCase = true) &&
                v2.contains("tóc", ignoreCase = true) &&
                !v2.contains("đạo:", ignoreCase = true)
            results += TestCaseResult(
                id = "T3",
                title = "Đa nghĩa theo ngữ cảnh (道/发)",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "道 → nói trước hội thoại; 发 → tóc sau 黑/一头",
                passed = ok
            )
        }

        // 4. Safe Clause Rewriter: 的时候 / 如果...的话 / 比...更... / 白色的长剑
        run {
            val zh = "他回来的时候，如果他不来的话，林动比他更强。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("khi", ignoreCase = true) || v2.contains("lúc hắn trở lại", ignoreCase = true)
                && (v2.contains("nếu", ignoreCase = true))
                && v2.contains("mạnh hơn hắn", ignoreCase = true)
            results += TestCaseResult(
                id = "T4",
                title = "Đảo cấu trúc vế câu an toàn",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "Đảo '的时候'→khi, '如果...的话'→nếu, '比他更强'→mạnh hơn hắn",
                passed = ok
            )
        }

        // 5. Live StoryNames update (no .vpd rebuild)
        run {
            val zh = "林动看着天空。"
            val before = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val custom = defaultStoryNames.toMutableMap().apply { put("林动", "Lâm Đổng Test") }
            engine.setStoryNamesMap(custom)
            val after = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            engine.setStoryNamesMap(defaultStoryNames)
            val ok = before.contains("Lâm Động") && after.contains("Lâm Đổng Test")
            results += TestCaseResult(
                id = "T5",
                title = "Cập nhật StoryNames tức thì",
                inputZh = zh,
                classicOutput = "Trước: $before",
                v2Output = "Sau: $after",
                note = "Đổi trực tiếp trên Dynamic Trie không cần build lại .vpd",
                passed = ok
            )
        }

        // 6. Tier C Name-Lock hook ([VP_N0]) + round-trip restore
        run {
            val zh = "林动与萧炎在青云宗修炼。"
            val locked = engine.lockNames(zh)
            var restored = locked.lockedText
            for (b in locked.bindings) {
                restored = restored.replace(b.token, b.vi)
            }
            val ok = locked.lockedText.contains("[VP_N0]") &&
                locked.bindings.size >= 2 &&
                restored.contains("Lâm Động") &&
                restored.contains("Tiêu Viêm")
            results += TestCaseResult(
                id = "T6",
                title = "Khóa Name cho Mức C ([VP_N0])",
                inputZh = zh,
                classicOutput = "Locked: ${locked.lockedText}",
                v2Output = "Restored: $restored",
                note = "Số binding: ${locked.bindings.size} (${locked.bindings.joinToString { "${it.token}=${it.vi}" }})",
                passed = ok
            )
        }

        // 7. Controlled 的 head-noun boundary must stop before adverbs like 很
        run {
            val zh = "研究生命的起源很重要。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = (v2.contains("khởi nguyên của sinh mệnh", ignoreCase = true) ||
                v2.contains("khởi nguồn của sự sống", ignoreCase = true)) &&
                !v2.contains("rất của", ignoreCase = true) &&
                !v2.contains("đích", ignoreCase = true)
            results += TestCaseResult(
                id = "T7",
                title = "Biên danh từ sau 的 (không nuốt 很)",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "Dừng headEnd trước phó từ 很/非常/太 → 'khởi nguyên của sinh mệnh rất quan trọng'",
                passed = ok
            )
        }

        // 8. LuatNhan clause-bounded rule engine
        run {
            val zh = "对林动说，他在房间里。"
            val noLn = engine.convertSingle(zh, ConvertMode.buildFlags(useV2 = true, syntaxRewrite = true, luatNhan = false))
            val withLn = engine.convertSingle(zh, ConvertMode.buildFlags(useV2 = true, syntaxRewrite = true, luatNhan = true))
            val ok = withLn.contains("nói với Lâm Động", ignoreCase = true) &&
                withLn.contains("ở trong", ignoreCase = true)
            results += TestCaseResult(
                id = "T8",
                title = "Luật Nhân (对{0}说 / 在{0}里)",
                inputZh = zh,
                classicOutput = "Tắt LN: $noLn",
                v2Output = "Bật LN: $withLn",
                note = "Khớp an toàn trong vế câu, không vượt dấu phẩy/chấm",
                passed = ok
            )
        }

        // 9. Traditional->Simplified (OpenCC) + descriptive adjective without redundant "của"
        run {
            val zh = "維基百科與修真小說，古老的山峰，强大的天才。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("Wikipedia", ignoreCase = true) &&
                v2.contains("tu chân", ignoreCase = true) &&
                v2.contains("ngọn núi cổ xưa", ignoreCase = true) &&
                v2.contains("thiên tài cường đại", ignoreCase = true)
            results += TestCaseResult(
                id = "T9",
                title = "OpenCC Phồn→Giản + Tính từ không 'của'",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "維基百科→Wikipedia, 修真小說→tiểu thuyết tu chân, 强大的天才→thiên tài cường đại",
                passed = ok
            )
        }

        // 10. Universal chapter normalization (single or split tokens)
        run {
            val zh = "第十二章；第十三章；第一百零八章"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("Chương 12") &&
                v2.contains("Chương 13") &&
                v2.contains("Chương 108")
            results += TestCaseResult(
                id = "T10",
                title = "Chuẩn hóa số chương toàn cục",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "第十二章/第十三章/第一百零八章 → Chương 12/13/108",
                passed = ok
            )
        }

        // 11. 站在 posture verb & 正在 safety
        run {
            val zh = "林动站在古老的山峰前，恐怖的力量正在出现。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("đứng trước ngọn núi cổ xưa", ignoreCase = true) &&
                v2.contains("lực lượng kinh khủng đang xuất hiện", ignoreCase = true) &&
                !v2.contains("trạm ở", ignoreCase = true) &&
                !v2.contains("chính xuất hiện", ignoreCase = true)
            results += TestCaseResult(
                id = "T11",
                title = "Động từ tư thế 站在 & an toàn 正在",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "Không tách 正在, không dịch 站 thành 'trạm'",
                passed = ok
            )
        }

        // 12. Verb blocker + fallback snap + head boundary
        run {
            val zh = "看着远方的天空，成为强大的天才，真正的危险才刚刚开始。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("nhìn bầu trời phương xa", ignoreCase = true) &&
                v2.contains("thiên tài cường đại", ignoreCase = true) &&
                v2.contains("nguy hiểm thực sự vừa mới bắt đầu", ignoreCase = true) &&
                !v2.contains("phương xa của bầu trời", ignoreCase = true)
            results += TestCaseResult(
                id = "T12",
                title = "Chặn động từ trước 的 & biên danh từ sau 的",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "Nhìn bầu trời phương xa, thiên tài cường đại, nguy hiểm thực sự vừa mới bắt đầu",
                passed = ok
            )
        }

        // 13. Modern core glosses & trailing motion-verb locative flip
        run {
            val zh = "他已经来到了大殿，竟然看到雷电交错，声音却在森林中回荡。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("đã", ignoreCase = true) &&
                v2.contains("đan xen", ignoreCase = true) &&
                v2.contains("lại vang vọng trong rừng rậm", ignoreCase = true) &&
                !v2.contains("đã muốn", ignoreCase = true) &&
                !v2.contains("lần lượt thay đổi", ignoreCase = true) &&
                !v2.contains("liễu", ignoreCase = true)
            results += TestCaseResult(
                id = "T13",
                title = "Từ lõi hiện đại & đảo vị trí 'trong ... vang vọng'",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "已经→đã, 交错→đan xen, 声音却在森林中回荡→thanh âm lại vang vọng trong rừng rậm",
                passed = ok
            )
        }

        // 14. Inline mid-sentence NO_CAP_START & punctuation-only conversion
        run {
            val flags = ConvertMode.DEFAULT_V2 or ConvertMode.NO_CAP_START
            val out1 = engine.convertSingle("或", flags)
            val out2 = engine.convertSingle("人物", flags)
            val out3 = engine.convertSingle("。", flags)
            val ok = out1 == "hoặc" && out2 == "nhân vật" && out3 == "."
            results += TestCaseResult(
                id = "T14",
                title = "Chữ thường giữa câu & node chỉ có dấu câu",
                inputZh = "或 / 人物 / 。",
                classicOutput = "Cap mặc định: ${engine.convertSingle("或", ConvertMode.DEFAULT_V2)} / ${engine.convertSingle("人物", ConvertMode.DEFAULT_V2)}",
                v2Output = "NO_CAP_START: '$out1' / '$out2' / '$out3'",
                note = "Kỳ vọng: 'hoặc' / 'nhân vật' / '.'",
                passed = ok
            )
        }

        // 15. Context 却, 两/两人, 风, 此人, 故事
        run {
            val zh = "声音却在森林中回荡。两人站在山峰上，一头黑发在风中飞扬。此人讲述了一个修炼故事。"
            val classic = engine.convertSingle(zh, ConvertMode.CLASSIC_FMM)
            val v2 = engine.convertSingle(zh, ConvertMode.DEFAULT_V2)
            val ok = v2.contains("lại vang vọng trong rừng rậm", ignoreCase = true) &&
                v2.contains("hai người đứng trên ngọn núi", ignoreCase = true) &&
                v2.contains("tung bay trong gió", ignoreCase = true) &&
                v2.contains("người này", ignoreCase = true) &&
                v2.contains("câu chuyện", ignoreCase = true)
            results += TestCaseResult(
                id = "T15",
                title = "Ngữ cảnh 却/两人/风/此人/故事",
                inputZh = zh,
                classicOutput = classic,
                v2Output = v2,
                note = "lại vang vọng trong rừng rậm, hai người đứng trên ngọn núi, tung bay trong gió, người này, câu chuyện",
                passed = ok
            )
        }

        val passCount = results.count { it.passed }
        Log.i(TAG, "SUMMARY pass=$passCount/${results.size}")
        for (r in results) {
            Log.i(
                TAG,
                "[${if (r.passed) "PASS" else "FAIL"}] ${r.id} ${r.title} | FMM='${r.classicOutput}' | V2='${r.v2Output}'"
            )
        }
        return results
    }

    fun runBenchmark3000(engine: NativeVietPhraseEngine): BenchmarkResult {
        val baseSentence = "第十二章：林动站在林中，手持白色的长剑。他道：“你好！”他有一头黑发。研究生命的起源很重要，他回来的时候，如果他不来的话，林动比他更强。"
        val sb = StringBuilder(3400)
        while (sb.length < 3000) {
            sb.append(baseSentence).append('\n')
        }
        val text = sb.toString()
        val lines = text.split('\n').filter { it.isNotEmpty() }

        // Warmup once
        engine.convertBatch(lines, ConvertMode.DEFAULT_V2)

        val t0 = SystemClock.elapsedRealtimeNanos()
        val out = engine.convertBatch(lines, ConvertMode.DEFAULT_V2)
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
        val rssKb = readProcessRssKb()

        Log.i(
            TAG,
            "BENCHMARK chars=${text.length} lines=${lines.size} timeMs=${"%.2f".format(elapsedMs)} rssKb=$rssKb"
        )
        return BenchmarkResult(
            charCount = text.length,
            elapsedMs = elapsedMs,
            rssKb = rssKb,
            sampleOutputPreview = out.take(2).joinToString("\n")
        )
    }

    fun readProcessRssKb(): Long {
        return try {
            val parts = File("/proc/self/statm").readText().trim().split(Regex("\\s+"))
            val rssPages = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            // Android arm64 standard page size is 4 KB
            rssPages * 4L
        } catch (_: Throwable) {
            0L
        }
    }

    /**
     * Generates a synthetic 50,000-entry CJK QuickTranslator dictionary, compiles it
     * via the optimized Darts-Clone DAT builder, verifies mmap load + lookup, and cleans up.
     */
    fun runDatStressTest50k(context: Context, engine: NativeVietPhraseEngine): String {
        val total = 50_000
        val tmpTxt = File(context.cacheDir, "stress_50k.txt")
        val tmpVpd = File(context.cacheDir, "stress_50k.vpd")
        val baseChars = "一二三四五六七八九十甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未申酉戌亥天地玄黄宇宙洪荒日月盈昃宿列张"
        val dictDir = DictionaryBootstrap.dictsDir(context)
        val origVp = File(dictDir, "vietphrase.vpd").absolutePath
        val origGn = File(dictDir, "global_names.vpd").absolutePath
        val origPa = File(dictDir, "phienam.vpd").absolutePath

        return try {
            val sb = StringBuilder(total * 24)
            val len = baseChars.length
            for (i in 0 until total) {
                val c0 = baseChars[i % len]
                val c1 = baseChars[(i / len) % len]
                val c2 = baseChars[(i / (len * len)) % len]
                sb.append(c0).append(c1).append(c2).append('道')
                    .append("=từ thử ").append(i).append('\n')
            }
            tmpTxt.writeText(sb.toString(), Charsets.UTF_8)

            val tCompile0 = SystemClock.elapsedRealtime()
            val compiled = engine.nativeCompileTxtToVpd(tmpTxt.absolutePath, tmpVpd.absolutePath, true)
            val compileMs = SystemClock.elapsedRealtime() - tCompile0

            val tLoad0 = SystemClock.elapsedRealtimeNanos()
            val loaded = engine.nativeLoadLayers(tmpVpd.absolutePath, origGn, origPa)
            val loadMs = (SystemClock.elapsedRealtimeNanos() - tLoad0) / 1_000_000.0

            val sampleKey = "${baseChars[123 % len]}${baseChars[(123 / len) % len]}${baseChars[(123 / (len * len)) % len]}道"
            val out = engine.convertSingle(sampleKey, ConvertMode.CLASSIC_FMM)
            val verified = compiled == total.toLong() && loaded && out.contains("123")
            val vpdBytes = tmpVpd.length()

            // Restore active dictionaries immediately
            engine.nativeLoadLayers(origVp, origGn, origPa)

            val msg = "entries=$compiled compileMs=$compileMs vpdBytes=$vpdBytes loadMs=${"%.2f".format(loadMs)} sampleOut='$out' verified=$verified"
            Log.i("VP2StressTest", msg)
            msg
        } catch (t: Throwable) {
            engine.nativeLoadLayers(origVp, origGn, origPa)
            val msg = "FAILED: ${t.message}"
            Log.e("VP2StressTest", msg)
            msg
        } finally {
            tmpTxt.delete()
            tmpVpd.delete()
        }
    }
}
