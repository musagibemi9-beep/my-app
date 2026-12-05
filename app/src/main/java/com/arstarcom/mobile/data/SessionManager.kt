package com.arstarcom.mobile.data

import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.auth.RegisteredClient
import com.arstarcom.mobile.auth.TokenResponse
import com.arstarcom.mobile.net.ApiJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
    fun getPublicationKey(fingerprint: String): String?
    fun savePublicationKey(fingerprint: String, key: String)
}

class InMemorySessionStore : SessionStore {
    private var client: RegisteredClient? = null
    private var endpoints: OAuthEndpoints? = null
    private var current: OAuthSession? = null
    private var brandId: String? = null
    private val publicationKeys = mutableMapOf<String, String>()

    override fun registeredClient(): RegisteredClient? = client
    override fun saveRegisteredClient(client: RegisteredClient) { this.client = client }
    override fun cachedEndpoints(): OAuthEndpoints? = endpoints
    override fun saveEndpoints(endpoints: OAuthEndpoints) { this.endpoints = endpoints }
    override fun session(): OAuthSession? = current
    override fun saveSession(session: OAuthSession) { current = session }
    override fun clearSession() { current = null }
    override fun lastSelectedBrandId(): String? = brandId
    override fun saveSelectedBrandId(brandId: String?) { this.brandId = brandId }
    override fun getPublicationKey(fingerprint: String): String? = publicationKeys[fingerprint]
    override fun savePublicationKey(fingerprint: String, key: String) { publicationKeys[fingerprint] = key }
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
    private val refreshMutex = Mutex()

    /** Why a native session is absent, so the UI can prompt the right action. */
    enum class SignedOutReason { NONE, NEVER_SIGNED_IN, EXPIRED_OR_REVOKED }

    @Volatile private var signedOutReason: SignedOutReason = SignedOutReason.NEVER_SIGNED_IN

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
    suspend fun validAccessToken(): String? = refreshMutex.withLock {
        val session = synchronized(lock) { store.session() } ?: return@withLock null
        if (session.isAccessTokenValid(now())) return@withLock session.accessToken

        val endpoints = store.cachedEndpoints() ?: OAuthEndpoints.production(session.issuer)
        if (session.refreshToken.isBlank()) return@withLock null

        val refreshed = refresher(endpoints, session.clientId, session.refreshToken)
            .getOrElse {
                if (it is CancellationException) throw it
                if (it is com.arstarcom.mobile.net.ApiFailure && it.statusCode in 400..401) {
                    synchronized(lock) {
                        if (store.session() == session) signOut(SignedOutReason.EXPIRED_OR_REVOKED)
                    }
                }
                return@withLock null
            }

        val updated = session.copy(
            accessToken = refreshed.accessToken,
            refreshToken = refreshed.refreshToken?.takeIf(String::isNotBlank) ?: session.refreshToken,
            tokenType = refreshed.tokenType.ifBlank { session.tokenType },
            scopes = refreshed.scopes().ifEmpty { session.scopes },
            accessTokenExpiresAtEpochMs = now() + (refreshed.expiresIn.coerceAtLeast(60) * 1000L)
        )
        synchronized(lock) {
            // A sign-out or a new login while refresh was in flight wins.
            if (store.session() != session) null else {
                store.saveSession(updated)
                updated.accessToken
            }
        }
    }

    /** Persist the request UUID against a SHA-256 fingerprint, not the post text.
     * Identical new-post retries reuse it, even after refresh or process restart.
     * To intentionally publish identical copy again, first create a new draft.
     */
    fun publicationKeyFor(token: String, payload: String): String = synchronized(lock) {
        val account = oauthTokenSubject(token) ?: store.session()?.clientId.orEmpty()
        val fingerprint = java.security.MessageDigest.getInstance("SHA-256")
            .digest((account + "\u0000" + payload).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        store.getPublicationKey(fingerprint) ?: java.util.UUID.randomUUID().toString().also {
            store.savePublicationKey(fingerprint, it)
        }
    }

    fun signOut(reason: SignedOutReason = SignedOutReason.NEVER_SIGNED_IN) {
        synchronized(lock) {
            store.clearSession()
            store.saveSelectedBrandId(null)
            signedOutReason = reason
        }
    }
}

/** ARSTARCOM issues a two-part HMAC-signed OAuth token. Decode the subject
 * only for local identity consistency; this is not signature verification. */
internal fun oauthTokenSubject(token: String): String? = runCatching {
    val parts = token.split('.')
    if (parts.size != 2) return@runCatching null
    val payload = String(java.util.Base64.getUrlDecoder().decode(parts[0]), Charsets.UTF_8)
    val obj = ApiJson.parseToJsonElement(payload).jsonObject
    if (obj["typ"]?.jsonPrimitive?.content != "access") return@runCatching null
    obj["sub"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
}.getOrNull()
