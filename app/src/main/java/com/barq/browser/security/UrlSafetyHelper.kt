package com.barq.browser.security

import com.barq.browser.model.SearchEngine
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

sealed class NavigationTarget {
    data class WebUrl(val url: String, val upgradedFromHttp: Boolean) : NavigationTarget()
    data class BlockedScheme(val rawInput: String, val scheme: String) : NavigationTarget()
    object Home : NavigationTarget()
}

/**
 * Pure JVM helper for URL parsing, search query resolution, HTTPS enforcement,
 * local development host detection, and dangerous URI scheme filtering.
 */
object UrlSafetyHelper {

    const val HOME_URL = "barq://home"

    private val dangerousSchemes = setOf(
        "javascript",
        "vbscript",
        "file",
        "content",
        "data"
    )

    private val externalAppSchemes = setOf(
        "intent",
        "market",
        "tel",
        "mailto",
        "sms",
        "geo"
    )

    private val domainRegex = Regex(
        """^(?:[a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}(?::\d{1,5})?(?:/.*)?$"""
    )

    private val ipv4Regex = Regex(
        """^(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}(?::\d{1,5})?(?:/.*)?$"""
    )

    fun resolveInput(
        rawInput: String,
        searchEngine: SearchEngine,
        forceHttps: Boolean
    ): NavigationTarget {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.equals(HOME_URL, ignoreCase = true)) {
            return NavigationTarget.Home
        }

        val schemeMatch = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*):""").find(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase(Locale.ROOT)
            if (scheme in dangerousSchemes) {
                return NavigationTarget.BlockedScheme(trimmed, scheme)
            }
            if (scheme == "http") {
                val host = extractHost(trimmed)
                return if (forceHttps && host != null && !isLocalHost(host)) {
                    val upgraded = "https://" + trimmed.substring(7)
                    NavigationTarget.WebUrl(upgraded, upgradedFromHttp = true)
                } else {
                    NavigationTarget.WebUrl(trimmed, upgradedFromHttp = false)
                }
            }
            if (scheme == "https") {
                return NavigationTarget.WebUrl(trimmed, upgradedFromHttp = false)
            }
            // Any unknown scheme with "host:port" pattern (like localhost:8080) should be treated as host.
            val looksLikeHostPort = trimmed.startsWith("localhost:", ignoreCase = true) ||
                ipv4Regex.matches(trimmed) || domainRegex.matches(trimmed)
            if (!looksLikeHostPort) {
                return NavigationTarget.BlockedScheme(trimmed, scheme)
            }
        }

        val noSpaces = !trimmed.any { it.isWhitespace() }
        val looksLikeLocalHost = trimmed.equals("localhost", ignoreCase = true) ||
            trimmed.startsWith("localhost:", ignoreCase = true) ||
            trimmed.startsWith("localhost/", ignoreCase = true)

        if (noSpaces && (looksLikeLocalHost || ipv4Regex.matches(trimmed))) {
            return NavigationTarget.WebUrl("http://$trimmed", upgradedFromHttp = false)
        }

        if (noSpaces && domainRegex.matches(trimmed)) {
            val scheme = if (forceHttps) "https://" else "http://"
            return NavigationTarget.WebUrl("$scheme$trimmed", upgradedFromHttp = false)
        }

        val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
        val searchUrl = searchEngine.searchUrlTemplate.replace("%s", encoded)
        return NavigationTarget.WebUrl(searchUrl, upgradedFromHttp = false)
    }

    fun upgradeToHttpsIfNeeded(url: String, forceHttps: Boolean, allowedHttpHosts: Set<String>): Pair<String, Boolean> {
        if (!forceHttps || !url.startsWith("http://", ignoreCase = true)) {
            return url to false
        }
        val host = extractHost(url)?.lowercase(Locale.ROOT) ?: return url to false
        if (isLocalHost(host) || host in allowedHttpHosts) {
            return url to false
        }
        return ("https://" + url.substring(7)) to true
    }

    fun isDangerousScheme(url: String): Boolean {
        val scheme = extractScheme(url) ?: return false
        return scheme in dangerousSchemes
    }

    fun isExternalAppScheme(url: String): Boolean {
        val scheme = extractScheme(url) ?: return false
        return scheme in externalAppSchemes
    }

    fun isHttpInsecure(url: String): Boolean {
        if (!url.startsWith("http://", ignoreCase = true)) return false
        val host = extractHost(url) ?: return true
        return !isLocalHost(host)
    }

    fun isHttps(url: String): Boolean = url.startsWith("https://", ignoreCase = true)

    fun extractHost(url: String): String? {
        return try {
            URI(url).host?.lowercase(Locale.ROOT)?.trimEnd('.')
        } catch (_: Exception) {
            null
        }
    }

    fun extractScheme(url: String): String? {
        return try {
            URI(url).scheme?.lowercase(Locale.ROOT)
        } catch (_: Exception) {
            val idx = url.indexOf(':')
            if (idx > 0) url.substring(0, idx).lowercase(Locale.ROOT) else null
        }
    }

    fun isLocalHost(host: String): Boolean {
        val normalized = host.lowercase(Locale.ROOT).trimEnd('.')
        return normalized == "localhost" ||
            normalized == "127.0.0.1" ||
            normalized == "10.0.2.2" ||
            normalized.startsWith("192.168.") ||
            normalized.startsWith("10.") ||
            normalized.endsWith(".local")
    }

    fun displayHostOrUrl(url: String): String {
        if (url == HOME_URL || url.isBlank()) return ""
        return extractHost(url)?.removePrefix("www.") ?: url
    }
}
