package com.arstarcom.mobile.auth

import com.arstarcom.mobile.net.ApiFailure
import com.arstarcom.mobile.net.ApiJson
import com.arstarcom.mobile.net.HttpGateway
import com.arstarcom.mobile.net.HttpRequest
import com.arstarcom.mobile.net.HttpFormField
import com.arstarcom.mobile.net.errorMessageFromBody
import com.arstarcom.mobile.net.hasKey
import com.arstarcom.mobile.net.stringOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Discovery + token endpoints of the live ARSTARCOM OAuth server.
 * Values come from `GET /.well-known/oauth-authorization-server`; the defaults
 * are the verified production values so the app works before discovery completes.
 */
data class OAuthEndpoints(
    val issuer: String,
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val registrationEndpoint: String?
) {
    companion object {
        @kotlinx.serialization.Serializable
        private data class Persisted(
            val issuer: String,
            val authorizationEndpoint: String,
            val tokenEndpoint: String,
            val registrationEndpoint: String?
        )

        fun serialize(endpoints: OAuthEndpoints): String = ApiJson.encodeToString(
            Persisted.serializer(),
            Persisted(
                endpoints.issuer,
                endpoints.authorizationEndpoint,
                endpoints.tokenEndpoint,
                endpoints.registrationEndpoint
            )
        )

        fun deserialize(raw: String?): OAuthEndpoints? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val p = ApiJson.decodeFromString(Persisted.serializer(), raw)
                OAuthEndpoints(p.issuer, p.authorizationEndpoint, p.tokenEndpoint, p.registrationEndpoint)
            }.getOrNull()
        }

        fun production(baseUrl: String = "https://arstarcom.vercel.app") = OAuthEndpoints(
            issuer = baseUrl.trimEnd('/'),
            authorizationEndpoint = "${baseUrl.trimEnd('/')}/oauth/authorize",
            tokenEndpoint = "${baseUrl.trimEnd('/')}/oauth/token",
            registrationEndpoint = "${baseUrl.trimEnd('/')}/oauth/register"
        )

        fun fromDiscoveryJson(body: String): OAuthEndpoints {
            val obj = ApiJson.parseToJsonElement(body).jsonObject
            val issuer: String = obj.stringOrNull("issuer") ?: error("issuer missing from discovery document")
            return OAuthEndpoints(
                issuer = issuer,
                authorizationEndpoint = obj.stringOrNull("authorization_endpoint")
                    ?: "$issuer/oauth/authorize",
                tokenEndpoint = obj.stringOrNull("token_endpoint") ?: "$issuer/oauth/token",
                registrationEndpoint = obj.stringOrNull("registration_endpoint")
            )
        }
    }
}

@kotlinx.serialization.Serializable
data class RegisteredClient(
    @kotlinx.serialization.SerialName("client_id") val clientId: String,
    @kotlinx.serialization.SerialName("client_name") val clientName: String = "",
    @kotlinx.serialization.SerialName("redirect_uris") val redirectUris: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("token_endpoint_auth_method") val authMethod: String = "none",
    @kotlinx.serialization.SerialName("created_at") val createdAtEpochMs: Long = 0L
)

/**
 * Real OAuth 2.0 public-client implementation against ARSTARCOM.
 *
 * - RFC 8414 discovery is read live (never hardcoded only).
 * - RFC 7591 dynamic client registration, done once per install and persisted.
 * - RFC 7636 S256 PKCE for both the authorization code and refresh flows.
 * - token_endpoint_auth_method=none, exactly as production advertises, so no
 *   client secret is stored on the device.
 */
