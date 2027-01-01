package com.mca.csdepartment.ads

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.material.button.MaterialButton
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.mca.csdepartment.AdminPortalActivity
import com.mca.csdepartment.R
import com.mca.csdepartment.SplashActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Centralized, policy-safe AdMob manager handling UMP consent, SDK initialization,
 * Adaptive Banners, App Open Ads, Interstitials (with cooldown), Rewarded Ads (30m download pass),
 * and Native Ads.
 */
object AdManager {

    private const val TAG = "AdsLog"
    private const val PREFS_NAME = "mca_ads_prefs"
    private const val KEY_DOWNLOAD_UNLOCK_UNTIL = "download_unlock_until_ms"
    private const val ADMIN_PREFS_NAME = "mca_admin_prefs"
    private const val KEY_ADMIN_AD_FREE = "admin_ad_free_enabled"

    @Volatile
    private var cachedAdminAdFree: Boolean? = null

    private val isMobileAdsInitialized = AtomicBoolean(false)
    private var consentInformation: ConsentInformation? = null

    @Volatile
    private var isShowingFullScreenAd = false

    // App Open state
    private var appOpenAd: AppOpenAd? = null
    private var isLoadingAppOpen = false
    private var appOpenLoadTimeMs = 0L
    private var lastAppOpenShownMs = 0L
    private var hasHandledColdStart = false

    // Interstitial state
    private var interstitialAd: InterstitialAd? = null
    private var isLoadingInterstitial = false
    private var lastInterstitialShownMs = 0L

    // Rewarded state
    private var rewardedAd: RewardedAd? = null
    private var isLoadingRewarded = false

    /**
     * Returns true once the admin has successfully logged in on this device.
     * Persisted in SharedPreferences so all ads remain permanently disabled across restarts.
     */
    fun isAdminAdFree(context: Context): Boolean {
        cachedAdminAdFree?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(ADMIN_PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ADMIN_AD_FREE, false).also { cachedAdminAdFree = it }
    }

    /**
     * Persists the admin ad-free flag synchronously and drops any preloaded in-memory ads.
     */
    fun setAdminAdFree(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        cachedAdminAdFree = enabled
        appContext.getSharedPreferences(ADMIN_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ADMIN_AD_FREE, enabled)
            .commit()
        if (enabled) {
            appOpenAd = null
            interstitialAd = null
            rewardedAd = null
        }
    }

