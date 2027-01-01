package com.mca.csdepartment.fragments

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.mca.csdepartment.R
import com.mca.csdepartment.databinding.FragmentFacultyBinding

class FacultyFragment : Fragment() {
    private var _binding: FragmentFacultyBinding? = null
    private val binding get() = _binding!!

    data class FacultyModel(
        val name: String,
        val designation: String,
        val email: String,
        val cvUrl: String,
        val imageUrl: String
    )

    private val facultyList = listOf(
        FacultyModel(
            "Dr. Nasib Singh Gill",
            "Senior Professor",
            "nasib.gill@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2026/May/4_05-14-2026_17-24-42_nsgill-biodata-May-2026.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2021/Oct/Dr.%20Gill%202%20(1).jpg"
        ),
        FacultyModel(
            "Dr. Preeti Gulia",
            "Professor & Head of Department",
            "hod.computerscience@mdurohtak.ac.in",
            "http://mdu.ac.in/UpFiles/UpPdfFiles/2024/Mar/Dr.Preeti-CV-%20march%202024%20(1).pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2024/Mar/IMG-20240326-WA0014.jpg"
        ),
        FacultyModel(
            "Dr. Sandeep Dalal",
            "Professor",
            "sandeepdalal.cs@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2025/Jan/Prof.Sandeep%20Dalal.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2023/Feb/sandeep%20dalal%20ji.jpg"
        ),
        FacultyModel(
            "Dr. Gopal Singh",
            "Professor",
            "gopalsingh.cs@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2026/Feb/Prof.%20Gopal%20Singh.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Feb/Dr%20Gopal%20Singh.jpg"
        ),
        FacultyModel(
            "Dr. Pooja Mittal",
            "Assistant Professor",
            "poojamittal.cs@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2018/Sep/Pooja-mittal.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Feb/Dr%20Pooja%20mittal.jpg"
        ),
        FacultyModel(
            "Dr. Balkishan",
            "Assistant Professor",
            "balkishan.cs@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2018/Sep/Bal%20Kishan.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Feb/Dr%20Balkishan.jpg"
        ),
        FacultyModel(
            "Dr. Priti",
            "Assistant Professor",
            "priti.cs@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2018/Sep/Dr.%20Priti.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Feb/Dr.%20Priti%20Sharma.jpg"
        ),
        FacultyModel(
            "Dr. Amrinder Kaur",
            "Assistant Professor",
            "amrinderkaur.cs@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2023/Sep/resume-amrinder.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2018/Sep/AMRINDER%20MAM.JPG"
        ),
        FacultyModel(
            "Dr. Sukhvinder Singh Deora",
            "Assistant Professor",
            "sukhvinder.cs@mdurohtak.ac.in",
            "https://mdu.ac.in/UpFiles/UpPdfFiles/2022/Jun/Sukhvinder%20Singh%20Deora%20MDU.pdf",
            "https://mdu.ac.in/UpFiles/UpImageFiles/2019/Feb/Dr%20Sukhvinder%20singh.jpg"
        )
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentFacultyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerViewFaculty.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerViewFaculty.adapter = FacultyAdapter(facultyList)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    inner class FacultyAdapter(private val list: List<FacultyModel>) : RecyclerView.Adapter<FacultyAdapter.FacultyViewHolder>() {

        inner class FacultyViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val ivPhoto: ImageView = v.findViewById(R.id.ivFacultyPhoto)
            val tvName: TextView = v.findViewById(R.id.tvFacultyName)
            val tvDesignation: TextView = v.findViewById(R.id.tvFacultyDesignation)
            val btnEmail: MaterialButton = v.findViewById(R.id.btnEmail)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FacultyViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_faculty_card, parent, false)
            return FacultyViewHolder(view)
        }

        override fun onBindViewHolder(holder: FacultyViewHolder, position: Int) {
            val item = list[position]
            holder.tvName.text = item.name
            holder.tvDesignation.text = item.designation

            // Load photo using Glide
            Glide.with(holder.itemView.context)
                .load(item.imageUrl)
                .placeholder(R.drawable.ic_contact) // Default profile placeholder
                .error(R.drawable.ic_contact)
                .into(holder.ivPhoto)

            holder.ivPhoto.setOnClickListener {
                val intent = Intent(it.context, com.mca.csdepartment.ProfileViewerActivity::class.java).apply {
                    putExtra("EXTRA_URL", item.imageUrl)
                    putExtra("EXTRA_NAME", item.name)
                }
                it.context.startActivity(intent)
            }

            holder.btnEmail.setOnClickListener {
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:")
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(item.email))
                    putExtra(Intent.EXTRA_SUBJECT, "Query to DCSA Faculty Member")
                }
                try {
                    it.context.startActivity(Intent.createChooser(intent, "Send Email"))
                } catch (e: Exception) {
                    // Fallback
                }
            }

        }

        override fun getItemCount() = list.size
    }
}
