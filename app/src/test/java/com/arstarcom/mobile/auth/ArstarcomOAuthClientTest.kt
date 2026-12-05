package com.arstarcom.mobile.auth

import com.arstarcom.mobile.net.ApiFailure
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.HttpResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ArstarcomOAuthClientTest {

    private class RecordingGateway(
        private val handler: (HttpRequest) -> HttpResponse
    ) : HttpGateway {
        val requests = mutableListOf<HttpRequest>()
        override fun execute(request: HttpRequest): HttpResponse {
            requests += request
            return handler(request)
        }
    }

    private val discoveryJson = """
        {
          "issuer": "https://arstarcom.vercel.app",
          "authorization_endpoint": "https://arstarcom.vercel.app/oauth/authorize",
          "token_endpoint": "https://arstarcom.vercel.app/oauth/token",
          "registration_endpoint": "https://arstarcom.vercel.app/oauth/register",
          "scopes_supported": ["brandmind:read","brandmind:plan","brandmind:drafts","brandmind:schedule","brandmind:publish","brandmind:manage","brandmind:write"],
          "grant_types_supported": ["authorization_code","refresh_token"],
          "code_challenge_methods_supported": ["S256"],
          "token_endpoint_auth_methods_supported": ["none"]
        }
    """.trimIndent()

    @Test
    fun `discovery parses the real production document`() = runTest {
        val gateway = RecordingGateway { HttpResponse(200, discoveryJson) }
        val endpoints = ArstarcomOAuthClient(gateway).discover("https://arstarcom.vercel.app").getOrThrow()

        assertEquals("https://arstarcom.vercel.app/oauth/authorize", endpoints.authorizationEndpoint)
        assertEquals("https://arstarcom.vercel.app/oauth/token", endpoints.tokenEndpoint)
        assertEquals("https://arstarcom.vercel.app/oauth/register", endpoints.registrationEndpoint)
        assertEquals(
            "https://arstarcom.vercel.app/.well-known/oauth-authorization-server",
            gateway.requests.single().url
        )
    }

    @Test
    fun `discovery falls back to issuer-relative endpoints when fields are absent`() = runTest {
        val gateway = RecordingGateway { HttpResponse(200, """{"issuer":"https://arstarcom.vercel.app"}""") }
        val endpoints = ArstarcomOAuthClient(gateway).discover("https://arstarcom.vercel.app").getOrThrow()

        assertEquals("https://arstarcom.vercel.app/oauth/authorize", endpoints.authorizationEndpoint)
        assertEquals("https://arstarcom.vercel.app/oauth/token", endpoints.tokenEndpoint)
        assertEquals(null, endpoints.registrationEndpoint)
    }

    @Test
    fun `discovery surfaces HTTP failures instead of fabricating endpoints`() = runTest {
        val gateway = RecordingGateway { HttpResponse(503, "unavailable") }
        val result = ArstarcomOAuthClient(gateway).discover("https://arstarcom.vercel.app")

        assertTrue(result.isFailure)
        assertEquals(503, (result.exceptionOrNull() as ApiFailure).statusCode)
    }

    @Test
    fun `dynamic registration posts a public PKCE client and returns the client id`() = runTest {
        val gateway = RecordingGateway { request ->
            if (request.url.endsWith("/oauth/register")) {
                HttpResponse(201, """{"client_id":"arstarcom-android-7f3a","client_name":"ARSTARCOM Android","redirect_uris":["arstarcom://oauth/callback"],"token_endpoint_auth_method":"none"}""")
            } else {
                HttpResponse(404, "")
            }
        }
        val redirectUri = OAuth2PkceFlow.loopbackRedirectUri(43821)
        val client = ArstarcomOAuthClient(gateway)
            .registerClient(OAuthEndpoints.production(), redirectUri)
            .getOrThrow()

        assertEquals("arstarcom-android-7f3a", client.clientId)
        assertEquals("none", client.authMethod)
        assertEquals(listOf("arstarcom://oauth/callback"), client.redirectUris)

        val body = gateway.requests.single().body.orEmpty()
        assertTrue(body.contains("\"token_endpoint_auth_method\":\"none\""))
        assertTrue("loopback URI must be registered: $body", body.contains(redirectUri))
        assertFalse("custom schemes are rejected by production", body.contains("arstarcom://"))
        assertTrue(body.contains("authorization_code"))
        assertFalse(body.contains("client_secret"))
    }

    @Test
    fun `registration without a registration endpoint fails with a clear message`() = runTest {
        val endpoints = OAuthEndpoints.production().copy(registrationEndpoint = null)
        val result = ArstarcomOAuthClient(RecordingGateway { HttpResponse(200, "{}") })
            .registerClient(endpoints, OAuth2PkceFlow.REDIRECT_URI)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("dynamic client registration") == true)
    }

    @Test
    fun `code exchange sends PKCE verifier and parses the token`() = runTest {
        val gateway = RecordingGateway { request ->
            assertTrue(request.url.endsWith("/oauth/token"))
            HttpResponse(200, """{"access_token":"at-123","token_type":"Bearer","expires_in":3600,"refresh_token":"rt-456","scope":"brandmind:read brandmind:drafts"}""")
        }
        val token = ArstarcomOAuthClient(gateway)
            .exchangeCode(OAuthEndpoints.production(), "client-1", "code-9", "verifier-9")
            .getOrThrow()

        assertEquals("at-123", token.accessToken)
        assertEquals("rt-456", token.refreshToken)
        assertEquals(listOf("brandmind:read", "brandmind:drafts"), token.scopes())

        val fields = gateway.requests.single().formFields.orEmpty().associate { it.name to it.value }
        assertEquals("authorization_code", fields["grant_type"])
        assertEquals("code-9", fields["code"])
        assertEquals("verifier-9", fields["code_verifier"])
        assertEquals("client-1", fields["client_id"])
        assertEquals(OAuth2PkceFlow.REDIRECT_URI, fields["redirect_uri"])
        assertTrue(fields["redirect_uri"].orEmpty().startsWith("http://127.0.0.1:"))
        assertFalse(fields.containsKey("client_secret"))
    }

    @Test
    fun `token errors keep the RFC error code for the UI`() = runTest {
        val gateway = RecordingGateway {
            HttpResponse(400, """{"error":"invalid_grant","error_description":"PKCE verification failed"}""")
        }
        val result = ArstarcomOAuthClient(gateway)
            .exchangeCode(OAuthEndpoints.production(), "client-1", "code-9", "bad")
        val failure = result.exceptionOrNull() as ApiFailure
        assertEquals(400, failure.statusCode)
        assertTrue(failure.message.contains("PKCE verification failed"))
    }

    @Test
    fun `refresh keeps the previous refresh token when the server rotates silently`() = runTest {
        val gateway = RecordingGateway {
            HttpResponse(200, """{"access_token":"at-new","token_type":"Bearer","expires_in":1800,"scope":"brandmind:read"}""")
        }
        val token = ArstarcomOAuthClient(gateway)
            .refresh(OAuthEndpoints.production(), "client-1", "rt-old")
            .getOrThrow()
        assertEquals("at-new", token.accessToken)
        assertEquals("rt-old", token.refreshToken)
    }

    @Test
    fun `network failures are reported as failures, not silently swallowed`() = runTest {
        val gateway = RecordingGateway { throw IOException("Unable to resolve host") }
        val result = ArstarcomOAuthClient(gateway).discover("https://arstarcom.vercel.app")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
    }
}
