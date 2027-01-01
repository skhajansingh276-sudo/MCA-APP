package com.mca.csdepartment

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.WindowManager
import com.mca.csdepartment.ads.AdManager

/**
 * Application entry point enforcing screenshot/screen-recording protection (FLAG_SECURE)
 * across every Activity window and handling foreground App Open Ad triggers.
 */
class McaDepartmentApp : Application() {

    private var startedActivityCount = 0
    private var isActivityChangingConfigurations = false

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                applySecureFlag(activity)
            }

            override fun onActivityStarted(activity: Activity) {
                applySecureFlag(activity)
                val wasInBackground = startedActivityCount == 0 && !isActivityChangingConfigurations
                startedActivityCount++
                if (wasInBackground && activity !is SplashActivity) {
                    AdManager.showAppOpenOnResumeIfReady(activity)
                }
            }

            override fun onActivityResumed(activity: Activity) {
                applySecureFlag(activity)
            }

            override fun onActivityPaused(activity: Activity) {}

            override fun onActivityStopped(activity: Activity) {
                isActivityChangingConfigurations = activity.isChangingConfigurations
                if (startedActivityCount > 0) {
                    startedActivityCount--
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun applySecureFlag(activity: Activity) {
        activity.window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
    }
}
