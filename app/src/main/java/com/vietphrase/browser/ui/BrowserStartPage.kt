package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.browser.BrowserTab
import com.vietphrase.browser.browser.BrowserUiState
import com.vietphrase.browser.browser.PresetSite
import com.vietphrase.browser.browser.SiteCategory
import com.vietphrase.browser.browser.TabManager
import com.vietphrase.browser.data.ReadingStats
import com.vietphrase.browser.data.ReadingStatsStore
import com.vietphrase.browser.data.StoryProfile
import com.vietphrase.browser.ui.theme.VpColors
import com.vietphrase.browser.ui.theme.VpIcons

@Composable
internal fun BrowserStartPage(
    urlInput: String,
    storyProfiles: List<StoryProfile>,
    onUrlInputChange: (String) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onContinueStory: (StoryProfile) -> Unit,
    onDeleteProfile: (StoryProfile) -> Unit = {},
    readingStats: ReadingStats? = null,
    onOpenDemo: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VpColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "VietPhrase",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = VpColors.OnSurface
            )
            Text(
                text = "Dịch truyện Trung trực tiếp · Nhẹ · Hoàn toàn offline",
                fontSize = 13.sp,
                color = VpColors.OnSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(VpColors.SurfaceContainer)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = VpIcons.Search,
                    contentDescription = null,
                    tint = VpColors.OnSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (urlInput.isBlank()) {
                        Text(
                            text = "Dán link hoặc tên truyện Trung...",
                            color = VpColors.OnSurfaceVariant,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = urlInput,
                        onValueChange = onUrlInputChange,
                        singleLine = true,
                        textStyle = TextStyle(color = VpColors.OnSurface, fontSize = 14.sp),
                        cursorBrush = SolidColor(VpColors.Primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { if (urlInput.isNotBlank()) onSubmitUrl(urlInput) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Dán link hoặc nhập tên truyện Trung" }
                    )
                }
                if (urlInput.isNotEmpty()) {
                    IconButton(
                        onClick = { onUrlInputChange("") },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = VpIcons.Close,
                            contentDescription = "Xóa chữ",
                            tint = VpColors.OnSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            val trimmed = urlInput.trim()
            val looksLikeKeyword = trimmed.isNotEmpty() && !trimmed.startsWith("http", true) && !trimmed.contains('.')
            if (looksLikeKeyword) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickSearchPill(label = "Tìm free", highlighted = true) { onSubmitUrl("$trimmed 免费阅读") }
                    QuickSearchPill(label = "site:czbooks", highlighted = false) { onSubmitUrl("$trimmed site:czbooks.net") }
                    QuickSearchPill(label = "69Shuba", highlighted = false) { onSubmitUrl("$trimmed 69shuba") }
                    QuickSearchPill(label = "site:twkan", highlighted = false) { onSubmitUrl("$trimmed site:twkan.com") }
                    QuickSearchPill(label = "Chương mới", highlighted = false) { onSubmitUrl("$trimmed 最新章节") }
                }
            } else {
                Text(
                    text = "Mẹo: dán tên truyện gốc (kể cả Fanqie) để tìm bản text sạch trên Czbooks / 69Shuba / Twkan.",
                    fontSize = 12.sp,
                    color = VpColors.OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }

        readingStats?.let { stats ->
            if (stats.storyCount > 0 || stats.minutesTotal > 0 || stats.offlineChapterCount > 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(VpColors.Surface)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Thống kê đọc",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VpColors.OnSurface
                    )
                    Text(
                        text = "Hôm nay ${ReadingStatsStore.formatMinutes(stats.minutesToday)} · " +
                            "Tổng ${ReadingStatsStore.formatMinutes(stats.minutesTotal)}",
                        fontSize = 12.sp,
                        color = VpColors.OnSurfaceVariant
                    )
                    Text(
                        text = "${stats.storyCount} truyện · ${stats.savedNameCount} Name đã lưu · " +
                            "${stats.offlineChapterCount} chương offline",
                        fontSize = 12.sp,
                        color = VpColors.OnSurfaceVariant
                    )
                }
            }
        }

        if (storyProfiles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tủ truyện · Đọc tiếp",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VpColors.OnSurfaceVariant
                )
                storyProfiles.take(6).forEach { profile ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(VpColors.Surface)
                            .semantics {
                                role = Role.Button
                                contentDescription = "Đọc tiếp ${profile.title}"
                            }
                            .clickable { onContinueStory(profile) }
                            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = profile.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VpColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = profile.lastTitle.ifBlank { profile.lastUrl },
                                fontSize = 12.sp,
                                color = VpColors.OnSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onDeleteProfile(profile) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = VpIcons.Trash,
                                contentDescription = "Xóa ${profile.title} khỏi tủ",
                                tint = VpColors.OnSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        var activeCategory by remember { mutableStateOf(SiteCategory.TAIWAN_CLEAN) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Nguồn truyện",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = VpColors.OnSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SiteCategory.entries.forEach { cat ->
                    val isSelected = cat == activeCategory
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isSelected) VpColors.PrimaryContainer else VpColors.Surface)
                            .semantics {
                                role = Role.Button
                                selected = isSelected
                                contentDescription = "Nhóm nguồn ${cat.label}"
                            }
                            .clickable { activeCategory = cat }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cat.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) VpColors.OnPrimaryContainer else VpColors.OnSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            SiteShortcutGroup(
                sites = BrowserUiState.PRESETS.filter { it.category == activeCategory },
                onOpenUrl = onSubmitUrl
            )
        }

        TextButton(
            onClick = onOpenDemo,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text(
                text = "Mở chương mẫu để thử dịch & AI offline",
                fontSize = 13.sp,
                color = VpColors.Primary
            )
        }
    }
}

