package com.arstarcom.mobile.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal, dependency-free HTTP transport shared by the native repository layer.
 * Tests inject an [HttpGateway] so every parsing/auth path is exercised on the JVM
 * without network access, while production uses [HttpURLConnection].
 */
/** Response status, body and (lower-cased) headers — cookies and redirects matter. */
data class HttpResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap()
) {
    val isSuccess: Boolean get() = statusCode in 200..299
}

data class HttpFormField(val name: String, val value: String)

data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val formFields: List<HttpFormField>? = null
)

interface HttpGateway {
    @Throws(IOException::class)
    fun execute(request: HttpRequest): HttpResponse
}

object UrlConnectionHttpGateway : HttpGateway {
    private const val TIMEOUT_MS = 20_000

    override fun execute(request: HttpRequest): HttpResponse {
        val connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
            requestMethod = request.method
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ARSTARCOM-Android/3.0 (native)")
            request.headers.forEach { (key, value) -> setRequestProperty(key, value) }
            if (request.formFields != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
            } else if (request.body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (request.formFields != null) {
                val encoded = request.formFields.joinToString("&") { field ->
                    "${encode(field.name)}=${encode(field.value)}"
                }
                connection.outputStream.use { it.write(encoded.toByteArray(Charsets.UTF_8)) }
            } else if (request.body != null) {
                connection.outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val headers = buildMap {
                connection.headerFields.forEach { (name, values) ->
                    if (name != null && !values.isNullOrEmpty()) {
                        put(name.lowercase(), values.joinToString("\n"))
                    }
                }
            }
            HttpResponse(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty(), headers)
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())
}

/** Case-insensitive header lookup; [HttpResponse.headers] keys are already lower-case. */
internal fun HttpResponse.header(name: String): String? = headers[name.lowercase()]

class ApiFailure(
    val statusCode: Int,
    val apiMessage: String,
    val body: String = ""
) : Exception(apiMessage) {
    override val message: String get() = apiMessage
}

internal val ApiJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    encodeDefaults = true
}

/**
 * Thin typed JSON helpers: every response is decoded strictly enough to
 * distinguish "empty body", "HTML error page" and "valid JSON" without
 * swallowing real failures.
 */
internal fun JsonObject.stringOrNull(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()

internal fun JsonObject.objOrNull(key: String): JsonObject? =
    runCatching { this[key]?.jsonObject }.getOrNull()

internal fun JsonObject.hasKey(key: String): Boolean = this.containsKey(key)

internal fun errorMessageFromBody(body: String, fallback: String): String {
    if (body.isBlank()) return fallback
    return runCatching {
        val obj = ApiJson.parseToJsonElement(body).jsonObject
        obj["error_description"].toStringOrNull()
            ?: obj["message"].toStringOrNull()
            ?: obj["error"].toStringOrNull()
            ?: fallback
    }.getOrDefault(fallback)
}

private fun kotlinx.serialization.json.JsonElement?.toStringOrNull(): String? =
    runCatching { this?.jsonPrimitive?.content }.getOrNull()?.takeIf { it.isNotBlank() }
