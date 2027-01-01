package com.mca.csdepartment.ads

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * Central AdMob configuration for MDU MCA & CS app.
 *
 * Automatically serves Google's official test ad units in debug builds so local testing
 * never generates invalid traffic on the live AdMob account, and serves all 6 live
 * AdMob ad units in release builds.
 */
object AdConfig {

    // Live AdMob Ad Unit IDs
    private const val LIVE_BANNER_MAIN_ID = "ca-app-pub-2060768890902501/2270677362"
    private const val LIVE_BANNER_PDF_ID = "ca-app-pub-2060768890902501/6349914756"
    private const val LIVE_INTERSTITIAL_ID = "ca-app-pub-2060768890902501/2439327626"
    private const val LIVE_APP_OPEN_ID = "ca-app-pub-2060768890902501/6652382608"
    private const val LIVE_REWARDED_ID = "ca-app-pub-2060768890902501/6077667539"
    private const val LIVE_NATIVE_ID = "ca-app-pub-2060768890902501/7801812746"

    // Official Google AdMob Test Ad Unit IDs (used automatically in debug builds)
    private const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/9214589741"
    private const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    private const val TEST_APP_OPEN_ID = "ca-app-pub-3940256099942544/9257395921"
    private const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
    private const val TEST_NATIVE_ID = "ca-app-pub-3940256099942544/2247696110"

    // Policy-safe frequency and UX intervals
    const val INTERSTITIAL_COOLDOWN_MS = 50_000L
    const val APP_OPEN_RESUME_COOLDOWN_MS = 15 * 60_000L
    const val APP_OPEN_EXPIRY_HOURS = 4L
    const val REWARD_UNLOCK_DURATION_MS = 30 * 60_000L
    const val NATIVE_AD_INTERVAL = 4

    fun isDebugBuild(context: Context): Boolean {
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    internal fun resolveUnitId(isDebug: Boolean, liveId: String, testId: String): String? {
        if (isDebug) return testId
        val trimmed = liveId.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("REPLACE_WITH_")) {
            return null
        }
        return trimmed
    }

    fun getMainBannerUnitId(context: Context): String? =
        resolveUnitId(isDebugBuild(context), LIVE_BANNER_MAIN_ID, TEST_BANNER_ID)

    fun getPdfBannerUnitId(context: Context): String? =
        resolveUnitId(isDebugBuild(context), LIVE_BANNER_PDF_ID, TEST_BANNER_ID)

    fun getInterstitialUnitId(context: Context): String? =
        resolveUnitId(isDebugBuild(context), LIVE_INTERSTITIAL_ID, TEST_INTERSTITIAL_ID)

    fun getAppOpenUnitId(context: Context): String? =
        resolveUnitId(isDebugBuild(context), LIVE_APP_OPEN_ID, TEST_APP_OPEN_ID)

    fun getRewardedUnitId(context: Context): String? =
        resolveUnitId(isDebugBuild(context), LIVE_REWARDED_ID, TEST_REWARDED_ID)

    fun getNativeUnitId(context: Context): String? =
        resolveUnitId(isDebugBuild(context), LIVE_NATIVE_ID, TEST_NATIVE_ID)
}
