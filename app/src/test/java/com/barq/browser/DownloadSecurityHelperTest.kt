package com.barq.browser

import com.barq.browser.model.DownloadRisk
import com.barq.browser.security.DownloadSecurityHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DownloadSecurityHelperTest {

    @Test
    fun flagsExecutableAndInstallerFilesAsHighRisk() {
        val apk = DownloadSecurityHelper.assess(
            url = "https://example.com/files/app-release.apk",
            contentDisposition = null,
            mimeType = "application/vnd.android.package-archive"
        )
        assertEquals(DownloadRisk.HIGH, apk.risk)
        assertEquals("app-release.apk", apk.sanitizedFileName)

        val exe = DownloadSecurityHelper.assess(
            url = "https://example.com/setup.exe",
            contentDisposition = null,
            mimeType = "application/octet-stream"
        )
        assertEquals(DownloadRisk.HIGH, exe.risk)
    }

    @Test
    fun flagsArchivesAsMediumAndPdfAsLow() {
        val zip = DownloadSecurityHelper.assess(
            url = "https://example.com/archive.zip",
            contentDisposition = null,
            mimeType = "application/zip"
        )
        assertEquals(DownloadRisk.MEDIUM, zip.risk)

        val pdf = DownloadSecurityHelper.assess(
            url = "https://example.com/report.pdf",
            contentDisposition = null,
            mimeType = "application/pdf"
        )
        assertEquals(DownloadRisk.LOW, pdf.risk)
    }

    @Test
    fun sanitizesPathTraversalAndControlCharacters() {
        val safe = DownloadSecurityHelper.sanitizeFileName("../../evil\r\nname?.apk")
        assertFalse(safe.contains(".."))
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains("\r"))
        assertFalse(safe.contains("?"))
    }

    @Test
    fun parsesUtf8ContentDispositionAndFormatsBytes() {
        val assessed = DownloadSecurityHelper.assess(
            url = "https://example.com/download?id=42",
            contentDisposition = "attachment; filename*=UTF-8''%D9%85%D9%84%D9%81.pdf",
            mimeType = "application/pdf"
        )
        assertEquals("ملف.pdf", assessed.sanitizedFileName)
        assertEquals("2.0 MB", DownloadSecurityHelper.formatBytes(2L * 1024L * 1024L))
        assertEquals("—", DownloadSecurityHelper.formatBytes(-1L))
    }
}
