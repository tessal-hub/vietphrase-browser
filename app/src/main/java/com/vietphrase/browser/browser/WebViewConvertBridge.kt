package com.vietphrase.browser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.vietphrase.browser.engine.ConvertMode
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class WebViewConvertBridge(
    private val context: Context,
    private val engine: NativeVietPhraseEngine,
    private val adBlockEngine: AdBlockEngine,
    private val scope: CoroutineScope,
    private val siteRuleRegistry: SiteRuleRegistry = SiteRuleRegistry(context),
    private val onStateUpdate: ((BrowserUiState) -> BrowserUiState) -> Unit,
    private val onPageNavigated: (url: String, title: String) -> Unit
) {
    companion object {
        private const val TAG = "VP2Browser"
        const val JS_OBJECT_NAME = "vpNative"
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val BLOCKED_SCHEMES = setOf(
            "intent", "baiduboxapp", "ucbrowser", "qqbrowser", "market", "alipays", "weixin"
        )
    }

    private val injectorScript: String by lazy {
        context.assets.open("js/vp_injector.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    @Volatile
    private var adBlockEnabled = true
    @Volatile
    private var syntaxRewriteEnabled = true
    @Volatile
    private var luatNhanEnabled = true
    private var hasDocStartSupport = false

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(webView: WebView, initialState: BrowserUiState) {
        adBlockEnabled = initialState.adBlockEnabled
        syntaxRewriteEnabled = initialState.syntaxRewriteEnabled
        luatNhanEnabled = initialState.luatNhanEnabled
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        // Mobile keeps the system WebView UA (matches the real Chromium fingerprint);
        // a hard-coded UA string makes bot checks (Turnstile/slider) far stricter.
        settings.userAgentString =
            if (initialState.desktopMode) DESKTOP_UA else WebSettings.getDefaultUserAgent(context)
        // Turnstile/reCAPTCHA iframes need third-party cookies to complete verification.
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        applyWebViewDarkSetting(webView, initialState.theme)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                webView,
                JS_OBJECT_NAME,
                setOf("*")
            ) { _, message, _, _, replyProxy ->
                val data = message.data ?: return@addWebMessageListener
                handleJsMessage(data, replyProxy)
            }
        } else {
            Log.w(TAG, "WEB_MESSAGE_LISTENER is not supported by this WebView provider")
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, injectorScript, setOf("*"))
            hasDocStartSupport = true
            Log.i(TAG, "DocumentStart script registered")
        } else {
            hasDocStartSupport = false
            Log.w(TAG, "DOCUMENT_START_SCRIPT not supported; will inject on onPageFinished")
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onStateUpdate {
                    it.copy(
                        progress = newProgress,
                        isLoading = newProgress in 1..99
                    )
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val safeTitle = title?.trim() ?: return
                if (safeTitle.isNotEmpty()) {
                    val curUrl = view?.url ?: ""
                    onStateUpdate { it.copy(pageTitle = safeTitle) }
                    if (curUrl.isNotEmpty()) {
                        onPageNavigated(curUrl, safeTitle)
                    }
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                // Block unsolicited / cross-domain ad popups from pirate novel sites
                if (!isUserGesture) {
                    recordBlocked("auto-popup")
                    return false
                }
                val href = view?.hitTestResult?.extra
                val currentHost = view?.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                val targetHost = href?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                if (adBlockEnabled && adBlockEngine.isPopupHostBlocked(targetHost, currentHost)) {
                    recordBlocked("popup:$targetHost")
                    return false
                }
                if (!href.isNullOrBlank()) {
                    view?.loadUrl(href)
                }
                return false
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val uri = request?.url ?: return null
                assetLoader.shouldInterceptRequest(uri)?.let { return it }

                if (adBlockEnabled && adBlockEngine.shouldBlock(uri)) {
                    recordBlocked(uri.host ?: uri.toString())
                    return adBlockEngine.emptyResponse()
                }
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: ""
                if (scheme in BLOCKED_SCHEMES) {
                    recordBlocked("scheme:$scheme")
                    return true
                }
                val path = uri.path?.lowercase() ?: ""
                if (path.endsWith(".apk")) {
                    recordBlocked("apk:${uri.host}")
                    return true
                }
                if (adBlockEnabled && request.isForMainFrame && adBlockEngine.shouldBlock(uri)) {
                    recordBlocked("redirect:${uri.host}")
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                val safeUrl = url ?: return
                onStateUpdate {
                    it.copy(
                        currentUrl = safeUrl,
                        urlInput = safeUrl,
                        isLoading = true,
                        progress = 5,
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false,
                        totalTranslatedNodes = 0,
                        lastBatchNodes = 0,
                        blockedAdsCount = 0,
                        chapterPrevUrl = "",
                        chapterNextUrl = ""
                    )
                }
                onPageNavigated(safeUrl, "")
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val wv = view ?: return
                val safeUrl = url ?: wv.url ?: ""
                onStateUpdate { state ->
                    pushConfig(wv, state.convertEnabled, state.useV2Mode, state.theme, state.adBlockEnabled)
                    state.copy(
                        currentUrl = safeUrl,
                        urlInput = safeUrl,
                        isLoading = false,
                        progress = 100,
                        canGoBack = wv.canGoBack(),
                        canGoForward = wv.canGoForward()
                    )
                }
                if (!hasDocStartSupport) {
                    wv.evaluateJavascript(injectorScript, null)
                }
                injectSiteRuleAndCosmeticCss(wv, safeUrl)
                wv.evaluateJavascript("if(window.__vpControl) window.__vpControl.rescanNow();", null)
                refreshChapterNav(wv, safeUrl)
                onPageNavigated(safeUrl, wv.title ?: "")
                Log.i(TAG, "PAGE_FINISHED url=$safeUrl")
            }
        }
    }

    private fun recordBlocked(reason: String) {
        Log.d("VP2AdBlock", "BLOCKED $reason")
        scope.launch(Dispatchers.Main) {
            onStateUpdate { it.copy(blockedAdsCount = it.blockedAdsCount + 1) }
        }
    }

    private fun handleJsMessage(rawJson: String, replyProxy: androidx.webkit.JavaScriptReplyProxy) {
        val obj = try {
            JSONObject(rawJson)
        } catch (_: Throwable) {
            return
        }
        if (obj.optString("type") != "batch") return

        val reqId = obj.optInt("reqId", -1)
        val modeStr = obj.optString("mode", "v2")
        val arr = obj.optJSONArray("texts") ?: return
        val capsArr = obj.optJSONArray("caps")
        val texts = ArrayList<String>(arr.length())
        val caps = BooleanArray(arr.length()) { i ->
            if (capsArr != null && i < capsArr.length()) capsArr.optBoolean(i, true) else true
        }
        for (i in 0 until arr.length()) {
            texts.add(arr.optString(i, ""))
        }
        if (texts.isEmpty()) return

        val modeFlags = ConvertMode.buildFlags(
            useV2 = modeStr != "classic",
            syntaxRewrite = syntaxRewriteEnabled,
            luatNhan = luatNhanEnabled
        )

        scope.launch(Dispatchers.Default) {
            val t0 = SystemClock.elapsedRealtimeNanos()
            val capIdx = ArrayList<Int>()
            val noCapIdx = ArrayList<Int>()
            for (i in texts.indices) {
                if (caps[i]) capIdx.add(i) else noCapIdx.add(i)
            }

            val converted: List<String> = when {
                noCapIdx.isEmpty() -> engine.convertBatch(texts, modeFlags)
                capIdx.isEmpty() -> engine.convertBatch(texts, modeFlags or ConvertMode.NO_CAP_START)
                else -> {
                    val out = Array(texts.size) { "" }
                    val capTexts = capIdx.map { texts[it] }
                    val noCapTexts = noCapIdx.map { texts[it] }
                    val capOut = engine.convertBatch(capTexts, modeFlags)
                    val noCapOut = engine.convertBatch(noCapTexts, modeFlags or ConvertMode.NO_CAP_START)
                    for (k in capIdx.indices) out[capIdx[k]] = capOut.getOrElse(k) { texts[capIdx[k]] }
                    for (k in noCapIdx.indices) out[noCapIdx[k]] = noCapOut.getOrElse(k) { texts[noCapIdx[k]] }
                    out.toList()
                }
            }
            val elapsedMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0

            val resp = JSONObject().apply {
                put("type", "batchResult")
                put("reqId", reqId)
                put("texts", JSONArray(converted))
            }.toString()

            Log.i(
                TAG,
                "BATCH reqId=$reqId nodes=${texts.size} ms=${"%.2f".format(elapsedMs)} mode=$modeStr"
            )

            withContext(Dispatchers.Main) {
                try {
                    replyProxy.postMessage(resp)
                } catch (t: Throwable) {
                    Log.w(TAG, "replyProxy failed (navigation raced): ${t.message}")
                }
                onStateUpdate {
                    it.copy(
                        lastBatchNodes = texts.size,
                        lastBatchMs = elapsedMs,
                        totalTranslatedNodes = it.totalTranslatedNodes + texts.size
                    )
                }
            }
        }
    }

    private fun injectSiteRuleAndCosmeticCss(webView: WebView, url: String) {
        val cssJson = JSONObject.quote(adBlockEngine.cosmeticCss)
        val ruleJson = siteRuleRegistry.toJsonString(siteRuleRegistry.matchForUrl(url))
        val js = "window.__VP_COSMETIC_CSS__=$cssJson;window.__VP_SITE_RULE__=$ruleJson;" +
            "if(window.__vpControl && window.__vpControl.applyCosmetic){window.__vpControl.applyCosmetic();}"
        webView.evaluateJavascript(js, null)
    }

    fun pushConfig(
        webView: WebView,
        enabled: Boolean,
        useV2: Boolean,
        theme: ReadingTheme,
        adblock: Boolean
    ) {
        adBlockEnabled = adblock
        applyWebViewDarkSetting(webView, theme)
        val cssJson = JSONObject.quote(adBlockEngine.cosmeticCss)
        val ruleJson = siteRuleRegistry.toJsonString(siteRuleRegistry.matchForUrl(webView.url ?: ""))
        val mode = if (useV2) "v2" else "classic"
        val js = "window.__VP_COSMETIC_CSS__=$cssJson;window.__VP_SITE_RULE__=$ruleJson;" +
            "if(window.__vpControl){window.__vpControl.setConfig({enabled:$enabled,mode:'$mode',theme:'${theme.jsValue}',adblock:$adblock});}"
        webView.evaluateJavascript(js, null)
    }

    fun setRuleFlags(webView: WebView, syntaxRewrite: Boolean, luatNhan: Boolean) {
        syntaxRewriteEnabled = syntaxRewrite
        luatNhanEnabled = luatNhan
        reconvertPage(webView)
    }

    fun reconvertPage(webView: WebView) {
        webView.evaluateJavascript("if(window.__vpControl){window.__vpControl.reconvertAll();}", null)
    }

    fun requestSelectionContext(webView: WebView, onResult: (String) -> Unit) {
        webView.evaluateJavascript(
            "window.__vpControl ? JSON.stringify(window.__vpControl.getSelectionContext()) : ''",
            onResult
        )
    }

    fun loadUrl(webView: WebView, url: String) {
        if (url.isBlank()) return
        onStateUpdate {
            it.copy(
                currentUrl = url,
                urlInput = url,
                chapterPrevUrl = "",
                chapterNextUrl = ""
            )
        }
        webView.loadUrl(url)
    }

    private fun refreshChapterNav(webView: WebView, expectedUrl: String) {
        webView.evaluateJavascript(
            "window.__vpControl && window.__vpControl.getChapterNav ? JSON.stringify(window.__vpControl.getChapterNav()) : ''"
        ) { raw ->
            if (webView.url != null && expectedUrl.isNotBlank() && webView.url != expectedUrl) {
                return@evaluateJavascript
            }
            val parsed = try {
                val trimmed = raw?.trim() ?: ""
                when {
                    trimmed.startsWith("{") -> JSONObject(trimmed)
                    trimmed.startsWith("\"") -> {
                        val unwrapped = JSONObject("{\"v\":$trimmed}").getString("v")
                        if (unwrapped.startsWith("{")) JSONObject(unwrapped) else null
                    }
                    else -> null
                }
            } catch (_: Throwable) {
                null
            }
            val prev = parsed?.optString("prevUrl", "")?.trim() ?: ""
            val next = parsed?.optString("nextUrl", "")?.trim() ?: ""
            onStateUpdate { it.copy(chapterPrevUrl = prev, chapterNextUrl = next) }
        }
    }

    fun requestExtractArticle(webView: WebView, onResult: (String) -> Unit) {
        webView.evaluateJavascript(
            "window.__vpControl ? JSON.stringify(window.__vpControl.extractArticle()) : ''",
            onResult
        )
    }

    fun applyUserAgent(webView: WebView, desktopMode: Boolean) {
        webView.settings.userAgentString =
            if (desktopMode) DESKTOP_UA else WebSettings.getDefaultUserAgent(context)
        webView.reload()
    }

    @Suppress("DEPRECATION")
    fun applyWebViewDarkSetting(webView: WebView, theme: ReadingTheme) {
        val settings = webView.settings
        val isDark = theme == ReadingTheme.DARK
        webView.setBackgroundColor(
            when (theme) {
                ReadingTheme.DARK -> 0xFF121417.toInt()
                ReadingTheme.SEPIA -> 0xFFF4ECD8.toInt()
                ReadingTheme.OFF -> Color.WHITE
            }
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Prevent Android OEM HWUI Force Dark from inverting light-mode pages into light text on light bg
            webView.isForceDarkAllowed = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)
        ) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, isDark)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK_STRATEGY)) {
                WebSettingsCompat.setForceDarkStrategy(
                    settings,
                    WebSettingsCompat.DARK_STRATEGY_WEB_THEME_DARKENING_ONLY
                )
            }
            WebSettingsCompat.setForceDark(
                settings,
                if (isDark) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF
            )
        }
    }

    fun normalizeUrlOrSearch(raw: String): String {
        val input = raw.trim()
        if (input.isEmpty()) return BrowserUiState.HOME_URL
        if (input.startsWith("http://", ignoreCase = true) ||
            input.startsWith("https://", ignoreCase = true)
        ) {
            return input
        }
        val looksLikeHost = !input.contains(' ') && input.contains('.')
        return if (looksLikeHost) {
            "https://$input"
        } else {
            com.vietphrase.browser.data.BrowserRepository.buildSearchUrl(input)
        }
    }
}
