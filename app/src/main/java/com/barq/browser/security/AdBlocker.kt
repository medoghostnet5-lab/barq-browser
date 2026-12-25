package com.barq.browser.security

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URI
import java.util.Locale

/**
 * Fast, lightweight host- and path-based ad, tracker, and cryptominer blocker.
 * Thread-safe after loading; uses exact + parent-domain suffix lookup in O(labels).
 */
class AdBlocker(initialDomains: Set<String> = emptySet()) {

    @Volatile
    private var blockedDomains: Set<String> = initialDomains.mapTo(HashSet()) { it.lowercase(Locale.ROOT).trim() }

    private val blockedPathTokens = listOf(
        "/pagead/",
        "/pagead2/",
        "/adserver/",
        "/ads/js/",
        "/ad_status.",
        "/doubleclick/",
        "/track/pixel",
        "/tracking/pixel",
        "/telemetry/event",
        "/analytics.js",
        "/gtag/js",
        "/fbevents.js",
        "/prebid.js",
        "/popunder"
    )

    private val hostKeywordPrefixes = listOf(
        "ads.",
        "ad.",
        "adserver.",
        "analytics.",
        "tracker.",
        "tracking.",
        "telemetry.",
        "metrics.",
        "pixel."
    )

    private val allowlistedHosts = setOf(
        "localhost",
        "127.0.0.1",
        "10.0.2.2",
        "duckduckgo.com",
        "search.brave.com",
        "www.google.com",
        "accounts.google.com",
        "github.com",
        "wikipedia.org",
        "ar.wikipedia.org",
        "en.wikipedia.org"
    )

    fun loadFromStream(stream: InputStream) {
        val loaded = HashSet<String>(512)
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            reader.forEachLine { rawLine ->
                val line = rawLine.substringBefore('#').trim().lowercase(Locale.ROOT)
                if (line.isNotEmpty() && !line.contains(' ') && line.contains('.')) {
                    loaded.add(line)
                }
            }
        }
        blockedDomains = loaded
    }

    fun domainCount(): Int = blockedDomains.size

    fun shouldBlock(url: String, pageHost: String? = null): Boolean {
        if (url.isBlank()) return false
        val parsed = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }

        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false

        val host = parsed.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        if (host in allowlistedHosts) return false

        val normalizedPageHost = pageHost?.lowercase(Locale.ROOT)?.trimEnd('.')
        val isFirstParty = normalizedPageHost != null &&
            (host == normalizedPageHost || host.endsWith(".$normalizedPageHost"))

        // 1. Exact and parent-domain match against blocklist (applies to all requests).
        if (isHostBlocked(host)) {
            return true
        }

        // 2. Third-party heuristic on known tracking subdomain prefixes.
        if (!isFirstParty && hostKeywordPrefixes.any { host.startsWith(it) }) {
            return true
        }

        // 3. Common third-party ad/tracker script path signatures.
        val path = (parsed.rawPath ?: "").lowercase(Locale.ROOT)
        if (!isFirstParty && blockedPathTokens.any { path.contains(it) }) {
            return true
        }

        return false
    }

    fun isHostBlocked(rawHost: String): Boolean {
        val domains = blockedDomains
        if (domains.isEmpty()) return false
        var candidate = rawHost.lowercase(Locale.ROOT).trimEnd('.')
        while (candidate.isNotEmpty()) {
            if (candidate in domains) return true
            val dot = candidate.indexOf('.')
            if (dot < 0 || dot == candidate.length - 1) break
            candidate = candidate.substring(dot + 1)
        }
        return false
    }
}
