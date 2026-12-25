package com.barq.browser.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import com.barq.browser.R
import com.barq.browser.browser.BrowserWebViewFactory
import com.barq.browser.databinding.DialogListSheetBinding
import com.barq.browser.databinding.DialogSettingsBinding
import com.barq.browser.model.Bookmark
import com.barq.browser.model.BrowserSettings
import com.barq.browser.model.BrowserTabSummary
import com.barq.browser.model.ConnectionState
import com.barq.browser.model.DownloadEntry
import com.barq.browser.model.DownloadRisk
import com.barq.browser.model.HistoryEntry
import com.barq.browser.model.SearchEngine
import com.barq.browser.security.DownloadAssessment
import com.barq.browser.security.DownloadSecurityHelper
import com.barq.browser.security.UrlSafetyHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.DateFormat
import java.util.Date

object BrowserDialogs {

    fun showTabsSheet(
        context: Context,
        tabs: List<BrowserTabSummary>,
        onSelectTab: (String) -> Unit,
        onCloseTab: (String) -> Unit,
        onNewNormalTab: () -> Unit,
        onNewIncognitoTab: () -> Unit,
        onCloseAll: () -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogListSheetBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        binding.sheetTitle.text = context.getString(R.string.action_tabs) + " (${tabs.size})"
        binding.btnSheetPrimary.visibility = View.VISIBLE
        binding.btnSheetPrimary.text = "+ " + context.getString(R.string.new_tab)
        binding.btnSheetPrimary.setOnClickListener {
            dialog.dismiss()
            onNewNormalTab()
        }

        binding.btnSheetSecondary.visibility = View.VISIBLE
        binding.btnSheetSecondary.text = context.getString(R.string.incognito_badge)
        binding.btnSheetSecondary.setOnClickListener {
            dialog.dismiss()
            onNewIncognitoTab()
        }

        if (tabs.size > 1) {
            binding.sheetNotice.visibility = View.VISIBLE
            binding.sheetNotice.text = context.getString(R.string.action_close_all)
            binding.sheetNotice.setOnClickListener {
                dialog.dismiss()
                onCloseAll()
            }
        }

        val adapter = BrowserRowAdapter(
            onRowClick = { row ->
                dialog.dismiss()
                onSelectTab(row.id)
            },
            onActionClick = { row ->
                dialog.dismiss()
                onCloseTab(row.id)
            }
        )

        binding.sheetRecycler.layoutManager = LinearLayoutManager(context)
        binding.sheetRecycler.adapter = adapter

        adapter.submitList(tabs.map { tab ->
            val iconRes = when {
                tab.isIncognito -> R.drawable.ic_incognito
                tab.connectionState == ConnectionState.SSL_ERROR -> R.drawable.ic_warning
                tab.connectionState == ConnectionState.INSECURE_HTTP -> R.drawable.ic_warning
                tab.connectionState == ConnectionState.SECURE_HTTPS -> R.drawable.ic_lock
                else -> R.drawable.ic_home
            }
            val iconTint = when {
                tab.isIncognito -> R.color.barq_incognito_accent
                tab.connectionState == ConnectionState.SSL_ERROR -> R.color.barq_danger
                tab.connectionState == ConnectionState.INSECURE_HTTP -> R.color.barq_warning
                tab.connectionState == ConnectionState.SECURE_HTTPS -> R.color.barq_secure
                else -> R.color.barq_primary
            }
            val subtitle = if (tab.url == UrlSafetyHelper.HOME_URL) {
                if (tab.isIncognito) context.getString(R.string.incognito_tagline)
                else context.getString(R.string.tagline)
            } else {
                UrlSafetyHelper.displayHostOrUrl(tab.url)
            }
            val badge = when {
                tab.blockedCount > 0 -> "🛡 ${tab.blockedCount}"
                tab.isIncognito -> context.getString(R.string.incognito_badge)
                else -> null
            }
            BrowserRowItem(
                id = tab.id,
                title = tab.title.ifBlank { context.getString(R.string.new_tab) },
                subtitle = subtitle,
                iconRes = iconRes,
                iconTintRes = iconTint,
                badgeText = badge,
                isHighlighted = tab.isActive,
                isIncognito = tab.isIncognito
            )
        })

        dialog.show()
    }

