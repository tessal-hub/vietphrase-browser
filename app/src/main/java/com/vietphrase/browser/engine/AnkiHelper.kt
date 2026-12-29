package com.vietphrase.browser.engine

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import androidx.core.content.ContextCompat
import java.io.File

data class FlashcardDraft(
    val wordZh: String,
    val pinyin: String,
    val hanViet: String,
    val meaningVi: String,
    val sentenceZh: String,
    val sentenceVi: String,
    val sourceTitle: String
)

sealed class AnkiResult {
    data class AddedToAnkiDroid(val deckName: String) : AnkiResult()
    data class SavedToTsvFallback(val filePath: String, val totalCards: Int, val reason: String) : AnkiResult()
    data class Error(val message: String) : AnkiResult()
}

object AnkiHelper {
    const val ANKIDROID_PACKAGE = "com.ichi2.anki"
    const val ANKIDROID_PERMISSION = "com.ichi2.anki.permission.READ_WRITE_DATABASE"
    private const val DECK_NAME = "VietPhrase"

    private val DECKS_URI: Uri = Uri.parse("content://com.ichi2.anki.flashcards/decks")
    private val MODELS_URI: Uri = Uri.parse("content://com.ichi2.anki.flashcards/models")
    private val NOTES_URI: Uri = Uri.parse("content://com.ichi2.anki.flashcards/notes")

    fun isAnkiDroidInstalled(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    ANKIDROID_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(ANKIDROID_PACKAGE, 0)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun hasAnkiPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, ANKIDROID_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED

    fun addFlashcard(context: Context, card: FlashcardDraft): AnkiResult {
        val front = buildFrontHtml(card)
        val back = buildBackHtml(card)

        // Path 1: Direct AnkiDroid ContentProvider API
        if (isAnkiDroidInstalled(context) && hasAnkiPermission(context)) {
            val providerResult = tryInsertIntoAnkiDroid(context, front, back)
            if (providerResult != null) return providerResult
        }

        // Path 2: Safe zero-dependency TSV fallback (importable directly into Anki / AnkiDroid)
        return try {
            val dir = File(context.filesDir, "anki").apply { mkdirs() }
            val tsv = File(dir, "vietphrase_cards.tsv")
            val line = listOf(
                sanitizeTsvField(front),
                sanitizeTsvField(back),
                "vietphrase-browser"
            ).joinToString("\t") + "\n"
            tsv.appendText(line, Charsets.UTF_8)
            val total = tsv.readLines(Charsets.UTF_8).count { it.isNotBlank() }
            val reason = when {
                !isAnkiDroidInstalled(context) -> "Chưa cài AnkiDroid"
                !hasAnkiPermission(context) -> "Chưa cấp quyền AnkiDroid"
                else -> "AnkiDroid đang bận hoặc chưa tạo bộ thẻ"
            }
            AnkiResult.SavedToTsvFallback(tsv.absolutePath, total, reason)
        } catch (t: Throwable) {
            AnkiResult.Error("Không thể lưu thẻ: ${t.message ?: "lỗi không xác định"}")
        }
    }

    private fun tryInsertIntoAnkiDroid(context: Context, front: String, back: String): AnkiResult? {
        return try {
            val resolver = context.contentResolver
            val modelId = findBasicModelId(resolver) ?: return null
            val deckId = findOrCreateDeckId(resolver, DECK_NAME) ?: 1L
            val flds = TextUtils.join("\u001f", arrayOf(front, back))

            val values = ContentValues().apply {
                put("mid", modelId)
                put("flds", flds)
                put("tags", "vietphrase-browser")
                put("deck_id", deckId)
            }
            val uri = resolver.insert(NOTES_URI, values) ?: return null
            if (uri.toString().isNotBlank()) {
                AnkiResult.AddedToAnkiDroid(DECK_NAME)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun findBasicModelId(resolver: android.content.ContentResolver): Long? {
        resolver.query(MODELS_URI, arrayOf("_id", "name", "field_names"), null, null, null)?.use { c ->
            var fallbackId: Long? = null
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(1)?.lowercase() ?: ""
                val fields = c.getString(2) ?: ""
                val fieldCount = if (fields.isEmpty()) 0 else fields.split('\u001f').size
                if (fieldCount >= 2 && (name == "basic" || name.contains("cơ bản"))) {
                    return id
                }
                if (fallbackId == null && fieldCount >= 2) {
                    fallbackId = id
                }
            }
            return fallbackId
        }
        return null
    }

    private fun findOrCreateDeckId(resolver: android.content.ContentResolver, name: String): Long? {
        resolver.query(DECKS_URI, arrayOf("deck_id", "deck_name"), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val deckName = c.getString(1) ?: ""
                if (deckName.equals(name, ignoreCase = true)) {
                    return id
                }
            }
        }
        return runCatching {
            val values = ContentValues().apply {
                put("deck_name", name)
            }
            resolver.insert(DECKS_URI, values)?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    private fun buildFrontHtml(card: FlashcardDraft): String = buildString {
        append("<b>").append(escapeHtml(card.wordZh)).append("</b>")
        if (card.pinyin.isNotBlank()) {
            append("<br><small>").append(escapeHtml(card.pinyin)).append("</small>")
        }
        if (card.sentenceZh.isNotBlank() && card.sentenceZh != card.wordZh) {
            append("<br><br>").append(escapeHtml(card.sentenceZh))
        }
    }

    private fun buildBackHtml(card: FlashcardDraft): String = buildString {
        append("<b>").append(escapeHtml(card.meaningVi)).append("</b>")
        if (card.hanViet.isNotBlank()) {
            append("<br><i>Hán–Việt: ").append(escapeHtml(card.hanViet)).append("</i>")
        }
        if (card.sentenceVi.isNotBlank()) {
            append("<br><br>").append(escapeHtml(card.sentenceVi))
        }
        if (card.sourceTitle.isNotBlank()) {
            append("<br><small>").append(escapeHtml(card.sourceTitle)).append("</small>")
        }
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun sanitizeTsvField(raw: String): String = raw
        .replace("\t", " ")
        .replace("\r", "")
        .replace("\n", "<br>")
}
