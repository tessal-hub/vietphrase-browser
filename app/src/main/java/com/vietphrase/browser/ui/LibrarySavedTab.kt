package com.vietphrase.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vietphrase.browser.data.BookmarkItem
import com.vietphrase.browser.data.HistoryItem

@Composable
internal fun LibrarySavedTab(
    bookmarks: List<BookmarkItem>,
    history: List<HistoryItem>,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onClearHistory: () -> Unit
) {
    var showHistory by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!showHistory) {
                Button(onClick = { showHistory = false }, modifier = Modifier.weight(1f)) {
                    Text("Dấu trang (${bookmarks.size})", fontSize = 12.sp)
                }
                OutlinedButton(onClick = { showHistory = true }, modifier = Modifier.weight(1f)) {
                    Text("Lịch sử (${history.size})", fontSize = 12.sp)
                }
            } else {
                OutlinedButton(onClick = { showHistory = false }, modifier = Modifier.weight(1f)) {
                    Text("Dấu trang (${bookmarks.size})", fontSize = 12.sp)
                }
                Button(onClick = { showHistory = true }, modifier = Modifier.weight(1f)) {
                    Text("Lịch sử (${history.size})", fontSize = 12.sp)
                }
            }
        }

        if (!showHistory) {
            if (bookmarks.isEmpty()) {
                Text(
                    text = "Chưa có dấu trang nào. Chạm biểu tượng ngôi sao trên thanh địa chỉ để lưu trang đang đọc.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Mở dấu trang ${bm.title}"
                                }
                                .clickable { onOpenUrl(bm.url) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    bm.url,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { onDeleteBookmark(bm.id) }) {
                                Text("Xóa", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        } else {
            if (history.isNotEmpty()) {
                OutlinedButton(
                    onClick = onClearHistory,
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Xóa tất cả", fontSize = 12.sp) }
            }
            if (history.isEmpty()) {
                Text(
                    text = "Lịch sử trống.",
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
                    items(history, key = { it.id }) { h ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Mở lại ${h.title}"
                                }
                                .clickable { onOpenUrl(h.url) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text(h.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                h.url,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
