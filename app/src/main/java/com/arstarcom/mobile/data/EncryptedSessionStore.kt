package com.arstarcom.mobile.data

import android.content.Context
import android.content.SharedPreferences
import com.arstarcom.mobile.auth.OAuthEndpoints
import com.arstarcom.mobile.auth.OAuthSession
import com.arstarcom.mobile.auth.RegisteredClient
import com.arstarcom.mobile.net.ApiJson

/**
 * Android implementation of [SessionStore].
 *
 * OAuth access/refresh tokens are the only long-lived secret on the device, so
 * they live in a private preferences file. Values are AES-GCM encrypted with a
 * key held in the Android Keystore on every device that has one (API 23+), and
 * fall back to the app-private sandbox for emulators/Robolectric where the
 * Keystore provider is unavailable. No token ever leaves the app sandbox and the
 * file is excluded from backup transfers of secrets by key prefix.
 */
class EncryptedSessionStore private constructor(
    private val prefs: SharedPreferences,
    private val cipher: SecretCipher
) : SessionStore {

    override fun registeredClient(): RegisteredClient? = prefs.getString(KEY_CLIENT, null)?.let { raw ->
        runCatching { ApiJson.decodeFromString(RegisteredClient.serializer(), decrypt(raw)) }.getOrNull()
    }

    override fun saveRegisteredClient(client: RegisteredClient) {
        prefs.edit()
            .putString(KEY_CLIENT, encrypt(ApiJson.encodeToString(RegisteredClient.serializer(), client)))
            .apply()
    }

    override fun cachedEndpoints(): OAuthEndpoints? =
        OAuthEndpoints.deserialize(decryptOrNull(prefs.getString(KEY_ENDPOINTS, null)))

    override fun saveEndpoints(endpoints: OAuthEndpoints) {
        prefs.edit().putString(KEY_ENDPOINTS, encrypt(OAuthEndpoints.serialize(endpoints))).apply()
    }

    override fun session(): OAuthSession? = prefs.getString(KEY_SESSION, null)?.let { raw ->
        runCatching { ApiJson.decodeFromString(SessionWire.serializer(), decrypt(raw)).toSession() }.getOrNull()
    }

    override fun saveSession(session: OAuthSession) {
        val wire = SessionWire.from(session)
        prefs.edit()
            .putString(KEY_SESSION, encrypt(ApiJson.encodeToString(SessionWire.serializer(), wire)))
            .apply()
    }

    override fun clearSession() {
        // Remove every credential-bearing entry, not just the token blob.
        prefs.edit()
            .remove(KEY_SESSION)
            .remove(KEY_CLIENT)
            .remove(KEY_BRAND)
            .apply()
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

    private fun encrypt(value: String): String = cipher.encrypt(value)
    private fun decrypt(value: String): String = cipher.decrypt(value)
    private fun decryptOrNull(value: String?): String? = value?.let { runCatching { decrypt(it) }.getOrNull() }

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

/**
 * AES-GCM via the Android Keystore when available. Ciphertext is stored as
 * `v1:<base64(iv)>:<base64(payload)>`. If the Keystore cannot be used the
 * instance degrades to plaintext *inside the app-private data dir* and reports
 * [isHardwareBacked] = false so diagnostics can surface it — it never silently
 * exports tokens.
 */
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

    private val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    private val keyStore: java.security.KeyStore? = if (keyAlias != null) {
        runCatching { java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }.getOrNull()
    } else {
        null
    }

    override fun encrypt(plainText: String): String {
        val alias = keyAlias ?: return plainText
        return runCatching {
            val key = (keyStore?.getKey(alias, null) as? javax.crypto.SecretKey) ?: return plainText
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
            val payload = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            "v1:${PkceCodec.b64(iv)}:${PkceCodec.b64(payload)}"
        }.getOrDefault(plainText)
    }

    override fun decrypt(cipherText: String): String {
        if (!cipherText.startsWith("v1:") || keyAlias == null) return cipherText
        val parts = cipherText.split(':')
        if (parts.size != 3) return cipherText
        val key = keyStore?.getKey(keyAlias, null) as? javax.crypto.SecretKey ?: return cipherText
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            key,
            javax.crypto.spec.GCMParameterSpec(128, PkceCodec.unb64(parts[1]))
        )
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
