package com.barq.browser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.barq.browser.model.BrowserSettings

/**
 * Creates hardened WebView instances for normal and incognito browsing.
 * Uses AndroidX WebKit MULTI_PROFILE when available so incognito tabs get
 * completely isolated cookies/storage; falls back to strict cookie/storage
 * restrictions + wipe-on-close on older WebView versions.
 */
object BrowserWebViewFactory {

    const val INCOGNITO_PROFILE_NAME = "barq_incognito"

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        isIncognito: Boolean,
        settings: BrowserSettings
    ): WebView {
        val webView = WebView(context)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        if (isIncognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            runCatching {
                WebViewCompat.setProfile(webView, INCOGNITO_PROFILE_NAME)
            }
        }

        applySettings(webView, isIncognito, settings)
        webView.overScrollMode = WebView.OVER_SCROLL_NEVER
        return webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applySettings(
        webView: WebView,
        isIncognito: Boolean,
        settings: BrowserSettings
    ) {
        val ws = webView.settings
        ws.javaScriptEnabled = settings.javascriptEnabled
        ws.javaScriptCanOpenWindowsAutomatically = false
        ws.setSupportMultipleWindows(false)

        // Strict file access lockdown to prevent local file exfiltration.
        ws.allowFileAccess = false
        ws.allowContentAccess = false
        @Suppress("DEPRECATION")
        ws.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        ws.allowUniversalAccessFromFileURLs = false

        // Security defaults.
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        ws.mediaPlaybackRequiresUserGesture = true
        ws.setSupportZoom(true)
        ws.builtInZoomControls = true
        ws.displayZoomControls = false
        ws.useWideViewPort = true
        ws.loadWithOverviewMode = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ws.safeBrowsingEnabled = true
        }

        // Disable form saving and persistent storage in incognito mode.
        @Suppress("DEPRECATION")
        ws.saveFormData = !isIncognito
        @Suppress("DEPRECATION")
        ws.savePassword = false
        ws.domStorageEnabled = !isIncognito || hasMultiProfileSupport()
        ws.databaseEnabled = !isIncognito || hasMultiProfileSupport()
        ws.setGeolocationEnabled(false)
        ws.cacheMode = if (isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT

        // Append clean browser token without leaking device fingerprint details.
        val baseUa = ws.userAgentString
        if (!baseUa.contains("Barq/")) {
            ws.userAgentString = "$baseUa Barq/1.0"
        }

        // Cookie policy (uses profile-scoped CookieManager when MULTI_PROFILE is supported).
        val cookieManager = getCookieManagerFor(webView, isIncognito)
        if (isIncognito && !hasMultiProfileSupport()) {
            cookieManager.setAcceptCookie(false)
            cookieManager.setAcceptThirdPartyCookies(webView, false)
        } else {
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, !settings.blockThirdPartyCookies)
        }

        // Algorithmic darkening respects system dark mode cleanly on newer WebViews.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            runCatching {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(ws, true)
            }
        }
    }

    fun hasMultiProfileSupport(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    fun clearIncognitoData(fallbackWebView: WebView? = null) {
        if (hasMultiProfileSupport()) {
            runCatching {
                val store = ProfileStore.getInstance()
                val profile = store.getProfile(INCOGNITO_PROFILE_NAME)
                if (profile != null) {
                    profile.cookieManager.removeAllCookies(null)
                    profile.cookieManager.flush()
                    profile.webStorage.deleteAllData()
                }
                store.deleteProfile(INCOGNITO_PROFILE_NAME)
            }
        } else {
            fallbackWebView?.let { wv ->
                wv.clearCache(true)
                wv.clearHistory()
                wv.clearFormData()
            }
            CookieManager.getInstance().removeSessionCookies(null)
            CookieManager.getInstance().flush()
        }
    }

    fun clearAllBrowsingData(webViews: List<WebView>) {
        webViews.forEach { wv ->
            wv.clearCache(true)
            wv.clearHistory()
            wv.clearFormData()
        }
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        if (hasMultiProfileSupport()) {
            runCatching {
                ProfileStore.getInstance().deleteProfile(INCOGNITO_PROFILE_NAME)
            }
        }
    }

    private fun getCookieManagerFor(webView: WebView, isIncognito: Boolean): CookieManager {
        if (isIncognito && hasMultiProfileSupport()) {
            runCatching {
                return WebViewCompat.getProfile(webView).cookieManager
            }
        }
        return CookieManager.getInstance()
    }
}