@Composable
private fun QuickSearchPill(
    label: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) VpColors.PrimaryContainer else VpColors.Surface)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) VpColors.OnPrimaryContainer else VpColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SiteShortcutGroup(
    sites: List<PresetSite>,
    onOpenUrl: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        sites.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { site ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 64.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(VpColors.Surface)
                            .semantics {
                                role = Role.Button
                                contentDescription = "Mở ${site.label}"
                            }
                            .clickable { onOpenUrl(site.url) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = site.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VpColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (site.subtitle.isNotBlank()) {
                            Text(
                                text = site.subtitle,
                                fontSize = 12.sp,
                                color = VpColors.OnSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TabSwitcherSheet(
    tabs: List<BrowserTab>,
    activeTabId: String,
    onDismiss: () -> Unit,
    onSelectTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VpColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Các tab đang mở (${tabs.size}/${TabManager.MAX_TABS})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = VpColors.OnSurface
                )
                TextButton(onClick = onDismiss) {
                    Text("Xong", fontSize = 14.sp)
                }
            }

            tabs.forEach { tab ->
                val isSelected = tab.id == activeTabId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) VpColors.PrimaryContainer else VpColors.SurfaceContainer)
                        .semantics {
                            role = Role.Button
                            selected = isSelected
                            contentDescription = "Chuyển sang tab ${TabManager.tabTitle(tab)}"
                        }
                        .clickable { onSelectTab(tab.id) }
                        .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = TabManager.tabTitle(tab),
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) VpColors.OnPrimaryContainer else VpColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (BrowserUiState.isHomeUrl(tab.uiState.currentUrl)) "Trang chủ"
                            else tab.uiState.currentUrl,
                            fontSize = 12.sp,
                            color = if (isSelected) VpColors.OnPrimaryContainer else VpColors.OnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (tabs.size > 1) {
                        IconButton(
                            onClick = { onCloseTab(tab.id) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = VpIcons.Close,
                                contentDescription = "Đóng tab ${TabManager.tabTitle(tab)}",
                                tint = VpColors.OnSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            if (tabs.size < TabManager.MAX_TABS) {
                Button(
                    onClick = onNewTab,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("+ Tab mới", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                OutlinedButton(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Đã đạt tối đa ${TabManager.MAX_TABS} tab", fontSize = 13.sp)
                }
            }
        }
    }
}
