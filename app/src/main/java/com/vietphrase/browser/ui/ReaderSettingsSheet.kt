package com.vietphrase.browser.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.browser.ReaderTheme
import com.vietphrase.browser.service.TtsPlaybackState
import com.vietphrase.browser.ui.theme.VpIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSettingsSheet(
    theme: ReaderTheme,
    fontSizeSp: Int,
    useSerif: Boolean,
    ttsState: TtsPlaybackState,
    bilingualMode: Boolean,
    showPinyin: Boolean,
    volumeScrollEnabled: Boolean,
    hasAiResult: Boolean,
    nerCount: Int = 0,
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
    onOpenAutoNer: () -> Unit = {},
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

            // Listening & learning controls
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Học tập & Đọc giọng nói", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = theme.sub)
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
                    Text("Hiển thị song ngữ (chữ Hán gốc)", fontSize = 14.sp, color = theme.fg)
                    Switch(checked = bilingualMode, onCheckedChange = { onToggleBilingual() })
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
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
                        .defaultMinSize(minHeight = 46.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Lật trang bằng phím âm lượng", fontSize = 14.sp, color = theme.fg)
                    Switch(checked = volumeScrollEnabled, onCheckedChange = { onToggleVolumeScroll() })
                }
                if (nerCount > 0) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenAutoNer()
                        },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text("Gợi ý Name tự động ($nerCount)", fontSize = 13.sp, color = theme.accent)
                    }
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
internal fun SheetPillButton(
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
