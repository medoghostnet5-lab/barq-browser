package com.barq.browser

import com.barq.browser.security.AdBlocker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class AdBlockerTest {

    private fun blockerWithSampleList(): AdBlocker {
        val sample = """
            # comment line
            doubleclick.net
            googlesyndication.com
            coinhive.com
            hotjar.com
        """.trimIndent()
        return AdBlocker().apply {
            loadFromStream(ByteArrayInputStream(sample.toByteArray(Charsets.UTF_8)))
        }
    }

    @Test
    fun loadsDomainsIgnoringCommentsAndBlankLines() {
        val blocker = blockerWithSampleList()
        assertEquals(4, blocker.domainCount())
    }

    @Test
    fun blocksExactAndSubdomains() {
        val blocker = blockerWithSampleList()
        assertTrue(blocker.shouldBlock("https://doubleclick.net/pixel", "example.com"))
        assertTrue(blocker.shouldBlock("https://stats.g.doubleclick.net/r/collect", "news.org"))
        assertTrue(blocker.shouldBlock("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "blog.net"))
        assertTrue(blocker.shouldBlock("https://coinhive.com/lib/coinhive.min.js", "site.com"))
    }

    @Test
    fun blocksThirdPartyTrackerPrefixAndPaths() {
        val blocker = blockerWithSampleList()
        assertTrue(blocker.shouldBlock("https://analytics.vendor.io/collect.js", "mysite.com"))
        assertTrue(blocker.shouldBlock("https://cdn.other.net/scripts/fbevents.js", "mysite.com"))
    }

    @Test
    fun allowsNormalFirstPartyAndAllowlistedRequests() {
        val blocker = blockerWithSampleList()
        assertFalse(blocker.shouldBlock("https://analytics.mysite.com/app.js", "mysite.com"))
        assertFalse(blocker.shouldBlock("https://ar.wikipedia.org/wiki/Main_Page", "ar.wikipedia.org"))
        assertFalse(blocker.shouldBlock("https://duckduckgo.com/?q=barq", "duckduckgo.com"))
        assertFalse(blocker.shouldBlock("https://example.com/images/logo.png", "example.com"))
    }
}
