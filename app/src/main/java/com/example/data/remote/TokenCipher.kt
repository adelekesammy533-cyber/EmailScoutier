package com.example.data.remote

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable RFC 4648 Base64 utility (standard & URL-safe) that works identically on Android API 24+
 * and pure JVM unit tests without framework mocking.
 */
internal object Base64Compat {
    private const val STD_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encodeStandard(bytes: ByteArray): String = encode(bytes, STD_ALPHABET, pad = true)

    fun encodeUrlSafeNoPad(bytes: ByteArray): String = encode(bytes, URL_ALPHABET, pad = false)

    fun decode(input: String): ByteArray {
        val clean = input.trim().trimEnd('=')
        if (clean.isEmpty()) return ByteArray(0)
        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val val6 = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '+', '-' -> 62
                '/', '_' -> 63
                else -> throw IllegalArgumentException("Invalid Base64 character: $ch")
            }
            buffer = (buffer shl 6) or val6
            bitsLeft += 6
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.add(((buffer shr bitsLeft) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    private fun encode(bytes: ByteArray, alphabet: String, pad: Boolean): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(alphabet[(triple ushr 18) and 0x3F])
            sb.append(alphabet[(triple ushr 12) and 0x3F])
            if (hasB1) sb.append(alphabet[(triple ushr 6) and 0x3F]) else if (pad) sb.append('=')
            if (hasB2) sb.append(alphabet[triple and 0x3F]) else if (pad) sb.append('=')
            i += 3
        }
        return sb.toString()
    }
}

/**
 * Encrypts and decrypts OAuth token material with AES-256-GCM.
 * On Android devices, the symmetric key is backed by AndroidKeyStore hardware/OS keystore.
 * In local JVM unit-test environments without AndroidKeyStore, an in-process AES-256 key is used.
 */
object TokenCipher {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "emailscoutier_oauth_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val PREFIX = "v1:"

    @Volatile
    private var jvmFallbackKey: SecretKey? = null

    fun encrypt(plaintext: String): String {
        if (plaintext.isBlank()) return ""
        return try {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            if (isAndroidKeyStoreKey(key)) {
                cipher.init(Cipher.ENCRYPT_MODE, key)
            } else {
                val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64Compat.encodeStandard(iv)
            val cipherB64 = Base64Compat.encodeStandard(ciphertext)
            "$PREFIX$ivB64:$cipherB64"
        } catch (_: Throwable) {
            ""
        }
    }

    fun decrypt(encrypted: String): String {
        if (encrypted.isBlank()) return ""
        if (!encrypted.startsWith(PREFIX)) return ""
        val parts = encrypted.removePrefix(PREFIX).split(":")
        if (parts.size != 2) return ""
        return try {
            val iv = Base64Compat.decode(parts[0])
            val cipherBytes = Base64Compat.decode(parts[1])
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun isAndroidKeyStoreAvailable(): Boolean {
        return try {
            KeyStore.getInstance(ANDROID_KEYSTORE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun isAndroidKeyStoreKey(key: SecretKey): Boolean =
        key !is SecretKeySpec && isAndroidKeyStoreAvailable()

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        if (isAndroidKeyStoreAvailable()) {
            try {
                val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
                if (existing != null) return existing

                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                keyGen.init(spec)
                return keyGen.generateKey()
            } catch (_: Throwable) {
                // Fall back to in-process AES key if AndroidKeyStore is broken on device
            }
        }

        return jvmFallbackKey ?: synchronized(this) {
            jvmFallbackKey ?: run {
                val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
                SecretKeySpec(raw, "AES").also { jvmFallbackKey = it }
            }
        }
    }
}
