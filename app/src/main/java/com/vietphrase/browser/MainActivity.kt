package com.vietphrase.browser

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.vietphrase.browser.ui.theme.VpTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vietphrase.browser.browser.AdBlockEngine
import com.vietphrase.browser.browser.BatchChapterDownloader
import com.vietphrase.browser.browser.BrowserTab
import com.vietphrase.browser.browser.BrowserUiState
import com.vietphrase.browser.browser.ChapterPreloader
import com.vietphrase.browser.browser.PreloadedChapterRaw
import com.vietphrase.browser.browser.ReaderArticle
import com.vietphrase.browser.browser.ReaderTheme
import com.vietphrase.browser.browser.ResolvedSelection
import com.vietphrase.browser.browser.SelectionNameResolver
import com.vietphrase.browser.browser.SiteRuleRegistry
import com.vietphrase.browser.browser.TabManager
import com.vietphrase.browser.browser.WebViewConvertBridge
import com.vietphrase.browser.data.BookmarkItem
import com.vietphrase.browser.data.BrowserRepository
import com.vietphrase.browser.data.GlobalOverrideEntry
import com.vietphrase.browser.data.HistoryItem
import com.vietphrase.browser.data.StoryNameEntry
import com.vietphrase.browser.data.StoryProfile
import com.vietphrase.browser.data.WebDavConfig
import com.vietphrase.browser.data.WebDavSyncManager
import com.vietphrase.browser.engine.AiConfigStore
import com.vietphrase.browser.engine.AiPolishConfig
import com.vietphrase.browser.engine.AlignedResult
import com.vietphrase.browser.engine.AlignedSpan
import com.vietphrase.browser.engine.AnkiHelper
import com.vietphrase.browser.engine.AnkiResult
import com.vietphrase.browser.engine.AutoNerExtractor
import com.vietphrase.browser.engine.ChapterExporter
import com.vietphrase.browser.engine.ExportChapter
import com.vietphrase.browser.engine.FlashcardDraft
import com.vietphrase.browser.engine.NerCandidate
import com.vietphrase.browser.engine.BenchmarkResult
import com.vietphrase.browser.engine.BootstrapReport
import com.vietphrase.browser.engine.ConvertMode
import com.vietphrase.browser.engine.DictLayerType
import com.vietphrase.browser.engine.DictionaryBootstrap
import com.vietphrase.browser.engine.DictionaryManager
import com.vietphrase.browser.engine.EngineSelfTest
import com.vietphrase.browser.engine.EngineStats
import com.vietphrase.browser.engine.LocalAiPolisher
import com.vietphrase.browser.engine.LocalLlamaEngine
import com.vietphrase.browser.engine.LocalModelManager
import com.vietphrase.browser.engine.LocalModelSpec
import com.vietphrase.browser.engine.LockedTextResult
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import com.vietphrase.browser.engine.PinyinHelper
import com.vietphrase.browser.engine.RemoteAiPolisher
import com.vietphrase.browser.engine.TestCaseResult
import com.vietphrase.browser.engine.ThermalGuard
import com.vietphrase.browser.service.TtsPronunciationStore
import androidx.lifecycle.ViewModelProvider
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import com.vietphrase.browser.service.TtsPlaybackBus
import com.vietphrase.browser.service.TtsPlaybackService
import com.vietphrase.browser.ui.AddNameDialog
import com.vietphrase.browser.ui.BrowserScreen
import com.vietphrase.browser.ui.LibrarySheet
import com.vietphrase.browser.ui.PendingNavigation
import com.vietphrase.browser.ui.ReaderScreen
import com.vietphrase.browser.ui.WorkbenchScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val engine by lazy { NativeVietPhraseEngine() }
    private val localLlama by lazy { LocalLlamaEngine() }
    private val adBlockEngine by lazy { AdBlockEngine(applicationContext) }
    private val siteRuleRegistry by lazy { SiteRuleRegistry(applicationContext) }
    private val repo by lazy { BrowserRepository(applicationContext) }
    private val vm by lazy { ViewModelProvider(this)[BrowserViewModel::class.java] }

    override fun onDestroy() {
        localLlama.unloadModel()
        super.onDestroy()
    }

    // Volume key interception state updated from Compose
    @Volatile
    private var interceptVolumeKeys = false
    private var onVolumeKeyStep: ((Int) -> Unit)? = null

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (interceptVolumeKeys) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    onVolumeKeyStep?.invoke(1)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    onVolumeKeyStep?.invoke(-1)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun setImmersiveReaderWindow(
        inReader: Boolean,
        barsVisible: Boolean,
        isLightSystemBars: Boolean
    ) {
        if (inReader) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = isLightSystemBars
        controller.isAppearanceLightNavigationBars = isLightSystemBars
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (inReader && !barsVisible) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val autoStressTest = intent?.getBooleanExtra("run_stress_test", false) == true
        val initialLibTab = intent?.getIntExtra("open_library_tab", -1) ?: -1

        setContent {
            VpTheme {
                val scope = rememberCoroutineScope()
                var showLab by remember { mutableStateOf(false) }
                var showLibrary by remember { mutableStateOf(initialLibTab >= 0) }
                var libraryInitialTab by remember { mutableIntStateOf(if (initialLibTab >= 0) initialLibTab else 0) }
                var storyNamesRevision by remember { mutableIntStateOf(0) }
                var pendingNav by remember { mutableStateOf<PendingNavigation?>(null) }

                // Multi-tab state (1–5 live tabs, always opens clean Start Page instead of demo)
                val initialTab = remember { TabManager.createTab(BrowserUiState.HOME_URL) }
                var tabs by remember { mutableStateOf(listOf(initialTab)) }
                var activeTabId by remember { mutableStateOf(initialTab.id) }
                val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
                val browserState = activeTab.uiState

                fun updateTabState(tabId: String, reducer: (BrowserUiState) -> BrowserUiState) {
                    tabs = tabs.map { t ->
                        if (t.id == tabId) t.copy(uiState = reducer(t.uiState)) else t
                    }
                }

                fun updateActiveTabState(reducer: (BrowserUiState) -> BrowserUiState) {
                    updateTabState(activeTabId, reducer)
                }

                var bootMessage by remember { mutableStateOf("Đang kiểm tra bộ từ điển FULL...") }
                var bootProgress by remember { mutableFloatStateOf(0.05f) }

                // Dictionary import & AI Polish config state
                var importInProgress by remember { mutableStateOf(false) }
                var importStatusMessage by remember { mutableStateOf("") }
                var importProgress by remember { mutableFloatStateOf(0f) }
                var dictSourceLabel by remember { mutableStateOf(DictionaryBootstrap.getSourceLabel(this@MainActivity)) }
                var pendingSingleLayer by remember { mutableStateOf<DictLayerType?>(null) }
                var aiConfig by remember { mutableStateOf(AiConfigStore.load(this@MainActivity)) }
                var installedModelFiles by remember { mutableStateOf(LocalModelManager.listInstalledFiles(this@MainActivity)) }
                var loadedLocalModelPath by remember { mutableStateOf("") }
                var downloadingModelId by remember { mutableStateOf<String?>(null) }
                var downloadProgressText by remember { mutableStateOf("") }
                var downloadProgress by remember { mutableFloatStateOf(0f) }
                val downloadCancelFlag = remember { AtomicBoolean(false) }
                val polishCancelFlag = remember { AtomicBoolean(false) }
                var stressResult by remember { mutableStateOf<String?>(null) }
                var isRunningStress by remember { mutableStateOf(false) }

                fun polishCacheNamespace(cfg: AiPolishConfig): String =
                    if (cfg.provider == com.vietphrase.browser.engine.AiProvider.LOCAL_OFFLINE) {
                        "local_v3:${File(cfg.localModelPath).name}|${cfg.genrePreset.id}"
                    } else {
                        "${cfg.provider.name}|${cfg.model}|${cfg.genrePreset.id}"
                    }

                var pendingSelectionViParagraph by remember { mutableStateOf("") }
                var pendingAnkiDraft by remember { mutableStateOf<FlashcardDraft?>(null) }

                fun dispatchAnkiDraft(draft: FlashcardDraft) {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            AnkiHelper.addFlashcard(this@MainActivity, draft)
                        }
                        val msg = when (res) {
                            is AnkiResult.AddedToAnkiDroid ->
                                "Đã thêm thẻ \"${draft.wordZh}\" vào AnkiDroid (${res.deckName})!"
                            is AnkiResult.SavedToTsvFallback ->
                                "Đã lưu thẻ #${res.totalCards} vào sổ Anki (TSV) — ${res.reason}"
                            is AnkiResult.Error -> res.message
                        }
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                    }
                }

                val ankiPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { _ ->
                    pendingAnkiDraft?.let { draft ->
                        pendingAnkiDraft = null
                        dispatchAnkiDraft(draft)
                    }
                }

                // Reader Mode & Background TTS state
                val readerPrefs = remember { getSharedPreferences("vp_reader_prefs", MODE_PRIVATE) }
                var readerArticle by remember { mutableStateOf<ReaderArticle?>(null) }
                var readerTheme by remember { mutableStateOf(ReaderTheme.SEPIA) }
                var readerFontSize by remember { mutableIntStateOf(18) }
                var readerUseSerif by remember { mutableStateOf(true) }
                var readerBilingual by remember { mutableStateOf(false) }
                var readerShowPinyin by remember { mutableStateOf(readerPrefs.getBoolean("show_pinyin", false)) }
                var readerBarsVisible by remember { mutableStateOf(true) }
                var volumeScrollEnabled by remember { mutableStateOf(true) }
                var volumeScrollSeq by remember { mutableIntStateOf(0) }
                var volumeScrollDir by remember { mutableIntStateOf(1) }
                var readerUseAi by remember { mutableStateOf(false) }
                var isPolishing by remember { mutableStateOf(false) }
                var isLoadingChapter by remember { mutableStateOf(false) }
                var polishStatus by remember { mutableStateOf("") }

                // Chapter Preloader cache
                val preloadedChapters = remember { mutableStateMapOf<String, PreloadedChapterRaw>() }
                var preloadedNextUrl by remember { mutableStateOf("") }

                val ttsState by TtsPlaybackBus.state.collectAsState()

                // Keep screen awake + immersive bars + status bar icon polarity + volume key interception in sync
                LaunchedEffect(
                    readerArticle != null,
                    readerBarsVisible,
                    readerTheme,
                    showLibrary,
                    showLab,
                    volumeScrollEnabled,
                    ttsState.isPlaying
                ) {
                    val lightBars = (readerArticle != null && !showLibrary && !showLab && readerTheme.isLight)
                    setImmersiveReaderWindow(readerArticle != null, readerBarsVisible, lightBars)
                    interceptVolumeKeys = (readerArticle != null && volumeScrollEnabled && !ttsState.isPlaying && !showLibrary && !showLab)
                }
                LaunchedEffect(Unit) {
                    onVolumeKeyStep = { dir ->
                        volumeScrollDir = dir
                        volumeScrollSeq++
                    }
                }

                // Notification permission launcher (Android 13+) on first TTS start
                var pendingTtsStart by remember { mutableStateOf<Triple<String, List<String>, Int>?>(null) }
                val notifPermLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { _ ->
                    val req = pendingTtsStart
                    pendingTtsStart = null
                    if (req != null) {
                        TtsPlaybackService.startPlayback(this@MainActivity, req.first, req.second, req.third)
                    }
                }

                fun startBackgroundTts(title: String, paragraphs: List<String>, startIdx: Int) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingTtsStart = Triple(title, paragraphs, startIdx)
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        TtsPlaybackService.startPlayback(this@MainActivity, title, paragraphs, startIdx)
                    }
                }

                // SQLite-backed library & active story profile + global overrides
                var activeProfile by remember { mutableStateOf<StoryProfile?>(null) }
                var allProfiles by remember { mutableStateOf<List<StoryProfile>>(emptyList()) }
                var activeNameEntries by remember { mutableStateOf<List<StoryNameEntry>>(emptyList()) }
                var globalOverrides by remember { mutableStateOf<List<GlobalOverrideEntry>>(emptyList()) }
                var storyNamesMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
                var bookmarks by remember { mutableStateOf<List<BookmarkItem>>(emptyList()) }
                var history by remember { mutableStateOf<List<HistoryItem>>(emptyList()) }
                var pendingSelection by remember { mutableStateOf<ResolvedSelection?>(null) }
                var pendingTokenChips by remember { mutableStateOf<List<AlignedSpan>>(emptyList()) }

                var bootstrap by remember { mutableStateOf<BootstrapReport?>(null) }
                var tests by remember { mutableStateOf<List<TestCaseResult>>(emptyList()) }
                var benchmark by remember { mutableStateOf<BenchmarkResult?>(null) }
                var playgroundInput by remember {
                    mutableStateOf("第十二章：林动站在林中，手持白色的长剑。他道：“你好！”他有一头黑发。")
                }
                var playgroundClassic by remember { mutableStateOf("") }
                var playgroundAligned by remember { mutableStateOf<AlignedResult?>(null) }
                var playgroundLocked by remember { mutableStateOf<LockedTextResult?>(null) }

                fun currentModeFlags(): Int = ConvertMode.buildFlags(
                    useV2 = browserState.useV2Mode,
                    syntaxRewrite = browserState.syntaxRewriteEnabled,
                    luatNhan = browserState.luatNhanEnabled
                )

                fun refreshPlayground(text: String) {
                    if (bootstrap?.loaded != true) return
                    val v2Flags = ConvertMode.buildFlags(
                        useV2 = true,
                        syntaxRewrite = browserState.syntaxRewriteEnabled,
                        luatNhan = browserState.luatNhanEnabled
                    )
                    playgroundClassic = engine.convertSingle(text, ConvertMode.CLASSIC_FMM)
                    playgroundAligned = engine.convertAligned(text, v2Flags)
                    playgroundLocked = engine.lockNames(text)
                }

                // Merge global overrides underneath storyNames (storyNames always wins on conflicts!)
                suspend fun applyProfileAndOverridesToEngine(profile: StoryProfile?) {
                    activeProfile = profile
                    val globals = repo.getGlobalOverrides()
                    globalOverrides = globals
                    val merged = LinkedHashMap<String, String>()
                    for (g in globals) merged[g.zhKey] = g.viValue

                    if (profile == null) {
                        activeNameEntries = emptyList()
                        storyNamesMap = emptyMap()
                        updateActiveTabState {
                            it.copy(
                                activeStoryTitle = "",
                                activeStoryPrefix = "",
                                activeStoryNameCount = 0
                            )
                        }
                    } else {
                        val entries = repo.getStoryNames(profile.id)
                        val storyOnly = LinkedHashMap<String, String>(entries.size)
                        for (e in entries) {
                            storyOnly[e.zhKey] = e.viValue
                            merged[e.zhKey] = e.viValue
                        }
                        activeNameEntries = entries
                        storyNamesMap = storyOnly
                        updateActiveTabState {
                            it.copy(
                                activeStoryTitle = profile.title,
                                activeStoryPrefix = profile.urlPrefix,
                                activeStoryNameCount = entries.size
                            )
                        }
                    }
                    engine.setStoryNamesMap(merged)
                    bootstrap = bootstrap?.copy(stats = engine.getStats())
                    storyNamesRevision++
                    refreshPlayground(playgroundInput)

                    // Also reconvert currently open Reader Mode article live
                    readerArticle?.let { cur ->
                        val flags = currentModeFlags()
                        val (newTitleVi, newVp) = withContext(Dispatchers.Default) {
                            val t = if (cur.titleOrig.isNotBlank()) engine.convertSingle(cur.titleOrig, flags) else cur.titleVi
                            val ps = engine.convertBatch(cur.origParagraphs, flags)
                            t to ps
                        }
                        readerArticle = cur.copy(titleVi = newTitleVi, vpParagraphs = newVp)
                    }
                }

                suspend fun refreshLibraryLists() {
                    allProfiles = repo.getAllStoryProfiles()
                    globalOverrides = repo.getGlobalOverrides()
                    bookmarks = repo.getBookmarks()
                    history = repo.getHistory()
                }

                fun syncPageWithDb(url: String, title: String) {
                    if (url.isBlank() || url.startsWith("about:")) return
                    scope.launch {
                        if (title.isNotBlank()) {
                            repo.recordHistory(url, title)
                        }
                        val bm = repo.isBookmarked(url)
                        val matched = repo.findMatchingProfile(url)
                        updateActiveTabState { it.copy(isBookmarked = bm) }
                        if (matched?.id != activeProfile?.id) {
                            applyProfileAndOverridesToEngine(matched)
                        }
                        refreshLibraryLists()
                    }
                }

                val bridge = remember(scope) {
                    WebViewConvertBridge(
                        context = applicationContext,
                        engine = engine,
                        adBlockEngine = adBlockEngine,
                        scope = scope,
                        siteRuleRegistry = siteRuleRegistry,
                        onStateUpdate = { reducer -> updateActiveTabState(reducer) },
                        onPageNavigated = { url, title -> syncPageWithDb(url, title) }
                    )
                }

                suspend fun buildReaderArticle(
                    url: String,
                    titleOrig: String,
                    fallbackTitleVi: String,
                    origList: List<String>,
                    prevUrl: String,
                    nextUrl: String
                ): ReaderArticle {
                    val cleanOrig = withContext(Dispatchers.Default) {
                        com.vietphrase.browser.browser.ReaderTextCleaner.filterJunkParagraphs(origList) {
                            engine.toSimplified(it)
                        }
                    }
                    val flags = currentModeFlags()
                    val (titleVi, vpParas) = withContext(Dispatchers.Default) {
                        val tVi = if (titleOrig.isNotEmpty()) engine.convertSingle(titleOrig, flags) else fallbackTitleVi
                        val ps = engine.convertBatch(cleanOrig, flags)
                        tVi to ps
                    }
                    // Check AI Polish SQLite cache
                    val cacheKey = BrowserRepository.computePolishCacheKey(
                        url, polishCacheNamespace(aiConfig), cleanOrig.joinToString("\n\n")
                    )
                    val cached = repo.getCachedPolish(cacheKey)
                    val cachedParas = cached?.paragraphs?.takeIf { it.size == vpParas.size }
                    polishStatus = if (cachedParas != null) "Đã nạp bản AI từ cache (${cached.bindingsCount} Name)" else ""
                    readerUseAi = cachedParas != null

                    val profile = repo.findMatchingProfile(url)
                    if (profile != null) {
                        repo.updateReadingProgress(profile.id, url, titleVi, 0, true)
                    }

                    return ReaderArticle(
                        titleOrig = titleOrig,
                        titleVi = titleVi,
                        origParagraphs = cleanOrig,
                        vpParagraphs = vpParas,
                        polishedParagraphs = cachedParas,
                        prevUrl = prevUrl,
                        nextUrl = nextUrl,
                        pageUrl = url
                    )
                }

                fun openReaderFromEvalJson(rawJson: String) {
                    val obj = try {
                        val trimmed = rawJson.trim()
                        if (trimmed.startsWith("{")) JSONObject(trimmed)
                        else if (trimmed.startsWith("\"")) JSONObject(JSONObject("{\"v\":$trimmed}").getString("v"))
                        else null
                    } catch (_: Throwable) {
                        null
                    }
                    if (obj == null) {
                        Toast.makeText(this@MainActivity, "Không bóc được nội dung trang này", Toast.LENGTH_SHORT).show()
                        return
                    }
                    val titleOrig = obj.optString("titleOrig", "").trim()
                    val arr = obj.optJSONArray("origParagraphs")
                    val origList = mutableListOf<String>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val p = arr.optString(i, "").trim()
                            if (p.isNotEmpty()) origList.add(p)
                        }
                    }
                    if (origList.isEmpty()) {
                        Toast.makeText(this@MainActivity, "Trang không có đoạn văn để đọc", Toast.LENGTH_SHORT).show()
                        return
                    }
                    val pageUrl = obj.optString("pageUrl", browserState.currentUrl)
                    scope.launch {
                        readerBarsVisible = true
                        readerArticle = buildReaderArticle(
                            url = pageUrl,
                            titleOrig = titleOrig,
                            fallbackTitleVi = obj.optString("titleVi", ""),
                            origList = origList,
                            prevUrl = obj.optString("prevUrl", ""),
                            nextUrl = obj.optString("nextUrl", "")
                        )
                    }
                }

                fun preloadChapterInBackground(url: String) {
                    if (url.isBlank() || preloadedChapters.containsKey(url)) return
                    scope.launch {
                        val raw = ChapterPreloader.fetchAndExtract(applicationContext, url)
                        if (raw != null) {
                            preloadedChapters[url] = raw
                            if (readerArticle?.nextUrl == url) {
                                preloadedNextUrl = url
                            }
                            // Auto pre-translate next chapter offline if Local LLM is loaded & idle
                            if (aiConfig.provider == com.vietphrase.browser.engine.AiProvider.LOCAL_OFFLINE &&
                                aiConfig.autoPreloadAi &&
                                localLlama.isLoaded() &&
                                !isPolishing
                            ) {
                                val cacheKey = BrowserRepository.computePolishCacheKey(
                                    raw.url, polishCacheNamespace(aiConfig), raw.origParagraphs.joinToString("\n\n")
                                )
                                if (repo.getCachedPolish(cacheKey) == null) {
                                    val flags = currentModeFlags()
                                    val vpDraft = withContext(Dispatchers.Default) {
                                        engine.convertBatch(raw.origParagraphs, flags)
                                    }
                                    val hintNames = storyNamesMap.entries.take(30).map { it.key to it.value }
                                    val polisher = LocalAiPolisher(localLlama, aiConfig)
                                    val summary = polisher.polishParagraphsProgressively(
                                        vpEngine = engine,
                                        origParagraphs = raw.origParagraphs,
                                        fallbackVpParagraphs = vpDraft,
                                        preset = aiConfig.genrePreset,
                                        storyNamesHint = hintNames,
                                        chunkSize = 1
                                    ) { _, _, _, _ -> }
                                    if (summary.usedAiChunks > 0) {
                                        repo.putCachedPolish(cacheKey, summary.paragraphs, summary.totalBindings)
                                    }
                                }
                            }
                        }
                    }
                }

                fun navigateChapterInsideReader(targetUrl: String) {
                    if (targetUrl.isBlank()) return
                    scope.launch {
                        val cached = preloadedChapters[targetUrl]
                        if (cached != null) {
                            TtsPlaybackService.stopPlayback(this@MainActivity)
                            readerArticle = buildReaderArticle(
                                url = cached.url,
                                titleOrig = cached.titleOrig,
                                fallbackTitleVi = "",
                                origList = cached.origParagraphs,
                                prevUrl = cached.prevUrl,
                                nextUrl = cached.nextUrl
                            )
                            return@launch
                        }
                        isLoadingChapter = true
                        val fetched = ChapterPreloader.fetchAndExtract(applicationContext, targetUrl)
                        isLoadingChapter = false
                        if (fetched != null) {
                            preloadedChapters[targetUrl] = fetched
                            TtsPlaybackService.stopPlayback(this@MainActivity)
                            readerArticle = buildReaderArticle(
                                url = fetched.url,
                                titleOrig = fetched.titleOrig,
                                fallbackTitleVi = "",
                                origList = fetched.origParagraphs,
                                prevUrl = fetched.prevUrl,
                                nextUrl = fetched.nextUrl
                            )
                        } else {
                            // Fallback to WebView navigation and re-enter Reader Mode
                            Toast.makeText(this@MainActivity, "Tải qua trình duyệt...", Toast.LENGTH_SHORT).show()
                            TtsPlaybackService.stopPlayback(this@MainActivity)
                            readerArticle = null
                            pendingNav = PendingNavigation(url = targetUrl, openReaderAfter = true)
                        }
                    }
                }

                fun requestAiPolishOnReader() {
                    val art = readerArticle ?: return
                    if (!aiConfig.isConfigured) {
                        val msg = if (aiConfig.provider == com.vietphrase.browser.engine.AiProvider.LOCAL_OFFLINE) {
                            "Vui lòng tải hoặc chọn file model .gguf ở Tủ → Từ điển"
                        } else {
                            "Vui lòng nhập API key ở Tủ → Từ điển"
                        }
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                        libraryInitialTab = 2
                        showLibrary = true
                        return
                    }
                    polishCancelFlag.set(false)
                    isPolishing = true
                    val preset = aiConfig.genrePreset
                    val isLocal = aiConfig.provider == com.vietphrase.browser.engine.AiProvider.LOCAL_OFFLINE
                    val modelName = if (isLocal) File(aiConfig.localModelPath).name else aiConfig.provider.label
                    polishStatus = if (isLocal) "Đang nạp $modelName vào RAM..." else "Đang chuẩn bị (${preset.label} · khóa Name)..."

                    scope.launch {
                        val cacheKey = BrowserRepository.computePolishCacheKey(
                            art.pageUrl, polishCacheNamespace(aiConfig), art.origParagraphs.joinToString("\n\n")
                        )
                        val cached = repo.getCachedPolish(cacheKey)
                        if (cached != null && cached.paragraphs.size == art.vpParagraphs.size) {
                            isPolishing = false
                            readerArticle = art.copy(polishedParagraphs = cached.paragraphs)
                            readerUseAi = true
                            polishStatus = "Đã nạp cache AI (${cached.bindingsCount} Name được khóa)"
                            return@launch
                        }

                        val hintNames = storyNamesMap.entries.take(30).map { it.key to it.value }
                        val summary = if (isLocal) {
                            val localPolisher = LocalAiPolisher(localLlama, aiConfig)
                            val loadRes = localPolisher.ensureModelLoaded()
                            if (loadRes.isFailure) {
                                isPolishing = false
                                polishStatus = "Lỗi nạp model: ${loadRes.exceptionOrNull()?.message}"
                                Toast.makeText(this@MainActivity, polishStatus, Toast.LENGTH_LONG).show()
                                return@launch
                            }
                            loadedLocalModelPath = localLlama.getLoadedPath()
                            polishStatus = "Đang dịch offline ($modelName)..."
                            localPolisher.polishParagraphsProgressively(
                                vpEngine = engine,
                                origParagraphs = art.origParagraphs,
                                fallbackVpParagraphs = art.vpParagraphs,
                                preset = preset,
                                storyNamesHint = hintNames,
                                chunkSize = 1,
                                cancelFlag = polishCancelFlag,
                                thermalLevelProvider = { ThermalGuard.currentLevel(applicationContext) },
                                onThermalNotice = { notice -> polishStatus = notice }
                            ) { updated, done, total, bindings ->
                                readerArticle = (readerArticle ?: art).copy(polishedParagraphs = updated)
                                readerUseAi = true
                                polishStatus = "Dịch offline ($modelName): đoạn $done/$total ($bindings Name neo)"
                            }
                        } else {
                            val polisher = RemoteAiPolisher(aiConfig)
                            polisher.polishParagraphsProgressively(
                                engine = engine,
                                origParagraphs = art.origParagraphs,
                                fallbackVpParagraphs = art.vpParagraphs,
                                preset = preset,
                                storyNamesHint = hintNames,
                                chunkSize = 5
                            ) { updated, done, total, bindings ->
                                readerArticle = (readerArticle ?: art).copy(polishedParagraphs = updated)
                                readerUseAi = true
                                polishStatus = "Đang làm mượt AI: cụm $done/$total ($bindings Name khóa)..."
                            }
                        }

                        isPolishing = false
                        if (summary.usedAiChunks > 0) {
                            if (summary.usedAiChunks == summary.totalChunks) {
                                repo.putCachedPolish(cacheKey, summary.paragraphs, summary.totalBindings)
                                polishStatus = if (isLocal) {
                                    "Hoàn tất Offline ($modelName · ${summary.totalBindings} Name · đã lưu cache)"
                                } else {
                                    "Hoàn tất AI (${preset.label} · ${summary.totalBindings} Name khóa · đã lưu cache)"
                                }
                            } else {
                                polishStatus = "Xong ${summary.usedAiChunks}/${summary.totalChunks} cụm (${summary.fallbackReason ?: "đã dừng"})"
                            }
                            TtsPlaybackService.updateParagraphs(
                                this@MainActivity, art.titleVi, summary.paragraphs
                            )
                        } else {
                            polishStatus = "Giữ VP 2.2: ${summary.fallbackReason ?: "Lỗi"}"
                            Toast.makeText(this@MainActivity, polishStatus, Toast.LENGTH_LONG).show()
                        }
                    }
                }

                fun saveNameOrOverride(zh: String, vi: String, saveAsGlobal: Boolean) {
                    scope.launch {
                        if (saveAsGlobal) {
                            repo.upsertGlobalOverride(zh, vi)
                            applyProfileAndOverridesToEngine(activeProfile)
                            refreshLibraryLists()
                            Toast.makeText(this@MainActivity, "Đã lưu sửa chung: $zh = $vi", Toast.LENGTH_SHORT).show()
                        } else {
                            val profile = activeProfile
                                ?: repo.getOrCreateProfileForUrl(browserState.currentUrl, browserState.pageTitle)
                            repo.upsertStoryName(profile.id, zh, vi)
                            applyProfileAndOverridesToEngine(profile)
                            refreshLibraryLists()
                            Toast.makeText(this@MainActivity, "Đã lưu Name: $zh = $vi", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                fun deleteNameForCurrentStory(zh: String) {
                    val profile = activeProfile ?: return
                    scope.launch {
                        repo.deleteStoryName(profile.id, zh)
                        applyProfileAndOverridesToEngine(profile)
                        refreshLibraryLists()
                    }
                }

                fun deleteGlobalOverride(zh: String) {
                    scope.launch {
                        repo.deleteGlobalOverride(zh)
                        applyProfileAndOverridesToEngine(activeProfile)
                        refreshLibraryLists()
                    }
                }

                fun runStressTest50k() {
                    if (isRunningStress) return
                    isRunningStress = true
                    scope.launch {
                        val res = withContext(Dispatchers.Default) {
                            EngineSelfTest.runDatStressTest50k(applicationContext, engine)
                        }
                        stressResult = res
                        isRunningStress = false
                        bootstrap = bootstrap?.copy(stats = engine.getStats())
                        Toast.makeText(this@MainActivity, "Stress 50k xong", Toast.LENGTH_SHORT).show()
                    }
                }

                fun initEngine(forceRecompile: Boolean) {
                    scope.launch {
                        bootMessage = "Đang chuẩn bị bộ từ điển FULL..."
                        bootProgress = 0.05f
                        val report = DictionaryBootstrap.initialize(
                            context = this@MainActivity,
                            engine = engine,
                            forceRecompile = forceRecompile
                        ) { msg, p ->
                            scope.launch(Dispatchers.Main) {
                                bootMessage = msg
                                bootProgress = p
                                if (importInProgress) {
                                    importStatusMessage = msg
                                    importProgress = p
                                }
                            }
                        }
                        if (report.loaded) {
                            dictSourceLabel = report.sourceLabel
                            val testResults = withContext(Dispatchers.Default) {
                                EngineSelfTest.runAll(engine)
                            }
                            val bench = withContext(Dispatchers.Default) {
                                EngineSelfTest.runBenchmark3000(engine)
                            }
                            val initialProfile = repo.findMatchingProfile(BrowserUiState.DEMO_URL)
                            bootstrap = report.copy(stats = engine.getStats())
                            tests = testResults
                            benchmark = bench
                            applyProfileAndOverridesToEngine(initialProfile)
                            refreshLibraryLists()
                            val st = engine.getStats()
                            Log.i(
                                "VP2SelfTest",
                                "BOOT loaded=true recompiled=${report.recompiled} compileMs=${report.compileMs} mmapLoadMs=${report.mmapLoadMs} vpEntries=${st.vpEntries} gnEntries=${st.globalNameEntries} paEntries=${st.phienAmEntries} t2sEntries=${st.t2sEntries} lnRules=${st.luatNhanRules} totalMmapBytes=${st.totalMmapBytes} adblockRules=${adBlockEngine.ruleCount} globalOverrides=${globalOverrides.size}"
                            )
                            refreshPlayground(playgroundInput)
                            if (autoStressTest) {
                                runStressTest50k()
                            }
                        } else {
                            bootstrap = report
                            bootMessage = "Lỗi: ${report.error}"
                            Log.e("VP2SelfTest", "BOOT FAILED: ${report.error}")
                        }
                    }
                }

                // SAF Launchers: Dict ZIP, Single TXT, Story Names Import/Export, Full JSON Backup/Restore
                val zipImportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    importInProgress = true
                    importProgress = 0.05f
                    importStatusMessage = "Đang chuẩn bị..."
                    scope.launch {
                        val summary = DictionaryManager.importQuickTranslatorZip(
                            context = this@MainActivity, uri = uri, engine = engine
                        ) { msg, p ->
                            scope.launch(Dispatchers.Main) {
                                importStatusMessage = msg
                                importProgress = p
                            }
                        }
                        importInProgress = false
                        if (summary.error != null) {
                            importStatusMessage = "Lỗi: ${summary.error}"
                            Toast.makeText(this@MainActivity, summary.error, Toast.LENGTH_LONG).show()
                        } else {
                            dictSourceLabel = summary.sourceName
                            importStatusMessage = "Đã nạp ${summary.importedLayers.joinToString(", ")} (${summary.elapsedMs} ms)"
                            bootstrap = bootstrap?.copy(stats = engine.getStats(), sourceLabel = dictSourceLabel)
                            storyNamesRevision++
                            refreshPlayground(playgroundInput)
                            Toast.makeText(this@MainActivity, "Import thành công!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                val singleTxtLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    val layer = pendingSingleLayer ?: return@rememberLauncherForActivityResult
                    if (uri == null) return@rememberLauncherForActivityResult
                    importInProgress = true
                    importProgress = 0.1f
                    importStatusMessage = "Đang nạp ${layer.label}..."
                    scope.launch {
                        val summary = DictionaryManager.importSingleTxt(
                            context = this@MainActivity, uri = uri, layer = layer, engine = engine
                        ) { msg, p ->
                            scope.launch(Dispatchers.Main) {
                                importStatusMessage = msg
                                importProgress = p
                            }
                        }
                        importInProgress = false
                        if (summary.error != null) {
                            importStatusMessage = "Lỗi: ${summary.error}"
                            Toast.makeText(this@MainActivity, summary.error, Toast.LENGTH_LONG).show()
                        } else {
                            dictSourceLabel = DictionaryBootstrap.getSourceLabel(this@MainActivity)
                            importStatusMessage = "Đã cập nhật ${summary.importedLayers.joinToString()} (${summary.elapsedMs} ms)"
                            bootstrap = bootstrap?.copy(stats = engine.getStats(), sourceLabel = dictSourceLabel)
                            storyNamesRevision++
                            refreshPlayground(playgroundInput)
                        }
                    }
                }

                val importNamesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val pairs = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(uri)?.use { DictionaryManager.parseNamesTxtStream(it) }
                                ?: emptyList()
                        }
                        if (pairs.isEmpty()) {
                            Toast.makeText(this@MainActivity, "Không tìm thấy cặp Trung=Việt hợp lệ", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val profile = activeProfile
                            ?: repo.getOrCreateProfileForUrl(browserState.currentUrl, browserState.pageTitle)
                        val count = repo.upsertStoryNamesBatch(profile.id, pairs)
                        applyProfileAndOverridesToEngine(profile)
                        refreshLibraryLists()
                        Toast.makeText(this@MainActivity, "Đã nhập $count Name!", Toast.LENGTH_SHORT).show()
                    }
                }

                val exportNamesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("text/plain")
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val content = DictionaryManager.formatNamesTxt(
                            activeNameEntries.map { it.zhKey to it.viValue }
                        )
                        val ok = withContext(Dispatchers.IO) {
                            try {
                                contentResolver.openOutputStream(uri)?.use { out ->
                                    out.write(content.toByteArray(Charsets.UTF_8))
                                } != null
                            } catch (_: Throwable) { false }
                        }
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "Đã xuất ${activeNameEntries.size} Name" else "Lỗi xuất file",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                var nerCandidates by remember { mutableStateOf<List<NerCandidate>>(emptyList()) }
                var batchDownloading by remember { mutableStateOf(false) }
                var batchStatusText by remember { mutableStateOf("") }
                var batchProgress by remember { mutableFloatStateOf(0f) }
                var savedBatchChapterCount by remember { mutableIntStateOf(vm.savedBatchChapterCount) }
                val batchCancelFlag = remember { AtomicBoolean(false) }
                var siteRuleCount by remember { mutableIntStateOf(siteRuleRegistry.ruleCount) }
                var isFullPackInstalled by remember { mutableStateOf(DictionaryBootstrap.isFullPackInstalled(applicationContext)) }
                var ttsPronunciationRules by remember { mutableStateOf(TtsPronunciationStore.loadRules(applicationContext)) }
                var webDavConfig by remember { mutableStateOf(WebDavSyncManager.loadConfig(applicationContext)) }
                var webDavStatus by remember { mutableStateOf("") }

                LaunchedEffect(readerArticle?.pageUrl, activeNameEntries.size) {
                    val art = readerArticle
                    if (art == null) {
                        nerCandidates = emptyList()
                    } else {
                        val existing = activeNameEntries.map { it.zhKey }.toSet()
                        nerCandidates = withContext(Dispatchers.Default) {
                            AutoNerExtractor.extractCandidates(
                                origParagraphs = art.origParagraphs,
                                toSimplified = { engine.toSimplified(it) },
                                toHanViet = { engine.toHanViet(it) },
                                existingNames = existing
                            )
                        }
                    }
                }

                LaunchedEffect(activeProfile?.id, batchDownloading) {
                    val pid = activeProfile?.id
                    savedBatchChapterCount = if (pid == null) 0 else withContext(Dispatchers.IO) {
                        BatchChapterDownloader.countSavedChapters(this@MainActivity, pid)
                    }
                }

                val importSiteRulesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val raw = withContext(Dispatchers.IO) {
                            runCatching {
                                contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            }.getOrNull()
                        }
                        val count = if (raw.isNullOrBlank()) 0 else runCatching { siteRuleRegistry.importCustomRules(raw) }.getOrDefault(0)
                        siteRuleCount = siteRuleRegistry.ruleCount
                        Toast.makeText(
                            this@MainActivity,
                            if (count > 0) "Đã nạp $count rule tùy chỉnh (tổng $siteRuleCount)" else "File site_rules.json không hợp lệ",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                fun gatherExportChapters(): Pair<String, List<ExportChapter>> {
                    val prof = activeProfile
                    val saved = if (prof != null) BatchChapterDownloader.loadSavedChapters(this@MainActivity, prof.id) else emptyList()
                    if (saved.isNotEmpty()) {
                        val title = prof?.title ?: "VietPhrase Book"
                        return title to saved.map {
                            ExportChapter(it.titleOrig, it.titleVi, it.origParagraphs, it.vpParagraphs)
                        }
                    }
                    val art = readerArticle
                    if (art != null) {
                        return (prof?.title ?: art.titleVi.ifBlank { "VietPhrase Chapter" }) to listOf(
                            ExportChapter(
                                art.titleOrig,
                                art.titleVi,
                                art.origParagraphs,
                                art.displayParagraphs(readerUseAi)
                            )
                        )
                    }
                    return "VietPhrase" to emptyList()
                }

                val exportEpubLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/epub+zip")
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val (bookTitle, chapters) = withContext(Dispatchers.IO) { gatherExportChapters() }
                        if (chapters.isEmpty()) {
                            Toast.makeText(this@MainActivity, "Hãy mở 1 chương hoặc tải offline trước khi xuất", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                contentResolver.openOutputStream(uri)?.use { out ->
                                    ChapterExporter.writeEpub(
                                        bookTitle = bookTitle,
                                        chapters = chapters,
                                        includeBilingual = readerBilingual,
                                        outputStream = out
                                    )
                                } != null
                            }.getOrDefault(false)
                        }
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "Đã xuất ${chapters.size} chương sang .EPUB!" else "Lỗi ghi file EPUB",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                val exportTxtLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("text/plain")
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val (bookTitle, chapters) = withContext(Dispatchers.IO) { gatherExportChapters() }
                        if (chapters.isEmpty()) {
                            Toast.makeText(this@MainActivity, "Hãy mở 1 chương hoặc tải offline trước khi xuất", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                contentResolver.openOutputStream(uri)?.use { out ->
                                    ChapterExporter.writeTxt(
                                        bookTitle = bookTitle,
                                        chapters = chapters,
                                        includeBilingual = readerBilingual,
                                        outputStream = out
                                    )
                                } != null
                            }.getOrDefault(false)
                        }
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "Đã xuất ${chapters.size} chương sang .TXT!" else "Lỗi ghi file TXT",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                val exportBackupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val json = repo.exportFullBackupJson()
                        val ok = withContext(Dispatchers.IO) {
                            try {
                                contentResolver.openOutputStream(uri)?.use { out ->
                                    out.write(json.toByteArray(Charsets.UTF_8))
                                } != null
                            } catch (_: Throwable) { false }
                        }
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "Đã sao lưu toàn bộ dữ liệu (.json)" else "Lỗi ghi file sao lưu",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                val importBackupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val raw = withContext(Dispatchers.IO) {
                            try {
                                contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            } catch (_: Throwable) { null }
                        }
                        if (raw.isNullOrBlank()) {
                            Toast.makeText(this@MainActivity, "Không đọc được file JSON", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        try {
                            val res = repo.importFullBackupJson(raw)
                            refreshLibraryLists()
                            applyProfileAndOverridesToEngine(activeProfile ?: repo.findMatchingProfile(browserState.currentUrl))
                            Toast.makeText(
                                this@MainActivity,
                                "Đã khôi phục: ${res.profiles} truyện, ${res.names} Name, ${res.overrides} sửa chung, ${res.bookmarks} dấu trang",
                                Toast.LENGTH_LONG
                            ).show()
                        } catch (t: Throwable) {
                            Toast.makeText(this@MainActivity, "File JSON không hợp lệ: ${t.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }

                val importModelLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    downloadingModelId = "custom"
                    downloadProgress = 0.05f
                    downloadProgressText = "Đang chép file .gguf vào bộ nhớ ứng dụng..."
                    scope.launch {
                        val res = LocalModelManager.importFromUri(this@MainActivity, uri) { copied, total ->
                            scope.launch(Dispatchers.Main) {
                                downloadProgress = if (total > 0) copied.toFloat() / total.toFloat() else 0.5f
                                downloadProgressText = "Đang chép: ${copied / (1024 * 1024)} MB"
                            }
                        }
                        downloadingModelId = null
                        res.fold(
                            onSuccess = { file ->
                                installedModelFiles = LocalModelManager.listInstalledFiles(this@MainActivity)
                                val updated = aiConfig.copy(
                                    provider = com.vietphrase.browser.engine.AiProvider.LOCAL_OFFLINE,
                                    localModelPath = file.absolutePath
                                )
                                AiConfigStore.save(this@MainActivity, updated)
                                aiConfig = updated
                                downloadProgressText = "Đã nạp sẵn: ${file.name}"
                                Toast.makeText(this@MainActivity, "Đã chọn model ${file.name}", Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                downloadProgressText = "Lỗi nhập model: ${err.message}"
                            }
                        )
                    }
                }

                LaunchedEffect(Unit) {
                    installedModelFiles = LocalModelManager.listInstalledFiles(this@MainActivity)
                    if (aiConfig.localModelPath.isBlank() && installedModelFiles.isNotEmpty()) {
                        val first = installedModelFiles.first()
                        val updated = aiConfig.copy(localModelPath = first.absolutePath)
                        AiConfigStore.save(this@MainActivity, updated)
                        aiConfig = updated
                    }
                    refreshLibraryLists()
                    initEngine(forceRecompile = false)
                }

                BackHandler(enabled = readerArticle != null && !showLibrary && !showLab && pendingSelection == null) {
                    readerArticle = null
                }
                BackHandler(enabled = showLab) {
                    showLab = false
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    BrowserScreen(
                        engineReady = bootstrap?.loaded == true,
                        storyNamesRevision = storyNamesRevision,
                        tabs = tabs,
                        activeTabId = activeTabId,
                        pendingNav = pendingNav,
                        onPendingNavConsumed = { pendingNav = null },
                        bridge = bridge,
                        onTabStateChange = { tabId, reducer -> updateTabState(tabId, reducer) },
                        onSelectTab = { id ->
                            activeTabId = id
                            val targetUrl = tabs.firstOrNull { it.id == id }?.uiState?.currentUrl ?: ""
                            if (targetUrl.isNotBlank()) syncPageWithDb(targetUrl, "")
                        },
                        onNewTab = {
                            if (tabs.size < TabManager.MAX_TABS) {
                                val nt = TabManager.createTab(BrowserUiState.HOME_URL)
                                tabs = tabs + nt
                                activeTabId = nt.id
                            }
                        },
                        onCloseTab = { id ->
                            if (tabs.size > 1) {
                                val nextList = tabs.filter { it.id != id }
                                tabs = nextList
                                if (activeTabId == id) activeTabId = nextList.last().id
                            }
                        },
                        onToggleBookmark = {
                            scope.launch {
                                val isNow = repo.toggleBookmark(browserState.currentUrl, browserState.pageTitle)
                                updateActiveTabState { it.copy(isBookmarked = isNow) }
                                refreshLibraryLists()
                                Toast.makeText(
                                    this@MainActivity,
                                    if (isNow) "Đã lưu dấu trang" else "Đã bỏ dấu trang",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onSaveScrollProgress = { url, title, scrollY ->
                            scope.launch {
                                val p = repo.findMatchingProfile(url) ?: return@launch
                                repo.updateReadingProgress(p.id, url, title, scrollY, false)
                            }
                        },
                        onRequestAddName = { rawJson ->
                            val resolved = SelectionNameResolver.resolve(
                                engine = engine,
                                rawEvalJson = rawJson,
                                useV2Mode = browserState.useV2Mode
                            )
                            if (resolved == null) {
                                Toast.makeText(this@MainActivity, "Chưa lấy được vùng bôi đen", Toast.LENGTH_SHORT).show()
                            } else {
                                scope.launch {
                                    if (activeProfile == null) {
                                        val created = repo.getOrCreateProfileForUrl(
                                            browserState.currentUrl,
                                            browserState.pageTitle
                                        )
                                        applyProfileAndOverridesToEngine(created)
                                        refreshLibraryLists()
                                    }
                                    pendingTokenChips = emptyList()
                                    pendingSelectionViParagraph = ""
                                    pendingSelection = resolved
                                }
                            }
                        },
                        onRequestReader = { rawJson -> openReaderFromEvalJson(rawJson) },
                        onOpenLibrary = { tab ->
                            scope.launch {
                                refreshLibraryLists()
                                libraryInitialTab = tab
                                showLibrary = true
                            }
                        },
                        onOpenLab = { showLab = true },
                        storyProfiles = allProfiles,
                        onContinueStory = { profile ->
                            scope.launch {
                                applyProfileAndOverridesToEngine(profile)
                                pendingNav = PendingNavigation(
                                    url = profile.lastUrl,
                                    restoreScrollY = profile.lastScrollY,
                                    openReaderAfter = profile.lastInReader
                                )
                            }
                        },
                        isActiveScreen = !showLab && !showLibrary && pendingSelection == null && readerArticle == null,
                        bootMessage = bootMessage,
                        bootProgress = bootProgress,
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                    )

                    readerArticle?.let { article ->
                        ReaderScreen(
                            article = article,
                            theme = readerTheme,
                            fontSizeSp = readerFontSize,
                            useSerif = readerUseSerif,
                            bilingualMode = readerBilingual,
                            showPinyin = readerShowPinyin,
                            nerCount = nerCandidates.size,
                            volumeScrollEnabled = volumeScrollEnabled,
                            volumeScrollSeq = volumeScrollSeq,
                            volumeScrollDir = volumeScrollDir,
                            useAiPolish = readerUseAi,
                            isPolishing = isPolishing,
                            isLoadingChapter = isLoadingChapter,
                            polishStatus = polishStatus,
                            ttsState = ttsState,
                            preloadedNextUrl = preloadedNextUrl,
                            barsVisible = readerBarsVisible,
                            onBarsVisibleChange = { readerBarsVisible = it },
                            onClose = {
                                scope.launch {
                                    activeProfile?.let { p ->
                                        repo.updateReadingProgress(p.id, article.pageUrl, article.titleVi, 0, false)
                                    }
                                }
                                readerArticle = null
                            },
                            onCycleTheme = { readerTheme = readerTheme.next() },
                            onDecreaseFont = { readerFontSize = (readerFontSize - 2).coerceAtLeast(14) },
                            onIncreaseFont = { readerFontSize = (readerFontSize + 2).coerceAtMost(28) },
                            onToggleFontFamily = { readerUseSerif = !readerUseSerif },
                            onToggleBilingual = { readerBilingual = !readerBilingual },
                            onTogglePinyin = {
                                if (!PinyinHelper.isSupported) {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Pinyin yêu cầu Android 10 trở lên",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    readerShowPinyin = !readerShowPinyin
                                    readerPrefs.edit().putBoolean("show_pinyin", readerShowPinyin).apply()
                                }
                            },
                            onToggleVolumeScroll = { volumeScrollEnabled = !volumeScrollEnabled },
                            onOpenAutoNer = {
                                scope.launch {
                                    refreshLibraryLists()
                                    libraryInitialTab = 1
                                    showLibrary = true
                                }
                            },
                            onRequestAiPolish = { requestAiPolishOnReader() },
                            onCancelAiPolish = {
                                polishCancelFlag.set(true)
                                localLlama.requestCancel()
                                polishStatus = "Đang dừng dịch offline..."
                            },
                            onToggleAiView = {
                                readerUseAi = !readerUseAi
                                TtsPlaybackService.updateParagraphs(
                                    this@MainActivity, article.titleVi, article.displayParagraphs(readerUseAi)
                                )
                            },
                            onToggleSpeak = { startIdx ->
                                if (ttsState.isPlaying || ttsState.isPaused) {
                                    TtsPlaybackService.togglePause(this@MainActivity)
                                } else {
                                    startBackgroundTts(
                                        article.titleVi,
                                        article.displayParagraphs(readerUseAi),
                                        startIdx
                                    )
                                }
                            },
                            onStopSpeak = { TtsPlaybackService.stopPlayback(this@MainActivity) },
                            onCycleSpeechRate = { TtsPlaybackService.cycleSpeed(this@MainActivity) },
                            onCycleSleepTimer = { TtsPlaybackService.cycleSleepTimer(this@MainActivity) },
                            onLongPressParagraph = { _, origZh, viText ->
                                if (origZh.isBlank()) return@ReaderScreen
                                scope.launch {
                                    val aligned = withContext(Dispatchers.Default) {
                                        engine.convertAligned(origZh, currentModeFlags())
                                    }
                                    val chips = aligned.spans.filter { sp ->
                                        sp.zh.any { ch -> ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF }
                                    }.take(20)
                                    val first = chips.firstOrNull()
                                    if (activeProfile == null) {
                                        val created = repo.getOrCreateProfileForUrl(
                                            article.pageUrl.ifBlank { browserState.currentUrl },
                                            article.titleVi
                                        )
                                        applyProfileAndOverridesToEngine(created)
                                        refreshLibraryLists()
                                    }
                                    pendingTokenChips = chips
                                    pendingSelectionViParagraph = viText
                                    pendingSelection = ResolvedSelection(
                                        origParagraph = origZh,
                                        zhStart = first?.zhStart ?: 0,
                                        zhEnd = first?.zhEnd ?: origZh.length.coerceAtMost(2),
                                        initialVi = first?.vi ?: "",
                                        isConverted = true
                                    )
                                }
                            },
                            onNavigateChapter = { url -> navigateChapterInsideReader(url) },
                            onPreloadNext = { url -> preloadChapterInBackground(url) },
                            onSaveReaderProgress = { _ -> },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (showLab) {
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .safeDrawingPadding(),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Lab · VietPhrase 2.0",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    Button(onClick = { showLab = false }) {
                                        Text("Về Trình duyệt")
                                    }
                                }
                                WorkbenchScreen(
                                    bootstrap = bootstrap,
                                    tests = tests,
                                    benchmark = benchmark,
                                    stressResult = stressResult,
                                    isRunningStress = isRunningStress,
                                    storyNames = storyNamesMap,
                                    playgroundInput = playgroundInput,
                                    playgroundClassic = playgroundClassic,
                                    playgroundAligned = playgroundAligned,
                                    playgroundLocked = playgroundLocked,
                                    onPlaygroundInputChange = {
                                        playgroundInput = it
                                        refreshPlayground(it)
                                    },
                                    onAddStoryName = { zh, vi -> saveNameOrOverride(zh, vi, saveAsGlobal = false) },
                                    onRemoveStoryName = { zh -> deleteNameForCurrentStory(zh) },
                                    onRunBenchmark = {
                                        scope.launch {
                                            benchmark = withContext(Dispatchers.Default) {
                                                EngineSelfTest.runBenchmark3000(engine)
                                            }
                                        }
                                    },
                                    onRunStress50k = { runStressTest50k() },
                                    onRecompile = { initEngine(forceRecompile = true) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    pendingSelection?.let { sel ->
                        val storyTitleResolved = activeProfile?.title
                            ?: BrowserRepository.friendlyTitleForUrl(browserState.currentUrl)
                        AddNameDialog(
                            selection = sel,
                            storyTitle = storyTitleResolved,
                            storyPrefix = activeProfile?.urlPrefix ?: BrowserRepository.deriveUrlPrefix(browserState.currentUrl),
                            tokenChips = pendingTokenChips,
                            hanVietLookup = { engine.toHanViet(it) },
                            onMineAnkiCard = { wordZh, pinyin, hanViet, meaningVi ->
                                val draft = FlashcardDraft(
                                    wordZh = wordZh,
                                    pinyin = pinyin,
                                    hanViet = hanViet,
                                    meaningVi = meaningVi,
                                    sentenceZh = sel.origParagraph,
                                    sentenceVi = pendingSelectionViParagraph,
                                    sourceTitle = storyTitleResolved
                                )
                                if (AnkiHelper.isAnkiDroidInstalled(this@MainActivity) &&
                                    !AnkiHelper.hasAnkiPermission(this@MainActivity)
                                ) {
                                    pendingAnkiDraft = draft
                                    ankiPermissionLauncher.launch(AnkiHelper.ANKIDROID_PERMISSION)
                                } else {
                                    dispatchAnkiDraft(draft)
                                }
                            },
                            onDismiss = {
                                pendingSelection = null
                                pendingTokenChips = emptyList()
                                pendingSelectionViParagraph = ""
                            },
                            onSave = { zh, vi, saveAsGlobal ->
                                pendingSelection = null
                                pendingTokenChips = emptyList()
                                pendingSelectionViParagraph = ""
                                saveNameOrOverride(zh, vi, saveAsGlobal)
                            }
                        )
                    }

                    if (showLibrary) {
                        LibrarySheet(
                            initialTab = libraryInitialTab,
                            activeProfile = activeProfile,
                            allProfiles = allProfiles,
                            storyNames = activeNameEntries,
                            globalOverrides = globalOverrides,
                            nerCandidates = nerCandidates,
                            bookmarks = bookmarks,
                            history = history,
                            engineStats = bootstrap?.stats ?: EngineStats(),
                            dictSourceLabel = dictSourceLabel,
                            syntaxRewriteEnabled = browserState.syntaxRewriteEnabled,
                            luatNhanEnabled = browserState.luatNhanEnabled,
                            aiConfig = aiConfig,
                            installedModelFiles = installedModelFiles,
                            loadedLocalModelPath = loadedLocalModelPath,
                            downloadingModelId = downloadingModelId,
                            downloadProgressText = downloadProgressText,
                            downloadProgress = downloadProgress,
                            importInProgress = importInProgress,
                            importStatusMessage = importStatusMessage,
                            importProgress = importProgress,
                            siteRuleCount = siteRuleCount,
                            isFullPackInstalled = isFullPackInstalled,
                            ttsPronunciationRules = ttsPronunciationRules,
                            webDavConfig = webDavConfig,
                            webDavStatus = webDavStatus,
                            batchDownloading = batchDownloading,
                            batchStatusText = batchStatusText,
                            batchProgress = batchProgress,
                            savedBatchChapterCount = savedBatchChapterCount,
                            onDismiss = { showLibrary = false },
                            onContinueStory = { profile ->
                                scope.launch {
                                    applyProfileAndOverridesToEngine(profile)
                                    pendingNav = PendingNavigation(
                                        url = profile.lastUrl,
                                        restoreScrollY = profile.lastScrollY,
                                        openReaderAfter = profile.lastInReader
                                    )
                                }
                            },
                            onExportBackupJson = {
                                exportBackupLauncher.launch("vietphrase_backup.json")
                            },
                            onImportBackupJson = {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            onSaveWebDavConfig = { cfg ->
                                webDavConfig = cfg
                                WebDavSyncManager.saveConfig(applicationContext, cfg)
                                webDavStatus = "Đã lưu cấu hình WebDAV cục bộ"
                            },
                            onWebDavPush = { cfg ->
                                webDavConfig = cfg
                                WebDavSyncManager.saveConfig(applicationContext, cfg)
                                webDavStatus = "Đang đẩy sao lưu lên WebDAV..."
                                scope.launch {
                                    val json = repo.exportFullBackupJson()
                                    val res = WebDavSyncManager.uploadJson(cfg, json)
                                    webDavStatus = res.getOrElse { "Lỗi: ${it.message}" }
                                }
                            },
                            onWebDavPull = { cfg ->
                                webDavConfig = cfg
                                WebDavSyncManager.saveConfig(applicationContext, cfg)
                                webDavStatus = "Đang tải sao lưu từ WebDAV..."
                                scope.launch {
                                    val res = WebDavSyncManager.downloadJson(cfg)
                                    val raw = res.getOrNull()
                                    if (raw.isNullOrBlank()) {
                                        webDavStatus = "Lỗi: ${res.exceptionOrNull()?.message ?: "file trống"}"
                                    } else {
                                        runCatching {
                                            val imp = repo.importFullBackupJson(raw)
                                            refreshLibraryLists()
                                            applyProfileAndOverridesToEngine(activeProfile ?: repo.findMatchingProfile(browserState.currentUrl))
                                            webDavStatus = "Đã khôi phục ${imp.profiles} truyện & ${imp.names} Name từ WebDAV!"
                                        }.onFailure {
                                            webDavStatus = "JSON từ WebDAV không hợp lệ"
                                        }
                                    }
                                }
                            },
                            onDownloadFullPack = {
                                importInProgress = true
                                importProgress = 0.05f
                                importStatusMessage = "Đang chuẩn bị tải bộ từ điển FULL (8.1 MB)..."
                                scope.launch {
                                    val rep = DictionaryBootstrap.downloadAndInstallFullPack(
                                        context = applicationContext,
                                        engine = engine
                                    ) { msg, prog ->
                                        importStatusMessage = msg
                                        importProgress = prog
                                    }
                                    importInProgress = false
                                    isFullPackInstalled = DictionaryBootstrap.isFullPackInstalled(applicationContext)
                                    if (rep.loaded) {
                                        bootstrap = rep
                                        dictSourceLabel = rep.sourceLabel
                                        importStatusMessage = "Đã cài bộ FULL (${rep.stats.vpEntries} mục VP)!"
                                        refreshPlayground(playgroundInput)
                                    } else {
                                        importStatusMessage = rep.error ?: "Tải bộ FULL thất bại"
                                    }
                                }
                            },
                            onSaveTtsRule = { from, to ->
                                TtsPronunciationStore.saveRule(applicationContext, from, to)
                                ttsPronunciationRules = TtsPronunciationStore.loadRules(applicationContext)
                                TtsPlaybackService.reloadPronunciation(applicationContext)
                            },
                            onDeleteTtsRule = { from ->
                                TtsPronunciationStore.deleteRule(applicationContext, from)
                                ttsPronunciationRules = TtsPronunciationStore.loadRules(applicationContext)
                                TtsPlaybackService.reloadPronunciation(applicationContext)
                            },
                            onStartBatchDownload = { maxCh ->
                                val startUrl = (readerArticle?.pageUrl?.takeIf { it.isNotBlank() }
                                    ?: browserState.currentUrl)
                                if (startUrl.isBlank() || BrowserUiState.isHomeUrl(startUrl)) {
                                    Toast.makeText(this@MainActivity, "Hãy mở 1 chương truyện trước khi tải offline", Toast.LENGTH_SHORT).show()
                                } else {
                                    batchCancelFlag.set(false)
                                    batchDownloading = true
                                    batchProgress = 0f
                                    batchStatusText = "Bắt đầu tải $maxCh chương..."
                                    scope.launch {
                                        val prof = activeProfile ?: repo.getOrCreateProfileForUrl(
                                            startUrl,
                                            readerArticle?.titleVi ?: browserState.pageTitle
                                        ).also {
                                            applyProfileAndOverridesToEngine(it)
                                            refreshLibraryLists()
                                        }
                                        val saved = BatchChapterDownloader.downloadBatch(
                                            context = applicationContext,
                                            profileId = prof.id,
                                            startUrl = startUrl,
                                            maxChapters = maxCh,
                                            engine = engine,
                                            modeFlags = currentModeFlags(),
                                            cancelFlag = batchCancelFlag
                                        ) { prog ->
                                            withContext(Dispatchers.Main) {
                                                batchProgress = prog.done.toFloat() / prog.total.coerceAtLeast(1)
                                                batchStatusText = "Đã tải ${prog.done}/${prog.total}: ${prog.currentTitle}"
                                            }
                                        }
                                        batchDownloading = false
                                        savedBatchChapterCount = saved.size
                                        batchStatusText = if (saved.isNotEmpty()) {
                                            "Hoàn tất lưu offline ${saved.size} chương!"
                                        } else {
                                            "Không trích xuất được chương từ trang hiện tại"
                                        }
                                    }
                                }
                            },
                            onCancelBatchDownload = {
                                batchCancelFlag.set(true)
                                batchStatusText = "Đang dừng tải..."
                            },
                            onExportEpub = {
                                val slug = (activeProfile?.title ?: "vietphrase_book").replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(32)
                                exportEpubLauncher.launch("${slug}.epub")
                            },
                            onExportTxt = {
                                val slug = (activeProfile?.title ?: "vietphrase_book").replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(32)
                                exportTxtLauncher.launch("${slug}.txt")
                            },
                            onImportSiteRulesJson = {
                                importSiteRulesLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            onSelectProfile = { profile ->
                                scope.launch {
                                    applyProfileAndOverridesToEngine(profile)
                                    refreshLibraryLists()
                                }
                            },
                            onUpdateProfileMeta = { id, title, prefix ->
                                scope.launch {
                                    repo.updateProfileMeta(id, title, prefix)
                                    val updated = repo.getAllStoryProfiles().find { it.id == id }
                                    applyProfileAndOverridesToEngine(updated)
                                    refreshLibraryLists()
                                }
                            },
                            onAddStoryName = { zh, vi -> saveNameOrOverride(zh, vi, saveAsGlobal = false) },
                            onDeleteStoryName = { zh -> deleteNameForCurrentStory(zh) },
                            onAddGlobalOverride = { zh, vi -> saveNameOrOverride(zh, vi, saveAsGlobal = true) },
                            onDeleteGlobalOverride = { zh -> deleteGlobalOverride(zh) },
                            onImportStoryNamesTxt = {
                                importNamesLauncher.launch(arrayOf("text/plain", "text/*", "*/*"))
                            },
                            onExportStoryNamesTxt = {
                                val slug = (activeProfile?.title ?: "story")
                                    .replace(Regex("[^a-zA-Z0-9_-]+"), "_")
                                    .trim('_')
                                    .ifBlank { "story" }
                                exportNamesLauncher.launch("Names_$slug.txt")
                            },
                            onToggleSyntaxRewrite = { enabled ->
                                updateActiveTabState { it.copy(syntaxRewriteEnabled = enabled) }
                                refreshPlayground(playgroundInput)
                            },
                            onToggleLuatNhan = { enabled ->
                                updateActiveTabState { it.copy(luatNhanEnabled = enabled) }
                                refreshPlayground(playgroundInput)
                            },
                            onSaveAiConfig = { cfg ->
                                AiConfigStore.save(this@MainActivity, cfg)
                                aiConfig = cfg
                                Toast.makeText(
                                    this@MainActivity,
                                    "Đã lưu cấu hình AI (${cfg.provider.label} · ${cfg.genrePreset.label})",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onDownloadLocalModel = { spec ->
                                if (downloadingModelId != null) return@LibrarySheet
                                downloadCancelFlag.set(false)
                                downloadingModelId = spec.id
                                downloadProgress = 0.02f
                                downloadProgressText = "Đang kết nối tải ${spec.displayName}..."
                                scope.launch {
                                    val res = LocalModelManager.downloadModel(
                                        context = this@MainActivity,
                                        spec = spec,
                                        cancelFlag = downloadCancelFlag
                                    ) { done, total ->
                                        scope.launch(Dispatchers.Main) {
                                            downloadProgress = if (total > 0) done.toFloat() / total.toFloat() else 0f
                                            downloadProgressText = "Đang tải ${spec.displayName}: ${done / (1024 * 1024)} / ${total / (1024 * 1024)} MB"
                                        }
                                    }
                                    downloadingModelId = null
                                    res.fold(
                                        onSuccess = { file ->
                                            installedModelFiles = LocalModelManager.listInstalledFiles(this@MainActivity)
                                            val updated = aiConfig.copy(
                                                provider = com.vietphrase.browser.engine.AiProvider.LOCAL_OFFLINE,
                                                localModelPath = file.absolutePath
                                            )
                                            AiConfigStore.save(this@MainActivity, updated)
                                            aiConfig = updated
                                            downloadProgressText = "Đã tải xong: ${spec.displayName}"
                                            Toast.makeText(this@MainActivity, "Tải xong ${spec.displayName}!", Toast.LENGTH_SHORT).show()
                                        },
                                        onFailure = { err ->
                                            downloadProgressText = err.message ?: "Lỗi tải model"
                                        }
                                    )
                                }
                            },
                            onCancelLocalDownload = {
                                downloadCancelFlag.set(true)
                                downloadProgressText = "Đang tạm dừng tải..."
                            },
                            onSelectLocalModel = { file ->
                                val updated = aiConfig.copy(
                                    provider = com.vietphrase.browser.engine.AiProvider.LOCAL_OFFLINE,
                                    localModelPath = file.absolutePath
                                )
                                AiConfigStore.save(this@MainActivity, updated)
                                aiConfig = updated
                                Toast.makeText(this@MainActivity, "Đã chọn ${file.name}", Toast.LENGTH_SHORT).show()
                            },
                            onDeleteLocalModel = { file ->
                                if (loadedLocalModelPath == file.absolutePath) {
                                    localLlama.unloadModel()
                                    loadedLocalModelPath = ""
                                }
                                LocalModelManager.deleteModel(file)
                                installedModelFiles = LocalModelManager.listInstalledFiles(this@MainActivity)
                                if (aiConfig.localModelPath == file.absolutePath) {
                                    val updated = aiConfig.copy(localModelPath = "")
                                    AiConfigStore.save(this@MainActivity, updated)
                                    aiConfig = updated
                                }
                                Toast.makeText(this@MainActivity, "Đã xóa ${file.name}", Toast.LENGTH_SHORT).show()
                            },
                            onUnloadLocalModel = {
                                localLlama.unloadModel()
                                loadedLocalModelPath = ""
                                Toast.makeText(this@MainActivity, "Đã giải phóng RAM model offline", Toast.LENGTH_SHORT).show()
                            },
                            onImportLocalModelFile = {
                                importModelLauncher.launch(arrayOf("*/*"))
                            },
                            onImportZip = {
                                zipImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                            },
                            onImportSingleLayer = { layer ->
                                pendingSingleLayer = layer
                                singleTxtLauncher.launch(arrayOf("text/plain", "text/*", "*/*"))
                            },
                            onRestoreSampleDicts = {
                                importInProgress = true
                                initEngine(forceRecompile = true)
                                importInProgress = false
                                importStatusMessage = "Đang khôi phục bộ từ điển FULL..."
                            },
                            onOpenLab = {
                                showLibrary = false
                                showLab = true
                            },
                            onOpenUrl = { url -> pendingNav = PendingNavigation(url = url) },
                            onDeleteBookmark = { id ->
                                scope.launch {
                                    repo.deleteBookmark(id)
                                    val bm = repo.isBookmarked(browserState.currentUrl)
                                    updateActiveTabState { it.copy(isBookmarked = bm) }
                                    refreshLibraryLists()
                                }
                            },
                            onClearHistory = {
                                scope.launch {
                                    repo.clearHistory()
                                    refreshLibraryLists()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
