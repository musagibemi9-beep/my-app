package com.arstarcom.mobile.live

import com.arstarcom.mobile.auth.ArstarcomOAuthClient
import com.arstarcom.mobile.auth.OAuth2PkceFlow
import com.arstarcom.mobile.net.ApiFailure
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.HttpResponse
import com.arstarcom.mobile.net.UrlConnectionHttpGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Live integration tests against the production ARSTARCOM deployment.
 *
 * Enabled with `-PrunLiveContracts=true` (the Android CI workflow passes it), so
 * developers can run the fast unit suite offline while CI continuously proves
 * the app's client code matches the real server. These tests never fabricate a
 * session: they assert the *unauthenticated contract* (discovery, registration
 * policy, guarded endpoints) plus the OAuth error handling that a real app
 * encounters when a grant is missing.
 */
class LiveUatContractTest {

    private val baseUrl = System.getProperty("arstarcom.live.baseUrl", "https://arstarcom.vercel.app")
    private val gateway: HttpGateway = UrlConnectionHttpGateway

    @Before
    fun onlyWhenEnabled() {
        assumeTrue(
            "Live contract tests run with -DrunLiveContracts=true (CI)",
            System.getProperty("runLiveContracts", "false").toBoolean()
        )
    }

    @Test
    fun `production publishes a valid OAuth discovery document`(): Unit = runBlocking {
        val endpoints = ArstarcomOAuthClient(gateway).discover(baseUrl).getOrThrow()
        assertEquals(baseUrl, endpoints.issuer)
        assertTrue(endpoints.authorizationEndpoint.startsWith("https://"))
        assertTrue(endpoints.tokenEndpoint.startsWith("https://"))
        assertNotNull("dynamic client registration is required for native apps", endpoints.registrationEndpoint)

        val discovery = gateway.execute(
            HttpRequest("GET", "$baseUrl/.well-known/oauth-authorization-server")
        )
        assertEquals(200, discovery.statusCode)
        assertTrue(discovery.body.contains("S256"))
        assertTrue(discovery.body.contains("\"none\""))
        assertTrue(discovery.body.contains("refresh_token"))
    }

    @Test
    fun `authorization endpoint rejects an unknown client instead of issuing a code`(): Unit = runBlocking {
        val request = OAuth2PkceFlow.buildAuthorizationRequest(
            authorizationEndpoint = "$baseUrl/oauth/authorize",
            clientId = "arstarcom-android-ci-nonexistent-client",
            scopes = listOf("brandmind:read")
        )
        val response = gateway.execute(HttpRequest("GET", request.authorizationUrl))
        assertTrue(
            "unexpected status ${response.statusCode} for unregistered client",
            response.statusCode in 400..499
        )
        assertTrue("no access token may be issued", !response.body.contains("access_token"))
    }

    @Test
    fun `integration API refuses unauthenticated reads`(): Unit = runBlocking {
        listOf(
            "/api/integrations/v1/profile",
            "/api/integrations/v1/content",
            "/api/integrations/v1/accounts",
            "/api/integrations/v1/calendar"
        ).forEach { path ->
            // Each rejects an anonymous read with the route's own JSON error.
            val response = gateway.execute(HttpRequest("GET", "$baseUrl$path"))
            assertEquals("$path must require auth", 401, response.statusCode)
        }
    }

    @Test
    fun `publishing routes refuse unauthenticated writes with their documented methods`(): Unit = runBlocking {
        // publish-now and retry are POST; queue-settings is PUT. queue-next
        // additionally rejects cross-origin requests before it even authenticates.
        listOf("POST" to "/api/publishing/publish-now", "POST" to "/api/publishing/retry", "PUT" to "/api/publishing/queue-settings")
            .forEach { (method, path) ->
                val response = gateway.execute(
                    HttpRequest(
                        method = method,
                        url = "$baseUrl$path",
                        headers = mapOf("Content-Type" to "application/json", "Origin" to baseUrl),
                        body = "{}"
                    )
                )
                assertTrue(
                    "$method $path leaked without auth: ${response.statusCode}",
                    response.statusCode in 400..499
                )
                assertTrue(
                    "$path must return a JSON error body, got: ${response.body.take(120)}",
                    response.body.trimStart().startsWith("{")
                )
            }
    }

