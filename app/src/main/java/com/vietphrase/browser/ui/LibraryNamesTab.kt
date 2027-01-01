package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.data.GlobalOverrideEntry
import com.vietphrase.browser.data.StoryNameEntry
import com.vietphrase.browser.data.StoryProfile
import com.vietphrase.browser.engine.NerCandidate
import com.vietphrase.browser.engine.ReverseDictionary
import com.vietphrase.browser.engine.ReverseHit
import kotlinx.coroutines.launch

@Composable
internal fun LibraryNamesTab(
    activeProfile: StoryProfile?,
    allProfiles: List<StoryProfile>,
    storyNames: List<StoryNameEntry>,
    globalOverrides: List<GlobalOverrideEntry>,
    nerCandidates: List<NerCandidate> = emptyList(),
    onSelectProfile: (StoryProfile) -> Unit,
    onUpdateProfileMeta: (storyId: Long, title: String, urlPrefix: String) -> Unit,
    onAddStoryName: (zh: String, vi: String) -> Unit,
    onDeleteStoryName: (zh: String) -> Unit,
    onAddGlobalOverride: (zh: String, vi: String) -> Unit,
    onDeleteGlobalOverride: (zh: String) -> Unit,
    onImportStoryNamesTxt: () -> Unit,
    onExportStoryNamesTxt: () -> Unit,
    onReverseSearch: suspend (String) -> List<ReverseHit> = { emptyList() },
    onSaveStorySources: (Long, List<String>) -> Unit = { _, _ -> },
    onPromoteStoryNamesToGlobal: () -> Unit = {}
) {
    var showGlobal by remember { mutableStateOf(false) }
    var zhInput by remember { mutableStateOf("") }
    var viInput by remember { mutableStateOf("") }
    var nameFilter by remember { mutableStateOf("") }
    var editingZh by remember(showGlobal) { mutableStateOf<String?>(null) }
    var editingMeta by remember { mutableStateOf(false) }
    var metaTitle by remember(activeProfile?.id) { mutableStateOf(activeProfile?.title ?: "") }
    var metaPrefix by remember(activeProfile?.id) { mutableStateOf(activeProfile?.urlPrefix ?: "") }
    var sourcesText by remember(activeProfile?.id, activeProfile?.sourceUrls) {
        mutableStateOf((activeProfile?.sourceUrls ?: emptyList()).joinToString("\n"))
    }
    var promoteArmed by remember(activeProfile?.id) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

        // Auto-NER 1-tap suggestion row
        if (!showGlobal && nerCandidates.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Gợi ý Name tự động (chạm để thêm):",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    nerCandidates.forEach { cand ->
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Thêm ${cand.zh} bằng ${cand.suggestedVi}"
                                }
                                .clickable { onAddStoryName(cand.zh, cand.suggestedVi) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+ ${cand.zh} → ${cand.suggestedVi}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1
                            )
                        }
                    }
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
                    OutlinedTextField(
                        value = sourcesText,
                        onValueChange = { sourcesText = it },
                        label = { Text("Nguồn phụ của truyện (mỗi dòng một URL)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    Button(
                        onClick = {
                            onSaveStorySources(
                                activeProfile.id,
                                sourcesText.lineSequence().map { it.trim() }
                                    .filter { it.isNotEmpty() }.toList()
                            )
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("Lưu nguồn phụ") }
                    Text(
                        text = "Đổi nguồn trong Reader (menu Aa) giữ nguyên Names/từ điển của truyện này.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
            OutlinedButton(
                onClick = {
                    if (!promoteArmed) {
                        promoteArmed = true
                    } else {
                        promoteArmed = false
                        onPromoteStoryNamesToGlobal()
                    }
                },
                enabled = storyNames.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (promoteArmed) "Chạm lại để chuyển ${storyNames.size} Names thành từ điển chung"
                    else "Chuyển toàn bộ Names sang từ điển chung",
                    fontSize = 12.sp,
                    color = if (promoteArmed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }
        } else {
            Text(
                text = "Từ sửa chung áp dụng cho MỌI truyện (Name riêng của từng truyện vẫn được ưu tiên cao hơn).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        OutlinedTextField(
            value = nameFilter,
            onValueChange = { nameFilter = it },
            label = { Text("Lọc tên đã lưu (Trung/Việt, gõ không dấu cũng được)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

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
                        editingZh = null
                        zhInput = ""
                        viInput = ""
                    }
                }
            ) { Text(if (editingZh != null) "Lưu sửa" else "Thêm") }
            if (editingZh != null) {
                TextButton(
                    onClick = {
                        editingZh = null
                        zhInput = ""
                        viInput = ""
                    }
                ) { Text("Hủy sửa", fontSize = 12.sp) }
            }
        }

        HorizontalDivider()

        if (!showGlobal) {
            val filteredStoryNames = storyNames.filter {
                ReverseDictionary.matchesQuery(it.zhKey, it.viValue, nameFilter)
            }
            if (storyNames.isEmpty()) {
                Text(
                    text = "Chưa có Name riêng cho truyện này. Bôi đen chữ trên web hoặc nhấn giữ đoạn trong chế độ Đọc.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (filteredStoryNames.isEmpty()) {
                Text(
                    text = "Không có Name khớp bộ lọc.",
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
                    items(filteredStoryNames, key = { it.id }) { entry ->
                        LibraryNameRow(
                            zh = entry.zhKey,
                            vi = entry.viValue,
                            onDelete = { onDeleteStoryName(entry.zhKey) },
                            onClick = {
                                editingZh = entry.zhKey
                                zhInput = entry.zhKey
                                viInput = entry.viValue
                            }
                        )
                    }
                }
            }
        } else {
            val filteredGlobalOverrides = globalOverrides.filter {
                ReverseDictionary.matchesQuery(it.zhKey, it.viValue, nameFilter)
            }
            if (globalOverrides.isEmpty()) {
                Text(
                    text = "Chưa có từ sửa chung nào.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (filteredGlobalOverrides.isEmpty()) {
                Text(
                    text = "Không có từ sửa chung khớp bộ lọc.",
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
                    items(filteredGlobalOverrides, key = { it.id }) { entry ->
                        LibraryNameRow(
                            zh = entry.zhKey,
                            vi = entry.viValue,
                            onDelete = { onDeleteGlobalOverride(entry.zhKey) },
                            onClick = {
                                editingZh = entry.zhKey
                                zhInput = entry.zhKey
                                viInput = entry.viValue
                            }
                        )
                    }
                }
            }
        }

        HorizontalDivider()

        var reverseQuery by remember { mutableStateOf("") }
        var reverseResults by remember { mutableStateOf<List<ReverseHit>>(emptyList()) }
        var reverseSearching by remember { mutableStateOf(false) }
        var reverseSearched by remember { mutableStateOf(false) }
        val reverseScope = rememberCoroutineScope()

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
                text = "Tra ngược Việt → Trung",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Theo Names + từ đã lưu. Gõ có dấu hay không dấu đều được.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = reverseQuery,
                    onValueChange = { reverseQuery = it },
                    label = { Text("Nghĩa tiếng Việt") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        reverseSearching = true
                        reverseScope.launch {
                            reverseResults = onReverseSearch(reverseQuery)
                            reverseSearched = true
                            reverseSearching = false
                        }
                    },
                    enabled = !reverseSearching && reverseQuery.isNotBlank()
                ) { Text("Tra", fontSize = 12.sp) }
            }
            when {
                reverseSearching -> Text(
                    text = "Đang tra...",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                reverseSearched && reverseResults.isEmpty() -> Text(
                    text = "Không tìm thấy kết quả.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> reverseResults.forEach { hit ->
                    Text(
                        text = "${hit.vi} → ${hit.zh}",
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryNameRow(zh: String, vi: String, onDelete: () -> Unit, onClick: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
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