    fun showBookmarksSheet(
        context: Context,
        bookmarks: List<Bookmark>,
        onOpenUrl: (String) -> Unit,
        onDelete: (String) -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogListSheetBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        binding.sheetTitle.text = context.getString(R.string.action_bookmarks)
        binding.sheetFilterInput.visibility = View.VISIBLE

        var currentItems = bookmarks.toMutableList()

        lateinit var adapter: BrowserRowAdapter
        fun render(filter: String) {
            val q = filter.trim().lowercase()
            val filtered = if (q.isEmpty()) currentItems else {
                currentItems.filter {
                    it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
                }
            }
            binding.sheetEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            binding.sheetEmpty.text = context.getString(R.string.bookmarks_empty)
            binding.sheetRecycler.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
            adapter.submitList(filtered.map { b ->
                BrowserRowItem(
                    id = b.id,
                    title = b.title,
                    subtitle = b.url,
                    iconRes = R.drawable.ic_bookmark_filled,
                    iconTintRes = R.color.barq_primary,
                    actionIconRes = R.drawable.ic_delete
                )
            })
        }

        adapter = BrowserRowAdapter(
            onRowClick = { row ->
                dialog.dismiss()
                onOpenUrl(row.subtitle)
            },
            onActionClick = { row ->
                onDelete(row.id)
                currentItems.removeAll { it.id == row.id }
                render(binding.sheetFilterInput.text?.toString().orEmpty())
            }
        )

        binding.sheetRecycler.layoutManager = LinearLayoutManager(context)
        binding.sheetRecycler.adapter = adapter
        render("")

        binding.sheetFilterInput.addTextChangedListener(simpleTextWatcher { text ->
            render(text)
        })

        dialog.show()
    }

    fun showHistorySheet(
        context: Context,
        history: List<HistoryEntry>,
        isIncognito: Boolean,
        onOpenUrl: (String) -> Unit,
        onDelete: (String) -> Unit,
        onClearAll: () -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogListSheetBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        binding.sheetTitle.text = context.getString(R.string.action_history)
        binding.sheetFilterInput.visibility = View.VISIBLE

        if (isIncognito) {
            binding.sheetNotice.visibility = View.VISIBLE
            binding.sheetNotice.text = context.getString(R.string.incognito_history_notice)
        }

        var currentItems = history.toMutableList()
        val timeFormatter = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)

        if (currentItems.isNotEmpty()) {
            binding.btnSheetSecondary.visibility = View.VISIBLE
            binding.btnSheetSecondary.text = context.getString(R.string.action_clear)
            binding.btnSheetSecondary.setOnClickListener {
                onClearAll()
                currentItems.clear()
                binding.sheetEmpty.visibility = View.VISIBLE
                binding.sheetEmpty.text = context.getString(R.string.history_empty)
                binding.sheetRecycler.visibility = View.GONE
            }
        }

        lateinit var adapter: BrowserRowAdapter
        fun render(filter: String) {
            val q = filter.trim().lowercase()
            val filtered = if (q.isEmpty()) currentItems else {
                currentItems.filter {
                    it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
                }
            }
            binding.sheetEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            binding.sheetEmpty.text = context.getString(R.string.history_empty)
            binding.sheetRecycler.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
            adapter.submitList(filtered.map { h ->
                BrowserRowItem(
                    id = h.id,
                    title = h.title,
                    subtitle = "${UrlSafetyHelper.displayHostOrUrl(h.url)} • ${timeFormatter.format(Date(h.visitedAt))}",
                    iconRes = R.drawable.ic_history,
                    iconTintRes = R.color.barq_text_secondary,
                    actionIconRes = R.drawable.ic_close
                )
            })
        }

        adapter = BrowserRowAdapter(
            onRowClick = { row ->
                val target = currentItems.firstOrNull { it.id == row.id } ?: return@BrowserRowAdapter
                dialog.dismiss()
                onOpenUrl(target.url)
            },
            onActionClick = { row ->
                onDelete(row.id)
                currentItems.removeAll { it.id == row.id }
                render(binding.sheetFilterInput.text?.toString().orEmpty())
            }
        )

        binding.sheetRecycler.layoutManager = LinearLayoutManager(context)
        binding.sheetRecycler.adapter = adapter
        render("")

        binding.sheetFilterInput.addTextChangedListener(simpleTextWatcher { text ->
            render(text)
        })

