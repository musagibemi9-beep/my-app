package com.example.web

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.example.config.ArstarcomConfig
import java.io.IOException
import java.util.Base64

data class ValidatedExportPayload(
    val filename: String,
    val mimeType: String,
    val bytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ValidatedExportPayload) return false
        return filename == other.filename && mimeType == other.mimeType && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = filename.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

sealed interface ExportValidationResult {
    data class Valid(val payload: ValidatedExportPayload) : ExportValidationResult
    data class Rejected(val reason: String) : ExportValidationResult
}

object ExportSecurity {
    const val MAX_EXPORT_BYTES: Int = 20 * 1024 * 1024 // 20 MB decoded cap
    const val MAX_BASE64_CHARS: Int = 28 * 1024 * 1024 // Pre-decode guard (~21 MB)
    private const val MAX_FILENAME_LENGTH = 100

    private val mimeToExtension: Map<String, String> = mapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/webp" to "webp",
        "image/svg+xml" to "svg",
        "application/pdf" to "pdf",
        "application/json" to "json",
        "text/plain" to "txt",
        "text/csv" to "csv"
    )

    val allowedMimeTypes: Set<String> = mimeToExtension.keys

    fun normalizeMimeType(rawMimeType: String?): String? {
        val base = rawMimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()
        return if (base in allowedMimeTypes) base else null
    }

    fun sanitizeFilename(rawName: String?, validatedMimeType: String): String {
        val ext = mimeToExtension[validatedMimeType] ?: "bin"
        val stripped = rawName
            .orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("..", "")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_', '-', ' ')
            .take(MAX_FILENAME_LENGTH)

        val safeBase = if (stripped.isBlank()) "arstarcom_export" else stripped
        return if (safeBase.lowercase().endsWith(".$ext")) {
            safeBase
        } else {
            val withoutBadExt = safeBase.substringBeforeLast('.', safeBase).ifBlank { "arstarcom_export" }
            "${withoutBadExt.take(MAX_FILENAME_LENGTH - ext.length - 1)}.$ext"
        }
    }

    fun validateExportRequest(
        pageUrl: String?,
        isMainFrame: Boolean,
        configuredBaseUrl: String = ArstarcomConfig.baseUrl,
        rawFilename: String?,
        rawMimeType: String?,
        rawBase64: String?
    ): ExportValidationResult {
        if (!isMainFrame) {
            return ExportValidationResult.Rejected("Export bridge is restricted to the main frame.")
        }
        if (!ArstarcomConfig.isExactTrustedAppOrigin(pageUrl, configuredBaseUrl)) {
            return ExportValidationResult.Rejected("Export blocked: untrusted origin.")
        }

        val mimeType = normalizeMimeType(rawMimeType)
            ?: return ExportValidationResult.Rejected("Unsupported export file type: ${rawMimeType ?: "unknown"}")

        val cleanBase64 = rawBase64
            ?.substringAfter("base64,", rawBase64)
            ?.replace("\n", "")
            ?.replace("\r", "")
            ?.trim()
            .orEmpty()

        if (cleanBase64.isEmpty()) {
            return ExportValidationResult.Rejected("Export payload is empty.")
        }
        if (cleanBase64.length > MAX_BASE64_CHARS) {
            return ExportValidationResult.Rejected("Export exceeds 20 MB safety limit.")
        }

        val decoded = runCatching { Base64.getDecoder().decode(cleanBase64) }.getOrElse {
            return ExportValidationResult.Rejected("Malformed base64 export payload.")
        }
        if (decoded.isEmpty()) {
            return ExportValidationResult.Rejected("Export file is empty.")
        }
        if (decoded.size > MAX_EXPORT_BYTES) {
            return ExportValidationResult.Rejected("Export exceeds 20 MB safety limit.")
        }

        val safeName = sanitizeFilename(rawFilename, mimeType)
        return ExportValidationResult.Valid(
            ValidatedExportPayload(
                filename = safeName,
                mimeType = mimeType,
                bytes = decoded
            )
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun saveToDownloadsApi29Plus(
        context: Context,
        payload: ValidatedExportPayload
    ): Result<String> = runCatching {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, payload.filename)
            put(MediaStore.Downloads.MIME_TYPE, payload.mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create file in Downloads.")
        try {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(payload.bytes)
                stream.flush()
            } ?: throw IOException("Unable to open Downloads output stream.")

            val publish = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, publish, null, null)
            payload.filename
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
