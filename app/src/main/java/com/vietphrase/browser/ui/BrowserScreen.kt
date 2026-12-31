package com.vietphrase.browser.ui

import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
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
import androidx.compose.ui.viewinterop.AndroidView
import com.vietphrase.browser.browser.BrowserTab
import com.vietphrase.browser.browser.BrowserUiState
import com.vietphrase.browser.browser.TabManager
import com.vietphrase.browser.browser.VpWebView
import com.vietphrase.browser.browser.WebViewConvertBridge
import com.vietphrase.browser.data.ReadingStats
import com.vietphrase.browser.data.StoryProfile
import com.vietphrase.browser.ui.theme.VpColors
import com.vietphrase.browser.ui.theme.VpIcons
import kotlinx.coroutines.delay

data class PendingNavigation(
    val url: String,
    val restoreScrollY: Int = 0,
    val openReaderAfter: Boolean = false,
    val seq: Long = System.nanoTime()
)

@Composable
fun BrowserScreen(
    engineReady: Boolean,
    storyNamesRevision: Int,
    tabs: List<BrowserTab>,
    activeTabId: String,
    pendingNav: PendingNavigation?,
    onPendingNavConsumed: () -> Unit,
    bridge: WebViewConvertBridge,
    onTabStateChange: (tabId: String, (BrowserUiState) -> BrowserUiState) -> Unit,
    onSelectTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (String) -> Unit,
    onToggleBookmark: () -> Unit,
    onSaveScrollProgress: (url: String, title: String, scrollY: Int) -> Unit,
    onRequestAddName: (rawSelectionJson: String) -> Unit,
    onRequestReader: (rawArticleJson: String) -> Unit,
    onOpenLibrary: (initialTab: Int) -> Unit,
    onOpenLab: () -> Unit,
    isActiveScreen: Boolean,
    storyProfiles: List<StoryProfile> = emptyList(),
    onContinueStory: (StoryProfile) -> Unit = {},
    onDeleteProfile: (StoryProfile) -> Unit = {},
    bootMessage: String = "Đang khởi tạo VietPhrase 2.0 Engine...",
    bootProgress: Float = 0f,
    readingStats: ReadingStats? = null,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var showTabSwitcher by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var lastAppliedRevision by remember { mutableIntStateOf(storyNamesRevision) }

    val webViews = remember { mutableStateMapOf<String, VpWebView>() }
    val loadedTabIds = remember { mutableStateMapOf<String, Boolean>() }

    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val state = activeTab.uiState
    val activeWebView = webViews[activeTab.id]
    val isHome = BrowserUiState.isHomeUrl(state.currentUrl)

    // Clean up WebViews for closed tabs
    LaunchedEffect(tabs.map { it.id }) {
        val aliveIds = tabs.map { it.id }.toSet()
        val stale = webViews.keys.filter { it !in aliveIds }
        for (id in stale) {
            webViews.remove(id)?.let { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            loadedTabIds.remove(id)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViews.values.forEach { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            webViews.clear()
        }
    }

    // Load initial URL ONLY when tab is not a Start Page (fixes New Tab opening demo!)
    LaunchedEffect(engineReady, activeTab.id, activeWebView) {
        if (engineReady && activeWebView != null && loadedTabIds[activeTab.id] != true) {
            if (!BrowserUiState.isHomeUrl(activeTab.initialUrl)) {
                loadedTabIds[activeTab.id] = true
                activeWebView.loadUrl(activeTab.initialUrl)
            }
        }
    }

    // Handle pending navigation (from bookshelf, bookmarks, history, reader return)
    LaunchedEffect(pendingNav?.seq, engineReady, activeWebView) {
        val nav = pendingNav ?: return@LaunchedEffect
        val wv = activeWebView ?: return@LaunchedEffect
        if (!engineReady) return@LaunchedEffect
        if (BrowserUiState.isHomeUrl(nav.url)) {
            onTabStateChange(activeTab.id) {
                it.copy(
                    currentUrl = BrowserUiState.HOME_URL,
                    urlInput = "",
                    pageTitle = "Tab mới",
                    isLoading = false
                )
            }
            onPendingNavConsumed()
            return@LaunchedEffect
        }
        loadedTabIds[activeTab.id] = true
        onTabStateChange(activeTab.id) {
            it.copy(currentUrl = nav.url, urlInput = nav.url)
        }
        wv.loadUrl(nav.url)
        onPendingNavConsumed()
        if (nav.restoreScrollY > 0) {
            delay(850)
            wv.evaluateJavascript(
                "if(window.__vpControl && window.__vpControl.scrollToY){window.__vpControl.scrollToY(${nav.restoreScrollY});}",
                null
            )
        }
        if (nav.openReaderAfter) {
            delay(900)
            bridge.requestExtractArticle(wv) { json ->
                onRequestReader(json)
            }
        }
    }

    // Reconvert all live tabs whenever StoryNames / GlobalOverrides change
    LaunchedEffect(storyNamesRevision) {
        if (storyNamesRevision != lastAppliedRevision) {
            lastAppliedRevision = storyNamesRevision
            webViews.values.forEach { bridge.reconvertPage(it) }
        }
    }

    LaunchedEffect(state.syntaxRewriteEnabled, state.luatNhanEnabled) {
        if (activeWebView != null && loadedTabIds[activeTab.id] == true) {
            bridge.setRuleFlags(activeWebView, state.syntaxRewriteEnabled, state.luatNhanEnabled)
        }
    }

    // Periodic scrollY persistence for active web tab
    LaunchedEffect(activeTab.id, isActiveScreen, engineReady, isHome) {
        if (!isActiveScreen || !engineReady || isHome) return@LaunchedEffect
        while (true) {
            delay(8_000)
            val wv = webViews[activeTab.id] ?: continue
            val url = wv.url ?: continue
            val title = wv.title ?: state.pageTitle
            if (url.isNotBlank() && !url.startsWith("about:")) {
                wv.evaluateJavascript(
                    "window.__vpControl && window.__vpControl.getScrollY ? window.__vpControl.getScrollY() : 0"
                ) { raw ->
                    val y = raw?.trim()?.toIntOrNull() ?: 0
                    if (y > 0) {
                        onSaveScrollProgress(url, title, y)
                    }
                }
            }
        }
    }

    BackHandler(enabled = isActiveScreen && !isHome && state.canGoBack) {
        activeWebView?.goBack()
    }

    fun navigateTo(raw: String) {
        focusManager.clearFocus()
        if (BrowserUiState.isHomeUrl(raw)) {
            onTabStateChange(activeTab.id) {
                it.copy(
                    currentUrl = BrowserUiState.HOME_URL,
                    urlInput = "",
                    pageTitle = "Tab mới",
                    isLoading = false
                )
            }
            return
        }
        val target = bridge.normalizeUrlOrSearch(raw)
        loadedTabIds[activeTab.id] = true
        onTabStateChange(activeTab.id) {
            it.copy(urlInput = target, currentUrl = target)
        }
        activeWebView?.loadUrl(target)
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = VpColors.Background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Single-row airy top bar (hides duplicate search pill when already on Start Page)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isHome) VpColors.Background else VpColors.Surface)
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isHome) {
                    Spacer(modifier = Modifier.weight(1f))
                } else {
                    // One smooth borderless pill address bar
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(VpColors.SurfaceContainer)
                            .padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (state.urlInput.isBlank()) {
                                Text(
                                    text = "Nhập link truyện hoặc tìm kiếm...",
                                    color = VpColors.OnSurfaceVariant,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = state.urlInput,
                                onValueChange = { txt -> onTabStateChange(activeTab.id) { it.copy(urlInput = txt) } },
                                singleLine = true,
                                textStyle = TextStyle(color = VpColors.OnSurface, fontSize = 13.sp),
                                cursorBrush = SolidColor(VpColors.Primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { navigateTo(state.urlInput) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription = "Địa chỉ trang web hoặc tìm kiếm"
                                    }
                            )
                        }
                        IconButton(
                            onClick = { activeWebView?.reload() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = VpIcons.Refresh,
                                contentDescription = "Tải lại trang",
                                tint = VpColors.OnSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Clean borderless tab counter [N]
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .semantics {
                            role = Role.Button
                            contentDescription = "Quản lý tab, đang mở ${tabs.size} tab"
                        }
                        .clickable { showTabSwitcher = true },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .border(1.8.dp, VpColors.OnSurface, RoundedCornerShape(5.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${tabs.size}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = VpColors.OnSurface
                        )
                    }
                }

                // Borderless overflow menu (telemetry + secondary controls tucked quietly here)
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = VpIcons.MoreVert,
                            contentDescription = "Tùy chọn khác",
                            tint = VpColors.OnSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        if (!isHome && state.totalTranslatedNodes > 0) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${state.totalTranslatedNodes} node · ${"%.1f".format(state.lastBatchMs)}ms · Chặn ${state.blockedAdsCount}",
                                        fontSize = 12.sp,
                                        color = VpColors.OnSurfaceVariant
                                    )
                                },
                                enabled = false,
                                onClick = {}
                            )
                            HorizontalDivider(color = VpColors.SurfaceBorder)
                        }
                        DropdownMenuItem(
                            text = { Text("Tab mới") },
                            onClick = {
                                showOverflowMenu = false
                                onNewTab()
                            }
                        )
                        if (!isHome) {
                            DropdownMenuItem(
                                text = { Text("Trang chủ") },
                                onClick = {
                                    showOverflowMenu = false
                                    navigateTo(BrowserUiState.HOME_URL)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.isBookmarked) "Bỏ lưu dấu trang" else "Lưu dấu trang") },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleBookmark()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Nền web: ${state.theme.label}") },
                            onClick = {
                                val nextTheme = state.theme.next()
                                onTabStateChange(activeTab.id) { it.copy(theme = nextTheme) }
                                activeWebView?.let {
                                    bridge.pushConfig(it, state.convertEnabled, state.useV2Mode, nextTheme, state.adBlockEnabled)
                                }
                                showOverflowMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (state.desktopMode) "Chế độ: Máy tính (PC)" else "Chế độ: Di động (MB)") },
                            onClick = {
                                val nextDesktop = !state.desktopMode
                                onTabStateChange(activeTab.id) { it.copy(desktopMode = nextDesktop) }
                                activeWebView?.let { bridge.applyUserAgent(it, nextDesktop) }
                                showOverflowMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (state.adBlockEnabled) "Chặn quảng cáo: Bật" else "Chặn quảng cáo: Tắt") },
                            onClick = {
                                val nextAd = !state.adBlockEnabled
                                onTabStateChange(activeTab.id) { it.copy(adBlockEnabled = nextAd) }
                                activeWebView?.let {
                                    bridge.pushConfig(it, state.convertEnabled, state.useV2Mode, state.theme, nextAd)
                                }
                                showOverflowMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (state.useV2Mode) "Động cơ: VP 2.0 (chạm đổi FMM)" else "Động cơ: FMM cũ (chạm đổi VP 2.0)") },
                            onClick = {
                                val nextV2 = !state.useV2Mode
                                onTabStateChange(activeTab.id) { it.copy(useV2Mode = nextV2, convertEnabled = true) }
                                activeWebView?.let {
                                    bridge.pushConfig(it, true, nextV2, state.theme, state.adBlockEnabled)
                                }
                                showOverflowMenu = false
                            }
                        )
                        HorizontalDivider(color = VpColors.SurfaceBorder)
                        DropdownMenuItem(
                            text = { Text("VietPhrase Lab (Kiểm thử)") },
                            onClick = {
                                showOverflowMenu = false
                                onOpenLab()
                            }
                        )
                    }
                }
            }

            if (!isHome) {
                if (state.isLoading) {
                    LinearProgressIndicator(
                        progress = { (state.progress / 100f).coerceIn(0.05f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = VpColors.Primary,
                        trackColor = VpColors.Surface
                    )
                } else {
                    HorizontalDivider(color = VpColors.SurfaceBorder, thickness = 1.dp)
                }
            }

            // Content area: Live WebViews (kept alive) + clean Start Page overlay when tab is Home
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (engineReady) {
                    tabs.forEach { tab ->
                        key(tab.id) {
                            val showWeb = tab.id == activeTab.id && !BrowserUiState.isHomeUrl(tab.uiState.currentUrl)
                            AndroidView(
                                factory = { ctx ->
                                    VpWebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        onAddNameRequested = {
                                            bridge.requestSelectionContext(this) { json ->
                                                onRequestAddName(json)
                                            }
                                        }
                                        bridge.configure(this, tab.uiState)
                                        webViews[tab.id] = this
                                    }
                                },
                                update = { wv ->
                                    wv.visibility = if (showWeb) View.VISIBLE else View.GONE
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    if (isHome) {
                        BrowserStartPage(
                            urlInput = state.urlInput,
                            storyProfiles = storyProfiles,
                            onUrlInputChange = { txt -> onTabStateChange(activeTab.id) { it.copy(urlInput = txt) } },
                            onSubmitUrl = { navigateTo(it) },
                            onContinueStory = onContinueStory,
                            onDeleteProfile = onDeleteProfile,
                            readingStats = readingStats,
                            onOpenDemo = { navigateTo(BrowserUiState.DEMO_URL) }
                        )
                    } else if (state.chapterPrevUrl.isNotBlank() || state.chapterNextUrl.isNotBlank()) {
                        // Compact floating Prev / Next chapter pills above bottom bar in WebView mode
                        val prevEnabled = state.chapterPrevUrl.isNotBlank()
                        val nextEnabled = state.chapterNextUrl.isNotBlank()
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 14.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(VpColors.SurfaceContainerHigh.copy(alpha = 0.95f))
                                    .border(1.dp, VpColors.SurfaceBorder, RoundedCornerShape(20.dp))
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Chương trước"
                                    }
                                    .clickable(enabled = prevEnabled) {
                                        val wv = activeWebView ?: return@clickable
                                        loadedTabIds[activeTab.id] = true
                                        bridge.loadUrl(wv, state.chapterPrevUrl)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = VpIcons.ChevronLeft,
                                    contentDescription = null,
                                    tint = if (prevEnabled) VpColors.OnSurface else VpColors.OnSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Trước",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (prevEnabled) VpColors.OnSurface else VpColors.OnSurfaceVariant.copy(alpha = 0.45f),
                                    maxLines = 1
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        if (nextEnabled) VpColors.PrimaryContainer.copy(alpha = 0.96f)
                                        else VpColors.SurfaceContainerHigh.copy(alpha = 0.95f)
                                    )
                                    .border(
                                        1.dp,
                                        if (nextEnabled) VpColors.Primary.copy(alpha = 0.45f) else VpColors.SurfaceBorder,
                                        RoundedCornerShape(20.dp)
                                    )
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Chương sau"
                                    }
                                    .clickable(enabled = nextEnabled) {
                                        val wv = activeWebView ?: return@clickable
                                        loadedTabIds[activeTab.id] = true
                                        bridge.loadUrl(wv, state.chapterNextUrl)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Sau",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (nextEnabled) VpColors.OnPrimaryContainer else VpColors.OnSurfaceVariant.copy(alpha = 0.45f),
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = VpIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = if (nextEnabled) VpColors.OnPrimaryContainer else VpColors.OnSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "VietPhrase",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = VpColors.OnSurface
                            )
                            Text(
                                text = bootMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = VpColors.OnSurfaceVariant
                            )
                            LinearProgressIndicator(
                                progress = { bootProgress.coerceIn(0.05f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = VpColors.Primary,
                                trackColor = VpColors.SurfaceContainer
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = VpColors.SurfaceBorder, thickness = 1.dp)

            if (state.isBotCheckPage && !isHome) {
                val context = androidx.compose.ui.platform.LocalContext.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VpColors.SurfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Trang đang chặn bằng xác minh (thường hết sau vài phút chờ) — thử:",
                        fontSize = 12.sp,
                        color = VpColors.OnSurface,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        val mirrorUrl = com.vietphrase.browser.browser.ChapterPreloader
                            .rotateShubaMirror(state.currentUrl)
                        if (mirrorUrl != null) {
                            androidx.compose.material3.TextButton(onClick = { navigateTo(mirrorUrl) }) {
                                Text("Đổi mirror", fontSize = 12.sp, color = VpColors.Primary)
                            }
                        }
                        androidx.compose.material3.TextButton(onClick = {
                            runCatching {
                                android.webkit.CookieManager.getInstance().removeAllCookies {
                                    activeWebView?.reload()
                                }
                            }
                        }) {
                            Text("Xóa cookie & tải lại", fontSize = 12.sp, color = VpColors.Primary)
                        }
                        androidx.compose.material3.TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(state.currentUrl)
                                    )
                                )
                            }
                        }) {
                            Text(
                                text = "Mở bằng Chrome",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VpColors.Primary
                            )
                        }
                    }
                }
                HorizontalDivider(color = VpColors.SurfaceBorder, thickness = 1.dp)
            }

            // Airy borderless 5-item bottom bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VpColors.Surface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                IconButton(
                    onClick = { activeWebView?.goBack() },
                    enabled = !isHome && state.canGoBack,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = VpIcons.ArrowBack,
                        contentDescription = "Quay lại trang trước",
                        tint = if (!isHome && state.canGoBack) VpColors.OnSurface else VpColors.SurfaceBorder,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = { activeWebView?.goForward() },
                    enabled = !isHome && state.canGoForward,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = VpIcons.ArrowForward,
                        contentDescription = "Tiến tới trang sau",
                        tint = if (!isHome && state.canGoForward) VpColors.OnSurface else VpColors.SurfaceBorder,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Clean borderless translation toggle
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .semantics {
                            role = Role.Button
                            selected = state.convertEnabled
                            contentDescription = if (state.convertEnabled) "Đang bật dịch, chạm để xem bản gốc" else "Đang xem bản gốc, chạm để bật dịch"
                        }
                        .clickable {
                            val nextEnabled = !state.convertEnabled
                            onTabStateChange(activeTab.id) { it.copy(convertEnabled = nextEnabled) }
                            activeWebView?.let {
                                bridge.pushConfig(it, nextEnabled, state.useV2Mode, state.theme, state.adBlockEnabled)
                            }
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.convertEnabled) {
                            if (state.useV2Mode) "VP" else "FMM"
                        } else "Gốc",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.convertEnabled) VpColors.Primary else VpColors.OnSurfaceVariant
                    )
                }

                // ONE soft accent pill for primary action: Reader Mode
                val readerEnabled = !isHome && activeWebView != null
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (readerEnabled) VpColors.PrimaryContainer else VpColors.SurfaceContainer)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Mở chế độ đọc truyện"
                        }
                        .clickable(enabled = readerEnabled) {
                            val wv = activeWebView ?: return@clickable
                            bridge.requestExtractArticle(wv) { json ->
                                onRequestReader(json)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = VpIcons.BookOpen,
                        contentDescription = null,
                        tint = if (readerEnabled) VpColors.OnPrimaryContainer else VpColors.OnSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Đọc",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (readerEnabled) VpColors.OnPrimaryContainer else VpColors.OnSurfaceVariant
                    )
                }

                // Borderless Library trigger
                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .semantics {
                            role = Role.Button
                            contentDescription = "Mở tủ truyện, Names và Từ điển"
                        }
                        .clickable { onOpenLibrary(0) }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = VpIcons.Library,
                        contentDescription = null,
                        tint = VpColors.OnSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Tủ",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = VpColors.OnSurface
                    )
                }
            }
        }
    }

    if (showTabSwitcher) {
        TabSwitcherSheet(
            tabs = tabs,
            activeTabId = activeTab.id,
            onDismiss = { showTabSwitcher = false },
            onSelectTab = { id ->
                onSelectTab(id)
                showTabSwitcher = false
            },
            onNewTab = {
                onNewTab()
                showTabSwitcher = false
            },
            onCloseTab = onCloseTab
        )
    }
}

