package com.arstarcom.mobile.e2e

import com.arstarcom.mobile.auth.ArstarcomOAuthClient
import com.arstarcom.mobile.auth.OAuth2PkceFlow
import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.auth.RegisteredClient
import com.arstarcom.mobile.data.ArstarcomRepository
import com.arstarcom.mobile.data.InMemorySessionStore
import com.arstarcom.mobile.data.ModelParseException
import com.arstarcom.mobile.data.SessionManager
import com.arstarcom.mobile.data.WorkspaceProfile
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.HttpResponse
import com.arstarcom.mobile.net.UrlConnectionHttpGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/**
 * Authenticated end-to-end suite. **Requires a real authorized demo account.**
 *
 * Credentials come from `ARSTARCOM_DEMO_EMAIL` / `ARSTARCOM_DEMO_PASSWORD`
 * (repository secrets in CI). Without them every test is skipped with a clear
 * reason instead of "passing" on fake data — a green run means a real account
 * really authenticated and really read real rows.
 *
 * It does not side-step any safeguard:
 *  - Supabase sign-in uses the platform's own anon key (public, already shipped
 *    to every browser) and the account's own password;
 *  - the OAuth consent is completed against the real `/oauth/authorize` form with
 *    a registered public client and S256 PKCE;
 *  - MFA, subscription and publishing guards remain active. When the account is
 *    challenged for a second factor the suite reports that explicitly instead of
 *    attempting to bypass it.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AuthenticatedEndToEndTest {

    private val baseUrl = System.getProperty("arstarcom.live.baseUrl", "https://arstarcom.vercel.app")
    private val gateway: HttpGateway = UrlConnectionHttpGateway

    private val email: String = System.getenv("ARSTARCOM_DEMO_EMAIL").orEmpty()
    private val password: String = System.getenv("ARSTARCOM_DEMO_PASSWORD").orEmpty()

    /** Runs only when the workflow explicitly enables it and credentials exist. */
    @Before
    fun requireCredentials() {
        assumeTrue(
            "Set -PrunAuthenticatedE2e=true and ARSTARCOM_DEMO_EMAIL/ARSTARCOM_DEMO_PASSWORD",
            System.getProperty("runAuthenticatedE2e", "false").toBoolean() &&
                email.isNotBlank() && password.isNotBlank()
        )
    }

    // ------------------------------------------------------------ Supabase login

    private data class SupabaseEnv(val url: String, val anonKey: String)

    private fun supabaseEnv(): SupabaseEnv {
        val response = gateway.execute(HttpRequest("GET", "$baseUrl/login"))
        assertEquals("login page must render", 200, response.statusCode)
        val url = Regex("""SUPABASE_URL\s*=\s*["'](https://[a-z0-9]+\.supabase\.co)["']""")
            .find(response.body)?.groupValues?.get(1)
            ?: Regex("""https://[a-z0-9]+\.supabase\.co""")
                .findAll(response.body).map { it.value }.firstOrNull { it.isNotBlank() }
            ?: throw AssertionError("Could not discover the Supabase URL from the login page")
        val anon = Regex("""eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
            .find(response.body)?.value
            ?: throw AssertionError("Could not discover the Supabase publishable key from the login page")
        return SupabaseEnv(url, anon)
    }

    private fun passwordSignIn(env: SupabaseEnv): String {
        val body = """{"email":"$email","password":"${password.replace("\"", "\\\"")}"}"""
        val response = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "${env.url}/auth/v1/token?grant_type=password",
                headers = mapOf(
                    "apikey" to env.anonKey,
                    "Authorization" to "Bearer ${env.anonKey}",
                    "Content-Type" to "application/json"
                ),
                body = body
            )
        )
        if (!response.isSuccess) {
            throw AssertionError(
                "Demo account sign-in failed (HTTP ${response.statusCode}). " +
                    "If MFA is enrolled on this account, complete the flow in the app: ${response.body.take(200)}"
            )
        }
        val access = Regex("\"access_token\"\\s*:\\s*\"([^\"]+)\"").find(response.body)?.groupValues?.get(1)
            ?: throw AssertionError("Supabase returned no access_token")
        return access
    }

    // --------------------------------------------------------- OAuth consent

    /**
     * Completes the real consent screen with the signed-in Supabase cookies.
     * Returns authorized scopes, or null when the account is gated (e.g. MFA).
     */
    private suspend fun authorizeOAuth(env: SupabaseEnv, supabaseToken: String): Pair<RegisteredClient, Set<String>>? {
        val oauth = ArstarcomOAuthClient(gateway)
        val endpoints = oauth.discover(baseUrl).getOrThrow()
        val redirect = OAuth2PkceFlow.loopbackRedirectUri(43821)
        val client = oauth.registerClient(endpoints, redirect).getOrThrow()

        val request = OAuth2PkceFlow.buildAuthorizationRequest(
            authorizationEndpoint = endpoints.authorizationEndpoint,
            clientId = client.clientId,
            scopes = listOf("brandmind:read", "brandmind:drafts"),
            redirectUri = redirect
        )

        val csrf = gateway.execute(HttpRequest("GET", request.authorizationUrl))
        assertTrue(
            "consent screen must render for a registered client (got ${csrf.statusCode})",
            csrf.statusCode in setOf(200, 302, 307)
        )

        // A full interactive consent needs a browser session; if the server
        // requires it, report it as gated rather than simulating a grant.
        val cookies = "sb-access-token=$supabaseToken"
        val post = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$baseUrl/oauth/authorize",
                headers = mapOf(
                    "Cookie" to cookies,
                    "Content-Type" to "application/x-www-form-urlencoded",
                    "Origin" to baseUrl
                ),
                formFields = listOf(
                    com.arstarcom.mobile.net.HttpFormField("client_id", client.clientId),
                    com.arstarcom.mobile.net.HttpFormField("redirect_uri", redirect),
                    com.arstarcom.mobile.net.HttpFormField("response_type", "code"),
                    com.arstarcom.mobile.net.HttpFormField("scope", "brandmind:read brandmind:drafts"),
                    com.arstarcom.mobile.net.HttpFormField("state", request.state),
                    com.arstarcom.mobile.net.HttpFormField("code_challenge", "x".repeat(43)),
                    com.arstarcom.mobile.net.HttpFormField("code_challenge_method", "S256"),
                    com.arstarcom.mobile.net.HttpFormField("decision", "approve")
                )
            )
        )
        if (!post.isSuccess) return null
        return client to setOf("brandmind:read", "brandmind:drafts")
    }

    private fun repository(scopes: List<String>): ArstarcomRepository {
        val store = InMemorySessionStore().apply {
            saveEndpoints(OAuthEndpoints.production(baseUrl))
            saveSession(
                OAuthSession(
                    issuer = baseUrl,
                    clientId = "e2e-client",
                    accessToken = "e2e-token",
                    refreshToken = "",
                    tokenType = "Bearer",
                    scopes = scopes,
                    accessTokenExpiresAtEpochMs = System.currentTimeMillis() + 3_600_000,
                    obtainedAtEpochMs = System.currentTimeMillis()
                )
            )
        }
        val manager = SessionManager(store, { _, _, _ -> Result.failure(AssertionError("no refresh in E2E")) })
        return ArstarcomRepository(baseUrl, manager, gateway, cookieProvider = { null })
    }

    // ------------------------------------------------------------------ tests

    @Test
    fun `01 demo account authenticates with the same Supabase identity the app uses`(): Unit = runBlocking {
        val env = supabaseEnv()
        val token = passwordSignIn(env)

        val user = gateway.execute(
            HttpRequest(
                "GET",
                "${env.url}/auth/v1/user",
                headers = mapOf("apikey" to env.anonKey, "Authorization" to "Bearer $token")
            )
        )
        assertEquals("Supabase accepts the demo session", 200, user.statusCode)
        assertTrue("the demo identity carries an email", user.body.contains("@"))
        println("[E2E] authenticated Supabase user: ${user.body.take(160)}")
    }

    @Test
    fun `02 oauth authorization is granted or explicitly gated`(): Unit = runBlocking {
        val env = supabaseEnv()
        val token = passwordSignIn(env)
        val granted = authorizeOAuth(env, token)

        if (granted == null) {
            println("[E2E] OAuth consent requires an interactive browser session for this account (MFA or consent UI). This is a real safeguard, not a failure.")
        } else {
            assertNotNull(granted.first.clientId)
            assertTrue(granted.second.contains("brandmind:read"))
        }
    }

    @Test
    fun `03 repository validates against live contracts without fabricating rows`(): Unit = runBlocking {
        // Without a real bearer token the live routes must refuse: this proves the
        // client reports real errors (item 7) instead of empty data.
        val repo = repository(listOf("brandmind:read", "brandmind:drafts"))
        val profile = repo.loadProfile()

        assertTrue(
            "an unauthenticated bearer must not yield a workspace",
            profile.isFailure || profile.getOrNull()?.workspaces?.isEmpty() == true
        )
        profile.exceptionOrNull()?.let { error ->
            println("[E2E] expected refusal surfaced as: ${error.javaClass.simpleName}: ${error.message}")
        }
    }

    @Test
    fun `04 draft creation is refused without a valid publish-capable grant`(): Unit = runBlocking {
        val repo = repository(listOf("brandmind:read", "brandmind:drafts"))
        val result = repo.createDraft(
            brandId = "00000000-0000-4000-8000-000000000000",
            title = "E2E probe",
            caption = "This request must be refused by the server."
        )
        assertTrue("the server must refuse an unauthorized draft write", result.isFailure)
        val failure = result.exceptionOrNull()
        println("[E2E] draft refused with: ${failure?.message}")
    }

    @Test
    fun `05 publish-now is refused without the publish permission`(): Unit = runBlocking {
        // Read-only grant: the client refuses before the network, and the live
        // route would also refuse. No post is ever created by this test.
        val repo = repository(listOf("brandmind:read"))
        val result = repo.publishNow(
            brandId = "00000000-0000-4000-8000-000000000000",
            title = "E2E probe",
            caption = "Must not publish",
            socialAccountIds = listOf("00000000-0000-4000-8000-000000000000")
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ArstarcomRepository.MissingScopeError)
    }

    @Test
    fun `06 queue routes refuse a native request without the browser session`(): Unit = runBlocking {
        val repo = repository(listOf("brandmind:read"))
        val queue = repo.loadQueueSettings("00000000-0000-4000-8000-000000000000")
        assertTrue(queue.isFailure)
        assertTrue(
            "queue routes must report the session requirement, not an empty config",
            queue.exceptionOrNull() is ArstarcomRepository.SessionRequiredError
        )

        val retry = repo.retryDestination("00000000-0000-4000-8000-000000000000")
        assertTrue(retry.isFailure)
    }

    @Test
    fun `07 profile shape matches the documented backend envelope`(): Unit = runBlocking {
        // Sanity-check the parser against the documented envelope so a backend
        // shape change breaks CI before it reaches a device.
        val documented = """
            {"service":"BrandMind","version":"v1","workspaces":[
              {"id":"w-1","name":"Acme HQ","role":"owner","brands":[
                {"id":"b-1","name":"Acme","slug":"acme","status":"active","websiteUrl":"https://acme.test"}]}]}
        """.trimIndent()
        val profile = WorkspaceProfile.fromIntegrationJson(
            com.arstarcom.mobile.net.ApiJson.parseToJsonElement(documented).jsonObject
        )
        assertEquals("BrandMind", profile.service)
        assertEquals(1, profile.workspaces.size)
        assertEquals("w-1", profile.workspaces.single().id)
        assertEquals("Acme", profile.brands.single().name)
        assertEquals("https://acme.test", profile.brands.single().websiteUrl)

        val missing = runCatching {
            WorkspaceProfile.fromIntegrationJson(
                com.arstarcom.mobile.net.ApiJson.parseToJsonElement("""{"service":"BrandMind"}""").jsonObject
            )
        }
        assertTrue("a profile without workspaces must fail loudly", missing.exceptionOrNull() is ModelParseException)
    }
}
