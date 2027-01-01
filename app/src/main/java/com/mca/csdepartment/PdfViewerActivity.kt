package com.mca.csdepartment

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import com.github.barteksc.pdfviewer.PDFView
import com.github.barteksc.pdfviewer.scroll.DefaultScrollHandle
import com.google.android.gms.ads.AdView
import com.mca.csdepartment.ads.AdConfig
import com.mca.csdepartment.ads.AdManager
import com.mca.csdepartment.utils.DocumentFormatHelper
import com.mca.csdepartment.utils.ExternalDownloadHelper
import com.mca.csdepartment.utils.InAppPdfManager
import com.mca.csdepartment.utils.OfficeDocumentRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class PdfViewerActivity : AppCompatActivity() {

    private var rawDocumentUrl: String = ""
    private var documentTitle: String = ""
    private var resourceType: String = ""

    private lateinit var pdfView: PDFView
    private lateinit var imageView: ImageView
    private lateinit var docWebView: WebView
    private lateinit var loadingContainer: LinearLayout
    private lateinit var tvLoadingText: TextView
    private lateinit var viewerErrorContainer: LinearLayout
    private lateinit var tvViewerError: TextView
    private lateinit var btnViewerRetry: Button
    private lateinit var pdfBannerContainer: FrameLayout
    private var pdfBannerAdView: AdView? = null

    private var isDocumentLoadStarted = false
    private var isOnlinePreviewMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pdf_viewer)

        documentTitle = intent.getStringExtra("EXTRA_TITLE") ?: "Document Viewer"
        rawDocumentUrl = intent.getStringExtra("EXTRA_URL") ?: ""
        resourceType = intent.getStringExtra("EXTRA_RESOURCE_TYPE") ?: ""

        // Setup Toolbar
        val toolbar = findViewById<Toolbar>(R.id.pdfToolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.title = documentTitle
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finishWithTransitionAd() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishWithTransitionAd()
            }
        })

        pdfView = findViewById(R.id.pdfView)
        imageView = findViewById(R.id.pdfImageView)
        docWebView = findViewById(R.id.docWebView)
        loadingContainer = findViewById(R.id.loadingContainer)
        tvLoadingText = findViewById(R.id.tvLoadingText)
        viewerErrorContainer = findViewById(R.id.viewerErrorContainer)
        tvViewerError = findViewById(R.id.tvViewerError)
        btnViewerRetry = findViewById(R.id.btnViewerRetry)

        setupDocWebView()

        btnViewerRetry.setOnClickListener {
            isDocumentLoadStarted = false
            startLoadingDocument()
        }

        setupToolbarDownloadButton()

        // Setup Bottom Anchored Adaptive Banner Ad & Preload Exit Interstitial / Rewarded Ads (skipped in admin ad-free mode)
        pdfBannerContainer = findViewById(R.id.pdfBannerContainer)
        if (AdManager.isAdminAdFree(this)) {
            pdfBannerContainer.visibility = View.GONE
        } else {
            pdfBannerContainer.post {
                if (!isFinishing && !isDestroyed && !AdManager.isAdminAdFree(this) && pdfBannerAdView == null) {
                    pdfBannerAdView = AdManager.loadAdaptiveBanner(
                        activity = this,
                        container = pdfBannerContainer,
                        adUnitId = AdConfig.getPdfBannerUnitId(this),
                        label = "PdfViewer"
                    )
                }
            }
            AdManager.preloadAllFullscreenFormats(this)
        }

        startLoadingDocument()
    }

    private fun setupToolbarDownloadButton() {
        val btnToolbarDownloadAction = findViewById<LinearLayout>(R.id.btnToolbarDownloadAction)
        val pbToolbarDownload = findViewById<ProgressBar>(R.id.pbToolbarDownload)
        val ivToolbarDownloadIcon = findViewById<ImageView>(R.id.ivToolbarDownloadIcon)
        val tvToolbarDownloadText = findViewById<TextView>(R.id.tvToolbarDownloadText)

        val isNotesOrPracticals = ExternalDownloadHelper.isEligibleForExternalDownload(resourceType)

        if (isNotesOrPracticals) {
            // Notes & Practical Files: Download directly to phone storage in the original format
            btnToolbarDownloadAction.visibility = View.VISIBLE
            tvToolbarDownloadText.text = "📥 Download"
            ivToolbarDownloadIcon.visibility = View.VISIBLE
            pbToolbarDownload.visibility = View.GONE

            btnToolbarDownloadAction.setOnClickListener {
                AdManager.runWithDownloadUnlock(
                    activity = this,
                    allowReadOnlineOption = false
                ) {
                    ExternalDownloadHelper.downloadToPhoneStorage(
                        context = this,
                        rawUrl = rawDocumentUrl,
                        title = documentTitle,
                        resourceType = resourceType
                    )
                }
            }
        } else if (rawDocumentUrl.isNotBlank()) {
            // Other Sections (PYQs, Syllabus, Assignments, Sessional, Project): Save in-app only
            btnToolbarDownloadAction.visibility = View.VISIBLE
            val isAlreadySaved = InAppPdfManager.isDownloaded(this, rawDocumentUrl)
            if (isAlreadySaved) {
                tvToolbarDownloadText.text = "Saved In-App"
                tvToolbarDownloadText.setTextColor(Color.parseColor("#16A34A"))
                ivToolbarDownloadIcon.setColorFilter(Color.parseColor("#16A34A"))
                ivToolbarDownloadIcon.visibility = View.VISIBLE
                pbToolbarDownload.visibility = View.GONE
                btnToolbarDownloadAction.setOnClickListener {
                    Toast.makeText(this, "✅ Already downloaded inside app!", Toast.LENGTH_SHORT).show()
                }
            } else {
                tvToolbarDownloadText.text = "📥 Download"
                tvToolbarDownloadText.setTextColor(ContextCompat.getColor(this, R.color.primary))
                ivToolbarDownloadIcon.setColorFilter(ContextCompat.getColor(this, R.color.primary))
                btnToolbarDownloadAction.setOnClickListener {
                    if (InAppPdfManager.isDownloaded(this, rawDocumentUrl)) {
                        Toast.makeText(this, "✅ Already downloaded inside app!", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }

                    AdManager.runWithDownloadUnlock(
                        activity = this,
                        allowReadOnlineOption = false
                    ) {
                        pbToolbarDownload.visibility = View.VISIBLE
                        ivToolbarDownloadIcon.visibility = View.GONE
                        tvToolbarDownloadText.text = "Saving..."
                        btnToolbarDownloadAction.isEnabled = false

                        InAppPdfManager.downloadPdfInApp(
                            context = this,
                            rawUrl = rawDocumentUrl,
                            onStart = {},
                            onSuccess = { _ ->
                                runOnUiThread {
                                    pbToolbarDownload.visibility = View.GONE
                                    ivToolbarDownloadIcon.visibility = View.VISIBLE
                                    ivToolbarDownloadIcon.setColorFilter(Color.parseColor("#16A34A"))
                                    tvToolbarDownloadText.text = "Saved In-App"
                                    tvToolbarDownloadText.setTextColor(Color.parseColor("#16A34A"))
                                    btnToolbarDownloadAction.isEnabled = true
                                    Toast.makeText(
                                        this,
                                        "🎉 Downloaded inside app! You can read this offline anytime.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            onError = { err ->
                                runOnUiThread {
                                    pbToolbarDownload.visibility = View.GONE
                                    ivToolbarDownloadIcon.visibility = View.VISIBLE
                                    tvToolbarDownloadText.text = "📥 Download"
                                    btnToolbarDownloadAction.isEnabled = true
                                    Toast.makeText(this, "Download failed: $err", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
        } else {
            btnToolbarDownloadAction.visibility = View.GONE
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupDocWebView() {
        docWebView.setBackgroundColor(Color.parseColor("#0F172A"))
        docWebView.isLongClickable = false
        docWebView.setOnLongClickListener { true }

        docWebView.settings.apply {
            javaScriptEnabled = false
            domStorageEnabled = false
            allowFileAccess = true
            allowContentAccess = false
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            setSupportMultipleWindows(false)
        }

        // Prevent WebView from triggering downloads outside the app's permission rules
        docWebView.setDownloadListener { _, _, _, _, _ ->
            Toast.makeText(
                this,
                "Please use the app's Download button.",
                Toast.LENGTH_SHORT
            ).show()
        }

        docWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (!isOnlinePreviewMode) {
                    // Local rendered documents never navigate externally
                    return true
                }
                val url = request?.url?.toString()?.lowercase().orEmpty()
                val allowed = url.startsWith("https://docs.google.com/") ||
                    url.startsWith("https://drive.google.com/") ||
                    url.contains("googleusercontent.com")
                // Block pop-outs to Drive app or external browsers
                return !allowed
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (viewerErrorContainer.visibility != View.VISIBLE) {
                    loadingContainer.visibility = View.GONE
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true && isOnlinePreviewMode) {
                    showError("Could not load preview. Please check your internet connection and retry.")
                }
            }
        }
    }

    private fun startLoadingDocument() {
        if (isDocumentLoadStarted) return
        isDocumentLoadStarted = true

        viewerErrorContainer.visibility = View.GONE
        pdfView.visibility = View.GONE
        imageView.visibility = View.GONE
        docWebView.visibility = View.GONE
        loadingContainer.visibility = View.VISIBLE

        if (rawDocumentUrl.isBlank()) {
            showError("No document URL provided.")
            return
        }

        if (DocumentFormatHelper.isImageUrl(rawDocumentUrl)) {
            loadAsImage()
        } else {
            checkCacheAndLoad()
        }
    }

    private fun loadAsImage() {
        tvLoadingText.text = "Loading image..."
        imageView.visibility = View.VISIBLE

        val driveId = DocumentFormatHelper.extractGoogleDriveFileId(rawDocumentUrl)
        val directImageUrl = if (driveId != null) {
            "https://drive.google.com/thumbnail?id=$driveId&sz=w2000"
        } else {
            rawDocumentUrl.trim()
        }

        com.bumptech.glide.Glide.with(this)
            .load(directImageUrl)
            .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                override fun onLoadFailed(
                    e: com.bumptech.glide.load.engine.GlideException?,
                    model: Any?,
                    target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>,
                    isFirstResource: Boolean
                ): Boolean {
                    runOnUiThread {
                        if (directImageUrl != rawDocumentUrl.trim()) {
                            com.bumptech.glide.Glide.with(this@PdfViewerActivity)
                                .load(rawDocumentUrl.trim())
                                .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                                    override fun onLoadFailed(
                                        e2: com.bumptech.glide.load.engine.GlideException?,
                                        model2: Any?,
                                        target2: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>,
                                        isFirstResource2: Boolean
                                    ): Boolean {
                                        runOnUiThread { showError("Failed to load image.") }
                                        return false
                                    }

                                    override fun onResourceReady(
                                        resource2: android.graphics.drawable.Drawable,
                                        model2: Any,
                                        target2: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
                                        dataSource2: com.bumptech.glide.load.DataSource,
                                        isFirstResource2: Boolean
                                    ): Boolean {
                                        runOnUiThread { loadingContainer.visibility = View.GONE }
                                        return false
                                    }
                                })
                                .into(imageView)
                        } else {
                            showError("Failed to load image.")
                        }
                    }
                    return false
                }

                override fun onResourceReady(
                    resource: android.graphics.drawable.Drawable,
                    model: Any,
                    target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
                    dataSource: com.bumptech.glide.load.DataSource,
                    isFirstResource: Boolean
                ): Boolean {
                    runOnUiThread { loadingContainer.visibility = View.GONE }
                    return false
                }
            })
            .into(imageView)
    }

    private fun checkCacheAndLoad() {
        val hash = InAppPdfManager.md5(rawDocumentUrl)
        val savedFile = InAppPdfManager.getSavedFile(this, rawDocumentUrl)
        if (savedFile.exists() && savedFile.length() > 0L) {
            inspectAndRender(savedFile, serverFileName = null, contentType = null)
            return
        }

        val cacheFile = File(cacheDir, "doc_$hash.cache")
        val metaFile = File(cacheDir, "doc_$hash.meta")
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            val (cachedName, cachedMime) = readCacheMeta(metaFile)
            inspectAndRender(cacheFile, serverFileName = cachedName, contentType = cachedMime)
            return
        }

        loadAsNetworkFile(cacheFile, metaFile)
    }

    private fun loadAsNetworkFile(targetFile: File, metaFile: File) {
        tvLoadingText.text = "Loading document..."
        val candidates = DocumentFormatHelper.getDownloadCandidateUrls(rawDocumentUrl)
        if (candidates.isEmpty()) {
            showError("Invalid document URL.")
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            var lastError = "Failed to load document."
            for (candidateUrl in candidates) {
                val tempFile = File(cacheDir, "temp_${System.currentTimeMillis()}.tmp")
                try {
                    val request = Request.Builder()
                        .url(candidateUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
                        .build()

                    com.mca.csdepartment.network.HttpClient.instance.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            lastError = "Server error (${response.code})"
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
                            lastError = "Empty document received."
                            return@use
                        }

                        val headerSlice = ByteArray(minOf(tempFile.length().toInt(), 512))
                        tempFile.inputStream().use { it.read(headerSlice) }
                        if (DocumentFormatHelper.isDriveHtmlInterstitial(headerSlice, contentType, rawDocumentUrl, serverFileName)) {
                            tempFile.delete()
                            lastError = "Could not download direct file from Google Drive."
                            return@use
                        }

                        if (targetFile.exists()) targetFile.delete()
                        if (!tempFile.renameTo(targetFile)) {
                            tempFile.copyTo(targetFile, overwrite = true)
                            tempFile.delete()
                        }
                        writeCacheMeta(metaFile, serverFileName, contentType)

                        withContext(Dispatchers.Main) {
                            inspectAndRender(targetFile, serverFileName, contentType)
                        }
                        return@launch
                    }
                } catch (e: Exception) {
                    if (tempFile.exists()) tempFile.delete()
                    lastError = "Connection error: ${e.message ?: "Unknown error"}"
                }
            }

            // Fallback: if direct download candidates failed on Google Docs/Drive, try PDF export or WebView preview
            withContext(Dispatchers.Main) {
                tryGoogleExportOrWebPreview(lastError)
            }
        }
    }

    private fun inspectAndRender(file: File, serverFileName: String?, contentType: String?) {
        val format = DocumentFormatHelper.inspectLocalFile(
            file = file,
            rawUrl = rawDocumentUrl,
            serverFileName = serverFileName,
            contentType = contentType
        )

        when (format.category) {
            DocumentFormatHelper.FileCategory.PDF -> renderPdf(file)
            DocumentFormatHelper.FileCategory.IMAGE -> renderImageFile(file)
            DocumentFormatHelper.FileCategory.DOCX,
            DocumentFormatHelper.FileCategory.XLSX,
            DocumentFormatHelper.FileCategory.PPTX,
            DocumentFormatHelper.FileCategory.CSV,
            DocumentFormatHelper.FileCategory.RTF,
            DocumentFormatHelper.FileCategory.TEXT_CODE,
            DocumentFormatHelper.FileCategory.HTML -> renderOfficeOrTextFile(file, format)
            DocumentFormatHelper.FileCategory.LEGACY_OFFICE,
            DocumentFormatHelper.FileCategory.OTHER -> tryGoogleExportOrWebPreview(
                "This file format (${format.extension.ifEmpty { "unknown" }}) requires an internet connection to preview."
            )
        }
    }

    private fun renderOfficeOrTextFile(file: File, format: DocumentFormatHelper.FileFormatInfo) {
        tvLoadingText.text = "Opening ${format.displayLabel}..."
        loadingContainer.visibility = View.VISIBLE
        pdfView.visibility = View.GONE
        imageView.visibility = View.GONE
        viewerErrorContainer.visibility = View.GONE

        val mediaDir = File(cacheDir, "office_media_${InAppPdfManager.md5(rawDocumentUrl)}")

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val rendered = OfficeDocumentRenderer.renderToHtml(file, format, mediaDir)
                withContext(Dispatchers.Main) {
                    isOnlinePreviewMode = false
                    docWebView.settings.javaScriptEnabled = false
                    docWebView.visibility = View.VISIBLE
                    docWebView.loadDataWithBaseURL(
                        rendered.baseUrl,
                        rendered.html,
                        "text/html",
                        "UTF-8",
                        null
                    )
                    loadingContainer.visibility = View.GONE
                }
            } catch (e: Exception) {
                android.util.Log.e("PdfViewerActivity", "Local render error: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    tryGoogleExportOrWebPreview("Could not render ${format.displayLabel}: ${e.message}")
                }
            }
        }
    }

    private fun tryGoogleExportOrWebPreview(fallbackError: String) {
        val pdfExportUrl = DocumentFormatHelper.getGooglePdfExportUrl(rawDocumentUrl)
        if (pdfExportUrl != null) {
            val previewPdfCache = File(cacheDir, "preview_pdf_${InAppPdfManager.md5(rawDocumentUrl)}.pdf")
            if (previewPdfCache.exists() && previewPdfCache.length() > 0L) {
                renderPdf(previewPdfCache)
                return
            }

            tvLoadingText.text = "Preparing document preview..."
            loadingContainer.visibility = View.VISIBLE

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val request = Request.Builder()
                        .url(pdfExportUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
                        .build()

                    com.mca.csdepartment.network.HttpClient.instance.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body
                            if (body != null) {
                                val temp = File(cacheDir, "temp_pdf_${System.currentTimeMillis()}.tmp")
                                body.byteStream().use { input ->
                                    FileOutputStream(temp).use { output ->
                                        input.copyTo(output)
                                    }
                                }
                                val head = ByteArray(4)
                                temp.inputStream().use { it.read(head) }
                                if (head.size == 4 && String(head) == "%PDF") {
                                    if (previewPdfCache.exists()) previewPdfCache.delete()
                                    temp.renameTo(previewPdfCache)
                                    withContext(Dispatchers.Main) {
                                        renderPdf(previewPdfCache)
                                    }
                                    return@launch
                                } else {
                                    temp.delete()
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                }

                withContext(Dispatchers.Main) {
                    loadOnlineWebPreview(fallbackError)
                }
            }
        } else {
            loadOnlineWebPreview(fallbackError)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun loadOnlineWebPreview(fallbackError: String) {
        val lowerUrl = rawDocumentUrl.trim().lowercase()
        if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) {
            showError(fallbackError)
            return
        }

        val previewUrl = DocumentFormatHelper.getWebPreviewUrl(rawDocumentUrl)
        isOnlinePreviewMode = true
        tvLoadingText.text = "Loading online preview..."
        loadingContainer.visibility = View.VISIBLE
        pdfView.visibility = View.GONE
        imageView.visibility = View.GONE
        viewerErrorContainer.visibility = View.GONE
        docWebView.settings.javaScriptEnabled = true
        docWebView.visibility = View.VISIBLE
        docWebView.loadUrl(previewUrl)
    }

    private fun renderImageFile(file: File) {
        loadingContainer.visibility = View.GONE
        pdfView.visibility = View.GONE
        docWebView.visibility = View.GONE
        viewerErrorContainer.visibility = View.GONE
        imageView.visibility = View.VISIBLE

        com.bumptech.glide.Glide.with(this)
            .load(file)
            .into(imageView)
    }

    private fun renderPdf(file: File) {
        loadingContainer.visibility = View.GONE
        imageView.visibility = View.GONE
        docWebView.visibility = View.GONE
        viewerErrorContainer.visibility = View.GONE
        pdfView.visibility = View.VISIBLE

        pdfView.fromFile(file)
            .enableSwipe(true)
            .swipeHorizontal(false)
            .enableDoubletap(true)
            .defaultPage(0)
            .enableAnnotationRendering(true)
            .password(null)
            .scrollHandle(DefaultScrollHandle(this))
            .enableAntialiasing(true)
            .spacing(10)
            .autoSpacing(true)
            .pageFitPolicy(com.github.barteksc.pdfviewer.util.FitPolicy.WIDTH)
            .pageSnap(true)
            .pageFling(true)
            .nightMode(false)
            .onError { err ->
                android.util.Log.e("PdfViewerActivity", "PDFView error: ${err.message}", err)
                runOnUiThread {
                    tryGoogleExportOrWebPreview("Unable to display this document natively.")
                }
            }
            .onPageError { page, err ->
                android.util.Log.e("PdfViewerActivity", "PDF page $page error: ${err.message}", err)
            }
            .load()
    }

    private fun showError(message: String) {
        loadingContainer.visibility = View.GONE
        pdfView.visibility = View.GONE
        imageView.visibility = View.GONE
        docWebView.visibility = View.GONE
        viewerErrorContainer.visibility = View.VISIBLE
        tvViewerError.text = message
    }

    private fun writeCacheMeta(metaFile: File, serverFileName: String?, contentType: String?) {
        try {
            val content = "${serverFileName.orEmpty()}\n${contentType.orEmpty()}"
            metaFile.writeText(content)
        } catch (_: Exception) {
        }
    }

    private fun readCacheMeta(metaFile: File): Pair<String?, String?> {
        if (!metaFile.exists()) return Pair(null, null)
        return try {
            val lines = metaFile.readLines()
            val name = lines.getOrNull(0)?.takeIf { it.isNotBlank() }
            val mime = lines.getOrNull(1)?.takeIf { it.isNotBlank() }
            Pair(name, mime)
        } catch (_: Exception) {
            Pair(null, null)
        }
    }

    private fun finishWithTransitionAd() {
        AdManager.showInterstitialIfReady(this) {
            if (!isFinishing && !isDestroyed) {
                finish()
            }
        }
    }

    override fun onDestroy() {
        if (::docWebView.isInitialized) {
            docWebView.stopLoading()
            docWebView.destroy()
        }
        pdfBannerAdView?.destroy()
        pdfBannerAdView = null
        super.onDestroy()
    }

    override fun onPause() {
        pdfBannerAdView?.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (AdManager.isAdminAdFree(this)) {
            pdfBannerAdView?.destroy()
            pdfBannerAdView = null
            if (::pdfBannerContainer.isInitialized) {
                pdfBannerContainer.removeAllViews()
                pdfBannerContainer.visibility = View.GONE
            }
        } else {
            pdfBannerAdView?.resume()
        }
    }
}
