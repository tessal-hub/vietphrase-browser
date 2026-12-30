package com.vietphrase.browser.browser

import android.content.Context
import android.os.Build
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.util.Locale
import java.util.regex.Pattern

data class PreloadedChapterRaw(
    val url: String,
    val titleOrig: String,
    val origParagraphs: List<String>,
    val prevUrl: String,
    val nextUrl: String
)

data class TocChapter(
    val title: String,
    val url: String
)

object ChapterPreloader {
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val SCRIPT_STYLE_REGEX = Pattern.compile(
        "<(script|style|noscript|svg|head)[^>]*>.*?</\\1>",
        Pattern.CASE_INSENSITIVE or Pattern.DOTALL
    )
    private val H1_REGEX = Pattern.compile("<h1[^>]*>(.*?)</h1>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
    private val TITLE_REGEX = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
    private val LINK_REGEX = Pattern.compile(
        "<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
        Pattern.CASE_INSENSITIVE or Pattern.DOTALL
    )
    private val HEAD_LINK_REL_REGEX = Pattern.compile(
        "<link\\b[^>]*rel\\s*=\\s*[\"'](prev|next)[\"'][^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>|" +
            "<link\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*rel\\s*=\\s*[\"'](prev|next)[\"'][^>]*>",
        Pattern.CASE_INSENSITIVE
    )
    private val QIDIAN_CHAPTER_URL_REGEX = Pattern.compile(
        "^(https?://[^/]*qidian\\.com)/chapter/(\\d+)/(\\d+)",
        Pattern.CASE_INSENSITIVE
    )
    private val QIDIAN_CHAPTER_INFO_REGEX = Pattern.compile(
        "\"chapterInfo\"\\s*:\\s*\\{[\\s\\S]{0,1200}"
    )
    private val JSON_PREV_REGEX = Pattern.compile("\"prev\"\\s*:\\s*(\\d+)")
    private val JSON_NEXT_REGEX = Pattern.compile("\"next\"\\s*:\\s*(\\d+)")
    private val BLOCK_SPLIT_REGEX = Pattern.compile(
        "(?:<br\\s*/?>|</?(?:p|div|h2|h3|li|tr)[^>]*>)",
        Pattern.CASE_INSENSITIVE
    )
    private val TAG_REGEX = Pattern.compile("<[^>]+>")
    private val META_CHARSET_REGEX = Pattern.compile(
        "charset\\s*=\\s*[\"']?([a-zA-Z0-9_\\-]+)",
        Pattern.CASE_INSENSITIVE
    )

    private val CHAPTER_TITLE_REGEX = Regex("第[零〇一二两三四五六七八九十百千万0-9]+\\s*[章节回节卷集话]")
    private val TOC_LABELS = listOf("目录", "章节目录", "全部章节", "章节列表", "小说目录")

    /**
     * Best-effort chapter list: reuse links on the chapter page itself, or
     * follow a 目录-style link to the book TOC page. shortcut: generic
     * 第X章/href heuristics, no per-site parsing beyond an optional
     * tocSelector scope token; add a site-specific pattern when a site breaks.
     */
    suspend fun fetchToc(
        context: Context,
        pageUrl: String,
        rule: SiteRule? = null
    ): List<TocChapter> = withContext(Dispatchers.IO) {
        runCatching {
            val firstHtml = fetchPageHtml(context, pageUrl) ?: return@runCatching emptyList()
            val fromPage = extractTocChapters(firstHtml, pageUrl, rule?.tocSelector ?: "")
            if (fromPage.size >= 3) return@runCatching fromPage
            val tocUrl = findTocPageUrl(firstHtml, pageUrl) ?: return@runCatching fromPage
            val tocHtml = fetchPageHtml(context, tocUrl) ?: return@runCatching fromPage
            val fromToc = extractTocChapters(tocHtml, tocUrl, rule?.tocSelector ?: "")
            if (fromToc.size >= 3) fromToc else fromPage
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchPageHtml(context: Context, urlStr: String): String? {
        if (urlStr.isBlank() || urlStr.startsWith("javascript:")) return null
        return runCatching {
            if (urlStr.startsWith("https://appassets.androidplatform.net/assets/")) {
                val assetPath = urlStr.removePrefix("https://appassets.androidplatform.net/assets/")
                    .substringBefore('#').substringBefore('?')
                context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                fetchHtmlWithCharset(urlStr)
            }
        }.getOrNull()
    }

    internal fun extractTocChapters(
        rawHtml: String,
        baseUrl: String,
        tocSelector: String = "",
        clean: (String) -> String = { cleanText(it) }
    ): List<TocChapter> {
        val scopeHtml = scopeToSelector(rawHtml, tocSelector)
        val out = ArrayList<TocChapter>()
        val seen = HashSet<String>()
        val m = LINK_REGEX.matcher(scopeHtml)
        while (m.find()) {
            val rawHref = (m.group(1) ?: "").trim()
            if (rawHref.isEmpty() || rawHref.startsWith("javascript:") || rawHref.startsWith("#")) continue
            val label = clean(m.group(2) ?: "")
            if (label.length < 2) continue
            val resolved = resolveUrl(baseUrl, rawHref)
            val hrefLooksChapter = resolved.contains("/chapter", ignoreCase = true) ||
                resolved.contains("chapter", ignoreCase = true)
            if (!CHAPTER_TITLE_REGEX.containsMatchIn(label) && !hrefLooksChapter) continue
            if (TOC_LABELS.any { label.contains(it) }) continue
            if (seen.add(resolved)) {
                out.add(TocChapter(title = label, url = resolved))
            }
            if (out.size >= 2000) break
        }
        return out
    }

    private fun scopeToSelector(html: String, tocSelector: String): String {
        if (tocSelector.isBlank()) return html
        // Supports simple ".class-name" / "#id-name" scopes: slice from first token hit.
        val token = tocSelector.trim().trimStart('.', '#').substringBefore(' ').substringBefore('>')
        if (token.length < 3) return html
        val idx = html.indexOf(token)
        return if (idx >= 0) html.substring(idx) else html
    }

    private fun findTocPageUrl(rawHtml: String, baseUrl: String): String? {
        val m = LINK_REGEX.matcher(rawHtml)
        while (m.find()) {
            val rawHref = (m.group(1) ?: "").trim()
            if (rawHref.isEmpty() || rawHref.startsWith("javascript:")) continue
            val label = cleanText(m.group(2) ?: "")
            if (TOC_LABELS.any { label.contains(it) }) {
                return resolveUrl(baseUrl, rawHref)
            }
        }
        return null
    }

    suspend fun fetchAndExtract(context: Context, urlStr: String): PreloadedChapterRaw? =
        withContext(Dispatchers.IO) {
            if (urlStr.isBlank() || urlStr.startsWith("javascript:")) return@withContext null
            try {
                val html = if (urlStr.startsWith("https://appassets.androidplatform.net/assets/")) {
                    val assetPath = urlStr.removePrefix("https://appassets.androidplatform.net/assets/")
                        .substringBefore('#')
                        .substringBefore('?')
                    context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    fetchHtmlWithCharset(urlStr) ?: return@withContext null
                }
                extractFromHtml(html, urlStr)
            } catch (_: Throwable) {
                null
            }
        }

    private fun fetchHtmlWithCharset(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) return null
            val contentType = conn.contentType ?: ""
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (total < 1_500_000) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toByteArray()
            }
            val charsetName = detectCharset(contentType, bytes)
            val charset = try {
                Charset.forName(charsetName)
            } catch (_: Throwable) {
                Charsets.UTF_8
            }
            String(bytes, charset)
        } finally {
            conn.disconnect()
        }
    }

