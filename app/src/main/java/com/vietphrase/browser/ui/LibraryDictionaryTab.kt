package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.engine.AiGenrePreset
import com.vietphrase.browser.engine.AiPolishConfig
import com.vietphrase.browser.engine.AiProvider
import com.vietphrase.browser.engine.DictLayerType
import com.vietphrase.browser.engine.EngineStats
import com.vietphrase.browser.engine.LocalModelManager
import com.vietphrase.browser.engine.LocalModelSpec
import com.vietphrase.browser.browser.SiteRulesUpdater
import com.vietphrase.browser.engine.OnlineAiPresets
import com.vietphrase.browser.engine.UpdateInfo
import java.io.File

@Composable
internal fun LibraryDictionaryTab(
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
    siteRuleCount: Int = 0,
    isFullPackInstalled: Boolean = false,
    ttsPronunciationRules: Map<String, String> = emptyMap(),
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
    appVersionName: String = "",
    updateChecking: Boolean = false,
    updateStatus: String = "",
    updateInfo: UpdateInfo? = null,
    onCheckUpdate: () -> Unit = {},
    onOpenUpdate: () -> Unit = {},
    fullPackDownloading: Boolean = false,
    onCancelFullPack: () -> Unit = {},
    onUpdateSiteRulesOnline: () -> Unit = {},
    siteRulesUpdating: Boolean = false,
    dictBackupAvailable: Boolean = false,
    onRestoreDictBackup: () -> Unit = {},
    onCancelDictImport: () -> Unit = {}
) {
    var provider by remember(aiConfig.provider) { mutableStateOf(aiConfig.provider) }
    var genrePreset by remember(aiConfig.genrePreset) { mutableStateOf(aiConfig.genrePreset) }
    var localThreads by remember(aiConfig.localThreads) { mutableIntStateOf(aiConfig.localThreads) }
    var autoPreloadAi by remember(aiConfig.autoPreloadAi) { mutableStateOf(aiConfig.autoPreloadAi) }
    var apiKey by remember(aiConfig.apiKey) { mutableStateOf(aiConfig.apiKey) }
    var model by remember(aiConfig.model) { mutableStateOf(aiConfig.model) }
    var baseUrl by remember(aiConfig.baseUrl) { mutableStateOf(aiConfig.baseUrl) }
    var showModelGuide by remember { mutableStateOf(false) }
    var showTtsRules by remember { mutableStateOf(false) }
    var ttsFrom by remember { mutableStateOf("") }
    var ttsTo by remember { mutableStateOf("") }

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
                if (importInProgress) {
                    TextButton(onClick = onCancelDictImport) {
                        Text("Hủy nhập", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        HorizontalDivider()

        if (fullPackDownloading) {
            OutlinedButton(
                onClick = onCancelFullPack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Dừng tải bộ FULL",
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            Button(
                onClick = onDownloadFullPack,
                enabled = !importInProgress,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (isFullPackInstalled) "Cập nhật bộ FULL (8.1 MB · 628k mục)"
                    else "Tải bộ từ điển FULL (8.1 MB · 628k mục)"
                )
            }
        }

        OutlinedButton(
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
            OutlinedButton(onClick = { onImportSingleLayer(DictLayerType.VIETPHRASE) }, enabled = !importInProgress, modifier = Modifier.weight(1f)) {
                Text("VP", fontSize = 12.sp)
            }
            OutlinedButton(onClick = { onImportSingleLayer(DictLayerType.GLOBAL_NAMES) }, enabled = !importInProgress, modifier = Modifier.weight(1f)) {
                Text("Names", fontSize = 12.sp)
            }
            OutlinedButton(onClick = { onImportSingleLayer(DictLayerType.PHIEN_AM) }, enabled = !importInProgress, modifier = Modifier.weight(1f)) {
                Text("H-V", fontSize = 12.sp)
            }
            OutlinedButton(onClick = { onImportSingleLayer(DictLayerType.LUAT_NHAN) }, enabled = !importInProgress, modifier = Modifier.weight(1f)) {
                Text("LN", fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onImportSiteRulesJson) {
                Text("Nhập Site Rules ($siteRuleCount)", fontSize = 12.sp)
            }
            TextButton(onClick = onRestoreSampleDicts, enabled = !importInProgress) {
                Text("Khôi phục bộ cơ bản", fontSize = 12.sp)
            }
        }

        OutlinedButton(
            onClick = onRestoreDictBackup,
            enabled = dictBackupAvailable && !importInProgress,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (dictBackupAvailable) "Khôi phục từ điển trước khi nhập"
                else "Chưa có bản sao lưu từ điển trước khi nhập",
                fontSize = 12.sp
            )
        }

        TextButton(
            onClick = onUpdateSiteRulesOnline,
            enabled = !siteRulesUpdating,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (siteRulesUpdating) "Đang tải Site Rules..."
                else "Tải Site Rules mới nhất từ GitHub (${SiteRulesUpdater.REMOTE_RULES_VERSION})",
                fontSize = 12.sp
            )
        }

        // Expandable TTS Pronunciation Dictionary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Sửa phát âm TTS (${ttsPronunciationRules.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { showTtsRules = !showTtsRules }) {
                    Text(if (showTtsRules) "Ẩn" else "Chỉnh sửa", fontSize = 12.sp)
                }
            }
            if (showTtsRules) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = ttsFrom,
                        onValueChange = { ttsFrom = it },
                        label = { Text("Từ gốc") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = ttsTo,
                        onValueChange = { ttsTo = it },
                        label = { Text("Cách đọc") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (ttsFrom.isNotBlank() && ttsTo.isNotBlank()) {
                                onSaveTtsRule(ttsFrom.trim(), ttsTo.trim())
                                ttsFrom = ""
                                ttsTo = ""
                            }
                        }
                    ) { Text("Lưu", fontSize = 12.sp) }
                }
                ttsPronunciationRules.forEach { (k, v) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("$k  →  $v", fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onDeleteTtsRule(k) }) {
                            Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        // Tier C: AI Polish Configuration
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
                    val onPick = {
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
                    }
                    if (selected) {
                        Button(onClick = onPick) { Text(preset.label, fontSize = 12.sp) }
                    } else {
                        OutlinedButton(onClick = onPick) { Text(preset.label, fontSize = 12.sp) }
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
                    val onPick = {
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
                    if (selected) {
                        Button(onClick = onPick) { Text(p.label, fontSize = 12.sp, maxLines = 1) }
                    } else {
                        OutlinedButton(onClick = onPick) { Text(p.label, fontSize = 12.sp, maxLines = 1) }
                    }
                }
            }

            // Expandable in-app model connection guide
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
                    TextButton(onClick = { showModelGuide = !showModelGuide }) {
                        Text(if (showModelGuide) "Thu gọn" else "Xem chi tiết", fontSize = 12.sp)
                    }
                }
                val quickHint = when (provider) {
                    AiProvider.LOCAL_OFFLINE -> "Chọn tải model phù hợp RAM bên dưới (6 GB: HY-MT1.5 Q4/Q6/Q8 · 8 GB+: TranslateGemma-4B / Qwen3-4B) hoặc nạp file .gguf từ Downloads."
                    AiProvider.GEMINI -> "Tạo API Key miễn phí tại aistudio.google.com/apikey → chọn Gemini 2.5 Flash bên dưới → dán key → Lưu cấu hình AI."
                    AiProvider.OPENAI_COMPATIBLE -> "Chạm 1 chạm để chọn DeepSeek V3 (dịch truyện mượt nhất), Groq, OpenAI hoặc Ollama/LM Studio chạy trên PC cùng Wi-Fi."
                }
                Text(quickHint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp)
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
                    Text("Model đang chọn: $activeName", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (isLoaded) "Trạng thái: Đang nạp trong RAM (sẵn sàng dịch offline)"
                        else "Trạng thái: Chưa nạp RAM (tự nạp khi bấm Dịch AI)",
                        fontSize = 12.sp,
                        color = if (isLoaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (loadedLocalModelPath.isNotBlank()) {
                        OutlinedButton(onClick = onUnloadLocalModel) { Text("Giải phóng RAM", fontSize = 12.sp) }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Số luồng CPU:", fontSize = 12.sp)
                    listOf(2, 4, 6).forEach { th ->
                        val onPick = {
                            localThreads = th
                            onSaveAiConfig(aiConfig.copy(provider = provider, localThreads = th, autoPreloadAi = autoPreloadAi, genrePreset = genrePreset))
                        }
                        if (localThreads == th) {
                            Button(onClick = onPick) { Text("$th", fontSize = 12.sp) }
                        } else {
                            OutlinedButton(onClick = onPick) { Text("$th", fontSize = 12.sp) }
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
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (downloadingModelId != null) {
                            LinearProgressIndicator(progress = { downloadProgress.coerceIn(0.02f, 1f) }, modifier = Modifier.fillMaxWidth())
                        }
                        Text(downloadProgressText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    }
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
                        Text("${spec.displayName} · ~${spec.approxSizeMb} MB", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(spec.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            when {
                                isDownloading -> OutlinedButton(onClick = onCancelLocalDownload) { Text("Hủy tải", fontSize = 12.sp) }
                                installedFile != null -> {
                                    if (isSelected) ActiveModelBadge("Đang dùng")
                                    else Button(onClick = { onSelectLocalModel(installedFile) }) { Text("Dùng", fontSize = 12.sp) }
                                    OutlinedButton(onClick = { onDeleteLocalModel(installedFile) }) {
                                        Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                else -> Button(onClick = { onDownloadLocalModel(spec) }, enabled = downloadingModelId == null) {
                                    Text("Tải model", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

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
                            if (isSelected) ActiveModelBadge("Đang dùng")
                            else Button(onClick = { onSelectLocalModel(f) }) { Text("Dùng", fontSize = 12.sp) }
                            TextButton(onClick = { onDeleteLocalModel(f) }) {
                                Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                OutlinedButton(onClick = onImportLocalModelFile, modifier = Modifier.fillMaxWidth()) {
                    Text("Chọn file .gguf có sẵn trên máy", fontSize = 12.sp)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedButton(onClick = onOpenLab, modifier = Modifier.fillMaxWidth()) {
                    Text("Mở VietPhrase Lab (Kiểm thử)", fontSize = 12.sp)
                }
            } else {
                Text("Chọn nhanh cấu hình phổ biến:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OnlineAiPresets.ALL.filter { it.provider == provider }.forEach { presetSpec ->
                        val isCurrent = model.equals(presetSpec.model, ignoreCase = true) &&
                            (provider == AiProvider.GEMINI || baseUrl.trimEnd('/') == presetSpec.baseUrl.trimEnd('/'))
                        val onPickPreset = {
                            model = presetSpec.model
                            baseUrl = presetSpec.baseUrl
                        }
                        if (isCurrent) {
                            Button(onClick = onPickPreset) { Text(presetSpec.label, fontSize = 11.sp, maxLines = 1) }
                        } else {
                            OutlinedButton(onClick = onPickPreset) { Text(presetSpec.label, fontSize = 11.sp, maxLines = 1) }
                        }
                    }
                }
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

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // OTA update via GitHub Releases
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
                text = "Cập nhật ứng dụng (OTA)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Phiên bản hiện tại: v$appVersionName",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (updateStatus.isNotBlank()) {
                Text(updateStatus, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCheckUpdate,
                    enabled = !updateChecking,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (updateChecking) "Đang kiểm tra..." else "Kiểm tra cập nhật",
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                if (updateInfo != null) {
                    Button(
                        onClick = onOpenUpdate,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cập nhật v${updateInfo.version}", fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveModelBadge(label: String) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
            .semantics { contentDescription = "Model đang được chọn" }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

private fun formatDictBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${"%.1f".format(kb)} KB"
    return "${"%.2f".format(kb / 1024.0)} MB"
}