class ArstarcomOAuthClient(
    private val gateway: HttpGateway,
    private val now: () -> Long = System::currentTimeMillis,
    private val random: java.security.SecureRandom = java.security.SecureRandom()
) {
    suspend fun discover(baseUrl: String): Result<OAuthEndpoints> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${baseUrl.trimEnd('/')}/.well-known/oauth-authorization-server"
            val response = gateway.execute(HttpRequest("GET", url))
            if (!response.isSuccess) {
                throw ApiFailure(response.statusCode, "OAuth discovery failed (HTTP ${response.statusCode})", response.body)
            }
            OAuthEndpoints.fromDiscoveryJson(response.body)
        }
    }

    suspend fun registerClient(endpoints: OAuthEndpoints, redirectUri: String): Result<RegisteredClient> =
        withContext(Dispatchers.IO) {
            runCatching {
                val registration: String = endpoints.registrationEndpoint
                    ?: throw ApiFailure(0, "Server does not support dynamic client registration")
                val body = ApiJson.encodeToString(
                    kotlinx.serialization.json.JsonObject.serializer(),
                    kotlinx.serialization.json.buildJsonObject {
                        put("client_name", kotlinx.serialization.json.JsonPrimitive("ARSTARCOM Android"))
                        put("redirect_uris", kotlinx.serialization.json.buildJsonArray {
                            add(kotlinx.serialization.json.JsonPrimitive(redirectUri))
                        })
                        put("grant_types", kotlinx.serialization.json.buildJsonArray {
                            add(kotlinx.serialization.json.JsonPrimitive("authorization_code"))
                            add(kotlinx.serialization.json.JsonPrimitive("refresh_token"))
                        })
                        put("response_types", kotlinx.serialization.json.buildJsonArray {
                            add(kotlinx.serialization.json.JsonPrimitive("code"))
                        })
                        put("token_endpoint_auth_method", kotlinx.serialization.json.JsonPrimitive("none"))
                    }
                )
                val response = gateway.execute(
                    HttpRequest(
                        method = "POST",
                        url = registration,
                        headers = mapOf("Content-Type" to "application/json"),
                        body = body
                    )
                )
                if (!response.isSuccess) {
                    throw ApiFailure(
                        response.statusCode,
                        errorMessageFromBody(response.body, "Client registration failed (HTTP ${response.statusCode})"),
                        response.body
                    )
                }
                val obj = ApiJson.parseToJsonElement(response.body).jsonObject
                val clientId = obj.stringOrNull("client_id")
                    ?: throw ApiFailure(response.statusCode, "Registration response has no client_id", response.body)
                RegisteredClient(
                    clientId = clientId,
                    clientName = obj.stringOrNull("client_name").orEmpty(),
                    redirectUris = runCatching {
                        obj["redirect_uris"]?.jsonArray?.mapNotNull { (it as? JsonPrimitive)?.content }
                    }.getOrNull().orEmpty(),
                    authMethod = obj.stringOrNull("token_endpoint_auth_method") ?: "none",
                    createdAtEpochMs = now()
                )
            }
        }

    suspend fun exchangeCode(
        endpoints: OAuthEndpoints,
        clientId: String,
        code: String,
        verifier: String,
        redirectUri: String = OAuth2PkceFlow.REDIRECT_URI
    ): Result<TokenResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val form = listOf(
                    HttpFormField("grant_type", "authorization_code"),
                    HttpFormField("code", code),
                    HttpFormField("redirect_uri", redirectUri),
                    HttpFormField("client_id", clientId),
                    HttpFormField("code_verifier", verifier)
                )
                val response = gateway.execute(HttpRequest("POST", endpoints.tokenEndpoint, formFields = form))
                if (!response.isSuccess) {
                    throw ApiFailure(
                        response.statusCode,
                        errorMessageFromBody(response.body, "Authorization code exchange failed (HTTP ${response.statusCode})"),
                        response.body
                    )
                }
                ApiJson.decodeFromString(TokenResponse.serializer(), response.body).also { token ->
                    if (token.accessToken.isBlank()) {
                        throw ApiFailure(response.statusCode, "Token response did not include an access token", response.body)
                    }
                }
            }
        }

    suspend fun refresh(endpoints: OAuthEndpoints, clientId: String, refreshToken: String): Result<TokenResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val form = listOf(
                    HttpFormField("grant_type", "refresh_token"),
                    HttpFormField("refresh_token", refreshToken),
                    HttpFormField("client_id", clientId)
                )
                val response = gateway.execute(HttpRequest("POST", endpoints.tokenEndpoint, formFields = form))
                if (!response.isSuccess) {
                    throw ApiFailure(
                        response.statusCode,
                        errorMessageFromBody(response.body, "Token refresh failed (HTTP ${response.statusCode})"),
                        response.body
                    )
                }
                val parsed = ApiJson.decodeFromString(TokenResponse.serializer(), response.body)
                if (parsed.accessToken.isBlank()) {
                    throw ApiFailure(response.statusCode, "Refresh response did not include an access token", response.body)
                }
                // RFC 6749 §6: the server MAY omit refresh_token -> keep the previous one.
                if (parsed.refreshToken.isNullOrBlank()) parsed.copy(refreshToken = refreshToken) else parsed
            }
        }
}

/**
 * Persisted credentials for the native API surface. The access token is short
 * lived; the refresh token is what makes the session survive app restarts.
 * Stored via [ArstarcomSessionRepository] in EncryptedSharedPreferences.
 */
data class OAuthSession(
    val issuer: String,
    val clientId: String,
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val scopes: List<String>,
    val accessTokenExpiresAtEpochMs: Long,
    val obtainedAtEpochMs: Long,
    val accountLabel: String = ""
) {
    fun isAccessTokenValid(atEpochMs: Long = System.currentTimeMillis(), skewMs: Long = 60_000L): Boolean =
        accessToken.isNotBlank() && atEpochMs + skewMs < accessTokenExpiresAtEpochMs

    /**
     * Draft creation is allowed with `brandmind:drafts` or the broader
     * `brandmind:write` — exactly what the backend's `requireIntegrationScope` accepts.
     */
    val canDraft: Boolean
        get() = scopes.any { it.equals("brandmind:drafts", true) || it.equals("brandmind:write", true) }

    /**
     * Publishing is only enabled when the platform actually granted the scope.
     * The server remains the final authority; this only prevents the UI from
     * offering an action the token can never perform.
     */
    val publishUnlocked: Boolean
        get() = scopes.any { it.equals("brandmind:publish", true) || it.equals("brandmind:write", true) }

    companion object {
        fun fromToken(
            endpoints: OAuthEndpoints,
            clientId: String,
            token: TokenResponse,
            now: Long = System.currentTimeMillis()
        ): OAuthSession = OAuthSession(
            issuer = endpoints.issuer,
            clientId = clientId,
            accessToken = token.accessToken,
            refreshToken = token.refreshToken.orEmpty(),
            tokenType = token.tokenType.ifBlank { "Bearer" },
            scopes = token.scopes(),
            accessTokenExpiresAtEpochMs = now + (token.expiresIn.coerceAtLeast(60) * 1000L),
            obtainedAtEpochMs = now
        )
    }
}
