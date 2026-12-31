package com.vietphrase.browser.browser

enum class ReadingTheme(val jsValue: String, val label: String) {
    OFF("off", "Sáng"),
    DARK("dark", "Tối"),
    SEPIA("sepia", "Sepia");

    fun next(): ReadingTheme = when (this) {
        OFF -> DARK
        DARK -> SEPIA
        SEPIA -> OFF
    }
}

enum class SiteCategory(val label: String) {
    TAIWAN_CLEAN("Đài Loan (sạch)"),
    SIMPLIFIED_STV("Giản thể (STV)"),
    OFFICIAL("Chính chủ")
}

data class PresetSite(
    val label: String,
    val url: String,
    val subtitle: String = "",
    val category: SiteCategory = SiteCategory.SIMPLIFIED_STV
)

data class BrowserUiState(
    val urlInput: String = "",
    val currentUrl: String = HOME_URL,
    val pageTitle: String = "Tab mới",
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val convertEnabled: Boolean = true,
    val useV2Mode: Boolean = true,
    val syntaxRewriteEnabled: Boolean = true,
    val luatNhanEnabled: Boolean = true,
    val theme: ReadingTheme = ReadingTheme.OFF,
    val desktopMode: Boolean = false,
    val adBlockEnabled: Boolean = true,
    val blockedAdsCount: Int = 0,
    val isBookmarked: Boolean = false,
    val activeStoryTitle: String = "",
    val activeStoryPrefix: String = "",
    val activeStoryNameCount: Int = 0,
    val lastBatchNodes: Int = 0,
    val lastBatchMs: Double = 0.0,
    val totalTranslatedNodes: Int = 0,
    val chapterPrevUrl: String = "",
    val chapterNextUrl: String = "",
    val isBotCheckPage: Boolean = false
) {
    companion object {
        const val HOME_URL = "vp://home"
        const val DEMO_URL = "https://appassets.androidplatform.net/assets/demo_chapter.html"

        fun isHomeUrl(url: String): Boolean =
            url.isBlank() || url == HOME_URL || url == "about:blank"

        val PRESETS = listOf(
            // Đài Loan (Phồn thể — server khỏe, ít quảng cáo, auto T2S trong C++)
            PresetSite("Czbooks", "https://czbooks.net", "Cuồng Nhân · ít popup", SiteCategory.TAIWAN_CLEAN),
            PresetSite("Twkan", "https://twkan.com", "Kho lớn · bền domain", SiteCategory.TAIWAN_CLEAN),
            PresetSite("Sto", "https://www.sto.cx", "Gọn nhẹ · truyện hoàn", SiteCategory.TAIWAN_CLEAN),

            // Giản thể (nguồn ruột STV, HTML dễ bóc cho Reader Mode)
            PresetSite("69Shuba", "https://www.69shuba.com", "Top 1 STV · text chuẩn", SiteCategory.SIMPLIFIED_STV),
            PresetSite("Piaotia", "https://www.piaotia.com", "Phiêu Thiên · siêu nhẹ", SiteCategory.SIMPLIFIED_STV),
            PresetSite("Uukanshu", "https://uukanshu.cc", "Kho Qidian · load nhanh", SiteCategory.SIMPLIFIED_STV),
            PresetSite("23us", "https://www.23us.so", "Đỉnh Điểm · tiên hiệp", SiteCategory.SIMPLIFIED_STV),
            PresetSite("Xbanxia", "https://www.xbanxia.com", "HTML sạch · ngôn tình", SiteCategory.SIMPLIFIED_STV),
            PresetSite("Shuhaige", "https://m.shuhaige.net", "Mobile nhẹ · ít rác", SiteCategory.SIMPLIFIED_STV),

            // Chính chủ (text sạch; Qimao free, Qidian/QQ khóa VIP sau ~50 chương)
            PresetSite("Qidian", "https://m.qidian.com", "Khởi Điểm · mobile", SiteCategory.OFFICIAL),
            PresetSite("QQ Reading", "https://mbook.read.qq.com", "Bản mobile nhẹ", SiteCategory.OFFICIAL),
            PresetSite("Qimao", "https://www.qimao.com", "Thất Miêu · free dài kỳ", SiteCategory.OFFICIAL),
            PresetSite("Rongshuxia", "https://www.rongshuxia.com", "Hệ thống Qidian", SiteCategory.OFFICIAL)
        )
    }
}
