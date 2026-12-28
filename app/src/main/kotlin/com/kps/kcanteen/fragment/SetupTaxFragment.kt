package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.FragmentSetupTaxBinding
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Step 2 — GST mode, bill numbering and the UPI id (FR-1.3, FR-1.4).
 * Changing the mode later never rewrites old bills; each bill keeps the mode
 * it was issued under.
 */
class SetupTaxFragment : SetupBaseFragment() {

    private var _binding: FragmentSetupTaxBinding? = null
    private val binding get() = _binding!!

    private var mode = GstMode.NONE

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSetupTaxBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupHeader(binding.header, "Tax and bill", "How your bills are numbered and taxed")
        markStep(
            listOf(binding.bar1, binding.bar2, binding.bar3),
            listOf(binding.lbl1, binding.lbl2, binding.lbl3),
            1
        )

        val p = model.profile
        mode = p.gstMode
        binding.edtGstin.setText(p.gstin)
        binding.edtRate.setText((p.gstRateBp / 100.0).let {
            if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
        })
        binding.swInclusive.isChecked = p.taxInclusive
        binding.edtPrefix.setText(p.billPrefix)
        binding.edtCutoff.setText(p.dayCutoffHour.toString())
        binding.edtUpi.setText(p.upiId)
        binding.edtFooter.setText(p.footer)

        binding.optNoGst.setOnClickListener { pick(GstMode.NONE) }
        binding.optRegular.setOnClickListener { pick(GstMode.REGULAR) }
        binding.optComposition.setOnClickListener { pick(GstMode.COMPOSITION) }

        binding.edtPrefix.addTextChangedListener(SimpleWatcher { updatePreview() })
        binding.btnPrev.text = if (model.editing) "Cancel" else "Back"
        binding.btnPrev.setOnClickListener { host.back() }
        binding.btnNext.text = if (model.editing) "Save" else "Next"
        binding.btnNext.setOnClickListener { next() }

        pick(mode)
    }

    private fun pick(next: GstMode) {
        mode = next
        listOf(
            binding.optNoGst to GstMode.NONE,
            binding.optRegular to GstMode.REGULAR,
            binding.optComposition to GstMode.COMPOSITION
        ).forEach { (view, value) ->
            view.setBackgroundResource(
                if (value == mode) R.drawable.bg_chip_on_brand else R.drawable.bg_card
            )
        }
        // Composition shows a GSTIN but charges no tax, so the rate is hidden.
        binding.boxGstDetails.visibility =
            if (mode == GstMode.NONE) View.GONE else View.VISIBLE
        binding.boxRate.visibility =
            if (mode == GstMode.REGULAR) View.VISIBLE else View.GONE
        updatePreview()
    }

    private fun updatePreview() {
        val prefix = binding.edtPrefix.text?.toString()?.trim()?.ifBlank { "HC" } ?: "HC"
        val year = Calendar.getInstance().get(Calendar.YEAR)
        binding.txtBillPreview.text = "Bills will look like %s-%d-0001".format(prefix, year)
    }

    private fun next() {
        val rateText = binding.edtRate.text?.toString()?.trim().orEmpty()
        val rateBp = if (mode == GstMode.REGULAR) {
            val value = rateText.toDoubleOrNull()
            if (value == null || value <= 0 || value > 28) {
                binding.edtRate.error = "Enter a GST rate between 0 and 28"
                return
            }
            (value * 100).roundToInt()
        } else {
            0
        }

        val gstin = binding.edtGstin.text?.toString()?.trim()?.uppercase().orEmpty()
        if (mode != GstMode.NONE && gstin.length != 15) {
            binding.edtGstin.error = "A GSTIN is 15 characters"
            return
        }

        val cutoff = binding.edtCutoff.text?.toString()?.toIntOrNull()?.coerceIn(0, 12) ?: 5

        model.profile = model.profile.copy(
            gstMode = mode,
            gstin = gstin,
            gstRateBp = if (rateBp > 0) rateBp else model.profile.gstRateBp,
            taxInclusive = binding.swInclusive.isChecked,
            billPrefix = binding.edtPrefix.text?.toString()?.trim()?.ifBlank { "HC" } ?: "HC",
            dayCutoffHour = cutoff,
            upiId = binding.edtUpi.text?.toString()?.trim().orEmpty(),
            footer = binding.edtFooter.text?.toString()?.trim()
                ?.ifBlank { "Thank you! Visit again" } ?: "Thank you! Visit again"
        )

        if (model.editing) {
            if (!canEdit()) return
            lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    Repo.get(requireContext()).profile.save(model.profile)
                }
                toast("Saved")
                host.finishSetup()
            }
        } else {
            host.show(SetupPrinterFragment())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

/** Tiny TextWatcher so the fragments stay readable. */
class SimpleWatcher(private val onChange: (String) -> Unit) : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
    override fun afterTextChanged(s: android.text.Editable?) = onChange(s?.toString().orEmpty())
}
