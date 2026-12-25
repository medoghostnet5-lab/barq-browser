package com.barq.browser.browser

import android.content.Context
import android.webkit.DownloadListener
import android.webkit.WebView
import com.barq.browser.model.BrowserSettings
import com.barq.browser.model.BrowserTabSummary
import com.barq.browser.model.ConnectionState
import com.barq.browser.security.AdBlocker
import com.barq.browser.security.UrlSafetyHelper
import java.util.UUID

class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val isIncognito: Boolean,
    var title: String,
    var url: String = UrlSafetyHelper.HOME_URL,
    var connectionState: ConnectionState = ConnectionState.HOME,
    var progress: Int = 0,
    var isLoading: Boolean = false,
    var blockedCount: Int = 0,
    var webView: WebView? = null
) {
    fun isHome(): Boolean = url == UrlSafetyHelper.HOME_URL || url.isBlank()
}

class TabManager(
    private val context: Context,
    private val adBlocker: AdBlocker,
    private val webViewCallbacks: SecureWebViewCallbacks,
    private val chromeCallbacks: WebChromeCallbacks,
    private val downloadListenerFactory: (tabId: String, isIncognito: Boolean) -> DownloadListener
) {
    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabId: String? = null

    fun activeTab(): BrowserTab? = tabs.firstOrNull { it.id == activeTabId }

    fun tabById(id: String): BrowserTab? = tabs.firstOrNull { it.id == id }

    fun tabCount(): Int = tabs.size

    fun allTabs(): List<BrowserTab> = tabs.toList()

    fun hasIncognitoTabs(): Boolean = tabs.any { it.isIncognito }

    fun summaries(): List<BrowserTabSummary> = tabs.map { tab ->
        BrowserTabSummary(
            id = tab.id,
            title = tab.title,
            url = tab.url,
            isIncognito = tab.isIncognito,
            isActive = tab.id == activeTabId,
            blockedCount = tab.blockedCount,
            connectionState = tab.connectionState
        )
    }

    fun createTab(
        defaultTitle: String,
        isIncognito: Boolean,
        activate: Boolean = true
    ): BrowserTab {
        val tab = BrowserTab(
            isIncognito = isIncognito,
            title = defaultTitle,
            url = UrlSafetyHelper.HOME_URL,
            connectionState = ConnectionState.HOME
        )
        tabs.add(tab)
        if (activate || activeTabId == null) {
            activeTabId = tab.id
        }
        return tab
    }

    fun ensureWebView(tab: BrowserTab, settings: BrowserSettings): WebView {
        tab.webView?.let { return it }
        val wv = BrowserWebViewFactory.create(context, tab.isIncognito, settings)
        wv.webViewClient = SecureWebViewClient(tab.id, adBlocker, webViewCallbacks)
        wv.webChromeClient = SecureWebChromeClient(tab.id, chromeCallbacks)
        wv.setDownloadListener(downloadListenerFactory(tab.id, tab.isIncognito))
        tab.webView = wv
        return wv
    }

    fun selectTab(id: String): BrowserTab? {
        val target = tabById(id) ?: return null
        activeTabId = target.id
        return target
    }

    fun closeTab(id: String, fallbackHomeTitle: String): BrowserTab {
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val removed = tabs.removeAt(idx)
            val wasIncognito = removed.isIncognito
            val removedWebView = removed.webView
            destroyWebView(removed)

            if (wasIncognito && !hasIncognitoTabs()) {
                BrowserWebViewFactory.clearIncognitoData(removedWebView)
            }

            if (activeTabId == id) {
                activeTabId = when {
                    tabs.isEmpty() -> null
                    idx < tabs.size -> tabs[idx].id
                    else -> tabs.last().id
                }
            }
        }

        if (tabs.isEmpty()) {
            return createTab(fallbackHomeTitle, isIncognito = false, activate = true)
        }
        return activeTab()!!
    }

    fun closeAllTabs(fallbackHomeTitle: String): BrowserTab {
        val hadIncognito = hasIncognitoTabs()
        tabs.forEach { destroyWebView(it) }
        tabs.clear()
        if (hadIncognito) {
            BrowserWebViewFactory.clearIncognitoData()
        }
        activeTabId = null
        return createTab(fallbackHomeTitle, isIncognito = false, activate = true)
    }

    fun reapplySettings(settings: BrowserSettings) {
        tabs.forEach { tab ->
            tab.webView?.let { wv ->
                BrowserWebViewFactory.applySettings(wv, tab.isIncognito, settings)
            }
        }
    }

    fun clearAllWebViewsData() {
        val activeViews = tabs.mapNotNull { it.webView }
        BrowserWebViewFactory.clearAllBrowsingData(activeViews)
    }

    fun destroyAll() {
        val hadIncognito = hasIncognitoTabs()
        tabs.forEach { destroyWebView(it) }
        tabs.clear()
        if (hadIncognito) {
            BrowserWebViewFactory.clearIncognitoData()
        }
    }

    private fun destroyWebView(tab: BrowserTab) {
        tab.webView?.let { wv ->
            wv.stopLoading()
            wv.webChromeClient = null
            wv.removeAllViews()
            wv.destroy()
        }
        tab.webView = null
    }
}
