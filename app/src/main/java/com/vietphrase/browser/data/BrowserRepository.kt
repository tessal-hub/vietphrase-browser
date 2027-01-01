package com.vietphrase.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.vietphrase.browser.browser.BatchChapterDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest

class BrowserRepository(context: Context) {
    private val appContext = context.applicationContext
    private val appFilesDir = context.filesDir
    private val helper = AppDatabase(context)

    companion object {
        private const val MAX_HISTORY = 500
        private const val MAX_POLISH_CACHE = 200

        fun parseSourceUrlsJson(json: String?): List<String> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { arr.optString(it).trim() }.filter { it.isNotEmpty() }
            }.getOrDefault(emptyList())
        }

        fun serializeSourceUrls(urls: List<String>): String = JSONArray(urls).toString()

        /** Default web search (DuckDuckGo HTML: server-rendered results, works well in WebView, no Bing). */
        fun buildSearchUrl(query: String): String =
            "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query.trim(), "UTF-8")

        fun computePolishCacheKey(url: String, presetId: String, joinedOrig: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val input = "$url|$presetId|$joinedOrig"
            val digest = md.digest(input.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                for (b in digest) {
                    val v = b.toInt() and 0xFF
                    append("0123456789abcdef"[v ushr 4])
                    append("0123456789abcdef"[v and 0x0F])
                }
            }
        }

        private val GENERIC_CONTAINER_SEGMENTS = setOf(
            "book", "books", "txt", "novel", "novels", "shuku", "b", "n",
            "info", "read", "html", "xs", "shu", "files", "article",
            "chapter", "chapters", "index", "list", "mulu", "story", "stories"
        )

        private val BOOK_ID_CONTAINERS = setOf(
            "book", "books", "txt", "novel", "novels", "shuku", "n",
            "info", "read", "chapter", "chapters", "xs", "shu"
        )

        private val URL_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://([^/?#]+)(/[^?#]*)?.*$")
        private val BOOK_CHAPTER_DASH_REGEX = Regex("^(book-|read-|ch-|chapter-)?(\\d+)[-_](\\d+)(?:\\.[a-z0-9]+)?$", RegexOption.IGNORE_CASE)
        private val STRIPPABLE_HOST_PREFIXES = listOf("www.", "m.", "wap.", "mobile.", "tw.", "big5.")
        private val SEARCH_OR_UTILITY_HOST_MARKERS = listOf(
            "google.", "bing.com", "baidu.com", "sogou.com", "so.com",
            "duckduckgo.com", "yandex.", "yahoo."
        )
        private val NON_STORY_ROOT_SEGMENTS = setOf(
            "search", "s", "login", "register", "signup", "user", "account",
            "rank", "top", "sort", "category", "categories", "tag", "tags",
            "history", "shelf", "bookshelf", "about", "help", "feedback"
        )
        private val BOOK_TITLE_GUILLEMET_REGEX = Regex("《([^》]{1,48})》")
        private val BOOK_TITLE_LEADING_QUOTE_REGEX = Regex("^[«《“\"]([^»》”\"]{2,48})[»》”\"]")
        private val CHAPTER_MARKER_REGEX = Regex("(?:^|\\s|[-_:|·])(第\\s*[0-9零〇一二两三四五六七八九十百千万]+\\s*[章回节卷集话]|Ch(?:ương|\\.)?\\s*\\d+|Đệ\\s+\\d+\\s+(?:chương|hồi|tiết))", RegexOption.IGNORE_CASE)
        private val CHAPTER_ONLY_TITLE_REGEX = Regex("^(第\\s*[0-9零〇一二两三四五六七八九十百千万]+\\s*[章回节卷集话]|Ch(?:ương|\\.)?\\s*\\d+|Đệ\\s+\\d+\\s+(?:chương|hồi|tiết))\\b", RegexOption.IGNORE_CASE)
        private val CJK_CHAR_REGEX = Regex("[\\u3400-\\u9FFF]")

        fun looksLikeChapterTitle(title: String): Boolean =
            CHAPTER_ONLY_TITLE_REGEX.containsMatchIn(title.trim())

        private data class ParsedUrl(
            val scheme: String,
            val host: String,
            val port: String,
            val path: String
        )

        private fun parseHttpLikeUrl(rawUrl: String): ParsedUrl? {
            val trimmed = rawUrl.trim()
            val m = URL_REGEX.matchEntire(trimmed) ?: return null
            val scheme = m.groupValues[1].lowercase()
            var authority = m.groupValues[2].lowercase()
            val atIdx = authority.lastIndexOf('@')
            if (atIdx >= 0) authority = authority.substring(atIdx + 1)

            val colonIdx = authority.lastIndexOf(':')
            val host: String
            val rawPort: String
            if (colonIdx > 0 && !authority.endsWith("]")) {
                host = authority.substring(0, colonIdx)
                rawPort = authority.substring(colonIdx + 1)
            } else {
                host = authority
                rawPort = ""
            }
            val port = when {
                scheme == "http" && rawPort == "80" -> ""
                scheme == "https" && rawPort == "443" -> ""
                else -> rawPort
            }
            val path = m.groupValues[3].ifEmpty { "/" }
            return ParsedUrl(scheme, host, port, path)
        }

        fun canonicalHost(host: String): String {
            var h = host.trim().lowercase()
            var changed = true
            while (changed) {
                changed = false
                for (prefix in STRIPPABLE_HOST_PREFIXES) {
                    if (h.startsWith(prefix)) {
                        val candidate = h.removePrefix(prefix)
                        if (candidate.contains('.')) {
                            h = candidate
                            changed = true
                            break
                        }
                    }
                }
            }
            return h
        }

        /**
         * Normalizes scheme (http/https ignored), mobile/www subdomains, default ports,
         * and drops query/fragment so story matching works reliably across m./www./http/https.
         */
        fun canonicalizeForMatch(rawUrl: String): String {
            val parsed = parseHttpLikeUrl(rawUrl) ?: return rawUrl.trim().lowercase()
            val cHost = canonicalHost(parsed.host)
            val portPart = if (parsed.port.isNotEmpty()) ":${parsed.port}" else ""
            val cleanPath = parsed.path.replace(Regex("/{2,}"), "/").ifEmpty { "/" }
            return "$cHost$portPart$cleanPath"
        }

        private fun extractBookId(parsed: ParsedUrl): String? {
            val segs = parsed.path.split('/').filter { it.isNotEmpty() }
            for (i in 0 until segs.size - 1) {
                if (segs[i].lowercase() in BOOK_ID_CONTAINERS) {
                    val rawId = segs[i + 1].substringBefore('.').substringBefore('_')
                    val dashMatch = BOOK_CHAPTER_DASH_REGEX.matchEntire(segs[i + 1])
                    val id = dashMatch?.groupValues?.get(2) ?: rawId
                    if (id.length >= 4 && id.all { it.isLetterOrDigit() }) {
                        return id.lowercase()
                    }
                }
            }
            if (segs.size == 1) {
                val dashMatch = BOOK_CHAPTER_DASH_REGEX.matchEntire(segs[0])
                if (dashMatch != null && dashMatch.groupValues[2].length >= 4) {
                    return dashMatch.groupValues[2].lowercase()
                }
            }
            return null
        }

        /**
         * Derives a stable, canonical story URL prefix by normalizing http/https,
         * stripping m./www. subdomains, dropping query/fragment, and stripping trailing
         * chapter segments (even when the site uses trailing slashes like /txt/12345/67890/).
         */
        fun deriveUrlPrefix(rawUrl: String): String {
            val parsed = parseHttpLikeUrl(rawUrl) ?: return rawUrl.trim()
            val normScheme = if (parsed.scheme == "http" || parsed.scheme == "https") "https" else parsed.scheme
            val cHost = canonicalHost(parsed.host)
            val portPart = if (parsed.port.isNotEmpty()) ":${parsed.port}" else ""
            val cleanPath = parsed.path.replace(Regex("/{2,}"), "/").ifEmpty { "/" }
            val segs = cleanPath.split('/').filter { it.isNotEmpty() }
            val endsWithSlash = cleanPath.endsWith("/")

            if (segs.isEmpty()) {
                return "$normScheme://$cHost$portPart/"
            }

            // Single-segment or generic-parent book-chapter slug like /book-12345-1.html or /shuku/172345-987654/
            val lastSeg = segs.last()
            val parentSegs = segs.dropLast(1)
            val dashMatch = BOOK_CHAPTER_DASH_REGEX.matchEntire(lastSeg)
            if (dashMatch != null && (parentSegs.isEmpty() || parentSegs.all { it.lowercase() in GENERIC_CONTAINER_SEGMENTS })) {
                val slugPrefix = dashMatch.groupValues[1]
                val bookId = dashMatch.groupValues[2]
                val sep = if (lastSeg.contains("${slugPrefix}${bookId}-", ignoreCase = true)) "-" else "_"
                val parentPath = if (parentSegs.isEmpty()) "/" else "/${parentSegs.joinToString("/")}/"
                return "$normScheme://$cHost$portPart$parentPath$slugPrefix$bookId$sep"
            }

            val keptSegs = when {
                !endsWithSlash && segs.size == 2 && !lastSeg.contains('.') && segs[0].lowercase() in BOOK_ID_CONTAINERS -> segs
                !endsWithSlash -> segs.dropLast(1)
                segs.size >= 3 -> segs.dropLast(1)
                segs.size == 2 -> {
                    if (segs[0].lowercase() in GENERIC_CONTAINER_SEGMENTS) segs else segs.dropLast(1)
                }
                else -> segs
            }

            val dirPath = if (keptSegs.isEmpty()) "/" else "/${keptSegs.joinToString("/")}/"
            return "$normScheme://$cHost$portPart$dirPath"
        }

        fun isAutoTrackableStoryUrl(
            url: String,
            pageTitle: String = "",
            fromReader: Boolean = false
        ): Boolean {
            val trimmed = url.trim()
            if (trimmed.isBlank()) return false
            val parsed = parseHttpLikeUrl(trimmed) ?: return false
            if (parsed.scheme != "http" && parsed.scheme != "https") return false
            val cHost = canonicalHost(parsed.host)
            if (cHost.isBlank()) return false
            if (cHost == "appassets.androidplatform.net") return true
            if (SEARCH_OR_UTILITY_HOST_MARKERS.any { marker ->
                    cHost == marker.trimEnd('.') || cHost.startsWith(marker) || cHost.endsWith(".$marker") || cHost.contains(".$marker")
                }
            ) {
                return false
            }
            if (fromReader) return true

            val cleanPath = parsed.path.replace(Regex("/{2,}"), "/").ifEmpty { "/" }
            val segs = cleanPath.split('/').filter { it.isNotEmpty() }
            if (segs.isEmpty()) {
                // Avoid cluttering Bookshelf with site homepages (e.g. m.qidian.com/)
                return BOOK_TITLE_GUILLEMET_REGEX.containsMatchIn(pageTitle)
            }
            if (extractBookId(parsed) != null) return true
            val firstSeg = segs.first().lowercase()
            if (firstSeg in NON_STORY_ROOT_SEGMENTS && segs.size <= 2 && segs.none { s -> s.any { it.isDigit() } }) {
                return false
            }
            return true
        }

        fun extractCleanBookTitle(
            url: String,
            rawTitle: String,
            convertTitle: (String) -> String = { it }
        ): String {
            val fallback = friendlyTitleForUrl(url)
            val titleTrimmed = rawTitle.trim()
            if (titleTrimmed.isEmpty()) return fallback

            val guillemetMatch = BOOK_TITLE_GUILLEMET_REGEX.find(titleTrimmed)
            val quoteMatch = BOOK_TITLE_LEADING_QUOTE_REGEX.find(titleTrimmed)
            var candidate = (guillemetMatch?.groupValues?.get(1) ?: quoteMatch?.groupValues?.get(1))?.trim() ?: ""

            if (candidate.isEmpty()) {
                var stripped = titleTrimmed
                // Strip site branding suffixes like " - 起点中文网手机版", " _ 69书吧", " | Czbooks"
                val suffixSeparators = listOf(" - ", " _ ", " | ", " – ", " — ", "_小说", "_起点")
                for (sep in suffixSeparators) {
                    val idx = stripped.indexOf(sep)
                    if (idx >= 2) {
                        stripped = stripped.substring(0, idx).trim()
                    }
                }
                // Check if stripped starts with "BookName Chapter X"
                val chMatch = CHAPTER_MARKER_REGEX.find(stripped)
                if (chMatch != null && chMatch.range.first >= 2) {
                    val prefix = stripped.substring(0, chMatch.range.first).trim(' ', '-', '_', ':', '·', '《', '》')
                    if (prefix.length >= 2) {
                        candidate = prefix
                    }
                }
                if (candidate.isEmpty()) {
                    candidate = stripped.trim(' ', '-', '_', '|', '·')
                }
            }

            if (candidate.isEmpty()) return fallback
            if (CJK_CHAR_REGEX.containsMatchIn(candidate)) {
                val converted = runCatching { convertTitle(candidate).trim() }.getOrDefault("")
                if (converted.isNotEmpty()) {
                    candidate = converted
                }
            }
            // Capitalize first letter gracefully without mutating inside acronyms
            val pretty = candidate.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase() else ch.toString()
            }.trim()
            return pretty.ifEmpty { fallback }.take(44)
        }

        fun friendlyTitleForUrl(url: String): String {
            val host = parseHttpLikeUrl(url)?.host ?: try {
                Uri.parse(url).host
            } catch (_: Throwable) {
                null
            } ?: return url
            return if (host == "appassets.androidplatform.net") {
                "Demo · Lâm Động"
            } else {
                canonicalHost(host)
            }
        }
    }

    // ---- Bookmarks ----

    suspend fun getBookmarks(): List<BookmarkItem> = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val list = ArrayList<BookmarkItem>()
        db.rawQuery(
            "SELECT id, title, url, created_at FROM ${AppDatabase.TBL_BOOKMARKS} ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(BookmarkItem(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        list
    }

    suspend fun isBookmarked(url: String): Boolean = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        db.rawQuery(
            "SELECT 1 FROM ${AppDatabase.TBL_BOOKMARKS} WHERE url = ? LIMIT 1",
            arrayOf(url)
        ).use { c -> c.moveToFirst() }
    }

    suspend fun toggleBookmark(url: String, title: String): Boolean = withContext(Dispatchers.IO) {
        val db = helper.writableDatabase
        val exists = db.rawQuery(
            "SELECT id FROM ${AppDatabase.TBL_BOOKMARKS} WHERE url = ? LIMIT 1",
            arrayOf(url)
        ).use { c -> c.moveToFirst() }

        if (exists) {
            db.delete(AppDatabase.TBL_BOOKMARKS, "url = ?", arrayOf(url))
            false
        } else {
            val cv = ContentValues().apply {
                put("title", title.ifBlank { friendlyTitleForUrl(url) })
                put("url", url)
                put("created_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict(AppDatabase.TBL_BOOKMARKS, null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
            true
        }
    }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete(AppDatabase.TBL_BOOKMARKS, "id = ?", arrayOf(id.toString()))
    }

    // ---- History ----

    suspend fun recordHistory(url: String, title: String) = withContext(Dispatchers.IO) {
        if (url.isBlank() || url.startsWith("about:")) return@withContext
        val db = helper.writableDatabase
        val cleanTitle = title.ifBlank { friendlyTitleForUrl(url) }
        val now = System.currentTimeMillis()

        // Collapse immediate duplicate top row
        val lastSameId = db.rawQuery(
            "SELECT id, url FROM ${AppDatabase.TBL_HISTORY} ORDER BY visited_at DESC LIMIT 1",
            null
        ).use { c ->
            if (c.moveToFirst() && c.getString(1) == url) c.getLong(0) else -1L
        }

        if (lastSameId >= 0) {
            db.update(
                AppDatabase.TBL_HISTORY,
                ContentValues().apply {
                    put("title", cleanTitle)
                    put("visited_at", now)
                },
                "id = ?",
                arrayOf(lastSameId.toString())
            )
        } else {
            db.insert(
                AppDatabase.TBL_HISTORY,
                null,
                ContentValues().apply {
                    put("title", cleanTitle)
                    put("url", url)
                    put("visited_at", now)
                }
            )
            db.execSQL(
                """
                DELETE FROM ${AppDatabase.TBL_HISTORY}
                WHERE id NOT IN (
                    SELECT id FROM ${AppDatabase.TBL_HISTORY} ORDER BY visited_at DESC LIMIT $MAX_HISTORY
                )
                """.trimIndent()
            )
        }
    }

    suspend fun getHistory(limit: Int = 100): List<HistoryItem> = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val list = ArrayList<HistoryItem>()
        db.rawQuery(
            "SELECT id, title, url, visited_at FROM ${AppDatabase.TBL_HISTORY} ORDER BY visited_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(HistoryItem(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        list
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete(AppDatabase.TBL_HISTORY, null, null)
    }

    suspend fun getReadingStats(): ReadingStats = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        fun countOf(table: String): Int = db.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val (minutesToday, minutesTotal) = ReadingStatsStore.read(appContext)
        ReadingStats(
            storyCount = countOf(AppDatabase.TBL_PROFILES),
            savedNameCount = countOf(AppDatabase.TBL_NAMES),
            bookmarkCount = countOf(AppDatabase.TBL_BOOKMARKS),
            offlineChapterCount = BatchChapterDownloader.totalSavedChapterCount(appContext),
            offlineBytes = BatchChapterDownloader.totalSavedBytes(appContext),
            minutesToday = minutesToday,
            minutesTotal = minutesTotal,
            polishCacheCount = countOf(AppDatabase.TBL_POLISH_CACHE)
        )
    }

    // ---- Story Profiles & Story Names ----

    suspend fun getAllStoryProfiles(): List<StoryProfile> = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val list = ArrayList<StoryProfile>()
        db.rawQuery(
            """
            SELECT p.id, p.title, p.url_prefix, p.last_url, p.updated_at, COUNT(n.id),
                   p.last_title, p.last_scroll_y, p.last_in_reader, p.source_urls
            FROM ${AppDatabase.TBL_PROFILES} p
            LEFT JOIN ${AppDatabase.TBL_NAMES} n ON n.story_id = p.id
            GROUP BY p.id
            ORDER BY p.updated_at DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    StoryProfile(
                        id = c.getLong(0),
                        title = c.getString(1),
                        urlPrefix = c.getString(2),
                        lastUrl = c.getString(3),
                        updatedAt = c.getLong(4),
                        nameCount = c.getInt(5),
                        lastTitle = c.getString(6) ?: "",
                        lastScrollY = c.getInt(7),
                        lastInReader = c.getInt(8) != 0,
                    sourceUrls = parseSourceUrlsJson(c.getString(9))
                    )
                )
            }
        }
        list
    }

    suspend fun getProfileById(storyId: Long): StoryProfile? = withContext(Dispatchers.IO) {
        if (storyId <= 0L) return@withContext null
        val db = helper.readableDatabase
        db.rawQuery(
            """
            SELECT p.id, p.title, p.url_prefix, p.last_url, p.updated_at, COUNT(n.id),
                   p.last_title, p.last_scroll_y, p.last_in_reader, p.source_urls
            FROM ${AppDatabase.TBL_PROFILES} p
            LEFT JOIN ${AppDatabase.TBL_NAMES} n ON n.story_id = p.id
            WHERE p.id = ?
            GROUP BY p.id
            LIMIT 1
            """.trimIndent(),
            arrayOf(storyId.toString())
        ).use { c ->
            if (!c.moveToFirst()) null
            else StoryProfile(
                id = c.getLong(0),
                title = c.getString(1),
                urlPrefix = c.getString(2),
                lastUrl = c.getString(3),
                updatedAt = c.getLong(4),
                nameCount = c.getInt(5),
                lastTitle = c.getString(6) ?: "",
                lastScrollY = c.getInt(7),
                lastInReader = c.getInt(8) != 0,
                    sourceUrls = parseSourceUrlsJson(c.getString(9))
            )
        }
    }

    /**
     * Finds the best matching StoryProfile for the given URL, resilient to:
     * - http vs https
     * - www. / m. / wap. mobile subdomain switches
     * - trailing-slash chapter URLs saved in older profiles
     * - TOC (/book/12345.htm) vs chapter (/txt/12345/67890) on the same host
     */
    suspend fun findMatchingProfile(url: String): StoryProfile? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val canonUrl = canonicalizeForMatch(url)
        val parsedUrl = parseHttpLikeUrl(url)
        val urlCanonHost = parsedUrl?.let { canonicalHost(it.host) } ?: ""
        val urlBookId = parsedUrl?.let { extractBookId(it) }

        val db = helper.readableDatabase
        var best: StoryProfile? = null
        var bestScore = -1

        db.rawQuery(
            """
            SELECT p.id, p.title, p.url_prefix, p.last_url, p.updated_at, COUNT(n.id),
                   p.last_title, p.last_scroll_y, p.last_in_reader, p.source_urls
            FROM ${AppDatabase.TBL_PROFILES} p
            LEFT JOIN ${AppDatabase.TBL_NAMES} n ON n.story_id = p.id
            GROUP BY p.id
            ORDER BY p.updated_at DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val prefix = c.getString(2)
                val lastUrl = c.getString(3)
                val nameCount = c.getInt(5)
                val canonPrefix = canonicalizeForMatch(prefix)
                val canonPrefixNoSlash = canonPrefix.removeSuffix("/")

                var score = -1
                if (canonUrl.startsWith(canonPrefix) || canonUrl == canonPrefixNoSlash) {
                    score = 10_000 + canonPrefix.length * 10
                } else {
                    // Legacy profile recovery: older app versions kept trailing-slash chapter paths
                    val derivedPrefix = canonicalizeForMatch(deriveUrlPrefix(prefix))
                    val derivedSlashIdx = derivedPrefix.indexOf('/')
                    val isRootOnly = derivedSlashIdx < 0 || derivedPrefix.substring(derivedSlashIdx) == "/"
                    if (!isRootOnly && derivedPrefix.isNotEmpty() && canonUrl.startsWith(derivedPrefix)) {
                        score = 5_000 + derivedPrefix.length * 10
                    } else if (urlCanonHost.isNotEmpty() && urlBookId != null) {
                        val parsedPref = parseHttpLikeUrl(prefix) ?: parseHttpLikeUrl(lastUrl)
                        val prefHost = parsedPref?.let { canonicalHost(it.host) } ?: ""
                        if (prefHost == urlCanonHost) {
                            val prefBookId = extractBookId(parsedPref!!)
                                ?: parseHttpLikeUrl(lastUrl)?.let { extractBookId(it) }
                            if (prefBookId == urlBookId) {
                                score = 2_000 + urlBookId.length * 10
                            }
                        }
                    }
                }

                if (score < 9_000) {
                    // Alternate sources of the same story (mirrors) keep the same profile/dictionary.
                    for (src in parseSourceUrlsJson(c.getString(9))) {
                        val canonSrc = canonicalizeForMatch(src).removeSuffix("/")
                        if (canonSrc.isNotEmpty() && canonUrl.startsWith(canonSrc)) {
                            score = maxOf(score, 9_000 + canonSrc.length * 10)
                            break
                        }
                    }
                }

                if (score > 0) {
                    if (nameCount > 0) score += 5
                    if (score > bestScore) {
                        bestScore = score
                        best = StoryProfile(
                            id = c.getLong(0),
                            title = c.getString(1),
                            urlPrefix = prefix,
                            lastUrl = lastUrl,
                            updatedAt = c.getLong(4),
                            nameCount = nameCount,
                            lastTitle = c.getString(6) ?: "",
                            lastScrollY = c.getInt(7),
                            lastInReader = c.getInt(8) != 0,
                    sourceUrls = parseSourceUrlsJson(c.getString(9))
                        )
                    }
                }
            }
        }
        best
    }

    suspend fun getOrCreateProfileForUrl(
        url: String,
        pageTitle: String,
        preferredBookTitle: String = ""
    ): StoryProfile =
        withContext(Dispatchers.IO) {
            val existing = findMatchingProfile(url)
            val fallbackHostTitle = friendlyTitleForUrl(url)
            val resolvedBookTitle = preferredBookTitle.trim().take(44).ifBlank {
                extractCleanBookTitle(url, pageTitle)
            }
            if (existing != null) {
                val shouldUpgradeTitle = resolvedBookTitle.isNotBlank() &&
                    resolvedBookTitle != fallbackHostTitle &&
                    !looksLikeChapterTitle(resolvedBookTitle) &&
                    (existing.title == fallbackHostTitle ||
                        looksLikeChapterTitle(existing.title) ||
                        existing.title.equals(canonicalHost(parseHttpLikeUrl(url)?.host ?: ""), ignoreCase = true) ||
                        existing.title.startsWith("http", ignoreCase = true))
                val nextTitle = if (shouldUpgradeTitle) resolvedBookTitle else existing.title
                val cv = ContentValues().apply {
                    put("last_url", url)
                    put("updated_at", System.currentTimeMillis())
                    if (shouldUpgradeTitle) put("title", nextTitle)
                    if (pageTitle.isNotBlank()) put("last_title", pageTitle.take(80))
                }
                helper.writableDatabase.update(
                    AppDatabase.TBL_PROFILES,
                    cv,
                    "id = ?",
                    arrayOf(existing.id.toString())
                )
                return@withContext existing.copy(
                    title = nextTitle,
                    lastUrl = url,
                    lastTitle = pageTitle.take(80).ifBlank { existing.lastTitle }
                )
            }

            val prefix = deriveUrlPrefix(url)
            val title = resolvedBookTitle.ifBlank { fallbackHostTitle }
            val now = System.currentTimeMillis()
            val id = helper.writableDatabase.insertWithOnConflict(
                AppDatabase.TBL_PROFILES,
                null,
                ContentValues().apply {
                    put("title", title)
                    put("url_prefix", prefix)
                    put("last_url", url)
                    put("updated_at", now)
                    put("last_title", pageTitle.take(80))
                    put("last_scroll_y", 0)
                    put("last_in_reader", 0)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
            if (id > 0) {
                StoryProfile(id, title, prefix, url, now, 0, pageTitle.take(80), 0, false)
            } else {
                findMatchingProfile(url) ?: StoryProfile(1, title, prefix, url, now, 0)
            }
        }

    suspend fun deleteProfile(storyId: Long) = withContext(Dispatchers.IO) {
        if (storyId <= 0L) return@withContext
        helper.writableDatabase.delete(
            AppDatabase.TBL_PROFILES,
            "id = ?",
            arrayOf(storyId.toString())
        )
        runCatching {
            File(appFilesDir, "offline_books/story_${storyId}.json").delete()
        }
    }

    suspend fun updateReadingProgress(
        storyId: Long,
        lastUrl: String,
        lastTitle: String,
        scrollY: Int,
        inReader: Boolean
    ) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            if (lastUrl.isNotBlank()) put("last_url", lastUrl)
            if (lastTitle.isNotBlank()) put("last_title", lastTitle.take(80))
            if (scrollY >= 0) put("last_scroll_y", scrollY)
            put("last_in_reader", if (inReader) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        helper.writableDatabase.update(
            AppDatabase.TBL_PROFILES,
            cv,
            "id = ?",
            arrayOf(storyId.toString())
        )
    }

    suspend fun updateProfileMeta(storyId: Long, title: String, urlPrefix: String) =
        withContext(Dispatchers.IO) {
            helper.writableDatabase.update(
                AppDatabase.TBL_PROFILES,
                ContentValues().apply {
                    put("title", title.trim())
                    put("url_prefix", urlPrefix.trim())
                    put("updated_at", System.currentTimeMillis())
                },
                "id = ?",
                arrayOf(storyId.toString())
            )
        }

    suspend fun setStorySources(storyId: Long, urls: List<String>) = withContext(Dispatchers.IO) {
        val clean = urls.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        helper.writableDatabase.update(
            AppDatabase.TBL_PROFILES,
            ContentValues().apply {
                put("source_urls", serializeSourceUrls(clean))
                put("updated_at", System.currentTimeMillis())
            },
            "id = ?",
            arrayOf(storyId.toString())
        )
    }

    /** Bulk-promotes every story-specific Name into the global overrides dictionary. */
    suspend fun promoteStoryNamesToGlobal(storyId: Long): Int = withContext(Dispatchers.IO) {
        val db = helper.writableDatabase
        var count = 0
        db.rawQuery(
            "SELECT COUNT(*) FROM ${AppDatabase.TBL_NAMES} WHERE story_id = ?",
            arrayOf(storyId.toString())
        ).use { c -> if (c.moveToFirst()) count = c.getInt(0) }
        if (count == 0) return@withContext 0
        val now = System.currentTimeMillis()
        db.execSQL(
            """
            INSERT OR REPLACE INTO ${AppDatabase.TBL_GLOBAL_OVERRIDES} (zh_key, vi_value, updated_at)
            SELECT zh_key, vi_value, ? FROM ${AppDatabase.TBL_NAMES} WHERE story_id = ?
            """.trimIndent(),
            arrayOf(now.toString(), storyId.toString())
        )
        count
    }

    suspend fun getStoryNames(storyId: Long): List<StoryNameEntry> = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val list = ArrayList<StoryNameEntry>()
        db.rawQuery(
            "SELECT id, story_id, zh_key, vi_value, updated_at FROM ${AppDatabase.TBL_NAMES} WHERE story_id = ? ORDER BY updated_at DESC",
            arrayOf(storyId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    StoryNameEntry(
                        id = c.getLong(0),
                        storyId = c.getLong(1),
                        zhKey = c.getString(2),
                        viValue = c.getString(3),
                        updatedAt = c.getLong(4)
                    )
                )
            }
        }
        list
    }

    suspend fun getStoryNamesMap(storyId: Long): Map<String, String> {
        val list = getStoryNames(storyId)
        val map = LinkedHashMap<String, String>(list.size)
        for (entry in list) {
            map[entry.zhKey] = entry.viValue
        }
        return map
    }

    suspend fun upsertStoryName(storyId: Long, zhKey: String, viValue: String) =
        withContext(Dispatchers.IO) {
            val cleanZh = zhKey.trim()
            val cleanVi = viValue.trim()
            if (cleanZh.isEmpty() || cleanVi.isEmpty()) return@withContext
            val now = System.currentTimeMillis()
            val db = helper.writableDatabase
            db.insertWithOnConflict(
                AppDatabase.TBL_NAMES,
                null,
                ContentValues().apply {
                    put("story_id", storyId)
                    put("zh_key", cleanZh)
                    put("vi_value", cleanVi)
                    put("updated_at", now)
                },
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
            )
            db.update(
                AppDatabase.TBL_PROFILES,
                ContentValues().apply { put("updated_at", now) },
                "id = ?",
                arrayOf(storyId.toString())
            )
        }

    suspend fun deleteStoryName(storyId: Long, zhKey: String) = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete(
            AppDatabase.TBL_NAMES,
            "story_id = ? AND zh_key = ?",
            arrayOf(storyId.toString(), zhKey)
        )
    }

    suspend fun upsertStoryNamesBatch(storyId: Long, pairs: List<Pair<String, String>>): Int =
        withContext(Dispatchers.IO) {
            if (pairs.isEmpty()) return@withContext 0
            val db = helper.writableDatabase
            val now = System.currentTimeMillis()
            var count = 0
            db.beginTransaction()
            try {
                for ((zhRaw, viRaw) in pairs) {
                    val zh = zhRaw.trim()
                    val vi = viRaw.trim()
                    if (zh.isEmpty() || vi.isEmpty()) continue
                    db.insertWithOnConflict(
                        AppDatabase.TBL_NAMES,
                        null,
                        ContentValues().apply {
                            put("story_id", storyId)
                            put("zh_key", zh)
                            put("vi_value", vi)
                            put("updated_at", now)
                        },
                        android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
                    )
                    count++
                }
                db.update(
                    AppDatabase.TBL_PROFILES,
                    ContentValues().apply { put("updated_at", now) },
                    "id = ?",
                    arrayOf(storyId.toString())
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            count
        }

    // ---- Global Overrides (apply to every story underneath StoryNames) ----

    suspend fun getGlobalOverrides(): List<GlobalOverrideEntry> = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val list = ArrayList<GlobalOverrideEntry>()
        db.rawQuery(
            "SELECT id, zh_key, vi_value, updated_at FROM ${AppDatabase.TBL_GLOBAL_OVERRIDES} ORDER BY updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    GlobalOverrideEntry(
                        id = c.getLong(0),
                        zhKey = c.getString(1),
                        viValue = c.getString(2),
                        updatedAt = c.getLong(3)
                    )
                )
            }
        }
        list
    }

    suspend fun getGlobalOverridesMap(): Map<String, String> {
        val list = getGlobalOverrides()
        val map = LinkedHashMap<String, String>(list.size)
        for (e in list) map[e.zhKey] = e.viValue
        return map
    }

    suspend fun upsertGlobalOverride(zhKey: String, viValue: String) = withContext(Dispatchers.IO) {
        val cleanZh = zhKey.trim()
        val cleanVi = viValue.trim()
        if (cleanZh.isEmpty() || cleanVi.isEmpty()) return@withContext
        helper.writableDatabase.insertWithOnConflict(
            AppDatabase.TBL_GLOBAL_OVERRIDES,
            null,
            ContentValues().apply {
                put("zh_key", cleanZh)
                put("vi_value", cleanVi)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    suspend fun deleteGlobalOverride(zhKey: String) = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete(
            AppDatabase.TBL_GLOBAL_OVERRIDES,
            "zh_key = ?",
            arrayOf(zhKey)
        )
    }

    // ---- AI Polish Cache (capped at 200 chapters) ----

    suspend fun getCachedPolish(cacheKey: String): CachedPolish? = withContext(Dispatchers.IO) {
        helper.readableDatabase.rawQuery(
            "SELECT cache_key, polished_json, bindings_count, created_at FROM ${AppDatabase.TBL_POLISH_CACHE} WHERE cache_key = ? LIMIT 1",
            arrayOf(cacheKey)
        ).use { c ->
            if (!c.moveToFirst()) return@use null
            val rawJson = c.getString(1) ?: return@use null
            val list = ArrayList<String>()
            try {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) list.add(arr.optString(i, ""))
            } catch (_: Throwable) {
                return@use null
            }
            CachedPolish(
                cacheKey = c.getString(0),
                paragraphs = list,
                bindingsCount = c.getInt(2),
                createdAt = c.getLong(3)
            )
        }
    }

    suspend fun putCachedPolish(cacheKey: String, paragraphs: List<String>, bindingsCount: Int) =
        withContext(Dispatchers.IO) {
            if (cacheKey.isBlank() || paragraphs.isEmpty()) return@withContext
            val db = helper.writableDatabase
            db.insertWithOnConflict(
                AppDatabase.TBL_POLISH_CACHE,
                null,
                ContentValues().apply {
                    put("cache_key", cacheKey)
                    put("polished_json", JSONArray(paragraphs).toString())
                    put("bindings_count", bindingsCount)
                    put("created_at", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            db.execSQL(
                """
                DELETE FROM ${AppDatabase.TBL_POLISH_CACHE}
                WHERE cache_key NOT IN (
                    SELECT cache_key FROM ${AppDatabase.TBL_POLISH_CACHE}
                    ORDER BY created_at DESC LIMIT $MAX_POLISH_CACHE
                )
                """.trimIndent()
            )
        }

    // ---- Full JSON Backup & Restore ----

    suspend fun exportFullBackupJson(): String = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val root = JSONObject().apply {
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
        }

        val profilesArr = JSONArray()
        val profilePrefixById = HashMap<Long, String>()
        db.rawQuery(
            "SELECT id, title, url_prefix, last_url, updated_at, last_title, last_scroll_y, last_in_reader, source_urls FROM ${AppDatabase.TBL_PROFILES} ORDER BY updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val prefix = c.getString(2)
                profilePrefixById[id] = prefix
                profilesArr.put(
                    JSONObject().apply {
                        put("title", c.getString(1))
                        put("urlPrefix", prefix)
                        put("lastUrl", c.getString(3))
                        put("updatedAt", c.getLong(4))
                        put("lastTitle", c.getString(5) ?: "")
                        put("lastScrollY", c.getInt(6))
                        put("lastInReader", c.getInt(7) != 0)
                        put("sourceUrls", JSONArray(parseSourceUrlsJson(c.getString(8))))
                    }
                )
            }
        }
        root.put("story_profiles", profilesArr)

        val namesArr = JSONArray()
        db.rawQuery(
            "SELECT story_id, zh_key, vi_value, updated_at FROM ${AppDatabase.TBL_NAMES}",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val prefix = profilePrefixById[c.getLong(0)] ?: continue
                namesArr.put(
                    JSONObject().apply {
                        put("urlPrefix", prefix)
                        put("zhKey", c.getString(1))
                        put("viValue", c.getString(2))
                        put("updatedAt", c.getLong(3))
                    }
                )
            }
        }
        root.put("story_names", namesArr)

        val overridesArr = JSONArray()
        db.rawQuery(
            "SELECT zh_key, vi_value, updated_at FROM ${AppDatabase.TBL_GLOBAL_OVERRIDES}",
            null
        ).use { c ->
            while (c.moveToNext()) {
                overridesArr.put(
                    JSONObject().apply {
                        put("zhKey", c.getString(0))
                        put("viValue", c.getString(1))
                        put("updatedAt", c.getLong(2))
                    }
                )
            }
        }
        root.put("global_overrides", overridesArr)

        val bookmarksArr = JSONArray()
        db.rawQuery(
            "SELECT title, url, created_at FROM ${AppDatabase.TBL_BOOKMARKS} ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                bookmarksArr.put(
                    JSONObject().apply {
                        put("title", c.getString(0))
                        put("url", c.getString(1))
                        put("createdAt", c.getLong(2))
                    }
                )
            }
        }
        root.put("bookmarks", bookmarksArr)
        root.toString(2)
    }

    suspend fun importFullBackupJson(rawJson: String): BackupImportResult = withContext(Dispatchers.IO) {
        val root = JSONObject(rawJson)
        val db = helper.writableDatabase
        var pCount = 0
        var nCount = 0
        var oCount = 0
        var bCount = 0
        val now = System.currentTimeMillis()

        db.beginTransaction()
        try {
            val prefixToId = HashMap<String, Long>()
            val profilesArr = root.optJSONArray("story_profiles") ?: JSONArray()
            for (i in 0 until profilesArr.length()) {
                val obj = profilesArr.optJSONObject(i) ?: continue
                val prefix = obj.optString("urlPrefix", "").trim()
                if (prefix.isEmpty()) continue
                val title = obj.optString("title", "").ifBlank { friendlyTitleForUrl(prefix) }
                val lastUrl = obj.optString("lastUrl", prefix).ifBlank { prefix }
                val existingId = db.rawQuery(
                    "SELECT id FROM ${AppDatabase.TBL_PROFILES} WHERE url_prefix = ? LIMIT 1",
                    arrayOf(prefix)
                ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
                val cv = ContentValues().apply {
                    put("title", title)
                    put("url_prefix", prefix)
                    put("last_url", lastUrl)
                    put("updated_at", obj.optLong("updatedAt", now))
                    put("last_title", obj.optString("lastTitle", ""))
                    put("last_scroll_y", obj.optInt("lastScrollY", 0))
                    put("last_in_reader", if (obj.optBoolean("lastInReader", false)) 1 else 0)
                    val srcArr = obj.optJSONArray("sourceUrls")
                    put(
                        "source_urls",
                        serializeSourceUrls(
                            if (srcArr == null) emptyList()
                            else List(srcArr.length()) { srcArr.optString(it) }
                        )
                    )
                }
                val id = if (existingId > 0) {
                    db.update(AppDatabase.TBL_PROFILES, cv, "id = ?", arrayOf(existingId.toString()))
                    existingId
                } else {
                    db.insertWithOnConflict(AppDatabase.TBL_PROFILES, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
                }
                if (id > 0) {
                    prefixToId[prefix] = id
                    pCount++
                }
            }

            // Refresh existing prefix -> id map in case story_names references existing profiles
            db.rawQuery("SELECT id, url_prefix FROM ${AppDatabase.TBL_PROFILES}", null).use { c ->
                while (c.moveToNext()) {
                    prefixToId[c.getString(1)] = c.getLong(0)
                }
            }

            val namesArr = root.optJSONArray("story_names") ?: JSONArray()
            for (i in 0 until namesArr.length()) {
                val obj = namesArr.optJSONObject(i) ?: continue
                val prefix = obj.optString("urlPrefix", "").trim()
                val storyId = prefixToId[prefix] ?: continue
                val zh = obj.optString("zhKey", "").trim()
                val vi = obj.optString("viValue", "").trim()
                if (zh.isEmpty() || vi.isEmpty()) continue
                db.insertWithOnConflict(
                    AppDatabase.TBL_NAMES,
                    null,
                    ContentValues().apply {
                        put("story_id", storyId)
                        put("zh_key", zh)
                        put("vi_value", vi)
                        put("updated_at", obj.optLong("updatedAt", now))
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                nCount++
            }

            val overridesArr = root.optJSONArray("global_overrides") ?: JSONArray()
            for (i in 0 until overridesArr.length()) {
                val obj = overridesArr.optJSONObject(i) ?: continue
                val zh = obj.optString("zhKey", "").trim()
                val vi = obj.optString("viValue", "").trim()
                if (zh.isEmpty() || vi.isEmpty()) continue
                db.insertWithOnConflict(
                    AppDatabase.TBL_GLOBAL_OVERRIDES,
                    null,
                    ContentValues().apply {
                        put("zh_key", zh)
                        put("vi_value", vi)
                        put("updated_at", obj.optLong("updatedAt", now))
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                oCount++
            }

            val bookmarksArr = root.optJSONArray("bookmarks") ?: JSONArray()
            for (i in 0 until bookmarksArr.length()) {
                val obj = bookmarksArr.optJSONObject(i) ?: continue
                val url = obj.optString("url", "").trim()
                if (url.isEmpty()) continue
                val title = obj.optString("title", "").ifBlank { friendlyTitleForUrl(url) }
                db.insertWithOnConflict(
                    AppDatabase.TBL_BOOKMARKS,
                    null,
                    ContentValues().apply {
                        put("title", title)
                        put("url", url)
                        put("created_at", obj.optLong("createdAt", now))
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                bCount++
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        BackupImportResult(pCount, nCount, oCount, bCount)
    }
}
