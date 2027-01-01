package com.mca.csdepartment.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.mca.csdepartment.MainActivity
import com.mca.csdepartment.databinding.FragmentCoursesBinding

class CoursesFragment : Fragment() {
    private var _binding: FragmentCoursesBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCoursesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        val navFunction = { courseId: String ->
            (activity as? MainActivity)?.navigateToFragment(
                MscCsDetailsFragment.newInstance(courseId)
            )
        }

        binding.cardMscCs.setOnClickListener { navFunction("msc") }
        binding.cardMca.setOnClickListener { navFunction("mca") }

        binding.cardCoursesContribute.setOnClickListener {
            (activity as? MainActivity)?.showContributeDialog()
        }
    }

    override fun onDestroyView() { 
        super.onDestroyView()
        _binding = null 
    }
}
