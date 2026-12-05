package com.example.network

import com.example.config.ArstarcomConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

fun interface HttpGetFetcher {
    @Throws(IOException::class)
    fun get(url: String): Pair<Int, String>
}

object DefaultHttpGetFetcher : HttpGetFetcher {
    override fun get(url: String): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ARSTARCOM-Android/2.0")
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            connection.disconnect()
        }
    }
}

class ArstarcomBackendClient(
    private val baseUrl: String = ArstarcomConfig.baseUrl,
    private val fetcher: HttpGetFetcher = DefaultHttpGetFetcher
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchLiveSnapshot(): Result<LiveProductionSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            coroutineScope {
                val cleanBase = baseUrl.trimEnd('/')
                val healthDeferred = async { fetchJson<ProductionHealthResponse>("$cleanBase/api/health") }
                val mcpDeferred = async { runCatching { fetchJson<McpHealthResponse>("$cleanBase/api/mcp/health") }.getOrNull() }
                val oauthDeferred = async {
                    runCatching {
                        fetchJson<OAuthServerMetadata>("$cleanBase/.well-known/oauth-authorization-server")
                    }.getOrNull()
                }

                LiveProductionSnapshot(
                    baseUrl = cleanBase,
                    health = healthDeferred.await(),
                    mcp = mcpDeferred.await(),
                    oauth = oauthDeferred.await(),
                    fetchedAtEpochMs = System.currentTimeMillis()
                )
            }
        }
    }

    private inline fun <reified T> fetchJson(url: String): T {
        val (statusCode, body) = fetcher.get(url)
        if (statusCode !in 200..299) {
            throw IOException("HTTP $statusCode from $url")
        }
        return json.decodeFromString(body)
    }
}
