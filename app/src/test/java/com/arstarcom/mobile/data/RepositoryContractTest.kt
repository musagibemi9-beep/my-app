package com.arstarcom.mobile.data

import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.net.ApiFailure
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.HttpResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Repository contract tests. Each test pins a *real* production response shape
 * (taken from the OpenAPI document and observed API envelopes) so a backend
 * contract change fails CI instead of shipping blank screens.
 */
class RepositoryContractTest {

    private val baseUrl = "https://arstarcom.vercel.app"

    private fun session(scopes: List<String> = listOf("brandmind:read", "brandmind:drafts")) = OAuthSession(
        issuer = baseUrl,
        clientId = "client-1",
        accessToken = "access-token",
        refreshToken = "refresh-token",
        tokenType = "Bearer",
        scopes = scopes,
        accessTokenExpiresAtEpochMs = System.currentTimeMillis() + 3_600_000,
        obtainedAtEpochMs = System.currentTimeMillis()
    )

    private fun repository(
        scopes: List<String> = listOf("brandmind:read", "brandmind:drafts"),
        handler: (HttpRequest) -> HttpResponse
    ): Pair<ArstarcomRepository, MutableList<HttpRequest>> {
        val requests = mutableListOf<HttpRequest>()
        val gateway = object : HttpGateway {
            override fun execute(request: HttpRequest): HttpResponse {
                requests += request
                return handler(request)
            }
        }
        val store = InMemorySessionStore().apply {
            saveSession(session(scopes))
            saveEndpoints(OAuthEndpoints.production())
        }
        val manager = SessionManager(store, { _, _, _ -> Result.failure(AssertionError("not refreshed")) })
        return ArstarcomRepository(baseUrl, manager, gateway) to requests
    }

    // ------------------------------------------------------------- identity

    @Test
    fun `profile parses brands from the integrations envelope`() = runTest {
        val (repo, requests) = repository { request ->
            assertEquals("/api/integrations/v1/profile", request.url.removePrefix(baseUrl))
            assertEquals("Bearer access-token", request.headers["Authorization"])
            HttpResponse(
                200,
                """{"user":{"id":"u-1","email":"owner@brand.com","name":"Owner"},"plan":"pro",
                   "brands":[{"id":"b-1","name":"Acme","slug":"acme","industry":"Retail"},{"id":"b-2","name":"Zeta"}]}"""
            )
        }
        val profile = repo.loadProfile().getOrThrow()

        assertEquals("owner@brand.com", profile.email)
        assertEquals("pro", profile.plan)
        assertEquals(2, profile.brands.size)
        assertEquals("Acme", profile.brands.first().name)
        assertTrue(requests.single().headers["Authorization"].orEmpty().startsWith("Bearer "))
    }

