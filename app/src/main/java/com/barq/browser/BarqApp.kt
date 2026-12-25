package com.barq.browser

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.barq.browser.data.BrowserStore
import com.barq.browser.security.AdBlocker

class BarqApp : Application() {

    lateinit var store: BrowserStore
        private set

    lateinit var adBlocker: AdBlocker
        private set

    override fun onCreate() {
        super.onCreate()
        store = BrowserStore(this)
        adBlocker = AdBlocker()

        // Apply saved language (empty = system default) before activities render.
        val langTag = store.getSettings().languageTag
        if (langTag.isNotEmpty()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(langTag))
        }

        // Load curated blocklist asset into memory quickly (~1ms for ~250 domains).
        runCatching {
            assets.open("blocklist.txt").use { stream ->
                adBlocker.loadFromStream(stream)
            }
        }
    }
}