    /**
     * Initializes UMP consent and Mobile Ads SDK. Safe to call from SplashActivity and MainActivity.
     */
    fun initializeConsentAndAds(activity: Activity, onAdsReady: (() -> Unit)? = null) {
        val appContext = activity.applicationContext
        if (isAdminAdFree(appContext)) return
        val info = consentInformation ?: UserMessagingPlatform.getConsentInformation(appContext).also {
            consentInformation = it
        }

        if (info.canRequestAds()) {
            ensureMobileAdsInitialized(appContext)
            onAdsReady?.invoke()
        }

        val params = ConsentRequestParameters.Builder()
            .setTagForUnderAgeOfConsent(false)
            .build()

        info.requestConsentInfoUpdate(
            activity,
            params,
            {
                if (isAdminAdFree(appContext) || activity.isFinishing || activity.isDestroyed) {
                    return@requestConsentInfoUpdate
                }
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    if (formError != null) {
                        Log.w(TAG, "UMP consent form warning: ${formError.message}")
                    }
                    if (!isAdminAdFree(appContext) && info.canRequestAds()) {
                        ensureMobileAdsInitialized(appContext)
                        onAdsReady?.invoke()
                    }
                }
            },
            { requestError ->
                Log.w(TAG, "UMP consent info update skipped: ${requestError.message}")
                if (!isAdminAdFree(appContext) && info.canRequestAds()) {
                    ensureMobileAdsInitialized(appContext)
                    onAdsReady?.invoke()
                }
            }
        )
    }

    private fun ensureMobileAdsInitialized(appContext: Context) {
        if (isAdminAdFree(appContext)) return
        if (isMobileAdsInitialized.compareAndSet(false, true)) {
            MobileAds.initialize(appContext) {
                Log.d(TAG, "MobileAds initialized")
            }
        }
        preloadAllFullscreenFormats(appContext)
    }

    fun preloadAllFullscreenFormats(context: Context) {
        val appContext = context.applicationContext
        if (isAdminAdFree(appContext)) return
        if (!canRequestAds(appContext)) return
        preloadAppOpenAd(appContext)
        preloadInterstitial(appContext)
        preloadRewarded(appContext)
    }

    fun canRequestAds(context: Context): Boolean {
        if (isAdminAdFree(context)) return false
        val info = consentInformation ?: UserMessagingPlatform.getConsentInformation(context.applicationContext).also {
            consentInformation = it
        }
        return info.canRequestAds()
    }

    fun isPrivacyOptionsRequired(context: Context): Boolean {
        if (isAdminAdFree(context)) return false
        val info = consentInformation ?: UserMessagingPlatform.getConsentInformation(context.applicationContext).also {
            consentInformation = it
        }
        return info.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }

    fun showPrivacyOptionsForm(activity: Activity, onDismissed: (() -> Unit)? = null) {
        if (isAdminAdFree(activity)) {
            onDismissed?.invoke()
            return
        }
        if (activity.isFinishing || activity.isDestroyed) return
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
            if (formError != null) {
                Log.w(TAG, "Privacy options form warning: ${formError.message}")
            }
            if (canRequestAds(activity)) {
                ensureMobileAdsInitialized(activity.applicationContext)
            }
            onDismissed?.invoke()
        }
    }

    // ── Anchored Adaptive Banner ──

    fun loadAdaptiveBanner(
        activity: Activity,
        container: FrameLayout,
        adUnitId: String?,
        label: String
    ): AdView? {
        if (isAdminAdFree(activity) || adUnitId == null || !canRequestAds(activity)) {
            container.removeAllViews()
            container.visibility = View.GONE
            return null
        }

        ensureMobileAdsInitialized(activity.applicationContext)

        val adSize = getAdaptiveBannerAdSize(activity, container)
        val adView = AdView(activity).apply {
            this.adUnitId = adUnitId
            setAdSize(adSize)
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    Log.d(TAG, "$label adaptive banner loaded")
                    container.visibility = View.VISIBLE
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.e(TAG, "$label adaptive banner failed: ${error.message}, code=${error.code}")
                }
            }
        }

        container.removeAllViews()
        container.addView(adView)
        container.visibility = View.VISIBLE
        adView.loadAd(AdRequest.Builder().build())
        return adView
    }

    private fun getAdaptiveBannerAdSize(activity: Activity, container: FrameLayout): AdSize {
        val density = activity.resources.displayMetrics.density.coerceAtLeast(1f)
        val containerWidthPx = container.width
        val screenWidthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = activity.windowManager.currentWindowMetrics
            metrics.bounds.width()
        } else {
            val outMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay.getMetrics(outMetrics)
            outMetrics.widthPixels
        }
        val adWidthPx = if (containerWidthPx > 0) containerWidthPx else screenWidthPx
        val adWidthDp = (adWidthPx / density).toInt().coerceAtLeast(320)
        return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, adWidthDp)
    }

    // ── App Open Ad ──

    fun preloadAppOpenAd(context: Context) {
        val appContext = context.applicationContext
        if (isAdminAdFree(appContext)) return
        if (!canRequestAds(appContext)) return
        val unitId = AdConfig.getAppOpenUnitId(appContext) ?: return
        if (isLoadingAppOpen || isAppOpenAdAvailable()) return

        isLoadingAppOpen = true
        val request = AdRequest.Builder().build()
        AppOpenAd.load(
            appContext,
            unitId,
            request,
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    appOpenAd = ad
                    appOpenLoadTimeMs = System.currentTimeMillis()
                    isLoadingAppOpen = false
                    Log.d(TAG, "AppOpenAd loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoadingAppOpen = false
                    Log.e(TAG, "AppOpenAd failed to load: ${error.message}, code=${error.code}")
                }
            }
        )
    }

    private fun isAppOpenAdAvailable(): Boolean {
        if (appOpenAd == null) return false
        val elapsedHours = (System.currentTimeMillis() - appOpenLoadTimeMs) / (1000L * 60L * 60L)
        return elapsedHours < AdConfig.APP_OPEN_EXPIRY_HOURS
    }

    fun showColdStartAppOpenIfReady(activity: Activity, onFinished: () -> Unit) {
        val finishedOnce = AtomicBoolean(false)
        val complete: () -> Unit = {
            if (finishedOnce.compareAndSet(false, true)) {
                onFinished()
            }
        }

        if (isAdminAdFree(activity)) {
            hasHandledColdStart = true
            complete()
            return
        }

        if (hasHandledColdStart) {
            complete()
            return
        }
        hasHandledColdStart = true

        val ad = appOpenAd
        if (ad == null || !isAppOpenAdAvailable() || isShowingFullScreenAd || activity.isFinishing || activity.isDestroyed) {
            preloadAppOpenAd(activity)
            complete()
            return
        }

        isShowingFullScreenAd = true
        lastAppOpenShownMs = System.currentTimeMillis()
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                appOpenAd = null
                isShowingFullScreenAd = false
                preloadAppOpenAd(activity)
                complete()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                appOpenAd = null
                isShowingFullScreenAd = false
                preloadAppOpenAd(activity)
                complete()
            }
        }
        ad.show(activity)
    }

    fun showAppOpenOnResumeIfReady(activity: Activity) {
        if (isAdminAdFree(activity)) return
        if (activity is SplashActivity || activity is AdminPortalActivity) return
        if (activity.isFinishing || activity.isDestroyed || isShowingFullScreenAd) return
        if (!canRequestAds(activity)) return

        val now = System.currentTimeMillis()
        if (now - lastAppOpenShownMs < AdConfig.APP_OPEN_RESUME_COOLDOWN_MS) return

        val ad = appOpenAd
        if (ad == null || !isAppOpenAdAvailable()) {
            preloadAppOpenAd(activity)
            return
        }

        isShowingFullScreenAd = true
        lastAppOpenShownMs = now
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                appOpenAd = null
                isShowingFullScreenAd = false
                preloadAppOpenAd(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                appOpenAd = null
                isShowingFullScreenAd = false
                preloadAppOpenAd(activity)
            }
        }
        ad.show(activity)
    }

    // ── Interstitial Ad (Natural Transitions + Cooldown) ──

    fun preloadInterstitial(context: Context) {
        val appContext = context.applicationContext
        if (isAdminAdFree(appContext)) return
        if (!canRequestAds(appContext)) return
        val unitId = AdConfig.getInterstitialUnitId(appContext) ?: return
        if (isLoadingInterstitial || interstitialAd != null) return

        isLoadingInterstitial = true
        InterstitialAd.load(
            appContext,
            unitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    isLoadingInterstitial = false
                    Log.d(TAG, "InterstitialAd loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                    isLoadingInterstitial = false
                    Log.e(TAG, "InterstitialAd failed to load: ${error.message}, code=${error.code}")
                }
            }
        )
    }

    fun showInterstitialIfReady(activity: Activity?, onComplete: () -> Unit) {
        val completedOnce = AtomicBoolean(false)
        val finishTransition: () -> Unit = {
            if (completedOnce.compareAndSet(false, true)) {
                onComplete()
            }
        }

        if (activity == null || isAdminAdFree(activity) || activity.isFinishing || activity.isDestroyed) {
            finishTransition()
            return
        }

        if (activity is AdminPortalActivity || isShowingFullScreenAd || !canRequestAds(activity)) {
            finishTransition()
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastInterstitialShownMs < AdConfig.INTERSTITIAL_COOLDOWN_MS) {
            preloadInterstitial(activity)
            finishTransition()
            return
        }

        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitial(activity)
            finishTransition()
            return
        }

        isShowingFullScreenAd = true
        lastInterstitialShownMs = now
        interstitialAd = null

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadInterstitial(activity)
                finishTransition()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullScreenAd = false
                preloadInterstitial(activity)
                finishTransition()
            }
        }
        ad.show(activity)
    }

    // ── Rewarded Ad (30-Minute Download Unlock Pass) ──

    fun preloadRewarded(context: Context) {
        val appContext = context.applicationContext
        if (isAdminAdFree(appContext)) return
        if (!canRequestAds(appContext)) return
        val unitId = AdConfig.getRewardedUnitId(appContext) ?: return
        if (isLoadingRewarded || rewardedAd != null) return

        isLoadingRewarded = true
        RewardedAd.load(
            appContext,
            unitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    isLoadingRewarded = false
                    Log.d(TAG, "RewardedAd loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    isLoadingRewarded = false
                    Log.e(TAG, "RewardedAd failed to load: ${error.message}, code=${error.code}")
                }
            }
        )
    }

    fun hasActiveDownloadUnlock(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_DOWNLOAD_UNLOCK_UNTIL, 0L) > System.currentTimeMillis()
    }

    private fun grantDownloadUnlock(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_DOWNLOAD_UNLOCK_UNTIL, System.currentTimeMillis() + AdConfig.REWARD_UNLOCK_DURATION_MS)
            .apply()
    }

    /**
     * Guards file downloads with an optional Rewarded Video Ad prompt when loaded.
     * Grants a 30-minute unlimited download pass after watching 1 ad.
     * Falls back gracefully to direct download if no ad is loaded (e.g., offline or no-fill).
     */
    fun runWithDownloadUnlock(
        activity: Activity?,
        allowReadOnlineOption: Boolean = false,
        onReadOnline: (() -> Unit)? = null,
        onUnlockDownload: () -> Unit
    ) {
        if (activity == null || isAdminAdFree(activity) || activity.isFinishing || activity.isDestroyed) {
            onUnlockDownload()
            return
        }

        if (hasActiveDownloadUnlock(activity) || isShowingFullScreenAd || !canRequestAds(activity)) {
            onUnlockDownload()
            return
        }

        val ad = rewardedAd
        if (ad == null) {
            preloadRewarded(activity)
            onUnlockDownload()
            return
        }

        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_rewarded_unlock, null)
        val btnWatch = dialogView.findViewById<MaterialButton>(R.id.btnWatchRewardedAd)
        val btnSecondary = dialogView.findViewById<TextView>(R.id.btnRewardSecondary)

        btnSecondary.text = if (allowReadOnlineOption) "Read Online Instead" else "Cancel"

        val dialog = AlertDialog.Builder(activity)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnSecondary.setOnClickListener {
            dialog.dismiss()
            if (allowReadOnlineOption) {
                onReadOnline?.invoke()
            }
        }

        btnWatch.setOnClickListener {
            dialog.dismiss()
            showRewardedAdForDownload(activity, ad, onUnlockDownload)
        }

        dialog.show()
    }

    private fun showRewardedAdForDownload(
        activity: Activity,
        ad: RewardedAd,
        onUnlockDownload: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        var rewardEarned = false
        val downloadTriggered = AtomicBoolean(false)
        isShowingFullScreenAd = true
        rewardedAd = null

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadRewarded(activity)
                if (rewardEarned && downloadTriggered.compareAndSet(false, true)) {
                    onUnlockDownload()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullScreenAd = false
                preloadRewarded(activity)
                if (downloadTriggered.compareAndSet(false, true)) {
                    onUnlockDownload()
                }
            }
        }

        ad.show(activity) {
            rewardEarned = true
            grantDownloadUnlock(activity)
            Log.d(TAG, "User earned download unlock reward")
        }
    }

    // ── Native Ad Loader ──

    fun loadNativeAd(
        context: Context,
        onLoaded: (NativeAd) -> Unit,
        onFailed: (() -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        if (isAdminAdFree(appContext)) {
            onFailed?.invoke()
            return
        }
        if (!canRequestAds(appContext)) {
            onFailed?.invoke()
            return
        }
        val unitId = AdConfig.getNativeUnitId(appContext)
        if (unitId == null) {
            onFailed?.invoke()
            return
        }

        ensureMobileAdsInitialized(appContext)

        val options = NativeAdOptions.Builder()
            .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
            .build()

        val adLoader = AdLoader.Builder(appContext, unitId)
            .forNativeAd { nativeAd ->
                onLoaded(nativeAd)
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.e(TAG, "NativeAd failed to load: ${error.message}, code=${error.code}")
                    onFailed?.invoke()
                }
            })
            .withNativeAdOptions(options)
            .build()

        adLoader.loadAd(AdRequest.Builder().build())
    }
}