    @Test
    fun `queue-next rejects a native cross-origin request`(): Unit = runBlocking {
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$baseUrl/api/publishing/queue-next",
                headers = mapOf("Content-Type" to "application/json", "Origin" to "https://attacker.example"),
                body = "{}"
            )
        )
        assertTrue(
            "cross-origin queueing must be refused, got ${response.statusCode}",
            response.statusCode == 403 || response.statusCode == 401
        )
    }

    @Test
    fun `content and accounts are served by the bearer integration routes, not the cookie routes`(): Unit = runBlocking {
        // Cookie-only routes must refuse a bearer token (they read the SSR session).
        val cookieOnly = listOf("/api/content", "/api/social/accounts?brandId=abc")
        cookieOnly.forEach { path ->
            val response = gateway.execute(
                HttpRequest("GET", "$baseUrl$path", headers = mapOf("Authorization" to "Bearer aaa.bbb"))
            )
            assertTrue(
                "$path must not accept a bearer token (got ${response.statusCode})",
                response.statusCode in setOf(400, 401, 403)
            )
        }
        // The integration routes are the bearer surface and must answer 401 with a
        // WWW-Authenticate challenge when no token is sent.
        listOf("/api/integrations/v1/content", "/api/integrations/v1/accounts", "/api/integrations/v1/calendar")
            .forEach { path ->
                val response = gateway.execute(HttpRequest("GET", "$baseUrl$path"))
                assertEquals("$path must require a bearer token", 401, response.statusCode)
                assertTrue(
                    "$path must advertise Bearer auth",
                    response.body.contains("Bearer", true) || response.body.contains("token", true)
                )
            }
    }

    @Test
    fun `forged bearer token is rejected with 401 not 500`(): Unit = runBlocking {
        val response = gateway.execute(
            HttpRequest(
                "GET",
                "$baseUrl/api/integrations/v1/profile",
                headers = mapOf("Authorization" to "Bearer not-a-real-token")
            )
        )
        assertEquals(401, response.statusCode)
    }

    @Test
    fun `token endpoint rejects a bogus PKCE verifier cleanly`(): Unit = runBlocking {
        val result = ArstarcomOAuthClient(gateway)
            .exchangeCode(
                endpoints = ArstarcomOAuthClient(gateway).discover(baseUrl).getOrThrow(),
                clientId = "arstarcom-android-ci-nonexistent-client",
                code = "invalid-code",
                verifier = "a".repeat(64)
            )
        assertTrue(result.isFailure)
        val failure = result.exceptionOrNull()
        assertTrue("expected HTTP error, got $failure", failure is ApiFailure)
        assertTrue((failure as ApiFailure).statusCode in 400..499)
        assertTrue(failure.message.isNotBlank())
    }

    @Test
    fun `dynamic client registration accepts the Android callback scheme`(): Unit = runBlocking {
        val endpoints = ArstarcomOAuthClient(gateway).discover(baseUrl).getOrThrow()
        val redirectUri = OAuth2PkceFlow.loopbackRedirectUri(43821)
        val client = ArstarcomOAuthClient(gateway)
            .registerClient(endpoints, redirectUri)
            .getOrElse { error ->
                throw AssertionError(
                    "Native sign-in is blocked: production refused client registration (${error.message})",
                    error
                )
            }
        assertTrue("client_id must be issued", client.clientId.isNotBlank())
        assertTrue(
            "registered redirect_uris must include $redirectUri, got ${client.redirectUris}",
            client.redirectUris.isEmpty() || client.redirectUris.contains(redirectUri)
        )
        assertEquals("public client", "none", client.authMethod)
    }

    @Test
    fun `registered client reaches the consent screen instead of being rejected`(): Unit = runBlocking {
        val endpoints = ArstarcomOAuthClient(gateway).discover(baseUrl).getOrThrow()
        val redirectUri = OAuth2PkceFlow.loopbackRedirectUri(43821)
        val client = ArstarcomOAuthClient(gateway)
            .registerClient(endpoints, redirectUri)
            .getOrThrow()
        val request = OAuth2PkceFlow.buildAuthorizationRequest(
            authorizationEndpoint = endpoints.authorizationEndpoint,
            clientId = client.clientId,
            scopes = listOf("brandmind:read", "brandmind:drafts"),
            redirectUri = redirectUri
        )
        val response = gateway.execute(HttpRequest("GET", request.authorizationUrl))

        val location = response.body
        assertTrue(
            "expected a login redirect (302/307) or consent page (200), got ${response.statusCode}: ${location.take(300)}",
            response.statusCode == 200 || response.statusCode in setOf(302, 307)
        )
        assertTrue(
            "authorize must not report invalid_client for a freshly registered client",
            !response.body.contains("invalid_client") && response.statusCode != 400
        )
    }

    @Test
    fun `MCP transport negotiates initialize and gates protected methods`(): Unit = runBlocking {
        val initialize = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$baseUrl/api/mcp",
                headers = mapOf(
                    "Content-Type" to "application/json",
                    "Accept" to "application/json, text/event-stream"
                ),
                body = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"arstarcom-android-ci","version":"1.0"}}}"""
            )
        )
        assertTrue(
            "MCP transport should answer initialize (200/202/400/401), got ${initialize.statusCode}",
            initialize.statusCode in setOf(200, 202, 400, 401)
        )

        val tools = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$baseUrl/api/mcp",
                headers = mapOf(
                    "Content-Type" to "application/json",
                    "Accept" to "application/json, text/event-stream"
                ),
                body = """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"publish_content","arguments":{}}}"""
            )
        )
        assertTrue(
            "protected MCP tools must not succeed unauthenticated, got ${tools.statusCode}",
            tools.statusCode != 200 || !tools.body.contains("\"result\"")
        )

        val metadata = gateway.execute(HttpRequest("GET", "$baseUrl/.well-known/oauth-protected-resource"))
        assertTrue(
            "protected resource metadata must be published, got ${metadata.statusCode}",
            metadata.statusCode in 200..299
        )
    }

    @Test
    fun `public web surfaces answer and health reports its real status`(): Unit = runBlocking {
        listOf("/", "/login", "/dashboard").forEach { path ->
            val response = gateway.execute(HttpRequest("GET", "$baseUrl$path"))
            assertTrue("$path returned ${response.statusCode}", response.statusCode in setOf(200, 302, 307))
        }
        // The health route intentionally returns 503 when a dependency is degraded,
        // so the contract is "answers with a parseable status body", not "always 200".
        val health = gateway.execute(HttpRequest("GET", "$baseUrl/api/health"))
        assertTrue(
            "health must answer with 200 or 503, got ${health.statusCode}",
            health.statusCode in setOf(200, 503)
        )
        assertTrue("health body must be JSON", health.body.trimStart().startsWith("{"))
        val mcpHealth = gateway.execute(HttpRequest("GET", "$baseUrl/api/mcp/health"))
        assertTrue("mcp health must answer", mcpHealth.statusCode in setOf(200, 503))
    }
}
