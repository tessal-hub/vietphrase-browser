package com.vietphrase.browser

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.vietphrase.browser.browser.ReaderTheme
import com.vietphrase.browser.engine.NerCandidate

/**
 * Holds lightweight Reader & batch-job UI state across configuration changes
 * (screen rotation, dark-mode switches, split-screen resizing).
 */
class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val readerPrefs = application.getSharedPreferences("vp_reader_prefs", Context.MODE_PRIVATE)

    var readerTheme by mutableStateOf(ReaderTheme.SEPIA)
    var readerFontSize by mutableIntStateOf(18)
    var readerUseSerif by mutableStateOf(true)
    var readerBilingual by mutableStateOf(false)
    var readerShowPinyin by mutableStateOf(readerPrefs.getBoolean("show_pinyin", false))
    var volumeScrollEnabled by mutableStateOf(true)
    var readerUseAi by mutableStateOf(false)

    var nerCandidates by mutableStateOf<List<NerCandidate>>(emptyList())
    var batchDownloading by mutableStateOf(false)
    var batchStatusText by mutableStateOf("")
    var batchProgress by mutableFloatStateOf(0f)
    var savedBatchChapterCount by mutableIntStateOf(0)

    fun togglePinyin() {
        readerShowPinyin = !readerShowPinyin
        readerPrefs.edit().putBoolean("show_pinyin", readerShowPinyin).apply()
    }
}
