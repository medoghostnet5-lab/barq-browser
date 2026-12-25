package com.barq.browser.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.barq.browser.R
import com.barq.browser.databinding.ViewHomeDashboardBinding
import com.barq.browser.model.QuickShortcut

class HomeDashboardView(
    private val context: Context,
    private val onNavigate: (String) -> Unit,
    private val onOpenIncognito: () -> Unit
) {
    private val binding = ViewHomeDashboardBinding.inflate(LayoutInflater.from(context))
    val root: View get() = binding.root

    private val defaultShortcuts = listOf(
        QuickShortcut("DuckDuckGo", "https://duckduckgo.com/", "D", "#DE5833"),
        QuickShortcut("Wikipedia", "https://ar.wikipedia.org/", "W", "#3366CC"),
        QuickShortcut("GitHub", "https://github.com/", "G", "#334155"),
        QuickShortcut("BBC", "https://www.bbc.com/arabic", "B", "#B80000"),
        QuickShortcut("YouTube", "https://m.youtube.com/", "Y", "#FF0000"),
        QuickShortcut("Reddit", "https://www.reddit.com/", "R", "#FF4500"),
        QuickShortcut("MDN", "https://developer.mozilla.org/", "M", "#0D9488"),
        QuickShortcut("Brave", "https://search.brave.com/", "B", "#FB542B")
    )

    init {
        binding.homeSearchInput.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO) {
                val query = v.text?.toString().orEmpty()
                if (query.isNotBlank()) {
                    onNavigate(query)
                    v.text = ""
                }
                true
            } else {
                false
            }
        }

        binding.btnHomeIncognito.setOnClickListener { onOpenIncognito() }
        renderShortcuts(isIncognito = false)
    }

    fun update(
        isIncognito: Boolean,
        adsBlockedTotal: Long,
        httpsUpgradesTotal: Long,
        rulesCount: Int,
        adBlockerEnabled: Boolean
    ) {
        binding.statAdsCount.text = adsBlockedTotal.toString()
        binding.statHttpsCount.text = httpsUpgradesTotal.toString()
        binding.statRulesCount.text = context.getString(R.string.stat_rules_loaded, rulesCount)
        binding.shieldStatusBadge.text = context.getString(
            if (adBlockerEnabled) R.string.privacy_shield_active else R.string.privacy_shield_paused
        )

        if (isIncognito) {
            binding.homeScroll.setBackgroundColor(ContextCompat.getColor(context, R.color.barq_incognito_bg))
            binding.homeLogoBadge.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.barq_incognito_bar))
            binding.homeLogoIcon.setImageResource(R.drawable.ic_incognito)
            binding.homeLogoIcon.imageTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.barq_incognito_accent))
            binding.homeTitle.text = context.getString(R.string.new_incognito_tab)
            binding.homeTitle.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text))
            binding.homeSubtitle.text = context.getString(R.string.incognito_tagline)
            binding.homeSubtitle.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text_secondary))
            binding.homeSearchBar.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.barq_incognito_surface))
            binding.homeSearchInput.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text))
            binding.homeSearchInput.setHintTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text_secondary))
            binding.homeShieldCard.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.barq_incognito_surface))
            binding.shieldCardTitle.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text))
            binding.statAdsLabel.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text_secondary))
            binding.statHttpsLabel.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text_secondary))
            binding.statRulesCount.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text_secondary))
            binding.quickAccessTitle.setTextColor(ContextCompat.getColor(context, R.color.barq_incognito_text_secondary))
            binding.btnHomeIncognito.visibility = View.GONE
        } else {
            binding.homeScroll.setBackgroundColor(ContextCompat.getColor(context, R.color.barq_bg))
            binding.homeLogoBadge.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.barq_primary_container))
            binding.homeLogoIcon.setImageResource(R.drawable.ic_barq_shield)
            binding.homeLogoIcon.imageTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.barq_primary))
            binding.homeTitle.text = context.getString(R.string.app_name)
            binding.homeTitle.setTextColor(ContextCompat.getColor(context, R.color.barq_text_primary))
            binding.homeSubtitle.text = context.getString(R.string.tagline)
            binding.homeSubtitle.setTextColor(ContextCompat.getColor(context, R.color.barq_text_secondary))
            binding.homeSearchBar.backgroundTintList = null
            binding.homeSearchInput.setTextColor(ContextCompat.getColor(context, R.color.barq_text_primary))
            binding.homeSearchInput.setHintTextColor(ContextCompat.getColor(context, R.color.barq_text_secondary))
            binding.homeShieldCard.backgroundTintList = null
            binding.shieldCardTitle.setTextColor(ContextCompat.getColor(context, R.color.barq_text_primary))
            binding.statAdsLabel.setTextColor(ContextCompat.getColor(context, R.color.barq_text_secondary))
            binding.statHttpsLabel.setTextColor(ContextCompat.getColor(context, R.color.barq_text_secondary))
            binding.statRulesCount.setTextColor(ContextCompat.getColor(context, R.color.barq_text_secondary))
            binding.quickAccessTitle.setTextColor(ContextCompat.getColor(context, R.color.barq_text_secondary))
            binding.btnHomeIncognito.visibility = View.VISIBLE
        }

        renderShortcuts(isIncognito)
    }

    private fun renderShortcuts(isIncognito: Boolean) {
        val grid = binding.shortcutsGrid
        grid.removeAllViews()
        val density = context.resources.displayMetrics.density
        val circleSize = (48 * density).toInt()
        val labelColor = ContextCompat.getColor(
            context,
            if (isIncognito) R.color.barq_incognito_text_secondary else R.color.barq_text_secondary
        )

        defaultShortcuts.forEachIndexed { index, shortcut ->
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val params = GridLayout.LayoutParams(
                    GridLayout.spec(index / 4),
                    GridLayout.spec(index % 4, 1f)
                ).apply {
                    width = 0
                    bottomMargin = (14 * density).toInt()
                }
                layoutParams = params
                setPadding(
                    (4 * density).toInt(),
                    (6 * density).toInt(),
                    (4 * density).toInt(),
                    (6 * density).toInt()
                )
                isClickable = true
                isFocusable = true
                setOnClickListener { onNavigate(shortcut.url) }
            }

            val circle = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(circleSize, circleSize)
                gravity = Gravity.CENTER
                text = shortcut.monogram
                textSize = 18f
                setTextColor(Color.WHITE)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(shortcut.accentHex))
                }
            }

            val label = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() }
                text = shortcut.title
                textSize = 11f
                maxLines = 1
                setTextColor(labelColor)
            }

            tile.addView(circle)
            tile.addView(label)
            grid.addView(tile)
        }
    }
}
