package com.example.data

import android.os.Build
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Cryptographic password hashing utility for agency staff accounts.
 * Uses PBKDF2WithHmacSHA256 on API 26+ (with PBKDF2WithHmacSHA1 fallback on API 24-25),
 * random 16-byte per-user salt, and constant-time digest comparison.
 * Plaintext passwords are never persisted or logged.
 */
object PasswordHasher {
    private const val SALT_BYTES = 16
    private const val KEY_LENGTH_BITS = 256
    private const val DEFAULT_ITERATIONS = 120_000
    private const val TAG_SHA256 = "pbkdf2_sha256"
    private const val TAG_SHA1 = "pbkdf2_sha1"

    fun hash(rawPassword: String): String {
        require(rawPassword.length >= 6) { "كلمة المرور يجب أن تكون 6 أحرف على الأقل." }
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val useSha256 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        val algo = if (useSha256) "PBKDF2WithHmacSHA256" else "PBKDF2WithHmacSHA1"
        val tag = if (useSha256) TAG_SHA256 else TAG_SHA1
        val derived = derive(rawPassword.toCharArray(), salt, DEFAULT_ITERATIONS, algo)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(derived, Base64.NO_WRAP)
        return "$tag\$$DEFAULT_ITERATIONS\$$saltB64\$$hashB64"
    }

    fun verify(rawPassword: String, storedHash: String): Boolean {
        if (rawPassword.isEmpty() || storedHash.isBlank()) return false
        return try {
            val parts = storedHash.split('$')
            if (parts.size != 4) return false
            val algo = when (parts[0]) {
                TAG_SHA256 -> "PBKDF2WithHmacSHA256"
                TAG_SHA1 -> "PBKDF2WithHmacSHA1"
                else -> return false
            }
            val iterations = parts[1].toIntOrNull()?.takeIf { it in 10_000..500_000 } ?: return false
            val salt = Base64.decode(parts[2], Base64.NO_WRAP)
            val expected = Base64.decode(parts[3], Base64.NO_WRAP)
            val actual = derive(rawPassword.toCharArray(), salt, iterations, algo)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) {
            false
        }
    }

    /** Generates a readable random temporary password (10 chars) for GM provisioning. */
    fun generateTemporaryPassword(length: Int = 10): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789@#!"
        val rng = SecureRandom()
        return buildString(length) {
            repeat(length) {
                append(chars[rng.nextInt(chars.length)])
            }
        }
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int, algorithm: String): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
