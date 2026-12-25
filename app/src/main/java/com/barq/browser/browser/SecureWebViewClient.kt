package com.barq.browser.browser

import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.barq.browser.model.BrowserSettings
import com.barq.browser.model.ConnectionState
import com.barq.browser.security.AdBlocker
import com.barq.browser.security.UrlSafetyHelper
import java.io.ByteArrayInputStream

interface SecureWebViewCallbacks {
    fun getSettings(): BrowserSettings
    fun onPageStateChanged(
        tabId: String,
        url: String,
        title: String,
        connectionState: ConnectionState,
        isLoading: Boolean
    )
    fun onAdBlocked(tabId: String)
    fun onHttpsUpgraded(tabId: String)
    fun onSslErrorDetected(tabId: String, error: SslError, handler: SslErrorHandler)
    fun onInsecureHttpRequested(tabId: String, url: String, onAllowOnce: () -> Unit)
    fun onBlockedScheme(tabId: String, scheme: String)
    fun onExternalSchemeRequested(tabId: String, url: String)
    fun onVisitCommitted(tabId: String, title: String, url: String)
    fun isHttpHostAllowed(host: String): Boolean
}

class SecureWebViewClient(
    private val tabId: String,
    private val adBlocker: AdBlocker,
    private val callbacks: SecureWebViewCallbacks
) : WebViewClient() {

    @Volatile
    private var currentPageHost: String? = null

    @Volatile
    private var hasSslErrorOnPage = false

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val req = request ?: return null
        val url = req.url?.toString() ?: return null
        if (!callbacks.getSettings().adBlockerEnabled) return null

        // Do not intercept top-level document navigations via ad-blocker to keep explicit feedback clean.
        if (req.isForMainFrame) return null

        if (adBlocker.shouldBlock(url, currentPageHost)) {
            callbacks.onAdBlocked(tabId)
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                ByteArrayInputStream(ByteArray(0))
            )
        }
        return null
    }

    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?
    ): Boolean {
        val req = request ?: return false
        val url = req.url?.toString() ?: return false

        if (UrlSafetyHelper.isDangerousScheme(url)) {
            val scheme = UrlSafetyHelper.extractScheme(url) ?: "unknown"
            callbacks.onBlockedScheme(tabId, scheme)
            return true
        }

        if (UrlSafetyHelper.isExternalAppScheme(url)) {
            callbacks.onExternalSchemeRequested(tabId, url)
            return true
        }

        val scheme = UrlSafetyHelper.extractScheme(url)
        if (scheme != "http" && scheme != "https") {
            callbacks.onBlockedScheme(tabId, scheme ?: "unknown")
            return true
        }

        val settings = callbacks.getSettings()
        if (req.isForMainFrame && UrlSafetyHelper.isHttpInsecure(url)) {
            val host = UrlSafetyHelper.extractHost(url)
            if (host != null && !callbacks.isHttpHostAllowed(host)) {
                if (settings.forceHttps) {
                    val upgraded = "https://" + url.substring(7)
                    callbacks.onHttpsUpgraded(tabId)
                    val headers = buildHeaders(settings)
                    if (headers.isNotEmpty()) {
                        view?.loadUrl(upgraded, headers)
                    } else {
                        view?.loadUrl(upgraded)
                    }
                    return true
                } else {
                    callbacks.onInsecureHttpRequested(tabId, url) {
                        view?.loadUrl(url)
                    }
                    return true
                }
            }
        }

        // Apply Do Not Track header for top-level navigation requests when enabled.
        if (req.isForMainFrame && settings.sendDoNotTrack && !req.requestHeaders.containsKey("DNT")) {
            view?.loadUrl(url, buildHeaders(settings))
            return true
        }

        return false
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        val safeUrl = url ?: return
        hasSslErrorOnPage = false
        currentPageHost = UrlSafetyHelper.extractHost(safeUrl)
        callbacks.onPageStateChanged(
            tabId = tabId,
            url = safeUrl,
            title = view?.title.orEmpty(),
            connectionState = connectionStateFor(safeUrl),
            isLoading = true
        )
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        val safeUrl = url ?: return
        currentPageHost = UrlSafetyHelper.extractHost(safeUrl)
        val title = view?.title.orEmpty().ifBlank { UrlSafetyHelper.displayHostOrUrl(safeUrl) }
        callbacks.onPageStateChanged(
            tabId = tabId,
            url = safeUrl,
            title = title,
            connectionState = connectionStateFor(safeUrl),
            isLoading = false
        )
        if (!safeUrl.startsWith("about:") && !safeUrl.startsWith("data:")) {
            callbacks.onVisitCommitted(tabId, title, safeUrl)
        }
    }

    override fun onReceivedSslError(
        view: WebView?,
        handler: SslErrorHandler?,
        error: SslError?
    ) {
        hasSslErrorOnPage = true
        val safeUrl = error?.url ?: view?.url.orEmpty()
        callbacks.onPageStateChanged(
            tabId = tabId,
            url = safeUrl,
            title = view?.title.orEmpty(),
            connectionState = ConnectionState.SSL_ERROR,
            isLoading = false
        )
        if (handler != null && error != null) {
            callbacks.onSslErrorDetected(tabId, error, handler)
        } else {
            handler?.cancel()
        }
    }

    private fun connectionStateFor(url: String): ConnectionState = when {
        hasSslErrorOnPage -> ConnectionState.SSL_ERROR
        url == UrlSafetyHelper.HOME_URL || url.isBlank() -> ConnectionState.HOME
        UrlSafetyHelper.isHttps(url) -> ConnectionState.SECURE_HTTPS
        UrlSafetyHelper.isHttpInsecure(url) -> ConnectionState.INSECURE_HTTP
        else -> ConnectionState.SECURE_HTTPS
    }

    companion object {
        fun buildHeaders(settings: BrowserSettings): Map<String, String> =
            if (settings.sendDoNotTrack) mapOf("DNT" to "1") else emptyMap()
    }
}
