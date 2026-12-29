package com.vietphrase.browser.browser

import java.util.UUID

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val initialUrl: String = BrowserUiState.HOME_URL,
    val uiState: BrowserUiState = BrowserUiState(
        urlInput = if (BrowserUiState.isHomeUrl(initialUrl)) "" else initialUrl,
        currentUrl = if (BrowserUiState.isHomeUrl(initialUrl)) BrowserUiState.HOME_URL else initialUrl,
        pageTitle = if (BrowserUiState.isHomeUrl(initialUrl)) "Tab mới" else ""
    )
)

object TabManager {
    const val MAX_TABS = 5

    fun createTab(url: String = BrowserUiState.HOME_URL): BrowserTab {
        val isHome = BrowserUiState.isHomeUrl(url)
        val normalized = if (isHome) BrowserUiState.HOME_URL else url
        return BrowserTab(
            id = UUID.randomUUID().toString(),
            initialUrl = normalized,
            uiState = BrowserUiState(
                urlInput = if (isHome) "" else normalized,
                currentUrl = normalized,
                pageTitle = if (isHome) "Tab mới" else ""
            )
        )
    }

    fun tabTitle(tab: BrowserTab): String {
        if (BrowserUiState.isHomeUrl(tab.uiState.currentUrl)) return "Tab mới"
        return tab.uiState.pageTitle.ifBlank {
            if (tab.uiState.currentUrl.contains("demo_chapter.html")) "Chương mẫu · Chương 12"
            else tab.uiState.currentUrl.removePrefix("https://").removePrefix("http://").take(32)
        }
    }
}
