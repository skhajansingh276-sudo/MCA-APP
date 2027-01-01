package com.mca.csdepartment

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.mca.csdepartment.utils.AppUpdateHelper

/**
 * Mandatory blocking screen shown whenever a newer app version is published on Google Play
 * or flagged via remote version policy. Users cannot dismiss or navigate back into the app
 * until they update to the newer version.
 */
class ForceUpdateActivity : AppCompatActivity() {

    private lateinit var tvUpdateMessage: TextView
    private lateinit var tvVersionInfo: TextView
    private lateinit var pbUpdateCheck: ProgressBar
    private lateinit var btnDownloadUpdate: MaterialButton
    private lateinit var btnCheckUpdateAgain: MaterialButton

    private val inAppUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            Toast.makeText(
                this,
                "Please download and install the update first to continue.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_force_update)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.forceUpdateRoot)) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        // Pressing Back exits the app rather than bypassing the update requirement
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishAffinity()
            }
        })

        tvUpdateMessage = findViewById(R.id.tvUpdateMessage)
        tvVersionInfo = findViewById(R.id.tvVersionInfo)
        pbUpdateCheck = findViewById(R.id.pbUpdateCheck)
        btnDownloadUpdate = findViewById(R.id.btnDownloadUpdate)
        btnCheckUpdateAgain = findViewById(R.id.btnCheckUpdateAgain)

        bindUpdateDetails()

        btnDownloadUpdate.setOnClickListener {
            triggerUpdateDownload()
        }

        btnCheckUpdateAgain.setOnClickListener {
            reverifyUpdateStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        resumeInProgressPlayUpdateIfNeeded()
        if (!AppUpdateHelper.isLocallyLockedOut(this)) {
            reverifyUpdateStatus()
        } else {
            bindUpdateDetails()
        }
    }

    private fun bindUpdateDetails() {
        tvUpdateMessage.text = AppUpdateHelper.getStoredUpdateMessage(this)
        val currentName = AppUpdateHelper.getCurrentVersionName(this)
        val currentCode = AppUpdateHelper.getCurrentVersionCode(this)
        val reqName = AppUpdateHelper.getStoredRequiredVersionName(this)
        val reqCode = AppUpdateHelper.getStoredRequiredVersionCode(this)

        tvVersionInfo.text = when {
            reqName.isNotBlank() -> "Installed: v$currentName  •  Latest: v$reqName"
            reqCode > currentCode -> "Installed: v$currentName ($currentCode)  •  Required: #$reqCode"
            else -> "Installed: v$currentName  •  Update available"
        }
    }

    private fun triggerUpdateDownload() {
        pbUpdateCheck.visibility = View.VISIBLE
        btnDownloadUpdate.isEnabled = false

        AppUpdateHelper.checkPlayStoreUpdate(
            context = this,
            onUpdateAvailable = { info ->
                pbUpdateCheck.visibility = View.GONE
                btnDownloadUpdate.isEnabled = true

                if (AppUpdateHelper.isImmediatePlayUpdateAllowed(info)) {
                    try {
                        val manager = AppUpdateManagerFactory.create(applicationContext)
                        manager.startUpdateFlowForResult(
                            info,
                            inAppUpdateLauncher,
                            AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                        )
                        return@checkPlayStoreUpdate
                    } catch (_: Exception) {
                    }
                }
                AppUpdateHelper.openPlayStore(this)
            },
            onNoPlayUpdate = {
                pbUpdateCheck.visibility = View.GONE
                btnDownloadUpdate.isEnabled = true
                AppUpdateHelper.openPlayStore(this)
            }
        )
    }

    private fun resumeInProgressPlayUpdateIfNeeded() {
        try {
            val manager = AppUpdateManagerFactory.create(applicationContext)
            manager.appUpdateInfo.addOnSuccessListener { info ->
                if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    try {
                        manager.startUpdateFlowForResult(
                            info,
                            inAppUpdateLauncher,
                            AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                        )
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun reverifyUpdateStatus() {
        pbUpdateCheck.visibility = View.VISIBLE
        btnCheckUpdateAgain.isEnabled = false

        AppUpdateHelper.checkRemoteVersion(
            context = this,
            onUpdateRequired = {
                pbUpdateCheck.visibility = View.GONE
                btnCheckUpdateAgain.isEnabled = true
                bindUpdateDetails()
                Toast.makeText(
                    this,
                    "Update still required. Please download the update first.",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onUpToDate = {
                AppUpdateHelper.checkPlayStoreUpdate(
                    context = this,
                    onUpdateAvailable = {
                        pbUpdateCheck.visibility = View.GONE
                        btnCheckUpdateAgain.isEnabled = true
                        bindUpdateDetails()
                        Toast.makeText(
                            this,
                            "Play Store update is still pending.",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onNoPlayUpdate = {
                        pbUpdateCheck.visibility = View.GONE
                        btnCheckUpdateAgain.isEnabled = true
                        if (!AppUpdateHelper.isLocallyLockedOut(this)) {
                            val intent = Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            }
                            startActivity(intent)
                            finish()
                        } else {
                            bindUpdateDetails()
                            Toast.makeText(
                                this,
                                "Please update the app from Google Play Store first.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        )
    }
}
