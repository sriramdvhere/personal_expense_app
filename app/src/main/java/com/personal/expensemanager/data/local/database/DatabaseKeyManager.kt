package com.personal.expensemanager.data.local.database

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Generates and protects the SQLCipher database passphrase using an AES-256-GCM
 * master key stored in the hardware-backed Android Keystore.
 *
 * The generated 256-bit passphrase is encoded as lowercase hex ASCII so it can be
 * passed safely to both SQLCipher's SupportOpenHelperFactory and SQLite PRAGMAs
 * without character-encoding or quoting issues.
 */
object DatabaseKeyManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "expense_manager_db_master_key"
    private const val PREFS_NAME = "db_key_prefs"
    private const val KEY_ENCRYPTED_PASSPHRASE = "encrypted_passphrase"
    private const val KEY_PASSPHRASE_IV = "passphrase_iv"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val PASSPHRASE_BYTES = 32
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    @Synchronized
    fun getOrCreatePassphrase(context: Context): ByteArray {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedCiphertext = prefs.getString(KEY_ENCRYPTED_PASSPHRASE, null)
        val storedIv = prefs.getString(KEY_PASSPHRASE_IV, null)

        if (storedCiphertext != null && storedIv != null) {
            return decryptPassphrase(
                ciphertext = Base64.decode(storedCiphertext, Base64.NO_WRAP),
                iv = Base64.decode(storedIv, Base64.NO_WRAP)
            )
        }

        val rawRandom = ByteArray(PASSPHRASE_BYTES)
        SecureRandom().nextBytes(rawRandom)
        val hexPassphrase = try {
            toHexAsciiBytes(rawRandom)
        } finally {
            rawRandom.fill(0)
        }

        val (ciphertext, iv) = encryptPassphrase(hexPassphrase)
        prefs.edit()
            .putString(KEY_ENCRYPTED_PASSPHRASE, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .putString(KEY_PASSPHRASE_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .commit()

        return hexPassphrase
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existingKey = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) {
            return existingKey
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptPassphrase(plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val ciphertext = cipher.doFinal(plaintext)
        return ciphertext to cipher.iv
    }

    private fun decryptPassphrase(ciphertext: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), spec)
        return cipher.doFinal(ciphertext)
    }

    internal fun toHexAsciiBytes(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4].code.toByte()
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F].code.toByte()
        }
        return out
    }
}
