package com.mca.csdepartment

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.fragment.app.Fragment
import com.google.android.gms.ads.AdView
import com.mca.csdepartment.ads.AdConfig
import com.mca.csdepartment.ads.AdManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.mca.csdepartment.databinding.ActivityMainBinding
import com.mca.csdepartment.fragments.AboutFragment
import com.mca.csdepartment.fragments.ContactFragment
import com.mca.csdepartment.fragments.CoursesFragment
import com.mca.csdepartment.fragments.HelpFragment
import com.mca.csdepartment.fragments.HomeFragment
import android.widget.ImageView
import android.widget.TextView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import android.content.res.ColorStateList
import androidx.viewpager2.widget.ViewPager2
import androidx.viewpager2.adapter.FragmentStateAdapter
import android.os.Build
import android.Manifest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.core.app.ActivityCompat
import java.util.concurrent.TimeUnit
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.content.Intent
import android.provider.OpenableColumns
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.mca.csdepartment.utils.AppUpdateHelper

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var mainBannerAdView: AdView? = null
    private var isRedirectingToUpdate = false

    private val inAppUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            redirectToForceUpdate()
        }
    }

    private val tabIds = listOf(
        R.id.nav_home,
        R.id.nav_course,
        R.id.nav_faculty,
        R.id.nav_contact,
        R.id.nav_about
    )

    private val tabHistory = java.util.Stack<Int>()
    private var isSelectingFromHistory = false

    // PDF Selection Launcher for WhatsApp Contribution
    private var selectedPdfUri: Uri? = null
    private var onPdfSelectedCallback: ((Uri) -> Unit)? = null

    private val pdfPickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            selectedPdfUri = it
            onPdfSelectedCallback?.invoke(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        super.onCreate(savedInstanceState)

        if (AppUpdateHelper.isLocallyLockedOut(this)) {
            redirectToForceUpdate()
            return
        }
        
        // Handle back press
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::binding.isInitialized && binding.drawerLayout.isDrawerOpen(androidx.core.view.GravityCompat.START)) {
                    binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
                } else if (supportFragmentManager.backStackEntryCount > 0) {
                    supportFragmentManager.popBackStack()
                    if (supportFragmentManager.backStackEntryCount <= 1) {
                        binding.subFragmentContainer.visibility = View.GONE
                        binding.viewPager.visibility = View.VISIBLE
                        binding.bottomNav.visibility = View.VISIBLE
                    }
                } else if (tabHistory.size > 1) {
                    isSelectingFromHistory = true
                    tabHistory.pop()
                    val previousTabId = tabHistory.peek()
                    val index = tabIds.indexOf(previousTabId)
                    if (index != -1) {
                        binding.viewPager.currentItem = index
                    }
                    isSelectingFromHistory = false
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        
        try {
            binding = ActivityMainBinding.inflate(layoutInflater)
            setContentView(binding.root)

            // ── Apply top & bottom system bar insets so Toolbar and Banner/BottomNav never overlap ──
            ViewCompat.setOnApplyWindowInsetsListener(binding.mainContent) { view, windowInsets ->
                val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
                WindowInsetsCompat.CONSUMED
            }

            ViewCompat.setOnApplyWindowInsetsListener(binding.navViewContainer) { view, windowInsets ->
                val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
                windowInsets
            }

            // Initialize UMP consent & load single policy-safe Adaptive Bottom Banner (skipped in admin ad-free mode)
            if (AdManager.isAdminAdFree(this)) {
                binding.bannerAdContainer.visibility = View.GONE
            } else {
                AdManager.initializeConsentAndAds(this) {
                    binding.bannerAdContainer.post {
                        if (!isFinishing && !isDestroyed && !AdManager.isAdminAdFree(this) && mainBannerAdView == null) {
                            mainBannerAdView = AdManager.loadAdaptiveBanner(
                                activity = this,
                                container = binding.bannerAdContainer,
                                adUnitId = AdConfig.getMainBannerUnitId(this),
                                label = "Main"
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Main", "Error inflating layout", e)
            throw e
        }

        // Setup Top Toolbar Upload Button
        findViewById<View>(R.id.btnToolbarUpload)?.setOnClickListener {
            showContributeDialog()
        }

        // Setup Drawer menu
        binding.btnMenu.setOnClickListener {
            binding.drawerLayout.openDrawer(androidx.core.view.GravityCompat.START)
        }
        
        // ── Disable Swipe Gestures to open Drawer (Only open via hamburger button) ──
        binding.drawerLayout.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        binding.drawerLayout.addDrawerListener(object : androidx.drawerlayout.widget.DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                binding.drawerLayout.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_UNLOCKED)
            }
            override fun onDrawerClosed(drawerView: View) {
                binding.drawerLayout.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
            }
        })
        findViewById<android.view.View>(R.id.drawer_nav_home)?.setOnClickListener {
            binding.viewPager.currentItem = 0
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
        }
        findViewById<android.view.View>(R.id.drawer_nav_courses)?.setOnClickListener {
            binding.viewPager.currentItem = 1
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
        }
        findViewById<android.view.View>(R.id.drawer_nav_contribute)?.setOnClickListener {
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
            showContributeDialog()
        }
        findViewById<android.view.View>(R.id.drawer_nav_about)?.setOnClickListener {
            binding.viewPager.currentItem = 4
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
        }
        findViewById<android.view.View>(R.id.drawer_nav_contact)?.setOnClickListener {
            binding.viewPager.currentItem = 3
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
        }
        findViewById<android.view.View>(R.id.drawer_nav_faculty)?.setOnClickListener {
            binding.viewPager.currentItem = 2
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
        }
        findViewById<android.view.View>(R.id.drawer_nav_share)?.setOnClickListener {
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
            shareApp()
        }
        findViewById<android.view.View>(R.id.drawer_nav_admin)?.setOnClickListener {
            binding.drawerLayout.closeDrawer(androidx.core.view.GravityCompat.START)
            showAdminLoginDialog()
        }

        // ── Dark Mode Toggle Setup ──
        val prefs = getSharedPreferences("app_settings", MODE_PRIVATE)
        val isDarkMode = prefs.getBoolean("dark_mode", false)
        val switchDarkMode = findViewById<SwitchCompat>(R.id.switchDarkMode)
        switchDarkMode?.isChecked = isDarkMode
        switchDarkMode?.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("dark_mode", isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        // Setup ViewPager2
        val pagerAdapter = ViewPagerAdapter(this)
        binding.viewPager.adapter = pagerAdapter
        binding.viewPager.offscreenPageLimit = 5

        // Link ViewPager page changes to BottomNavigationView selection and Drawer highlighting
        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                val tabId = tabIds[position]
                if (binding.bottomNav.selectedItemId != tabId) {
                    isSelectingFromHistory = true
                    binding.bottomNav.selectedItemId = tabId
                    isSelectingFromHistory = false
                    
                    if (tabHistory.isEmpty() || tabHistory.peek() != tabId) {
                        tabHistory.push(tabId)
                    }
                }
                updateDrawerActiveState(tabId)
            }
        })

        // Link BottomNavigationView clicks to ViewPager
        binding.bottomNav.setOnItemSelectedListener { item ->
            val itemId = item.itemId
            if (!isSelectingFromHistory) {
                val currentId = binding.bottomNav.selectedItemId
                if (currentId != itemId) {
                    if (tabHistory.isEmpty() || tabHistory.peek() != currentId) {
                        tabHistory.push(currentId)
                    }
                }
            }

            val index = tabIds.indexOf(itemId)
            if (index != -1) {
                binding.viewPager.currentItem = index
                updateDrawerActiveState(itemId)
            }
            true
        }

        // Initialize active drawer highlight state
        updateDrawerActiveState(R.id.nav_home)

        // Fresh startup setup
        if (savedInstanceState == null) {
            binding.viewPager.currentItem = 0
            tabHistory.push(R.id.nav_home)
        }

        // BackStack changes listener
        supportFragmentManager.addOnBackStackChangedListener {
            val count = supportFragmentManager.backStackEntryCount
            if (count == 0) {
                restoreToolbar()
            } else {
                val currentFragment = supportFragmentManager.findFragmentById(R.id.sub_fragment_container)
                updateToolbarForFragment(currentFragment)
            }
        }

        // Request Notification permission for Android 13+ (API 33+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101
                )
            }
        }

        // Schedule Background Notification Polling (WorkManager)
        try {
            val workRequest = PeriodicWorkRequestBuilder<com.mca.csdepartment.worker.NotificationWorker>(
                15, TimeUnit.MINUTES
            ).build()
            
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "notification_polling",
                ExistingPeriodicWorkPolicy.KEEP,
                workRequest
            )
        } catch (e: Exception) {
            android.util.Log.e("Main", "WorkManager initialization failed: ${e.message}")
        }

        // Check for Notification Deep Link intent extras
        val courseIdExtra = intent.getStringExtra("courseId")
        val semesterExtra = intent.getIntExtra("semester", 0)
        if (!courseIdExtra.isNullOrEmpty() && semesterExtra > 0) {
            val resourceTypeExtra = intent.getStringExtra("resourceType")
            val subjectKeyExtra = intent.getStringExtra("subjectKey")
            binding.root.post {
                handleNotificationDeepLink(
                    courseId = courseIdExtra,
                    semester = semesterExtra,
                    resourceType = resourceTypeExtra,
                    subjectKey = subjectKeyExtra
                )
            }
        }
    }

    // ── Navigate to a sub-fragment ──
    fun navigateToFragment(fragment: Fragment) {
        binding.subFragmentContainer.visibility = View.VISIBLE
        binding.viewPager.visibility = View.GONE
        binding.bottomNav.visibility = View.GONE
        
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                android.R.anim.slide_in_left,
                android.R.anim.fade_out,
                android.R.anim.fade_in,
                android.R.anim.slide_out_right
            )
            .replace(R.id.sub_fragment_container, fragment)
            .addToBackStack(null)
            .commit()
    }

    // ── Toolbar helpers ──
    fun updateToolbarForSemester(title: String) {
        binding.toolbar.findViewById<View>(R.id.ivAppIcon)?.visibility = View.GONE
        binding.toolbar.findViewById<android.widget.TextView>(R.id.tvToolbarTitle)?.text = title
        binding.btnMenu.setImageResource(R.drawable.ic_menu)
    }

    fun restoreToolbar() {
        binding.toolbar.findViewById<View>(R.id.ivAppIcon)?.visibility = View.VISIBLE
        binding.toolbar.findViewById<android.widget.TextView>(R.id.tvToolbarTitle)?.text = "MDU ROHTAK"
        binding.btnMenu.setImageResource(R.drawable.ic_menu)
    }

    // ── Bottom Nav visibility helpers ──
    fun hideMainBottomNav() {
        binding.bottomNav.visibility = View.GONE
    }

    fun showMainBottomNav() {
        binding.bottomNav.visibility = View.VISIBLE
    }

    // Helper to get selected file name and readable size
    private fun getFileInfo(uri: Uri): Pair<String, String> {
        var name = "Document.pdf"
        var sizeStr = ""
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) {
                        name = cursor.getString(nameIndex) ?: name
                    }
                    if (sizeIndex != -1) {
                        val sizeBytes = cursor.getLong(sizeIndex)
                        val sizeMb = sizeBytes / (1024.0 * 1024.0)
                        sizeStr = if (sizeMb >= 0.1) {
                            String.format("(%.2f MB)", sizeMb)
                        } else {
                            String.format("(%d KB)", sizeBytes / 1024)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Error reading file info: ${e.message}")
        }
        return Pair(name, sizeStr)
    }

    // ── 📤 Student Study Material Contribution Dialog -> Direct WhatsApp to 9467960914 ──
    fun showContributeDialog() {
        selectedPdfUri = null
        val dialogView = layoutInflater.inflate(R.layout.dialog_contribute_material, null)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

        val btnClose = dialogView.findViewById<android.widget.ImageButton>(R.id.btnCloseContribute)
        val btnSelectPdf = dialogView.findViewById<View>(R.id.btnSelectPdf)
        val tvSelectedPdfName = dialogView.findViewById<android.widget.TextView>(R.id.tvSelectedPdfName)
        val tvSelectedPdfSize = dialogView.findViewById<android.widget.TextView>(R.id.tvSelectedPdfSize)
        val etName = dialogView.findViewById<android.widget.EditText>(R.id.etStudentName)
        val spCourse = dialogView.findViewById<android.widget.Spinner>(R.id.spinnerCourse)
        val spSemester = dialogView.findViewById<android.widget.Spinner>(R.id.spinnerSemester)
        val spCategory = dialogView.findViewById<android.widget.Spinner>(R.id.spinnerCategory)
        val spSubject = dialogView.findViewById<android.widget.Spinner>(R.id.spinnerSubject)
        val layoutSubject = dialogView.findViewById<View>(R.id.layoutSubjectGroup)
        val etTitle = dialogView.findViewById<android.widget.EditText>(R.id.etDocumentTitle)
        val btnSubmit = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnSubmitContribution)

        btnClose.setOnClickListener { dialog.dismiss() }

        // PDF file selection listener
        btnSelectPdf.setOnClickListener {
            onPdfSelectedCallback = { uri ->
                val (fileName, fileSize) = getFileInfo(uri)
                tvSelectedPdfName.text = "✅ $fileName"
                tvSelectedPdfName.setTextColor(ContextCompat.getColor(this, R.color.text_dark))
                tvSelectedPdfSize.text = "Ready to attach $fileSize"
                tvSelectedPdfSize.setTextColor(android.graphics.Color.parseColor("#16A34A"))
            }
            pdfPickerLauncher.launch("application/pdf")
        }

        // Setup Spinners
        val courses = arrayOf("MCA", "M.Sc. Computer Science")
        val courseAdapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, courses)
        spCourse.adapter = courseAdapter

        val semesters = arrayOf("Semester 1", "Semester 2", "Semester 3", "Semester 4", "Entire Course Syllabus")
        val semAdapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, semesters)
        spSemester.adapter = semAdapter

        val categories = arrayOf(
            "Lecture Notes",
            "PYQs Bank",
            "Assignments",
            "Practical Files",
            "Sessional Test",
            "Syllabus",
            "Project"
        )
        val catAdapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, categories)
        spCategory.adapter = catAdapter

        val updateSubjects = {
            val semPos = spSemester.selectedItemPosition
            val catPos = spCategory.selectedItemPosition
            val isSyllabusOrProject = (catPos == 5 || catPos == 6 || semPos == 4)
            if (isSyllabusOrProject) {
                layoutSubject.visibility = View.GONE
            } else {
                layoutSubject.visibility = View.VISIBLE
                val subjects = when (semPos) {
                    0 -> arrayOf("C Programming", "Visual Basic", "C++ & Data Structure", "Computer Graphics", "Oops in Java", "Digital Design", "Compiler Design", "Advanced DS")
                    1 -> arrayOf("Operating System", "Object Technology", "Computer Networks", "Database Management", "Cloud Computing")
                    2 -> arrayOf("AI & Computational Intelligence", "Computer Vision", "Data Mining & Big Data", "Android Development", "Network Programming")
                    3 -> arrayOf("Advance Software Engineering", "IoT & Sensor Networks", "Cyber Security & Blockchain", "Web Dev (.NET)", "Machine Learning & Python")
                    else -> arrayOf("General")
                }
                val subAdapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, subjects)
                spSubject.adapter = subAdapter
            }
        }

        spSemester.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: android.widget.AdapterView<*>?, p1: View?, p2: Int, p3: Long) = updateSubjects()
            override fun onNothingSelected(p0: android.widget.AdapterView<*>?) {}
        }
        spCategory.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: android.widget.AdapterView<*>?, p1: View?, p2: Int, p3: Long) = updateSubjects()
            override fun onNothingSelected(p0: android.widget.AdapterView<*>?) {}
        }
        updateSubjects()

        btnSubmit.setOnClickListener {
            val pdfUri = selectedPdfUri
            if (pdfUri == null) {
                android.widget.Toast.makeText(this, "Please select a PDF file from your phone first!", android.widget.Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            val name = etName.text.toString().trim()
            val title = etTitle.text.toString().trim()

            if (title.isEmpty()) {
                etTitle.error = "Please enter document/notes title"
                return@setOnClickListener
            }

            val courseName = if (spCourse.selectedItemPosition == 0) "MCA" else "M.Sc. Computer Science"
            val semName = spSemester.selectedItem?.toString() ?: "Semester"
            val catName = spCategory.selectedItem?.toString() ?: "Study Material"
            val subjectName = if (layoutSubject.visibility == View.VISIBLE) {
                spSubject.selectedItem?.toString() ?: "General"
            } else {
                "Syllabus / Entire Course"
            }

            val (pdfFileName, pdfFileSize) = getFileInfo(pdfUri)

            val studentDisplay = if (name.isNotEmpty()) name else "Student"

            // Construct formatted WhatsApp message
            val waMessage = """
            📚 *New Study Material Contribution for DCSA Department App* 📚

            👤 *Student Name:* $studentDisplay
            🎓 *Course:* $courseName
            📅 *Semester:* $semName
            📁 *Category:* $catName
            📖 *Subject:* $subjectName
            📝 *Notes Title:* $title
            📎 *File Attached:* $pdfFileName $pdfFileSize

            _Please verify and upload this document to the Department App!_
            """.trimIndent()

            val adminPhone = "918950736005"

            try {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, pdfUri)
                    putExtra(Intent.EXTRA_TEXT, waMessage)
                    putExtra("jid", "$adminPhone@s.whatsapp.net")
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(sendIntent)
                dialog.dismiss()
            } catch (e: Exception) {
                try {
                    // Try WhatsApp Business if normal WhatsApp not found
                    val sendIntentW4b = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, pdfUri)
                        putExtra(Intent.EXTRA_TEXT, waMessage)
                        putExtra("jid", "$adminPhone@s.whatsapp.net")
                        setPackage("com.whatsapp.w4b")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(sendIntentW4b)
                    dialog.dismiss()
                } catch (e2: Exception) {
                    // Fallback to system share chooser
                    val shareChooser = Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, pdfUri)
                        putExtra(Intent.EXTRA_TEXT, waMessage)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, "Send PDF to Admin WhatsApp (+91 8950736005)")
                    startActivity(shareChooser)
                    dialog.dismiss()
                }
            }
        }

        dialog.show()
    }

    private fun showAdminLoginDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_admin_login, null)
        val etPin = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etAdminPin)
        val tvError = dialogView.findViewById<TextView>(R.id.tvAdminError)
        val btnCancel = dialogView.findViewById<View>(R.id.btnCancelAdmin)
        val btnLogin = dialogView.findViewById<View>(R.id.btnLoginAdmin)

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnLogin.setOnClickListener {
            val enteredPin = etPin.text?.toString()?.trim() ?: ""
            if (AdminConfig.verifyPassword(enteredPin)) {
                activateAdminAdFreeMode()
                dialog.dismiss()
                val intent = Intent(this, AdminPortalActivity::class.java)
                startActivity(intent)
            } else {
                tvError.visibility = View.VISIBLE
                etPin.setText("")
                etPin.requestFocus()
            }
        }

        dialog.show()
    }

    private fun activateAdminAdFreeMode() {
        AdManager.setAdminAdFree(this, true)
        hideAndDestroyMainBanner()
        supportFragmentManager.fragments.forEach { fragment ->
            when (fragment) {
                is HomeFragment -> fragment.clearNativeAd()
                is com.mca.csdepartment.fragments.ResourceContentFragment -> fragment.clearNativeAds()
            }
        }
        android.widget.Toast.makeText(
            this,
            "Admin mode activated: Ads permanently disabled on this device.",
            android.widget.Toast.LENGTH_LONG
        ).show()
    }

    private fun hideAndDestroyMainBanner() {
        mainBannerAdView?.destroy()
        mainBannerAdView = null
        if (::binding.isInitialized) {
            binding.bannerAdContainer.removeAllViews()
            binding.bannerAdContainer.visibility = View.GONE
        }
    }

    private fun shareApp() {
        val playStoreUrl = "https://play.google.com/store/apps/details?id=$packageName"
        val shareMessage = """
            📚 *MDU MCA & CS: Notes, Syllabus*

            Download MDU Rohtak MCA & M.Sc. Computer Science Lecture Notes, Previous Year Papers, Syllabus, Practical Files, Assignments & Department Updates — all in one free app!

            📲 Download on Google Play:
            $playStoreUrl
        """.trimIndent()

        Thread {
            val previewUri = try {
                val shareDir = java.io.File(cacheDir, "share").apply { mkdirs() }
                val imageFile = java.io.File(shareDir, "mdu_mca_cs_preview.png")
                val options = android.graphics.BitmapFactory.Options().apply { inScaled = false }
                val bitmap = android.graphics.BitmapFactory.decodeResource(
                    resources,
                    R.drawable.share_app_preview,
                    options
                )
                if (bitmap != null) {
                    java.io.FileOutputStream(imageFile).use { out ->
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    }
                    bitmap.recycle()
                    androidx.core.content.FileProvider.getUriForFile(
                        this,
                        "$packageName.fileprovider",
                        imageFile
                    )
                } else {
                    null
                }
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Failed to prepare share preview image: ${e.message}")
                null
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                try {
                    val shareIntent = if (previewUri != null) {
                        Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, previewUri)
                            putExtra(Intent.EXTRA_SUBJECT, "MDU MCA & CS: Notes, Syllabus")
                            putExtra(Intent.EXTRA_TEXT, shareMessage)
                            clipData = android.content.ClipData.newRawUri("MDU MCA & CS", previewUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    } else {
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "MDU MCA & CS: Notes, Syllabus")
                            putExtra(Intent.EXTRA_TEXT, shareMessage)
                        }
                    }
                    val chooser = Intent.createChooser(shareIntent, "Share MDU MCA & CS App").apply {
                        if (previewUri != null) {
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    startActivity(chooser)
                } catch (e: Exception) {
                    android.widget.Toast.makeText(
                        this,
                        "Unable to open share menu right now.",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.start()
    }

    // ── Helper to dynamically highlight active drawer navigation option ──
    private fun updateDrawerActiveState(selectedTabId: Int) {
        val homeView = findViewById<View>(R.id.drawer_nav_home)
        val coursesView = findViewById<View>(R.id.drawer_nav_courses)
        val contributeView = findViewById<View>(R.id.drawer_nav_contribute)
        val aboutView = findViewById<View>(R.id.drawer_nav_about)
        val contactView = findViewById<View>(R.id.drawer_nav_contact)
        val facultyView = findViewById<View>(R.id.drawer_nav_faculty)
        val shareView = findViewById<View>(R.id.drawer_nav_share)
        val adminView = findViewById<View>(R.id.drawer_nav_admin)

        val views = listOf(homeView, coursesView, contributeView, aboutView, contactView, facultyView, shareView, adminView)
        for (v in views) {
            if (v == null) continue
            v.setBackgroundResource(R.drawable.bg_drawer_inactive)
            val img = (v as? LinearLayout)?.getChildAt(0) as? ImageView
            val txt = (v as? LinearLayout)?.getChildAt(1) as? TextView
            img?.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.text_light)
            )
            txt?.setTextColor(ContextCompat.getColor(this, R.color.text_mid))
        }

        val activeView = when (selectedTabId) {
            R.id.nav_home -> homeView
            R.id.nav_course -> coursesView
            R.id.nav_about -> aboutView
            R.id.nav_contact -> contactView
            R.id.nav_faculty -> facultyView
            else -> null
        }
        if (activeView != null) {
            activeView.setBackgroundResource(R.drawable.bg_drawer_active)
            val activeImg = (activeView as? LinearLayout)?.getChildAt(0) as? ImageView
            val activeTxt = (activeView as? LinearLayout)?.getChildAt(1) as? TextView
            activeImg?.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.white)
            )
            activeTxt?.setTextColor(ContextCompat.getColor(this, R.color.white))
        }
    }

    // ── Handle Targeted Notification Deep Link ──
    fun handleNotificationDeepLink(
        courseId: String,
        semester: Int,
        resourceType: String?,
        subjectKey: String?
    ) {
        while (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStackImmediate()
        }
        binding.subFragmentContainer.visibility = View.GONE
        binding.viewPager.visibility = View.VISIBLE
        binding.bottomNav.visibility = View.VISIBLE

        binding.viewPager.currentItem = 1
        binding.bottomNav.selectedItemId = R.id.nav_course

        tabHistory.clear()
        tabHistory.push(R.id.nav_home)
        tabHistory.push(R.id.nav_course)

        val semesterFragment = com.mca.csdepartment.fragments.SemesterDetailFragment.newInstance(courseId, semester)
        navigateToFragment(semesterFragment)

        if (!resourceType.isNullOrEmpty() && resourceType != "none") {
            if (resourceType == "syllabus") {
                navigateToFragment(com.mca.csdepartment.fragments.ResourceContentFragment.newInstance(courseId, semester, "syllabus"))
            } else if (resourceType == "project") {
                navigateToFragment(com.mca.csdepartment.fragments.ResourceContentFragment.newInstance(courseId, semester, "project"))
            } else {
                if (!subjectKey.isNullOrEmpty() && subjectKey != "none") {
                    val prefix = when (resourceType) {
                        "lecture_notes" -> if (courseId == "mca" && semester == 1) "notebridge" else "note"
                        "pyqs_bank" -> if (courseId == "mca" && semester == 1) "pyqbridge" else "pyq"
                        "assignments" -> "assignment"
                        "sessional_test" -> "sessional"
                        "practical_files" -> "practical"
                        else -> "note"
                    }
                    val compositeType = "${prefix}_${subjectKey}"
                    navigateToFragment(com.mca.csdepartment.fragments.ResourceContentFragment.newInstance(courseId, semester, compositeType))
                } else {
                    val displayName = when (resourceType) {
                        "lecture_notes" -> "Lecture Notes"
                        "pyqs_bank" -> "PYQs Bank"
                        "assignments" -> "Assignments"
                        "practical_files" -> "Practical Files"
                        "sessional_test" -> "Sessional Test"
                        else -> "Documents"
                    }
                    val prefix = when (resourceType) {
                        "lecture_notes" -> if (courseId == "mca" && semester == 1) "NotesOptions" else "Note"
                        "pyqs_bank" -> if (courseId == "mca" && semester == 1) "PyqOptions" else "Pyq"
                        "assignments" -> "Assignment"
                        "practical_files" -> if (courseId == "mca" && semester == 1) "PracticalOptions" else "Practical"
                        "sessional_test" -> "Sessional"
                        else -> "Note"
                    }
                    navigateToFragment(com.mca.csdepartment.fragments.SubjectFoldersFragment.newInstance(courseId, semester, displayName, prefix))
                }
            }
        }
    }

    private fun updateToolbarForFragment(fragment: Fragment?) {
        if (fragment == null) return
        val title = when (fragment) {
            is com.mca.csdepartment.fragments.SemesterDetailFragment -> {
                val semNum = fragment.arguments?.getInt("ARG_SEMESTER", 1) ?: 1
                "Semester $semNum"
            }
            is com.mca.csdepartment.fragments.SubjectFoldersFragment -> {
                fragment.arguments?.getString("ARG_DISPLAY_NAME") ?: "Folders"
            }
            is com.mca.csdepartment.fragments.ResourceContentFragment -> {
                val type = fragment.arguments?.getString("ARG_RESOURCE_TYPE") ?: ""
                formatCategoryName(type)
            }
            is com.mca.csdepartment.fragments.NotificationsFragment -> {
                "Announcements"
            }
            else -> "MDU ROHTAK"
        }
        updateToolbarForSemester(title)
    }

    private fun formatCategoryName(type: String): String {
        return when (type) {
            "syllabus" -> "Syllabus"
            "lecture_notes" -> "Lecture Notes"
            "pyqs_bank" -> "PYQs Bank"
            "assignments" -> "Assignments"
            "practical_files" -> "Practical Files"
            "sessional_test" -> "Sessional Test"
            "project" -> "Project"
            else -> {
                if (type.startsWith("note_") || type.startsWith("notebridge_")) "Lecture Notes"
                else if (type.startsWith("pyq_") || type.startsWith("pyqbridge_")) "PYQs Bank"
                else if (type.startsWith("assignment_")) "Assignments"
                else if (type.startsWith("sessional_")) "Sessional Test"
                else if (type.startsWith("practical_")) "Practical Files"
                else "Resources"
            }
        }
    }

    override fun onPause() {
        mainBannerAdView?.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (AdManager.isAdminAdFree(this)) {
            hideAndDestroyMainBanner()
        } else {
            mainBannerAdView?.resume()
        }
        checkForMandatoryUpdate()
    }

    private fun checkForMandatoryUpdate() {
        if (AppUpdateHelper.isLocallyLockedOut(this)) {
            redirectToForceUpdate()
            return
        }

        AppUpdateHelper.checkRemoteVersion(
            context = this,
            onUpdateRequired = {
                if (!isFinishing && !isDestroyed) {
                    redirectToForceUpdate()
                }
            }
        )

        AppUpdateHelper.checkPlayStoreUpdate(
            context = this,
            onUpdateAvailable = { info ->
                if (isFinishing || isDestroyed || isRedirectingToUpdate) return@checkPlayStoreUpdate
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
                redirectToForceUpdate()
            }
        )
    }

    private fun redirectToForceUpdate() {
        if (isRedirectingToUpdate || isFinishing || isDestroyed) return
        isRedirectingToUpdate = true
        val updateIntent = Intent(this, ForceUpdateActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(updateIntent)
        finish()
    }

    override fun onDestroy() {
        mainBannerAdView?.destroy()
        mainBannerAdView = null
        super.onDestroy()
    }

    // ── ViewPager2 Adapter ──
    private class ViewPagerAdapter(activity: AppCompatActivity) : FragmentStateAdapter(activity) {
        override fun getItemCount(): Int = 5
        override fun createFragment(position: Int): Fragment {
            return when (position) {
                0 -> HomeFragment()
                1 -> CoursesFragment()
                2 -> com.mca.csdepartment.fragments.FacultyFragment()
                3 -> ContactFragment()
                4 -> AboutFragment()
                else -> HomeFragment()
            }
        }
    }
}
