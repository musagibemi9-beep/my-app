package com.example

import com.example.network.ArstarcomBackendClient
import com.example.network.CheckIndicatorState
import com.example.network.HttpGetFetcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ArstarcomBackendClientTest {

    private val fullHealthJson = """
        {
          "status": "degraded",
          "service": "brandmind",
          "environment": "production",
          "commit": "d517fd221ee69682899562af6f31325ee7fad686",
          "checks": {
            "schema": {"ok": true},
            "brands": {"ok": false},
            "content": {"ok": true},
            "socialAccounts": {"ok": true},
            "learning": {"ok": true},
            "analytics": {"ok": true}
          },
          "workers": [
            {"key": "publishing-processor", "ok": true, "status": "ok", "lastDurationMs": 1019},
            {"key": "production-watchdog", "ok": false, "status": "stale", "lastDurationMs": 8524}
          ],
          "incidents": {"open": 33, "critical": 0, "error": 1, "warning": 32},
          "responseTimeMs": 2326
        }
    """.trimIndent()

    // Hardened production response observed on live commit 0e58eee691
    private val hardenedMinimalDegradedJson = """
        {
          "status": "degraded",
          "service": "brandmind",
          "environment": "production",
          "commit": "0e58eee691a5a53240f0e3067173b609d8c0c1c4",
          "checkedAt": "2026-12-22T09:30:00.000Z"
        }
    """.trimIndent()

    private val sampleMcpJson = """
        {"name":"brandmind","endpoint":"/api/mcp","protocol":"2025-06-18","transport":"streamable-http","status":"ready"}
    """.trimIndent()

    private val sampleOAuthJson = """
        {
          "issuer": "https://arstarcom.vercel.app",
          "authorization_endpoint": "https://arstarcom.vercel.app/oauth/authorize",
          "token_endpoint": "https://arstarcom.vercel.app/oauth/token",
          "scopes_supported": ["brandmind:read", "brandmind:drafts", "brandmind:publish"],
          "code_challenge_methods_supported": ["S256"]
        }
    """.trimIndent()

    @Test
    fun `fetchLiveSnapshot parses full health with passing, failing, and unavailable three-state checks`() = runTest {
        val fetcher = HttpGetFetcher { url ->
            when {
                url.endsWith("/api/health") -> 200 to fullHealthJson
                url.endsWith("/api/mcp/health") -> 200 to sampleMcpJson
                url.endsWith("/.well-known/oauth-authorization-server") -> 200 to sampleOAuthJson
                else -> 404 to "{}"
            }
        }

        val client = ArstarcomBackendClient(
            baseUrl = "https://arstarcom.vercel.app",
            fetcher = fetcher
        )
        val snapshot = client.fetchLiveSnapshot().getOrThrow()

        assertEquals("degraded", snapshot.health.status)
        assertTrue(snapshot.health.isDegraded)
        assertFalse(snapshot.health.isHealthy)
        assertEquals("brandmind", snapshot.health.service)
        assertEquals(2, snapshot.health.workers?.size)
        assertEquals(33, snapshot.health.incidents?.open)

        val indicators = snapshot.health.checks?.asThreeStateList()?.toMap()
        assertNotNull(indicators)
        assertEquals(CheckIndicatorState.PASSING, indicators?.get("Database Schema"))
        assertEquals(CheckIndicatorState.FAILING, indicators?.get("Brands"))
        assertEquals(CheckIndicatorState.UNAVAILABLE, indicators?.get("Operational Events"))

        assertEquals("ready", snapshot.mcp?.status)
        assertEquals("2025-06-18", snapshot.mcp?.protocol)
        assertEquals(listOf("S256"), snapshot.oauth?.codeChallengeMethods)
    }

    @Test
    fun `fetchLiveSnapshot preserves degraded status and null diagnostics on hardened minimal production payload`() = runTest {
        val fetcher = HttpGetFetcher { url ->
            when {
                url.endsWith("/api/health") -> 200 to hardenedMinimalDegradedJson
                url.endsWith("/api/mcp/health") -> 200 to sampleMcpJson
                else -> 404 to "{}"
            }
        }

        val client = ArstarcomBackendClient("https://arstarcom.vercel.app", fetcher)
        val snapshot = client.fetchLiveSnapshot().getOrThrow()

        assertEquals("degraded", snapshot.health.status)
        assertTrue(snapshot.health.isDegraded)
        assertFalse(snapshot.health.isHealthy)
        assertEquals("0e58eee691a5a53240f0e3067173b609d8c0c1c4", snapshot.health.commit)
        assertNull(snapshot.health.checks)
        assertNull(snapshot.health.workers)
        assertNull(snapshot.health.incidents)
    }

    @Test
    fun `fetchLiveSnapshot succeeds even if optional MCP or OAuth endpoints fail`() = runTest {
        val fetcher = HttpGetFetcher { url ->
            when {
                url.endsWith("/api/health") -> 200 to fullHealthJson
                else -> 503 to "unavailable"
            }
        }

        val client = ArstarcomBackendClient("https://arstarcom.vercel.app", fetcher)
        val snapshot = client.fetchLiveSnapshot().getOrThrow()

        assertEquals("brandmind", snapshot.health.service)
        assertNull(snapshot.mcp)
        assertNull(snapshot.oauth)
    }

    @Test
    fun `fetchLiveSnapshot fails cleanly when primary health endpoint is unreachable`() = runTest {
        val fetcher = HttpGetFetcher { _ -> throw IOException("No internet") }
        val client = ArstarcomBackendClient("https://arstarcom.vercel.app", fetcher)

        val result = client.fetchLiveSnapshot()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("No internet") == true)
    }
}
