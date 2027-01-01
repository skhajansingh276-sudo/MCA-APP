package com.mca.csdepartment.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdConfigTest {

    @Test
    fun resolveUnitId_returnsTestIdInDebugMode() {
        val result = AdConfig.resolveUnitId(
            isDebug = true,
            liveId = "ca-app-pub-2060768890902501/2270677362",
            testId = "ca-app-pub-3940256099942544/9214589741"
        )
        assertEquals("ca-app-pub-3940256099942544/9214589741", result)
    }

    @Test
    fun resolveUnitId_returnsLiveIdInReleaseWhenConfigured() {
        val result = AdConfig.resolveUnitId(
            isDebug = false,
            liveId = "ca-app-pub-2060768890902501/2270677362",
            testId = "ca-app-pub-3940256099942544/9214589741"
        )
        assertEquals("ca-app-pub-2060768890902501/2270677362", result)
    }

    @Test
    fun resolveUnitId_returnsNullInReleaseForPlaceholderOrBlank() {
        assertNull(
            AdConfig.resolveUnitId(
                isDebug = false,
                liveId = "REPLACE_WITH_ADMOB_APP_OPEN_UNIT_ID",
                testId = "ca-app-pub-3940256099942544/9257395921"
            )
        )
        assertNull(
            AdConfig.resolveUnitId(
                isDebug = false,
                liveId = "   ",
                testId = "ca-app-pub-3940256099942544/9257395921"
            )
        )
    }
}
