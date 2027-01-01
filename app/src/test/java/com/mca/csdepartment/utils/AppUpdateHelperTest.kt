package com.mca.csdepartment.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateHelperTest {

    @Test
    fun `isUpdateRequired returns true only when forceUpdate is enabled and latest is strictly newer`() {
        assertTrue(AppUpdateHelper.isUpdateRequired(currentVersionCode = 26, latestVersionCode = 27, forceUpdate = true))
        assertFalse(AppUpdateHelper.isUpdateRequired(currentVersionCode = 26, latestVersionCode = 26, forceUpdate = true))
        assertFalse(AppUpdateHelper.isUpdateRequired(currentVersionCode = 27, latestVersionCode = 26, forceUpdate = true))
        assertFalse(AppUpdateHelper.isUpdateRequired(currentVersionCode = 26, latestVersionCode = 27, forceUpdate = false))
        assertFalse(AppUpdateHelper.isUpdateRequired(currentVersionCode = 0, latestVersionCode = 27, forceUpdate = true))
        assertFalse(AppUpdateHelper.isUpdateRequired(currentVersionCode = 26, latestVersionCode = 0, forceUpdate = true))
    }

    @Test
    fun `parseVersionPolicy parses valid JSON with defaults and custom overrides`() {
        val json = """
            {
              "latest_version_code": 27,
              "latest_version_name": "1.26",
              "force_update": true,
              "update_message": "Please update DCSA App from Play Store first."
            }
        """.trimIndent()

        val policy = AppUpdateHelper.parseVersionPolicy(json, "com.mca.csdepartment")
        assertNotNull(policy)
        assertEquals(27L, policy!!.latestVersionCode)
        assertEquals("1.26", policy.latestVersionName)
        assertTrue(policy.forceUpdate)
        assertEquals("Please update DCSA App from Play Store first.", policy.updateMessage)
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.mca.csdepartment",
            policy.playStoreUrl
        )
    }

    @Test
    fun `parseVersionPolicy returns null for invalid JSON and applies default message when blank`() {
        assertNull(AppUpdateHelper.parseVersionPolicy("not json"))

        val minimalJson = """{"latest_version_code": 28}"""
        val policy = AppUpdateHelper.parseVersionPolicy(minimalJson)
        assertNotNull(policy)
        assertEquals(28L, policy!!.latestVersionCode)
        assertTrue(policy.forceUpdate)
        assertEquals(AppUpdateHelper.DEFAULT_UPDATE_MESSAGE, policy.updateMessage)
    }
}
