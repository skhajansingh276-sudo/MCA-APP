package com.mca.csdepartment.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mca.csdepartment.R
import com.mca.csdepartment.models.NotificationItem

class MduNewsAdapter(
    private val list: List<NotificationItem>,
    private val onItemClicked: (NotificationItem) -> Unit
) : RecyclerView.Adapter<MduNewsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvNewsTitle)
        val tvNewBadge: TextView = view.findViewById(R.id.tvNewsNewBadge)
        val tvBranch: TextView = view.findViewById(R.id.tvNewsBranch)
        val tvDate: TextView = view.findViewById(R.id.tvNewsDate)
        val divider: View = view.findViewById(R.id.newsDivider)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_home_news_mdu, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = list[position]
        holder.tvTitle.text = item.message

        // Show "New" badge for top newest notifications
        if (position < 2) {
            holder.tvNewBadge.visibility = View.VISIBLE
        } else {
            holder.tvNewBadge.visibility = View.GONE
        }

        // Branch / Category Pill
        val branchLabel = formatBranchLabel(item.courseId, item.semester, item.resourceType)
        holder.tvBranch.text = branchLabel

        // Date Pill
        val dateText = item.date.trim()
        val formattedDate = if (dateText.startsWith("Dated:", ignoreCase = true)) {
            dateText
        } else if (dateText.isNotEmpty()) {
            "Dated: $dateText"
        } else {
            "Dated: Recent"
        }
        holder.tvDate.text = formattedDate

        // Hide divider on the last item
        if (position == list.size - 1) {
            holder.divider.visibility = View.GONE
        } else {
            holder.divider.visibility = View.VISIBLE
        }

        holder.itemView.setOnClickListener {
            onItemClicked(item)
        }
    }

    override fun getItemCount(): Int = list.size

    private fun formatBranchLabel(courseId: String?, semester: Int?, resourceType: String?): String {
        if (!courseId.isNullOrEmpty() && semester != null && semester > 0) {
            val course = if (courseId == "mca") "MCA" else "M.Sc. CS"
            val category = when (resourceType) {
                "syllabus" -> "Syllabus"
                "lecture_notes" -> "Notes"
                "pyqs_bank" -> "PYQs"
                "assignments" -> "Assignment"
                "practical_files" -> "Practical"
                "sessional_test" -> "Sessional"
                "project" -> "Project"
                else -> ""
            }
            return if (category.isNotEmpty()) "$course Sem $semester ($category)" else "$course Sem $semester"
        } else if (!courseId.isNullOrEmpty()) {
            return if (courseId == "mca") "MCA Department" else "M.Sc. Department"
        }
        return "Academic Branch"
    }
}
