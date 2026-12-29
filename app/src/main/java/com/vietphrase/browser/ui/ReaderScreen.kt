package com.vietphrase.browser.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.browser.ReaderArticle
import com.vietphrase.browser.browser.ReaderTheme
import com.vietphrase.browser.engine.PinyinHelper
import com.vietphrase.browser.service.TtsPlaybackState
import com.vietphrase.browser.ui.theme.VpIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    article: ReaderArticle,
    theme: ReaderTheme,
    fontSizeSp: Int,
    useSerif: Boolean,
    bilingualMode: Boolean,
    showPinyin: Boolean = false,
    volumeScrollEnabled: Boolean,
    volumeScrollSeq: Int,
    volumeScrollDir: Int, // +1 down, -1 up
    useAiPolish: Boolean,
    isPolishing: Boolean,
    isLoadingChapter: Boolean,
    polishStatus: String,
    ttsState: TtsPlaybackState,
    preloadedNextUrl: String,
    barsVisible: Boolean,
    onBarsVisibleChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onCycleTheme: () -> Unit,
    onDecreaseFont: () -> Unit,
    onIncreaseFont: () -> Unit,
    onToggleFontFamily: () -> Unit,
    onToggleBilingual: () -> Unit,
    onTogglePinyin: () -> Unit = {},
    onToggleVolumeScroll: () -> Unit,
    onRequestAiPolish: () -> Unit,
    onCancelAiPolish: () -> Unit = {},
    onToggleAiView: () -> Unit,
    onToggleSpeak: (startIdx: Int) -> Unit,
    onStopSpeak: () -> Unit,
    onCycleSpeechRate: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onLongPressParagraph: (idx: Int, origZh: String, viText: String) -> Unit,
    onNavigateChapter: (String) -> Unit,
    onPreloadNext: (String) -> Unit,
    onSaveReaderProgress: (scrollIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val paragraphs = article.displayParagraphs(useAiPolish)
    val isSpeakingHere = ttsState.isPlaying || ttsState.isPaused
    val speakingIndex = if (isSpeakingHere) ttsState.paragraphIndex else -1
    var lastPreloadedForUrl by remember(article.pageUrl) { mutableStateOf("") }
    var showSettingsSheet by remember { mutableStateOf(false) }

    // Auto-fade polishStatus banner after 2.5s once idle so reading stays serene
    var showStatusBanner by remember { mutableStateOf(false) }
    LaunchedEffect(polishStatus, isPolishing, isLoadingChapter) {
        if (polishStatus.isBlank()) {
            showStatusBanner = false
        } else if (isPolishing || isLoadingChapter) {
            showStatusBanner = true
        } else {
            showStatusBanner = true
            delay(2500)
            showStatusBanner = false
        }
    }

    // Scroll to active TTS paragraph
    LaunchedEffect(speakingIndex, isSpeakingHere) {
        if (isSpeakingHere && speakingIndex >= 0 && speakingIndex < paragraphs.size) {
            listState.animateScrollToItem(speakingIndex + 1)
        }
    }

    // Reset scroll when switching chapters
    LaunchedEffect(article.pageUrl) {
        listState.scrollToItem(0)
    }

    // Volume Up / Down smooth page scroll
    LaunchedEffect(volumeScrollSeq) {
        if (volumeScrollSeq > 0) {
            val delta = (listState.layoutInfo.viewportSize.height * 0.78f).coerceAtLeast(360f)
            listState.animateScrollBy(if (volumeScrollDir >= 0) delta else -delta)
        }
    }

    // Preload next chapter when scrolled >= 65%
    val scrollPct by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) 0f
            else {
                val lastVis = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                (lastVis + 1).toFloat() / total.toFloat()
            }
        }
    }
    LaunchedEffect(listState, article.nextUrl) {
        snapshotFlow { listState.firstVisibleItemIndex to scrollPct }
            .distinctUntilChanged()
            .collect { (idx, pct) ->
                onSaveReaderProgress(idx)
                if (article.nextUrl.isNotBlank() &&
                    pct >= 0.65f &&
                    lastPreloadedForUrl != article.nextUrl
                ) {
                    lastPreloadedForUrl = article.nextUrl
                    onPreloadNext(article.nextUrl)
                }
            }
    }

    // Stable insets so text never shifts when toggling overlay bars
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val extraBannerDp by animateDpAsState(
        targetValue = if (showStatusBanner && (barsVisible || isPolishing || isLoadingChapter)) 28.dp else 0.dp,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "statusClearance"
    )
    val barAnimSpec = tween<androidx.compose.ui.unit.IntOffset>(
        durationMillis = 200,
        easing = FastOutSlowInEasing
    )
    val fadeAnimSpec = tween<Float>(
        durationMillis = 180,
        easing = FastOutSlowInEasing
    )

    Surface(
        modifier = modifier.fillMaxSize(),
        color = theme.bg
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Spacious serene reading canvas (max 640dp line width)
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = statusBarTop + 68.dp + extraBannerDp,
                    bottom = navBarBottom + 96.dp
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { onBarsVisibleChange(!barsVisible) }
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item(key = "${article.pageUrl}_header") {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 640.dp)
                                .padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = article.titleVi,
                                color = theme.fg,
                                fontSize = (fontSizeSp + 5).sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (fontSizeSp + 13).sp,
                                fontFamily = if (useSerif) FontFamily.Serif else FontFamily.SansSerif
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            val modeLabel = if (useAiPolish && article.polishedParagraphs != null) {
                                "Bản dịch AI"
                            } else {
                                "VietPhrase Offline"
                            }
                            Text(
                                text = "$modeLabel · Nhấn giữ đoạn để sửa từ",
                                color = theme.sub,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = paragraphs,
                    key = { idx, _ -> "${article.pageUrl}_$idx" }
                ) { idx, para ->
                    val isCurrent = isSpeakingHere && idx == speakingIndex
                    val origZh = article.origParagraphs.getOrNull(idx) ?: ""
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 640.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isCurrent) theme.accentBg else Color.Transparent)
                                .combinedClickable(
                                    onClick = { onBarsVisibleChange(!barsVisible) },
                                    onLongClick = { onLongPressParagraph(idx, origZh, para) },
                                    onLongClickLabel = "Sửa từ hoặc thêm Name"
                                )
                                .padding(
                                    horizontal = if (isCurrent) 10.dp else 0.dp,
                                    vertical = if (isCurrent) 8.dp else 0.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (showPinyin && origZh.isNotBlank()) {
                                val pinyin = remember(origZh) { PinyinHelper.toPinyin(origZh) }
                                if (pinyin.isNotBlank()) {
                                    Text(
                                        text = pinyin,
                                        color = theme.accent,
                                        fontSize = (fontSizeSp - 4).coerceAtLeast(12).sp,
                                        lineHeight = ((fontSizeSp - 4).coerceAtLeast(12) * 1.45f).sp,
                                        fontFamily = FontFamily.SansSerif
                                    )
                                }
                            }
                            if (bilingualMode && origZh.isNotBlank()) {
                                Text(
                                    text = origZh,
                                    color = theme.sub,
                                    fontSize = (fontSizeSp - 3).coerceAtLeast(12).sp,
                                    lineHeight = ((fontSizeSp - 3).coerceAtLeast(12) * 1.45f).sp
                                )
                            }
                            Text(
                                text = para,
                                color = if (isCurrent) theme.onAccentBg else theme.fg,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.7f).sp,
                                fontFamily = if (useSerif) FontFamily.Serif else FontFamily.SansSerif
                            )
                        }
                    }
                }

                item(key = "${article.pageUrl}_nav") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 640.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val prevEnabled = article.prevUrl.isNotBlank() && !isLoadingChapter
                            val nextEnabled = article.nextUrl.isNotBlank() && !isLoadingChapter
                            ChapterNavButton(
                                label = "Chương trước",
                                icon = VpIcons.ChevronLeft,
                                iconFirst = true,
                                enabled = prevEnabled,
                                theme = theme,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigateChapter(article.prevUrl) }
                            )
                            val nextReady = article.nextUrl.isNotBlank() && preloadedNextUrl == article.nextUrl
                            ChapterNavButton(
                                label = if (isLoadingChapter) "Đang nạp..."
                                else if (nextReady) "Chương sau"
                                else "Chương sau",
                                icon = VpIcons.ChevronRight,
                                iconFirst = false,
                                enabled = nextEnabled,
                                theme = theme,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigateChapter(article.nextUrl) }
                            )
                        }
                    }
                }
            }

            // Quiet bottom-right page % when bars are hidden
            if (!barsVisible && !isPolishing && !isLoadingChapter) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "${(scrollPct * 100).toInt().coerceIn(0, 100)}%" +
                            if (ttsState.sleepRemainingMin > 0) " · ${ttsState.sleepRemainingMin}p" else "",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = theme.sub
                    )
                }
            }

            // Slim borderless Top Bar (Apple Books / Kindle calm)
            AnimatedVisibility(
                visible = barsVisible || isPolishing || isLoadingChapter,
                enter = slideInVertically(animationSpec = barAnimSpec) { -it } + fadeIn(animationSpec = fadeAnimSpec),
                exit = slideOutVertically(animationSpec = barAnimSpec) { -it } + fadeOut(animationSpec = fadeAnimSpec),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.surface)
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = VpIcons.ArrowBack,
                                contentDescription = "Quay lại trình duyệt",
                                tint = theme.fg,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Text(
                            text = article.titleVi.ifBlank { "Đọc truyện" },
                            color = theme.fg,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        // ONE soft rounded-full AI pill (borderless)
                        val pillLabel = when {
                            isPolishing -> "Dừng"
                            article.polishedParagraphs != null && useAiPolish -> "AI"
                            article.polishedParagraphs != null -> "VP 2.0"
                            else -> "Dịch AI"
                        }
                        val pillIcon = when {
                            isPolishing -> VpIcons.Stop
                            article.polishedParagraphs != null && useAiPolish -> VpIcons.Check
                            article.polishedParagraphs != null -> null
                            else -> VpIcons.Sparkles
                        }
                        val pillActive = isPolishing || (useAiPolish && article.polishedParagraphs != null)

                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (pillActive) theme.accentBg else theme.bg)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = pillLabel
                                }
                                .clickable {
                                    when {
                                        isPolishing -> onCancelAiPolish()
                                        article.polishedParagraphs != null -> onToggleAiView()
                                        else -> onRequestAiPolish()
                                    }
                                }
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (pillIcon != null) {
                                Icon(
                                    imageVector = pillIcon,
                                    contentDescription = null,
                                    tint = if (pillActive) theme.onAccentBg else theme.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Text(
                                text = pillLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (pillActive) theme.onAccentBg else theme.fg
                            )
                        }
                        Spacer(modifier = Modifier.size(6.dp))
                    }
                    if (isPolishing || isLoadingChapter) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = theme.accent,
                            trackColor = theme.border
                        )
                    }
                    AnimatedVisibility(visible = showStatusBanner) {
                        Text(
                            text = polishStatus,
                            color = theme.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp)
                        )
                    }
                    HorizontalDivider(color = theme.border, thickness = 1.dp)
                }
            }

            // Slim borderless single-row Bottom Bar (4 calm actions)
            AnimatedVisibility(
                visible = barsVisible,
                enter = slideInVertically(animationSpec = barAnimSpec) { it } + fadeIn(animationSpec = fadeAnimSpec),
                exit = slideOutVertically(animationSpec = barAnimSpec) { it } + fadeOut(animationSpec = fadeAnimSpec),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.surface)
                        .navigationBarsPadding()
                ) {
                    if (isSpeakingHere) {
                        HorizontalDivider(color = theme.border, thickness = 1.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Đang đọc đoạn ${speakingIndex + 1} · ${ttsState.speechRate}x",
                                fontSize = 12.sp,
                                color = theme.accent,
                                fontWeight = FontWeight.Medium
                            )
                            TextButton(onClick = onStopSpeak) {
                                Text("Dừng nghe", fontSize = 12.sp, color = theme.fg)
                            }
                        }
                    }
                    HorizontalDivider(color = theme.border, thickness = 1.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        ReaderBottomAction(
                            label = if (ttsState.isPlaying) "Tạm dừng" else "Nghe",
                            icon = if (ttsState.isPlaying) VpIcons.Pause else VpIcons.Play,
                            active = isSpeakingHere,
                            enabled = true,
                            theme = theme,
                            onClick = { onToggleSpeak(speakingIndex.coerceAtLeast(0)) }
                        )
                        ReaderBottomAction(
                            label = "Song ngữ",
                            icon = VpIcons.Translate,
                            active = bilingualMode,
                            enabled = true,
                            theme = theme,
                            onClick = onToggleBilingual
                        )
                        ReaderTextAction(
                            glyph = "pīn",
                            label = "Pinyin",
                            active = showPinyin,
                            theme = theme,
                            contentDesc = if (showPinyin) "Tắt Pinyin" else "Bật Pinyin",
                            onClick = onTogglePinyin
                        )
                        ReaderTextAction(
                            glyph = "Aa",
                            label = "Hiển thị",
                            active = showSettingsSheet,
                            theme = theme,
                            contentDesc = "Cỡ chữ và màu nền",
                            onClick = { showSettingsSheet = true }
                        )
                        ReaderBottomAction(
                            label = "Sau",
                            icon = VpIcons.ChevronRight,
                            active = false,
                            enabled = article.nextUrl.isNotBlank() && !isLoadingChapter,
                            theme = theme,
                            onClick = { onNavigateChapter(article.nextUrl) }
                        )
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        ReaderSettingsSheet(
            theme = theme,
            fontSizeSp = fontSizeSp,
            useSerif = useSerif,
            ttsState = ttsState,
            bilingualMode = bilingualMode,
            showPinyin = showPinyin,
            volumeScrollEnabled = volumeScrollEnabled,
            hasAiResult = article.polishedParagraphs != null,
            onDismiss = { showSettingsSheet = false },
            onSelectTheme = { target ->
                if (target != theme) {
                    var cur = theme
                    while (cur != target) {
                        onCycleTheme()
                        cur = cur.next()
                    }
                }
            },
            onDecreaseFont = onDecreaseFont,
            onIncreaseFont = onIncreaseFont,
            onToggleFontFamily = onToggleFontFamily,
            onCycleSpeechRate = onCycleSpeechRate,
            onCycleSleepTimer = onCycleSleepTimer,
            onToggleBilingual = onToggleBilingual,
            onTogglePinyin = onTogglePinyin,
            onToggleVolumeScroll = onToggleVolumeScroll,
            onRepolishAi = {
                showSettingsSheet = false
                onRequestAiPolish()
            }
        )
    }
}

