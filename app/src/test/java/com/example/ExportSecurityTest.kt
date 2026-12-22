package com.example

import com.example.web.ExportSecurity
import com.example.web.ExportValidationResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ExportSecurityTest {

    private val prodBase = "https://arstarcom.vercel.app"
    private val validPage = "$prodBase/dashboard/design-studio"
    private val validBase64 = Base64.getEncoder().encodeToString("PNG_DATA".toByteArray())

    @Test
    fun `validateExportRequest accepts valid main-frame exact-origin export`() {
        val result = ExportSecurity.validateExportRequest(
            pageUrl = validPage,
            isMainFrame = true,
            configuredBaseUrl = prodBase,
            rawFilename = "campaign_banner.png",
            rawMimeType = "image/png; charset=utf-8",
            rawBase64 = "data:image/png;base64,$validBase64"
        )

        assertTrue(result is ExportValidationResult.Valid)
        val payload = (result as ExportValidationResult.Valid).payload
        assertEquals("campaign_banner.png", payload.filename)
        assertEquals("image/png", payload.mimeType)
        assertArrayEquals("PNG_DATA".toByteArray(), payload.bytes)
    }

    @Test
    fun `validateExportRequest rejects non-main-frame calls`() {
        val result = ExportSecurity.validateExportRequest(
            pageUrl = validPage,
            isMainFrame = false,
            configuredBaseUrl = prodBase,
            rawFilename = "banner.png",
            rawMimeType = "image/png",
            rawBase64 = validBase64
        )
        assertTrue(result is ExportValidationResult.Rejected)
        assertTrue((result as ExportValidationResult.Rejected).reason.contains("main frame", ignoreCase = true))
    }

    @Test
    fun `validateExportRequest rejects untrusted origins, http scheme, subdomain spoofing, and custom ports`() {
        val untrustedUrls = listOf(
            "http://arstarcom.vercel.app/dashboard/design-studio",
            "https://evil.arstarcom.vercel.app/dashboard/design-studio",
            "https://arstarcom.vercel.app.evil.com/dashboard/design-studio",
            "https://arstarcom.vercel.app:8443/dashboard/design-studio",
            "https://www.canva.com/design",
            "about:blank",
            null
        )

        untrustedUrls.forEach { badUrl ->
            val result = ExportSecurity.validateExportRequest(
                pageUrl = badUrl,
                isMainFrame = true,
                configuredBaseUrl = prodBase,
                rawFilename = "banner.png",
                rawMimeType = "image/png",
                rawBase64 = validBase64
            )
            assertTrue("Expected rejection for origin: $badUrl", result is ExportValidationResult.Rejected)
        }
    }

    @Test
    fun `validateExportRequest rejects disallowed MIME types`() {
        val badMimes = listOf(
            "application/vnd.android.package-archive",
            "text/html",
            "application/javascript",
            "application/x-msdownload",
            "",
            null
        )
        badMimes.forEach { mime ->
            assertNull("Expected null normalized MIME for $mime", ExportSecurity.normalizeMimeType(mime))
            val result = ExportSecurity.validateExportRequest(
                pageUrl = validPage,
                isMainFrame = true,
                configuredBaseUrl = prodBase,
                rawFilename = "payload.apk",
                rawMimeType = mime,
                rawBase64 = validBase64
            )
            assertTrue("Expected rejection for MIME: $mime", result is ExportValidationResult.Rejected)
        }
    }

    @Test
    fun `validateExportRequest enforces 20 MB size cap and rejects empty or malformed base64`() {
        val emptyResult = ExportSecurity.validateExportRequest(
            pageUrl = validPage,
            isMainFrame = true,
            configuredBaseUrl = prodBase,
            rawFilename = "empty.png",
            rawMimeType = "image/png",
            rawBase64 = "   "
        )
        assertTrue(emptyResult is ExportValidationResult.Rejected)

        val malformedResult = ExportSecurity.validateExportRequest(
            pageUrl = validPage,
            isMainFrame = true,
            configuredBaseUrl = prodBase,
            rawFilename = "bad.png",
            rawMimeType = "image/png",
            rawBase64 = "%%%not-valid-base64%%%"
        )
        assertTrue(malformedResult is ExportValidationResult.Rejected)

        val oversizedBytes = ByteArray(ExportSecurity.MAX_EXPORT_BYTES + 1)
        val oversizedBase64 = Base64.getEncoder().encodeToString(oversizedBytes)
        val oversizedResult = ExportSecurity.validateExportRequest(
            pageUrl = validPage,
            isMainFrame = true,
            configuredBaseUrl = prodBase,
            rawFilename = "huge.pdf",
            rawMimeType = "application/pdf",
            rawBase64 = oversizedBase64
        )
        assertTrue(oversizedResult is ExportValidationResult.Rejected)
        assertTrue((oversizedResult as ExportValidationResult.Rejected).reason.contains("20 MB"))
    }

    @Test
    fun `sanitizeFilename strips path traversal, special characters, and forces validated extension`() {
        assertEquals(
            "evil.png",
            ExportSecurity.sanitizeFilename("../../etc/evil.exe", "image/png")
        )
        assertEquals(
            "report_2026.pdf",
            ExportSecurity.sanitizeFilename("C:\\Users\\test\\report 2026.pdf", "application/pdf")
        )
        assertEquals(
            "arstarcom_export.csv",
            ExportSecurity.sanitizeFilename("....////", "text/csv")
        )
        assertEquals(
            "poster.jpg",
            ExportSecurity.sanitizeFilename("poster.html", "image/jpeg")
        )
    }
}