        dialog.show()
    }

    fun showDownloadsSheet(
        context: Context,
        downloads: List<DownloadEntry>,
        onOpenSystemDownloads: () -> Unit,
        onDelete: (String) -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogListSheetBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        binding.sheetTitle.text = context.getString(R.string.action_downloads)
        binding.btnSheetPrimary.visibility = View.VISIBLE
        binding.btnSheetPrimary.text = context.getString(R.string.open_system_downloads)
        binding.btnSheetPrimary.setOnClickListener {
            dialog.dismiss()
            onOpenSystemDownloads()
        }

        var currentItems = downloads.toMutableList()
        lateinit var adapter: BrowserRowAdapter

        fun render() {
            binding.sheetEmpty.visibility = if (currentItems.isEmpty()) View.VISIBLE else View.GONE
            binding.sheetEmpty.text = context.getString(R.string.downloads_empty)
            binding.sheetRecycler.visibility = if (currentItems.isEmpty()) View.GONE else View.VISIBLE
            adapter.submitList(currentItems.map { d ->
                val tint = when (d.risk) {
                    DownloadRisk.HIGH -> R.color.barq_danger
                    DownloadRisk.MEDIUM -> R.color.barq_warning
                    DownloadRisk.LOW -> R.color.barq_primary
                }
                val badge = when (d.risk) {
                    DownloadRisk.HIGH -> "!"
                    DownloadRisk.MEDIUM -> "⚠"
                    DownloadRisk.LOW -> null
                }
                BrowserRowItem(
                    id = d.id,
                    title = d.fileName,
                    subtitle = "${UrlSafetyHelper.displayHostOrUrl(d.url)} • ${DownloadSecurityHelper.formatBytes(d.sizeBytes)}",
                    iconRes = if (d.risk == DownloadRisk.LOW) R.drawable.ic_download else R.drawable.ic_warning,
                    iconTintRes = tint,
                    badgeText = badge,
                    actionIconRes = R.drawable.ic_delete
                )
            })
        }

        adapter = BrowserRowAdapter(
            onRowClick = {
                dialog.dismiss()
                onOpenSystemDownloads()
            },
            onActionClick = { row ->
                onDelete(row.id)
                currentItems.removeAll { it.id == row.id }
                render()
            }
        )

        binding.sheetRecycler.layoutManager = LinearLayoutManager(context)
        binding.sheetRecycler.adapter = adapter
        render()

        dialog.show()
    }

    fun showSettingsSheet(
        context: Context,
        current: BrowserSettings,
        tabCount: Int,
        onSettingsChanged: (BrowserSettings) -> Unit,
        onLanguageSelected: (String) -> Unit,
        onResetStats: () -> Unit,
        onClearAllData: () -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = DialogSettingsBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        val isolationLabel = context.getString(
            if (BrowserWebViewFactory.hasMultiProfileSupport()) {
                R.string.incognito_isolation_strong
            } else {
                R.string.incognito_isolation_fallback
            }
        )
        binding.settingsMetaText.text =
            context.getString(R.string.privacy_info_summary, tabCount, isolationLabel)

        var state = current
        binding.switchAdBlocker.isChecked = state.adBlockerEnabled
        binding.switchForceHttps.isChecked = state.forceHttps
        binding.switchBlock3pCookies.isChecked = state.blockThirdPartyCookies
        binding.switchDnt.isChecked = state.sendDoNotTrack
        binding.switchJavaScript.isChecked = state.javascriptEnabled

        when (state.searchEngine) {
            SearchEngine.DUCKDUCKGO -> binding.rbDuckDuckGo.isChecked = true
            SearchEngine.BRAVE -> binding.rbBrave.isChecked = true
            SearchEngine.STARTPAGE -> binding.rbStartpage.isChecked = true
            SearchEngine.GOOGLE -> binding.rbGoogle.isChecked = true
        }

        when (state.languageTag) {
            "ar" -> binding.rbLangArabic.isChecked = true
            "en" -> binding.rbLangEnglish.isChecked = true
            else -> binding.rbLangSystem.isChecked = true
        }

        fun commit(updated: BrowserSettings) {
            state = updated
            onSettingsChanged(updated)
        }

        binding.switchAdBlocker.setOnCheckedChangeListener { _, checked ->
            commit(state.copy(adBlockerEnabled = checked))
        }
        binding.switchForceHttps.setOnCheckedChangeListener { _, checked ->
            commit(state.copy(forceHttps = checked))
        }
        binding.switchBlock3pCookies.setOnCheckedChangeListener { _, checked ->
            commit(state.copy(blockThirdPartyCookies = checked))
        }
        binding.switchDnt.setOnCheckedChangeListener { _, checked ->
            commit(state.copy(sendDoNotTrack = checked))
        }
        binding.switchJavaScript.setOnCheckedChangeListener { _, checked ->
            commit(state.copy(javascriptEnabled = checked))
        }

        binding.radioSearchEngine.setOnCheckedChangeListener { _, checkedId ->
            val engine = when (checkedId) {
                R.id.rbBrave -> SearchEngine.BRAVE
                R.id.rbStartpage -> SearchEngine.STARTPAGE
                R.id.rbGoogle -> SearchEngine.GOOGLE
                else -> SearchEngine.DUCKDUCKGO
            }
            commit(state.copy(searchEngine = engine))
        }

        binding.radioLanguage.setOnCheckedChangeListener { _, checkedId ->
            val tag = when (checkedId) {
                R.id.rbLangArabic -> "ar"
                R.id.rbLangEnglish -> "en"
                else -> ""
            }
            if (tag != state.languageTag) {
                commit(state.copy(languageTag = tag))
                dialog.dismiss()
                onLanguageSelected(tag)
            }
        }

        binding.btnResetStats.setOnClickListener {
            onResetStats()
            dialog.dismiss()
        }

        binding.btnClearAllData.setOnClickListener {
            dialog.dismiss()
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.clear_all_data_title)
                .setMessage(R.string.clear_all_data_message)
                .setPositiveButton(R.string.action_clear) { _, _ -> onClearAllData() }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }

        dialog.show()
    }

    fun showSslWarning(
        context: Context,
        host: String,
        reason: String,
        onGoBack: () -> Unit,
        onProceedUnsafe: () -> Unit
    ) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.ssl_warning_title)
            .setIcon(R.drawable.ic_warning)
            .setMessage(context.getString(R.string.ssl_warning_message, host, reason))
            .setCancelable(false)
            .setPositiveButton(R.string.action_go_back_safe) { _, _ -> onGoBack() }
            .setNegativeButton(R.string.action_proceed_unsafe) { _, _ -> onProceedUnsafe() }
            .show()
    }

    fun showHttpWarning(
        context: Context,
        host: String,
        onGoBack: () -> Unit,
        onAllowHost: () -> Unit
    ) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.http_warning_title)
            .setIcon(R.drawable.ic_warning)
            .setMessage(context.getString(R.string.http_warning_message, host))
            .setPositiveButton(R.string.action_go_back_safe) { _, _ -> onGoBack() }
            .setNegativeButton(R.string.action_proceed_unsafe) { _, _ -> onAllowHost() }
            .show()
    }

    fun showDownloadConfirmation(
        context: Context,
        url: String,
        mimeType: String,
        assessment: DownloadAssessment,
        isIncognito: Boolean,
        onConfirm: () -> Unit
    ) {
        val titleRes = when (assessment.risk) {
            DownloadRisk.HIGH -> R.string.download_risk_high_title
            DownloadRisk.MEDIUM -> R.string.download_risk_medium_title
            DownloadRisk.LOW -> R.string.download_confirm_title
        }
        val riskLabel = context.getString(
            when (assessment.risk) {
                DownloadRisk.HIGH -> R.string.download_risk_high
                DownloadRisk.MEDIUM -> R.string.download_risk_medium
                DownloadRisk.LOW -> R.string.download_risk_low
            }
        )
        val sourceHost = UrlSafetyHelper.displayHostOrUrl(url)
        val details = buildString {
            append(
                context.getString(
                    R.string.download_detail_format,
                    assessment.sanitizedFileName,
                    sourceHost,
                    mimeType.ifBlank { "application/octet-stream" },
                    riskLabel
                )
            )
            if (isIncognito) {
                append("\n\n")
                append(context.getString(R.string.download_incognito_note))
            }
        }
        val positiveRes = if (assessment.risk == DownloadRisk.LOW) {
            R.string.action_download
        } else {
            R.string.action_download_anyway
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(titleRes)
            .setIcon(if (assessment.risk == DownloadRisk.LOW) R.drawable.ic_download else R.drawable.ic_warning)
            .setMessage(details)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(positiveRes) { _, _ -> onConfirm() }
            .show()
    }

    private fun simpleTextWatcher(onChanged: (String) -> Unit): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            onChanged(s?.toString().orEmpty())
        }
        override fun afterTextChanged(s: Editable?) = Unit
    }
}
