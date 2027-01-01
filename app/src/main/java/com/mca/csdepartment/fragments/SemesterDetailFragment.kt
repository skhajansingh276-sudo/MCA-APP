package com.mca.csdepartment.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.mca.csdepartment.MainActivity
import com.mca.csdepartment.R
import com.mca.csdepartment.databinding.FragmentSemesterDetailBinding

class SemesterDetailFragment : Fragment() {

    private var _binding: FragmentSemesterDetailBinding? = null
    private val binding get() = _binding!!

    private var semesterNumber: Int = 1
    private var courseId: String = "msc"

    companion object {
        private const val ARG_SEMESTER = "semester_number"
        private const val ARG_COURSE = "course_id"

        fun newInstance(courseId: String, semester: Int): SemesterDetailFragment {
            return SemesterDetailFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_COURSE, courseId)
                    putInt(ARG_SEMESTER, semester)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        semesterNumber = arguments?.getInt(ARG_SEMESTER, 1) ?: 1
        courseId = arguments?.getString(ARG_COURSE) ?: "msc"
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSemesterDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Update toolbar title
        (activity as? MainActivity)?.updateToolbarForSemester("Semester $semesterNumber")

        // Set Header details dynamically
        binding.tvHeaderCourse.text = if (courseId == "mca") "Master of Computer Applications" else "M.Sc. Computer Science"
        
        val romanSemester = when (semesterNumber) {
            1 -> "I"
            2 -> "II"
            3 -> "III"
            4 -> "IV"
            else -> semesterNumber.toString()
        }
        binding.tvHeaderSemester.text = "Semester $romanSemester"

        // Set Syllabus Label dynamically
        binding.tvSyllabusLabel.text = "Semester $semesterNumber Syllabus"

        val navAction = { resourceType: String ->
            (activity as? MainActivity)?.navigateToFragment(
                ResourceContentFragment.newInstance(courseId, semesterNumber, resourceType)
            )
        }

        // Helper to navigate to SubjectFoldersFragment
        val openFolders = { displayName: String, prefix: String ->
            (activity as? MainActivity)?.navigateToFragment(
                SubjectFoldersFragment.newInstance(courseId, semesterNumber, displayName, prefix)
            )
        }

        // Practical Files Click
        binding.itemPracticalFiles.setOnClickListener {
            if (courseId == "mca" && semesterNumber == 1) {
                openFolders("Practical Files", "PracticalOptions")
            } else if (courseId == "mca" && (semesterNumber == 2 || semesterNumber == 3 || semesterNumber == 4)) {
                openFolders("Practical Files", "Practical")
            } else {
                navAction("Practical Files")
            }
        }

        // Lecture Notes Click
        binding.itemLectureNotes.setOnClickListener {
            if (courseId == "mca" && semesterNumber == 1) {
                openFolders("Lecture Notes", "NoteOptions")
            } else if (courseId == "mca" && (semesterNumber == 2 || semesterNumber == 3 || semesterNumber == 4)) {
                openFolders("Lecture Notes", "Note")
            } else {
                navAction("Lecture Notes")
            }
        }

        // ── Assignments: Navigate to SubjectFoldersFragment if semesters have subject folders ──
        binding.itemAssignments.setOnClickListener {
            if (courseId == "mca" && (semesterNumber == 1 || semesterNumber == 2 || semesterNumber == 3 || semesterNumber == 4)) {
                openFolders("Assignments", "Assignment")
            } else {
                navAction("Assignments")
            }
        }

        // ── Sessional Test: Navigate to SubjectFoldersFragment for Sem 1, 2, 3 & 4 ──
        binding.itemSessionalTest.setOnClickListener {
            if (courseId == "mca" && (semesterNumber == 1 || semesterNumber == 2 || semesterNumber == 3 || semesterNumber == 4)) {
                openFolders("Sessional Test", "Sessional")
            } else {
                navAction("Sessional Test")
            }
        }

        // ── PYQs Bank: Navigate to SubjectFoldersFragment for Sem 1, 2, 3 & 4 ──
        binding.itemPyqsBank.setOnClickListener {
            if (courseId == "mca" && semesterNumber == 1) {
                openFolders("PYQs Bank", "PyqOptions")
            } else if (courseId == "mca" && (semesterNumber == 2 || semesterNumber == 3 || semesterNumber == 4)) {
                openFolders("PYQs Bank", "Pyq")
            } else {
                navAction("PYQs Bank")
            }
        }

        // ── Syllabus Click: Directly open Syllabus documents without subject folders ──
        binding.itemSyllabus.setOnClickListener {
            navAction("Syllabus")
        }

        // ── Project: Visible only for MCA Semester 2 & 4 (Directly open Project documents) ──
        if (courseId == "mca" && (semesterNumber == 2 || semesterNumber == 4)) {
            binding.rowProject.visibility = View.VISIBLE
            binding.itemProject.setOnClickListener {
                navAction("Project")
            }
        } else {
            binding.rowProject.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
