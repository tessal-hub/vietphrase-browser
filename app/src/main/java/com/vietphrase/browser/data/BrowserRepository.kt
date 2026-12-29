package com.vietphrase.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class BrowserRepository(context: Context) {
    private val helper = AppDatabase(context)

    companion object {
        private const val MAX_HISTORY = 500
        private const val MAX_POLISH_CACHE = 200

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

        /**
         * Derives a stable story URL prefix by dropping query/fragment and
         * the trailing chapter file segment when present.
         * e.g. https://m.biquge.com/book/12345/chap1.html -> https://m.biquge.com/book/12345/
         */
        fun deriveUrlPrefix(rawUrl: String): String {
            val uri = try {
                Uri.parse(rawUrl)
            } catch (_: Throwable) {
                return rawUrl
            }
            val scheme = uri.scheme ?: return rawUrl
            val authority = uri.authority ?: return rawUrl
            val path = uri.encodedPath ?: "/"
            val trimmed = when {
                path.isEmpty() || path == "/" -> "/"
                path.endsWith("/") -> path
                else -> {
                    val lastSlash = path.lastIndexOf('/')
                    if (lastSlash >= 0) path.substring(0, lastSlash + 1) else "/"
                }
            }
            return "$scheme://$authority$trimmed"
        }

        fun friendlyTitleForUrl(url: String): String {
            val uri = try {
                Uri.parse(url)
            } catch (_: Throwable) {
                return url
            }
            val host = uri.host ?: return url
            return if (host == "appassets.androidplatform.net") {
                "Demo · Lâm Động"
            } else {
                host.removePrefix("www.").removePrefix("m.")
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

    // ---- Story Profiles & Story Names ----

    suspend fun getAllStoryProfiles(): List<StoryProfile> = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val list = ArrayList<StoryProfile>()
        db.rawQuery(
            """
            SELECT p.id, p.title, p.url_prefix, p.last_url, p.updated_at, COUNT(n.id),
                   p.last_title, p.last_scroll_y, p.last_in_reader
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
                        lastInReader = c.getInt(8) != 0
                    )
                )
            }
        }
        list
    }

    /** Finds the matching StoryProfile with the longest url_prefix for the given URL. */
    suspend fun findMatchingProfile(url: String): StoryProfile? = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        var best: StoryProfile? = null
        db.rawQuery(
            """
            SELECT p.id, p.title, p.url_prefix, p.last_url, p.updated_at, COUNT(n.id),
                   p.last_title, p.last_scroll_y, p.last_in_reader
            FROM ${AppDatabase.TBL_PROFILES} p
            LEFT JOIN ${AppDatabase.TBL_NAMES} n ON n.story_id = p.id
            GROUP BY p.id
            ORDER BY LENGTH(p.url_prefix) DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val prefix = c.getString(2)
                if (url.startsWith(prefix)) {
                    best = StoryProfile(
                        id = c.getLong(0),
                        title = c.getString(1),
                        urlPrefix = prefix,
                        lastUrl = c.getString(3),
                        updatedAt = c.getLong(4),
                        nameCount = c.getInt(5),
                        lastTitle = c.getString(6) ?: "",
                        lastScrollY = c.getInt(7),
                        lastInReader = c.getInt(8) != 0
                    )
                    break
                }
            }
        }
        best
    }

    suspend fun getOrCreateProfileForUrl(url: String, pageTitle: String): StoryProfile =
        withContext(Dispatchers.IO) {
            val existing = findMatchingProfile(url)
            if (existing != null) {
                val cv = ContentValues().apply {
                    put("last_url", url)
                    put("updated_at", System.currentTimeMillis())
                    if (pageTitle.isNotBlank()) put("last_title", pageTitle.take(80))
                }
                helper.writableDatabase.update(
                    AppDatabase.TBL_PROFILES,
                    cv,
                    "id = ?",
                    arrayOf(existing.id.toString())
                )
                return@withContext existing.copy(
                    lastUrl = url,
                    lastTitle = pageTitle.take(80).ifBlank { existing.lastTitle }
                )
            }

            val prefix = deriveUrlPrefix(url)
            val title = pageTitle.take(40).ifBlank { friendlyTitleForUrl(url) }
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
            put("last_scroll_y", scrollY.coerceAtLeast(0))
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
            "SELECT id, title, url_prefix, last_url, updated_at, last_title, last_scroll_y, last_in_reader FROM ${AppDatabase.TBL_PROFILES} ORDER BY updated_at DESC",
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
                db.insertWithOnConflict(
                    AppDatabase.TBL_PROFILES,
                    null,
                    ContentValues().apply {
                        put("title", title)
                        put("url_prefix", prefix)
                        put("last_url", lastUrl)
                        put("updated_at", obj.optLong("updatedAt", now))
                        put("last_title", obj.optString("lastTitle", ""))
                        put("last_scroll_y", obj.optInt("lastScrollY", 0))
                        put("last_in_reader", if (obj.optBoolean("lastInReader", false)) 1 else 0)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                val id = db.rawQuery(
                    "SELECT id FROM ${AppDatabase.TBL_PROFILES} WHERE url_prefix = ? LIMIT 1",
                    arrayOf(prefix)
                ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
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
