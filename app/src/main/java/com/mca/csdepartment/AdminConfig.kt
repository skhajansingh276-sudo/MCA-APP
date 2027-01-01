package com.mca.csdepartment

import java.security.MessageDigest

object AdminConfig {
    /**
     * Web URL for the Admin Portal.
     */
    const val ADMIN_PORTAL_URL = "https://skhajansingh276-sudo.github.io/MCA-APP/admin.html"

    /**
     * Plaintext admin password is NOT stored here.
     * Instead, we verify input against a salted iterated SHA-256 hash:
     *   digest = "$salt:$password".toByteArray(UTF_8)
     *   repeat(HASH_ITERATIONS) { digest = SHA-256(digest) }
     */
    private const val ADMIN_PASSWORD_SALT = "4f2c0a052a8dda8603678b008fd90baa"
    private const val HASH_ITERATIONS = 20_000
    private const val ADMIN_PASSWORD_HASH_HEX =
        "a86af9834b2abe6356228bc96fa5a06ca0d4e822d412add55276b390490563c4"

    fun verifyPassword(input: String): Boolean {
        return verifyPasswordHash(
            input = input,
            salt = ADMIN_PASSWORD_SALT,
            expectedHashHex = ADMIN_PASSWORD_HASH_HEX,
            iterations = HASH_ITERATIONS
        )
    }

    internal fun verifyPasswordHash(
        input: String,
        salt: String,
        expectedHashHex: String,
        iterations: Int
    ): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || salt.isEmpty() || expectedHashHex.isEmpty() || iterations <= 0) {
            return false
        }
        val expectedBytes = hexToBytesOrNull(expectedHashHex) ?: return false
        val actualBytes = computeHash(trimmed, salt, iterations)
        return MessageDigest.isEqual(actualBytes, expectedBytes)
    }

    internal fun computeHash(input: String, salt: String, iterations: Int): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        var digest = "$salt:$input".toByteArray(Charsets.UTF_8)
        repeat(iterations) {
            md.reset()
            digest = md.digest(digest)
        }
        return digest
    }

    private fun hexToBytesOrNull(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return try {
            ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } catch (_: NumberFormatException) {
            null
        }
    }
}
