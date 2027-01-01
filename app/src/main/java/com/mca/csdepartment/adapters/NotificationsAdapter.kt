package com.mca.csdepartment.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mca.csdepartment.R
import com.mca.csdepartment.models.NotificationItem

class NotificationsAdapter(
    private val list: List<NotificationItem>,
    private val onItemClicked: (NotificationItem) -> Unit
) : RecyclerView.Adapter<NotificationsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvMessage: TextView = view.findViewById(R.id.tvNotificationMessage)
        val tvTarget: TextView = view.findViewById(R.id.tvNotificationTarget)
        val tvDate: TextView = view.findViewById(R.id.tvNotificationDate)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_notification, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = list[position]
        holder.tvMessage.text = item.message
        holder.tvDate.text = item.date
        
        val targetLabel = formatTargetLabel(item.courseId, item.semester, item.resourceType, item.subjectKey)
        if (!targetLabel.isNullOrEmpty()) {
            holder.tvTarget.text = targetLabel
            holder.tvTarget.visibility = View.VISIBLE
        } else {
            holder.tvTarget.visibility = View.GONE
        }

        holder.itemView.setOnClickListener {
            onItemClicked(item)
        }
    }

    override fun getItemCount(): Int = list.size

    private fun formatTargetLabel(
        courseId: String?,
        semester: Int?,
        resourceType: String?,
        subjectKey: String?
    ): String? {
        if (courseId.isNullOrEmpty() || semester == null || semester <= 0) return null
        
        val courseName = if (courseId == "mca") "MCA" else "M.Sc. CS"
        val semName = "Sem $semester"
        
        val catName = when (resourceType) {
            "syllabus" -> "Syllabus"
            "lecture_notes" -> "Lecture Notes"
            "pyqs_bank" -> "PYQs Bank"
            "assignments" -> "Assignments"
            "practical_files" -> "Practical Files"
            "sessional_test" -> "Sessional Test"
            "project" -> "Project"
            else -> ""
        }
        
        val subName = when (subjectKey) {
            // Sem 1
            "comp_fundamental_c" -> "C Programming"
            "visual_basic" -> "Visual Basic"
            "cpp_data_structure" -> "C++ & DS"
            "computer_graphics" -> "Computer Graphics"
            "oops_java" -> "Java OOPs"
            "digital_design_arch" -> "Digital Design"
            "compiler_design" -> "Compiler Design"
            "advanced_data_structure" -> "Advanced DS"
            // Sem 2
            "operating_system" -> "Operating Systems"
            "object_technology" -> "Adv Object Tech"
            "computer_networks" -> "Computer Networks"
            "database_system" -> "Advanced DBMS"
            "cloud_computing" -> "Cloud Computing"
            // Sem 3
            "ai_computational_intelligence" -> "AI & CI"
            "computer_vision" -> "Computer Vision"
            "data_mining_analytics" -> "Data Mining & Big Data"
            "android_development" -> "Android Dev"
            "network_programming" -> "Network Programming"
            // Sem 4
            "Advance_Software_Engineering" -> "Adv Software Eng"
            "IoT_Sensor_Networks" -> "IoT & Sensors"
            "Cyber_Security_Blockchain" -> "Cyber Security & Blockchain"
            "Web_Development_Using_DotNet" -> "Web Dev (.NET)"
            "Machine_Learning_Python" -> "Machine Learning & Python"
            else -> ""
        }
        
        val parts = mutableListOf(courseName, semName)
        if (catName.isNotEmpty()) parts.add(catName)
        if (subName.isNotEmpty() && subName != "none") parts.add(subName)
        
        return parts.joinToString(" ➔ ")
    }
}
