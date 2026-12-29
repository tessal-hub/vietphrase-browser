package com.vietphrase.browser.engine

import android.content.Context

enum class AiProvider(val label: String, val defaultModel: String, val defaultBaseUrl: String) {
    LOCAL_OFFLINE("Offline (GGUF)", "HY-MT1.5-1.8B", ""),
    GEMINI("Gemini", "gemini-2.5-flash", "https://generativelanguage.googleapis.com"),
    OPENAI_COMPATIBLE("OpenAI / API", "gpt-4o-mini", "https://api.openai.com/v1")
}

enum class AiGenrePreset(val id: String, val label: String, val styleGuide: String) {
    XIANXIA(
        "xianxia",
        "Tiên hiệp",
        "Văn phong tiên hiệp/huyền huyễn cổ trang trang trọng, giữ thuật ngữ tu chân (cảnh giới, linh lực, công pháp). Xưng hô cổ: ta/ngươi/hắn/nàng/tiền bối/vãn bối/đạo hữu."
    ),
    URBAN(
        "urban",
        "Đô thị",
        "Văn phong đô thị hiện đại tự nhiên như tiểu thuyết Việt. Xưng hô đời thường: tôi/anh/em/cậu/hắn/cô ấy, hạn chế từ Hán Việt nặng nề."
    ),
    WUXIA(
        "wuxia",
        "Kiếm hiệp",
        "Văn phong giang hồ võ hiệp hào sảng, súc tích. Xưng hô: tại hạ/các hạ/huynh đệ/tiền bối/ta/ngươi, giữ tên chiêu thức và môn phái."
    ),
    SCIFI(
        "scifi",
        "Khoa huyễn",
        "Văn phong khoa học viễn tưởng sắc nét, hiện đại, chuẩn thuật ngữ kỹ thuật/quân sự. Xưng hô: tôi/anh/hắn/cô ta/chỉ huy."
    )
}

data class AiPolishConfig(
    val provider: AiProvider = AiProvider.LOCAL_OFFLINE,
    val apiKey: String = "",
    val baseUrl: String = AiProvider.GEMINI.defaultBaseUrl,
    val model: String = AiProvider.GEMINI.defaultModel,
    val customPrompt: String = "",
    val genrePreset: AiGenrePreset = AiGenrePreset.XIANXIA,
    val localModelPath: String = "",
    val localThreads: Int = 4,
    val autoPreloadAi: Boolean = true
) {
    val isConfigured: Boolean
        get() = when (provider) {
            AiProvider.LOCAL_OFFLINE -> localModelPath.isNotBlank()
            else -> apiKey.isNotBlank()
        }
}

object AiConfigStore {
    private const val PREFS = "vp_ai_polish_prefs"
    private const val K_PROVIDER = "provider"
    private const val K_API_KEY = "api_key"
    private const val K_BASE_URL = "base_url"
    private const val K_MODEL = "model"
    private const val K_PROMPT = "custom_prompt"
    private const val K_GENRE = "genre_preset"
    private const val K_LOCAL_PATH = "local_model_path"
    private const val K_LOCAL_THREADS = "local_threads"
    private const val K_AUTO_PRELOAD = "auto_preload_ai"

    fun load(context: Context): AiPolishConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val provName = p.getString(K_PROVIDER, AiProvider.LOCAL_OFFLINE.name)
        val provider = AiProvider.entries.firstOrNull { it.name == provName } ?: AiProvider.LOCAL_OFFLINE
        val genreId = p.getString(K_GENRE, AiGenrePreset.XIANXIA.id)
        val genre = AiGenrePreset.entries.firstOrNull { it.id == genreId } ?: AiGenrePreset.XIANXIA
        return AiPolishConfig(
            provider = provider,
            apiKey = p.getString(K_API_KEY, "") ?: "",
            baseUrl = p.getString(K_BASE_URL, AiProvider.GEMINI.defaultBaseUrl)?.ifBlank { AiProvider.GEMINI.defaultBaseUrl }
                ?: AiProvider.GEMINI.defaultBaseUrl,
            model = p.getString(K_MODEL, AiProvider.GEMINI.defaultModel)?.ifBlank { AiProvider.GEMINI.defaultModel }
                ?: AiProvider.GEMINI.defaultModel,
            customPrompt = p.getString(K_PROMPT, "") ?: "",
            genrePreset = genre,
            localModelPath = p.getString(K_LOCAL_PATH, "") ?: "",
            localThreads = p.getInt(K_LOCAL_THREADS, 4).coerceIn(2, 6),
            autoPreloadAi = p.getBoolean(K_AUTO_PRELOAD, true)
        )
    }

    fun save(context: Context, cfg: AiPolishConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(K_PROVIDER, cfg.provider.name)
            .putString(K_API_KEY, cfg.apiKey.trim())
            .putString(K_BASE_URL, cfg.baseUrl.trim())
            .putString(K_MODEL, cfg.model.trim())
            .putString(K_PROMPT, cfg.customPrompt.trim())
            .putString(K_GENRE, cfg.genrePreset.id)
            .putString(K_LOCAL_PATH, cfg.localModelPath.trim())
            .putInt(K_LOCAL_THREADS, cfg.localThreads.coerceIn(2, 6))
            .putBoolean(K_AUTO_PRELOAD, cfg.autoPreloadAi)
            .apply()
    }
}
