package com.vietphrase.browser.engine

import java.util.Locale

data class NerCandidate(
    val zh: String,
    val suggestedVi: String,
    val category: String,
    val count: Int
)

/**
 * Deterministic zero-latency proper-noun miner for Chinese web texts.
 * Identifies likely sects, locations, realms/artifacts, and titles so readers can
 * approve them into StoryNames with 1 tap.
 */
object AutoNerExtractor {
    private val sectPattern = Regex("[\\u4E00-\\u9FFF]{1,3}(?:宗|门|殿|阁|谷|宫|楼|院|帮|会|派|教|族|府|司)")
    private val placePattern = Regex("[\\u4E00-\\u9FFF]{1,3}(?:城|山|峰|海|河|江|湖|岛|原|荒|州|域|国|县|村|镇)")
    private val artifactPattern = Regex("[\\u4E00-\\u9FFF]{1,3}(?:境|期|诀|功|经|典|剑|刀|枪|鼎|印|塔|阵|丹)")
    private val titlePattern = Regex("[\\u4E00-\\u9FFF]{1,2}(?:帝|尊|仙|王|圣|皇|祖|长老|师兄|师姐|师尊|公子|小姐|大人)")

    private val stopWords = setOf(
        "这个", "那个", "自己", "他们", "我们", "你们", "什么", "怎么", "没有", "可以",
        "因为", "所以", "但是", "虽然", "如果", "已经", "开始", "出来", "进去", "时候",
        "突然", "直接", "瞬间", "竟然", "原来", "一道", "一个", "两人", "众人", "所有人",
        "老头", "少年", "女子", "男子", "长剑", "短剑", "声音", "房间", "地方", "世界",
        "山峰", "林中", "森林", "长老", "师兄", "师姐", "师尊", "公子", "小姐", "大人",
        "境界", "突破", "出现", "这里", "那里", "什么", "不是", "不过", "还有", "只是",
        "而且", "非常", "完全", "可能", "一定", "知道", "觉得", "看到", "听到", "大家",
        "家族", "宗门", "里面", "外面", "上面", "下面", "面前", "身后", "今天", "明天",
        "以前", "以后", "之后", "之前", "如此", "怎么", "怎样", "为什么", "整个", "所有",
        "一把", "一座", "一柄", "一枚", "一颗", "一阵", "一张", "一片", "一些", "一种"
    )

    private val badPrefixes = setOf(
        '这', '那', '他', '她', '它', '我', '你', '的', '了', '在', '是', '有', '和', '与',
        '被', '把', '对', '从', '向', '到', '说', '道', '看', '听', '站', '坐', '走', '去',
        '来', '也', '都', '就', '才', '很', '太', '更', '最', '不', '没', '无', '好', '个',
        '位', '只', '条', '座', '柄', '件', '颗', '枚', '让', '给', '为', '却', '而',
        '过', '见', '遇', '闻', '回', '入', '进', '出', '上', '下', '于', '自', '至', '跟',
        '因', '但', '若', '则', '或', '及', '并', '又', '再', '还', '正', '已', '曾', '将',
        '要', '想', '能', '会', '可', '以', '由', '如', '比', '同', '连', '带', '领',
        '往', '朝', '经', '属', '称', '唤', '名', '叫', '乃', '即', '便', '虽'
    )

    fun extractCandidates(
        origParagraphs: List<String>,
        toSimplified: (String) -> String,
        toHanViet: (String) -> String,
        existingNames: Set<String>,
        maxResults: Int = 12
    ): List<NerCandidate> {
        if (origParagraphs.isEmpty()) return emptyList()
        val existingSimp = existingNames.map { toSimplified(it.trim()) }.toSet()
        val counts = LinkedHashMap<String, Pair<String, Int>>() // zh -> (category, count)

        val patterns = listOf(
            sectPattern to "Môn phái",
            placePattern to "Địa danh",
            artifactPattern to "Cảnh giới / Bảo vật",
            titlePattern to "Danh hiệu"
        )

        for (raw in origParagraphs) {
            if (raw.isBlank()) continue
            val simp = toSimplified(raw)
            for ((regex, category) in patterns) {
                for (m in regex.findAll(simp)) {
                    var tok = m.value.trim()
                    while (tok.length >= 3 && tok.first() in badPrefixes) {
                        tok = tok.substring(1)
                    }
                    if (tok.length < 2 || tok.length > 4) continue
                    if (tok in stopWords) continue
                    if (tok in existingSimp) continue
                    if (tok.first() in badPrefixes) continue

                    val prev = counts[tok]
                    counts[tok] = if (prev == null) category to 1 else prev.first to (prev.second + 1)
                }
            }
        }

        return counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Pair<String, Int>>> { it.value.second }
                    .thenByDescending { it.key.length }
            )
            .take(maxResults)
            .mapNotNull { (zh, meta) ->
                val hv = toHanViet(zh).trim()
                if (hv.isBlank()) return@mapNotNull null
                NerCandidate(
                    zh = zh,
                    suggestedVi = toTitleCaseVi(hv),
                    category = meta.first,
                    count = meta.second
                )
            }
    }

    private fun toTitleCaseVi(text: String): String {
        val locale = Locale.forLanguageTag("vi-VN")
        return text.split(Regex("\\s+")).joinToString(" ") { word ->
            if (word.isEmpty()) word
            else word.substring(0, 1).uppercase(locale) + word.substring(1).lowercase(locale)
        }
    }
}
