package com.mca.csdepartment.adapters

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.mca.csdepartment.PdfViewerActivity
import com.mca.csdepartment.R
import com.mca.csdepartment.ads.AdManager
import com.mca.csdepartment.ads.NativeAdHelper
import com.mca.csdepartment.models.DocumentModel
import com.mca.csdepartment.utils.DocumentFormatHelper
import com.mca.csdepartment.utils.ExternalDownloadHelper
import com.mca.csdepartment.utils.InAppPdfManager

sealed class DocumentListItem {
    data class DocItem(val document: DocumentModel) : DocumentListItem()
    data class AdItem(val nativeAd: NativeAd) : DocumentListItem()
}

class DocumentAdapter(
    private val items: MutableList<DocumentListItem> = mutableListOf()
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_DOC = 0
        private const val VIEW_TYPE_AD = 1
    }

    class DocumentViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvTitle: TextView = itemView.findViewById(R.id.tvDocumentTitle)
        val tvStatus: TextView = itemView.findViewById(R.id.tvDocumentStatus)
        val ivIcon: ImageView = itemView.findViewById(R.id.ivDocumentIcon)
        val tvOfflineTag: TextView = itemView.findViewById(R.id.tvOfflineTag)
        val btnDownloadAction: LinearLayout = itemView.findViewById(R.id.btnDownloadAction)
        val pbDownloadAction: ProgressBar = itemView.findViewById(R.id.pbDownloadAction)
        val ivDownloadActionIcon: ImageView = itemView.findViewById(R.id.ivDownloadActionIcon)
        val tvDownloadActionText: TextView = itemView.findViewById(R.id.tvDownloadActionText)
    }

    class NativeAdViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val nativeAdView: NativeAdView = itemView.findViewById(R.id.nativeAdView)
    }

    fun setDocuments(docs: List<DocumentModel>) {
        items.clear()
        docs.forEach { items.add(DocumentListItem.DocItem(it)) }
        notifyDataSetChanged()
    }

    fun insertNativeAd(nativeAd: NativeAd, index: Int) {
        val safeIndex = index.coerceIn(0, items.size)
        items.add(safeIndex, DocumentListItem.AdItem(nativeAd))
        notifyItemInserted(safeIndex)
    }

    fun removeAllNativeAds() {
        val removed = items.removeAll { it is DocumentListItem.AdItem }
        if (removed) {
            notifyDataSetChanged()
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (items[position]) {
            is DocumentListItem.DocItem -> VIEW_TYPE_DOC
            is DocumentListItem.AdItem -> VIEW_TYPE_AD
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_AD) {
            val view = inflater.inflate(R.layout.item_native_ad_card, parent, false)
            NativeAdViewHolder(view)
        } else {
            val view = inflater.inflate(R.layout.item_document_card, parent, false)
            DocumentViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is DocumentListItem.AdItem -> {
                val adHolder = holder as NativeAdViewHolder
                NativeAdHelper.bindNativeAd(adHolder.nativeAdView, item.nativeAd)
            }
            is DocumentListItem.DocItem -> {
                bindDocument(holder as DocumentViewHolder, item.document)
            }
        }
    }

    private fun bindDocument(holder: DocumentViewHolder, doc: DocumentModel) {
        val context = holder.itemView.context
        val activity = context.findActivity()
        holder.tvTitle.text = doc.title

        val isImage = DocumentFormatHelper.isImageUrl(doc.fileUrl)
        val typeLabel = DocumentFormatHelper.getDisplayTypeLabel(doc.title, doc.fileUrl)

        // Device downloads are only permitted for Notes & Practical Files
        val isNotesOrPracticals = ExternalDownloadHelper.isEligibleForExternalDownload(doc.resourceType)

        if (isImage) {
            holder.tvStatus.text = typeLabel
            holder.ivIcon.imageTintList = null
            holder.ivIcon.setPadding(0, 0, 0, 0)

            val fileId = DocumentFormatHelper.extractGoogleDriveFileId(doc.fileUrl)
            val loadUrl = if (fileId != null) {
                "https://drive.google.com/thumbnail?id=$fileId&sz=w1000"
            } else {
                doc.fileUrl
            }

            Glide.with(context)
                .load(loadUrl)
                .placeholder(R.drawable.bg_resource_icon)
                .error(R.drawable.ic_resources)
                .centerCrop()
                .into(holder.ivIcon)
        } else {
            holder.tvStatus.text = typeLabel
            val iconPad = (10 * context.resources.displayMetrics.density).toInt()
            holder.ivIcon.setPadding(iconPad, iconPad, iconPad, iconPad)
            holder.ivIcon.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.tint_blue_fg)
            )
            val iconRes = when (typeLabel) {
                "Word Document" -> R.drawable.ic_lecture_notes
                "Spreadsheet", "Presentation" -> R.drawable.ic_assignments
                else -> R.drawable.ic_syllabus
            }
            holder.ivIcon.setImageResource(iconRes)
        }

        holder.btnDownloadAction.visibility = View.VISIBLE

        if (isNotesOrPracticals) {
            // Notes & Practical Files -> Download directly to phone storage in the original file format
            holder.tvOfflineTag.text = "Notes & Practicals"
            holder.tvOfflineTag.setTextColor(ContextCompat.getColor(context, R.color.primary))
            holder.tvDownloadActionText.text = "📥 Download"
            holder.tvDownloadActionText.setTextColor(ContextCompat.getColor(context, R.color.primary))
            holder.ivDownloadActionIcon.visibility = View.VISIBLE
            holder.ivDownloadActionIcon.setColorFilter(ContextCompat.getColor(context, R.color.primary))
            holder.pbDownloadAction.visibility = View.GONE

            holder.btnDownloadAction.setOnClickListener {
                AdManager.runWithDownloadUnlock(
                    activity = activity,
                    allowReadOnlineOption = true,
                    onReadOnline = { openDocumentViewerWithTransitionAd(context, activity, doc) }
                ) {
                    ExternalDownloadHelper.downloadToPhoneStorage(
                        context = context,
                        rawUrl = doc.fileUrl,
                        title = doc.title,
                        resourceType = doc.resourceType
                    )
                }
            }
        } else {
            // Other Sections (PYQs, Syllabus, Assignments, Sessional, Project) -> In-App storage only
            val isDownloaded = InAppPdfManager.isDownloaded(context, doc.fileUrl)
            if (isDownloaded) {
                holder.tvOfflineTag.text = "⚡ Ready Offline in App"
                holder.tvOfflineTag.setTextColor(android.graphics.Color.parseColor("#16A34A"))
                holder.tvDownloadActionText.text = "Saved In-App"
                holder.tvDownloadActionText.setTextColor(android.graphics.Color.parseColor("#16A34A"))
                holder.ivDownloadActionIcon.visibility = View.VISIBLE
                holder.ivDownloadActionIcon.setColorFilter(android.graphics.Color.parseColor("#16A34A"))
                holder.pbDownloadAction.visibility = View.GONE
            } else {
                holder.tvOfflineTag.text = if (isImage) "Tap to View Image" else "Tap to Read Online"
                holder.tvOfflineTag.setTextColor(ContextCompat.getColor(context, R.color.primary))
                holder.tvDownloadActionText.text = "📥 Download"
                holder.tvDownloadActionText.setTextColor(ContextCompat.getColor(context, R.color.primary))
                holder.ivDownloadActionIcon.visibility = View.VISIBLE
                holder.ivDownloadActionIcon.setColorFilter(ContextCompat.getColor(context, R.color.primary))
                holder.pbDownloadAction.visibility = View.GONE
            }

            holder.btnDownloadAction.setOnClickListener {
                if (InAppPdfManager.isDownloaded(context, doc.fileUrl)) {
                    Toast.makeText(context, "✅ Already downloaded inside app for offline reading!", Toast.LENGTH_SHORT).show()
                    openDocumentViewerWithTransitionAd(context, activity, doc)
                    return@setOnClickListener
                }

                AdManager.runWithDownloadUnlock(
                    activity = activity,
                    allowReadOnlineOption = true,
                    onReadOnline = { openDocumentViewerWithTransitionAd(context, activity, doc) }
                ) {
                    val mainHandler = Handler(Looper.getMainLooper())

                    InAppPdfManager.downloadPdfInApp(
                        context = context,
                        rawUrl = doc.fileUrl,
                        onStart = {
                            mainHandler.post {
                                holder.pbDownloadAction.visibility = View.VISIBLE
                                holder.ivDownloadActionIcon.visibility = View.GONE
                                holder.tvDownloadActionText.text = "Downloading..."
                                holder.btnDownloadAction.isEnabled = false
                            }
                        },
                        onSuccess = { _ ->
                            mainHandler.post {
                                holder.pbDownloadAction.visibility = View.GONE
                                holder.ivDownloadActionIcon.visibility = View.VISIBLE
                                holder.ivDownloadActionIcon.setColorFilter(android.graphics.Color.parseColor("#16A34A"))
                                holder.tvDownloadActionText.text = "Saved In-App"
                                holder.tvDownloadActionText.setTextColor(android.graphics.Color.parseColor("#16A34A"))
                                holder.tvOfflineTag.text = "⚡ Ready Offline in App"
                                holder.tvOfflineTag.setTextColor(android.graphics.Color.parseColor("#16A34A"))
                                holder.btnDownloadAction.isEnabled = true
                                Toast.makeText(context, "🎉 Downloaded inside app! You can read this offline anytime.", Toast.LENGTH_LONG).show()
                            }
                        },
                        onError = { errorMsg ->
                            mainHandler.post {
                                holder.pbDownloadAction.visibility = View.GONE
                                holder.ivDownloadActionIcon.visibility = View.VISIBLE
                                holder.tvDownloadActionText.text = "📥 Download"
                                holder.btnDownloadAction.isEnabled = true
                                Toast.makeText(context, "Download failed: $errorMsg", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }

        // Card Click opens Viewer (with policy-safe Interstitial transition if ready)
        holder.itemView.setOnClickListener {
            openDocumentViewerWithTransitionAd(context, activity, doc)
        }
    }

    private fun openDocumentViewerWithTransitionAd(
        context: Context,
        activity: Activity?,
        doc: DocumentModel
    ) {
        AdManager.showInterstitialIfReady(activity) {
            launchPdfViewer(context, doc)
        }
    }

    private fun launchPdfViewer(context: Context, doc: DocumentModel) {
        val intent = Intent(context, PdfViewerActivity::class.java).apply {
            putExtra("EXTRA_TITLE", doc.title)
            putExtra("EXTRA_URL", doc.fileUrl)
            putExtra("EXTRA_RESOURCE_TYPE", doc.resourceType)
        }
        context.startActivity(intent)
    }

    private tailrec fun Context.findActivity(): Activity? {
        return when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }
    }

    override fun getItemCount(): Int = items.size
}
