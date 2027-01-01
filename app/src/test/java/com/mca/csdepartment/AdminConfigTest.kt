package com.mca.csdepartment

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminConfigTest {

    private fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun verifyPasswordHash_acceptsMatchingPasswordAndTrimsWhitespace() {
        val salt = "0123456789abcdef0123456789abcdef"
        val hashHex = toHex(AdminConfig.computeHash("SamplePass#1", salt, 100))

        assertTrue(AdminConfig.verifyPasswordHash("SamplePass#1", salt, hashHex, 100))
        assertTrue(AdminConfig.verifyPasswordHash("  SamplePass#1  ", salt, hashHex, 100))
    }

    @Test
    fun verifyPasswordHash_rejectsWrongBlankAndInvalidInputs() {
        val salt = "0123456789abcdef0123456789abcdef"
        val hashHex = toHex(AdminConfig.computeHash("SamplePass#1", salt, 100))

        assertFalse(AdminConfig.verifyPasswordHash("WrongPass", salt, hashHex, 100))
        assertFalse(AdminConfig.verifyPasswordHash("", salt, hashHex, 100))
        assertFalse(AdminConfig.verifyPasswordHash("   ", salt, hashHex, 100))
        assertFalse(AdminConfig.verifyPasswordHash("SamplePass#1", "wrong_salt", hashHex, 100))
        assertFalse(AdminConfig.verifyPasswordHash("SamplePass#1", salt, "not-hex!", 100))
        assertFalse(AdminConfig.verifyPasswordHash("SamplePass#1", salt, hashHex, 0))
    }

    @Test
    fun verifyPassword_rejectsBlankAndWrongValues() {
        assertFalse(AdminConfig.verifyPassword(""))
        assertFalse(AdminConfig.verifyPassword("   "))
        assertFalse(AdminConfig.verifyPassword("definitely-not-the-admin-password"))
    }
}
