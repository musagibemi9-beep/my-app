package com.arstarcom.mobile.data

import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.auth.RegisteredClient
import com.arstarcom.mobile.auth.TokenResponse

/**
 * Storage contract for native credentials.
 *
 * Production implementation: [EncryptedSessionStore] (Android Keystore +
 * EncryptedSharedPreferences). Tests use an in-memory implementation so no
 * Android dependency leaks into JVM tests.
 */
interface SessionStore {
    fun registeredClient(): RegisteredClient?
    fun saveRegisteredClient(client: RegisteredClient)
    fun cachedEndpoints(): OAuthEndpoints?
    fun saveEndpoints(endpoints: OAuthEndpoints)
    fun session(): OAuthSession?
    fun saveSession(session: OAuthSession)
    fun clearSession()
    fun lastSelectedBrandId(): String?
    fun saveSelectedBrandId(brandId: String?)
}

class InMemorySessionStore : SessionStore {
    private var client: RegisteredClient? = null
    private var endpoints: OAuthEndpoints? = null
    private var current: OAuthSession? = null
    private var brandId: String? = null

    override fun registeredClient(): RegisteredClient? = client
    override fun saveRegisteredClient(client: RegisteredClient) { this.client = client }
    override fun cachedEndpoints(): OAuthEndpoints? = endpoints
    override fun saveEndpoints(endpoints: OAuthEndpoints) { this.endpoints = endpoints }
    override fun session(): OAuthSession? = current
    override fun saveSession(session: OAuthSession) { current = session }
    override fun clearSession() { current = null }
    override fun lastSelectedBrandId(): String? = brandId
    override fun saveSelectedBrandId(brandId: String?) { this.brandId = brandId }
}

/**
 * Single source of truth for the native session lifecycle: refresh-token
 * rotation, expiry checks, and thread-safe mutation.
 */
class SessionManager(
    private val store: SessionStore,
    private val refresher: suspend (endpoints: OAuthEndpoints, clientId: String, refreshToken: String) -> Result<TokenResponse>,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val lock = Any()

    /** Why a native session is absent, so the UI can prompt the right action. */
    enum class SignedOutReason { NONE, NEVER_SIGNED_IN, EXPIRED_OR_REVOKED }

    private var signedOutReason: SignedOutReason = SignedOutReason.NEVER_SIGNED_IN

    fun reason(): SignedOutReason = signedOutReason

    fun currentSession(): OAuthSession? = store.session()

    fun isSignedIn(): Boolean = store.session()?.accessToken?.isNotBlank() == true

    fun saveInitial(session: OAuthSession) {
        synchronized(lock) {
            store.saveSession(session)
            signedOutReason = SignedOutReason.NONE
        }
    }

    /**
     * Returns a usable access token, refreshing when it is about to expire.
     * Returns null only when the session is absent or refresh is rejected
     * (expired/revoked grant) — callers then prompt for re-authorization.
     */
    suspend fun validAccessToken(): String? {
        val session = store.session() ?: return null
        if (session.isAccessTokenValid(now())) return session.accessToken

        val endpoints = store.cachedEndpoints() ?: OAuthEndpoints.production(session.issuer)
        if (session.refreshToken.isBlank()) return null

        val refreshed = refresher(endpoints, session.clientId, session.refreshToken)
            .getOrElse {
                if (it is com.arstarcom.mobile.net.ApiFailure && it.statusCode in 400..401) {
                    signOut(SignedOutReason.EXPIRED_OR_REVOKED)
                }
                return null
            }

        val updated = session.copy(
            accessToken = refreshed.accessToken,
            refreshToken = refreshed.refreshToken?.takeIf(String::isNotBlank) ?: session.refreshToken,
            tokenType = refreshed.tokenType.ifBlank { session.tokenType },
            scopes = refreshed.scopes().ifEmpty { session.scopes },
            accessTokenExpiresAtEpochMs = now() + (refreshed.expiresIn.coerceAtLeast(60) * 1000L)
        )
        synchronized(lock) { store.saveSession(updated) }
        return updated.accessToken
    }

    fun signOut(reason: SignedOutReason = SignedOutReason.NEVER_SIGNED_IN) {
        synchronized(lock) {
            store.clearSession()
            signedOutReason = reason
        }
    }
}
