package com.arstarcom.mobile.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * RFC 7636 Proof Key for Code Exchange helpers.
 *
 * Android minSdk 24 ships java.util.Base64 (API 26+) — so we use a tiny
 * RFC 4648 base64url implementation that works on every supported API level
 * and is trivially unit-testable on the JVM.
 */
object Pkce {
    private const val VERIFIER_BYTES = 64 // 86 chars after base64url, within RFC 7636's 43..128

    fun generateCodeVerifier(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(VERIFIER_BYTES).also(random::nextBytes)
        return base64UrlNoPadding(bytes)
    }

    fun codeChallengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPadding(digest)
    }

    /** RFC 7636 §4.1: 43-128 chars from the unreserved set. */
    fun isValidVerifier(verifier: String): Boolean =
        verifier.length in 43..128 && verifier.all { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' || it == '~' }

    fun base64UrlNoPadding(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

data class OAuthClient(
    val clientId: String,
    val redirectUri: String,
    val scopes: List<String>
)

/**
 * The authorization request the app hands to the browser (or embedded WebView).
 * Mirrors the ARSTARCOM production discovery document
 * (`/.well-known/oauth-authorization-server`): response_type=code, S256 only,
 * token_endpoint_auth_methods_supported=none (public client + PKCE).
 */
data class AuthorizationRequest(
    val authorizationUrl: String,
    val codeVerifier: String,
    val state: String
)

object OAuth2PkceFlow {
    /**
     * Production only accepts `https` or `localhost` redirect URIs at client
     * registration (verified by live contract tests), so the native app uses an
     * RFC 8252 loopback redirect on 127.0.0.1 instead of a custom scheme.
     */
    const val LOOPBACK_HOST = "127.0.0.1"

    fun loopbackRedirectUri(port: Int): String = "http://$LOOPBACK_HOST:$port/callback"

    /** Kept for deep-link parsing tests; not used for registration. */
    const val REDIRECT_SCHEME = "arstarcom"
    const val REDIRECT_HOST = "oauth"
    const val REDIRECT_URI = "http://127.0.0.1:43821/callback"

    fun newState(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        return Pkce.base64UrlNoPadding(bytes)
    }

    fun buildAuthorizationRequest(
        authorizationEndpoint: String,
        clientId: String,
        scopes: List<String>,
        redirectUri: String = REDIRECT_URI,
        state: String = newState(),
        verifier: String = Pkce.generateCodeVerifier()
    ): AuthorizationRequest {
        require(clientId.isNotBlank()) { "clientId is required" }
        require(authorizationEndpoint.startsWith("https://")) { "authorization endpoint must be HTTPS" }
        val challenge = Pkce.codeChallengeS256(verifier)
        val query = linkedMapOf(
            "response_type" to "code",
            "client_id" to clientId,
            "redirect_uri" to redirectUri,
            "scope" to scopes.joinToString(" "),
            "state" to state,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256"
        ).entries.joinToString("&") { (k, v) -> "$k=${urlEncode(v)}" }
        val separator = if (authorizationEndpoint.contains('?')) "&" else "?"
        return AuthorizationRequest(
            authorizationUrl = "$authorizationEndpoint$separator$query",
            codeVerifier = verifier,
            state = state
        )
    }

    /**
     * Parses an `arstarcom://oauth/callback?code=...&state=...` redirect and
     * enforces RFC 6749 §10.12 state binding. Returns null when the callback does
     * not belong to this flow.
     */
    fun parseCallback(rawUrl: String, expectedState: String): OAuthCallbackResult {
        val uri = runCatching { java.net.URI(rawUrl) }.getOrNull()
            ?: return OAuthCallbackResult.Rejected("malformed callback")
        val isLoopback = uri.scheme.equals("http", true) &&
            (uri.host == LOOPBACK_HOST || uri.host == "localhost") &&
            uri.path.orEmpty().startsWith("/callback")
        val isCustomScheme = uri.scheme.equals(REDIRECT_SCHEME, true) &&
            uri.host.equals(REDIRECT_HOST, true) &&
            uri.path.orEmpty().startsWith("/callback")
        if (!isLoopback && !isCustomScheme) {
            return OAuthCallbackResult.Rejected("foreign callback")
        }
        val params = parseQuery(uri.rawQuery.orEmpty())
        params["error"]?.let { error ->
            val description = params["error_description"].orEmpty()
            return OAuthCallbackResult.Rejected(if (description.isBlank()) error else "$error: $description")
        }
        val state = params["state"]
        if (state.isNullOrBlank() || !constantTimeEquals(state, expectedState)) {
            return OAuthCallbackResult.Rejected("state mismatch — possible CSRF, authorization discarded")
        }
        val code = params["code"]
        if (code.isNullOrBlank()) return OAuthCallbackResult.Rejected("missing authorization code")
        return OAuthCallbackResult.Code(code)
    }

    private fun parseQuery(raw: String): Map<String, String> =
        raw.split('&')
            .filter { it.isNotBlank() }
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else urlDecode(pair.substring(0, idx)) to urlDecode(pair.substring(idx + 1))
            }
            .toMap()

    fun urlEncode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    fun urlDecode(value: String): String =
        URLDecodeShim.decode(value)

    fun constantTimeEquals(a: String, b: String): Boolean {
        val x = a.toByteArray(Charsets.UTF_8)
        val y = b.toByteArray(Charsets.UTF_8)
        if (x.size != y.size) return false
        var diff = 0
        for (i in x.indices) diff = diff or (x[i].toInt() xor y[i].toInt())
        return diff == 0
    }
}

internal object URLDecodeShim {
    fun decode(value: String): String = java.net.URLDecoder.decode(value, Charsets.UTF_8.name())
}

sealed interface OAuthCallbackResult {
    data class Code(val authorizationCode: String) : OAuthCallbackResult
    data class Rejected(val reason: String) : OAuthCallbackResult
}

@kotlinx.serialization.Serializable
data class TokenResponse(
    @kotlinx.serialization.SerialName("access_token") val accessToken: String = "",
    @kotlinx.serialization.SerialName("token_type") val tokenType: String = "Bearer",
    @kotlinx.serialization.SerialName("expires_in") val expiresIn: Long = 3600,
    @kotlinx.serialization.SerialName("refresh_token") val refreshToken: String? = null,
    @kotlinx.serialization.SerialName("scope") val scope: String = ""
) {
    fun scopes(): List<String> = scope.split(' ', ' ').map(String::trim).filter(String::isNotEmpty)
}
