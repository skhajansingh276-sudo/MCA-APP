package com.mca.csdepartment.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.mca.csdepartment.network.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Coordinates mandatory app update enforcement using both:
 * 1) Google Play In-App Updates API (UpdateAvailability.UPDATE_AVAILABLE + IMMEDIATE flow)
 * 2) Remote app_version.json fallback hosted in the repository
 *
 * Persists detected required version codes locally so users cannot bypass an update
 * by disabling network connectivity on subsequent app launches.
 */
object AppUpdateHelper {

    private const val PREFS_NAME = "app_update_prefs"
    private const val KEY_REQUIRED_VERSION_CODE = "required_version_code"
    private const val KEY_REQUIRED_VERSION_NAME = "required_version_name"
    private const val KEY_UPDATE_MESSAGE = "required_update_message"
    private const val KEY_PLAY_STORE_URL = "play_store_url"
    private const val KEY_LOCK_SOURCE = "lock_source"

    private const val SOURCE_PLAY = "play"
    private const val SOURCE_REMOTE = "remote"

    const val DEFAULT_UPDATE_MESSAGE =
        "A new update is available on Google Play Store. Please download the update first to continue using the app."

    data class RemoteVersionPolicy(
        val latestVersionCode: Long,
        val latestVersionName: String,
        val forceUpdate: Boolean,
        val updateMessage: String,
        val playStoreUrl: String
    )

