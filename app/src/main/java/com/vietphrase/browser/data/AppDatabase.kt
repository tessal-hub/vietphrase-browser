package com.vietphrase.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class AppDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "vietphrase_browser.db"
        const val DB_VERSION = 4

        const val TBL_BOOKMARKS = "bookmarks"
        const val TBL_HISTORY = "history"
        const val TBL_PROFILES = "story_profiles"
        const val TBL_NAMES = "story_names"
        const val TBL_GLOBAL_OVERRIDES = "global_overrides"
        const val TBL_POLISH_CACHE = "ai_polish_cache"

        const val DEMO_PREFIX = "https://appassets.androidplatform.net/assets/"
        const val DEMO_URL = "https://appassets.androidplatform.net/assets/demo_chapter.html"
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TBL_BOOKMARKS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL UNIQUE,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TBL_HISTORY (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                visited_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_history_visited_at ON $TBL_HISTORY(visited_at DESC)")

        db.execSQL(
            """
            CREATE TABLE $TBL_PROFILES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url_prefix TEXT NOT NULL UNIQUE,
                last_url TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                last_title TEXT NOT NULL DEFAULT '',
                last_scroll_y INTEGER NOT NULL DEFAULT 0,
                last_in_reader INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TBL_NAMES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                story_id INTEGER NOT NULL,
                zh_key TEXT NOT NULL,
                vi_value TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                UNIQUE(story_id, zh_key),
                FOREIGN KEY(story_id) REFERENCES $TBL_PROFILES(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_story_names_story_id ON $TBL_NAMES(story_id)")

        createV2Tables(db)

        // Seed demo story profile and starter names
        val now = System.currentTimeMillis()
        val storyId = db.insert(
            TBL_PROFILES,
            null,
            ContentValues().apply {
                put("title", "Demo · Lâm Động")
                put("url_prefix", DEMO_PREFIX)
                put("last_url", DEMO_URL)
                put("updated_at", now)
                put("last_title", "Chương 12: Cổ Động")
                put("last_scroll_y", 0)
                put("last_in_reader", 0)
            }
        )
        if (storyId > 0) {
            seedName(db, storyId, "林动", "Lâm Động", now)
            seedName(db, storyId, "绫清竹", "Lăng Thanh Trúc", now)
        }
        seedGlobalOverrides(db, now)
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_GLOBAL_OVERRIDES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                zh_key TEXT NOT NULL UNIQUE,
                vi_value TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_POLISH_CACHE (
                cache_key TEXT PRIMARY KEY,
                polished_json TEXT NOT NULL,
                bindings_count INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_polish_cache_created_at ON $TBL_POLISH_CACHE(created_at DESC)")
    }

    private fun seedGlobalOverrides(db: SQLiteDatabase, ts: Long) {
        val count = db.rawQuery("SELECT COUNT(*) FROM $TBL_GLOBAL_OVERRIDES", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
        if (count == 0L) {
            insertOverride(db, "强大", "cường đại", ts)
            insertOverride(db, "风声", "tiếng gió", ts)
        }
    }

    private fun insertOverride(db: SQLiteDatabase, zh: String, vi: String, ts: Long) {
        db.insertWithOnConflict(
            TBL_GLOBAL_OVERRIDES,
            null,
            ContentValues().apply {
                put("zh_key", zh)
                put("vi_value", vi)
                put("updated_at", ts)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    private fun seedName(db: SQLiteDatabase, storyId: Long, zh: String, vi: String, ts: Long) {
        db.insert(
            TBL_NAMES,
            null,
            ContentValues().apply {
                put("story_id", storyId)
                put("zh_key", zh)
                put("vi_value", vi)
                put("updated_at", ts)
            }
        )
    }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, alterSql: String) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            var found = false
            while (c.moveToNext()) {
                if (c.getString(1) == column) {
                    found = true
                    break
                }
            }
            found
        }
        if (!exists) {
            db.execSQL(alterSql)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            ensureColumn(
                db, TBL_PROFILES, "last_title",
                "ALTER TABLE $TBL_PROFILES ADD COLUMN last_title TEXT NOT NULL DEFAULT ''"
            )
            ensureColumn(
                db, TBL_PROFILES, "last_scroll_y",
                "ALTER TABLE $TBL_PROFILES ADD COLUMN last_scroll_y INTEGER NOT NULL DEFAULT 0"
            )
            ensureColumn(
                db, TBL_PROFILES, "last_in_reader",
                "ALTER TABLE $TBL_PROFILES ADD COLUMN last_in_reader INTEGER NOT NULL DEFAULT 0"
            )
            createV2Tables(db)
            seedGlobalOverrides(db, System.currentTimeMillis())
        }
        if (oldVersion < 3) {
            db.delete(TBL_GLOBAL_OVERRIDES, "zh_key = ?", arrayOf("强大的"))
            insertOverride(db, "强大", "cường đại", System.currentTimeMillis())
        }
        if (oldVersion < 4) {
            ensureColumn(
                db, TBL_PROFILES, "source_urls",
                "ALTER TABLE $TBL_PROFILES ADD COLUMN source_urls TEXT NOT NULL DEFAULT ''"
            )
        }
    }
}
