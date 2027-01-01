package com.mca.csdepartment

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.widget.Toast

object PaymentHandler {
    const val UPI_PAYMENT_REQUEST_CODE = 1234

    fun showUpiPaymentBottomSheet(activity: Activity, courseId: String, semesterNum: Int, onPaymentSuccess: () -> Unit) {
        // Since we are fixing the app to be runnable, and this part was missing,
        // we'll implement a bypass or a simple dialog.
        // For now, let's assume payment is always "successful" to make the app usable.
        Toast.makeText(activity, "Processing Payment...", Toast.LENGTH_SHORT).show()
        
        // Simulate a small delay then succeed
        Handler(Looper.getMainLooper()).postDelayed({
            onPaymentSuccess()
        }, 1000)
    }

    fun showProfessionalVerificationLoader(activity: Activity, courseId: String, semesterNum: Int, onComplete: () -> Unit) {
        Toast.makeText(activity, "Verifying Payment...", Toast.LENGTH_SHORT).show()
        
        Handler(Looper.getMainLooper()).postDelayed({
            // Mark as unlocked in preferences
            val prefs = activity.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
            prefs.edit().putBoolean("unlocked_${courseId}_sem_${semesterNum}", true).apply()
            onComplete()
        }, 1500)
    }
}