    fun getCurrentVersionCode(context: Context): Long {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            PackageInfoCompat.getLongVersionCode(info)
        } catch (_: Exception) {
            0L
        }
    }

    fun getCurrentVersionName(context: Context): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }

    fun isUpdateRequired(
        currentVersionCode: Long,
        latestVersionCode: Long,
        forceUpdate: Boolean = true
    ): Boolean {
        return forceUpdate && latestVersionCode > 0L && currentVersionCode > 0L && latestVersionCode > currentVersionCode
    }

    fun parseVersionPolicy(jsonString: String, packageName: String = "com.mca.csdepartment"): RemoteVersionPolicy? {
        val fields = parseFlatJsonObject(jsonString) ?: return null
        val latestCode = (fields["latest_version_code"] as? Number)?.toLong() ?: 0L
        val latestName = (fields["latest_version_name"] as? String)?.trim().orEmpty()
        val force = (fields["force_update"] as? Boolean) ?: true
        val msg = (fields["update_message"] as? String)?.trim().orEmpty().ifEmpty { DEFAULT_UPDATE_MESSAGE }
        val storeUrl = (fields["play_store_url"] as? String)?.trim().orEmpty()
            .ifEmpty { "https://play.google.com/store/apps/details?id=$packageName" }
        return RemoteVersionPolicy(
            latestVersionCode = latestCode,
            latestVersionName = latestName,
            forceUpdate = force,
            updateMessage = msg,
            playStoreUrl = storeUrl
        )
    }

    private fun parseFlatJsonObject(json: String): Map<String, Any?>? {
        val s = json.trim()
        if (s.length < 2 || s.first() != '{' || s.last() != '}') return null
        val result = LinkedHashMap<String, Any?>()
        var idx = 1

        fun skipWs() {
            while (idx < s.length && s[idx].isWhitespace()) idx++
        }

        fun readString(): String? {
            if (idx >= s.length || s[idx] != '"') return null
            idx++
            val sb = StringBuilder()
            while (idx < s.length) {
                val ch = s[idx++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (idx >= s.length) return null
                        when (val esc = s[idx++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (idx + 4 > s.length) return null
                                val code = s.substring(idx, idx + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                idx += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        skipWs()
        if (idx < s.length && s[idx] == '}') {
            return if (idx == s.length - 1) result else null
        }

        while (idx < s.length) {
            skipWs()
            val key = readString() ?: return null
            skipWs()
            if (idx >= s.length || s[idx] != ':') return null
            idx++
            skipWs()
            if (idx >= s.length) return null

            val value: Any? = when {
                s[idx] == '"' -> readString() ?: return null
                s.startsWith("true", idx) -> {
                    idx += 4
                    true
                }
                s.startsWith("false", idx) -> {
                    idx += 5
                    false
                }
                s.startsWith("null", idx) -> {
                    idx += 4
                    null
                }
                else -> {
                    val start = idx
                    if (s[idx] == '-') idx++
                    while (idx < s.length && (s[idx].isDigit() || s[idx] == '.')) idx++
                    if (idx == start) return null
                    val numStr = s.substring(start, idx)
                    numStr.toLongOrNull() ?: numStr.toDoubleOrNull() ?: return null
                }
            }
            result[key] = value
            skipWs()
            if (idx >= s.length) return null
            when (s[idx]) {
                ',' -> idx++
                '}' -> return if (idx == s.length - 1) result else null
                else -> return null
            }
        }
        return null
    }

    fun isLocallyLockedOut(context: Context): Boolean {
        val currentCode = getCurrentVersionCode(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val requiredCode = prefs.getLong(KEY_REQUIRED_VERSION_CODE, 0L)
        if (requiredCode <= 0L) return false

        if (currentCode >= requiredCode) {
            clearStoredLock(context)
            return false
        }
        return true
    }

    fun getStoredRequiredVersionName(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_REQUIRED_VERSION_NAME, "").orEmpty()
    }

    fun getStoredRequiredVersionCode(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_REQUIRED_VERSION_CODE, 0L)
    }

    fun getStoredUpdateMessage(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_UPDATE_MESSAGE, DEFAULT_UPDATE_MESSAGE)
            ?.ifBlank { DEFAULT_UPDATE_MESSAGE }
            ?: DEFAULT_UPDATE_MESSAGE
    }

    fun getStoredPlayStoreUrl(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(
                KEY_PLAY_STORE_URL,
                "https://play.google.com/store/apps/details?id=${context.packageName}"
            ) ?: "https://play.google.com/store/apps/details?id=${context.packageName}"
    }

    fun recordRequiredUpdate(
        context: Context,
        requiredVersionCode: Long,
        requiredVersionName: String = "",
        message: String = DEFAULT_UPDATE_MESSAGE,
        playStoreUrl: String = "https://play.google.com/store/apps/details?id=${context.packageName}",
        source: String = SOURCE_REMOTE
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_REQUIRED_VERSION_CODE, requiredVersionCode)
            .putString(KEY_REQUIRED_VERSION_NAME, requiredVersionName)
            .putString(KEY_UPDATE_MESSAGE, message.ifBlank { DEFAULT_UPDATE_MESSAGE })
            .putString(KEY_PLAY_STORE_URL, playStoreUrl)
            .putString(KEY_LOCK_SOURCE, source)
            .apply()
    }

    fun clearStoredLock(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_REQUIRED_VERSION_CODE)
            .remove(KEY_REQUIRED_VERSION_NAME)
            .remove(KEY_UPDATE_MESSAGE)
            .remove(KEY_PLAY_STORE_URL)
            .remove(KEY_LOCK_SOURCE)
            .apply()
    }

    /**
     * Checks Google Play Store In-App Update availability.
     */
    fun checkPlayStoreUpdate(
        context: Context,
        onUpdateAvailable: (AppUpdateInfo) -> Unit,
        onNoPlayUpdate: () -> Unit = {}
    ) {
        try {
            val appUpdateManager = AppUpdateManagerFactory.create(context.applicationContext)
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    val availability = info.updateAvailability()
                    val currentCode = getCurrentVersionCode(context)
                    val availableCode = info.availableVersionCode().toLong()

                    val hasUpdate = (availability == UpdateAvailability.UPDATE_AVAILABLE &&
                        (availableCode <= 0L || availableCode > currentCode)) ||
                        availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS

                    if (hasUpdate) {
                        val effectiveCode = maxOf(availableCode, currentCode + 1)
                        recordRequiredUpdate(
                            context = context,
                            requiredVersionCode = effectiveCode,
                            requiredVersionName = "",
                            message = DEFAULT_UPDATE_MESSAGE,
                            source = SOURCE_PLAY
                        )
                        onUpdateAvailable(info)
                    } else {
                        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        if (prefs.getString(KEY_LOCK_SOURCE, "") == SOURCE_PLAY &&
                            availability == UpdateAvailability.UPDATE_NOT_AVAILABLE
                        ) {
                            clearStoredLock(context)
                        }
                        onNoPlayUpdate()
                    }
                }
                .addOnFailureListener {
                    onNoPlayUpdate()
                }
        } catch (_: Exception) {
            onNoPlayUpdate()
        }
    }

    /**
     * Checks remote app_version.json for immediate mandatory version enforcement.
     */
    fun checkRemoteVersion(
        context: Context,
        onUpdateRequired: (RemoteVersionPolicy) -> Unit,
        onUpToDate: () -> Unit = {}
    ) {
        val appContext = context.applicationContext
        val currentCode = getCurrentVersionCode(appContext)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val request = Request.Builder()
                    .url("${HttpClient.APP_VERSION_JSON_URL}?nocache=${System.currentTimeMillis()}")
                    .build()

                HttpClient.instance.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        withContext(Dispatchers.Main) { onUpToDate() }
                        return@launch
                    }

                    val body = response.body?.string().orEmpty()
                    val policy = parseVersionPolicy(body, appContext.packageName)
                    if (policy == null) {
                        withContext(Dispatchers.Main) { onUpToDate() }
                        return@launch
                    }

                    if (isUpdateRequired(currentCode, policy.latestVersionCode, policy.forceUpdate)) {
                        recordRequiredUpdate(
                            context = appContext,
                            requiredVersionCode = policy.latestVersionCode,
                            requiredVersionName = policy.latestVersionName,
                            message = policy.updateMessage,
                            playStoreUrl = policy.playStoreUrl,
                            source = SOURCE_REMOTE
                        )
                        withContext(Dispatchers.Main) {
                            onUpdateRequired(policy)
                        }
                    } else {
                        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        if (prefs.getString(KEY_LOCK_SOURCE, "") == SOURCE_REMOTE) {
                            clearStoredLock(appContext)
                        }
                        withContext(Dispatchers.Main) {
                            onUpToDate()
                        }
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    onUpToDate()
                }
            }
        }
    }

    fun isImmediatePlayUpdateAllowed(info: AppUpdateInfo): Boolean {
        return info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
    }

    fun openPlayStore(context: Context) {
        val packageName = context.packageName
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$packageName")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(marketIntent)
        } catch (_: Exception) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(getStoredPlayStoreUrl(context))
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(webIntent)
            } catch (_: Exception) {
            }
        }
    }
}
