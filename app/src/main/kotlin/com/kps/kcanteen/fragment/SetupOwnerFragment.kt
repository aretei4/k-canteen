package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.FragmentSetupOwnerBinding
import com.kps.kcanteen.model.Role
import com.kps.kcanteen.util.PinUtil
import com.kps.kcanteen.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** FR-1.1 — the owner account, created before anything else exists. */
class SetupOwnerFragment : SetupBaseFragment() {

    private var _binding: FragmentSetupOwnerBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSetupOwnerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnNext.setOnClickListener { create() }
    }

    private fun create() {
        val name = binding.edtOwnerName.text?.toString()?.trim().orEmpty()
        val mobile = binding.edtOwnerMobile.text?.toString()?.trim().orEmpty()
        val pin = binding.edtPin.text?.toString().orEmpty()
        val pin2 = binding.edtPin2.text?.toString().orEmpty()

        if (name.isBlank()) {
            binding.edtOwnerName.error = "Please enter your name"
            return
        }
        if (!PinUtil.isValidFormat(pin)) {
            binding.edtPin.error = "PIN must be exactly 4 digits"
            return
        }
        if (pin != pin2) {
            binding.edtPin2.error = "The two PINs do not match"
            return
        }
        if (pin == "1234" || pin == "0000" || pin.toSet().size == 1) {
            toast("Pick a PIN that is harder to guess")
            return
        }

        lifecycleScope.launch {
            val id = withContext(Dispatchers.IO) {
                Repo.get(requireContext()).users.create(name, mobile, pin, Role.OWNER)
            }
            model.ownerId = id
            model.ownerCreated = true
            host.show(SetupProfileFragment())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
