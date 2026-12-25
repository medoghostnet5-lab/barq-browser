package com.barq.browser.data

import android.content.Context
import android.content.SharedPreferences
import com.barq.browser.model.Bookmark
import com.barq.browser.model.BrowserSettings
import com.barq.browser.model.DownloadEntry
import com.barq.browser.model.DownloadRisk
import com.barq.browser.model.HistoryEntry
import com.barq.browser.model.SearchEngine
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight local persistence using SharedPreferences + JSON arrays.
 * Zero external database dependencies, fast startup, excluded from cloud backups.
 * Incognito sessions NEVER write history or downloads through this store.
 */
class BrowserStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- Settings ---

    fun getSettings(): BrowserSettings {
        return BrowserSettings(
            adBlockerEnabled = prefs.getBoolean(KEY_AD_BLOCKER, true),
            forceHttps = prefs.getBoolean(KEY_FORCE_HTTPS, true),
            blockThirdPartyCookies = prefs.getBoolean(KEY_BLOCK_3P_COOKIES, true),
            javascriptEnabled = prefs.getBoolean(KEY_JS_ENABLED, true),
            sendDoNotTrack = prefs.getBoolean(KEY_DNT, true),
            searchEngine = SearchEngine.fromId(prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.DUCKDUCKGO.id)),
            languageTag = prefs.getString(KEY_LANGUAGE_TAG, "") ?: ""
        )
    }

    fun saveSettings(settings: BrowserSettings) {
        prefs.edit()
            .putBoolean(KEY_AD_BLOCKER, settings.adBlockerEnabled)
            .putBoolean(KEY_FORCE_HTTPS, settings.forceHttps)
            .putBoolean(KEY_BLOCK_3P_COOKIES, settings.blockThirdPartyCookies)
            .putBoolean(KEY_JS_ENABLED, settings.javascriptEnabled)
            .putBoolean(KEY_DNT, settings.sendDoNotTrack)
            .putString(KEY_SEARCH_ENGINE, settings.searchEngine.id)
            .putString(KEY_LANGUAGE_TAG, settings.languageTag)
            .apply()
    }

    // --- Privacy Shield Counters ---

    fun getTotalAdsBlocked(): Long = prefs.getLong(KEY_TOTAL_ADS_BLOCKED, 0L)

    fun incrementAdsBlocked(delta: Long = 1L) {
        if (delta <= 0L) return
        prefs.edit().putLong(KEY_TOTAL_ADS_BLOCKED, getTotalAdsBlocked() + delta).apply()
    }

    fun getTotalHttpsUpgrades(): Long = prefs.getLong(KEY_TOTAL_HTTPS_UPGRADES, 0L)

    fun incrementHttpsUpgrades(delta: Long = 1L) {
        if (delta <= 0L) return
        prefs.edit().putLong(KEY_TOTAL_HTTPS_UPGRADES, getTotalHttpsUpgrades() + delta).apply()
    }

    fun resetPrivacyStats() {
        prefs.edit()
            .putLong(KEY_TOTAL_ADS_BLOCKED, 0L)
            .putLong(KEY_TOTAL_HTTPS_UPGRADES, 0L)
            .apply()
    }

    // --- Bookmarks ---

    fun getBookmarks(): List<Bookmark> {
        val raw = prefs.getString(KEY_BOOKMARKS, null)
        if (raw.isNullOrBlank()) {
            return defaultBookmarks().also { saveBookmarks(it) }
        }
        return parseArray(raw) { obj ->
            Bookmark(
                id = obj.optString("id"),
                title = obj.optString("title"),
                url = obj.optString("url"),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }

    fun isBookmarked(url: String): Boolean =
        getBookmarks().any { it.url.equals(url, ignoreCase = true) }

    fun toggleBookmark(title: String, url: String): Boolean {
        val list = getBookmarks().toMutableList()
        val existingIdx = list.indexOfFirst { it.url.equals(url, ignoreCase = true) }
        return if (existingIdx >= 0) {
            list.removeAt(existingIdx)
            saveBookmarks(list)
            false
        } else {
            val cleanTitle = title.ifBlank { url }
            list.add(0, Bookmark(title = cleanTitle, url = url))
            saveBookmarks(list)
            true
        }
    }

    fun removeBookmark(id: String) {
        val updated = getBookmarks().filterNot { it.id == id }
        saveBookmarks(updated)
    }

    private fun saveBookmarks(items: List<Bookmark>) {
        val arr = JSONArray()
        items.forEach { b ->
            arr.put(
                JSONObject()
                    .put("id", b.id)
                    .put("title", b.title)
                    .put("url", b.url)
                    .put("createdAt", b.createdAt)
            )
        }
        prefs.edit().putString(KEY_BOOKMARKS, arr.toString()).apply()
    }

    private fun defaultBookmarks(): List<Bookmark> = listOf(
        Bookmark(title = "DuckDuckGo", url = "https://duckduckgo.com/"),
        Bookmark(title = "Wikipedia", url = "https://ar.wikipedia.org/"),
        Bookmark(title = "GitHub", url = "https://github.com/"),
        Bookmark(title = "BBC Arabic", url = "https://www.bbc.com/arabic")
    )

    // --- History ---

    fun getHistory(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return parseArray(raw) { obj ->
            HistoryEntry(
                id = obj.optString("id"),
                title = obj.optString("title"),
                url = obj.optString("url"),
                visitedAt = obj.optLong("visitedAt", System.currentTimeMillis())
            )
        }
    }

    fun addHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("barq://")) return
        val list = getHistory().toMutableList()
        // Deduplicate most recent identical URL to keep history tidy.
        if (list.isNotEmpty() && list.first().url == url) {
            list[0] = list[0].copy(
                title = title.ifBlank { list[0].title.ifBlank { url } },
                visitedAt = System.currentTimeMillis()
            )
        } else {
            list.removeAll { it.url == url }
            list.add(0, HistoryEntry(title = title.ifBlank { url }, url = url))
        }
        if (list.size > MAX_HISTORY_ITEMS) {
            saveHistory(list.take(MAX_HISTORY_ITEMS))
        } else {
            saveHistory(list)
        }
    }

    fun removeHistoryItem(id: String) {
        saveHistory(getHistory().filterNot { it.id == id })
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private fun saveHistory(items: List<HistoryEntry>) {
        val arr = JSONArray()
        items.forEach { h ->
            arr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("title", h.title)
                    .put("url", h.url)
                    .put("visitedAt", h.visitedAt)
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    // --- Downloads ---

    fun getDownloads(): List<DownloadEntry> {
        val raw = prefs.getString(KEY_DOWNLOADS, null) ?: return emptyList()
        return parseArray(raw) { obj ->
            val riskName = obj.optString("risk", DownloadRisk.LOW.name)
            val risk = runCatching { DownloadRisk.valueOf(riskName) }.getOrDefault(DownloadRisk.LOW)
            DownloadEntry(
                id = obj.optString("id"),
                systemDownloadId = obj.optLong("systemDownloadId", -1L),
                fileName = obj.optString("fileName"),
                url = obj.optString("url"),
                mimeType = obj.optString("mimeType"),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                risk = risk,
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }

    fun addDownload(entry: DownloadEntry) {
        val list = getDownloads().toMutableList()
        list.add(0, entry)
        saveDownloads(list.take(MAX_DOWNLOAD_ITEMS))
    }

    fun removeDownload(id: String) {
        saveDownloads(getDownloads().filterNot { it.id == id })
    }

    fun clearDownloads() {
        prefs.edit().remove(KEY_DOWNLOADS).apply()
    }

    private fun saveDownloads(items: List<DownloadEntry>) {
        val arr = JSONArray()
        items.forEach { d ->
            arr.put(
                JSONObject()
                    .put("id", d.id)
                    .put("systemDownloadId", d.systemDownloadId)
                    .put("fileName", d.fileName)
                    .put("url", d.url)
                    .put("mimeType", d.mimeType)
                    .put("sizeBytes", d.sizeBytes)
                    .put("risk", d.risk.name)
                    .put("createdAt", d.createdAt)
            )
        }
        prefs.edit().putString(KEY_DOWNLOADS, arr.toString()).apply()
    }

    private inline fun <T> parseArray(raw: String, mapper: (JSONObject) -> T): List<T> {
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<T>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                out.add(mapper(obj))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val PREFS_NAME = "barq_browser_store"
        private const val KEY_AD_BLOCKER = "ad_blocker_enabled"
        private const val KEY_FORCE_HTTPS = "force_https"
        private const val KEY_BLOCK_3P_COOKIES = "block_3p_cookies"
        private const val KEY_JS_ENABLED = "js_enabled"
        private const val KEY_DNT = "send_dnt"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_LANGUAGE_TAG = "language_tag"
        private const val KEY_TOTAL_ADS_BLOCKED = "total_ads_blocked"
        private const val KEY_TOTAL_HTTPS_UPGRADES = "total_https_upgrades"
        private const val KEY_BOOKMARKS = "bookmarks_json"
        private const val KEY_HISTORY = "history_json"
        private const val KEY_DOWNLOADS = "downloads_json"
        private const val MAX_HISTORY_ITEMS = 300
        private const val MAX_DOWNLOAD_ITEMS = 100
    }
}