    @Test
    fun `profile falls back to the preferences route when integrations profile is absent`() = runTest {
        val (repo, _) = repository { request ->
            when (request.url) {
                "$baseUrl/api/integrations/v1/profile" -> HttpResponse(404, """{"error":"not found"}""")
                "$baseUrl/api/preferences" -> HttpResponse(
                    200,
                    """{"workspaceName":"Acme Studio","brands":[{"id":"b-9","name":"Acme"}]}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val profile = repo.loadProfile().getOrThrow()
        assertEquals("Acme Studio", profile.workspaceName)
        assertEquals("b-9", profile.brands.single().id)
    }

    @Test
    fun `unsigned requests fail before any network call`() = runTest {
        val requests = mutableListOf<HttpRequest>()
        val gateway = object : HttpGateway {
            override fun execute(request: HttpRequest): HttpResponse {
                requests += request
                return HttpResponse(200, "{}")
            }
        }
        val manager = SessionManager(InMemorySessionStore(), { _, _, _ -> Result.failure(AssertionError()) })
        val repo = ArstarcomRepository(baseUrl, manager, gateway)

        val result = repo.loadProfile()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ArstarcomRepository.UnsignedInError)
        assertTrue(requests.isEmpty())
    }

    // -------------------------------------------------------------- content

    @Test
    fun `content parses supabase-style rows with mixed timestamp encodings`() = runTest {
        val (repo, _) = repository { request ->
            assertTrue(request.url.startsWith("$baseUrl/api/content?brandId=b-1&limit=25"))
            HttpResponse(
                200,
                """{"content":[
                    {"id":"c-1","brandId":"b-1","title":"Launch","caption":"Hello","status":"scheduled",
                     "scheduled_for":"2026-12-10T09:00:00Z"},
                    {"id":"c-2","brand_id":"b-1","title":"Recap","caption":"World","status":"published",
                     "published_at":1764824400000,"thumbnail_url":"https://cdn/x.jpg"},
                    {"id":"c-3","status":"failed","failure_reason":"Instagram token expired"}
                ]}"""
            )
        }
        val items = repo.loadContent("b-1").getOrThrow()

        assertEquals(3, items.size)
        assertEquals(java.time.Instant.parse("2026-12-10T09:00:00Z").toEpochMilli(), items[0].scheduledForEpochMs)
        assertTrue(items[0].isScheduled)
        assertEquals("Recap", items[1].title)
        assertEquals("https://cdn/x.jpg", items[1].thumbnailUrl)
        assertTrue(items[2].isFailed)
        assertEquals("Instagram token expired", items[2].failureReason)
    }

    @Test
    fun `bare array responses are accepted`() = runTest {
        val (repo, _) = repository { HttpResponse(200, """[{"id":"c-9","title":"One","status":"draft"}]""") }
        val items = repo.loadContent(null).getOrThrow()
        assertEquals(listOf("c-9"), items.map { it.id })
    }

    @Test
    fun `html error pages raise a parse error rather than an empty list`() = runTest {
        val (repo, _) = repository { HttpResponse(200, "<!doctype html><html><body>Vercel</body></html>") }
        val result = repo.loadContent("b-1")

        assertTrue("expected failure, got $result", result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(
            "expected ModelParseException, got ${error?.javaClass?.name}: ${error?.message}",
            error is ModelParseException
        )
    }

    @Test
    fun `draft creation posts the exact OpenAPI payload and returns the created row`() = runTest {
        val (repo, requests) = repository { request ->
            assertEquals("/api/integrations/v1/drafts", request.url.removePrefix(baseUrl))
            HttpResponse(201, """{"content":{"id":"c-new","title":"Launch","caption":"Hello #world","status":"draft"}}""")
        }
        val created = repo.createDraft("b-1", "Launch", "Hello #world").getOrThrow()

        assertEquals("c-new", created.id)
        val body = requests.single().body.orEmpty()
        assertTrue(body.contains("\"brandId\":\"b-1\""))
        assertTrue(body.contains("\"title\":\"Launch\""))
        assertTrue(body.contains("\"caption\":\"Hello #world\""))
    }

    @Test
    fun `draft creation rejects with the server error message and status`() = runTest {
        val (repo, _) = repository { HttpResponse(403, """{"error":"insufficient_scope","message":"brandmind:drafts required"}""") }
        val failure = repo.createDraft("b-1", "T", "C").exceptionOrNull() as ApiFailure
        assertEquals(403, failure.statusCode)
        assertTrue(failure.message.contains("brandmind:drafts required"))
    }

    // ------------------------------------------------------------- accounts

    @Test
    fun `accounts normalise platform fields and connection state`() = runTest {
        val (repo, _) = repository { HttpResponse(
            200,
            """{"accounts":[
                 {"id":"a-1","platform":"instagram","username":"acme","ok":true,"last_verified_at":"2026-12-01T10:00:00Z"},
                 {"id":"a-2","provider":"linkedin","account_name":"Acme Corp","is_active":false},
                 {"platform":"threads","handle":"acme.threads"}
               ]}"""
        ) }
        val accounts = repo.loadAccounts("b-1").getOrThrow()

        assertEquals("Instagram", accounts[0].platformDisplay)
        assertEquals("acme", accounts[0].handle)
        assertTrue(accounts[0].isActive)
        assertEquals("LinkedIn", accounts[1].platformDisplay)
        assertFalse(accounts[1].isActive)
        assertEquals("Threads", accounts[2].platformDisplay)
    }

    @Test
    fun `verification endpoint absence is reported as unsupported, not success`() = runTest {
        val (repo, _) = repository { HttpResponse(404, "") }
        assertFalse(repo.verifyAccount("a-1").getOrThrow())
    }

    // ------------------------------------------------------------- calendar

    @Test
    fun `calendar requests an explicit window and parses entries`() = runTest {
        val (repo, requests) = repository { request ->
            assertTrue(request.url.contains("/api/integrations/v1/calendar?"))
            assertTrue(request.url.contains("start="))
            assertTrue(request.url.contains("end="))
            HttpResponse(200, """{"entries":[{"id":"e-1","contentId":"c-1","title":"Launch","platform":"instagram","scheduled_for":"2026-12-10T09:00:00Z","status":"scheduled"}]}""")
        }
        val entries = repo.loadCalendar("b-1").getOrThrow()
        assertEquals("Launch", entries.single().title)
        assertNotNull(entries.single().scheduledForEpochMs)
    }

    // ----------------------------------------------------------- publishing

    @Test
    fun `publish now without the publish scope never calls the network`() = runTest {
        val (repo, requests) = repository(scopes = listOf("brandmind:read")) { HttpResponse(200, "{}") }
        val failure = repo.publishNow("c-1", "b-1").exceptionOrNull()
        assertTrue(failure is ArstarcomRepository.MissingScopeError)
        assertEquals("brandmind:publish", (failure as ArstarcomRepository.MissingScopeError).scope)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `publish now posts content id and reports the server acknowledgement`() = runTest {
        val (repo, requests) = repository(scopes = listOf("brandmind:read", "brandmind:publish")) { request ->
            assertEquals("/api/publishing/publish-now", request.url.removePrefix(baseUrl))
            assertEquals("POST", request.method)
            HttpResponse(202, """{"message":"Queued for delivery","queuedCount":1}""")
        }
        val outcome = repo.publishNow("c-1", "b-1").getOrThrow()

        assertTrue(outcome.accepted)
        assertEquals(202, outcome.statusCode)
        assertEquals("Queued for delivery", outcome.message)
        assertEquals(1, outcome.queuedCount)
        assertTrue(requests.single().body.orEmpty().contains("\"contentId\":\"c-1\""))
    }

    @Test
    fun `publish failure propagates the platform message`() = runTest {
        val (repo, _) = repository(scopes = listOf("brandmind:publish")) {
            HttpResponse(409, """{"error":"media_not_ready","message":"Instagram media must be JPEG"}""")
        }
        val failure = repo.publishNow("c-1", null).exceptionOrNull() as ApiFailure
        assertEquals(409, failure.statusCode)
        assertTrue(failure.message.contains("Instagram media must be JPEG"))
    }

    @Test
    fun `retry and queue-next hit their documented routes`() = runTest {
        val (repo, requests) = repository(scopes = listOf("brandmind:publish")) { request ->
            HttpResponse(200, """{"status":"accepted"}""")
        }
        repo.retryPublish("c-1").getOrThrow()
        repo.queueNext("b-1").getOrThrow()

        assertEquals("/api/publishing/retry", requests[0].url.removePrefix(baseUrl))
        assertEquals("/api/publishing/queue-next", requests[1].url.removePrefix(baseUrl))
    }

    @Test
    fun `queue settings round-trip enabled flag and cadence`() = runTest {
        val (repo, requests) = repository(scopes = listOf("brandmind:publish")) { request ->
            if (request.method == "GET") {
                HttpResponse(200, """{"enabled":true,"intervalMinutes":60,"nextRunAt":"2026-12-05T16:00:00Z"}""")
            } else {
                HttpResponse(200, request.body.orEmpty())
            }
        }
        val loaded = repo.loadQueueSettings("b-1").getOrThrow()
        assertTrue(loaded.enabled)
        assertEquals(60, loaded.intervalMinutes)
        assertNotNull(loaded.nextRunAtEpochMs)

        val saved = repo.saveQueueSettings(enabled = true, intervalMinutes = 120, brandId = "b-1").getOrThrow()
        assertTrue(saved.enabled)
        assertEquals(120, saved.intervalMinutes)
        val post = requests.last()
        assertEquals("POST", post.method)
        assertTrue(post.body.orEmpty().contains("\"intervalMinutes\":120"))
    }

    @Test
    fun `workspace snapshot assembles partial sections without inventing rows`() = runTest {
        val (repo, _) = repository { request ->
            when {
                request.url.contains("/api/integrations/v1/profile") -> HttpResponse(
                    200, """{"brands":[{"id":"b-1","name":"Acme"}]}"""
                )
                request.url.contains("/api/content") -> HttpResponse(
                    200, """{"content":[{"id":"c-1","status":"published"}]}"""
                )
                request.url.contains("/api/social/accounts") -> HttpResponse(500, """{"error":"boom"}""")
                request.url.contains("/api/integrations/v1/calendar") -> HttpResponse(200, """{"entries":[]}""")
                else -> HttpResponse(404, "")
            }
        }
        val snapshot = repo.loadWorkspaceSnapshot(null).getOrThrow()

        assertEquals("b-1", snapshot.selectedBrand?.id)
        assertEquals(1, snapshot.publishedCount)
        assertTrue(snapshot.accounts.isEmpty())
        assertNull(snapshot.content.single().title.ifBlank { null })
    }
}
