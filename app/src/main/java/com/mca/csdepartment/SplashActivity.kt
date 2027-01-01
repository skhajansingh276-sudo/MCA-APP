package com.mca.csdepartment

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.mca.csdepartment.ads.AdManager
import com.mca.csdepartment.utils.AppUpdateHelper

class SplashActivity : AppCompatActivity() {

    private val splashHandler = Handler(Looper.getMainLooper())
    private val splashRunnable = Runnable {
        if (isFinishing || isDestroyed) return@Runnable
        if (AppUpdateHelper.isLocallyLockedOut(this)) {
            navigateToForceUpdateActivity()
            return@Runnable
        }
        AdManager.showColdStartAppOpenIfReady(this) {
            if (!isFinishing && !isDestroyed) {
                if (AppUpdateHelper.isLocallyLockedOut(this)) {
                    navigateToForceUpdateActivity()
                } else {
                    navigateToMainActivity()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        // Apply saved dark mode preference immediately before super.onCreate to prevent flickering
        val prefs = getSharedPreferences("app_settings", MODE_PRIVATE)
        val isDarkMode = prefs.getBoolean("dark_mode", false)
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )

        // Let the jetpack splash screen cold-boot window transition cleanly
        installSplashScreen()

        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_splash)

        // Initialize UMP consent & preload ads + pre-check mandatory updates during splash
        AdManager.initializeConsentAndAds(this)
        AppUpdateHelper.checkRemoteVersion(this, onUpdateRequired = {}, onUpToDate = {})
        AppUpdateHelper.checkPlayStoreUpdate(this, onUpdateAvailable = {})

        // Subtle entrance animation for the official MDU logo
        findViewById<ImageView>(R.id.ivMduLogo)?.apply {
            alpha = 0f
            scaleX = 0.88f
            scaleY = 0.88f
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(650L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        // Auto-navigate to MainActivity (showing App Open Ad if loaded)
        splashHandler.postDelayed(splashRunnable, 2200L)
    }

    private fun navigateToMainActivity() {
        val nextIntent = Intent(this, MainActivity::class.java)
        intent.extras?.let {
            nextIntent.putExtras(it)
        }
        startActivity(nextIntent)
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    private fun navigateToForceUpdateActivity() {
        val updateIntent = Intent(this, ForceUpdateActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(updateIntent)
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        splashHandler.removeCallbacks(splashRunnable)
        super.onDestroy()
    }
}