@Composable
private fun ReaderBottomAction(
    label: String,
    icon: ImageVector,
    active: Boolean,
    enabled: Boolean,
    theme: ReaderTheme,
    onClick: () -> Unit
) {
    val tint = when {
        !enabled -> theme.sub
        active -> theme.accent
        else -> theme.fg
    }
    Column(
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics {
                role = Role.Button
                selected = active
                contentDescription = label
            }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun ReaderTextAction(
    glyph: String,
    label: String,
    active: Boolean,
    theme: ReaderTheme,
    contentDesc: String = label,
    onClick: () -> Unit
) {
    val tint = if (active) theme.accent else theme.fg
    Column(
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics {
                role = Role.Button
                selected = active
                contentDescription = contentDesc
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = glyph,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Serif,
            color = tint
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun ChapterNavButton(
    label: String,
    icon: ImageVector,
    iconFirst: Boolean,
    enabled: Boolean,
    theme: ReaderTheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val fgColor = if (enabled) theme.fg else theme.sub
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(theme.surface)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        if (iconFirst) {
            Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(18.dp))
        }
        Text(
            text = label,
            color = fgColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!iconFirst) {
            Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(
    theme: ReaderTheme,
    fontSizeSp: Int,
    useSerif: Boolean,
    ttsState: TtsPlaybackState,
    bilingualMode: Boolean,
    showPinyin: Boolean,
    volumeScrollEnabled: Boolean,
    hasAiResult: Boolean,
    onDismiss: () -> Unit,
    onSelectTheme: (ReaderTheme) -> Unit,
    onDecreaseFont: () -> Unit,
    onIncreaseFont: () -> Unit,
    onToggleFontFamily: () -> Unit,
    onCycleSpeechRate: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleBilingual: () -> Unit,
    onTogglePinyin: () -> Unit,
    onToggleVolumeScroll: () -> Unit,
    onRepolishAi: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = theme.surface,
        contentColor = theme.fg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Paper theme circular swatches
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Màu nền giấy", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = theme.sub)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ReaderTheme.entries.forEach { t ->
                        val isSelected = t == theme
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .semantics {
                                    role = Role.Button
                                    selected = isSelected
                                    contentDescription = "Nền ${t.label}"
                                }
                                .clickable { onSelectTheme(t) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(t.bg)
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) theme.accent else theme.border,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = VpIcons.Check,
                                        contentDescription = null,
                                        tint = t.accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = t.label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) theme.accent else theme.sub
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = theme.border)

            // Font size stepper & family toggle
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Chữ & Phông", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = theme.sub)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SheetPillButton("A-", theme, onClick = onDecreaseFont)
                        Text(
                            text = "${fontSizeSp}sp",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = theme.fg,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        SheetPillButton("A+", theme, onClick = onIncreaseFont)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SheetPillButton("Serif", theme, active = useSerif) {
                            if (!useSerif) onToggleFontFamily()
                        }
                        SheetPillButton("Sans", theme, active = !useSerif) {
                            if (useSerif) onToggleFontFamily()
                        }
                    }
                }
            }

            HorizontalDivider(color = theme.border)

            // Listening & Volume scroll controls
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Đọc giọng nói & Điều khiển", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = theme.sub)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SheetPillButton(
                        label = "Tốc độ: ${ttsState.speechRate}x",
                        theme = theme,
                        modifier = Modifier.weight(1f),
                        onClick = onCycleSpeechRate
                    )
                    SheetPillButton(
                        label = if (ttsState.sleepMinutesSetting > 0) "Hẹn: ${ttsState.sleepMinutesSetting}p" else "Hẹn giờ: Tắt",
                        theme = theme,
                        active = ttsState.sleepMinutesSetting > 0,
                        modifier = Modifier.weight(1f),
                        onClick = onCycleSleepTimer
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Hiển thị Pinyin (phiên âm)", fontSize = 14.sp, color = theme.fg)
                    Switch(checked = showPinyin, onCheckedChange = { onTogglePinyin() })
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Lật trang bằng phím âm lượng", fontSize = 14.sp, color = theme.fg)
                    Switch(checked = volumeScrollEnabled, onCheckedChange = { onToggleVolumeScroll() })
                }
                if (hasAiResult) {
                    OutlinedButton(
                        onClick = onRepolishAi,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text("Dịch lại chương này bằng AI", fontSize = 13.sp, color = theme.fg)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetPillButton(
    label: String,
    theme: ReaderTheme,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 52.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) theme.accentBg else theme.bg)
            .semantics {
                role = Role.Button
                selected = active
                contentDescription = label
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) theme.onAccentBg else theme.fg,
            maxLines = 1
        )
    }
}
