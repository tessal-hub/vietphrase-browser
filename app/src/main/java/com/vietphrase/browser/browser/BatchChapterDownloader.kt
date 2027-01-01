package com.vietphrase.browser.browser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.vietphrase.browser.engine.ConvertMode
import com.vietphrase.browser.engine.DictionaryManager
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

data class OfflineChapter(
    val index: Int,
    val url: String,
    val titleOrig: String,
    val titleVi: String,
    val origParagraphs: List<String>,
    val vpParagraphs: List<String>,
    /** "web" for downloaded chapters, otherwise the imported file name (.txt/.epub). */
    val source: String = "web"
)

data class BatchDownloadProgress(
    val done: Int,
    val total: Int,
    val currentTitle: String
)

object BatchChapterDownloader {

    private fun offlineDir(context: Context): File =
        File(context.filesDir, "offline_books").apply { mkdirs() }

    private fun storageFile(context: Context, profileId: Long): File =
        File(offlineDir(context), "story_${profileId}.json")

    private fun fileStorageFile(context: Context, profileId: Long): File =
        File(offlineDir(context), "story_${profileId}_files.json")

    fun countSavedChapters(context: Context, profileId: Long): Int {
        var total = 0
        for (f in listOf(storageFile(context, profileId), fileStorageFile(context, profileId))) {
            if (f.exists() && f.length() >= 4) {
                total += runCatching { countChaptersInJson(f.readText(Charsets.UTF_8)) }.getOrDefault(0)
            }
        }
        return total
    }

    fun countChaptersInJson(jsonText: String): Int =
        runCatching { JSONArray(jsonText).length() }.getOrDefault(0)

    fun savedChaptersSize(context: Context, profileId: Long): Long =
        listOf(storageFile(context, profileId), fileStorageFile(context, profileId))
            .sumOf { if (it.exists()) it.length() else 0L }

    fun totalSavedChapterCount(context: Context): Int =
        offlineDir(context).listFiles { f -> f.name.startsWith("story_") && f.name.endsWith(".json") }
            ?.sumOf { f -> runCatching { countChaptersInJson(f.readText(Charsets.UTF_8)) }.getOrDefault(0) }
            ?: 0

    fun totalSavedBytes(context: Context): Long =
        offlineDir(context).listFiles { f -> f.name.startsWith("story_") && f.name.endsWith(".json") }
            ?.sumOf { it.length() } ?: 0L

    fun deleteSavedChapter(context: Context, profileId: Long, url: String): Boolean {
        val web = loadWebChapters(context, profileId)
        if (web.any { it.url == url }) {
            saveChapters(context, profileId, web.filter { it.url != url })
            return true
        }
        val files = loadFileChaptersRaw(context, profileId)
        if (files.any { it.url == url }) {
            saveChapters(context, profileId, files.filter { it.url != url }, fileStorageFile(context, profileId))
            return true
        }
        return false
    }

    fun clearSavedChapters(context: Context, profileId: Long) {
        saveChapters(context, profileId, emptyList())
        saveChapters(context, profileId, emptyList(), fileStorageFile(context, profileId))
    }

    internal fun parseChaptersJson(jsonText: String): List<OfflineChapter> =
        runCatching {
            val arr = JSONArray(jsonText)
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
                            vpParagraphs = vp,
                            source = obj.optString("source", "web").ifBlank { "web" }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())

