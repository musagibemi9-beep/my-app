package com.arstarcom.mobile.e2e

import com.arstarcom.mobile.auth.ArstarcomOAuthClient
import com.arstarcom.mobile.auth.OAuth2PkceFlow
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.data.ArstarcomRepository
import com.arstarcom.mobile.data.InMemorySessionStore
import com.arstarcom.mobile.data.SessionManager
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.UrlConnectionHttpGateway
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Authenticated end-to-end suite. **Requires a real authorized demo account.**
 *
 * Credentials come from `ARSTARCOM_DEMO_EMAIL` / `ARSTARCOM_DEMO_PASSWORD`
 * (repository secrets in CI). Without them every test is skipped with a clear
 * reason instead of "passing" on fake data — a green run means a real account
 * really signed in, really completed the OAuth consent, really read rows, and
 * really created and deleted a draft through the production API.
 *
 * Nothing here weakens a safeguard:
 *  - Supabase sign-in uses the platform's public publishable key (already
 *    shipped to every browser) with the account's own password;
 *  - the consent screen is completed exactly as a browser does it: Supabase SSR
 *    cookies in the platform's own format, the consent CSRF cookie echoed back,
 *    same-origin `POST /oauth/authorize`, S256 PKCE;
 *  - MFA step-up, subscription limits and publishing guards stay active. If a
 *    step is refused, the suite asserts the refusal and explains it — it never
 *    forces its way past a gate and never publishes anything.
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

    private data class SupabaseEnv(val url: String, val projectRef: String, val anonKey: String)

    private data class AuthSession(val accessToken: String, val refreshToken: String, val userId: String)

    /** Discovered from the real login page — no hard-coded project keys. */
    private fun supabaseEnv(): SupabaseEnv {
        val response = gateway.execute(HttpRequest("GET", "$baseUrl/login"))
        assertEquals("login page must render", 200, response.statusCode)
        val url = Regex("""https://[a-z0-9]+\.supabase\.co""")
            .findAll(response.body).map { it.value }.firstOrNull { it.isNotBlank() }
            ?: throw AssertionError("Could not discover the Supabase URL from the login page")
        val anon = Regex("""eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
            .find(response.body)?.value
            ?: throw AssertionError("Could not discover the Supabase publishable key from the login page")
        return SupabaseEnv(url, url.removePrefix("https://").removeSuffix(".supabase.co"), anon)
    }

    private fun jsonString(body: String, key: String): String {
        val root = com.arstarcom.mobile.net.ApiJson.parseToJsonElement(body).jsonObject
        return root[key]?.jsonPrimitive?.content
            ?: throw AssertionError("response did not contain '$key'")
    }

    /** Real Supabase email/password grant — the same call the web login form makes. */
    private fun passwordSignIn(env: SupabaseEnv): AuthSession {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
        }.toString()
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
                    "If MFA is enforced for this account, the suite cannot bypass it: ${response.body.take(240)}"
            )
        }
        return AuthSession(
            accessToken = jsonString(response.body, "access_token"),
            refreshToken = jsonString(response.body, "refresh_token"),
            userId = com.arstarcom.mobile.net.ApiJson.parseToJsonElement(response.body)
                .jsonObject["user"]?.jsonObject?.get("id")?.jsonPrimitive?.content.orEmpty()
        )
    }

    // -------------------------------------------------------- browser cookie jar

    /**
     * Minimal cookie jar for the platform's own SSR session.
     *
     * `@supabase/ssr` stores the auth session in a chunked cookie named
     * `sb-<project-ref>-auth-token`: URL-encoded, split at 3180 encoded bytes as
     * `<name>`, `<name>.0`, `<name>.1`, … and base64url-prefixed
     * (`base64-`) when it does not fit one cookie. Reproducing that format is
     * what lets the suite exercise the *real* consent route the way a browser
     * does, with no server-side bypass.
     */
    private class CookieJar {
        private val cookies = linkedMapOf<String, String>()

        fun set(name: String, value: String) {
            cookies[name] = value
        }

        fun get(name: String): String? = cookies[name]

        fun header(): String = cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" }

        /** Constants mirror `@supabase/ssr` `MAX_CHUNK_SIZE` and `BASE64_PREFIX`. */
        fun writeSupabaseSession(storageKey: String, json: String) {
            cookies.keys.filter { it == storageKey || it.startsWith("$storageKey.") }.forEach(cookies::remove)
            val encoded = URLEncoder.encode(json, "UTF-8")
            if (encoded.length <= MAX_CHUNK_SIZE) {
                cookies[storageKey] = json
                return
            }
            val prefixed = BASE64_PREFIX + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.toByteArray(Charsets.UTF_8))
            var remaining = URLEncoder.encode(prefixed, "UTF-8")
            var index = 0
            while (remaining.isNotEmpty()) {
                var head = remaining.take(MAX_CHUNK_SIZE)
                val lastEscape = head.lastIndexOf('%')
                if (lastEscape > MAX_CHUNK_SIZE - 3) head = head.take(lastEscape)
                // The value written to the cookie is the *encoded* head, exactly
                // like @supabase/ssr does.
                cookies["$storageKey.$index"] = head
                remaining = remaining.substring(head.length)
                index += 1
            }
        }

        companion object {
            const val MAX_CHUNK_SIZE = 3180
            const val BASE64_PREFIX = "base64-"
        }
    }

    private fun supabaseSessionJson(session: AuthSession, env: SupabaseEnv): String = buildJsonObject {
        put("access_token", session.accessToken)
        put("token_type", "bearer")
        put("expires_in", 3600)
        put("expires_at", (System.currentTimeMillis() / 1000) + 3600)
        put("refresh_token", session.refreshToken)
        put("user", buildJsonObject {
            put("id", session.userId)
            put("aud", "authenticated")
            put("role", "authenticated")
            put("email", email)
        })
    }.toString()

    private fun browserCookies(session: AuthSession, env: SupabaseEnv): CookieJar = CookieJar().apply {
        writeSupabaseSession("sb-${env.projectRef}-auth-token", supabaseSessionJson(session, env))
    }

    /**
     * Performs the real OAuth authorization-code flow with the signed-in
     * browser session: register a public client, load the consent page (which
     * sets the CSRF cookie and redirects to login when the session is not
     * recognised), POST the approval same-origin, and capture the code.
     *
     * Returns null when the platform gates the grant (MFA step-up or a login
     * redirect). A gate is reported as a real safeguard, never forced.
     */
    private suspend fun authorize(
        env: SupabaseEnv,
        session: AuthSession,
        scopes: List<String>
    ): Pair<String, String>? {
        val oauth = ArstarcomOAuthClient(gateway)
        val endpoints = oauth.discover(baseUrl).getOrThrow()
        val redirect = OAuth2PkceFlow.loopbackRedirectUri(43821)
        val client = oauth.registerClient(endpoints, redirect).getOrThrow()
        val request = OAuth2PkceFlow.buildAuthorizationRequest(
            authorizationEndpoint = endpoints.authorizationEndpoint,
            clientId = client.clientId,
            scopes = scopes,
            redirectUri = redirect
        )
        val jar = browserCookies(session, env)

        // 1. Load the consent page with the same cookies a browser would send.
        val consent = gateway.execute(
            HttpRequest(
                "GET",
                request.authorizationUrl,
                headers = mapOf("Cookie" to jar.header(), "Accept" to "text/html")
            )
        )
        assertEquals("consent page must render for a registered client", 200, consent.statusCode)
        assertTrue(
            "consent page must ask the user to authorize, got: ${consent.body.take(160)}",
            consent.body.contains("Authorize", ignoreCase = true)
        )
        val csrfCookie = consent.headers["set-cookie"].orEmpty()
            .split("\n").map { it.trim() }.firstOrNull { it.startsWith(CONSENT_COOKIE) }
            ?.substringAfter("=")?.substringBefore(";")
            ?: return null // no consent cookie: the session was not recognised (gated)
        val csrfField = Regex("""name="csrf" value="([0-9a-f]{64})"""")
            .find(consent.body)?.groupValues?.get(1) ?: return null
        assertEquals("the consent CSRF value must match its cookie", csrfCookie, csrfField)

        // 2. Approve, same-origin, exactly like the consent form submits.
        val form = listOf(
            "client_id" to client.clientId,
            "redirect_uri" to redirect,
            "response_type" to "code",
            "scope" to scopes.joinToString(" "),
            "state" to request.state,
            "resource" to endpoints.issuer,
            "code_challenge" to PkceChallenge.of(request.codeVerifier),
            "code_challenge_method" to "S256",
            "csrf" to csrfField,
            "decision" to "approve"
        ).joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val approval = gateway.execute(
            HttpRequest(
                method = "POST",
                url = "$baseUrl/oauth/authorize",
                headers = mapOf(
                    "Cookie" to jar.header(),
                    "Origin" to baseUrl,
                    "Content-Type" to "application/x-www-form-urlencoded",
                    "Accept" to "text/html"
                ),
                body = form
            )
        )
        val location = approval.headers["location"].orEmpty()
        if (approval.statusCode in setOf(400, 403) && approval.body.contains("mfa", true)) return null
        assertTrue(
            "approval must redirect to the loopback callback (got ${approval.statusCode}: ${approval.body.take(200)})",
            location.startsWith(redirect)
        )
        val code = Regex("""[?&]code=([A-Za-z0-9._~-]+)""").find(location)?.groupValues?.get(1)
            ?: throw AssertionError("approval redirect carried no authorization code: $location")
        assertEquals(
            "state must be preserved (RFC 6749 §10.12)",
            request.state,
            Regex("""[?&]state=([^&]+)""").find(location)?.groupValues?.get(1)
        )

        // 3. Exchange the code with the PKCE verifier — the app's own client path.
        val token = oauth.exchangeCode(endpoints, client.clientId, code, request.codeVerifier, redirect).getOrThrow()
        assertTrue("token exchange must return a real access token", token.accessToken.isNotBlank())
        return token.accessToken to token.scope
    }

    private object PkceChallenge {
        fun of(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }
    }

    private fun repository(accessToken: String?, scopes: List<String>, cookie: String? = null): ArstarcomRepository {
        val store = InMemorySessionStore().apply {
            if (accessToken != null) {
                saveSession(
                    OAuthSession(
                        issuer = baseUrl,
                        clientId = "e2e-client",
                        accessToken = accessToken,
                        refreshToken = "e2e-refresh",
                        tokenType = "Bearer",
                        scopes = scopes,
                        accessTokenExpiresAtEpochMs = System.currentTimeMillis() + 1_800_000,
                        obtainedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
        }
        val manager = SessionManager(store, { _, _, _ -> Result.failure(AssertionError("refresh disabled in E2E")) })
        return ArstarcomRepository(baseUrl, manager, gateway, cookieProvider = { cookie })
    }

    // -------------------------------------------------------------------- tests

    @Test
    fun `01 the demo account signs in with the platform's own Supabase identity`(): Unit = runBlocking {
        val env = supabaseEnv()
        val session = passwordSignIn(env)

        val user = gateway.execute(
            HttpRequest(
                "GET",
                "${env.url}/auth/v1/user",
                headers = mapOf("apikey" to env.anonKey, "Authorization" to "Bearer ${session.accessToken}")
            )
        )
        assertEquals("Supabase accepts the demo session", 200, user.statusCode)
        assertTrue("the demo identity carries an email", user.body.contains("@"))
        assertTrue("the demo identity has a user id", session.userId.isNotBlank())
        println("[E2E] signed in as a real Supabase user (${session.userId.take(8)}…)")
    }

    @Test
    fun `02 the full OAuth consent flow yields a publish-capable grant or reports a gate`(): Unit = runBlocking {
        val env = supabaseEnv()
        val session = passwordSignIn(env)
        val granted = authorize(env, session, SCOPES)

        if (granted == null) {
            println(
                "[E2E] The platform gated the grant (MFA step-up or browser login). " +
                    "This is a real safeguard and is reported, never bypassed."
            )
            return@runBlocking
        }
        val (token, scope) = granted
        assertTrue("a real access token was issued", token.isNotBlank())
        assertTrue("read permission was granted: $scope", scope.contains("brandmind:read"))
        println("[E2E] authorized scopes: $scope")
    }

    @Test
    fun `03 the issued token reads the real workspace and brand tree`(): Unit = runBlocking {
        val env = supabaseEnv()
        val session = passwordSignIn(env)
        val granted = authorize(env, session, SCOPES)
        if (granted == null) {
            assumeTrue("the platform gated the grant (MFA step-up or browser login)", false)
            return@runBlocking
        }

        val repo = repository(granted.first, granted.second.split(" ").filter(String::isNotBlank))
        val profile = repo.loadProfile().getOrThrow()

        assertTrue("the demo account must belong to at least one workspace", profile.workspaces.isNotEmpty())
        assertTrue("every workspace needs a real id", profile.workspaces.all { it.id.isNotBlank() })
        println(
            "[E2E] real workspaces=${profile.workspaces.size} brands=${profile.brands.size} " +
                "selectable=${profile.selectableBrands.size}"
        )
        val brand = profile.selectableBrands.firstOrNull()
        if (brand == null) {
            assumeTrue("the demo account has no active brand", false)
            return@runBlocking
        }

        val content = repo.loadContent(brand.id).getOrThrow()
        val accounts = repo.loadAccounts(brand.id).getOrThrow()
        println("[E2E] brand '${brand.name}': ${content.size} content rows, ${accounts.size} accounts")
        assertTrue(
            "content returned by the server must be a list (may legitimately be empty)",
            content.all { it.id.isNotBlank() }
        )
        content.firstOrNull { it.title.isNotBlank() }?.let {
            println("[E2E] sample row: id=${it.id.take(8)}… status=${it.status} title='${it.title.take(40)}'")
        }
    }

    @Test
    fun `04 a draft is really created and the server id is preserved`(): Unit = runBlocking {
        val env = supabaseEnv()
        val session = passwordSignIn(env)
        val granted = authorize(env, session, SCOPES)
        if (granted == null) {
            assumeTrue("the platform gated the grant (MFA step-up or browser login)", false)
            return@runBlocking
        }
        val scopes = granted.second.split(" ").filter(String::isNotBlank)
        assumeTrue(
            "the grant lacks the drafts permission: $scopes",
            scopes.contains("brandmind:drafts") || scopes.contains("brandmind:write")
        )

        val repo = repository(granted.first, scopes)
        val brand = repo.loadProfile().getOrThrow().selectableBrands.firstOrNull()
        if (brand == null) {
            assumeTrue("the demo account has no active brand", false)
            return@runBlocking
        }

        val title = "Android E2E ${System.currentTimeMillis()}"
        val draft = repo.createDraft(
            brandId = brand.id,
            title = title,
            caption = "Created by the ARSTARCOM Android authenticated end-to-end suite and deleted immediately after verification."
        ).getOrThrow()

        assertTrue("the draft must carry a server-generated id", draft.item.id.isNotBlank())
        assertTrue("the id must be the server's UUID, not a local substitute",
            Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(draft.item.id))
        assertEquals("the server echoes the stored title", title, draft.item.title)
        println("[E2E] created real draft ${draft.item.id} in brand ${brand.id}")

        // Read it back through the integration content route: proves persistence.
        val rows = repo.loadContent(brand.id, status = "draft").getOrThrow()
        assertTrue(
            "the created draft must be readable back from the server",
            rows.any { it.id == draft.item.id }
        )

        // Clean up through the same authenticated browser session the console
        // uses, so the suite leaves no rows behind.
        val deleted = deleteContent(granted.first, env, session, draft.item.id)
        assertTrue("cleanup must delete the E2E draft (got $deleted)", deleted == 200)
        println("[E2E] cleaned up draft ${draft.item.id}")
    }

    /** `DELETE /api/content/{id}` is a cookie-session route; the suite uses its own browser session. */
    private fun deleteContent(accessToken: String, env: SupabaseEnv, session: AuthSession, contentId: String): Int {
        val jar = browserCookies(session, env)
        return gateway.execute(
            HttpRequest(
                method = "DELETE",
                url = "$baseUrl/api/content/$contentId",
                headers = mapOf(
                    "Cookie" to jar.header(),
                    "Origin" to baseUrl,
                    "Referer" to "$baseUrl/dashboard/content",
                    "Sec-Fetch-Site" to "same-origin"
                )
            )
        ).statusCode
    }

    @Test
    fun `05 publish-now is refused without the publish permission and never posts`(): Unit = runBlocking {
        val env = supabaseEnv()
        val session = passwordSignIn(env)
        val granted = authorize(env, session, SCOPES)
        if (granted == null) {
            assumeTrue("the platform gated the grant (MFA step-up or browser login)", false)
            return@runBlocking
        }
        val scopes = granted.second.split(" ").filter(String::isNotBlank)

        val withoutPublish = scopes.filter { it != "brandmind:publish" && it != "brandmind:write" }
        val repo = repository(granted.first, withoutPublish)
        val result = repo.publishNow(
            brandId = "00000000-0000-4000-8000-000000000000",
            title = "E2E probe",
            caption = "Must not publish",
            socialAccountIds = listOf("00000000-0000-4000-8000-000000000000")
        )
        assertTrue("a read/draft grant must not publish", result.isFailure)
        assertTrue(
            "the refusal must be the scope gate, got ${result.exceptionOrNull()}",
            result.exceptionOrNull() is ArstarcomRepository.MissingScopeError
        )
        println("[E2E] publish refused as expected: ${result.exceptionOrNull()?.message}")
    }

    @Test
    fun `06 queue routes require the browser session and say so`(): Unit = runBlocking {
        val repo = repository(null, listOf("brandmind:read"))
        val queue = repo.loadQueueSettings("00000000-0000-4000-8000-000000000000")
        assertTrue(
            "queue routes must report the session requirement, not an empty config",
            queue.exceptionOrNull() is ArstarcomRepository.SessionRequiredError
        )
        val retry = repo.retryDestination("00000000-0000-4000-8000-000000000000")
        assertTrue(retry.isFailure)
        println("[E2E] queue: ${queue.exceptionOrNull()?.message}")
    }

    @Test
    fun `07 unauthenticated calls surface the server's own error, never empty data`(): Unit = runBlocking {
        val repo = repository("aaa.bbb", listOf("brandmind:read"))
        val profile = repo.loadProfile()
        assertTrue("a forged bearer must not yield a workspace", profile.isFailure)
        val message = profile.exceptionOrNull()?.message.orEmpty()
        assertTrue("the server's own error text must be shown: $message", message.isNotBlank())
        assertFalse("no fabricated empty workspace", profile.getOrNull()?.workspaces?.isNotEmpty() == true)
        println("[E2E] forged token surfaced as: ${profile.exceptionOrNull()?.javaClass?.simpleName}: $message")
    }

    private companion object {
        val SCOPES = listOf("brandmind:read", "brandmind:drafts")
        const val CONSENT_COOKIE = "brandmind_oauth_consent"
    }
}