    private fun detectCharset(contentType: String, bytes: ByteArray): String {
        val headerMatcher = META_CHARSET_REGEX.matcher(contentType)
        if (headerMatcher.find()) {
            return normalizeCharsetName(headerMatcher.group(1) ?: "UTF-8")
        }
        val headLen = bytes.size.coerceAtMost(2048)
        val head = String(bytes, 0, headLen, Charsets.ISO_8859_1)
        val metaMatcher = META_CHARSET_REGEX.matcher(head)
        if (metaMatcher.find()) {
            return normalizeCharsetName(metaMatcher.group(1) ?: "UTF-8")
        }
        return "UTF-8"
    }

    private fun normalizeCharsetName(raw: String): String {
        val low = raw.trim().lowercase(Locale.ROOT)
        return when {
            low.contains("gbk") || low.contains("gb2312") || low.contains("gb18030") -> "GB18030"
            low.contains("big5") -> "Big5"
            else -> raw.trim()
        }
    }

    private fun extractFromHtml(rawHtml: String, pageUrl: String): PreloadedChapterRaw? {
        // Extract title before stripping <head>
        var titleOrig = ""
        val h1m = H1_REGEX.matcher(rawHtml)
        if (h1m.find()) {
            titleOrig = cleanText(h1m.group(1) ?: "")
        }
        if (titleOrig.isBlank()) {
            val tm = TITLE_REGEX.matcher(rawHtml)
            if (tm.find()) titleOrig = cleanText(tm.group(1) ?: "")
        }

        // Extract prev/next links before stripping containers
        var prevUrl = ""
        var nextUrl = ""
        val hlm = HEAD_LINK_REL_REGEX.matcher(rawHtml)
        while (hlm.find()) {
            val rel = (hlm.group(1) ?: hlm.group(4) ?: "").lowercase(Locale.ROOT)
            val href = (hlm.group(2) ?: hlm.group(3) ?: "").trim()
            if (href.isNotEmpty() && !href.startsWith("javascript:")) {
                if (rel == "prev" && prevUrl.isEmpty()) prevUrl = resolveUrl(pageUrl, href)
                if (rel == "next" && nextUrl.isEmpty()) nextUrl = resolveUrl(pageUrl, href)
            }
        }
        val lm = LINK_REGEX.matcher(rawHtml)
        while (lm.find()) {
            val rawHref = (lm.group(1) ?: "").trim()
            val label = cleanText(lm.group(2) ?: "").lowercase(Locale.ROOT)
            if (rawHref.isEmpty() || rawHref.startsWith("javascript:")) continue
            val resolved = resolveUrl(pageUrl, rawHref)
            if (prevUrl.isEmpty() && (
                    label.contains("上一章") || label.contains("上一页") || label.contains("前章") ||
                        label.contains("上一节") || label.contains("上一回") ||
                        label.contains("chương trước") || label == "prev"
                    )
            ) {
                prevUrl = resolved
            }
            if (nextUrl.isEmpty() && (
                    label.contains("下一章") || label.contains("下一页") || label.contains("下章") ||
                        label.contains("下一节") || label.contains("下一回") ||
                        label.contains("chương sau") || label == "next"
                    )
            ) {
                nextUrl = resolved
            }
        }

        // Qidian mobile omits 上一章 from DOM; parse prev/next chapter IDs from SSR chapterInfo JSON
        if (prevUrl.isEmpty() || nextUrl.isEmpty()) {
            val qm = QIDIAN_CHAPTER_URL_REGEX.matcher(pageUrl)
            if (qm.find()) {
                val origin = qm.group(1) ?: ""
                val bookId = qm.group(2) ?: ""
                val infoM = QIDIAN_CHAPTER_INFO_REGEX.matcher(rawHtml)
                val blob = if (infoM.find()) infoM.group(0) ?: "" else rawHtml
                if (prevUrl.isEmpty()) {
                    val pm = JSON_PREV_REGEX.matcher(blob)
                    if (pm.find()) {
                        val prevId = pm.group(1)?.toLongOrNull() ?: 0L
                        if (prevId > 0L) prevUrl = "$origin/chapter/$bookId/$prevId/"
                    }
                }
                if (nextUrl.isEmpty()) {
                    val nm = JSON_NEXT_REGEX.matcher(blob)
                    if (nm.find()) {
                        val nextId = nm.group(1)?.toLongOrNull() ?: 0L
                        if (nextId > 0L) nextUrl = "$origin/chapter/$bookId/$nextId/"
                    }
                }
            }
        }

        val cleaned = SCRIPT_STYLE_REGEX.matcher(rawHtml).replaceAll(" ")
        val contentHtml = extractContentRegion(cleaned)
        val rawBlocks = BLOCK_SPLIT_REGEX.split(contentHtml)
        val paragraphs = ArrayList<String>(rawBlocks.size)
        for (b in rawBlocks) {
            val txt = cleanText(b)
            if (txt.length >= 2) {
                paragraphs.add(txt)
            }
        }
        if (paragraphs.isEmpty()) return null
        return PreloadedChapterRaw(
            url = pageUrl,
            titleOrig = titleOrig,
            origParagraphs = paragraphs,
            prevUrl = prevUrl,
            nextUrl = nextUrl
        )
    }

    private fun extractContentRegion(html: String): String {
        val candidates = listOf(
            Pattern.compile("<(?:div|article|main|section)[^>]*(?:id|class)\\s*=\\s*[\"'][^\"']*(?:chaptercontent|read-content|chapter-content|content-body|nr_content|chapter_content)[^\"']*[\"'][^>]*>(.*)", Pattern.CASE_INSENSITIVE or Pattern.DOTALL),
            Pattern.compile("<article[^>]*>(.*?)</article>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL),
            Pattern.compile("<main[^>]*>(.*?)</main>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL),
            Pattern.compile("<div[^>]*id\\s*=\\s*[\"']content[\"'][^>]*>(.*)", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
        )
        for (p in candidates) {
            val m = p.matcher(html)
            if (m.find()) {
                val slice = m.group(1) ?: ""
                if (slice.length > 80) return slice
            }
        }
        return html
    }

    private fun cleanText(fragment: String): String {
        val noTags = TAG_REGEX.matcher(fragment).replaceAll("")
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(noTags, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(noTags).toString()
        }
        return decoded.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    }

    private fun resolveUrl(baseUrl: String, href: String): String = try {
        URL(URL(baseUrl), href).toString()
    } catch (_: Throwable) {
        href
    }
}
