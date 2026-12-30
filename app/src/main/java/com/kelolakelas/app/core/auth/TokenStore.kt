package com.kelolakelas.app.core.auth

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64

@Serializable
data class StoredTokens(
    val accessToken: String,
    val refreshToken: String,
    val sessionId: String? = null,
    val accessExpiresAt: String? = null,
    val refreshExpiresAt: String? = null,
) {
    fun updatingAccessToken(
        newAccessToken: String,
        sessionId: String? = null,
        accessExpiresAt: String? = null,
    ): StoredTokens = copy(
        accessToken = newAccessToken,
        sessionId = sessionId ?: this.sessionId,
        accessExpiresAt = accessExpiresAt ?: this.accessExpiresAt,
    )
}

interface TokenStore {
    suspend fun load(): StoredTokens?
    suspend fun save(tokens: StoredTokens)
    suspend fun clear()
}

class InMemoryTokenStore(initial: StoredTokens? = null) : TokenStore {
    @Volatile
    private var stored: StoredTokens? = initial

    override suspend fun load(): StoredTokens? = stored

    override suspend fun save(tokens: StoredTokens) {
        stored = tokens
    }

    override suspend fun clear() {
        stored = null
    }
}

private val Context.encryptedAuthDataStore by preferencesDataStore(name = "kelolakelas_auth_secure")

/**
 * Persists session tokens encrypted with Tink AEAD backed by Android Keystore
 * inside Jetpack DataStore (never plaintext SharedPreferences).
 */
class EncryptedKeystoreTokenStore(
    private val context: Context,
) : TokenStore {
    private val tokenKey = stringPreferencesKey("encrypted_tokens_v1")
    private val json = Json { ignoreUnknownKeys = true }

    private val aead: Aead by lazy {
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context, "kelolakelas_tink_keyset", "kelolakelas_tink_prefs")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://kelolakelas_master_key")
            .build()
            .keysetHandle
        keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override suspend fun load(): StoredTokens? {
        val encoded = context.encryptedAuthDataStore.data.first()[tokenKey] ?: return null
        return runCatching {
            val cipherBytes = Base64.getDecoder().decode(encoded)
            val plainBytes = aead.decrypt(cipherBytes, ASSOCIATED_DATA)
            json.decodeFromString<StoredTokens>(plainBytes.decodeToString())
        }.getOrNull()
    }

    override suspend fun save(tokens: StoredTokens) {
        val plainBytes = json.encodeToString(tokens).encodeToByteArray()
        val cipherBytes = aead.encrypt(plainBytes, ASSOCIATED_DATA)
        val encoded = Base64.getEncoder().encodeToString(cipherBytes)
        context.encryptedAuthDataStore.edit { prefs ->
            prefs[tokenKey] = encoded
        }
    }

    override suspend fun clear() {
        context.encryptedAuthDataStore.edit { prefs ->
            prefs.remove(tokenKey)
        }
    }

    private companion object {
        val ASSOCIATED_DATA = "com.kelolakelas.app.auth.v1".encodeToByteArray()
    }
}
