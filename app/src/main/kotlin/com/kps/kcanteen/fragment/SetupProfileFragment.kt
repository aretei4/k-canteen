package com.kps.kcanteen.fragment

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.FragmentSetupProfileBinding
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Step 1 — what gets printed at the top of every bill (FR-1.2). */
class SetupProfileFragment : SetupBaseFragment() {

    private var _binding: FragmentSetupProfileBinding? = null
    private val binding get() = _binding!!

    private val pickLogo = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { copyLogo(it) }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSetupProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupHeader(binding.header, "Hotel setup", "Shown on every printed bill")
        markStep(
            listOf(binding.bar1, binding.bar2, binding.bar3),
            listOf(binding.lbl1, binding.lbl2, binding.lbl3),
            0
        )

        val p = model.profile
        binding.edtName.setText(p.name)
        binding.edtLocalName.setText(p.localName)
        binding.edtAddress.setText(p.address)
        binding.edtPhone.setText(p.phone)
        binding.edtEmail.setText(p.email)
        binding.edtFssai.setText(p.fssai)
        showLogo(p.logoPath)

        binding.btnPrev.text = if (model.editing) "Cancel" else "Back"
        binding.btnPrev.setOnClickListener { host.back() }
        binding.btnNext.setOnClickListener { next() }
        binding.boxLogo.setOnClickListener {
            pickLogo.launch(
                Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/*")
            )
        }
    }

    private fun showLogo(path: String) {
        val file = File(path)
        if (path.isNotBlank() && file.exists()) {
            binding.imgLogo.setImageURI(Uri.fromFile(file))
            binding.imgLogo.setPadding(0, 0, 0, 0)
        }
    }

    /** Copies into app storage: the picked Uri will not survive a reboot. */
    private fun copyLogo(uri: Uri) {
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val target = File(requireContext().filesDir, "logo.png")
                    requireContext().contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { input.copyTo(it) }
                    }
                    target.absolutePath
                } catch (e: Exception) {
                    ""
                }
            }
            if (saved.isBlank()) {
                toast("Could not read that image")
            } else {
                model.profile = model.profile.copy(logoPath = saved)
                showLogo(saved)
            }
        }
    }

    private fun next() {
        val name = binding.edtName.text?.toString()?.trim().orEmpty()
        val address = binding.edtAddress.text?.toString()?.trim().orEmpty()
        val phone = binding.edtPhone.text?.toString()?.trim().orEmpty()

        if (name.isBlank()) {
            binding.edtName.error = "The canteen needs a name"
            return
        }
        if (address.isBlank()) {
            binding.edtAddress.error = "Address prints on the bill"
            return
        }
        if (phone.length < 6) {
            binding.edtPhone.error = "Enter a contact number"
            return
        }

        model.profile = model.profile.copy(
            name = name,
            localName = binding.edtLocalName.text?.toString()?.trim().orEmpty(),
            address = address,
            phone = phone,
            email = binding.edtEmail.text?.toString()?.trim().orEmpty(),
            fssai = binding.edtFssai.text?.toString()?.trim().orEmpty()
        )

        if (model.editing) {
            save()
        } else {
            host.show(SetupTaxFragment())
        }
    }

    private fun save() {
        if (!canEdit()) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { Repo.get(requireContext()).profile.save(model.profile) }
            toast("Saved")
            host.finishSetup()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
