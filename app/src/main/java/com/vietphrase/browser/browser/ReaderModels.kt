package com.vietphrase.browser.browser

import androidx.compose.ui.graphics.Color

enum class ReaderTheme(
    val label: String,
    val bg: Color,
    val surface: Color,
    val fg: Color,
    val sub: Color,
    val accent: Color,
    val accentBg: Color,
    val onAccentBg: Color,
    val border: Color,
    val isLight: Boolean
) {
    LIGHT(
        label = "Sáng",
        bg = Color(0xFFFAF9F5),
        surface = Color(0xFFEFEDE6),
        fg = Color(0xFF1F2328),
        sub = Color(0xFF4B535D),
        accent = Color(0xFF0D635B),
        accentBg = Color(0xFFD6ECE8),
        onAccentBg = Color(0xFF0A4D47),
        border = Color(0xFFCFCAC0),
        isLight = true
    ),
    SEPIA(
        label = "Sepia",
        bg = Color(0xFFF4ECD8),
        surface = Color(0xFFE8DEC4),
        fg = Color(0xFF2E241A),
        sub = Color(0xFF594937),
        accent = Color(0xFF0D5B54),
        accentBg = Color(0xFFD3DFC9),
        onAccentBg = Color(0xFF0A4D47),
        border = Color(0xFFC9B99B),
        isLight = true
    ),
    DARK(
        label = "Tối",
        bg = Color(0xFF14181A),
        surface = Color(0xFF1C2224),
        fg = Color(0xFFE2E7E6),
        sub = Color(0xFF93A19F),
        accent = Color(0xFF56C4B8),
        accentBg = Color(0xFF1D3A38),
        onAccentBg = Color(0xFF8BE0D6),
        border = Color(0xFF2B3437),
        isLight = false
    ),
    AMOLED(
        label = "AMOLED",
        bg = Color(0xFF000000),
        surface = Color(0xFF121516),
        fg = Color(0xFFDCE1E0),
        sub = Color(0xFF8C9896),
        accent = Color(0xFF56C4B8),
        accentBg = Color(0xFF173230),
        onAccentBg = Color(0xFF8BE0D6),
        border = Color(0xFF242B2D),
        isLight = false
    );

    fun next(): ReaderTheme = when (this) {
        LIGHT -> SEPIA
        SEPIA -> DARK
        DARK -> AMOLED
        AMOLED -> LIGHT
    }
}

data class ReaderArticle(
    val titleOrig: String,
    val titleVi: String,
    val origParagraphs: List<String>,
    val vpParagraphs: List<String>,
    val polishedParagraphs: List<String>? = null,
    val prevUrl: String = "",
    val nextUrl: String = "",
    val pageUrl: String = ""
) {
    fun displayParagraphs(useAi: Boolean): List<String> =
        if (useAi && polishedParagraphs != null && polishedParagraphs.size == vpParagraphs.size) {
            polishedParagraphs
        } else {
            vpParagraphs
        }
}

object ReaderTextCleaner {
    private val junkRegex = Regex(
        "记住网址|最新网址|手机版阅读网址|请记住本书首发域名|一秒记住|天才一秒记住|" +
            "本章未完|请点击下一页|继续阅读|请收藏本站|无弹窗|笔趣阁手机版|69书吧|飘天文学|" +
            "求推荐票|求月票|求订阅|求打赏|加入书签|推荐阅读|书友群|微信公众号|关注公众号|" +
            "(?:www\\.|m\\.)[a-z0-9-]+\\.[a-z]{2,}",
        RegexOption.IGNORE_CASE
    )

    /**
     * Removes short pirate-site ad/navigation boilerplate lines (after T2S normalization)
     * so Reader Mode stays clean and offline AI never wastes time translating ads.
     */
    fun filterJunkParagraphs(
        origParagraphs: List<String>,
        toSimplified: (String) -> String
    ): List<String> {
        if (origParagraphs.isEmpty()) return origParagraphs
        val kept = origParagraphs.filter { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return@filter false
            if (trimmed.length >= 120) return@filter true
            val simp = toSimplified(trimmed)
            !junkRegex.containsMatchIn(simp)
        }
        return if (kept.isNotEmpty()) kept else origParagraphs
    }
}
