package com.barq.browser.security

import com.barq.browser.model.DownloadRisk
import java.net.URLDecoder
import java.util.Locale

data class DownloadAssessment(
    val sanitizedFileName: String,
    val extension: String,
    val risk: DownloadRisk
)

/**
 * Classifies download risk by extension and MIME type and sanitizes filenames
 * to prevent path traversal or misleading control characters.
 */
object DownloadSecurityHelper {

    private val highRiskExtensions = setOf(
        "apk", "xapk", "apkm", "apks",
        "exe", "msi", "bat", "cmd", "com", "scr", "pif",
        "sh", "bash", "ps1", "vbs", "vbe", "js", "jse", "wsf",
        "jar", "dex", "so", "dmg", "pkg", "deb", "rpm", "appimage",
        "hta", "reg", "lnk"
    )

    private val mediumRiskExtensions = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso",
        "docm", "xlsm", "pptm", "dotm", "xltm", "potm",
        "html", "htm", "svg", "xml"
    )

    private val highRiskMimeTokens = listOf(
        "vnd.android.package-archive",
        "x-msdownload",
        "x-msdos-program",
        "x-executable",
        "x-sh",
        "x-shellscript",
        "java-archive",
        "x-dosexec"
    )

    private val mediumRiskMimeTokens = listOf(
        "application/zip",
        "x-rar-compressed",
        "x-7z-compressed",
        "macroenabled"
    )

    fun assess(
        url: String,
        contentDisposition: String?,
        mimeType: String?
    ): DownloadAssessment {
        val rawName = guessFileName(url, contentDisposition, mimeType)
        val safeName = sanitizeFileName(rawName)
        val ext = safeName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = (mimeType ?: "").lowercase(Locale.ROOT)

        val risk = when {
            ext in highRiskExtensions || highRiskMimeTokens.any { mime.contains(it) } -> DownloadRisk.HIGH
            ext in mediumRiskExtensions || mediumRiskMimeTokens.any { mime.contains(it) } -> DownloadRisk.MEDIUM
            else -> DownloadRisk.LOW
        }

        return DownloadAssessment(
            sanitizedFileName = safeName,
            extension = ext,
            risk = risk
        )
    }

    fun sanitizeFileName(raw: String): String {
        val decoded = try {
            URLDecoder.decode(raw, Charsets.UTF_8.name())
        } catch (_: Exception) {
            raw
        }
        val baseOnly = decoded
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("""[\r\n\t\u0000-\u001F\u007F<>:"|?*]"""), "_")
            .trim()
            .trimStart('.')

        if (baseOnly.isEmpty()) return "download.bin"
        return if (baseOnly.length > 120) {
            val ext = baseOnly.substringAfterLast('.', "")
            if (ext.isNotEmpty() && ext.length <= 10) {
                baseOnly.take(120 - ext.length - 1) + "." + ext
            } else {
                baseOnly.take(120)
            }
        } else {
            baseOnly
        }
    }

    private fun guessFileName(url: String, contentDisposition: String?, mimeType: String?): String {
        if (!contentDisposition.isNullOrBlank()) {
            val utf8Match = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')([^;\r\n]+)""")
                .find(contentDisposition)
            if (utf8Match != null) {
                val candidate = utf8Match.groupValues[1].trim().trim('"')
                if (candidate.isNotEmpty()) return candidate
            }
            val plainMatch = Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (plainMatch != null) {
                val candidate = plainMatch.groupValues[1].trim()
                if (candidate.isNotEmpty()) return candidate
            }
        }

        val pathPart = url.substringBefore('#').substringBefore('?')
        val lastSegment = pathPart.substringAfterLast('/')
        if (lastSegment.isNotBlank() && lastSegment != pathPart && lastSegment.contains('.')) {
            return lastSegment
        }

        val extFromMime = when ((mimeType ?: "").substringBefore(';').trim().lowercase(Locale.ROOT)) {
            "application/pdf" -> "pdf"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "application/vnd.android.package-archive" -> "apk"
            "application/zip" -> "zip"
            "text/plain" -> "txt"
            "audio/mpeg" -> "mp3"
            "video/mp4" -> "mp4"
            else -> "bin"
        }
        return "download.$extFromMime"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }
}
