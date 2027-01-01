package com.vietphrase.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.data.BookmarkItem
import com.vietphrase.browser.data.GlobalOverrideEntry
import com.vietphrase.browser.data.HistoryItem
import com.vietphrase.browser.data.StoryNameEntry
import com.vietphrase.browser.data.StoryProfile
import com.vietphrase.browser.browser.OfflineChapter
import com.vietphrase.browser.data.WebDavConfig
import com.vietphrase.browser.engine.AiPolishConfig
import com.vietphrase.browser.engine.DictLayerType
import com.vietphrase.browser.engine.EngineStats
import com.vietphrase.browser.engine.LocalModelSpec
import com.vietphrase.browser.engine.NerCandidate
import com.vietphrase.browser.engine.ReverseHit
import com.vietphrase.browser.engine.UpdateInfo
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySheet(
    initialTab: Int = 0,
    activeProfile: StoryProfile?,
    allProfiles: List<StoryProfile>,
    storyNames: List<StoryNameEntry>,
    globalOverrides: List<GlobalOverrideEntry>,
    nerCandidates: List<NerCandidate> = emptyList(),
    bookmarks: List<BookmarkItem>,
    history: List<HistoryItem>,
    engineStats: EngineStats,
    dictSourceLabel: String,
    syntaxRewriteEnabled: Boolean,
    luatNhanEnabled: Boolean,
    aiConfig: AiPolishConfig,
    installedModelFiles: List<File>,
    loadedLocalModelPath: String,
    downloadingModelId: String?,
    downloadProgressText: String,
    downloadProgress: Float,
    importInProgress: Boolean,
    importStatusMessage: String,
    importProgress: Float,
    siteRuleCount: Int = 0,
    isFullPackInstalled: Boolean = false,
    ttsPronunciationRules: Map<String, String> = emptyMap(),
    webDavConfig: WebDavConfig = WebDavConfig(),
    webDavStatus: String = "",
    batchDownloading: Boolean = false,
    batchStatusText: String = "",
    batchProgress: Float = 0f,
    savedBatchChapterCount: Int = 0,
    appVersionName: String = "",
    updateChecking: Boolean = false,
    updateStatus: String = "",
    updateInfo: UpdateInfo? = null,
    onCheckUpdate: () -> Unit = {},
    onOpenUpdate: () -> Unit = {},
    offlineChapters: List<OfflineChapter> = emptyList(),
    offlineBytes: Long = 0L,
    onOpenOfflineChapter: (OfflineChapter) -> Unit = {},
    onDeleteOfflineChapter: (OfflineChapter) -> Unit = {},
    onClearOfflineChapters: () -> Unit = {},
    fullPackDownloading: Boolean = false,
    onCancelFullPack: () -> Unit = {},
    onUpdateSiteRulesOnline: () -> Unit = {},
    siteRulesUpdating: Boolean = false,
    dictBackupAvailable: Boolean = false,
    onRestoreDictBackup: () -> Unit = {},
    onCancelDictImport: () -> Unit = {},
    onReverseSearch: suspend (String) -> List<ReverseHit> = { emptyList() },
    onSaveStorySources: (Long, List<String>) -> Unit = { _, _ -> },
    onPromoteStoryNamesToGlobal: () -> Unit = {},
    onImportStoryFile: () -> Unit = {},
    onDismiss: () -> Unit,
    onContinueStory: (StoryProfile) -> Unit,
    onDeleteProfile: (StoryProfile) -> Unit = {},
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onSaveWebDavConfig: (WebDavConfig) -> Unit = {},
    onWebDavPush: (WebDavConfig) -> Unit = {},
    onWebDavPull: (WebDavConfig) -> Unit = {},
    onStartBatchDownload: (maxChapters: Int) -> Unit = {},
    onCancelBatchDownload: () -> Unit = {},
    onExportEpub: () -> Unit = {},
    onExportTxt: () -> Unit = {},
    onSelectProfile: (StoryProfile) -> Unit,
    onUpdateProfileMeta: (storyId: Long, title: String, urlPrefix: String) -> Unit,
    onAddStoryName: (zh: String, vi: String) -> Unit,
    onDeleteStoryName: (zh: String) -> Unit,
    onAddGlobalOverride: (zh: String, vi: String) -> Unit,
    onDeleteGlobalOverride: (zh: String) -> Unit,
    onImportStoryNamesTxt: () -> Unit,
    onExportStoryNamesTxt: () -> Unit,
    onToggleSyntaxRewrite: (Boolean) -> Unit,
    onToggleLuatNhan: (Boolean) -> Unit,
    onSaveAiConfig: (AiPolishConfig) -> Unit,
    onDownloadLocalModel: (LocalModelSpec) -> Unit,
    onCancelLocalDownload: () -> Unit,
    onSelectLocalModel: (File) -> Unit,
    onDeleteLocalModel: (File) -> Unit,
    onUnloadLocalModel: () -> Unit,
    onImportLocalModelFile: () -> Unit,
    onImportZip: () -> Unit,
    onImportSingleLayer: (DictLayerType) -> Unit,
    onRestoreSampleDicts: () -> Unit,
    onDownloadFullPack: () -> Unit = {},
    onSaveTtsRule: (from: String, to: String) -> Unit = { _, _ -> },
    onDeleteTtsRule: (from: String) -> Unit = {},
    onImportSiteRulesJson: () -> Unit = {},
    onOpenLab: () -> Unit = {},
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onClearHistory: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tabIndex by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            TabRow(selectedTabIndex = tabIndex) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text("Tủ (${allProfiles.size})", fontSize = 12.sp, maxLines = 1) }
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    text = { Text("Names (${storyNames.size})", fontSize = 12.sp, maxLines = 1) }
                )
                Tab(
                    selected = tabIndex == 2,
                    onClick = { tabIndex = 2 },
                    text = { Text("Từ điển", fontSize = 12.sp, maxLines = 1) }
                )
                Tab(
                    selected = tabIndex == 3,
                    onClick = { tabIndex = 3 },
                    text = { Text("Lưu", fontSize = 12.sp, maxLines = 1) }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (tabIndex) {
                0 -> LibraryStoriesTab(
                    allProfiles = allProfiles,
                    activeProfileId = activeProfile?.id,
                    batchDownloading = batchDownloading,
                    batchStatusText = batchStatusText,
                    batchProgress = batchProgress,
                    savedBatchChapterCount = savedBatchChapterCount,
                    webDavConfig = webDavConfig,
                    webDavStatus = webDavStatus,
                    onContinueStory = { p ->
                        onContinueStory(p)
                        onDismiss()
                    },
                    onDeleteProfile = onDeleteProfile,
                    onExportBackupJson = onExportBackupJson,
                    onImportBackupJson = onImportBackupJson,
                    onSaveWebDavConfig = onSaveWebDavConfig,
                    onWebDavPush = onWebDavPush,
                    onWebDavPull = onWebDavPull,
                    onStartBatchDownload = onStartBatchDownload,
                    onCancelBatchDownload = onCancelBatchDownload,
                    onExportEpub = onExportEpub,
                    onExportTxt = onExportTxt,
                    offlineChapters = offlineChapters,
                    offlineBytes = offlineBytes,
                    onOpenOfflineChapter = onOpenOfflineChapter,
                    onDeleteOfflineChapter = onDeleteOfflineChapter,
                    onClearOfflineChapters = onClearOfflineChapters,
                    onImportStoryFile = onImportStoryFile
                )
                1 -> LibraryNamesTab(
                    activeProfile = activeProfile,
                    allProfiles = allProfiles,
                    storyNames = storyNames,
                    globalOverrides = globalOverrides,
                    nerCandidates = nerCandidates,
                    onSelectProfile = onSelectProfile,
                    onUpdateProfileMeta = onUpdateProfileMeta,
                    onAddStoryName = onAddStoryName,
                    onDeleteStoryName = onDeleteStoryName,
                    onAddGlobalOverride = onAddGlobalOverride,
                    onDeleteGlobalOverride = onDeleteGlobalOverride,
                    onImportStoryNamesTxt = onImportStoryNamesTxt,
                    onExportStoryNamesTxt = onExportStoryNamesTxt,
                    onReverseSearch = onReverseSearch,
                    onSaveStorySources = onSaveStorySources,
                    onPromoteStoryNamesToGlobal = onPromoteStoryNamesToGlobal
                )
                2 -> LibraryDictionaryTab(
                    stats = engineStats,
                    sourceLabel = dictSourceLabel,
                    syntaxRewriteEnabled = syntaxRewriteEnabled,
                    luatNhanEnabled = luatNhanEnabled,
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
                    onToggleSyntaxRewrite = onToggleSyntaxRewrite,
                    onToggleLuatNhan = onToggleLuatNhan,
                    onSaveAiConfig = onSaveAiConfig,
                    onDownloadLocalModel = onDownloadLocalModel,
                    onCancelLocalDownload = onCancelLocalDownload,
                    onSelectLocalModel = onSelectLocalModel,
                    onDeleteLocalModel = onDeleteLocalModel,
                    onUnloadLocalModel = onUnloadLocalModel,
                    onImportLocalModelFile = onImportLocalModelFile,
                    onImportZip = onImportZip,
                    onImportSingleLayer = onImportSingleLayer,
                    onRestoreSampleDicts = onRestoreSampleDicts,
                    onDownloadFullPack = onDownloadFullPack,
                    onSaveTtsRule = onSaveTtsRule,
                    onDeleteTtsRule = onDeleteTtsRule,
                    onImportSiteRulesJson = onImportSiteRulesJson,
                    onOpenLab = onOpenLab,
                    appVersionName = appVersionName,
                    updateChecking = updateChecking,
                    updateStatus = updateStatus,
                    updateInfo = updateInfo,
                    onCheckUpdate = onCheckUpdate,
                    onOpenUpdate = onOpenUpdate,
                    fullPackDownloading = fullPackDownloading,
                    onCancelFullPack = onCancelFullPack,
                    onUpdateSiteRulesOnline = onUpdateSiteRulesOnline,
                    siteRulesUpdating = siteRulesUpdating,
                    dictBackupAvailable = dictBackupAvailable,
                    onRestoreDictBackup = onRestoreDictBackup,
                    onCancelDictImport = onCancelDictImport
                )
                3 -> LibrarySavedTab(
                    bookmarks = bookmarks,
                    history = history,
                    onOpenUrl = {
                        onOpenUrl(it)
                        onDismiss()
                    },
                    onDeleteBookmark = onDeleteBookmark,
                    onClearHistory = onClearHistory
                )
            }
        }
    }
}
