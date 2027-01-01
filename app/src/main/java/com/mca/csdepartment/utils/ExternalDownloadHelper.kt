package com.mca.csdepartment.utils

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ExternalDownloadHelper {

    private const val STORAGE_PERMISSION_REQUEST_CODE = 2048

    /**
     * Checks if the resource belongs to Notes or Practical Files.
     * Device storage downloads are permitted ONLY for Notes and Practical Files
     * (including MCA Sem 1 Bridge Course practicals whose DB key is "bridge_course").
     */
    fun isEligibleForExternalDownload(resourceType: String?): Boolean {
        if (resourceType.isNullOrBlank()) return false
        val lower = resourceType.lowercase().trim()
        return lower.contains("note") ||
            lower.contains("practical") ||
            lower == "bridge_course" ||
            lower.startsWith("bridge_course_")
    }

    /**
     * Resolves the real file format & MIME type from the remote file before enqueuing
     * DownloadManager so .docx, .pdf, .pptx, .xlsx, images, etc. download in their exact format
     * into public Downloads/MCA_App.
     */
    fun downloadToPhoneStorage(
        context: Context,
        rawUrl: String,
        title: String,
        resourceType: String? = null
    ) {
        if (resourceType != null && !isEligibleForExternalDownload(resourceType)) {
            Toast.makeText(
                context,
                "Device download is only available for Notes and Practical Files.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (rawUrl.isBlank()) {
            Toast.makeText(context, "File link is missing", Toast.LENGTH_SHORT).show()
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) {
                if (context is Activity) {
                    ActivityCompat.requestPermissions(
                        context,
                        arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                        STORAGE_PERMISSION_REQUEST_CODE
                    )
                }
                Toast.makeText(
                    context,
                    "Please allow storage permission and tap Download again.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
        }

        val appContext = context.applicationContext
        Toast.makeText(appContext, "Preparing download...", Toast.LENGTH_SHORT).show()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val resolved = DocumentFormatHelper.resolveRemoteFile(rawUrl)
                val fileName = DocumentFormatHelper.buildDownloadFileName(
                    title = title,
                    rawUrl = rawUrl,
                    resolvedExt = resolved.format.extension,
                    serverFileName = resolved.serverFileName
                )

                withContext(Dispatchers.Main) {
                    val request = DownloadManager.Request(Uri.parse(resolved.downloadUrl)).apply {
                        setTitle(fileName)
                        setDescription("Downloading $fileName to phone storage")
                        setMimeType(resolved.format.mimeType)
                        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "MCA_App/$fileName")
                        setAllowedOverMetered(true)
                        setAllowedOverRoaming(true)
                    }

                    val manager = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                    if (manager != null) {
                        manager.enqueue(request)
                        Toast.makeText(
                            appContext,
                            "📥 Downloading to Downloads/MCA_App/$fileName",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(appContext, "Download manager not available", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, "Download error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
