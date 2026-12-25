package com.barq.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Environment
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.DownloadListener
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.barq.browser.browser.BrowserTab
import com.barq.browser.browser.SecureWebViewCallbacks
import com.barq.browser.browser.SecureWebViewClient
import com.barq.browser.browser.TabManager
import com.barq.browser.browser.WebChromeCallbacks
import com.barq.browser.data.BrowserStore
import com.barq.browser.databinding.ActivityMainBinding
import com.barq.browser.model.BrowserSettings
import com.barq.browser.model.ConnectionState
import com.barq.browser.model.DownloadEntry
import com.barq.browser.security.AdBlocker
import com.barq.browser.security.DownloadSecurityHelper
import com.barq.browser.security.NavigationTarget
import com.barq.browser.security.UrlSafetyHelper
import com.barq.browser.ui.BrowserDialogs
import com.barq.browser.ui.HomeDashboardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity(), SecureWebViewCallbacks, WebChromeCallbacks {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: BrowserStore
    private lateinit var adBlocker: AdBlocker
    private lateinit var tabManager: TabManager
    private lateinit var homeDashboard: HomeDashboardView

    private val allowedHttpHosts = mutableSetOf<String>()
    private var currentSettings: BrowserSettings = BrowserSettings()
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var gestureStartedAtTop = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val tab = tabManager.activeTab()
            val wv = tab?.webView
            gestureStartedAtTop = tab != null &&
                !tab.isHome() &&
                wv != null &&
                wv.scrollY == 0 &&
                !wv.canScrollVertically(-1)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as BarqApp
        store = app.store
        adBlocker = app.adBlocker
        currentSettings = store.getSettings()

        tabManager = TabManager(
            context = this,
            adBlocker = adBlocker,
            webViewCallbacks = this,
            chromeCallbacks = this,
            downloadListenerFactory = ::createDownloadListener
        )

        homeDashboard = HomeDashboardView(
            context = this,
            onNavigate = { input -> navigateActiveTab(input) },
            onOpenIncognito = { openNewTab(isIncognito = true) }
        )
        binding.homeContainer.addView(homeDashboard.root)

        bindControls()
        setupBackNavigation()

        // Create initial tab (or load external VIEW intent URL if launched via link).
        val initialTab = tabManager.createTab(
            defaultTitle = getString(R.string.new_tab),
            isIncognito = false,
            activate = true
        )
        showTab(initialTab)
        handleExternalIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalIntent(intent)
    }

    private fun handleExternalIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val url = uri.toString()
        if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
            val tab = openNewTab(isIncognito = false)
            navigateTab(tab, url)
        }
    }

    private fun bindControls() {
        binding.urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH) {
                val input = binding.urlInput.text?.toString().orEmpty()
                hideKeyboard()
                binding.urlInput.clearFocus()
                navigateActiveTab(input)
                true
            } else {
                false
            }
        }

        binding.urlInput.setOnFocusChangeListener { _, hasFocus ->
            val tab = tabManager.activeTab() ?: return@setOnFocusChangeListener
            if (hasFocus) {
                binding.urlInput.setText(if (tab.isHome()) "" else tab.url)
                binding.urlInput.selectAll()
            } else {
                updateAddressBarText(tab)
            }
        }

        binding.btnSecurityIcon.setOnClickListener {
            val tab = tabManager.activeTab() ?: return@setOnClickListener
            val msgRes = when (tab.connectionState) {
                ConnectionState.HOME -> R.string.connection_home_info
                ConnectionState.SECURE_HTTPS -> R.string.connection_secure_info
                ConnectionState.INSECURE_HTTP -> R.string.connection_insecure_info
                ConnectionState.SSL_ERROR -> R.string.connection_error_info
            }
            val blockedLine = getString(R.string.blocked_chip_desc, tab.blockedCount)
            Toast.makeText(this, "${getString(msgRes)}\n$blockedLine", Toast.LENGTH_SHORT).show()
        }

        binding.blockedChip.setOnClickListener {
            val tab = tabManager.activeTab() ?: return@setOnClickListener
            Toast.makeText(
                this,
                getString(R.string.blocked_chip_desc, tab.blockedCount),
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnRefreshStop.setOnClickListener {
            val tab = tabManager.activeTab() ?: return@setOnClickListener
            if (tab.isHome()) {
                refreshHomeDashboard(tab)
                return@setOnClickListener
            }
            val wv = tab.webView ?: return@setOnClickListener
            if (tab.isLoading) wv.stopLoading() else wv.reload()
        }

        val density = resources.displayMetrics.density
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.barq_primary))
        binding.swipeRefresh.setDistanceToTriggerSync((160 * density).toInt())
        binding.swipeRefresh.setSlingshotDistance((120 * density).toInt())
        // Inspect the active WebView (not the FrameLayout wrapper) and require that the
        // touch gesture itself started at scroll top so scrolling back up never reloads.
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            val tab = tabManager.activeTab()
            val wv = tab?.webView
            if (tab == null || tab.isHome() || wv == null) {
                true
            } else {
                !gestureStartedAtTop || wv.scrollY > 0 || wv.canScrollVertically(-1)
            }
        }
        binding.swipeRefresh.setOnRefreshListener {
            val tab = tabManager.activeTab()
            if (tab != null && !tab.isHome()) {
                tab.webView?.reload()
            } else {
                binding.swipeRefresh.isRefreshing = false
            }
        }

        binding.btnBack.setOnClickListener {
            val tab = tabManager.activeTab() ?: return@setOnClickListener
            val wv = tab.webView
            if (!tab.isHome() && wv != null && wv.canGoBack()) {
                wv.goBack()
            } else if (!tab.isHome()) {
                showHomeForTab(tab)
            }
        }

        binding.btnForward.setOnClickListener {
            val tab = tabManager.activeTab() ?: return@setOnClickListener
            val wv = tab.webView
            if (!tab.isHome() && wv != null && wv.canGoForward()) {
                wv.goForward()
            }
        }

        binding.btnHome.setOnClickListener {
            val tab = tabManager.activeTab() ?: return@setOnClickListener
            showHomeForTab(tab)
        }

        binding.btnTabs.setOnClickListener {
            BrowserDialogs.showTabsSheet(
                context = this,
                tabs = tabManager.summaries(),
                onSelectTab = { id ->
                    tabManager.selectTab(id)?.let { showTab(it) }
                },
                onCloseTab = { id ->
                    val next = tabManager.closeTab(id, getString(R.string.new_tab))
                    showTab(next)
                },
                onNewNormalTab = { openNewTab(isIncognito = false) },
                onNewIncognitoTab = { openNewTab(isIncognito = true) },
                onCloseAll = {
                    val fresh = tabManager.closeAllTabs(getString(R.string.new_tab))
                    showTab(fresh)
                }
            )
        }

        binding.btnMenu.setOnClickListener { anchor ->
            showOverflowMenu(anchor)
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    onHideCustomView()
                    return
                }
                val tab = tabManager.activeTab()
                val wv = tab?.webView
                if (tab != null && !tab.isHome() && wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else if (tab != null && !tab.isHome()) {
                    showHomeForTab(tab)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun showOverflowMenu(anchor: View) {
        val tab = tabManager.activeTab() ?: return
        val popup = PopupMenu(this, anchor)
        val menu = popup.menu

        val idNewTab = 1
        val idNewIncognito = 2
        val idToggleBookmark = 3
        val idBookmarks = 4
        val idHistory = 5
        val idDownloads = 6
        val idShare = 7
        val idSettings = 8

        menu.add(0, idNewTab, 0, R.string.new_tab)
        menu.add(0, idNewIncognito, 1, R.string.new_incognito_tab)

        if (!tab.isHome()) {
            val isSaved = store.isBookmarked(tab.url)
            menu.add(
                0,
                idToggleBookmark,
                2,
                if (isSaved) R.string.action_bookmarked else R.string.action_bookmark
            )
            menu.add(0, idShare, 6, R.string.action_share)
        }

        menu.add(0, idBookmarks, 3, R.string.action_bookmarks)
        menu.add(0, idHistory, 4, R.string.action_history)
        menu.add(0, idDownloads, 5, R.string.action_downloads)
        menu.add(0, idSettings, 7, R.string.action_settings)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                idNewTab -> openNewTab(isIncognito = false)
                idNewIncognito -> openNewTab(isIncognito = true)
                idToggleBookmark -> {
                    val added = store.toggleBookmark(tab.title, tab.url)
                    toast(if (added) R.string.bookmark_added else R.string.bookmark_removed)
                }
                idBookmarks -> BrowserDialogs.showBookmarksSheet(
                    context = this,
                    bookmarks = store.getBookmarks(),
                    onOpenUrl = { url -> navigateActiveTab(url) },
                    onDelete = { id -> store.removeBookmark(id) }
                )
                idHistory -> BrowserDialogs.showHistorySheet(
                    context = this,
                    history = store.getHistory(),
                    isIncognito = tab.isIncognito,
                    onOpenUrl = { url -> navigateActiveTab(url) },
                    onDelete = { id -> store.removeHistoryItem(id) },
                    onClearAll = {
                        store.clearHistory()
                        toast(R.string.history_cleared)
                    }
                )
                idDownloads -> BrowserDialogs.showDownloadsSheet(
                    context = this,
                    downloads = store.getDownloads(),
                    onOpenSystemDownloads = ::openSystemDownloads,
                    onDelete = { id -> store.removeDownload(id) }
                )
                idShare -> shareUrl(tab.url, tab.title)
                idSettings -> BrowserDialogs.showSettingsSheet(
                    context = this,
                    current = currentSettings,
                    tabCount = tabManager.tabCount(),
                    onSettingsChanged = { updated ->
                        currentSettings = updated
                        store.saveSettings(updated)
                        tabManager.reapplySettings(updated)
                        tabManager.activeTab()?.let { refreshHomeDashboard(it) }
                    },
                    onLanguageSelected = { tag ->
                        val locales = if (tag.isEmpty()) {
                            LocaleListCompat.getEmptyLocaleList()
                        } else {
                            LocaleListCompat.forLanguageTags(tag)
                        }
                        AppCompatDelegate.setApplicationLocales(locales)
                    },
                    onResetStats = {
                        store.resetPrivacyStats()
                        tabManager.activeTab()?.let { refreshHomeDashboard(it) }
                        toast(R.string.stats_reset_done)
                    },
                    onClearAllData = {
                        store.clearHistory()
                        tabManager.clearAllWebViewsData()
                        allowedHttpHosts.clear()
                        toast(R.string.all_data_cleared)
                    }
                )
            }
            true
        }
        popup.show()
    }

    private fun openNewTab(isIncognito: Boolean): BrowserTab {
        val defaultTitle = getString(
            if (isIncognito) R.string.new_incognito_tab else R.string.new_tab
        )
        val tab = tabManager.createTab(defaultTitle, isIncognito, activate = true)
        showTab(tab)
        return tab
    }

    private fun showTab(tab: BrowserTab) {
        // Prevent screenshots and Recents preview capture when viewing an Incognito tab.
        if (tab.isIncognito) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        binding.webViewContainer.removeAllViews()
        binding.swipeRefresh.isRefreshing = false
        if (tab.isHome()) {
            binding.homeContainer.visibility = View.VISIBLE
            binding.swipeRefresh.isEnabled = false
            refreshHomeDashboard(tab)
        } else {
            binding.homeContainer.visibility = View.GONE
            binding.swipeRefresh.isEnabled = true
            val wv = tabManager.ensureWebView(tab, currentSettings)
            binding.webViewContainer.addView(wv)
        }

        applyChromeTheme(tab.isIncognito)
        updateToolbarForTab(tab)
    }

    private fun showHomeForTab(tab: BrowserTab) {
        tab.webView?.stopLoading()
        tab.url = UrlSafetyHelper.HOME_URL
        tab.title = getString(if (tab.isIncognito) R.string.new_incognito_tab else R.string.new_tab)
        tab.connectionState = ConnectionState.HOME
        tab.isLoading = false
        tab.progress = 0
        showTab(tab)
    }

    private fun navigateActiveTab(rawInput: String) {
        val tab = tabManager.activeTab() ?: openNewTab(isIncognito = false)
        navigateTab(tab, rawInput)
    }

    private fun navigateTab(tab: BrowserTab, rawInput: String) {
        val target = UrlSafetyHelper.resolveInput(
            rawInput = rawInput,
            searchEngine = currentSettings.searchEngine,
            forceHttps = currentSettings.forceHttps
        )

        when (target) {
            NavigationTarget.Home -> showHomeForTab(tab)
            is NavigationTarget.BlockedScheme -> {
                Toast.makeText(
                    this,
                    getString(R.string.blocked_scheme_toast, target.scheme),
                    Toast.LENGTH_SHORT
                ).show()
            }
            is NavigationTarget.WebUrl -> {
                if (target.upgradedFromHttp) {
                    store.incrementHttpsUpgrades()
                    toast(R.string.upgraded_https_toast)
                }
                tab.url = target.url
                tab.connectionState = if (UrlSafetyHelper.isHttps(target.url)) {
                    ConnectionState.SECURE_HTTPS
                } else {
                    ConnectionState.INSECURE_HTTP
                }
                tab.blockedCount = 0
                val wv = tabManager.ensureWebView(tab, currentSettings)
                showTab(tab)
                val headers = SecureWebViewClient.buildHeaders(currentSettings)
                if (headers.isNotEmpty()) {
                    wv.loadUrl(target.url, headers)
                } else {
                    wv.loadUrl(target.url)
                }
            }
        }
    }

    private fun refreshHomeDashboard(tab: BrowserTab) {
        homeDashboard.update(
            isIncognito = tab.isIncognito,
            adsBlockedTotal = store.getTotalAdsBlocked(),
            httpsUpgradesTotal = store.getTotalHttpsUpgrades(),
            rulesCount = adBlocker.domainCount(),
            adBlockerEnabled = currentSettings.adBlockerEnabled
        )
    }

    private fun applyChromeTheme(isIncognito: Boolean) {
        if (isIncognito) {
            val topBg = ContextCompat.getColor(this, R.color.barq_incognito_surface)
            val barBg = ContextCompat.getColor(this, R.color.barq_incognito_bar)
            val text = ContextCompat.getColor(this, R.color.barq_incognito_text)
            val textSec = ContextCompat.getColor(this, R.color.barq_incognito_text_secondary)
            val border = ContextCompat.getColor(this, R.color.barq_incognito_border)

            binding.topBar.setBackgroundColor(topBg)
            binding.bottomBar.setBackgroundColor(topBg)
            binding.bottomDivider.setBackgroundColor(border)
            binding.addressBarPill.backgroundTintList = ColorStateList.valueOf(barBg)
            binding.urlInput.setTextColor(text)
            binding.urlInput.setHintTextColor(textSec)
            binding.incognitoBanner.visibility = View.VISIBLE
            binding.btnBack.imageTintList = ColorStateList.valueOf(text)
            binding.btnForward.imageTintList = ColorStateList.valueOf(text)
            binding.btnHome.imageTintList = ColorStateList.valueOf(text)
            binding.btnMenu.imageTintList = ColorStateList.valueOf(text)
            binding.tabsCountText.setTextColor(text)
            window.statusBarColor = topBg
            window.navigationBarColor = topBg
        } else {
            val surface = ContextCompat.getColor(this, R.color.barq_surface)
            val text = ContextCompat.getColor(this, R.color.barq_text_primary)
            val textSec = ContextCompat.getColor(this, R.color.barq_text_secondary)
            val border = ContextCompat.getColor(this, R.color.barq_border)

            binding.topBar.setBackgroundColor(surface)
            binding.bottomBar.setBackgroundColor(surface)
            binding.bottomDivider.setBackgroundColor(border)
            binding.addressBarPill.backgroundTintList = null
            binding.urlInput.setTextColor(text)
            binding.urlInput.setHintTextColor(textSec)
            binding.incognitoBanner.visibility = View.GONE
            binding.btnBack.imageTintList = ColorStateList.valueOf(text)
            binding.btnForward.imageTintList = ColorStateList.valueOf(text)
            binding.btnHome.imageTintList = ColorStateList.valueOf(text)
            binding.btnMenu.imageTintList = ColorStateList.valueOf(text)
            binding.tabsCountText.setTextColor(text)
            window.statusBarColor = surface
            window.navigationBarColor = surface
        }
    }

    private fun updateToolbarForTab(tab: BrowserTab) {
        if (!binding.urlInput.hasFocus()) {
            updateAddressBarText(tab)
        }

        val (iconRes, tintRes) = when {
            tab.connectionState == ConnectionState.SSL_ERROR -> R.drawable.ic_warning to R.color.barq_danger
            tab.connectionState == ConnectionState.INSECURE_HTTP -> R.drawable.ic_warning to R.color.barq_warning
            tab.isIncognito -> R.drawable.ic_incognito to R.color.barq_incognito_accent
            tab.connectionState == ConnectionState.SECURE_HTTPS -> R.drawable.ic_lock to R.color.barq_secure
            else -> R.drawable.ic_barq_shield to R.color.barq_primary
        }
        binding.btnSecurityIcon.setImageResource(iconRes)
        binding.btnSecurityIcon.imageTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, tintRes))

        if (tab.blockedCount > 0 && !tab.isHome()) {
            binding.blockedChip.visibility = View.VISIBLE
            binding.blockedChipText.text = tab.blockedCount.toString()
        } else {
            binding.blockedChip.visibility = View.GONE
        }

        binding.btnRefreshStop.setImageResource(
            if (tab.isLoading) R.drawable.ic_close else R.drawable.ic_refresh
        )
        binding.pageProgressBar.visibility = if (tab.isLoading) View.VISIBLE else View.GONE
        binding.pageProgressBar.progress = tab.progress

        binding.tabsCountText.text = tabManager.tabCount().coerceAtMost(99).toString()

        val canBack = !tab.isHome()
        val canForward = !tab.isHome() && (tab.webView?.canGoForward() == true)
        binding.btnBack.alpha = if (canBack) 1.0f else 0.35f
        binding.btnForward.alpha = if (canForward) 1.0f else 0.35f
        binding.btnBack.isEnabled = canBack
        binding.btnForward.isEnabled = canForward
    }

    private fun updateAddressBarText(tab: BrowserTab) {
        if (tab.isHome()) {
            binding.urlInput.setText("")
        } else {
            binding.urlInput.setText(UrlSafetyHelper.displayHostOrUrl(tab.url))
        }
    }

    // --- Downloads ---

    private fun createDownloadListener(tabId: String, isIncognito: Boolean): DownloadListener {
        return DownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            runOnUiThread {
                val safeMime = mimeType.orEmpty()
                val assessment = DownloadSecurityHelper.assess(url, contentDisposition, safeMime)
                BrowserDialogs.showDownloadConfirmation(
                    context = this,
                    url = url,
                    mimeType = safeMime,
                    assessment = assessment,
                    isIncognito = isIncognito
                ) {
                    enqueueSystemDownload(
                        url = url,
                        userAgent = userAgent,
                        mimeType = safeMime,
                        sizeBytes = contentLength,
                        assessment = assessment,
                        isIncognito = isIncognito
                    )
                }
            }
        }
    }

    private fun enqueueSystemDownload(
        url: String,
        userAgent: String?,
        mimeType: String,
        sizeBytes: Long,
        assessment: com.barq.browser.security.DownloadAssessment,
        isIncognito: Boolean
    ) {
        runCatching {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(assessment.sanitizedFileName)
                .setMimeType(mimeType.ifBlank { null })
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    assessment.sanitizedFileName
                )

            if (!userAgent.isNullOrBlank()) {
                request.addRequestHeader("User-Agent", userAgent)
            }

            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val systemId = dm.enqueue(request)

            // Privacy rule: do NOT log downloads started from Incognito tabs.
            if (!isIncognito) {
                store.addDownload(
                    DownloadEntry(
                        systemDownloadId = systemId,
                        fileName = assessment.sanitizedFileName,
                        url = url,
                        mimeType = mimeType,
                        sizeBytes = sizeBytes,
                        risk = assessment.risk
                    )
                )
            }

            Toast.makeText(
                this,
                getString(R.string.download_started, assessment.sanitizedFileName),
                Toast.LENGTH_SHORT
            ).show()
        }.onFailure {
            toast(R.string.download_failed)
        }
    }

    private fun openSystemDownloads() {
        runCatching {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        }.onFailure {
            toast(R.string.external_app_missing)
        }
    }

    private fun shareUrl(url: String, title: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_chooser_title)))
    }

    // --- SecureWebViewCallbacks ---

    override fun getSettings(): BrowserSettings = currentSettings

    override fun onPageStateChanged(
        tabId: String,
        url: String,
        title: String,
        connectionState: ConnectionState,
        isLoading: Boolean
    ) {
        runOnUiThread {
            val tab = tabManager.tabById(tabId) ?: return@runOnUiThread
            tab.url = url
            if (title.isNotBlank()) tab.title = title
            tab.connectionState = connectionState
            tab.isLoading = isLoading
            if (!isLoading) {
                binding.swipeRefresh.isRefreshing = false
            }
            if (tabManager.activeTab()?.id == tabId) {
                updateToolbarForTab(tab)
            }
        }
    }

    override fun onAdBlocked(tabId: String) {
        store.incrementAdsBlocked()
        runOnUiThread {
            val tab = tabManager.tabById(tabId) ?: return@runOnUiThread
            tab.blockedCount += 1
            if (tabManager.activeTab()?.id == tabId) {
                updateToolbarForTab(tab)
            }
        }
    }

    override fun onHttpsUpgraded(tabId: String) {
        store.incrementHttpsUpgrades()
        runOnUiThread {
            toast(R.string.upgraded_https_toast)
        }
    }

    override fun onSslErrorDetected(tabId: String, error: SslError, handler: SslErrorHandler) {
        runOnUiThread {
            val host = UrlSafetyHelper.extractHost(error.url ?: "").orEmpty()
            val reason = when (error.primaryError) {
                SslError.SSL_EXPIRED -> "Certificate expired"
                SslError.SSL_IDMISMATCH -> "Hostname mismatch"
                SslError.SSL_NOTYETVALID -> "Certificate not yet valid"
                SslError.SSL_UNTRUSTED -> "Untrusted authority"
                else -> "Invalid certificate"
            }
            BrowserDialogs.showSslWarning(
                context = this,
                host = host.ifBlank { error.url.orEmpty() },
                reason = reason,
                onGoBack = { handler.cancel() },
                onProceedUnsafe = { handler.proceed() }
            )
        }
    }

    override fun onInsecureHttpRequested(tabId: String, url: String, onAllowOnce: () -> Unit) {
        runOnUiThread {
            val host = UrlSafetyHelper.extractHost(url).orEmpty()
            BrowserDialogs.showHttpWarning(
                context = this,
                host = host.ifBlank { url },
                onGoBack = {},
                onAllowHost = {
                    if (host.isNotBlank()) allowedHttpHosts.add(host)
                    onAllowOnce()
                }
            )
        }
    }

    override fun onBlockedScheme(tabId: String, scheme: String) {
        runOnUiThread {
            Toast.makeText(
                this,
                getString(R.string.blocked_scheme_toast, scheme),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onExternalSchemeRequested(tabId: String, url: String) {
        runOnUiThread {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.external_app_title)
                .setMessage(getString(R.string.external_app_message, url))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_open) { _, _ ->
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.onFailure {
                        toast(R.string.external_app_missing)
                    }
                }
                .show()
        }
    }

    override fun onVisitCommitted(tabId: String, title: String, url: String) {
        val tab = tabManager.tabById(tabId) ?: return
        // Strict Incognito privacy rule: NEVER record history for private tabs.
        if (!tab.isIncognito && !url.startsWith("barq://")) {
            store.addHistory(title, url)
        }
    }

    override fun isHttpHostAllowed(host: String): Boolean =
        host.lowercase() in allowedHttpHosts

    // --- WebChromeCallbacks ---

    override fun onProgressChanged(tabId: String, progress: Int) {
        runOnUiThread {
            val tab = tabManager.tabById(tabId) ?: return@runOnUiThread
            tab.progress = progress
            tab.isLoading = progress in 1..99
            if (tabManager.activeTab()?.id == tabId) {
                if (progress >= 100) {
                    binding.swipeRefresh.isRefreshing = false
                }
                updateToolbarForTab(tab)
            }
        }
    }

    override fun onTitleChanged(tabId: String, title: String) {
        runOnUiThread {
            val tab = tabManager.tabById(tabId) ?: return@runOnUiThread
            tab.title = title
        }
    }

    override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            callback.onCustomViewHidden()
            return
        }
        customView = view
        customViewCallback = callback
        binding.fullscreenContainer.addView(view)
        binding.fullscreenContainer.visibility = View.VISIBLE
        binding.browserChrome.visibility = View.GONE
    }

    override fun onHideCustomView() {
        val view = customView ?: return
        binding.fullscreenContainer.removeView(view)
        binding.fullscreenContainer.visibility = View.GONE
        binding.browserChrome.visibility = View.VISIBLE
        customViewCallback?.onCustomViewHidden()
        customView = null
        customViewCallback = null
    }

    override fun onPermissionPrompt(
        tabId: String,
        origin: String,
        onDecision: (grant: Boolean) -> Unit
    ) {
        runOnUiThread {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.permission_request_title)
                .setMessage(getString(R.string.permission_request_message, origin))
                .setCancelable(false)
                .setNegativeButton(R.string.action_deny) { _, _ -> onDecision(false) }
                .setPositiveButton(R.string.action_allow) { _, _ -> onDecision(true) }
                .show()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.urlInput.windowToken, 0)
    }

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        tabManager.destroyAll()
        super.onDestroy()
    }
}
