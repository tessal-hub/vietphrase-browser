package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.data.BookmarkItem
import com.vietphrase.browser.data.GlobalOverrideEntry
import com.vietphrase.browser.data.HistoryItem
import com.vietphrase.browser.data.StoryNameEntry
import com.vietphrase.browser.data.StoryProfile
import com.vietphrase.browser.engine.AiGenrePreset
import com.vietphrase.browser.engine.AiPolishConfig
import com.vietphrase.browser.engine.AiProvider
import com.vietphrase.browser.engine.DictLayerType
import com.vietphrase.browser.engine.EngineStats
import com.vietphrase.browser.engine.LocalModelManager
import com.vietphrase.browser.engine.LocalModelSpec
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySheet(
    initialTab: Int = 0,
    activeProfile: StoryProfile?,
    allProfiles: List<StoryProfile>,
    storyNames: List<StoryNameEntry>,
    globalOverrides: List<GlobalOverrideEntry>,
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
    onDismiss: () -> Unit,
    onContinueStory: (StoryProfile) -> Unit,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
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
                0 -> BookshelfTab(
                    allProfiles = allProfiles,
                    activeProfileId = activeProfile?.id,
                    onContinueStory = { p ->
                        onContinueStory(p)
                        onDismiss()
                    },
                    onExportBackupJson = onExportBackupJson,
                    onImportBackupJson = onImportBackupJson
                )
                1 -> NamesTab(
                    activeProfile = activeProfile,
                    allProfiles = allProfiles,
                    storyNames = storyNames,
                    globalOverrides = globalOverrides,
                    onSelectProfile = onSelectProfile,
                    onUpdateProfileMeta = onUpdateProfileMeta,
                    onAddStoryName = onAddStoryName,
                    onDeleteStoryName = onDeleteStoryName,
                    onAddGlobalOverride = onAddGlobalOverride,
                    onDeleteGlobalOverride = onDeleteGlobalOverride,
                    onImportStoryNamesTxt = onImportStoryNamesTxt,
                    onExportStoryNamesTxt = onExportStoryNamesTxt
                )
                2 -> DictionaryTab(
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
                    onOpenLab = onOpenLab
                )
                3 -> SavedAndHistoryTab(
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

@Composable
private fun BookshelfTab(
    allProfiles: List<StoryProfile>,
    activeProfileId: Long?,
    onContinueStory: (StoryProfile) -> Unit,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onExportBackupJson,
                modifier = Modifier.weight(1f)
            ) {
                Text("Sao lưu .json", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onImportBackupJson,
                modifier = Modifier.weight(1f)
            ) {
                Text("Khôi phục .json", fontSize = 12.sp)
            }
        }

        HorizontalDivider()

        if (allProfiles.isEmpty()) {
            Text(
                text = "Tủ truyện đang trống. Mở một trang truyện và lưu Name hoặc dấu trang để ghim vào tủ.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(allProfiles, key = { it.id }) { p ->
                val isActive = p.id == activeProfileId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = p.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = p.lastTitle.ifBlank { p.lastUrl },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val modeTag = if (p.lastInReader) " · Chế độ Đọc" else if (p.lastScrollY > 0) " · Cuộn ${p.lastScrollY}px" else ""
                        Text(
                            text = "${p.nameCount} Name$modeTag",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Button(onClick = { onContinueStory(p) }) {
                        Text("Đọc tiếp", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NamesTab(
    activeProfile: StoryProfile?,
    allProfiles: List<StoryProfile>,
    storyNames: List<StoryNameEntry>,
    globalOverrides: List<GlobalOverrideEntry>,
    onSelectProfile: (StoryProfile) -> Unit,
    onUpdateProfileMeta: (storyId: Long, title: String, urlPrefix: String) -> Unit,
    onAddStoryName: (zh: String, vi: String) -> Unit,
    onDeleteStoryName: (zh: String) -> Unit,
    onAddGlobalOverride: (zh: String, vi: String) -> Unit,
    onDeleteGlobalOverride: (zh: String) -> Unit,
    onImportStoryNamesTxt: () -> Unit,
    onExportStoryNamesTxt: () -> Unit
) {
    var showGlobal by remember { mutableStateOf(false) }
    var zhInput by remember { mutableStateOf("") }
    var viInput by remember { mutableStateOf("") }
    var editingMeta by remember { mutableStateOf(false) }
    var metaTitle by remember(activeProfile?.id) { mutableStateOf(activeProfile?.title ?: "") }
    var metaPrefix by remember(activeProfile?.id) { mutableStateOf(activeProfile?.urlPrefix ?: "") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Sub-switch: Story Names vs Global Overrides
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!showGlobal) {
                Button(onClick = { showGlobal = false }, modifier = Modifier.weight(1f)) {
                    Text("Truyện này (${storyNames.size})", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(onClick = { showGlobal = true }, modifier = Modifier.weight(1f)) {
                    Text("Mọi truyện (${globalOverrides.size})", fontSize = 12.sp, maxLines = 1)
                }
            } else {
                OutlinedButton(onClick = { showGlobal = false }, modifier = Modifier.weight(1f)) {
                    Text("Truyện này (${storyNames.size})", fontSize = 12.sp, maxLines = 1)
                }
                Button(onClick = { showGlobal = true }, modifier = Modifier.weight(1f)) {
                    Text("Mọi truyện (${globalOverrides.size})", fontSize = 12.sp, maxLines = 1)
                }
            }
        }

        if (!showGlobal) {
            if (allProfiles.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allProfiles.forEach { p ->
                        val selected = p.id == activeProfile?.id
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(8.dp)
                                )
                                .semantics {
                                    role = Role.Button
                                    this.selected = selected
                                    contentDescription = "Chọn truyện ${p.title}"
                                }
                                .clickable { onSelectProfile(p) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${p.title} (${p.nameCount})",
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            if (activeProfile != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeProfile.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeProfile.urlPrefix,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { editingMeta = !editingMeta }) {
                        Text(if (editingMeta) "Đóng" else "Sửa", fontSize = 12.sp)
                    }
                }

                if (editingMeta) {
                    OutlinedTextField(
                        value = metaTitle,
                        onValueChange = { metaTitle = it },
                        label = { Text("Tên truyện") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = metaPrefix,
                        onValueChange = { metaPrefix = it },
                        label = { Text("URL Prefix") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (metaTitle.isNotBlank() && metaPrefix.isNotBlank()) {
                                onUpdateProfileMeta(activeProfile.id, metaTitle, metaPrefix)
                                editingMeta = false
                            }
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("Lưu hồ sơ") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onImportStoryNamesTxt, modifier = Modifier.weight(1f)) {
                    Text("Nhập Names.txt", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onExportStoryNamesTxt,
                    enabled = storyNames.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) { Text("Xuất Names.txt", fontSize = 12.sp) }
            }
        } else {
            Text(
                text = "Từ sửa chung áp dụng cho MỌI truyện (Name riêng của từng truyện vẫn được ưu tiên cao hơn).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Quick add row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = zhInput,
                onValueChange = { zhInput = it },
                label = { Text("Trung") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = viInput,
                onValueChange = { viInput = it },
                label = { Text("Việt") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (zhInput.isNotBlank() && viInput.isNotBlank()) {
                        if (showGlobal) onAddGlobalOverride(zhInput.trim(), viInput.trim())
                        else onAddStoryName(zhInput.trim(), viInput.trim())
                        zhInput = ""
                        viInput = ""
                    }
                }
            ) { Text("Thêm") }
        }

        HorizontalDivider()

        if (!showGlobal) {
            if (storyNames.isEmpty()) {
                Text(
                    text = "Chưa có Name riêng cho truyện này. Bôi đen chữ trên web hoặc nhấn giữ đoạn trong chế độ Đọc.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(storyNames, key = { it.id }) { entry ->
                        NameRow(entry.zhKey, entry.viValue) { onDeleteStoryName(entry.zhKey) }
                    }
                }
            }
        } else {
            if (globalOverrides.isEmpty()) {
                Text(
                    text = "Chưa có từ sửa chung nào.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(globalOverrides, key = { it.id }) { entry ->
                        NameRow(entry.zhKey, entry.viValue) { onDeleteGlobalOverride(entry.zhKey) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NameRow(zh: String, vi: String, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$zh  =  $vi",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onDelete) {
            Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun DictionaryTab(
    stats: EngineStats,
    sourceLabel: String,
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
    onOpenLab: () -> Unit = {}
) {
    var provider by remember(aiConfig.provider) { mutableStateOf(aiConfig.provider) }
    var genrePreset by remember(aiConfig.genrePreset) { mutableStateOf(aiConfig.genrePreset) }
    var localThreads by remember(aiConfig.localThreads) { mutableIntStateOf(aiConfig.localThreads) }
    var autoPreloadAi by remember(aiConfig.autoPreloadAi) { mutableStateOf(aiConfig.autoPreloadAi) }
    var apiKey by remember(aiConfig.apiKey) { mutableStateOf(aiConfig.apiKey) }
    var model by remember(aiConfig.model) { mutableStateOf(aiConfig.model) }
    var baseUrl by remember(aiConfig.baseUrl) { mutableStateOf(aiConfig.baseUrl) }
    var showModelGuide by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Nguồn: $sourceLabel",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "VietPhrase: ${stats.vpEntries} mục (${formatDictBytes(stats.vpBytes)})",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Names: ${stats.globalNameEntries} · H-V: ${stats.phienAmEntries} · Phồn→Giản: ${stats.t2sEntries} · LN: ${stats.luatNhanRules}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Tổng mmap: ${formatDictBytes(stats.totalMmapBytes)} (nạp tức thì < 5 ms)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Đảo cấu trúc VP 2.0", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("的时候→khi, 如果...的话→nếu, 比...更..., 的", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = syntaxRewriteEnabled, onCheckedChange = onToggleSyntaxRewrite)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Áp dụng Luật Nhân", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("Mẫu {0}/{1} giới hạn trong từng vế câu", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = luatNhanEnabled, onCheckedChange = onToggleLuatNhan)
        }

        if (importInProgress || importStatusMessage.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (importInProgress) {
                    LinearProgressIndicator(
                        progress = { importProgress.coerceIn(0.05f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    text = importStatusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        HorizontalDivider()

        Button(
            onClick = onImportZip,
            enabled = !importInProgress,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Import gói QuickTranslator (.zip)") }

        Text(
            text = "Hoặc nhập lẻ từng file .txt (tự xử lý UTF-8 / UTF-16LE):",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = { onImportSingleLayer(DictLayerType.VIETPHRASE) },
                enabled = !importInProgress,
                modifier = Modifier.weight(1f)
            ) { Text("VP", fontSize = 12.sp) }
            OutlinedButton(
                onClick = { onImportSingleLayer(DictLayerType.GLOBAL_NAMES) },
                enabled = !importInProgress,
                modifier = Modifier.weight(1f)
            ) { Text("Names", fontSize = 12.sp) }
            OutlinedButton(
                onClick = { onImportSingleLayer(DictLayerType.PHIEN_AM) },
                enabled = !importInProgress,
                modifier = Modifier.weight(1f)
            ) { Text("H-V", fontSize = 12.sp) }
            OutlinedButton(
                onClick = { onImportSingleLayer(DictLayerType.LUAT_NHAN) },
                enabled = !importInProgress,
                modifier = Modifier.weight(1f)
            ) { Text("LN", fontSize = 12.sp) }
        }

        TextButton(
            onClick = onRestoreSampleDicts,
            enabled = !importInProgress,
            modifier = Modifier.align(Alignment.End)
        ) { Text("Khôi phục bộ từ điển FULL", fontSize = 12.sp) }

        HorizontalDivider()

        // Tier C: AI Polish Configuration (flat section separated by dividers — zero nested cards)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Làm mượt AI (Cache 200 chương)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Dịch Offline trực tiếp trên máy hoặc qua API · khóa Name truyện · lưu cache cục bộ 200 chương.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Văn phong / xưng hô:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AiGenrePreset.entries.forEach { preset ->
                    val selected = preset == genrePreset
                    if (selected) {
                        Button(onClick = {
                            genrePreset = preset
                            if (provider == AiProvider.LOCAL_OFFLINE) {
                                onSaveAiConfig(
                                    aiConfig.copy(
                                        provider = provider,
                                        genrePreset = preset,
                                        localThreads = localThreads,
                                        autoPreloadAi = autoPreloadAi
                                    )
                                )
                            }
                        }) {
                            Text(preset.label, fontSize = 12.sp)
                        }
                    } else {
                        OutlinedButton(onClick = {
                            genrePreset = preset
                            if (provider == AiProvider.LOCAL_OFFLINE) {
                                onSaveAiConfig(
                                    aiConfig.copy(
                                        provider = provider,
                                        genrePreset = preset,
                                        localThreads = localThreads,
                                        autoPreloadAi = autoPreloadAi
                                    )
                                )
                            }
                        }) {
                            Text(preset.label, fontSize = 12.sp)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AiProvider.entries.forEach { p ->
                    val selected = p == provider
                    if (selected) {
                        Button(
                            onClick = {
                                provider = p
                                if (p != AiProvider.LOCAL_OFFLINE) {
                                    model = p.defaultModel
                                    baseUrl = p.defaultBaseUrl
                                }
                                onSaveAiConfig(
                                    aiConfig.copy(
                                        provider = p,
                                        genrePreset = genrePreset,
                                        localThreads = localThreads,
                                        autoPreloadAi = autoPreloadAi
                                    )
                                )
                            }
                        ) { Text(p.label, fontSize = 12.sp, maxLines = 1) }
                    } else {
                        OutlinedButton(
                            onClick = {
                                provider = p
                                if (p != AiProvider.LOCAL_OFFLINE) {
                                    model = p.defaultModel
                                    baseUrl = p.defaultBaseUrl
                                }
                                onSaveAiConfig(
                                    aiConfig.copy(
                                        provider = p,
                                        genrePreset = genrePreset,
                                        localThreads = localThreads,
                                        autoPreloadAi = autoPreloadAi
                                    )
                                )
                            }
                        ) { Text(p.label, fontSize = 12.sp, maxLines = 1) }
                    }
                }
            }

            // Concise in-app model connection guide (flat tonal block, expandable)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Hướng dẫn nối model AI",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = { showModelGuide = !showModelGuide }
                    ) {
                        Text(
                            text = if (showModelGuide) "Thu gọn" else "Xem chi tiết",
                            fontSize = 12.sp
                        )
                    }
                }
                val quickHint = when (provider) {
                    AiProvider.LOCAL_OFFLINE -> "Chọn tải HY-MT1.5 (~1.08 GB) bên dưới hoặc chép file .gguf vào Downloads rồi bấm Chọn file → vào Đọc bấm Dịch AI."
                    AiProvider.GEMINI -> "Tạo API Key miễn phí tại aistudio.google.com/apikey → dán vào ô dưới → bấm Lưu cấu hình AI."
                    AiProvider.OPENAI_COMPATIBLE -> "Hỗ trợ OpenAI, DeepSeek, Groq hoặc Ollama/LM Studio chạy trên máy tính cùng Wi-Fi."
                }
                Text(
                    text = quickHint,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
                if (showModelGuide) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "1. Offline (.gguf — miễn phí, không cần mạng)\n" +
                            "• RAM 6 GB: khuyên dùng HY-MT1.5-1.8B Q4_K_M (~1.08 GB).\n" +
                            "• RAM 8 GB+: có thể dùng Qwen2.5-3B-Instruct Q4_K_M.\n" +
                            "• Nếu tự tải từ Hugging Face (PC/trình duyệt): chép file .gguf vào Downloads rồi bấm \"Chọn file .gguf có sẵn trên máy\".\n" +
                            "• Chọn số luồng CPU (4 khuyên dùng). Khi không dùng có thể bấm \"Giải phóng RAM\".",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = "2. Google Gemini API (online)\n" +
                            "• Vào aistudio.google.com/apikey → Create API key.\n" +
                            "• Chọn tab Gemini → dán key → Model: gemini-2.5-flash-lite → Lưu cấu hình AI.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = "3. OpenAI / DeepSeek / Groq / Ollama / LM Studio\n" +
                            "• OpenAI: https://api.openai.com/v1\n" +
                            "• DeepSeek: https://api.deepseek.com/v1\n" +
                            "• Groq: https://api.groq.com/openai/v1\n" +
                            "• Ollama (LAN): http://<IP-PC>:11434/v1 (API Key điền: ollama)\n" +
                            "• LM Studio (LAN): http://<IP-PC>:1234/v1 (API Key điền: lm-studio)",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = "API Key chỉ lưu cục bộ trên điện thoại, không gửi qua server trung gian.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (provider == AiProvider.LOCAL_OFFLINE) {
                val activeName = if (aiConfig.localModelPath.isNotBlank()) File(aiConfig.localModelPath).name else "Chưa chọn"
                val isLoaded = loadedLocalModelPath.isNotBlank() && loadedLocalModelPath == aiConfig.localModelPath
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Model đang chọn: $activeName",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isLoaded) "Trạng thái: Đang nạp trong RAM (sẵn sàng dịch offline)"
                        else "Trạng thái: Chưa nạp RAM (tự nạp khi bấm Dịch AI)",
                        fontSize = 12.sp,
                        color = if (isLoaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (loadedLocalModelPath.isNotBlank()) {
                        OutlinedButton(onClick = onUnloadLocalModel) {
                            Text("Giải phóng RAM", fontSize = 12.sp)
                        }
                    }
                }

                // Threads selector & auto-preload toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Số luồng CPU:", fontSize = 12.sp)
                    listOf(2, 4, 6).forEach { th ->
                        if (localThreads == th) {
                            Button(onClick = {
                                localThreads = th
                                onSaveAiConfig(aiConfig.copy(provider = provider, localThreads = th, autoPreloadAi = autoPreloadAi, genrePreset = genrePreset))
                            }) { Text("$th", fontSize = 12.sp) }
                        } else {
                            OutlinedButton(onClick = {
                                localThreads = th
                                onSaveAiConfig(aiConfig.copy(provider = provider, localThreads = th, autoPreloadAi = autoPreloadAi, genrePreset = genrePreset))
                            }) { Text("$th", fontSize = 12.sp) }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Tự dịch ngầm chương sau", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("Dịch sẵn khi cuộn ≥ 65% để sang chương không phải chờ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = autoPreloadAi,
                        onCheckedChange = { checked ->
                            autoPreloadAi = checked
                            onSaveAiConfig(aiConfig.copy(provider = provider, localThreads = localThreads, autoPreloadAi = checked, genrePreset = genrePreset))
                        }
                    )
                }

                if (downloadingModelId != null || downloadProgressText.isNotBlank()) {
                    DownloadProgressBanner(
                        isDownloading = downloadingModelId != null,
                        progress = downloadProgress,
                        text = downloadProgressText
                    )
                }

                Text("Danh sách Model GGUF Offline:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val installedByName = installedModelFiles.associateBy { it.name }

                LocalModelManager.CATALOG.forEach { spec ->
                    val installedFile = installedByName[spec.fileName]
                    val isSelected = installedFile != null && installedFile.absolutePath == aiConfig.localModelPath
                    val isDownloading = downloadingModelId == spec.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${spec.displayName} · ~${spec.approxSizeMb} MB",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(spec.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            when {
                                isDownloading -> {
                                    OutlinedButton(onClick = onCancelLocalDownload) {
                                        Text("Hủy tải", fontSize = 12.sp)
                                    }
                                }
                                installedFile != null -> {
                                    if (isSelected) {
                                        ActiveStatusBadge("Đang dùng")
                                    } else {
                                        Button(onClick = { onSelectLocalModel(installedFile) }) {
                                            Text("Dùng", fontSize = 12.sp)
                                        }
                                    }
                                    OutlinedButton(onClick = { onDeleteLocalModel(installedFile) }) {
                                        Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                else -> {
                                    Button(
                                        onClick = { onDownloadLocalModel(spec) },
                                        enabled = downloadingModelId == null
                                    ) { Text("Tải model", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }

                // Show any custom imported .gguf files not in the catalog
                val catalogNames = LocalModelManager.CATALOG.map { it.fileName }.toSet()
                installedModelFiles.filter { it.name !in catalogNames }.forEach { f ->
                    val isSelected = f.absolutePath == aiConfig.localModelPath
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatDictBytes(f.length()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (isSelected) {
                                ActiveStatusBadge("Đang dùng")
                            } else {
                                Button(onClick = { onSelectLocalModel(f) }) { Text("Dùng", fontSize = 12.sp) }
                            }
                            TextButton(onClick = { onDeleteLocalModel(f) }) {
                                Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onImportLocalModelFile,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Chọn file .gguf có sẵn trên máy", fontSize = 12.sp)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedButton(
                    onClick = onOpenLab,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Mở VietPhrase Lab (Kiểm thử)", fontSize = 12.sp)
                }
            } else {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (lưu cục bộ trên máy)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (provider == AiProvider.OPENAI_COMPATIBLE) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        onSaveAiConfig(
                            aiConfig.copy(
                                provider = provider,
                                apiKey = apiKey,
                                baseUrl = baseUrl,
                                model = model,
                                genrePreset = genrePreset,
                                localThreads = localThreads,
                                autoPreloadAi = autoPreloadAi
                            )
                        )
                    },
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Lưu cấu hình AI") }
            }
        }
    }
}

@Composable
private fun ActiveStatusBadge(label: String) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
            .semantics {
                contentDescription = "Model đang được chọn"
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun DownloadProgressBanner(
    isDownloading: Boolean,
    progress: Float,
    text: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (isDownloading) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0.02f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SavedAndHistoryTab(
    bookmarks: List<BookmarkItem>,
    history: List<HistoryItem>,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onClearHistory: () -> Unit
) {
    var showHistory by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!showHistory) {
                Button(onClick = { showHistory = false }, modifier = Modifier.weight(1f)) {
                    Text("Dấu trang (${bookmarks.size})", fontSize = 12.sp)
                }
                OutlinedButton(onClick = { showHistory = true }, modifier = Modifier.weight(1f)) {
                    Text("Lịch sử (${history.size})", fontSize = 12.sp)
                }
            } else {
                OutlinedButton(onClick = { showHistory = false }, modifier = Modifier.weight(1f)) {
                    Text("Dấu trang (${bookmarks.size})", fontSize = 12.sp)
                }
                Button(onClick = { showHistory = true }, modifier = Modifier.weight(1f)) {
                    Text("Lịch sử (${history.size})", fontSize = 12.sp)
                }
            }
        }

        if (!showHistory) {
            if (bookmarks.isEmpty()) {
                Text(
                    text = "Chưa có dấu trang nào. Chạm biểu tượng ngôi sao trên thanh địa chỉ để lưu trang đang đọc.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Mở dấu trang ${bm.title}"
                                }
                                .clickable { onOpenUrl(bm.url) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    bm.url,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { onDeleteBookmark(bm.id) }) {
                                Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        } else {
            if (history.isNotEmpty()) {
                OutlinedButton(
                    onClick = onClearHistory,
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Xóa tất cả", fontSize = 12.sp) }
            }
            if (history.isEmpty()) {
                Text(
                    text = "Lịch sử trống.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(history, key = { it.id }) { h ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Mở lại ${h.title}"
                                }
                                .clickable { onOpenUrl(h.url) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text(h.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                h.url,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatDictBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${"%.1f".format(kb)} KB"
    return "${"%.2f".format(kb / 1024.0)} MB"
}
