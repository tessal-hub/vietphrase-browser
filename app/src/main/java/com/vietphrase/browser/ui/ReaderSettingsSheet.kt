package com.vietphrase.browser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.browser.ReaderTheme
import com.vietphrase.browser.service.TtsPlaybackState
import com.vietphrase.browser.ui.theme.VpIcons
import com.vietphrase.browser.ui.theme.readerColorScheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSettingsSheet(
    theme: ReaderTheme,
    fontSizeSp: Int,
    pinyinFontSizeSp: Int = 13,
    hanziFontSizeSp: Int = 15,
    lineSpacing: Float = 1.7f,
    useSerif: Boolean,
    ttsState: TtsPlaybackState,
    bilingualMode: Boolean,
    showPinyin: Boolean,
    keepBarsPinned: Boolean = false,
    volumeScrollEnabled: Boolean,
    hasAiResult: Boolean,
    nerCount: Int = 0,
    onDismiss: () -> Unit,
    onSelectTheme: (ReaderTheme) -> Unit,
    onDecreaseFont: () -> Unit,
    onIncreaseFont: () -> Unit,
    onDecreasePinyinFont: () -> Unit = {},
    onIncreasePinyinFont: () -> Unit = {},
    onDecreaseHanziFont: () -> Unit = {},
    onIncreaseHanziFont: () -> Unit = {},
    onSelectLineSpacing: (Float) -> Unit = {},
    onToggleFontFamily: () -> Unit,
    onCycleSpeechRate: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleBilingual: () -> Unit,
    onTogglePinyin: () -> Unit,
    onToggleKeepBarsPinned: () -> Unit = {},
    onToggleVolumeScroll: () -> Unit,
    onOpenLibrary: () -> Unit = {},
    onOpenAutoNer: () -> Unit = {},
    storySources: List<String> = emptyList(),
    currentSourceUrl: String = "",
    onSwitchStorySource: (String) -> Unit = {},
    onRepolishAi: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = if (theme.isLight) Color.White else theme.bg,
        checkedTrackColor = theme.accent,
        checkedBorderColor = theme.accent,
        uncheckedThumbColor = theme.sub,
        uncheckedTrackColor = theme.bg,
        uncheckedBorderColor = theme.border
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = theme.surface,
        contentColor = theme.fg,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.sub.copy(alpha = 0.45f)) }
    ) {
        MaterialTheme(colorScheme = readerColorScheme(theme)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Quick Bilingual & Pinyin learning switches right at the top
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Học tập & Song ngữ",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.sub
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Song ngữ (Chữ Hán gốc)", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = theme.fg)
                            Text("Hiện đoạn tiếng Trung phía trên bản dịch", fontSize = 12.sp, color = theme.sub)
                        }
                        Switch(
                            checked = bilingualMode,
                            onCheckedChange = { onToggleBilingual() },
                            colors = switchColors
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Hiển thị Pinyin", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = theme.fg)
                            Text("Phiên âm Latin có dấu thanh điệu", fontSize = 12.sp, color = theme.sub)
                        }
                        Switch(
                            checked = showPinyin,
                            onCheckedChange = { onTogglePinyin() },
                            colors = switchColors
                        )
                    }
                }

                HorizontalDivider(color = theme.border)

                // Paper theme circular swatches
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Màu nền giấy",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.sub
                    )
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

                // Font size steppers (Vietnamese, Hanzi bilingual, Pinyin) & font family toggle
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Chữ, Cỡ & Giãn dòng",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.sub
                    )
                    FontSizeStepperRow(
                        label = "Chữ Việt",
                        sizeSp = fontSizeSp,
                        minSp = 14,
                        maxSp = 28,
                        theme = theme,
                        onDecrease = onDecreaseFont,
                        onIncrease = onIncreaseFont
                    )
                    FontSizeStepperRow(
                        label = "Chữ Hán (Song ngữ)",
                        sizeSp = hanziFontSizeSp,
                        minSp = 11,
                        maxSp = 28,
                        theme = theme,
                        onDecrease = onDecreaseHanziFont,
                        onIncrease = onIncreaseHanziFont
                    )
                    FontSizeStepperRow(
                        label = "Pinyin",
                        sizeSp = pinyinFontSizeSp,
                        minSp = 10,
                        maxSp = 24,
                        theme = theme,
                        onDecrease = onDecreasePinyinFont,
                        onIncrease = onIncreasePinyinFont
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Giãn dòng",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = theme.fg
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SheetPillButton(
                                label = "Hẹp",
                                theme = theme,
                                active = lineSpacing < 1.6f,
                                contentDesc = "Giãn dòng hẹp 1.5x"
                            ) { onSelectLineSpacing(1.5f) }
                            SheetPillButton(
                                label = "Vừa",
                                theme = theme,
                                active = lineSpacing in 1.6f..1.8f,
                                contentDesc = "Giãn dòng vừa 1.7x"
                            ) { onSelectLineSpacing(1.7f) }
                            SheetPillButton(
                                label = "Thoáng",
                                theme = theme,
                                active = lineSpacing > 1.8f,
                                contentDesc = "Giãn dòng thoáng 1.9x"
                            ) { onSelectLineSpacing(1.9f) }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Phông chữ",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = theme.fg
                        )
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

                // Listening, bar behavior & chapter tools
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Giao diện & Giọng đọc",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.sub
                    )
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
                            .defaultMinSize(minHeight = 46.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Luôn hiện thanh đọc", fontSize = 14.sp, color = theme.fg)
                            Text("Giữ thanh trên/dưới cố định, không tự ẩn", fontSize = 12.sp, color = theme.sub)
                        }
                        Switch(
                            checked = keepBarsPinned,
                            onCheckedChange = { onToggleKeepBarsPinned() },
                            colors = switchColors
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Lật trang bằng phím âm lượng", fontSize = 14.sp, color = theme.fg)
                        Switch(
                            checked = volumeScrollEnabled,
                            onCheckedChange = { onToggleVolumeScroll() },
                            colors = switchColors
                        )
                    }
                    if (storySources.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Nguồn truyện (đổi nguồn giữ nguyên Names/từ điển)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.fg
                            )
                            storySources.forEach { src ->
                                val selected = currentSourceUrl.startsWith(src.trimEnd('/'))
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onSwitchStorySource(src)
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    border = BorderStroke(1.dp, if (selected) theme.accent else theme.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = theme.bg,
                                        contentColor = theme.fg
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                ) {
                                    Text(
                                        text = (if (selected) "● " else "○ ") + src,
                                        fontSize = 12.sp,
                                        color = theme.fg,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenLibrary()
                        },
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, theme.border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = theme.bg,
                            contentColor = theme.fg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text("Mở Tủ truyện & Sửa Name", fontSize = 13.sp, color = theme.fg)
                    }
                    if (nerCount > 0) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenAutoNer()
                            },
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, theme.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = theme.bg,
                                contentColor = theme.accent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            Text("Gợi ý Name tự động ($nerCount)", fontSize = 13.sp, color = theme.accent)
                        }
                    }
                    OutlinedButton(
                        onClick = onRepolishAi,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, theme.border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = theme.bg,
                            contentColor = theme.fg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text(
                            if (hasAiResult) "Dịch lại chương này bằng AI" else "Dịch chương này bằng AI",
                            fontSize = 13.sp,
                            color = theme.fg
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FontSizeStepperRow(
    label: String,
    sizeSp: Int,
    minSp: Int,
    maxSp: Int,
    theme: ReaderTheme,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = theme.fg,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SheetPillButton(
                label = "A-",
                theme = theme,
                enabled = sizeSp > minSp,
                contentDesc = "Giảm cỡ $label",
                onClick = onDecrease
            )
            Text(
                text = "${sizeSp}sp",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = theme.fg,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 42.dp)
            )
            SheetPillButton(
                label = "A+",
                theme = theme,
                enabled = sizeSp < maxSp,
                contentDesc = "Tăng cỡ $label",
                onClick = onIncrease
            )
        }
    }
}

@Composable
internal fun SheetPillButton(
    label: String,
    theme: ReaderTheme,
    active: Boolean = false,
    enabled: Boolean = true,
    contentDesc: String = label,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = when {
        active -> theme.accentBg
        else -> theme.bg
    }
    val borderColor = when {
        active -> theme.accent.copy(alpha = 0.5f)
        else -> theme.border
    }
    val textColor = when {
        !enabled -> theme.sub.copy(alpha = 0.45f)
        active -> theme.onAccentBg
        else -> theme.fg
    }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .semantics {
                role = Role.Button
                selected = active
                contentDescription = contentDesc
            }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1
        )
    }
}
