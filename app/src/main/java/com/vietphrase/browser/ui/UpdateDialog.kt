package com.vietphrase.browser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.engine.UpdateInfo

@Composable
internal fun UpdateDialog(
    info: UpdateInfo,
    currentVersion: String,
    isFullFlavor: Boolean,
    downloading: Boolean,
    progress: Float,
    progressText: String,
    statusText: String,
    apkReady: Boolean,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        title = { Text("Cập nhật v${info.version}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Đang dùng v$currentVersion · Bản mới: ${formatUpdateSize(info.sizeBytes)}" +
                        if (isFullFlavor) " · Full" else " · Lite",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (info.releaseNotes.isNotBlank()) {
                    Text(
                        text = info.releaseNotes.trim(),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
                if (downloading) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (progressText.isNotBlank()) {
                    Text(progressText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
                if (statusText.isNotBlank()) {
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            if (apkReady) {
                Button(onClick = onInstall) { Text("Cài đặt") }
            } else {
                Button(onClick = onDownload, enabled = !downloading) {
                    Text(if (downloading) "Đang tải..." else "Cập nhật")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (downloading) "Hủy tải" else "Để sau")
            }
        }
    )
}

private fun formatUpdateSize(bytes: Long): String =
    if (bytes <= 0) "không rõ dung lượng" else "%.1f MB".format(bytes / (1024.0 * 1024.0))
