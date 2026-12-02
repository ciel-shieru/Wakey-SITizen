package com.cielshieru.wakey.data.tailcat

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cielshieru.wakey.data.store.AlarmConfigStore.configFlow
import com.cielshieru.wakey.domain.model.DiscoveryMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.security.KeyStore

/** Persisted opt-in and approved credentials. Invitation and poll tokens never enter this store. */
class TailcatStore constructor(private val data: DataStore<Preferences>) {
    private val enabled = booleanPreferencesKey("tailcat_enabled")
    private val identity = stringPreferencesKey("tailcat_identity")
    private val address = stringPreferencesKey("tailcat_address")
    private val port = intPreferencesKey("tailcat_port")
    private val token = stringPreferencesKey("tailcat_token")

    data class Pairing(val address: String, val port: Int, val token: String)

    val enabledFlow = data.data.map { it[enabled] ?: false }
    suspend fun selected(): Boolean = data.data.first().let {
        check(it[stringPreferencesKey("discovery_mode")] != "device_calendar") { "Remote Server mode is disabled" }
        it[enabled] ?: false
    }
    suspend fun active(): Boolean = data.data.first().let { isTailcatActive(it[stringPreferencesKey("discovery_mode")], it[enabled] ?: false) }

    suspend fun enabled(): Boolean = data.data.first()[enabled] ?: false
    suspend fun setEnabled(value: Boolean) { data.edit { it[enabled] = value } }
    suspend fun pairing(): Pairing? {
        val p = data.data.first()
        return Pairing(decrypt(p[address] ?: return null), p[port] ?: return null, decrypt(p[token] ?: return null))
    }
    suspend fun savePairing(value: Pairing) {
        val encryptedAddress = encrypt(value.address)
        val encryptedToken = encrypt(value.token)
        data.edit { p ->
            check(p[stringPreferencesKey("discovery_mode")] != "device_calendar" && p[enabled] == true) { "Tailcat is disabled" }
            p[address] = encryptedAddress; p[port] = value.port; p[token] = encryptedToken
        }
    }
    suspend fun identityOrCreate(create: () -> String): String {
        val existing = data.data.first()[identity]
        if (existing != null) {
            try {
                return decrypt(existing)
            } catch (_: javax.crypto.AEADBadTagException) {
                // Restored ciphertext cannot be opened with a device-local replacement key.
                data.edit { p ->
                    if (p[identity] == existing) {
                        p.remove(identity); p.remove(address); p.remove(port); p.remove(token)
                    }
                }
            }
        }
        val value = create()
        val encrypted = encrypt(value)
        data.edit { if (it[identity] == null) it[identity] = encrypted }
        return decrypt(requireNotNull(data.data.first()[identity]))
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    private fun decrypt(value: String): String {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        require(bytes.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }
    private companion object { const val KEY_ALIAS = "wakey_tailcat_identity_v1" }
}

internal fun isTailcatActive(mode: String?, enabled: Boolean): Boolean =
    mode != "device_calendar" && enabled
