package com.arstarcom.mobile.data

import android.content.Context
import android.content.SharedPreferences
import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.auth.RegisteredClient
import com.arstarcom.mobile.net.ApiJson

/**
 * Android implementation of [SessionStore]. OAuth credentials are encrypted
 * with Android Keystore AES-GCM before persistence. If Keystore cannot be used,
 * credentials remain in process memory only and sign-in is needed after restart.
 * Legacy plaintext records are rejected and removed.
 */
class EncryptedSessionStore private constructor(
    private val prefs: SharedPreferences,
    private val cipher: SecretCipher
) : SessionStore {

    private var memoryClient: RegisteredClient? = null
    private var memoryEndpoints: OAuthEndpoints? = null
    private var memorySession: OAuthSession? = null

    @Synchronized override fun registeredClient(): RegisteredClient? =
        memoryClient ?: readEncrypted(KEY_CLIENT)?.let { raw ->
            runCatching { ApiJson.decodeFromString(RegisteredClient.serializer(), raw) }.getOrNull()
        }

    @Synchronized override fun saveRegisteredClient(client: RegisteredClient) {
        memoryClient = client
        persistEncrypted(KEY_CLIENT, ApiJson.encodeToString(RegisteredClient.serializer(), client))
    }

    @Synchronized override fun cachedEndpoints(): OAuthEndpoints? =
        memoryEndpoints ?: OAuthEndpoints.deserialize(readEncrypted(KEY_ENDPOINTS))

    @Synchronized override fun saveEndpoints(endpoints: OAuthEndpoints) {
        memoryEndpoints = endpoints
        persistEncrypted(KEY_ENDPOINTS, OAuthEndpoints.serialize(endpoints))
    }

    @Synchronized override fun session(): OAuthSession? =
        memorySession ?: readEncrypted(KEY_SESSION)?.let { raw ->
            runCatching { ApiJson.decodeFromString(SessionWire.serializer(), raw).toSession() }.getOrNull()
        }

    @Synchronized override fun saveSession(session: OAuthSession) {
        memorySession = session
        persistEncrypted(KEY_SESSION, ApiJson.encodeToString(SessionWire.serializer(), SessionWire.from(session)))
    }

    @Synchronized override fun clearSession() {
        memorySession = null
        memoryClient = null
        memoryEndpoints = null
        prefs.edit().remove(KEY_SESSION).remove(KEY_CLIENT).remove(KEY_ENDPOINTS).remove(KEY_BRAND).apply()
    }

    override fun lastSelectedBrandId(): String? = prefs.getString(KEY_BRAND, null)
    override fun saveSelectedBrandId(brandId: String?) {
        prefs.edit().apply {
            if (brandId.isNullOrBlank()) remove(KEY_BRAND) else putString(KEY_BRAND, brandId)
        }.apply()
    }

    override fun getPublicationKey(fingerprint: String): String? =
        prefs.getString("publication_key_$fingerprint", null)

    override fun savePublicationKey(fingerprint: String, key: String) {
        // A synchronous durable write must precede a potentially irreversible request.
        check(prefs.edit().putString("publication_key_$fingerprint", key).commit()) {
            "Unable to persist the publication retry key"
        }
    }

    private fun persistEncrypted(key: String, plain: String) {
        val encrypted = runCatching { cipher.encrypt(plain) }.getOrNull()
        if (encrypted == null || !encrypted.startsWith("v1:")) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, encrypted).apply()
        }
    }

    private fun readEncrypted(key: String): String? {
        val value = prefs.getString(key, null) ?: return null
        val decoded = if (value.startsWith("v1:")) runCatching { cipher.decrypt(value) }.getOrNull() else null
        if (decoded == null) prefs.edit().remove(key).apply()
        return decoded
    }

    @kotlinx.serialization.Serializable
    private data class SessionWire(
        val issuer: String,
        val clientId: String,
        val accessToken: String,
        val refreshToken: String,
        val tokenType: String,
        val scopes: List<String>,
        val accessTokenExpiresAtEpochMs: Long,
        val obtainedAtEpochMs: Long,
        val accountLabel: String
    ) {
        fun toSession() = OAuthSession(
            issuer, clientId, accessToken, refreshToken, tokenType,
            scopes, accessTokenExpiresAtEpochMs, obtainedAtEpochMs, accountLabel
        )

        companion object {
            fun from(session: OAuthSession) = SessionWire(
                session.issuer, session.clientId, session.accessToken, session.refreshToken,
                session.tokenType, session.scopes, session.accessTokenExpiresAtEpochMs,
                session.obtainedAtEpochMs, session.accountLabel
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "arstarcom_native_session_v1"
        private const val KEY_CLIENT = "registered_client"
        private const val KEY_ENDPOINTS = "oauth_endpoints"
        private const val KEY_SESSION = "oauth_session"
        private const val KEY_BRAND = "selected_brand_id"

        fun create(context: Context): EncryptedSessionStore {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return EncryptedSessionStore(prefs, SecretCipher.create(context))
        }
    }
}

/** Keystore-backed AES-GCM. Unavailable keys fail closed, never returning plaintext. */
interface SecretCipher {
    val isHardwareBacked: Boolean
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String

    companion object {
        fun create(context: Context): SecretCipher = KeystoreSecretCipher.createOrFallback()
    }
}

class KeystoreSecretCipher private constructor(
    private val keyAlias: String?,
    override val isHardwareBacked: Boolean
) : SecretCipher {

    private val keyStore: java.security.KeyStore? = if (keyAlias != null) {
        runCatching { java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }.getOrNull()
    } else {
        null
    }

    override fun encrypt(plainText: String): String {
        val alias = checkNotNull(keyAlias) { "Android Keystore unavailable" }
        val key = checkNotNull(keyStore?.getKey(alias, null) as? javax.crypto.SecretKey) { "Keystore key unavailable" }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        val payload = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return "v1:${PkceCodec.b64(cipher.iv)}:${PkceCodec.b64(payload)}"
    }

    override fun decrypt(cipherText: String): String {
        val alias = checkNotNull(keyAlias) { "Android Keystore unavailable" }
        require(cipherText.startsWith("v1:")) { "Unencrypted session record" }
        val parts = cipherText.split(':')
        require(parts.size == 3) { "Malformed encrypted session record" }
        val key = checkNotNull(keyStore?.getKey(alias, null) as? javax.crypto.SecretKey)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key,
            javax.crypto.spec.GCMParameterSpec(128, PkceCodec.unb64(parts[1])))
        return String(cipher.doFinal(PkceCodec.unb64(parts[2])), Charsets.UTF_8)
    }

    companion object {
        private const val ALIAS = "arstarcom_oauth_session_v1"

        fun createOrFallback(): SecretCipher {
            val probed = runCatching {
                val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (!store.containsAlias(ALIAS)) {
                    val generator = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
                    generator.init(
                        android.security.keystore.KeyGenParameterSpec.Builder(
                            ALIAS,
                            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                                android.security.keystore.KeyProperties.PURPOSE_DECRYPT
                        )
                            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build()
                    )
                    generator.generateKey()
                }
                store.getKey(ALIAS, null) != null
            }.getOrDefault(false)

            return if (probed) {
                KeystoreSecretCipher(ALIAS, isHardwareBacked = true)
            } else {
                KeystoreSecretCipher(keyAlias = null, isHardwareBacked = false)
            }
        }
    }
}

internal object PkceCodec {
    fun b64(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)
    fun unb64(value: String): ByteArray = java.util.Base64.getDecoder().decode(value)
}
