package com.mca.csdepartment.ads

import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.RatingBar
import android.widget.TextView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.mca.csdepartment.R

/**
 * Shared binder for NativeAdView layouts used in HomeFragment and DocumentAdapter.
 */
object NativeAdHelper {

    fun bindNativeAd(adView: NativeAdView, nativeAd: NativeAd) {
        val headlineView = adView.findViewById<TextView>(R.id.tvAdHeadline)
        val bodyView = adView.findViewById<TextView>(R.id.tvAdBody)
        val ctaView = adView.findViewById<Button>(R.id.btnAdCallToAction)
        val iconView = adView.findViewById<ImageView>(R.id.ivAdIcon)
        val mediaView = adView.findViewById<MediaView>(R.id.adMediaView)
        val starRatingView = adView.findViewById<RatingBar>(R.id.rbAdStars)
        val advertiserView = adView.findViewById<TextView>(R.id.tvAdAdvertiser)

        adView.headlineView = headlineView
        adView.bodyView = bodyView
        adView.callToActionView = ctaView
        adView.iconView = iconView
        adView.mediaView = mediaView
        adView.starRatingView = starRatingView
        adView.advertiserView = advertiserView

        headlineView.text = nativeAd.headline

        if (nativeAd.mediaContent != null) {
            mediaView.visibility = View.VISIBLE
            mediaView.setMediaContent(nativeAd.mediaContent!!)
        } else {
            mediaView.visibility = View.GONE
        }

        if (nativeAd.body.isNullOrBlank()) {
            bodyView.visibility = View.GONE
        } else {
            bodyView.visibility = View.VISIBLE
            bodyView.text = nativeAd.body
        }

        if (nativeAd.callToAction.isNullOrBlank()) {
            ctaView.visibility = View.INVISIBLE
        } else {
            ctaView.visibility = View.VISIBLE
            ctaView.text = nativeAd.callToAction
        }

        val icon = nativeAd.icon
        if (icon == null) {
            iconView.visibility = View.GONE
        } else {
            iconView.setImageDrawable(icon.drawable)
            iconView.visibility = View.VISIBLE
        }

        val stars = nativeAd.starRating
        if (stars == null) {
            starRatingView.visibility = View.GONE
        } else {
            starRatingView.rating = stars.toFloat()
            starRatingView.visibility = View.VISIBLE
        }

        val advertiser = nativeAd.advertiser
        if (advertiser.isNullOrBlank()) {
            advertiserView.visibility = View.GONE
        } else {
            advertiserView.text = advertiser
            advertiserView.visibility = View.VISIBLE
        }

        adView.setNativeAd(nativeAd)
    }
}