    private fun loadChaptersFrom(file: File): List<OfflineChapter> =
        if (!file.exists() || file.length() < 4) emptyList()
        else runCatching { parseChaptersJson(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())

    private fun loadWebChapters(context: Context, profileId: Long): List<OfflineChapter> =
        loadChaptersFrom(storageFile(context, profileId))

    private fun loadFileChaptersRaw(context: Context, profileId: Long): List<OfflineChapter> =
        loadChaptersFrom(fileStorageFile(context, profileId))

    /** Web-downloaded chapters followed by imported file (.txt/.epub) chapters, reindexed. */
    fun loadSavedChapters(context: Context, profileId: Long): List<OfflineChapter> {
        val web = loadWebChapters(context, profileId)
        val files = loadFileChaptersRaw(context, profileId)
        if (files.isEmpty()) return web
        return web + files.mapIndexed { i, ch -> ch.copy(index = web.size + i + 1) }
    }

    suspend fun downloadBatch(
        context: Context,
        profileId: Long,
        startUrl: String,
        maxChapters: Int,
        engine: NativeVietPhraseEngine,
        modeFlags: Int = ConvertMode.DEFAULT_V2,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        rule: SiteRule? = null,
        onProgress: suspend (BatchDownloadProgress) -> Unit = {}
    ): List<OfflineChapter> = withContext(Dispatchers.IO) {
        if (startUrl.isBlank() || maxChapters <= 0) return@withContext emptyList()
        val results = ArrayList<OfflineChapter>(maxChapters)
        val visited = HashSet<String>()
        var nextUrl = startUrl

        while (results.size < maxChapters && nextUrl.isNotBlank() && !cancelFlag.get()) {
            if (!visited.add(nextUrl)) break
            val raw = ChapterPreloader.fetchAndExtract(context, nextUrl, rule) ?: break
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

    private fun saveChapters(
        context: Context,
        profileId: Long,
        chapters: List<OfflineChapter>,
        target: File = storageFile(context, profileId)
    ) {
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
                    put("source", ch.source)
                }
            )
        }
        target.writeText(arr.toString(), Charsets.UTF_8)
    }

