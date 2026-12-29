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
    bootMessage: String = "Đang khởi tạo VietPhrase 2.0 Engine...",
    bootProgress: Float = 0f,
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
                            onOpenDemo = { navigateTo(BrowserUiState.DEMO_URL) }
                        )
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

@Composable
private fun BrowserStartPage(
    urlInput: String,
    storyProfiles: List<StoryProfile>,
    onUrlInputChange: (String) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onContinueStory: (StoryProfile) -> Unit,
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
        // Calm, open brand intro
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

        // Big friendly pill search bar + quick free/latest search helpers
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
                    QuickSearchPill(
                        label = "Tìm free",
                        highlighted = true,
                        onClick = { onSubmitUrl("$trimmed 免费阅读") }
                    )
                    QuickSearchPill(
                        label = "site:czbooks",
                        highlighted = false,
                        onClick = { onSubmitUrl("$trimmed site:czbooks.net") }
                    )
                    QuickSearchPill(
                        label = "69Shuba",
                        highlighted = false,
                        onClick = { onSubmitUrl("$trimmed 69shuba") }
                    )
                    QuickSearchPill(
                        label = "site:twkan",
                        highlighted = false,
                        onClick = { onSubmitUrl("$trimmed site:twkan.com") }
                    )
                    QuickSearchPill(
                        label = "Chương mới",
                        highlighted = false,
                        onClick = { onSubmitUrl("$trimmed 最新章节") }
                    )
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

        // Continue reading (if user has stories in bookshelf)
        if (storyProfiles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Đọc tiếp",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VpColors.OnSurfaceVariant
                )
                storyProfiles.take(3).forEach { profile ->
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
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                        Icon(
                            imageVector = VpIcons.ChevronRight,
                            contentDescription = null,
                            tint = VpColors.OnSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 3-tab curated novel sources (Taiwan clean default / Simplified STV / Official)
        var activeCategory by remember { mutableStateOf(com.vietphrase.browser.browser.SiteCategory.TAIWAN_CLEAN) }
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
                com.vietphrase.browser.browser.SiteCategory.entries.forEach { cat ->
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

            val filtered = BrowserUiState.PRESETS.filter { it.category == activeCategory }
            SiteShortcutGroup(
                title = "",
                sites = filtered,
                onOpenUrl = onSubmitUrl
            )
        }

        // Quiet link to open demo chapter only when explicitly requested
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
    title: String,
    sites: List<com.vietphrase.browser.browser.PresetSite>,
    onOpenUrl: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = VpColors.OnSurfaceVariant
            )
        }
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
private fun TabSwitcherSheet(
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
