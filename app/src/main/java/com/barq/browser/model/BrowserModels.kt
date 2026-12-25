package com.barq.browser.model

import java.util.UUID

enum class SearchEngine(
    val id: String,
    val displayName: String,
    val searchUrlTemplate: String,
    val homeUrl: String
) {
    DUCKDUCKGO(
        id = "duckduckgo",
        displayName = "DuckDuckGo",
        searchUrlTemplate = "https://duckduckgo.com/?q=%s",
        homeUrl = "https://duckduckgo.com/"
    ),
    BRAVE(
        id = "brave",
        displayName = "Brave Search",
        searchUrlTemplate = "https://search.brave.com/search?q=%s",
        homeUrl = "https://search.brave.com/"
    ),
    GOOGLE(
        id = "google",
        displayName = "Google",
        searchUrlTemplate = "https://www.google.com/search?q=%s",
        homeUrl = "https://www.google.com/"
    ),
    STARTPAGE(
        id = "startpage",
        displayName = "Startpage",
        searchUrlTemplate = "https://www.startpage.com/sp/search?query=%s",
        homeUrl = "https://www.startpage.com/"
    );

    companion object {
        fun fromId(id: String?): SearchEngine =
            entries.firstOrNull { it.id == id } ?: DUCKDUCKGO
    }
}

enum class ConnectionState {
    HOME,
    SECURE_HTTPS,
    INSECURE_HTTP,
    SSL_ERROR
}

enum class DownloadRisk {
    LOW,
    MEDIUM,
    HIGH
}

data class Bookmark(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class DownloadEntry(
    val id: String = UUID.randomUUID().toString(),
    val systemDownloadId: Long,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val sizeBytes: Long,
    val risk: DownloadRisk,
    val createdAt: Long = System.currentTimeMillis()
)

data class BrowserSettings(
    val adBlockerEnabled: Boolean = true,
    val forceHttps: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val javascriptEnabled: Boolean = true,
    val sendDoNotTrack: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val languageTag: String = "" // "" = system default, "ar", "en"
)

data class QuickShortcut(
    val title: String,
    val url: String,
    val monogram: String,
    val accentHex: String
)

data class BrowserTabSummary(
    val id: String,
    val title: String,
    val url: String,
    val isIncognito: Boolean,
    val isActive: Boolean,
    val blockedCount: Int,
    val connectionState: ConnectionState
)
