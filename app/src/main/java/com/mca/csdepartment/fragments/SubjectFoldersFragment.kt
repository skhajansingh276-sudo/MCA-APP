package com.mca.csdepartment.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mca.csdepartment.MainActivity
import com.mca.csdepartment.R
import com.mca.csdepartment.ads.AdManager

/**
 * A reusable fragment that shows subject folders for any course/semester/resource type.
 * When a folder is clicked, it navigates to ResourceContentFragment with the specific resource type.
 * This can be used for Assignments, PYQs Bank, Sessional Test, or any future resource with sub-folders.
 */
class SubjectFoldersFragment : Fragment() {

    private var courseId: String = "mca"
    private var semesterNum: Int = 1
    private var resourceType: String = "Assignments" // Display name
    private var resourcePrefix: String = "Assignment" // DB prefix

    companion object {
        private const val ARG_COURSE = "course_id"
        private const val ARG_SEMESTER = "semester_number"
        private const val ARG_RESOURCE_TYPE = "resource_type"
        private const val ARG_RESOURCE_PREFIX = "resource_prefix"

        /**
         * Create a new instance of SubjectFoldersFragment.
         * @param courseId The course ID (e.g., "mca", "msc")
         * @param semester The semester number
         * @param resourceType Display name like "Assignments", "PYQs Bank"
         * @param resourcePrefix DB prefix like "Assignment", "Pyq", "Sessional"
         */
        fun newInstance(courseId: String, semester: Int, resourceType: String, resourcePrefix: String): SubjectFoldersFragment {
            return SubjectFoldersFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_COURSE, courseId)
                    putInt(ARG_SEMESTER, semester)
                    putString(ARG_RESOURCE_TYPE, resourceType)
                    putString(ARG_RESOURCE_PREFIX, resourcePrefix)
                }
            }
        }
    }

    // Data class for folder info
    data class FolderItem(val displayName: String, val dbKey: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        courseId = arguments?.getString(ARG_COURSE) ?: "mca"
        semesterNum = arguments?.getInt(ARG_SEMESTER, 1) ?: 1
        resourceType = arguments?.getString(ARG_RESOURCE_TYPE) ?: "Assignments"
        resourcePrefix = arguments?.getString(ARG_RESOURCE_PREFIX) ?: "Assignment"
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.fragment_subject_folders, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        (activity as? MainActivity)?.updateToolbarForSemester(resourceType)

        val recyclerView = view.findViewById<RecyclerView>(R.id.recyclerViewFolders)
        recyclerView.layoutManager = LinearLayoutManager(context)

        val folders = getSubjectFolders()
        recyclerView.adapter = FolderAdapter(folders) { folder ->
            AdManager.showInterstitialIfReady(activity) {
                if (!isAdded) return@showInterstitialIfReady
                when (resourcePrefix) {
                    "PracticalOptions" -> {
                        val destType = if (folder.dbKey == "bridge") "Bridge Course" else "Practical Files"
                        (activity as? MainActivity)?.navigateToFragment(
                            ResourceContentFragment.newInstance(courseId, semesterNum, destType)
                        )
                    }
                    "PyqOptions" -> {
                        if (folder.dbKey == "bridge") {
                            (activity as? MainActivity)?.navigateToFragment(
                                SubjectFoldersFragment.newInstance(courseId, semesterNum, "Bridge Course PYQs", "PyqBridge")
                            )
                        } else {
                            (activity as? MainActivity)?.navigateToFragment(
                                SubjectFoldersFragment.newInstance(courseId, semesterNum, "Non Bridge Course PYQs", "Pyq")
                            )
                        }
                    }
                    "NoteOptions" -> {
                        if (folder.dbKey == "bridge") {
                            (activity as? MainActivity)?.navigateToFragment(
                                SubjectFoldersFragment.newInstance(courseId, semesterNum, "Bridge Course Notes", "NoteBridge")
                            )
                        } else {
                            (activity as? MainActivity)?.navigateToFragment(
                                SubjectFoldersFragment.newInstance(courseId, semesterNum, "Non Bridge Course Notes", "Note")
                            )
                        }
                    }
                    else -> {
                        (activity as? MainActivity)?.navigateToFragment(
                            ResourceContentFragment.newInstance(courseId, semesterNum, "${resourcePrefix}_${folder.dbKey}")
                        )
                    }
                }
            }
        }
    }

    /**
     * Returns the list of subject folders based on course and semester.
     * Add new entries here when you need new folders for any course/semester.
     */
    private fun getSubjectFolders(): List<FolderItem> {
        if (resourcePrefix == "PracticalOptions") {
            return listOf(
                FolderItem("Bridge Course", "bridge"),
                FolderItem("Non Bridge Course", "non_bridge")
            )
        }
        if (resourcePrefix == "PyqOptions") {
            return listOf(
                FolderItem("Bridge Course", "bridge"),
                FolderItem("Non Bridge Course", "non_bridge")
            )
        }
        if (resourcePrefix == "NoteOptions") {
            return listOf(
                FolderItem("Bridge Course", "bridge"),
                FolderItem("Non Bridge Course", "non_bridge")
            )
        }
        if (courseId == "mca") {
            if (semesterNum == 1) {
                if (resourcePrefix == "PyqBridge" || resourcePrefix == "NoteBridge") {
                    return listOf(
                        FolderItem("Computer Fundamental and Programming in C", "comp_fundamental_c"),
                        FolderItem("Visual Basic", "visual_basic"),
                        FolderItem("C++ and Data Structure", "cpp_data_structure")
                    )
                }
                return listOf(
                    FolderItem("Computer Graphics", "Computer_Graphics"),
                    FolderItem("Oops in Java", "Oops_Java"),
                    FolderItem("Digital Design and Computer Architecture", "Digital_Design_Arch"),
                    FolderItem("Compiler Design", "Compiler_Design"),
                    FolderItem("Advanced Data Structure Using C++/Java", "Advanced_Data_Structure")
                )
            } else if (semesterNum == 2) {
                return listOf(
                    FolderItem("Operating System and Shell Programming", "operating_system"),
                    FolderItem("Advanced Object Technology", "object_technology"),
                    FolderItem("Computer Networks and Distributed Systems", "computer_networks"),
                    FolderItem("Advanced Database Management System", "database_system"),
                    FolderItem("Cloud Computing", "cloud_computing")
                )
            } else if (semesterNum == 3) {
                return listOf(
                    FolderItem("Artificial Intelligence and Computational Intelligence", "ai_computational_intelligence"),
                    FolderItem("Computer Vision", "computer_vision"),
                    FolderItem("Data Mining and Big Data Analytics", "data_mining_analytics"),
                    FolderItem("Android Mobile Application Development", "android_development"),
                    FolderItem("Network Programming", "network_programming")
                )
            } else if (semesterNum == 4) {
                return listOf(
                    FolderItem("Advance Software Engineering", "Advance_Software_Engineering"),
                    FolderItem("IoT & Sensor Networks", "IoT_Sensor_Networks"),
                    FolderItem("Cyber Security & Blockchain Technology", "Cyber_Security_Blockchain"),
                    FolderItem("Web Development Using .NET Framework", "Web_Development_Using_DotNet"),
                    FolderItem("Machine Learning & Python Programming", "Machine_Learning_Python")
                )
            }
        }
        return emptyList()
    }

    // ── RecyclerView Adapter ──
    inner class FolderAdapter(
        private val folders: List<FolderItem>,
        private val onClick: (FolderItem) -> Unit
    ) : RecyclerView.Adapter<FolderAdapter.FolderViewHolder>() {

        inner class FolderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvFolderName)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FolderViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_folder_card, parent, false)
            return FolderViewHolder(view)
        }

        override fun onBindViewHolder(holder: FolderViewHolder, position: Int) {
            val folder = folders[position]
            holder.tvName.text = folder.displayName
            holder.itemView.setOnClickListener { onClick(folder) }
        }

        override fun getItemCount() = folders.size
    }
}
