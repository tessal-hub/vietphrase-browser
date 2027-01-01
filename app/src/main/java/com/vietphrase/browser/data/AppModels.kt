package com.vietphrase.browser.data

data class BookmarkItem(
    val id: Long,
    val title: String,
    val url: String,
    val createdAt: Long
)

data class HistoryItem(
    val id: Long,
    val title: String,
    val url: String,
    val visitedAt: Long
)

data class StoryProfile(
    val id: Long,
    val title: String,
    val urlPrefix: String,
    val lastUrl: String,
    val updatedAt: Long,
    val nameCount: Int = 0,
    val lastTitle: String = "",
    val lastScrollY: Int = 0,
    val lastInReader: Boolean = false,
    val sourceUrls: List<String> = emptyList()
)

data class StoryNameEntry(
    val id: Long,
    val storyId: Long,
    val zhKey: String,
    val viValue: String,
    val updatedAt: Long
)

data class GlobalOverrideEntry(
    val id: Long,
    val zhKey: String,
    val viValue: String,
    val updatedAt: Long
)

data class CachedPolish(
    val cacheKey: String,
    val paragraphs: List<String>,
    val bindingsCount: Int,
    val createdAt: Long
)

data class BackupImportResult(
    val profiles: Int,
    val names: Int,
    val overrides: Int,
    val bookmarks: Int
)

data class ReadingStats(
    val storyCount: Int = 0,
    val savedNameCount: Int = 0,
    val bookmarkCount: Int = 0,
    val offlineChapterCount: Int = 0,
    val offlineBytes: Long = 0L,
    val minutesToday: Int = 0,
    val minutesTotal: Int = 0,
    val polishCacheCount: Int = 0
)
