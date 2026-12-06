package app.pocketkoan.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the API key encrypted with a non-exportable Android Keystore key.
 * The ciphertext lives in private SharedPreferences; the key never leaves the Keystore.
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * True only when a stored key can actually be decrypted. The Keystore entry can be
     * lost (restored backup, vendor reset); reporting a key that no longer works would
     * send the user into a chat that fails with "key not found".
     */
    fun hasKey(slot: String = ""): Boolean {
        if (!prefs.contains(key(KEY_CIPHERTEXT, slot))) return false
        if (load(slot) != null) return true
        clear(slot)
        return false
    }

    fun save(apiKey: String, slot: String = "") {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(apiKey.toByteArray(Charsets.UTF_8))
        prefs.edit {
            putString(key(KEY_IV, slot), Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            putString(key(KEY_CIPHERTEXT, slot), Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }
    }

    fun load(slot: String = ""): String? {
        val iv = prefs.getString(key(KEY_IV, slot), null) ?: return null
        val ciphertext = prefs.getString(key(KEY_CIPHERTEXT, slot), null) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)),
            )
            String(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    /**
     * Removes the ciphertext for one provider. The Keystore entry is left in place: it
     * cannot be used without ciphertext, and the other provider may still need it.
     */
    fun clear(slot: String = "") {
        prefs.edit {
            remove(key(KEY_IV, slot))
            remove(key(KEY_CIPHERTEXT, slot))
        }
    }

    private fun key(base: String, slot: String) = if (slot.isEmpty()) base else "$slot:$base"

    private fun secretKey(): SecretKey {
        val keyStore = keyStore()
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "pocketkoan.api.key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFS = "secrets"
        const val KEY_IV = "api_key_iv"
        const val KEY_CIPHERTEXT = "api_key_ciphertext"
    }
}
