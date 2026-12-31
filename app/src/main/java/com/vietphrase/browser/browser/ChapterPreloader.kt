package com.vietphrase.browser.browser

import android.content.Context
import android.os.Build
import android.text.Html
import android.webkit.CookieManager
import android.webkit.WebSettings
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

    private val CHAPTER_TITLE_REGEX = Regex("ç¬¬[é›¶ã€‡ä¸€äºŒä¸¤ä¸‰å››äº”å…­ä¸ƒå…«ä¹åç™¾åƒä¸‡0-9]+\\s*[ç« èŠ‚å›žèŠ‚å·é›†è¯]")
    private val TOC_LABELS = listOf("ç›®å½•", "ç« èŠ‚ç›®å½•", "å…¨éƒ¨ç« èŠ‚", "ç« èŠ‚åˆ—è¡¨", "å°è¯´ç›®å½•")

    /**
     * Best-effort chapter list: reuse links on the chapter page itself, or
     * follow a ç›®å½•-style link to the book TOC page. shortcut: generic
     * ç¬¬Xç« /href heuristics, no per-site parsing beyond an optional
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
                fetchHtmlWithCharset(context, urlStr)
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

    private val SHUBA_HOSTS = listOf("69shuba.com", "69yuedu.net", "69shuba.cx", "69shuba.pro", "69shuba.tw")

    // Newer mirrors sharing the /read/{book}/{chapter} URL scheme. Classic .com uses a
    // different scheme (its /read/ URLs 404), so it is excluded from rotation.
    private val SHUBA_ROTATION = listOf("69shuba.tw", "69shuba.cx", "69shuba.pro")

    /** Next 69shuba mirror host for the same /read/ URL (keeps scheme/path/query), else null. */
    internal fun rotateShubaMirror(urlStr: String): String? {
        val u = runCatching { URL(urlStr) }.getOrNull() ?: return null
        val host = u.host.lowercase(Locale.ROOT).removePrefix("www.")
        val bare = SHUBA_ROTATION.firstOrNull { host == it || host.endsWith(".$it") } ?: return null
        val path = u.path.orEmpty()
        if (!Regex("""^/read/\d+/\d+/?(\.html?)?$""").matches(path)) return null
        val next = SHUBA_ROTATION[(SHUBA_ROTATION.indexOf(bare) + 1) % SHUBA_ROTATION.size]
        val suffix = path +
            if (u.query != null) "?${u.query}" else "" +
            if (u.ref != null) "#${u.ref}" else ""
        return "${u.protocol}://$next$suffix"
    }

    /** Alternate mirror hosts for the 69shuba family (same path/query), empty for other sites. */
    internal fun mirrorCandidates(urlStr: String): List<String> {
        val u = runCatching { URL(urlStr) }.getOrNull() ?: return emptyList()
        val host = u.host.lowercase(Locale.ROOT).removePrefix("www.")
        val bare = SHUBA_HOSTS.firstOrNull { host == it || host.endsWith(".$it") } ?: return emptyList()
        val suffix = u.path.orEmpty() + if (u.query != null) "?${u.query}" else ""
        return SHUBA_HOSTS.filter { it != bare }.map { "${u.protocol}://$it$suffix" }
    }

    suspend fun fetchAndExtract(
        context: Context,
        urlStr: String,
        rule: SiteRule? = null
    ): PreloadedChapterRaw? = withContext(Dispatchers.IO) {
        fetchAndExtractOnce(context, urlStr, rule)
            ?: mirrorCandidates(urlStr).firstNotNullOfOrNull { fetchAndExtractOnce(context, it, rule) }
    }

    private fun fetchHtmlForUrl(context: Context, urlStr: String): String? =
        if (urlStr.startsWith("https://appassets.androidplatform.net/assets/")) {
            val assetPath = urlStr.removePrefix("https://appassets.androidplatform.net/assets/")
                .substringBefore('#')
                .substringBefore('?')
            context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } else {
            fetchHtmlWithCharset(context, urlStr)
        }

    private fun fetchAndExtractOnce(
        context: Context,
        urlStr: String,
        rule: SiteRule?
    ): PreloadedChapterRaw? {
        if (urlStr.isBlank() || urlStr.startsWith("javascript:")) return null
        return try {
            var effectiveUrl = urlStr
            var html = fetchHtmlForUrl(context, effectiveUrl) ?: return null
            // Same-host meta-refresh redirects can be followed without JS. ParkLogic-style
            // router interstitials (69shuba mirrors) only lead to ad-click URLs, so treat
            // them as a dead end here and let mirror fallback / WebView handling take over.
            var hops = 0
            while (hops < 3 && isRedirectInterstitial(html)) {
                hops++
                val target = extractMetaRefreshUrl(html)
                    ?.let { resolveUrl(effectiveUrl, it.trim()) }
                    ?: return null
                if (runCatching { URL(target).host }.getOrNull() != runCatching { URL(effectiveUrl).host }.getOrNull()) {
                    return null
                }
                effectiveUrl = target
                html = fetchHtmlForUrl(context, effectiveUrl) ?: return null
            }
            if (isBotChallengePage(html)) return null
            extractFromHtmlInternal(html, effectiveUrl, rule) { cleanText(it) }
        } catch (_: Throwable) {
            null
        }
    }

    internal fun isRedirectInterstitial(html: String): Boolean =
        html.contains("router.parklogic.com") ||
            (html.contains("Redirecting...") && extractMetaRefreshUrl(html) != null)

    internal fun extractMetaRefreshUrl(html: String): String? =
        Regex("(?i)<meta[^>]+http-equiv\\s*=\\s*[\"']?refresh[\"']?[^>]*content\\s*=\\s*[\"'][^;]*;\\s*url=([^\"']+)", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)?.trim()

    /** Cloudflare Turnstile/managed-challenge interstitial markers. */
    internal fun isBotChallengePage(html: String): Boolean =
        html.contains("cf-turnstile") ||
            html.contains("challenges.cloudflare.com") ||
            html.contains("Just a moment") ||
            html.contains("g-recaptcha")

    private fun HttpURLConnection.applyWebViewHeaders(context: Context, urlStr: String) {
        // Reuse the WebView UA + cookies (e.g. cf_clearance after the user passes
        // Turnstile once in the browser) so preload/batch fetches pass the same checks.
        val webUa = runCatching { WebViewConvertBridge.chromeMobileUa(context) }.getOrNull()
        setRequestProperty("User-Agent", if (webUa.isNullOrBlank()) UA else webUa)
        runCatching { CookieManager.getInstance().getCookie(urlStr) }
            .getOrNull()?.takeIf { it.isNotBlank() }
            ?.let { setRequestProperty("Cookie", it) }
    }

    private fun fetchHtmlWithCharset(context: Context, urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            applyWebViewHeaders(context, urlStr)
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

    private fun extractFromHtml(rawHtml: String, pageUrl: String): PreloadedChapterRaw? =
        extractFromHtmlInternal(rawHtml, pageUrl, null) { cleanText(it) }

    internal fun extractFromHtmlInternal(
        rawHtml: String,
        pageUrl: String,
        rule: SiteRule?,
        clean: (String) -> String
    ): PreloadedChapterRaw? {
        // Extract title before stripping <head>
        var titleOrig = ""
        if (rule != null) {
            extractBySimpleSelector(rawHtml, rule.titleSelector) { clean(it) }
                ?.takeIf { it.isNotBlank() }
                ?.let { titleOrig = it }
        }
        val h1m = H1_REGEX.matcher(rawHtml)
        if (titleOrig.isBlank() && h1m.find()) {
            titleOrig = clean(h1m.group(1) ?: "")
        }
        if (titleOrig.isBlank()) {
            val tm = TITLE_REGEX.matcher(rawHtml)
            if (tm.find()) titleOrig = clean(tm.group(1) ?: "")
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
        if (rule != null) {
            if (prevUrl.isEmpty() && rule.prevSelector.isNotBlank()) {
                findRuleNavLink(rawHtml, pageUrl, rule.prevSelector)?.let { prevUrl = it }
            }
            if (nextUrl.isEmpty() && rule.nextSelector.isNotBlank()) {
                findRuleNavLink(rawHtml, pageUrl, rule.nextSelector)?.let { nextUrl = it }
            }
        }
        val lm = LINK_REGEX.matcher(rawHtml)
        while (lm.find()) {
            val rawHref = (lm.group(1) ?: "").trim()
            val label = clean(lm.group(2) ?: "").lowercase(Locale.ROOT)
            if (rawHref.isEmpty() || rawHref.startsWith("javascript:")) continue
            val resolved = resolveUrl(pageUrl, rawHref)
            if (prevUrl.isEmpty() && (
                    label.contains("ä¸Šä¸€ç« ") || label.contains("ä¸Šä¸€é¡µ") || label.contains("å‰ç« ") ||
                        label.contains("ä¸Šä¸€èŠ‚") || label.contains("ä¸Šä¸€å›ž") ||
                        label.contains("chÆ°Æ¡ng trÆ°á»›c") || label == "prev"
                    )
            ) {
                prevUrl = resolved
            }
            if (nextUrl.isEmpty() && (
                    label.contains("ä¸‹ä¸€ç« ") || label.contains("ä¸‹ä¸€é¡µ") || label.contains("ä¸‹ç« ") ||
                        label.contains("ä¸‹ä¸€èŠ‚") || label.contains("ä¸‹ä¸€å›ž") ||
                        label.contains("chÆ°Æ¡ng sau") || label == "next"
                    )
            ) {
                nextUrl = resolved
            }
        }

        // Numeric-neighbor fallback (e.g. 69shuba.tw /read/{book}/{chapterId}):
        // nav anchors may be icon-only or use www/.html variants; match by path + numeric id.
        if (prevUrl.isEmpty() || nextUrl.isEmpty()) {
            val pagePath = runCatching { URL(pageUrl).path }.getOrNull().orEmpty()
            val numMatch = Regex("""^(.*?)(\d+)/?(?:\.html?)?$""").find(pagePath)
            if (numMatch != null) {
                val pathPrefix = numMatch.groupValues[1]
                val curId = numMatch.groupValues[2].toLongOrNull() ?: 0L
                if (curId > 0) {
                    val lm2 = LINK_REGEX.matcher(rawHtml)
                    while (lm2.find() && (prevUrl.isEmpty() || nextUrl.isEmpty())) {
                        val rawHref2 = (lm2.group(1) ?: "").trim()
                        if (rawHref2.isEmpty() || rawHref2.startsWith("javascript:")) continue
                        val resolvedFull = resolveUrl(pageUrl, rawHref2)
                        val resolvedPath = runCatching { URL(resolvedFull).path }.getOrNull()
                            ?: resolvedFull.substringBefore('?').substringBefore('#')
                        val nm = Regex("""^(.*?)(\d+)/?(?:\.html?)?$""").find(resolvedPath) ?: continue
                        if (nm.groupValues[1] != pathPrefix) continue
                        val nid = nm.groupValues[2].toLongOrNull() ?: continue
                        if (prevUrl.isEmpty() && nid == curId - 1) prevUrl = resolvedFull
                        if (nextUrl.isEmpty() && nid == curId + 1) nextUrl = resolvedFull
                    }
                }
            }
        }

        // Qidian mobile omits ä¸Šä¸€ç«  from DOM; parse prev/next chapter IDs from SSR chapterInfo JSON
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

        val stripped = SCRIPT_STYLE_REGEX.matcher(rawHtml).replaceAll(" ")
        val cleaned = rule?.removeSelectors?.fold(stripped) { acc, sel -> stripElements(acc, sel) } ?: stripped
        val contentHtml = sliceRuleContent(cleaned, rule) ?: extractContentRegion(cleaned)
        val rawBlocks = BLOCK_SPLIT_REGEX.split(contentHtml)
        val paragraphs = ArrayList<String>(rawBlocks.size)
        for (b in rawBlocks) {
            val txt = clean(b)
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

    // ---- Minimal CSS-subset support for SiteRule selectors (tag/.class/#id/descendant) ----
    // shortcut: nested same-tag elements may truncate on strip; good enough for ad blocks.

    private data class SimpleCompound(val tag: String?, val classToken: String?, val idToken: String?)

    private fun parseSimpleCompound(compound: String): SimpleCompound {
        val c = compound.substringBefore(':')
        val tag = Regex("^[a-zA-Z][a-zA-Z0-9]*").find(c)?.value?.lowercase(Locale.ROOT)
        val classToken = Regex("""\.([a-zA-Z0-9_-]+)""").find(c)?.groupValues?.get(1)
        val idToken = Regex("""#([a-zA-Z0-9_-]+)""").find(c)?.groupValues?.get(1)
        return SimpleCompound(tag, classToken, idToken)
    }

    private fun compoundCondition(comp: SimpleCompound): String? = when {
        comp.classToken != null ->
            "class\\s*=\\s*\"[^\"]*\\b${Regex.escape(comp.classToken)}\\b[^\"]*\""
        comp.idToken != null -> "id\\s*=\\s*\"${Regex.escape(comp.idToken)}\""
        else -> ""
    }

    internal fun extractBySimpleSelector(
        html: String,
        selector: String,
        clean: (String) -> String
    ): String? {
        for (alt in selector.split(',')) {
            val compounds = alt.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (compounds.isEmpty()) continue
            val scoped = if (compounds.size > 1) scopeToSelector(html, compounds.first()) else html
            val comp = parseSimpleCompound(compounds.last())
            val cond = compoundCondition(comp) ?: continue
            val tag = comp.tag ?: "[a-zA-Z][a-zA-Z0-9]*"
            val regex = runCatching {
                Regex("(?s)<($tag)\\b[^>]*?$cond[^>]*>(.*?)</\\1\\s*>", setOf(RegexOption.IGNORE_CASE))
            }.getOrNull() ?: continue
            val text = regex.find(scoped)?.let { clean(it.groupValues[2]) }
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    internal fun stripElements(html: String, selector: String): String {
        var out = html
        for (alt in selector.split(',')) {
            val compounds = alt.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (compounds.isEmpty()) continue
            val comp = parseSimpleCompound(compounds.last())
            val cond = compoundCondition(comp) ?: continue
            val tag = comp.tag ?: "[a-zA-Z][a-zA-Z0-9]*"
            val regex = runCatching {
                Regex("(?s)<($tag)\\b[^>]*?$cond[^>]*?(?:/>|>.*?</\\1\\s*>)", setOf(RegexOption.IGNORE_CASE))
            }.getOrNull() ?: continue
            out = regex.replace(out, " ")
        }
        return out
    }

    private fun navContainerToken(selector: String): String? {
        val firstCompound = selector.split(',').firstOrNull()?.trim()
            ?.split(Regex("\\s+"))?.firstOrNull() ?: return null
        val parsed = parseSimpleCompound(firstCompound)
        return parsed.classToken ?: parsed.idToken
    }

    internal fun sliceRuleContent(html: String, rule: SiteRule?): String? {
        if (rule == null || rule.contentSelector.isBlank()) return null
        for (alt in rule.contentSelector.split(',')) {
            val compounds = alt.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (compounds.isEmpty()) continue
            val comp = parseSimpleCompound(compounds.last())
            val token = comp.classToken ?: comp.idToken
            val idx = when {
                token != null -> html.indexOf(token)
                comp.tag != null -> Regex("<${comp.tag}\\b", RegexOption.IGNORE_CASE).find(html)?.range?.first ?: -1
                else -> -1
            }
            if (idx < 0) continue
            var slice = html.substring(idx)
            // Cut trailing prev/next nav container (e.g. ".page1 ...") when it follows the content.
            listOfNotNull(navContainerToken(rule.prevSelector), navContainerToken(rule.nextSelector))
                .forEach { t ->
                    val cut = slice.indexOf(t)
                    if (cut > 40) slice = slice.substring(0, cut)
                }
            if (slice.length > 80) return slice
        }
        return null
    }

    internal fun findRuleNavLink(html: String, pageUrl: String, selector: String): String? {
        for (alt in selector.split(',')) {
            val trimmed = alt.trim()
            if (trimmed.isEmpty()) continue
            val compounds = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (compounds.isEmpty()) continue
            val last = parseSimpleCompound(compounds.last())
            val containerToken = if (compounds.size > 1) {
                parseSimpleCompound(compounds.first()).let { it.classToken ?: it.idToken }
            } else null
            val containerIdx = containerToken?.let { html.indexOf(it) } ?: -1
            val anchors = ArrayList<String>()
            val m = LINK_REGEX.matcher(html)
            while (m.find()) {
                val href = (m.group(1) ?: "").trim()
                if (href.isEmpty() || href.startsWith("javascript:")) continue
                val openTag = m.group(0).substringBefore(">")
                val matches = when {
                    last.classToken != null ->
                        Regex("class\\s*=\\s*\"[^\"]*\\b${Regex.escape(last.classToken)}\\b").containsMatchIn(openTag)
                    last.idToken != null ->
                        openTag.contains("id=\"${last.idToken}\"") || openTag.contains("id='${last.idToken}'")
                    containerToken != null ->
                        containerIdx >= 0 && m.start() in containerIdx until (containerIdx + 6000)
                    else -> last.tag == "a"
                }
                if (matches) anchors.add(resolveUrl(pageUrl, href))
            }
            if (anchors.isNotEmpty()) {
                return if (trimmed.contains(":last")) anchors.last() else anchors.first()
            }
        }
        return null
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
