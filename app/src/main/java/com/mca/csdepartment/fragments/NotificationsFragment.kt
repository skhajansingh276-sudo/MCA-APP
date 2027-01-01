package com.mca.csdepartment.fragments

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mca.csdepartment.MainActivity
import com.mca.csdepartment.R
import com.mca.csdepartment.adapters.NotificationsAdapter
import com.mca.csdepartment.models.NotificationItem
import com.mca.csdepartment.network.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray

class NotificationsFragment : Fragment() {

    private val notificationList = ArrayList<NotificationItem>()
    private lateinit var adapter: NotificationsAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_notifications, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val btnBack = view.findViewById<ImageButton>(R.id.btnBack)
        val recyclerView = view.findViewById<RecyclerView>(R.id.recyclerViewNotifications)
        val progressBar = view.findViewById<ProgressBar>(R.id.progressBar)
        val emptyPlaceholder = view.findViewById<LinearLayout>(R.id.emptyPlaceholder)

        btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
            // Toggle container layout back to pager in MainActivity
            (activity as? MainActivity)?.let { main ->
                if (main.supportFragmentManager.backStackEntryCount == 1) {
                    main.findViewById<View>(R.id.sub_fragment_container)?.visibility = View.GONE
                    main.findViewById<View>(R.id.view_pager)?.visibility = View.VISIBLE
                    main.findViewById<View>(R.id.bottom_nav)?.visibility = View.VISIBLE
                }
            }
        }

        recyclerView.layoutManager = LinearLayoutManager(context)
        adapter = NotificationsAdapter(notificationList) { item ->
            val courseId = item.courseId
            val semester = item.semester
            if (!courseId.isNullOrEmpty() && semester != null && semester > 0) {
                (activity as? MainActivity)?.handleNotificationDeepLink(
                    courseId = courseId,
                    semester = semester,
                    resourceType = item.resourceType,
                    subjectKey = item.subjectKey
                )
            }
        }
        recyclerView.adapter = adapter

        fetchNotifications(progressBar, emptyPlaceholder, recyclerView)
    }

    private fun fetchNotifications(progressBar: ProgressBar, emptyPlaceholder: LinearLayout, recyclerView: RecyclerView) {
        CoroutineScope(Dispatchers.IO).launch {
            var jsonString: String? = null

            // 1. Try to fetch from raw server
            try {
                val client = HttpClient.instance
                val request = Request.Builder()
                    .url("${HttpClient.NOTIFICATIONS_JSON_URL}?nocache=${System.currentTimeMillis()}")
                    .build()
                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val data = response.body?.string()
                    if (!data.isNullOrEmpty()) {
                        jsonString = data
                        // Cache locally
                        context?.getSharedPreferences("mca_app_prefs", Context.MODE_PRIVATE)
                            ?.edit()
                            ?.putString("cached_notifications_json", jsonString)
                            ?.apply()
                    }
                }
            } catch (e: Exception) {
                Log.e("Notifications", "Failed to fetch remote notifications: ${e.message}")
            }

            // 2. Load from cache fallback
            if (jsonString == null) {
                jsonString = context?.getSharedPreferences("mca_app_prefs", Context.MODE_PRIVATE)
                    ?.getString("cached_notifications_json", null)
            }

            // 3. Parse and display
            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext
                progressBar.visibility = View.GONE

                if (!jsonString.isNullOrEmpty()) {
                    try {
                        val jsonArray = JSONArray(jsonString)
                        notificationList.clear()

                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.getJSONObject(i)
                            val item = NotificationItem(
                                id = obj.optString("id", ""),
                                message = obj.optString("message", ""),
                                date = obj.optString("date", ""),
                                courseId = if (obj.has("courseId")) obj.getString("courseId") else null,
                                semester = if (obj.has("semester")) obj.getInt("semester") else null,
                                resourceType = if (obj.has("resourceType")) obj.getString("resourceType") else null,
                                subjectKey = if (obj.has("subjectKey")) obj.getString("subjectKey") else null
                            )
                            notificationList.add(item)
                        }

                        // Mark latest read in SharedPreferences
                        if (notificationList.isNotEmpty()) {
                            val latestId = notificationList[0].id
                            context?.getSharedPreferences("mca_app_prefs", Context.MODE_PRIVATE)
                                ?.edit()
                                ?.putString("last_read_notification_id", latestId)
                                ?.apply()
                        }

                        adapter.notifyDataSetChanged()

                        if (notificationList.isEmpty()) {
                            emptyPlaceholder.visibility = View.VISIBLE
                            recyclerView.visibility = View.GONE
                        } else {
                            emptyPlaceholder.visibility = View.GONE
                            recyclerView.visibility = View.VISIBLE
                        }
                    } catch (e: Exception) {
                        Log.e("Notifications", "Parse error: ${e.message}")
                        emptyPlaceholder.visibility = View.VISIBLE
                        recyclerView.visibility = View.GONE
                    }
                } else {
                    emptyPlaceholder.visibility = View.VISIBLE
                    recyclerView.visibility = View.GONE
                }
            }
        }
    }
}
