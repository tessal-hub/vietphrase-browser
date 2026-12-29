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
    private val BLOCK_SPLIT_REGEX = Pattern.compile(
        "(?:<br\\s*/?>|</?(?:p|div|h2|h3|li|tr)[^>]*>)",
        Pattern.CASE_INSENSITIVE
    )
    private val TAG_REGEX = Pattern.compile("<[^>]+>")
    private val META_CHARSET_REGEX = Pattern.compile(
        "charset\\s*=\\s*[\"']?([a-zA-Z0-9_\\-]+)",
        Pattern.CASE_INSENSITIVE
    )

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
        val lm = LINK_REGEX.matcher(rawHtml)
        while (lm.find()) {
            val rawHref = (lm.group(1) ?: "").trim()
            val label = cleanText(lm.group(2) ?: "").lowercase(Locale.ROOT)
            if (rawHref.isEmpty() || rawHref.startsWith("javascript:")) continue
            val resolved = resolveUrl(pageUrl, rawHref)
            if (prevUrl.isEmpty() && (
                    label.contains("上一章") || label.contains("上一页") || label.contains("前章") ||
                        label.contains("chương trước") || label == "prev"
                    )
            ) {
                prevUrl = resolved
            }
            if (nextUrl.isEmpty() && (
                    label.contains("下一章") || label.contains("下一页") || label.contains("下章") ||
                        label.contains("chương sau") || label == "next"
                    )
            ) {
                nextUrl = resolved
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
