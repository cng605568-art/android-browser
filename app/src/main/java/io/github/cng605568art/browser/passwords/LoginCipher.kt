// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.passwords

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the saved-passwords file with AES-256-GCM. The key is created inside Android's
 * Keystore (in secure hardware where the phone has it) and can't be read out, so a copy of the
 * file is useless anywhere else. File layout: "KLG1", IV length, IV, ciphertext with GCM tag.
 */
internal object LoginCipher {

    private const val KEY_ALIAS = "kestrel-saved-passwords-v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private val MAGIC = "KLG1".encodeToByteArray()
    private val ASSOCIATED_DATA = "kestrel saved passwords".encodeToByteArray()

    /** @throws GeneralSecurityException when the Keystore can't encrypt. */
    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        cipher.updateAAD(ASSOCIATED_DATA)
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        return MAGIC + byteArrayOf(iv.size.toByte()) + iv + body
    }

    /** @throws GeneralSecurityException when the file is damaged or the key is gone. */
    fun decrypt(data: ByteArray): ByteArray {
        if (data.size < MAGIC.size + 1 || !data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw GeneralSecurityException("not a saved-passwords file")
        }
        val ivLength = data[MAGIC.size].toInt()
        val ivStart = MAGIC.size + 1
        if (ivLength !in 12..16 || data.size < ivStart + ivLength + TAG_BITS / 8) {
            throw GeneralSecurityException("the saved-passwords file is truncated")
        }
        val iv = data.copyOfRange(ivStart, ivStart + ivLength)
        val key = existingKey() ?: throw GeneralSecurityException("the encryption key is missing from this device")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(ASSOCIATED_DATA)
        return cipher.doFinal(data, ivStart + ivLength, data.size - ivStart - ivLength)
    }

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun createKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }
}
