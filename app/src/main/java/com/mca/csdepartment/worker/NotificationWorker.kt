package com.mca.csdepartment.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mca.csdepartment.MainActivity
import com.mca.csdepartment.SplashActivity
import com.mca.csdepartment.R
import com.mca.csdepartment.network.HttpClient
import okhttp3.Request
import org.json.JSONArray

class NotificationWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    companion object {
        private const val CHANNEL_ID = "department_notifications"
        private const val CHANNEL_NAME = "Department Announcements"
        private const val PREFS_NAME = "mca_app_prefs"
        private const val KEY_LAST_NOTIFIED_ID = "last_notified_notification_id"
    }

    override suspend fun doWork(): Result {
        try {
            val client = HttpClient.instance
            val request = Request.Builder()
                .url("${HttpClient.NOTIFICATIONS_JSON_URL}?nocache=${System.currentTimeMillis()}")
                .build()
            
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return Result.retry()

            val data = response.body?.string()
            if (data.isNullOrEmpty()) return Result.success()

            val jsonArray = JSONArray(data)
            if (jsonArray.length() == 0) return Result.success()

            val latestObj = jsonArray.getJSONObject(0)
            val latestId = latestObj.optString("id", "")
            val latestMessage = latestObj.optString("message", "")
            val latestDate = latestObj.optString("date", "")
            
            val courseId = latestObj.optString("courseId", "")
            val semester = latestObj.optInt("semester", 0)
            val resourceType = latestObj.optString("resourceType", "")
            val subjectKey = latestObj.optString("subjectKey", "")

            if (latestId.isEmpty()) return Result.success()

            val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastNotifiedId = prefs.getString(KEY_LAST_NOTIFIED_ID, "")

            // If we have a new notification that we haven't pushed yet
            if (latestId != lastNotifiedId) {
                // Format targeted description for push body
                val targetLabel = formatTargetLabel(courseId, semester, resourceType, subjectKey)
                val displayBody = if (!targetLabel.isNullOrEmpty()) {
                    "$latestMessage\n[$targetLabel]"
                } else {
                    latestMessage
                }

                // Trigger system notification
                showSystemNotification(
                    message = displayBody, 
                    date = latestDate, 
                    courseId = courseId, 
                    semester = semester, 
                    resourceType = resourceType, 
                    subjectKey = subjectKey
                )
                
                // Save this ID as the last notified one
                prefs.edit().putString(KEY_LAST_NOTIFIED_ID, latestId).apply()
            }

            return Result.success()
        } catch (e: Exception) {
            Log.e("NotificationWorker", "Background notification check failed: ${e.message}")
            return Result.retry()
        }
    }

    private fun showSystemNotification(
        message: String, 
        date: String,
        courseId: String,
        semester: Int,
        resourceType: String,
        subjectKey: String
    ) {
        val context = applicationContext
        
        // 1. Create Notification Channel (Required for Oreo and above)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Channel for DCSA Department updates and announcements"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }

        // 2. Setup click action (Opens SplashActivity which forwards extras to MainActivity)
        val intent = Intent(context, SplashActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("courseId", courseId)
            putExtra("semester", semester)
            putExtra("resourceType", resourceType)
            putExtra("subjectKey", subjectKey)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_UPDATE_CURRENT
        )

        // 3. Build Notification
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_monitor) // Use app icon
            .setContentTitle("New DCSA Department Update")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        // 4. Show Notification
        try {
            val notificationManager = NotificationManagerCompat.from(context)
            notificationManager.notify(1001, notification)
        } catch (e: SecurityException) {
            Log.e("NotificationWorker", "Missing notification permission on API 33+: ${e.message}")
        }
    }

    private fun formatTargetLabel(
        courseId: String?,
        semester: Int?,
        resourceType: String?,
        subjectKey: String?
    ): String? {
        if (courseId.isNullOrEmpty() || semester == null || semester <= 0) return null
        
        val courseName = if (courseId == "mca") "MCA" else "M.Sc. CS"
        val semName = "Sem $semester"
        
        val catName = when (resourceType) {
            "syllabus" -> "Syllabus"
            "lecture_notes" -> "Lecture Notes"
            "pyqs_bank" -> "PYQs Bank"
            "assignments" -> "Assignments"
            "practical_files" -> "Practical Files"
            "sessional_test" -> "Sessional Test"
            "project" -> "Project"
            else -> ""
        }
        
        val subName = when (subjectKey) {
            // Sem 1
            "comp_fundamental_c" -> "C Programming"
            "visual_basic" -> "Visual Basic"
            "cpp_data_structure" -> "C++ & DS"
            "computer_graphics" -> "Computer Graphics"
            "oops_java" -> "Java OOPs"
            "digital_design_arch" -> "Digital Design"
            "compiler_design" -> "Compiler Design"
            "advanced_data_structure" -> "Advanced DS"
            // Sem 2
            "operating_system" -> "Operating Systems"
            "object_technology" -> "Adv Object Tech"
            "computer_networks" -> "Computer Networks"
            "database_system" -> "Advanced DBMS"
            "cloud_computing" -> "Cloud Computing"
            // Sem 3
            "ai_computational_intelligence" -> "AI & CI"
            "computer_vision" -> "Computer Vision"
            "data_mining_analytics" -> "Data Mining & Big Data"
            "android_development" -> "Android Dev"
            "network_programming" -> "Network Programming"
            // Sem 4
            "Advance_Software_Engineering" -> "Adv Software Eng"
            "IoT_Sensor_Networks" -> "IoT & Sensors"
            "Cyber_Security_Blockchain" -> "Cyber Security & Blockchain"
            "Web_Development_Using_DotNet" -> "Web Dev (.NET)"
            "Machine_Learning_Python" -> "Machine Learning & Python"
            else -> ""
        }
        
        val parts = mutableListOf(courseName, semName)
        if (catName.isNotEmpty()) parts.add(catName)
        if (subName.isNotEmpty() && subName != "none") parts.add(subName)
        
        return parts.joinToString(" ➔ ")
    }
}
