package com.vietphrase.browser.browser

import android.content.Context
import com.vietphrase.browser.engine.ConvertMode
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class OfflineChapter(
    val index: Int,
    val url: String,
    val titleOrig: String,
    val titleVi: String,
    val origParagraphs: List<String>,
    val vpParagraphs: List<String>
)

data class BatchDownloadProgress(
    val done: Int,
    val total: Int,
    val currentTitle: String
)

object BatchChapterDownloader {

    private fun storageFile(context: Context, profileId: Long): File {
        val dir = File(context.filesDir, "offline_books").apply { mkdirs() }
        return File(dir, "story_${profileId}.json")
    }

    fun countSavedChapters(context: Context, profileId: Long): Int {
        val f = storageFile(context, profileId)
        if (!f.exists() || f.length() < 4) return 0
        return runCatching {
            JSONArray(f.readText(Charsets.UTF_8)).length()
        }.getOrDefault(0)
    }

    fun loadSavedChapters(context: Context, profileId: Long): List<OfflineChapter> {
        val f = storageFile(context, profileId)
        if (!f.exists() || f.length() < 4) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val origArr = obj.optJSONArray("origParagraphs") ?: JSONArray()
                    val vpArr = obj.optJSONArray("vpParagraphs") ?: JSONArray()
                    val orig = List(origArr.length()) { idx -> origArr.optString(idx) }
                    val vp = List(vpArr.length()) { idx -> vpArr.optString(idx) }
                    add(
                        OfflineChapter(
                            index = obj.optInt("index", i + 1),
                            url = obj.optString("url", ""),
                            titleOrig = obj.optString("titleOrig", ""),
                            titleVi = obj.optString("titleVi", ""),
                            origParagraphs = orig,
                            vpParagraphs = vp
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun downloadBatch(
        context: Context,
        profileId: Long,
        startUrl: String,
        maxChapters: Int,
        engine: NativeVietPhraseEngine,
        modeFlags: Int = ConvertMode.DEFAULT_V2,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: suspend (BatchDownloadProgress) -> Unit = {}
    ): List<OfflineChapter> = withContext(Dispatchers.IO) {
        if (startUrl.isBlank() || maxChapters <= 0) return@withContext emptyList()
        val results = ArrayList<OfflineChapter>(maxChapters)
        val visited = HashSet<String>()
        var nextUrl = startUrl

        while (results.size < maxChapters && nextUrl.isNotBlank() && !cancelFlag.get()) {
            if (!visited.add(nextUrl)) break
            val raw = ChapterPreloader.fetchAndExtract(context, nextUrl) ?: break
            val cleanOrig = ReaderTextCleaner.filterJunkParagraphs(raw.origParagraphs) {
                engine.toSimplified(it)
            }
            val titleVi = engine.convertSingle(raw.titleOrig, modeFlags)
            val vpParas = engine.convertBatch(cleanOrig, modeFlags)
            val ch = OfflineChapter(
                index = results.size + 1,
                url = raw.url,
                titleOrig = raw.titleOrig,
                titleVi = titleVi.ifBlank { raw.titleOrig },
                origParagraphs = cleanOrig,
                vpParagraphs = vpParas
            )
            results.add(ch)
            onProgress(BatchDownloadProgress(results.size, maxChapters, ch.titleVi))
            nextUrl = raw.nextUrl
            if (nextUrl.isNotBlank() && results.size < maxChapters && !cancelFlag.get()) {
                delay(350)
            }
        }

        if (results.isNotEmpty()) {
            saveChapters(context, profileId, results)
        }
        results
    }

    private fun saveChapters(context: Context, profileId: Long, chapters: List<OfflineChapter>) {
        val arr = JSONArray()
        for (ch in chapters) {
            arr.put(
                JSONObject().apply {
                    put("index", ch.index)
                    put("url", ch.url)
                    put("titleOrig", ch.titleOrig)
                    put("titleVi", ch.titleVi)
                    put("origParagraphs", JSONArray(ch.origParagraphs))
                    put("vpParagraphs", JSONArray(ch.vpParagraphs))
                }
            )
        }
        storageFile(context, profileId).writeText(arr.toString(), Charsets.UTF_8)
    }
}
