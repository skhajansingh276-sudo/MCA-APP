package com.mca.csdepartment.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.mca.csdepartment.ads.AdManager
import com.mca.csdepartment.databinding.FragmentAboutBinding

class AboutFragment : Fragment() {
    private var _binding: FragmentAboutBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAboutBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnManageAdConsent.setOnClickListener {
            val hostActivity = activity ?: return@setOnClickListener
            AdManager.showPrivacyOptionsForm(hostActivity) {
                if (isAdded && _binding != null) {
                    updatePrivacyOptionsVisibility()
                }
            }
        }
        updatePrivacyOptionsVisibility()
    }

    override fun onResume() {
        super.onResume()
        updatePrivacyOptionsVisibility()
    }

    private fun updatePrivacyOptionsVisibility() {
        val ctx = context ?: return
        binding.cardPrivacyOptions.visibility =
            if (AdManager.isPrivacyOptionsRequired(ctx)) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
