package com.mca.csdepartment.utils

import android.content.Context
import com.mca.csdepartment.network.HttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Manages offline in-app file storage inside private app storage (filesDir/in_app_downloads)
 * for sections where external device download is restricted (PYQs, Syllabus, Assignments, etc.).
 * Preserves the original file format (.pdf, .docx, .xlsx, .pptx, images, etc.).
 */
object InAppPdfManager {

    fun getDownloadDir(context: Context): File {
        val dir = File(context.filesDir, "in_app_downloads")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun md5(s: String): String {
        val digest = MessageDigest.getInstance("MD5")
        digest.update(s.toByteArray())
        val messageDigest = digest.digest()
        val hexString = StringBuilder()
        for (aMessageDigest in messageDigest) {
            var h = Integer.toHexString(0xFF and aMessageDigest.toInt())
            while (h.length < 2) h = "0$h"
            hexString.append(h)
        }
        return hexString.toString()
    }

    fun getSavedFile(context: Context, url: String): File {
        val dir = getDownloadDir(context)
        val hash = md5(url)

        // Check format-aware saved files first (e.g. doc_<hash>.docx, doc_<hash>.pdf)
        val matched = dir.listFiles()?.firstOrNull { file ->
            file.isFile && file.length() > 0L && file.name.startsWith("doc_$hash.")
        }
        if (matched != null) {
            return matched
        }

        // Backward-compatibility check for previously saved files
        val legacyFile = File(dir, "pdf_$hash.pdf")
        if (legacyFile.exists() && legacyFile.length() > 0L) {
            return legacyFile
        }

        return File(dir, "doc_$hash.dat")
    }

    fun isDownloaded(context: Context, url: String): Boolean {
        val file = getSavedFile(context, url)
        return file.exists() && file.length() > 0
    }

    fun downloadPdfInApp(
        context: Context,
        rawUrl: String,
        onStart: () -> Unit,
        onSuccess: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        val existingFile = getSavedFile(context, rawUrl)
        if (existingFile.exists() && existingFile.length() > 0) {
            onSuccess(existingFile)
            return
        }

        val candidates = DocumentFormatHelper.getDownloadCandidateUrls(rawUrl)
        if (candidates.isEmpty()) {
            onError("Invalid file URL")
            return
        }

        val appContext = context.applicationContext
        onStart()

        CoroutineScope(Dispatchers.IO).launch {
            var lastError = "Download failed"
            for (candidateUrl in candidates) {
                val tempFile = File(getDownloadDir(appContext), "temp_${System.currentTimeMillis()}.tmp")
                try {
                    val request = Request.Builder()
                        .url(candidateUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
                        .build()

                    HttpClient.instance.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            lastError = "Server returned code ${response.code}"
                            return@use
                        }

                        val contentType = response.header("Content-Type")
                        val serverFileName = DocumentFormatHelper.parseContentDispositionFileName(
                            response.header("Content-Disposition")
                        )
                        val body = response.body ?: throw IOException("Empty response body")

                        body.byteStream().use { inputStream ->
                            FileOutputStream(tempFile).use { outputStream ->
                                val buffer = ByteArray(8 * 1024)
                                var bytesRead: Int
                                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                    outputStream.write(buffer, 0, bytesRead)
                                }
                                outputStream.flush()
                            }
                        }

                        if (!tempFile.exists() || tempFile.length() == 0L) {
                            tempFile.delete()
                            lastError = "File empty or incomplete"
                            return@use
                        }

                        val headerSlice = ByteArray(minOf(tempFile.length().toInt(), 512))
                        tempFile.inputStream().use { it.read(headerSlice) }
                        if (DocumentFormatHelper.isDriveHtmlInterstitial(headerSlice, contentType, rawUrl, serverFileName)) {
                            tempFile.delete()
                            lastError = "Could not download direct file from Google Drive"
                            return@use
                        }

                        val format = DocumentFormatHelper.inspectLocalFile(
                            file = tempFile,
                            rawUrl = rawUrl,
                            serverFileName = serverFileName,
                            contentType = contentType
                        )
                        val ext = format.extension.ifEmpty { ".dat" }
                        val targetFile = File(getDownloadDir(appContext), "doc_${md5(rawUrl)}$ext")
                        if (targetFile.exists()) targetFile.delete()
                        if (!tempFile.renameTo(targetFile)) {
                            tempFile.copyTo(targetFile, overwrite = true)
                            tempFile.delete()
                        }

                        onSuccess(targetFile)
                        return@launch
                    }
                } catch (e: Exception) {
                    if (tempFile.exists()) tempFile.delete()
                    lastError = e.message ?: "Failed to save file in-app"
                }
            }
            onError(lastError)
        }
    }

    fun extractGoogleDriveFileId(url: String): String? {
        return DocumentFormatHelper.extractGoogleDriveFileId(url)
    }
}
