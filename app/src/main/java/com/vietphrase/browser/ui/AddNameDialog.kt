package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.browser.ResolvedSelection
import com.vietphrase.browser.engine.AlignedSpan
import androidx.compose.ui.text.style.TextDecoration
import com.vietphrase.browser.engine.PinyinHelper
import com.vietphrase.browser.engine.ReverseDictionary

@Composable
fun AddNameDialog(
    selection: ResolvedSelection,
    storyTitle: String,
    storyPrefix: String,
    tokenChips: List<AlignedSpan> = emptyList(),
    defaultGlobalScope: Boolean = false,
    hanVietLookup: (String) -> String = { "" },
    existingMeaningLookup: (String, Boolean) -> String = { _, _ -> "" },
    onMineAnkiCard: ((wordZh: String, pinyin: String, hanViet: String, meaningVi: String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (zhKey: String, viValue: String, saveAsGlobal: Boolean) -> Unit
) {
    val para = selection.origParagraph
    var zhStart by remember(selection) { mutableIntStateOf(selection.zhStart.coerceIn(0, para.length)) }
    var zhEnd by remember(selection) { mutableIntStateOf(selection.zhEnd.coerceIn(zhStart, para.length)) }
    var zhText by remember(selection) { mutableStateOf(selection.zhSlice) }
    var viText by remember(selection) { mutableStateOf(selection.initialVi) }
    var saveAsGlobal by remember(selection, defaultGlobalScope) { mutableStateOf(defaultGlobalScope) }

    fun syncRange(newStart: Int, newEnd: Int) {
        val s = newStart.coerceIn(0, para.length)
        val e = newEnd.coerceIn(s, para.length)
        zhStart = s
        zhEnd = e
        if (para.isNotEmpty() && s < e) {
            zhText = para.substring(s, e)
        }
    }

    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm Name / Sửa từ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Scope toggle: Story-specific vs Global override
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScopeChip(
                        label = "Chỉ truyện này",
                        selected = !saveAsGlobal,
                        modifier = Modifier.weight(1f),
                        onClick = { saveAsGlobal = false }
                    )
                    ScopeChip(
                        label = "Mọi truyện",
                        selected = saveAsGlobal,
                        modifier = Modifier.weight(1f),
                        onClick = { saveAsGlobal = true }
                    )
                }

                Text(
                    text = if (saveAsGlobal) {
                        "Áp dụng cho MỌI truyện (ưu tiên thấp hơn Name riêng của truyện)"
                    } else {
                        "Truyện: $storyTitle"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold
                )
                if (!saveAsGlobal && storyPrefix.isNotBlank()) {
                    Text(
                        text = storyPrefix,
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                if (tokenChips.isNotEmpty()) {
                    Text(
                        text = "Chạm nhanh cụm từ trong đoạn:",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tokenChips.forEach { sp ->
                            val isSelected = sp.zhStart == zhStart && sp.zhEnd == zhEnd
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) colors.primaryContainer else colors.surfaceVariant)
                                    .border(
                                        1.dp,
                                        if (isSelected) colors.primary else colors.outlineVariant,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .semantics {
                                        role = Role.Button
                                        selected = isSelected
                                        contentDescription = "${sp.zh} nghĩa ${sp.vi}"
                                    }
                                    .clickable {
                                        zhStart = sp.zhStart.coerceIn(0, para.length)
                                        zhEnd = sp.zhEnd.coerceIn(zhStart, para.length)
                                        zhText = sp.zh
                                        viText = sp.vi
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${sp.zh} → ${sp.vi}",
                                    fontSize = 12.sp,
                                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurface
                                )
                            }
                        }
                    }
                }

                if (para.isNotEmpty()) {
                    val ctxStart = (zhStart - 10).coerceAtLeast(0)
                    val ctxEnd = (zhEnd + 10).coerceAtMost(para.length)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceVariant, RoundedCornerShape(8.dp))
                            .border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                if (ctxStart > 0) append("…")
                                append(para.substring(ctxStart, zhStart))
                                withStyle(
                                    SpanStyle(
                                        background = colors.primaryContainer,
                                        color = colors.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                ) {
                                    append(para.substring(zhStart, zhEnd))
                                }
                                append(para.substring(zhEnd, ctxEnd))
                                if (ctxEnd < para.length) append("…")
                            },
                            fontSize = 14.sp,
                            color = colors.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { syncRange(zhStart - 1, zhEnd) },
                                enabled = zhStart > 0,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .semantics { contentDescription = "Mở rộng vùng chọn sang trái" }
                            ) { Text("◀+", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { syncRange(zhStart + 1, zhEnd) },
                                enabled = zhStart + 1 < zhEnd,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .semantics { contentDescription = "Thu hẹp vùng chọn từ bên trái" }
                            ) { Text("-▶", fontSize = 12.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { syncRange(zhStart, zhEnd - 1) },
                                enabled = zhEnd - 1 > zhStart,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .semantics { contentDescription = "Thu hẹp vùng chọn từ bên phải" }
                            ) { Text("◀-", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { syncRange(zhStart, zhEnd + 1) },
                                enabled = zhEnd < para.length,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .semantics { contentDescription = "Mở rộng vùng chọn sang phải" }
                            ) { Text("+▶", fontSize = 12.sp) }
                        }
                    }
                }

                OutlinedTextField(
                    value = zhText,
                    onValueChange = { zhText = it },
                    label = { Text("Chữ Trung") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val zhPinyin = remember(zhText) {
                    if (zhText.isNotBlank() && PinyinHelper.isSupported) PinyinHelper.toPinyin(zhText) else ""
                }
                val zhHanViet = remember(zhText) {
                    if (zhText.isNotBlank()) hanVietLookup(zhText) else ""
                }
                val existingMeaning = remember(zhText, saveAsGlobal) {
                    if (zhText.isBlank()) "" else existingMeaningLookup(zhText.trim(), saveAsGlobal)
                }
                if (zhPinyin.isNotBlank() || zhHanViet.isNotBlank() || existingMeaning.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceVariant)
                            .border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (zhPinyin.isNotBlank()) {
                            Text(
                                text = "Pinyin: $zhPinyin",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.primary
                            )
                        }
                        if (zhHanViet.isNotBlank()) {
                            Text(
                                text = "Hán–Việt: $zhHanViet",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                style = androidx.compose.ui.text.TextStyle(
                                    textDecoration = TextDecoration.Underline
                                ),
                                modifier = Modifier
                                    .pointerInput(zhHanViet) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                viText = ReverseDictionary.titleCaseProperName(zhHanViet)
                                            }
                                        )
                                    }
                                    .semantics {
                                        contentDescription = "Nhấn đúp để điền tên riêng Hán-Việt vào ô nghĩa bên dưới"
                                    }
                            )
                        }
                        if (existingMeaning.isNotBlank()) {
                            Text(
                                text = "Đã lưu: $existingMeaning (Lưu sẽ ghi đè)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.primary
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = viText,
                    onValueChange = { viText = it },
                    label = { Text("Nghĩa Việt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (onMineAnkiCard != null) {
                    OutlinedButton(
                        onClick = {
                            if (zhText.isNotBlank() && viText.isNotBlank()) {
                                onMineAnkiCard(zhText.trim(), zhPinyin, zhHanViet, viText.trim())
                            }
                        },
                        enabled = zhText.isNotBlank() && viText.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                    ) {
                        Text("+ Lưu thẻ Anki (từ + câu gốc + nghĩa)", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (zhText.isNotBlank() && viText.isNotBlank()) {
                        onSave(zhText.trim(), viText.trim(), saveAsGlobal)
                    }
                },
                enabled = zhText.isNotBlank() && viText.isNotBlank()
            ) {
                Text("Lưu & Dịch lại")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}

@Composable
private fun ScopeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.primaryContainer else colors.surfaceVariant)
            .border(
                1.dp,
                if (selected) colors.primary else colors.outlineVariant,
                RoundedCornerShape(8.dp)
            )
            .semantics {
                role = Role.Button
                this.selected = selected
                contentDescription = "Phạm vi: $label"
            }
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
        )
    }
}
