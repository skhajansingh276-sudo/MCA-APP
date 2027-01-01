package com.mca.csdepartment.fragments

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.mca.csdepartment.MainActivity
import com.mca.csdepartment.R
import com.mca.csdepartment.adapters.CarouselAdapter
import com.mca.csdepartment.adapters.MduNewsAdapter
import com.mca.csdepartment.ads.AdManager
import com.mca.csdepartment.ads.NativeAdHelper
import com.mca.csdepartment.databinding.FragmentHomeBinding
import com.mca.csdepartment.models.NotificationItem
import com.mca.csdepartment.network.HttpClient
import java.util.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val handler = Handler(Looper.getMainLooper())
    private var timer: Timer? = null
    private var homeNativeAd: NativeAd? = null

    // News/Updates Flow Variables
    private val newsList = mutableListOf<NotificationItem>()
    private var newsAdapter: MduNewsAdapter? = null
    private val newsHandler = Handler(Looper.getMainLooper())
    private var newsAutoScrollRunnable: Runnable? = null
    private var isUserTouchingNews = false
    private var latestNoticeItem: NotificationItem? = null

    private val carouselImages = listOf(
        "https://mdu.ac.in/UpFiles/UpImageFiles/2025/Aug/5_08-21-2025_13-59-52_MDU%20RANKING.jpg",
        "https://mdu.ac.in/UpFiles/UpImageFiles/2026/Feb/5_02-04-2026_10-55-03_Student%20Portal%20Service%20Banner.jpg",
        "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Jan/Cultural%20Activities.jpg",
        "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Jan/Student%20Activity%20Centre.jpg",
        "https://mdu.ac.in/UpFiles/UpImageFiles/2023/Apr/5_04-11-2023_13-25-03_library%20wallpaper.jpg",
        "https://mdu.ac.in/UpFiles/UpImageFiles/2018/Oct/COE%20Building%20final.jpg",
        "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Jan/MD%20University%20Secretariat.JPG"
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ── 1. Setup Moving Marquee Ticker (Right to Left Scrolling) ──
        binding.tvMovingTickerText.isSelected = true
        binding.cardMovingTicker.setOnClickListener {
            latestNoticeItem?.let { item ->
                if (!item.courseId.isNullOrEmpty() && item.semester != null && item.semester > 0) {
                    (activity as? MainActivity)?.handleNotificationDeepLink(
                        courseId = item.courseId,
                        semester = item.semester,
                        resourceType = item.resourceType,
                        subjectKey = item.subjectKey
                    )
                    return@setOnClickListener
                }
            }
            (activity as? MainActivity)?.navigateToFragment(NotificationsFragment())
        }

        // ── 2. Setup Contribute / Upload Material Card ──
        binding.cardContributeMaterial.setOnClickListener {
            (activity as? MainActivity)?.showContributeDialog()
        }

        // ── 3. Setup Carousel ──
        val adapter = CarouselAdapter(carouselImages)
        binding.viewPagerCarousel.adapter = adapter
        
        binding.viewPagerCarousel.overScrollMode = View.OVER_SCROLL_NEVER
        val child = binding.viewPagerCarousel.getChildAt(0)
        if (child is RecyclerView) {
            child.overScrollMode = View.OVER_SCROLL_NEVER
            child.isHorizontalScrollBarEnabled = false
        }

        // Setup Manual Navigation Buttons
        binding.btnPrev.setOnClickListener {
            val currentItem = binding.viewPagerCarousel.currentItem
            val prevItem = if (currentItem == 0) carouselImages.size - 1 else currentItem - 1
            binding.viewPagerCarousel.setCurrentItem(prevItem, true)
            resetAutoSwipe()
        }

        binding.btnNext.setOnClickListener {
            val currentItem = binding.viewPagerCarousel.currentItem
            val nextItem = (currentItem + 1) % carouselImages.size
            binding.viewPagerCarousel.setCurrentItem(nextItem, true)
            resetAutoSwipe()
        }

        // Start Auto-Swipe (3 seconds)
        startAutoSwipe()

        // Animate content cards
        val fadeIn = AnimationUtils.loadAnimation(requireContext(), R.anim.fade_in_up)
        binding.cardAbout.startAnimation(fadeIn)

        // ── 4. Quick Access Semesters Click Listeners ──
        val navigateToSemester = { courseId: String, semester: Int ->
            (activity as? MainActivity)?.navigateToFragment(
                SemesterDetailFragment.newInstance(courseId, semester)
            )
        }

        binding.btnQuickMca1.setOnClickListener { navigateToSemester("mca", 1) }
        binding.btnQuickMca2.setOnClickListener { navigateToSemester("mca", 2) }
        binding.btnQuickMca3.setOnClickListener { navigateToSemester("mca", 3) }
        binding.btnQuickMca4.setOnClickListener { navigateToSemester("mca", 4) }

        binding.btnQuickMsc1.setOnClickListener { navigateToSemester("msc", 1) }
        binding.btnQuickMsc2.setOnClickListener { navigateToSemester("msc", 2) }
        binding.btnQuickMsc3.setOnClickListener { navigateToSemester("msc", 3) }
        binding.btnQuickMsc4.setOnClickListener { navigateToSemester("msc", 4) }

        // ── 5. Offered Programs Cards Click Listeners ──
        val navigateToCourse = { courseId: String ->
            (activity as? MainActivity)?.navigateToFragment(
                MscCsDetailsFragment.newInstance(courseId)
            )
        }
        binding.cardHomeMca.setOnClickListener { navigateToCourse("mca") }
        binding.cardHomeMsc.setOnClickListener { navigateToCourse("msc") }

        // Notification Bell Click Listener
        binding.btnNotificationBell.setOnClickListener {
            binding.notificationBadgeDot.visibility = View.GONE
            (activity as? MainActivity)?.navigateToFragment(
                NotificationsFragment()
            )
        }

        // "View all ➔" News Link Click Listener
        binding.btnViewAllNews.setOnClickListener {
            binding.notificationBadgeDot.visibility = View.GONE
            (activity as? MainActivity)?.navigateToFragment(
                NotificationsFragment()
            )
        }

        // Setup News/Updates Auto-Flowing RecyclerView
        setupNewsRecyclerView()

        // Fetch & Display News & Ticker
        loadAndDisplayHomeNews()

        // Load inline Native Ad
        loadHomeNativeAd()
    }

    private fun loadHomeNativeAd() {
        val ctx = context ?: return
        if (AdManager.isAdminAdFree(ctx)) {
            clearNativeAd()
            return
        }
        AdManager.loadNativeAd(
            context = ctx,
            onLoaded = { nativeAd ->
                if (!isAdded || _binding == null || AdManager.isAdminAdFree(requireContext())) {
                    nativeAd.destroy()
                    return@loadNativeAd
                }
                homeNativeAd?.destroy()
                homeNativeAd = nativeAd

                val container = binding.homeNativeAdContainer
                val adCard = layoutInflater.inflate(R.layout.item_native_ad_card, container, false)
                val adView = adCard.findViewById<NativeAdView>(R.id.nativeAdView)
                NativeAdHelper.bindNativeAd(adView, nativeAd)

                container.removeAllViews()
                container.addView(adCard)
                container.visibility = View.VISIBLE
            }
        )
    }

    fun clearNativeAd() {
        homeNativeAd?.destroy()
        homeNativeAd = null
        _binding?.homeNativeAdContainer?.let { container ->
            container.removeAllViews()
            container.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        val ctx = context ?: return
        if (AdManager.isAdminAdFree(ctx)) {
            clearNativeAd()
        }
    }

    private fun setupNewsRecyclerView() {
        val layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false)
        binding.rvMduNews.layoutManager = layoutManager

        newsAdapter = MduNewsAdapter(newsList) { item ->
            val courseId = item.courseId
            val semester = item.semester
            if (!courseId.isNullOrEmpty() && semester != null && semester > 0) {
                (activity as? MainActivity)?.handleNotificationDeepLink(
                    courseId = courseId,
                    semester = semester,
                    resourceType = item.resourceType,
                    subjectKey = item.subjectKey
                )
            } else {
                (activity as? MainActivity)?.navigateToFragment(
                    NotificationsFragment()
                )
            }
        }
        binding.rvMduNews.adapter = newsAdapter

        // Custom touch listener: disallows parent scroll intercept and pauses auto-scroll on manual drag
        binding.rvMduNews.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    isUserTouchingNews = true
                    stopNewsAutoScroll()
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.parent.requestDisallowInterceptTouchEvent(false)
                    newsHandler.removeCallbacksAndMessages(null)
                    newsHandler.postDelayed({
                        isUserTouchingNews = false
                        startNewsAutoScroll()
                    }, 4000)
                }
            }
            false
        }

        // Scroll listener to pause/resume auto-scroll when user manually flings/scrolls
        binding.rvMduNews.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING || newState == RecyclerView.SCROLL_STATE_SETTLING) {
                    isUserTouchingNews = true
                    stopNewsAutoScroll()
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE && isUserTouchingNews) {
                    newsHandler.removeCallbacksAndMessages(null)
                    newsHandler.postDelayed({
                        isUserTouchingNews = false
                        startNewsAutoScroll()
                    }, 4000)
                }
            }
        })
    }

    private fun startNewsAutoScroll() {
        stopNewsAutoScroll()
        if (newsList.size <= 1) return

        newsAutoScrollRunnable = object : Runnable {
            override fun run() {
                if (_binding != null && !isUserTouchingNews && newsList.isNotEmpty()) {
                    if (binding.rvMduNews.canScrollVertically(1)) {
                        // Gently scroll down
                        binding.rvMduNews.scrollBy(0, 2)
                        newsHandler.postDelayed(this, 35)
                    } else {
                        // Reached bottom: pause 2.5s and smoothly scroll back to top!
                        newsHandler.postDelayed({
                            if (_binding != null && !isUserTouchingNews) {
                                binding.rvMduNews.smoothScrollToPosition(0)
                                newsHandler.postDelayed({
                                    if (_binding != null && !isUserTouchingNews) {
                                        startNewsAutoScroll()
                                    }
                                }, 2000)
                            }
                        }, 2500)
                    }
                }
            }
        }
        newsHandler.postDelayed(newsAutoScrollRunnable!!, 1500)
    }

    private fun stopNewsAutoScroll() {
        newsAutoScrollRunnable?.let { newsHandler.removeCallbacks(it) }
        newsAutoScrollRunnable = null
    }

    private fun startAutoSwipe() {
        timer = Timer()
        timer?.schedule(object : TimerTask() {
            override fun run() {
                handler.post {
                    if (_binding != null) {
                        val currentItem = binding.viewPagerCarousel.currentItem
                        val nextItem = (currentItem + 1) % carouselImages.size
                        binding.viewPagerCarousel.setCurrentItem(nextItem, true)
                    }
                }
            }
        }, 3000, 3000)
    }

    private fun resetAutoSwipe() {
        timer?.cancel()
        startAutoSwipe()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        timer?.cancel()
        stopNewsAutoScroll()
        homeNativeAd?.destroy()
        homeNativeAd = null
        _binding = null
    }

    // ── News/Updates & Marquee Ticker Loading ──
    private fun loadAndDisplayHomeNews() {
        val prefs = context?.getSharedPreferences("mca_app_prefs", Context.MODE_PRIVATE)
        val cachedJson = prefs?.getString("cached_notifications_json", null)
        
        if (!cachedJson.isNullOrEmpty()) {
            parseAndRenderNews(cachedJson)
        } else {
            binding.layoutNewsLoading.visibility = View.VISIBLE
        }

        // Fetch latest from network
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = HttpClient.instance
                val request = Request.Builder()
                    .url("${HttpClient.NOTIFICATIONS_JSON_URL}?nocache=${System.currentTimeMillis()}")
                    .build()
                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val data = response.body?.string()
                    if (!data.isNullOrEmpty()) {
                        prefs?.edit()?.putString("cached_notifications_json", data)?.apply()

                        withContext(Dispatchers.Main) {
                            if (isAdded && _binding != null) {
                                parseAndRenderNews(data)

                                // Check unread status for bell dot
                                val jsonArray = JSONArray(data)
                                if (jsonArray.length() > 0) {
                                    val latestId = jsonArray.getJSONObject(0).optString("id", "")
                                    val lastReadId = prefs?.getString("last_read_notification_id", "")
                                    if (latestId.isNotEmpty() && latestId != lastReadId) {
                                        binding.notificationBadgeDot.visibility = View.VISIBLE
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("HomeFragment", "Failed to fetch news: ${e.message}")
                withContext(Dispatchers.Main) {
                    if (isAdded && _binding != null) {
                        binding.layoutNewsLoading.visibility = View.GONE
                        if (newsList.isEmpty()) {
                            binding.tvEmptyNews.visibility = View.VISIBLE
                            binding.rvMduNews.visibility = View.GONE
                        }
                    }
                }
            }
        }
    }

    private fun parseAndRenderNews(jsonString: String) {
        try {
            val jsonArray = JSONArray(jsonString)
            newsList.clear()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                newsList.add(
                    NotificationItem(
                        id = obj.optString("id", ""),
                        message = obj.optString("message", ""),
                        date = obj.optString("date", ""),
                        courseId = if (obj.has("courseId")) obj.getString("courseId") else null,
                        semester = if (obj.has("semester")) obj.getInt("semester") else null,
                        resourceType = if (obj.has("resourceType")) obj.getString("resourceType") else null,
                        subjectKey = if (obj.has("subjectKey")) obj.getString("subjectKey") else null
                    )
                )
            }

            binding.layoutNewsLoading.visibility = View.GONE

            if (newsList.isEmpty()) {
                binding.tvEmptyNews.visibility = View.VISIBLE
                binding.rvMduNews.visibility = View.GONE
                stopNewsAutoScroll()
            } else {
                binding.tvEmptyNews.visibility = View.GONE
                binding.rvMduNews.visibility = View.VISIBLE
                newsAdapter?.notifyDataSetChanged()
                binding.rvMduNews.scrollToPosition(0)
                startNewsAutoScroll()

                // Update Moving Marquee Ticker with the latest news update
                val topNotice = newsList[0]
                latestNoticeItem = topNotice
                binding.tvMovingTickerText.text = topNotice.message
                binding.tvMovingTickerText.isSelected = true
            }
        } catch (e: Exception) {
            android.util.Log.e("HomeFragment", "Error rendering news: ${e.message}")
            binding.layoutNewsLoading.visibility = View.GONE
            if (newsList.isEmpty()) {
                binding.tvEmptyNews.visibility = View.VISIBLE
                binding.rvMduNews.visibility = View.GONE
            }
        }
    }
}
