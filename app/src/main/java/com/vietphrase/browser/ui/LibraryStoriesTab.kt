package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.browser.OfflineChapter
import com.vietphrase.browser.data.StoryProfile
import com.vietphrase.browser.data.WebDavConfig
import com.vietphrase.browser.ui.theme.VpIcons

@Composable
internal fun LibraryStoriesTab(
    allProfiles: List<StoryProfile>,
    activeProfileId: Long?,
    batchDownloading: Boolean,
    batchStatusText: String,
    batchProgress: Float,
    savedBatchChapterCount: Int,
    webDavConfig: WebDavConfig = WebDavConfig(),
    webDavStatus: String = "",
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
    offlineChapters: List<OfflineChapter> = emptyList(),
    offlineBytes: Long = 0L,
    onOpenOfflineChapter: (OfflineChapter) -> Unit = {},
    onDeleteOfflineChapter: (OfflineChapter) -> Unit = {},
    onClearOfflineChapters: () -> Unit = {},
    onImportStoryFile: () -> Unit = {}
) {
    var showWebDav by remember { mutableStateOf(false) }
    var davUrl by remember(webDavConfig.serverUrl) { mutableStateOf(webDavConfig.serverUrl) }
    var davUser by remember(webDavConfig.username) { mutableStateOf(webDavConfig.username) }
    var davPass by remember(webDavConfig.password) { mutableStateOf(webDavConfig.password) }
    var davFile by remember(webDavConfig.remoteFile) { mutableStateOf(webDavConfig.remoteFile) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onExportBackupJson, modifier = Modifier.weight(1f)) {
                Text("Sao lưu .json", fontSize = 12.sp)
            }
            OutlinedButton(onClick = onImportBackupJson, modifier = Modifier.weight(1f)) {
                Text("Khôi phục .json", fontSize = 12.sp)
            }
        }

        // Expandable WebDAV sync block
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
                Text("Đồng bộ WebDAV (Nextcloud / NAS)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { showWebDav = !showWebDav }) {
                    Text(if (showWebDav) "Ẩn" else "Cấu hình", fontSize = 12.sp)
                }
            }
            if (webDavStatus.isNotBlank()) {
                Text(webDavStatus, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }
            if (showWebDav) {
                OutlinedTextField(
                    value = davUrl,
                    onValueChange = { davUrl = it },
                    label = { Text("Server URL (vd: https://.../webdav/)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = davUser,
                        onValueChange = { davUser = it },
                        label = { Text("User") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = davPass,
                        onValueChange = { davPass = it },
                        label = { Text("Mật khẩu / App pw") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = davFile,
                    onValueChange = { davFile = it },
                    label = { Text("Tên file backup") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSaveWebDavConfig(WebDavConfig(davUrl, davUser, davPass, davFile)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Lưu", fontSize = 12.sp) }
                    Button(
                        onClick = { onWebDavPush(WebDavConfig(davUrl, davUser, davPass, davFile)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Đẩy lên", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { onWebDavPull(WebDavConfig(davUrl, davUser, davPass, davFile)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Tải về", fontSize = 12.sp) }
                }
            }
        }

        // Batch offline download & EPUB/TXT export panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Tải offline & Xuất sách (EPUB / TXT)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (savedBatchChapterCount > 0) "Đã lưu offline $savedBatchChapterCount chương cho truyện hiện tại."
                else "Tải liên tiếp từ trang đang mở hoặc xuất ngay chương đang đọc.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (batchDownloading) {
                LinearProgressIndicator(
                    progress = { batchProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = batchStatusText,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = onCancelBatchDownload) {
                        Text("Dừng", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = { onStartBatchDownload(10) }, modifier = Modifier.weight(1f)) {
                        Text("Tải 10", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { onStartBatchDownload(25) }, modifier = Modifier.weight(1f)) {
                        Text("Tải 25", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { onStartBatchDownload(50) }, modifier = Modifier.weight(1f)) {
                        Text("Tải 50", fontSize = 12.sp)
                    }
                }
                if (batchStatusText.isNotBlank()) {
                    Text(batchStatusText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onExportEpub, modifier = Modifier.weight(1f)) {
                    Text("Xuất .EPUB", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onExportTxt, modifier = Modifier.weight(1f)) {
                    Text("Xuất .TXT", fontSize = 12.sp)
                }
            }
        }

        OutlinedButton(onClick = onImportStoryFile, modifier = Modifier.fillMaxWidth()) {
            Text("Thêm file truyện (.txt/.epub) để đọc offline", fontSize = 12.sp)
        }

        if (offlineChapters.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Chương offline (${offlineChapters.size} · ${formatOfflineSize(offlineBytes)})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearOfflineChapters) {
                        Text("Xóa hết", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(offlineChapters, key = { it.url.ifBlank { it.index.toString() } }) { ch ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ch.titleVi.ifBlank { ch.titleOrig },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = ch.titleOrig,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(onClick = { onOpenOfflineChapter(ch) }) {
                                Text("Đọc", fontSize = 12.sp)
                            }
                            IconButton(
                                onClick = { onDeleteOfflineChapter(ch) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = VpIcons.Trash,
                                    contentDescription = "Xóa chương offline",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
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
                        val sourceTag = if (p.sourceUrls.isNotEmpty()) " · ${p.sourceUrls.size + 1} nguồn" else ""
                        Text(
                            text = "${p.nameCount} Name$modeTag$sourceTag",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Button(onClick = { onContinueStory(p) }) {
                        Text("Đọc tiếp", fontSize = 12.sp)
                    }
                    IconButton(
                        onClick = { onDeleteProfile(p) },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = VpIcons.Trash,
                            contentDescription = "Xóa ${p.title} khỏi tủ",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatOfflineSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    return if (kb < 1024) "%.1f KB".format(kb) else "%.1f MB".format(kb / 1024.0)
}
