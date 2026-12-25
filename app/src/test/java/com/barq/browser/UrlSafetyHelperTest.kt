package com.barq.browser

import com.barq.browser.model.SearchEngine
import com.barq.browser.security.NavigationTarget
import com.barq.browser.security.UrlSafetyHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlSafetyHelperTest {

    @Test
    fun upgradesHttpToHttpsWhenForced() {
        val result = UrlSafetyHelper.resolveInput("http://example.com/path", SearchEngine.DUCKDUCKGO, forceHttps = true)
        assertTrue(result is NavigationTarget.WebUrl)
        val web = result as NavigationTarget.WebUrl
        assertEquals("https://example.com/path", web.url)
        assertTrue(web.upgradedFromHttp)
    }

    @Test
    fun keepsLocalHostOnHttp() {
        val result = UrlSafetyHelper.resolveInput("http://127.0.0.1:8080/test", SearchEngine.DUCKDUCKGO, forceHttps = true)
        val web = result as NavigationTarget.WebUrl
        assertEquals("http://127.0.0.1:8080/test", web.url)
        assertFalse(web.upgradedFromHttp)

        val bareLocal = UrlSafetyHelper.resolveInput("localhost:3000", SearchEngine.DUCKDUCKGO, forceHttps = true)
        assertEquals("http://localhost:3000", (bareLocal as NavigationTarget.WebUrl).url)
    }

    @Test
    fun resolvesDomainWithoutSchemeToHttps() {
        val result = UrlSafetyHelper.resolveInput("github.com/trending", SearchEngine.DUCKDUCKGO, forceHttps = true)
        val web = result as NavigationTarget.WebUrl
        assertEquals("https://github.com/trending", web.url)
        assertFalse(web.upgradedFromHttp)
    }

    @Test
    fun resolvesArabicAndEnglishQueriesToSearchEngine() {
        val result = UrlSafetyHelper.resolveInput("أخبار التكنولوجيا", SearchEngine.DUCKDUCKGO, forceHttps = true)
        val web = result as NavigationTarget.WebUrl
        assertTrue(web.url.startsWith("https://duckduckgo.com/?q="))
    }

    @Test
    fun blocksDangerousSchemes() {
        val js = UrlSafetyHelper.resolveInput("javascript:alert(1)", SearchEngine.DUCKDUCKGO, forceHttps = true)
        assertTrue(js is NavigationTarget.BlockedScheme)
        assertEquals("javascript", (js as NavigationTarget.BlockedScheme).scheme)

        assertTrue(UrlSafetyHelper.isDangerousScheme("file:///etc/passwd"))
        assertTrue(UrlSafetyHelper.isExternalAppScheme("intent://scan/#Intent;end"))
        assertFalse(UrlSafetyHelper.isDangerousScheme("https://example.com"))
    }
}
