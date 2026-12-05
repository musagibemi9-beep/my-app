package com.arstarcom.mobile.data

import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.auth.TokenResponse
import com.arstarcom.mobile.net.ApiFailure
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionManagerTest {

    private val now = 1_800_000_000_000L

    private fun session(
        accessExpiresAt: Long = now + 3_600_000,
        refreshToken: String = "refresh-1",
        scopes: List<String> = listOf("brandmind:read")
    ) = OAuthSession(
        issuer = "https://arstarcom.vercel.app",
        clientId = "client-1",
        accessToken = "access-1",
        refreshToken = refreshToken,
        tokenType = "Bearer",
        scopes = scopes,
        accessTokenExpiresAtEpochMs = accessExpiresAt,
        obtainedAtEpochMs = now
    )

    @Test
    fun `valid token is returned without refreshing`() = runTest {
        var refreshCalls = 0
        val store = InMemorySessionStore().apply { saveSession(this@SessionManagerTest.session()) }
        val manager = SessionManager(store, { _, _, _ -> refreshCalls++; Result.failure(AssertionError()) }, { now })

        assertEquals("access-1", manager.validAccessToken())
        assertEquals(0, refreshCalls)
    }

    @Test
    fun `expiring token is refreshed and persisted with rotation`() = runTest {
        val store = InMemorySessionStore().apply {
            saveSession(session(accessExpiresAt = now - 1))
            saveEndpoints(OAuthEndpoints.production())
        }
        val manager = SessionManager(
            store,
            { _, clientId, refreshToken ->
                assertEquals("client-1", clientId)
                assertEquals("refresh-1", refreshToken)
                Result.success(
                    TokenResponse(
                        accessToken = "access-2",
                        expiresIn = 3600,
                        refreshToken = "refresh-2",
                        scope = "brandmind:read brandmind:publish"
                    )
                )
            },
            { now }
        )

        assertEquals("access-2", manager.validAccessToken())
        val persisted = requireNotNull(store.session())
        assertEquals("access-2", persisted.accessToken)
        assertEquals("refresh-2", persisted.refreshToken)
        assertEquals(now + 3_600_000, persisted.accessTokenExpiresAtEpochMs)
        assertTrue(persisted.publishUnlocked)
    }

    @Test
    fun `rejected refresh clears the session so the UI can demand re-auth`() = runTest {
        val store = InMemorySessionStore().apply { saveSession(session(accessExpiresAt = now - 1)) }
        val manager = SessionManager(
            store,
            { _, _, _ -> Result.failure(ApiFailure(400, "invalid_grant")) },
            { now }
        )

        assertNull(manager.validAccessToken())
        assertNull(store.session())
        assertFalse(manager.isSignedIn())
    }

    @Test
    fun `transient refresh failure keeps the session for retry`() = runTest {
        val store = InMemorySessionStore().apply { saveSession(session(accessExpiresAt = now - 1)) }
        val manager = SessionManager(
            store,
            { _, _, _ -> Result.failure(ApiFailure(503, "upstream unavailable")) },
            { now }
        )

        assertNull(manager.validAccessToken())
        assertTrue(manager.isSignedIn())
    }

    @Test
    fun `missing refresh token expires the session instead of looping`() = runTest {
        val store = InMemorySessionStore().apply {
            saveSession(session(accessExpiresAt = now - 1, refreshToken = ""))
        }
        val manager = SessionManager(store, { _, _, _ -> Result.failure(AssertionError()) }, { now })
        assertNull(manager.validAccessToken())
    }

    @Test
    fun `publish scope detection matches the backend rules`() {
        assertTrue(session(scopes = listOf("brandmind:publish")).publishUnlocked)
        assertTrue(session(scopes = listOf("brandmind:PUBLISH")).publishUnlocked)
        // The backend accepts brandmind:write wherever publish is required.
        assertTrue(session(scopes = listOf("brandmind:write")).publishUnlocked)
        assertFalse(session(scopes = listOf("brandmind:read", "brandmind:drafts")).publishUnlocked)
        assertFalse(session(scopes = listOf("brandmind:publisher")).publishUnlocked)
    }

    @Test
    fun `draft permission matches the backend requireIntegrationScope rules`() {
        assertTrue(session(scopes = listOf("brandmind:drafts")).canDraft)
        assertTrue(session(scopes = listOf("brandmind:write")).canDraft)
        assertFalse(session(scopes = listOf("brandmind:read")).canDraft)
        assertFalse(session(scopes = listOf("brandmind:schedule")).canDraft)
    }

    @Test
    fun `session from token uses server expiry and normalises scope lists`() {
        val session = OAuthSession.fromToken(
            endpoints = OAuthEndpoints.production(),
            clientId = "client-9",
            token = TokenResponse(accessToken = "a", expiresIn = 120, scope = "brandmind:read  brandmind:schedules"),
            now = now
        )
        assertEquals(now + 120_000, session.accessTokenExpiresAtEpochMs)
        assertEquals(listOf("brandmind:read", "brandmind:schedules"), session.scopes)
    }

    @Test
    fun `concurrent refreshes rotate only once`() = runTest {
        val store = InMemorySessionStore().apply { saveSession(session(accessExpiresAt = now - 1)) }
        var calls = 0
        val manager = SessionManager(store, { _, _, _ ->
            calls++
            delay(10)
            Result.success(TokenResponse(accessToken = "rotated", expiresIn = 3600, refreshToken = "rotated-refresh"))
        }, { now })
        val one = async { manager.validAccessToken() }
        val two = async { manager.validAccessToken() }
        assertEquals("rotated", one.await())
        assertEquals("rotated", two.await())
        assertEquals(1, calls)
    }

    @Test
    fun `sign out while refreshing cannot restore the old session`() = runTest {
        val store = InMemorySessionStore().apply { saveSession(session(accessExpiresAt = now - 1)) }
        val manager = SessionManager(store, { _, _, _ ->
            delay(100)
            Result.success(TokenResponse(accessToken = "rotated", expiresIn = 3600))
        }, { now })
        val pending = async { manager.validAccessToken() }
        delay(1)
        manager.signOut()
        assertNull(pending.await())
        assertNull(store.session())
    }

    @Test
    fun `publication retry key persists across session manager recreation`() {
        val store = InMemorySessionStore().apply { saveSession(this@SessionManagerTest.session()) }
        val first = SessionManager(store, { _, _, _ -> Result.failure(AssertionError()) })
        val second = SessionManager(store, { _, _, _ -> Result.failure(AssertionError()) })
        val key = first.publicationKeyFor("access-1", "same payload")
        assertEquals(key, second.publicationKeyFor("access-1", "same payload"))
        assertFalse(key == second.publicationKeyFor("access-1", "different payload"))
    }

    @Test
    fun `unavailable keystore cannot return plaintext credentials`() {
        val cipher = KeystoreSecretCipher.createOrFallback()
        assertTrue(runCatching { cipher.decrypt("plaintext-credential") }.isFailure)
        val result = runCatching { cipher.encrypt("plaintext-credential") }
        assertTrue(result.isFailure || result.getOrThrow().startsWith("v1:"))
    }
}
