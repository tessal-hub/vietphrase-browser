package com.vietphrase.browser

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.vietphrase.browser.browser.BrowserUiState
import com.vietphrase.browser.browser.ReaderTheme
import com.vietphrase.browser.engine.NerCandidate

data class ReadingSessionState(
    val lastUrl: String = "",
    val lastTitle: String = "",
    val lastScrollY: Int = 0,
    val lastInReader: Boolean = false,
    val lastReaderScrollIndex: Int = 0,
    val lastActiveProfileId: Long = -1L
) {
    val hasRestorableUrl: Boolean
        get() = lastUrl.isNotBlank() &&
            !BrowserUiState.isHomeUrl(lastUrl) &&
            !lastUrl.startsWith("about:")
}

/**
 * Holds Reader preferences (persisted in vp_reader_prefs), reading session state
 * (persisted in vp_session_prefs), and lightweight UI state across configuration
 * changes and cold restarts.
 */
class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val readerPrefs = application.getSharedPreferences("vp_reader_prefs", Context.MODE_PRIVATE)
    private val sessionPrefs = application.getSharedPreferences("vp_session_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_THEME = "reader_theme"
        private const val KEY_FONT_SIZE = "reader_font_size"
        private const val KEY_USE_SERIF = "reader_use_serif"
        private const val KEY_BILINGUAL = "reader_bilingual"
        private const val KEY_SHOW_PINYIN = "show_pinyin"
        private const val KEY_PINYIN_FONT_SIZE = "pinyin_font_size_sp"
        private const val KEY_HANZI_FONT_SIZE = "hanzi_font_size_sp"
        private const val KEY_LINE_SPACING = "reader_line_spacing"
        private const val KEY_PIN_BARS = "reader_pin_bars"
        private const val KEY_VOLUME_SCROLL = "volume_scroll_enabled"

        private const val KEY_LAST_URL = "lastUrl"
        private const val KEY_LAST_TITLE = "lastTitle"
        private const val KEY_LAST_SCROLL_Y = "lastScrollY"
        private const val KEY_LAST_IN_READER = "lastInReader"
        private const val KEY_LAST_READER_SCROLL_INDEX = "lastReaderScrollIndex"
        private const val KEY_LAST_ACTIVE_PROFILE_ID = "lastActiveProfileId"
    }

    var readerTheme by mutableStateOf(loadSavedTheme())
        private set
    var readerFontSize by mutableIntStateOf(readerPrefs.getInt(KEY_FONT_SIZE, 18).coerceIn(14, 28))
        private set
    var readerUseSerif by mutableStateOf(readerPrefs.getBoolean(KEY_USE_SERIF, true))
        private set
    var readerBilingual by mutableStateOf(readerPrefs.getBoolean(KEY_BILINGUAL, false))
        private set
    var readerShowPinyin by mutableStateOf(readerPrefs.getBoolean(KEY_SHOW_PINYIN, false))
        private set
    var pinyinFontSizeSp by mutableIntStateOf(readerPrefs.getInt(KEY_PINYIN_FONT_SIZE, 13).coerceIn(10, 24))
        private set
    var hanziFontSizeSp by mutableIntStateOf(readerPrefs.getInt(KEY_HANZI_FONT_SIZE, 15).coerceIn(11, 28))
        private set
    var readerLineSpacing by mutableFloatStateOf(readerPrefs.getFloat(KEY_LINE_SPACING, 1.7f).coerceIn(1.4f, 2.1f))
        private set
    var readerKeepBarsPinned by mutableStateOf(readerPrefs.getBoolean(KEY_PIN_BARS, false))
        private set
    var volumeScrollEnabled by mutableStateOf(readerPrefs.getBoolean(KEY_VOLUME_SCROLL, true))
        private set
    var readerUseAi by mutableStateOf(false)

    var nerCandidates by mutableStateOf<List<NerCandidate>>(emptyList())
    var batchDownloading by mutableStateOf(false)
    var batchStatusText by mutableStateOf("")
    var batchProgress by mutableFloatStateOf(0f)
    var savedBatchChapterCount by mutableIntStateOf(0)

    @Volatile
    private var liveSession: ReadingSessionState = loadSavedSession()

    private fun loadSavedTheme(): ReaderTheme {
        val raw = readerPrefs.getString(KEY_THEME, ReaderTheme.SEPIA.name) ?: ReaderTheme.SEPIA.name
        return runCatching { ReaderTheme.valueOf(raw) }.getOrDefault(ReaderTheme.SEPIA)
    }

    // ---- Persisted Reader Preferences ----

    fun cycleReaderTheme() {
        updateReaderTheme(readerTheme.next())
    }

    fun updateReaderTheme(theme: ReaderTheme) {
        readerTheme = theme
        readerPrefs.edit().putString(KEY_THEME, theme.name).apply()
    }

    fun decreaseReaderFont() {
        readerFontSize = (readerFontSize - 2).coerceAtLeast(14)
        readerPrefs.edit().putInt(KEY_FONT_SIZE, readerFontSize).apply()
    }

    fun increaseReaderFont() {
        readerFontSize = (readerFontSize + 2).coerceAtMost(28)
        readerPrefs.edit().putInt(KEY_FONT_SIZE, readerFontSize).apply()
    }

    fun toggleSerif() {
        readerUseSerif = !readerUseSerif
        readerPrefs.edit().putBoolean(KEY_USE_SERIF, readerUseSerif).apply()
    }

    fun toggleBilingual() {
        readerBilingual = !readerBilingual
        readerPrefs.edit().putBoolean(KEY_BILINGUAL, readerBilingual).apply()
    }

    fun togglePinyin() {
        readerShowPinyin = !readerShowPinyin
        readerPrefs.edit().putBoolean(KEY_SHOW_PINYIN, readerShowPinyin).apply()
    }

    fun decreasePinyinFont() {
        pinyinFontSizeSp = (pinyinFontSizeSp - 1).coerceAtLeast(10)
        readerPrefs.edit().putInt(KEY_PINYIN_FONT_SIZE, pinyinFontSizeSp).apply()
    }

    fun increasePinyinFont() {
        pinyinFontSizeSp = (pinyinFontSizeSp + 1).coerceAtMost(24)
        readerPrefs.edit().putInt(KEY_PINYIN_FONT_SIZE, pinyinFontSizeSp).apply()
    }

    fun decreaseHanziFont() {
        hanziFontSizeSp = (hanziFontSizeSp - 1).coerceAtLeast(11)
        readerPrefs.edit().putInt(KEY_HANZI_FONT_SIZE, hanziFontSizeSp).apply()
    }

    fun increaseHanziFont() {
        hanziFontSizeSp = (hanziFontSizeSp + 1).coerceAtMost(28)
        readerPrefs.edit().putInt(KEY_HANZI_FONT_SIZE, hanziFontSizeSp).apply()
    }

    fun setLineSpacing(spacing: Float) {
        val clamped = spacing.coerceIn(1.4f, 2.1f)
        readerLineSpacing = clamped
        readerPrefs.edit().putFloat(KEY_LINE_SPACING, clamped).apply()
    }

    fun toggleKeepBarsPinned() {
        readerKeepBarsPinned = !readerKeepBarsPinned
        readerPrefs.edit().putBoolean(KEY_PIN_BARS, readerKeepBarsPinned).apply()
    }

    fun toggleVolumeScroll() {
        volumeScrollEnabled = !volumeScrollEnabled
        readerPrefs.edit().putBoolean(KEY_VOLUME_SCROLL, volumeScrollEnabled).apply()
    }

    // ---- Persisted Reading Session (Auto-Save & Auto-Restore) ----

    fun loadSavedSession(): ReadingSessionState {
        return ReadingSessionState(
            lastUrl = sessionPrefs.getString(KEY_LAST_URL, "") ?: "",
            lastTitle = sessionPrefs.getString(KEY_LAST_TITLE, "") ?: "",
            lastScrollY = sessionPrefs.getInt(KEY_LAST_SCROLL_Y, 0).coerceAtLeast(0),
            lastInReader = sessionPrefs.getBoolean(KEY_LAST_IN_READER, false),
            lastReaderScrollIndex = sessionPrefs.getInt(KEY_LAST_READER_SCROLL_INDEX, 0).coerceAtLeast(0),
            lastActiveProfileId = sessionPrefs.getLong(KEY_LAST_ACTIVE_PROFILE_ID, -1L)
        )
    }

    fun currentLiveSession(): ReadingSessionState = liveSession

    private fun writeSession(state: ReadingSessionState, synchronous: Boolean = false) {
        liveSession = state
        val editor = sessionPrefs.edit()
            .putString(KEY_LAST_URL, state.lastUrl)
            .putString(KEY_LAST_TITLE, state.lastTitle)
            .putInt(KEY_LAST_SCROLL_Y, state.lastScrollY.coerceAtLeast(0))
            .putBoolean(KEY_LAST_IN_READER, state.lastInReader)
            .putInt(KEY_LAST_READER_SCROLL_INDEX, state.lastReaderScrollIndex.coerceAtLeast(0))
            .putLong(KEY_LAST_ACTIVE_PROFILE_ID, state.lastActiveProfileId)
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun saveWebNavigation(
        url: String,
        title: String,
        activeProfileId: Long,
        keepInReader: Boolean = false
    ) {
        if (url.isBlank() || BrowserUiState.isHomeUrl(url) || url.startsWith("about:")) return
        val cur = liveSession
        val sameUrl = cur.lastUrl == url
        val next = ReadingSessionState(
            lastUrl = url,
            lastTitle = title.ifBlank { if (sameUrl) cur.lastTitle else "" },
            lastScrollY = if (sameUrl) cur.lastScrollY else 0,
            lastInReader = if (keepInReader) true else false,
            lastReaderScrollIndex = if (sameUrl) cur.lastReaderScrollIndex else 0,
            lastActiveProfileId = if (activeProfileId > 0L) activeProfileId else if (sameUrl) cur.lastActiveProfileId else -1L
        )
        writeSession(next, synchronous = false)
    }

    fun saveWebScrollProgress(url: String, title: String, scrollY: Int, activeProfileId: Long) {
        if (url.isBlank() || BrowserUiState.isHomeUrl(url) || url.startsWith("about:")) return
        val cur = liveSession
        val sameUrl = cur.lastUrl == url
        val next = cur.copy(
            lastUrl = url,
            lastTitle = title.ifBlank { if (sameUrl) cur.lastTitle else "" },
            lastScrollY = scrollY.coerceAtLeast(0),
            lastInReader = false,
            lastActiveProfileId = if (activeProfileId > 0L) activeProfileId else if (sameUrl) cur.lastActiveProfileId else -1L
        )
        writeSession(next, synchronous = false)
    }

    fun saveReaderSession(
        url: String,
        title: String,
        scrollIndex: Int,
        activeProfileId: Long,
        inReader: Boolean = true,
        synchronous: Boolean = false
    ) {
        if (url.isBlank() || BrowserUiState.isHomeUrl(url) || url.startsWith("about:")) return
        val cur = liveSession
        val sameUrl = cur.lastUrl == url
        val next = cur.copy(
            lastUrl = url,
            lastTitle = title.ifBlank { if (sameUrl) cur.lastTitle else "" },
            lastInReader = inReader,
            lastReaderScrollIndex = scrollIndex.coerceAtLeast(0),
            lastActiveProfileId = if (activeProfileId > 0L) activeProfileId else if (sameUrl) cur.lastActiveProfileId else -1L
        )
        writeSession(next, synchronous = synchronous)
    }

    fun updateLiveReaderScrollIndex(scrollIndex: Int) {
        liveSession = liveSession.copy(lastReaderScrollIndex = scrollIndex.coerceAtLeast(0))
    }

    fun updateActiveProfileId(profileId: Long) {
        if (profileId <= 0L) return
        val cur = liveSession
        if (cur.lastActiveProfileId != profileId) {
            writeSession(cur.copy(lastActiveProfileId = profileId), synchronous = false)
        }
    }

    fun flushSessionSync() {
        val cur = liveSession
        if (cur.hasRestorableUrl || cur.lastActiveProfileId > 0L) {
            writeSession(cur, synchronous = true)
        }
    }
}
