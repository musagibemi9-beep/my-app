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
 * Contract tests pinned to the **actual** backend route implementations in
 * `social-media-brandmind`. Each test encodes the response envelope, method,
 * auth mechanism and payload the server really uses, so a backend change breaks
 * CI instead of silently emptying a screen.
 */
class RepositoryContractTest {

    private val baseUrl = "https://arstarcom.vercel.app"
    private val brandId = "11111111-1111-4111-8111-111111111111"
    private val accountA = "22222222-2222-4222-8222-222222222222"
    private val contentId = "33333333-3333-4333-8333-333333333333"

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

    private data class Harness(
        val repository: ArstarcomRepository,
        val requests: MutableList<HttpRequest>
    )

    private fun harness(
        scopes: List<String> = listOf("brandmind:read", "brandmind:drafts"),
        cookie: String? = null,
        cookieUserId: String = "user-1",
        handler: (HttpRequest) -> HttpResponse
    ): Harness {
        val requests = mutableListOf<HttpRequest>()
        val gateway = object : HttpGateway {
            override fun execute(request: HttpRequest): HttpResponse {
                if (request.url == "$baseUrl/api/preferences" && cookie != null) {
                    return HttpResponse(200, """{"preferences":{"userId":"$cookieUserId"}}""")
                }
                requests += request
                return handler(request)
            }
        }
        val store = InMemorySessionStore().apply {
            val signed = session(scopes)
            val payload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                """{"typ":"access","sub":"user-1"}""".toByteArray(Charsets.UTF_8))
            saveSession(if (cookie == null) signed else signed.copy(accessToken = "$payload.signature"))
            saveEndpoints(OAuthEndpoints.production())
        }
        val manager = SessionManager(store, { _, _, _ -> Result.failure(AssertionError("not refreshed")) })
        return Harness(
            ArstarcomRepository(baseUrl, manager, gateway, cookieProvider = { cookie }),
            requests
        )
    }

    private val accessDenied = """{"error":"brandmind:read OAuth permission is required."}"""

    // ------------------------------------------------------------------ profile

    @Test
    fun `profile parses the nested workspaces and brands envelope`() = runTest {
        val (repo, requests) = harness { request ->
            assertEquals("/api/integrations/v1/profile", request.url.removePrefix(baseUrl))
            assertEquals("Bearer access-token", request.headers["Authorization"])
            assertEquals("GET", request.method)
            HttpResponse(
                200,
                """{"service":"BrandMind","version":"v1","workspaces":[
                     {"id":"w-1","name":"Acme HQ","role":"owner","brands":[
                       {"id":"$brandId","name":"Acme","slug":"acme","status":"active","websiteUrl":"https://acme.test"},
                       {"id":"44444444-4444-4444-8444-444444444444","name":"Old","status":"archived"}]},
                     {"id":"w-2","name":"Beta Team","role":"member","brands":[
                       {"id":"55555555-5555-4555-8555-555555555555","name":"Beta","status":"active"}]}]}"""
            )
        }
        val profile = repo.loadProfile().getOrThrow()

        assertEquals("BrandMind", profile.service)
        assertEquals(2, profile.workspaces.size)
        assertEquals("w-1", profile.workspaces.first().id)
        assertEquals(3, profile.brands.size)
        // Archived brands are parsed but never selectable
        assertEquals(listOf("Acme", "Beta"), profile.selectableBrands.map { it.name })
        assertEquals("w-2", profile.brands.first { it.name == "Beta" }.workspaceId)
        assertEquals("owner", profile.brands.first().role)

        val request = requests.single()
        assertTrue(request.headers["Authorization"].orEmpty().startsWith("Bearer "))
        assertFalse("integration routes must not send cookies", request.headers.containsKey("Cookie"))
    }

    @Test
    fun `profile without a workspaces array fails loudly instead of returning empty`() = runTest {
        val (repo, _) = harness { HttpResponse(200, """{"service":"BrandMind","version":"v1"}""") }
        val result = repo.loadProfile()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ModelParseException)
    }

    @Test
    fun `401 from an expired grant surfaces the server message`() = runTest {
        val (repo, _) = harness { HttpResponse(401, """{"error":"Access token is invalid or expired."}""") }
        val failure = repo.loadProfile().exceptionOrNull() as ApiFailure
        assertEquals(401, failure.statusCode)
        assertTrue(failure.message.contains("invalid or expired"))
    }

    // ------------------------------------------------------------------ content

    @Test
    fun `content uses the integration items envelope and snake_case rows`() = runTest {
        val (repo, requests) = harness { request ->
            assertTrue(request.url.startsWith("$baseUrl/api/integrations/v1/content?brandId=$brandId"))
            assertTrue(request.url.contains("limit=25"))
            HttpResponse(
                200,
                """{"items":[
                  {"id":"$contentId","brand_id":"$brandId","title":"Launch","caption":"Hello",
                   "hashtags":["launch"],"platform":"multi-platform","format":"social-post",
                   "status":"scheduled","scheduled_at":"2026-12-10T09:00:00+00:00","updated_at":"2026-12-01T10:00:00Z"},
                  {"id":"66666666-6666-4666-8666-666666666666","brand_id":"$brandId","title":"Recap",
                   "caption":"World","status":"failed"}]}"""
            )
        }
        val items = repo.loadContent(brandId).getOrThrow()

        assertEquals(2, items.size)
        assertEquals("Launch", items[0].title)
        assertEquals(listOf("launch"), items[0].hashtags)
        assertEquals(java.time.OffsetDateTime.parse("2026-12-10T09:00:00Z").toInstant().toEpochMilli(), items[0].scheduledAtEpochMs)
        assertTrue(items[0].canPublish)
        assertTrue(items[1].isFailed)
        assertNull(items[1].scheduledAtEpochMs)

        assertFalse(
            "content must be read from the bearer-protected integration route",
            requests.single().url.contains("/api/content?")
        )
    }

    @Test
    fun `empty items array is a real empty library, missing items is an error`() = runTest {
        val (emptyRepo, _) = harness { HttpResponse(200, """{"items":[]}""") }
        assertTrue(emptyRepo.loadContent(brandId).getOrThrow().isEmpty())

        val (brokenRepo, _) = harness { HttpResponse(200, """{"data":[]}""") }
        val broken = brokenRepo.loadContent(brandId)
        assertTrue(broken.isFailure)
        assertTrue(broken.exceptionOrNull() is ModelParseException)
    }

    @Test
    fun `status filter is forwarded and validated values only`() = runTest {
        val (repo, requests) = harness { HttpResponse(200, """{"items":[]}""") }
        repo.loadContent(brandId, status = "published")
        assertTrue(requests.single().url.contains("status=published"))
    }

    // ----------------------------------------------------------------- accounts

    @Test
    fun `accounts parse the integration envelope with connection status`() = runTest {
        val (repo, requests) = harness { request ->
            assertEquals("/api/integrations/v1/accounts?brandId=$brandId", request.url.removePrefix(baseUrl))
            HttpResponse(
                200,
                """{"accounts":[
                  {"id":"$accountA","brand_id":"$brandId","platform":"instagram","account_name":"Acme","username":"acme","status":"connected"},
                  {"id":"77777777-7777-4777-8777-777777777777","brand_id":"$brandId","platform":"linkedin","account_name":"Acme Corp","username":null,"status":"expired"}]}"""
            )
        }
        val accounts = repo.loadAccounts(brandId).getOrThrow()

        assertEquals(2, accounts.size)
        assertTrue(accounts[0].isConnected)
        assertEquals("Instagram · Acme", "${accounts[0].platformDisplay} · ${accounts[0].label}")
        assertFalse(accounts[1].isConnected)
        assertEquals(listOf(accountA), accounts.filter { it.isConnected }.map { it.id })
        assertTrue(requests.single().url.contains("/api/integrations/v1/accounts"))
    }

    @Test
    fun `accounts must not be fetched from the cookie-only social route`() = runTest {
        val (repo, requests) = harness { HttpResponse(200, """{"accounts":[]}""") }
        repo.loadAccounts(brandId)
        assertFalse(requests.single().url.contains("/api/social/accounts"))
    }

    // ----------------------------------------------------------------- calendar

    @Test
    fun `calendar parses joined target rows with content and account`() = runTest {
        val (repo, requests) = harness { request ->
            assertTrue(request.url.contains("/api/integrations/v1/calendar?"))
            assertTrue(request.url.contains("start="))
            assertTrue(request.url.contains("end="))
            HttpResponse(
                200,
                """{"items":[
                  {"id":"target-1","content_id":"$contentId","social_account_id":"$accountA",
                   "status":"queued","scheduled_at":"2026-12-10T09:00:00Z","published_at":null,
                   "provider_post_id":null,"last_error":null,"attempt_count":0,
                   "content":{"id":"$contentId","title":"Launch"},
                   "account":{"id":"$accountA","platform":"instagram","account_name":"Acme"}},
                  {"id":"target-2","content_id":"$contentId","status":"failed",
                   "last_error":"Instagram token expired","attempt_count":2,
                   "content":null,"account":null}]}"""
            )
        }
        val entries = repo.loadCalendar(brandId).getOrThrow()

        assertEquals(2, entries.size)
        assertEquals("Launch", entries[0].title)
        assertEquals("instagram", entries[0].platform)
        assertEquals("Acme", entries[0].accountLabel)
        assertNotNull(entries[0].scheduledAtEpochMs)
        assertTrue(entries[1].isFailed)
        assertEquals("Instagram token expired", entries[1].lastError)
        assertEquals(2, entries[1].attemptCount)
    }

    // ------------------------------------------------------------------- drafts

    @Test
    fun `draft POST sends the validated payload and keeps the server generated id`() = runTest {
        val (repo, requests) = harness { request ->
            assertEquals("/api/integrations/v1/drafts", request.url.removePrefix(baseUrl))
            assertEquals("POST", request.method)
            HttpResponse(
                201,
                """{"item":{"id":"$contentId","brand_id":"$brandId","title":"Launch","caption":"Hello",
                   "hashtags":["launch"],"status":"draft","created_at":"2026-12-05T10:00:00Z"},
                   "published":false,"scheduled":false}"""
            )
        }
        val draft = repo.createDraft(
            brandId = brandId,
            title = "Launch",
            caption = "Hello",
            hashtags = listOf("#launch"),
            mediaUrls = listOf("https://cdn.example/x.jpg")
        ).getOrThrow()

        assertEquals(contentId, draft.item.id)
        assertFalse(draft.published)
        assertFalse(draft.scheduled)
        assertEquals("draft", draft.item.status)

        val body = requests.single().body.orEmpty()
        assertTrue(body.contains("\"brandId\":\"$brandId\""))
        assertTrue(body.contains("\"title\":\"Launch\""))
        assertTrue(body.contains("\"caption\":\"Hello\""))
        assertTrue("hashtags must be sent without the # prefix", body.contains("\"hashtags\":[\"launch\"]"))
        assertTrue(body.contains("\"mediaUrls\":[\"https://cdn.example/x.jpg\"]"))
        assertTrue("must be sent as JSON", requests.single().headers["Content-Type"].orEmpty().contains("application/json"))
    }

    @Test
    fun `draft response without a server id is rejected, never replaced with a local id`() = runTest {
        val (repo, _) = harness { HttpResponse(201, """{"item":{"title":"Launch"},"published":false}""") }
        val result = repo.createDraft(brandId, "Launch", "Hello")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ModelParseException)
        assertTrue(result.exceptionOrNull()?.message?.contains("no id") == true)
    }

    @Test
    fun `draft scope rejection is reported with the server code`() = runTest {
        val (repo, requests) = harness(scopes = listOf("brandmind:read")) { HttpResponse(403, accessDenied) }
        val failure = repo.createDraft(brandId, "T", "C").exceptionOrNull()
        assertTrue(failure is ArstarcomRepository.MissingScopeError)
        assertEquals("brandmind:drafts", (failure as ArstarcomRepository.MissingScopeError).scope)
        assertTrue("client must refuse before the network", requests.isEmpty())
    }

    @Test
    fun `brandmind write scope satisfies the drafts requirement`() = runTest {
        val (repo, requests) = harness(scopes = listOf("brandmind:write")) { HttpResponse(
            201, """{"item":{"id":"$contentId","title":"T","caption":"C","status":"draft"}}"""
        ) }
        assertTrue(repo.createDraft(brandId, "T", "C").isSuccess)
        assertEquals(1, requests.size)
    }

    // --------------------------------------------------------------- publishing

    @Test
    fun `publish now sends brand, copy, destinations and an idempotency key`() = runTest {
        val (repo, requests) = harness(scopes = listOf("brandmind:read", "brandmind:publish")) { request ->
            assertEquals("/api/publishing/publish-now", request.url.removePrefix(baseUrl))
            assertEquals("POST", request.method)
            HttpResponse(
                200,
                """{"contentId":"$contentId","published":1,"failed":0,"uncertain":0,
                   "results":[{"targetId":"t-1","accountId":"$accountA","platform":"instagram",
                   "accountName":"Acme","status":"published","providerPostId":"ig-999"}],
                   "aggregateStatus":"published"}"""
            )
        }
        val outcome = repo.publishNow(
            brandId = brandId,
            title = "Launch",
            caption = "Hello",
            socialAccountIds = listOf(accountA),
            mediaUrls = listOf("https://cdn.example/x.jpg"),
            hashtags = listOf("launch")
        ).getOrThrow()

        assertEquals(1, outcome.published)
        assertTrue(outcome.anyDelivered)
        assertEquals("ig-999", outcome.results.single().providerPostId)
        assertEquals("published", outcome.aggregateStatus)

        val body = requests.single().body.orEmpty()
        assertTrue("brandId is required by the route", body.contains("\"brandId\":\"$brandId\""))
        assertTrue("title is required by the route", body.contains("\"title\":\"Launch\""))
        assertTrue("caption is required by the route", body.contains("\"caption\":\"Hello\""))
        assertTrue("destinations are required by the route", body.contains("\"socialAccountIds\":[\"$accountA\"]"))
        assertTrue(body.contains("\"mediaUrls\":[\"https://cdn.example/x.jpg\"]"))
        assertTrue("a UUID idempotency key is required without contentId",
            Regex("\"idempotencyKey\":\"[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}\"").containsMatchIn(body))
        assertFalse("contentId must be omitted when publishing new copy", body.contains("\"contentId\""))
    }

    @Test
    fun `publish now includes the saved content id when editing an existing draft`() = runTest {
        val (repo, requests) = harness(scopes = listOf("brandmind:publish")) {
            HttpResponse(200, """{"contentId":"$contentId","published":1,"failed":0,"uncertain":0,"results":[]}""")
        }
        repo.publishNow(brandId, "T", "C", listOf(accountA), contentId = contentId).getOrThrow()
        val body = requests.single().body.orEmpty()
        assertTrue(body.contains("\"contentId\":\"$contentId\""))
        assertFalse("idempotencyKey is only needed when creating new copy", body.contains("\"idempotencyKey\""))
    }

    @Test
    fun `publish now refuses locally without destinations`() = runTest {
        val (repo, requests) = harness(scopes = listOf("brandmind:publish")) { HttpResponse(200, "{}") }
        val failure = repo.publishNow(brandId, "T", "C", emptyList()).exceptionOrNull() as ApiFailure
        assertEquals(400, failure.statusCode)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `partial publishing failure is surfaced per destination`() = runTest {
        val (repo, _) = harness(scopes = listOf("brandmind:publish")) {
            HttpResponse(
                502,
                """{"contentId":"$contentId","published":0,"failed":2,"uncertain":0,
                   "results":[
                     {"targetId":"t-1","accountId":"$accountA","platform":"instagram","status":"failed","error":"Media must be JPEG"},
                     {"targetId":"t-2","accountId":"a-2","platform":"linkedin","status":"failed","error":"Reconnect LinkedIn"}]}"""
            )
        }
        val outcome = repo.publishNow(brandId, "T", "C", listOf(accountA, "a-2")).getOrThrow()
        assertEquals(0, outcome.published)
        assertEquals(2, outcome.failed)
        assertEquals("Media must be JPEG", outcome.results.first().error)
    }

    @Test
    fun `publish 403 carries the reconnect message`() = runTest {
        val (repo, _) = harness(scopes = listOf("brandmind:publish")) {
            HttpResponse(403, """{"error":"Reconnect BrandMind with publishing permission.","code":"OAUTH_PUBLISH_SCOPE_REQUIRED"}""")
        }
        val failure = repo.publishNow(brandId, "T", "C", listOf(accountA)).exceptionOrNull() as ApiFailure
        assertEquals(403, failure.statusCode)
        assertTrue(failure.message.contains("OAUTH_PUBLISH_SCOPE_REQUIRED"))
    }

    @Test
    fun `publishing entitlement rejection is reported verbatim`() = runTest {
        val (repo, _) = harness(scopes = listOf("brandmind:publish")) {
            HttpResponse(
                429,
                """{"error":"Publication limit reached for this workspace.","code":"PUBLICATION_LIMIT_REACHED","used":50,"limit":50}"""
            )
        }
        val failure = repo.publishNow(brandId, "T", "C", listOf(accountA)).exceptionOrNull() as ApiFailure
        assertEquals(429, failure.statusCode)
        assertTrue(failure.message.contains("Publication limit reached"))
        assertTrue(failure.message.contains("PUBLICATION_LIMIT_REACHED"))
    }

    // -------------------------------------------------------------------- queue

    @Test
    fun `queue routes report the browser session requirement instead of empty data`() = runTest {
        val (repo, requests) = harness { HttpResponse(200, """{"config":{}}""") }
        val result = repo.loadQueueSettings(brandId)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ArstarcomRepository.SessionRequiredError)
        assertTrue(requests.isEmpty())
        println(result.exceptionOrNull()?.message)
    }

    @Test
    fun `queue settings GET uses the session cookie and parses config and slots`() = runTest {
        val (repo, requests) = harness(cookie = "sb-access-token=abc; sb-refresh-token=def") { request ->
            assertEquals("/api/publishing/queue-settings?brandId=$brandId", request.url.removePrefix(baseUrl))
            assertEquals("GET", request.method)
            assertEquals("sb-access-token=abc; sb-refresh-token=def", request.headers["Cookie"])
            assertEquals(baseUrl, request.headers["Origin"])
            assertEquals("same-origin", request.headers["Sec-Fetch-Site"])
            HttpResponse(
                200,
                """{"brandId":"$brandId","config":{
                    "timezone":"Africa/Kampala","slotDays":[1,2,3],"slotTimes":["09:00","17:30"],
                    "defaultAccountIds":["$accountA"],"evergreenEnabled":true,
                    "evergreenCooldownDays":30,"autoCrmFollowups":true},
                   "nextSlots":["2026-12-08T09:00:00.000Z","2026-12-08T17:30:00.000Z"]}"""
            )
        }
        val config = repo.loadQueueSettings(brandId).getOrThrow()

        assertTrue(config.evergreenEnabled)
        assertEquals("Africa/Kampala", config.timezone)
        assertEquals(listOf("09:00", "17:30"), config.slotTimes)
        assertEquals(listOf(1, 2, 3), config.slotDays)
        assertEquals(listOf(accountA), config.defaultAccountIds)
        assertEquals(2, config.nextSlots.size)
        assertNotNull(config.nextSlotEpochMs)
    }

    @Test
    fun `queue settings save uses PUT with the validated schema`() = runTest {
        val (repo, requests) = harness(cookie = "sb-access-token=abc") { request ->
            assertEquals("/api/publishing/queue-settings", request.url.removePrefix(baseUrl))
            assertEquals("PUT", request.method)
            HttpResponse(
                200,
                """{"brandId":"$brandId","config":{"timezone":"UTC","slotDays":[1],"slotTimes":["09:00"],
                   "defaultAccountIds":[],"evergreenEnabled":false,"evergreenCooldownDays":30,"autoCrmFollowups":true},"nextSlots":[]}"""
            )
        }
        val saved = repo.saveQueueSettings(
            QueueSettingsUpdate(
                brandId = brandId,
                timezone = "UTC",
                slotDays = listOf(1),
                slotTimes = listOf("09:00"),
                defaultAccountIds = emptyList(),
                evergreenEnabled = false,
                evergreenCooldownDays = 30,
                autoCrmFollowups = true
            )
        ).getOrThrow()

        assertFalse(saved.evergreenEnabled)
        val body = requests.single().body.orEmpty()
        assertTrue(body.contains("\"slotDays\":[1]"))
        assertTrue(body.contains("\"slotTimes\":[\"09:00\"]"))
        assertTrue(body.contains("\"evergreenCooldownDays\":30"))
        assertFalse("the client must not invent unknown fields", body.contains("intervalMinutes"))
    }

    @Test
    fun `queue settings PUT rejection surfaces role guidance`() = runTest {
        val (repo, _) = harness(cookie = "sb-access-token=abc") {
            HttpResponse(403, """{"error":"Only workspace owners and administrators can manage publishing queue rules."}""")
        }
        val failure = repo.saveQueueSettings(
            QueueSettingsUpdate(brandId, "UTC", listOf(1), listOf("09:00"), emptyList(), false, 30, true)
        ).exceptionOrNull() as ApiFailure
        assertEquals(403, failure.statusCode)
        assertTrue(failure.message.contains("owners and administrators"))
    }

    @Test
    fun `queue-next posts the saved content id plus destinations`() = runTest {
        val (repo, requests) = harness(cookie = "sb-access-token=abc") { request ->
            assertEquals("/api/publishing/queue-next", request.url.removePrefix(baseUrl))
            assertEquals("POST", request.method)
            HttpResponse(
                201,
                """{"scheduledAt":"2026-12-08T09:00:00.000Z","nextAvailableAfter":"2026-12-08T17:30:00.000Z",
                   "contentId":"$contentId","evergreenEnabled":false,"evergreen_remaining_cycles":0,
                   "targetIds":["t-1"]}"""
            )
        }
        val outcome = repo.queueContent(contentId, listOf(accountA)).getOrThrow()

        assertEquals(contentId, outcome.contentId)
        assertEquals("2026-12-08T09:00:00.000Z", outcome.scheduledAt)
        assertEquals(listOf("t-1"), outcome.targetIds)

        val body = requests.single().body.orEmpty()
        assertTrue(body.contains("\"contentId\":\"$contentId\""))
        assertTrue(body.contains("\"socialAccountIds\":[\"$accountA\"]"))
    }

    @Test
    fun `queue-next refuses locally without destinations`() = runTest {
        val (repo, requests) = harness(cookie = "sb-access-token=abc") { HttpResponse(201, "{}") }
        val failure = repo.queueContent(contentId, emptyList()).exceptionOrNull() as ApiFailure
        assertEquals(400, failure.statusCode)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `queue-next MFA requirement is surfaced with its code`() = runTest {
        val (repo, _) = harness(cookie = "sb-access-token=abc") {
            HttpResponse(403, """{"error":"Complete two-factor verification before scheduling.","code":"MFA_STEP_UP_REQUIRED"}""")
        }
        val failure = repo.queueContent(contentId, listOf(accountA)).exceptionOrNull() as ApiFailure
        assertEquals(403, failure.statusCode)
        assertTrue(failure.message.contains("MFA_STEP_UP_REQUIRED"))
    }

    @Test
    fun `retry targets a destination id`() = runTest {
        val (repo, requests) = harness(cookie = "sb-access-token=abc") { request ->
            assertEquals("/api/publishing/retry", request.url.removePrefix(baseUrl))
            HttpResponse(200, """{"message":"Retry accepted"}""")
        }
        val outcome = repo.retryDestination("target-1").getOrThrow()
        assertEquals("target-1", outcome.targetId)
        assertTrue(requests.single().body.orEmpty().contains("\"targetId\":\"target-1\""))
        assertFalse("retry must not send a contentId", requests.single().body.orEmpty().contains("contentId"))
    }

    // ------------------------------------------------------------------ session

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
        val repo = ArstarcomRepository(baseUrl, manager, gateway, cookieProvider = { null })

        val result = repo.loadProfile()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ArstarcomRepository.UnsignedInError)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `workspace snapshot reports a total failure instead of four empty sections`() = runTest {
        val (repo, _) = harness { HttpResponse(500, """{"error":"Unable to process BrandMind integration request."}""") }
        val result = repo.loadWorkspaceSnapshot(brandId)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Unable to process") == true)
    }

    @Test
    fun `content lookup never substitutes another post or relies on unsupported id filter`() = runTest {
        val (repo, requests) = harness {
            HttpResponse(200, """{"items":[{"id":"other","title":"Other"},{"id":"$contentId","title":"Correct"}]}""")
        }
        assertEquals(contentId, repo.loadContentItem(contentId, brandId).getOrThrow().id)
        assertFalse(requests.single().url.contains("contentId="))
        assertTrue(requests.single().url.contains("brandId=$brandId"))
        assertTrue(repo.loadContentItem("missing", brandId).isFailure)
    }

    @Test
    fun `identical publish retry reuses the same UUID after a failed response`() = runTest {
        val (repo, requests) = harness(scopes = listOf("brandmind:publish")) {
            HttpResponse(503, """{"error":"Temporary outage"}""")
        }
        repeat(2) { assertTrue(repo.publishNow(brandId, "T", "C", listOf(accountA)).isFailure) }
        assertEquals(requests[0].body, requests[1].body)
        assertTrue(requests[0].body.orEmpty().contains("idempotencyKey"))
    }

    @Test
    fun `cookie identity mismatch blocks queue request before mutation`() = runTest {
        val (repo, requests) = harness(cookie = "sb-access-token=abc", cookieUserId = "other-user") {
            throw AssertionError("Unexpected queue request")
        }
        val result = repo.queueContent(contentId, listOf(accountA))
        assertTrue(result.exceptionOrNull() is ArstarcomRepository.SessionRequiredError)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `partial workspace failures are distinguishable from genuinely empty sections`() = runTest {
        val (repo, _) = harness { request ->
            when {
                request.url.contains("/profile") ->
                    HttpResponse(200, """{"workspaces":[{"id":"workspace","name":"Workspace","role":"owner","brands":[{"id":"$brandId","name":"Brand","status":"active"}]}]}""")
                request.url.contains("/content?") ->
                    HttpResponse(503, """{"error":"Content unavailable"}""")
                request.url.contains("/accounts") -> HttpResponse(200, """{"accounts":[]}""")
                request.url.contains("/calendar?") -> HttpResponse(200, """{"items":[]}""")
                else -> throw AssertionError("Unexpected request")
            }
        }
        val result = repo.loadWorkspaceSnapshot(brandId).getOrThrow()
        assertEquals("Content unavailable", result.sectionErrors["content"])
        assertFalse(result.sectionErrors.containsKey("accounts"))
        assertFalse(result.sectionErrors.containsKey("calendar"))
        assertTrue(result.accounts.isEmpty())
    }
}