    // ---- Import user files (.txt/.epub) as offline chapters of a story ----

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        val fallback = "story.txt"
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null }
        }.getOrNull() ?: fallback
    }

    suspend fun importStoryFile(
        context: Context,
        uri: Uri,
        profileId: Long,
        engine: NativeVietPhraseEngine,
        modeFlags: Int = ConvertMode.DEFAULT_V2
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(context, uri)
            val bytes = context.contentResolver.openInputStream(uri)?.readBytes()
                ?: error("Không đọc được file")
            val baseTitle = displayName.substringBeforeLast('.').ifBlank { "Truyện nhập" }
            val parsed = if (displayName.lowercase().endsWith(".epub")) {
                parseEpubChapters(bytes, baseTitle)
            } else {
                parseTxtChapters(bytes, baseTitle)
            }
            if (parsed.isEmpty()) error("Không đọc được chương nào từ file")
            val converted = parsed.map { ch ->
                val clean = ReaderTextCleaner.filterJunkParagraphs(ch.origParagraphs) {
                    engine.toSimplified(it)
                }
                ch.copy(
                    titleVi = engine.convertSingle(ch.titleOrig, modeFlags).ifBlank { ch.titleOrig },
                    origParagraphs = clean,
                    vpParagraphs = engine.convertBatch(clean, modeFlags)
                )
            }
            appendFileChapters(context, profileId, displayName, converted)
            converted.size
        }
    }

    private fun appendFileChapters(
        context: Context,
        profileId: Long,
        sourceName: String,
        incoming: List<OfflineChapter>
    ) {
        val existing = loadFileChaptersRaw(context, profileId).filter { it.source != sourceName }
        val sanitized = sourceName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val mergedRaw = existing + incoming.map { it.copy(source = sourceName) }
        val merged = mergedRaw.mapIndexed { i, ch ->
            val idx = i + 1
            if (ch.source == sourceName) {
                ch.copy(index = idx, url = "vpfile://story/$profileId/$sanitized#$idx")
            } else {
                ch.copy(index = idx)
            }
        }
        saveChapters(context, profileId, merged, fileStorageFile(context, profileId))
    }

    internal fun parseTxtChapters(bytes: ByteArray, fallbackTitle: String): List<OfflineChapter> {
        val text = DictionaryManager.decodeUtfAuto(bytes)
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return emptyList()
        val headingRegex = Regex("""^第[零〇一二两三四五六七八九十百千万0-9]{1,8}[章节回节卷集话].*""")
        val chapters = mutableListOf<Pair<String, MutableList<String>>>()
        var curTitle = fallbackTitle
        var curParas = mutableListOf<String>()
        fun flush() {
            if (curParas.isNotEmpty()) chapters.add(curTitle to curParas)
        }
        for (line in lines) {
            if (headingRegex.matches(line)) {
                flush()
                curTitle = line
                curParas = mutableListOf()
            } else {
                curParas.add(line)
            }
        }
        flush()
        return chapters.mapIndexed { idx, (title, paras) ->
            OfflineChapter(idx + 1, "", title, title, paras, emptyList())
        }
    }

    internal fun parseEpubChapters(bytes: ByteArray, fallbackTitle: String): List<OfflineChapter> {
        val entries = mutableMapOf<String, ByteArray>()
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                var total = 0
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val data = zis.readBytes()
                        total += data.size
                        if (total > 80 * 1024 * 1024) break
                        entries[entry.name] = data
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8) ?: return emptyList()
        val opfPath = Regex("""full-path\s*=\s*"([^"]+)\"""").find(container)?.groupValues?.get(1)
            ?: return emptyList()
        val opfDir = opfPath.substringBeforeLast('/', "")
        val opf = entries[opfPath]?.toString(Charsets.UTF_8) ?: return emptyList()
        val manifest = mutableMapOf<String, String>()
        Regex("""<item\b[^>]*>""").findAll(opf).forEach { tag ->
            val id = Regex("""\bid\s*=\s*"([^"]+)\"""").find(tag.value)?.groupValues?.get(1)
            val href = Regex("""\bhref\s*=\s*"([^"]+)\"""").find(tag.value)?.groupValues?.get(1)
            if (id != null && href != null) manifest[id] = href
        }
        val spineIds = Regex("""<itemref\b[^>]*\bidref\s*=\s*"([^"]+)\"""")
            .findAll(opf).map { it.groupValues[1] }.toList()
        val orderedHrefs = if (spineIds.isNotEmpty()) {
            spineIds.mapNotNull { manifest[it] }
        } else {
            manifest.values.toList()
        }
        val out = mutableListOf<OfflineChapter>()
        for (hrefRaw in orderedHrefs) {
            val resolved = normalizeZipPath(if (opfDir.isEmpty()) hrefRaw else "$opfDir/$hrefRaw")
            val html = entries[resolved]?.toString(Charsets.UTF_8) ?: continue
            val paras = extractEpubParagraphs(html)
            if (paras.size < 2) continue
            val title = extractEpubTitle(html).ifBlank { fallbackTitle }
            out.add(OfflineChapter(out.size + 1, "", title, title, paras, emptyList()))
        }
        return out
    }

    private fun normalizeZipPath(path: String): String {
        val parts = ArrayDeque<String>()
        for (seg in path.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(seg)
            }
        }
        return parts.joinToString("/")
    }

    internal fun extractEpubParagraphs(html: String): List<String> {
        var s = Regex("""(?is)<(script|style)[^>]*>.*?</\1>""").replace(html, " ")
        s = Regex("""(?i)</(p|div|h[1-6]|li|tr)\s*>|<br\s*/?>""").replace(s, "\n")
        s = Regex("<[^>]+>").replace(s, "")
        s = decodeHtmlEntities(s)
        return s.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }

    internal fun extractEpubTitle(html: String): String {
        val patterns = listOf(
            Regex("""(?is)<title[^>]*>(.*?)</title>"""),
            Regex("""(?is)<h1[^>]*>(.*?)</h1>"""),
            Regex("""(?is)<h2[^>]*>(.*?)</h2>""")
        )
        for (re in patterns) {
            val m = re.find(html) ?: continue
            val text = decodeHtmlEntities(Regex("<[^>]+>").replace(m.groupValues[1], " "))
                .replace(Regex("\\s+"), " ").trim()
            if (text.isNotBlank()) return text
        }
        return ""
    }

    internal fun decodeHtmlEntities(text: String): String {
        var s = text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
        s = Regex("""&#x([0-9a-fA-F]+);""").replace(s) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { runCatching { String(Character.toChars(it)) }.getOrDefault("") } ?: ""
        }
        s = Regex("""&#(\d+);""").replace(s) { m ->
            m.groupValues[1].toIntOrNull()?.let { runCatching { String(Character.toChars(it)) }.getOrDefault("") } ?: ""
        }
        return s
    }
}
