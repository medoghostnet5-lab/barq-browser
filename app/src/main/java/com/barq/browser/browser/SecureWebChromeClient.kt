package com.barq.browser.browser

import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView

interface WebChromeCallbacks {
    fun onProgressChanged(tabId: String, progress: Int)
    fun onTitleChanged(tabId: String, title: String)
    fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback)
    fun onHideCustomView()
    fun onPermissionPrompt(tabId: String, origin: String, onDecision: (grant: Boolean) -> Unit)
}

class SecureWebChromeClient(
    private val tabId: String,
    private val callbacks: WebChromeCallbacks
) : WebChromeClient() {

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        callbacks.onProgressChanged(tabId, newProgress)
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        if (!title.isNullOrBlank()) {
            callbacks.onTitleChanged(tabId, title)
        }
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view != null && callback != null) {
            callbacks.onShowCustomView(view, callback)
        } else {
            super.onShowCustomView(view, callback)
        }
    }

    override fun onHideCustomView() {
        callbacks.onHideCustomView()
        super.onHideCustomView()
    }

    // Deny geolocation by default for privacy.
    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        callback?.invoke(origin, false, false)
    }

    // Never grant camera/microphone silently — always ask the user explicitly.
    override fun onPermissionRequest(request: PermissionRequest?) {
        val req = request ?: return
        val origin = req.origin?.toString().orEmpty()
        callbacks.onPermissionPrompt(tabId, origin) { grant ->
            if (grant) {
                req.grant(req.resources)
            } else {
                req.deny()
            }
        }
    }
}
