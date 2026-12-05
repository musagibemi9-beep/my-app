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
    fun `production publishes a valid OAuth discovery document`() = runBlocking {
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
    fun `authorization endpoint rejects an unknown client instead of issuing a code`() = runBlocking {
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
    fun `integration API refuses unauthenticated reads`() = runBlocking {
        listOf(
            "/api/integrations/v1/profile",
            "/api/integrations/v1/content",
            "/api/integrations/v1/accounts",
            "/api/integrations/v1/calendar"
        ).forEach { path ->
            val response = gateway.execute(HttpRequest("GET", "$baseUrl$path"))
            assertEquals("$path must require auth", 401, response.statusCode)
        }
    }

    @Test
    fun `publishing routes refuse unauthenticated writes`() = runBlocking {
        listOf(
            "/api/publishing/publish-now",
            "/api/publishing/queue-next",
            "/api/publishing/retry",
            "/api/publishing/queue-settings"
        ).forEach { path ->
            val response = gateway.execute(
                HttpRequest(
                    method = "POST",
                    url = "$baseUrl$path",
                    headers = mapOf("Content-Type" to "application/json"),
                    body = "{}"
                )
            )
            assertTrue(
                "$path leaked without auth: ${response.statusCode}",
                response.statusCode in 400..499
            )
        }
    }

    @Test
    fun `forged bearer token is rejected with 401 not 500`() = runBlocking {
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
    fun `token endpoint rejects a bogus PKCE verifier cleanly`() = runBlocking {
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
    fun `public web surfaces and health endpoints stay reachable`() = runBlocking {
        listOf("/", "/login", "/dashboard", "/api/health", "/api/mcp/health").forEach { path ->
            val response = gateway.execute(HttpRequest("GET", "$baseUrl$path"))
            assertTrue(
                "$path returned ${response.statusCode}",
                response.statusCode in setOf(200, 302, 307)
            )
        }
    }
}
