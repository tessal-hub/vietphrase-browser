package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.engine.AlignedResult
import com.vietphrase.browser.engine.BenchmarkResult
import com.vietphrase.browser.engine.BootstrapReport
import com.vietphrase.browser.engine.LockedTextResult
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import com.vietphrase.browser.engine.TestCaseResult
import com.vietphrase.browser.ui.theme.VpColors

private val PassGreen = VpColors.Success
private val PassBg = VpColors.SuccessContainer
private val FailRed = VpColors.Error
private val FailBg = VpColors.ErrorContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkbenchScreen(
    bootstrap: BootstrapReport?,
    tests: List<TestCaseResult>,
    benchmark: BenchmarkResult?,
    stressResult: String?,
    isRunningStress: Boolean,
    storyNames: Map<String, String>,
    playgroundInput: String,
    playgroundClassic: String,
    playgroundAligned: AlignedResult?,
    playgroundLocked: LockedTextResult?,
    onPlaygroundInputChange: (String) -> Unit,
    onAddStoryName: (String, String) -> Unit,
    onRemoveStoryName: (String) -> Unit,
    onRunBenchmark: () -> Unit,
    onRunStress50k: () -> Unit,
    onRecompile: () -> Unit,
    modifier: Modifier = Modifier
) {
    var newNameZh by remember { mutableStateOf("") }
    var newNameVi by remember { mutableStateOf("") }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = "VietPhrase 2.0 Workbench",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Mốc 1 · C++ NDK · Darts-Clone UTF-8 DAT · mmap · Viterbi DP",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Engine stats card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Trạng thái Engine & mmap",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (bootstrap == null) {
                            Text("Đang khởi tạo & biên dịch .vpd...")
                        } else if (!bootstrap.loaded) {
                            Text("Lỗi: ${bootstrap.error}", color = FailRed)
                        } else {
                            val s = bootstrap.stats
                            Text(
                                text = "VP: ${s.vpEntries} mục (${s.vpDatUnits} DAT units, ${formatBytes(s.vpBytes)}) · " +
                                    "GName: ${s.globalNameEntries} · H-V: ${s.phienAmEntries} · LN: ${s.luatNhanRules} · Story: ${s.storyNameEntries}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Tổng mmap: ${formatBytes(s.totalMmapBytes)} · Load: ${bootstrap.mmapLoadMs} ms" +
                                    if (bootstrap.recompiled) " · Compile: ${bootstrap.compileMs} ms" else " · Cache hit",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            if (benchmark != null) {
                                Text(
                                    text = "Benchmark ${benchmark.charCount} chữ: ${"%.2f".format(benchmark.elapsedMs)} ms · RSS: ${benchmark.rssKb / 1024} MB",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PassGreen,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (!stressResult.isNullOrBlank()) {
                                Text(
                                    text = "Stress 50k DAT: $stressResult",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (stressResult.contains("verified=true")) PassGreen else FailRed
                                )
                            }
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(onClick = onRunBenchmark) {
                                    Text("Bench 3k", fontSize = 12.sp)
                                }
                                OutlinedButton(onClick = onRunStress50k, enabled = !isRunningStress) {
                                    Text(if (isRunningStress) "Đang chạy..." else "Stress 50k", fontSize = 12.sp)
                                }
                                OutlinedButton(onClick = onRecompile) {
                                    Text("Rebuild", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Self-test summary header
            item {
                val passCount = tests.count { it.passed }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "So sánh VietPhrase 2.0 vs Classic FMM",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Box(
                        modifier = Modifier
                            .background(
                                if (passCount == tests.size && tests.isNotEmpty()) PassBg else FailBg,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$passCount/${tests.size} PASS",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (passCount == tests.size && tests.isNotEmpty()) PassGreen else FailRed
                        )
                    }
                }
            }

            items(tests, key = { it.id }) { tc ->
                TestCaseCard(tc)
            }

            // Live StoryNames editor
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "StoryNames động (không rebuild .vpd)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            storyNames.forEach { (zh, vi) ->
                                OutlinedButton(onClick = { onRemoveStoryName(zh) }) {
                                    Text("$zh = $vi  ×", fontSize = 12.sp)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newNameZh,
                                onValueChange = { newNameZh = it },
                                label = { Text("Trung") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = newNameVi,
                                onValueChange = { newNameVi = it },
                                label = { Text("Việt") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (newNameZh.isNotBlank() && newNameVi.isNotBlank()) {
                                        onAddStoryName(newNameZh.trim(), newNameVi.trim())
                                        newNameZh = ""
                                        newNameVi = ""
                                    }
                                }
                            ) {
                                Text("Thêm")
                            }
                        }
                    }
                }
            }

            // Interactive Playground + Alignment + Name-Lock
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Thử nghiệm trực tiếp & Alignment",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedTextField(
                            value = playgroundInput,
                            onValueChange = onPlaygroundInputChange,
                            label = { Text("Nhập chữ Trung") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2
                        )
                        Text("Classic FMM:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(playgroundClassic, style = MaterialTheme.typography.bodyMedium)
                        HorizontalDivider()
                        Text("VietPhrase 2.0:", style = MaterialTheme.typography.labelSmall, color = PassGreen)
                        Text(
                            playgroundAligned?.text ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (playgroundLocked != null && playgroundLocked.bindings.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Name-Lock (Mức C hook):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(
                                playgroundLocked.lockedText,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (playgroundAligned != null && playgroundAligned.spans.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Ánh xạ Việt ↔ Trung:", style = MaterialTheme.typography.labelSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                playgroundAligned.spans.take(24).forEach { sp ->
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                MaterialTheme.colorScheme.secondaryContainer,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "${sp.zh}→${sp.vi} [${NativeVietPhraseEngine.layerLabel(sp.layer)}]",
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun TestCaseCard(tc: TestCaseResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${tc.id} · ${tc.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (tc.passed) "PASS" else "FAIL",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (tc.passed) PassGreen else FailRed
                )
            }
            Text(
                text = tc.inputZh,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Cũ:  ${tc.classicOutput}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "V2:  ${tc.v2Output}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = tc.note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${"%.1f".format(kb)} KB"
    return "${"%.2f".format(kb / 1024.0)} MB"
}
