package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.kps.kcanteen.R
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.SheetCustomerBinding
import com.kps.kcanteen.databinding.SheetDiscountBinding
import com.kps.kcanteen.databinding.SheetItemOptionsBinding
import com.kps.kcanteen.databinding.SheetReasonBinding
import com.kps.kcanteen.model.DiscountType
import com.kps.kcanteen.model.MenuItem
import com.kps.kcanteen.model.Portion
import com.kps.kcanteen.util.GstCalc
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible

/**
 * The three small sheets the order screens pop up. They are deliberately
 * dumb: they collect an answer and hand it back, and the caller decides
 * what it means.
 */

/** Half / full and a kitchen note (FR-3.2). */
class ItemOptionsSheet : BottomSheetDialogFragment() {

    private var _binding: SheetItemOptionsBinding? = null
    private val binding get() = _binding!!

    private var item: MenuItem? = null
    private var portion = Portion.FULL
    private var note = ""
    private var allowRemove = false
    private var onDone: ((Portion, String, Boolean) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = SheetItemOptionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val menuItem = item
        binding.txtSheetTitle.text = menuItem?.name ?: "Item options"
        binding.edtNote.setText(note)
        binding.btnRemove.visible(allowRemove)

        if (menuItem?.hasHalf != true) {
            binding.boxPortion.visibility = View.GONE
        }
        renderPortion()

        binding.optFull.setOnClickListener { portion = Portion.FULL; renderPortion() }
        binding.optHalf.setOnClickListener { portion = Portion.HALF; renderPortion() }

        listOf("less spicy", "no onion", "extra spicy", "parcel").forEach { quick ->
            val chip = LayoutInflater.from(requireContext())
                .inflate(R.layout.chip_small, binding.rowQuickNotes, false) as TextView
            chip.text = quick
            chip.setOnClickListener { binding.edtNote.setText(quick) }
            binding.rowQuickNotes.addView(chip)
        }

        binding.btnRemove.setOnClickListener {
            onDone?.invoke(portion, "", true)
            dismiss()
        }
        binding.btnApply.setOnClickListener {
            onDone?.invoke(portion, binding.edtNote.text?.toString()?.trim().orEmpty(), false)
            dismiss()
        }
    }

    private fun renderPortion() {
        val menuItem = item
        binding.optFull.setBackgroundResource(
            if (portion == Portion.FULL) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
        binding.optHalf.setBackgroundResource(
            if (portion == Portion.HALF) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
        if (menuItem != null) {
            binding.optFull.text = "Full  ${Money.rs(menuItem.price)}"
            binding.optHalf.text = "Half  ${Money.rs(menuItem.halfPrice)}"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(
            item: MenuItem,
            portion: Portion,
            note: String,
            allowRemove: Boolean = false,
            onDone: (Portion, String, Boolean) -> Unit
        ) = ItemOptionsSheet().apply {
            this.item = item
            this.portion = portion
            this.note = note
            this.allowRemove = allowRemove
            this.onDone = onDone
        }
    }
}

/**
 * Discount as a percentage or a flat amount (FR-4.1).
 * Above the limit a cashier needs the owner's PIN.
 */
class DiscountSheet : BottomSheetDialogFragment() {

    private var _binding: SheetDiscountBinding? = null
    private val binding get() = _binding!!

    private var subtotal = 0L
    private var type = DiscountType.PERCENT
    private var value = 0L
    /** Percent x 100 a cashier may give unaided. */
    private var limitBp = 1000
    private var alreadyVerified = false
    private var onDone: ((DiscountType, Long) -> Unit)? = null

    /** A discount counts as "big" once it passes the canteen's own limit. */
    private fun overLimit(off: Long): Boolean =
        subtotal > 0 && off * 10_000 / subtotal > limitBp

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = SheetDiscountBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.txtSheetTitle.text = "Discount on ${Money.rs(subtotal)}"
        if (value > 0) {
            binding.edtValue.setText(
                if (type == DiscountType.PERCENT) (value / 100.0).toString()
                else Money.plain(value)
            )
        }
        binding.optPercent.setOnClickListener { type = DiscountType.PERCENT; render() }
        binding.optAmount.setOnClickListener { type = DiscountType.AMOUNT; render() }
        binding.edtValue.addTextChangedListener(SimpleWatcher { render() })
        binding.btnClear.setOnClickListener {
            onDone?.invoke(DiscountType.NONE, 0)
            dismiss()
        }
        binding.btnApply.setOnClickListener { apply() }
        render()
    }

    private fun parsed(): Long {
        val text = binding.edtValue.text?.toString()?.trim().orEmpty()
        val number = text.toDoubleOrNull() ?: return 0L
        return Math.round(number * 100)
    }

    private fun render() {
        binding.optPercent.setBackgroundResource(
            if (type == DiscountType.PERCENT) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
        binding.optAmount.setBackgroundResource(
            if (type == DiscountType.AMOUNT) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
        val off = GstCalc.discountFor(subtotal, type, parsed())
        val needsPin = overLimit(off) && !alreadyVerified
        binding.boxOwnerPin.visible(needsPin)
        binding.txtEffect.text = when {
            off <= 0 -> "Enter a value"
            needsPin -> "Takes off ${Money.rs(off)}  .  over the ${limitBp / 100}% limit"
            else -> "Takes off ${Money.rs(off)}"
        }
    }

    private fun apply() {
        val amount = parsed()
        if (amount <= 0) {
            toast("Enter a discount")
            return
        }
        if (type == DiscountType.PERCENT && amount > 10_000) {
            toast("A discount cannot be more than 100%")
            return
        }
        val off = GstCalc.discountFor(subtotal, type, amount)
        if (overLimit(off) && !alreadyVerified) {
            val pin = binding.edtOwnerPin.text?.toString().orEmpty()
            if (!Repo.get(requireContext()).users.verifyOwnerPin(pin)) {
                binding.edtOwnerPin.error = "Owner PIN does not match"
                return
            }
        }
        onDone?.invoke(type, amount)
        dismiss()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(
            subtotal: Long,
            type: DiscountType,
            value: Long,
            limitBp: Int,
            alreadyVerified: Boolean,
            onDone: (DiscountType, Long) -> Unit
        ) = DiscountSheet().apply {
            this.subtotal = subtotal
            this.type = if (type == DiscountType.NONE) DiscountType.PERCENT else type
            this.value = value
            this.limitBp = limitBp
            this.alreadyVerified = alreadyVerified
            this.onDone = onDone
        }
    }
}

/** Optional customer name and mobile (FR-4.2). */
class CustomerSheet : BottomSheetDialogFragment() {

    private var _binding: SheetCustomerBinding? = null
    private val binding get() = _binding!!

    private var name = ""
    private var phone = ""
    private var onDone: ((String, String) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = SheetCustomerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.txtSheetTitle.text = "Customer (optional)"
        binding.edtName.setText(name)
        binding.edtPhone.setText(phone)
        binding.btnApply.setOnClickListener {
            onDone?.invoke(
                binding.edtName.text?.toString()?.trim().orEmpty(),
                binding.edtPhone.text?.toString()?.trim().orEmpty()
            )
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(name: String, phone: String, onDone: (String, String) -> Unit) =
            CustomerSheet().apply {
                this.name = name
                this.phone = phone
                this.onDone = onDone
            }
    }
}

/**
 * A mandatory reason for a cancellation (FR-3.7, FR-4.5), with the owner PIN
 * once the kitchen has already seen the item.
 */
class ReasonSheet : BottomSheetDialogFragment() {

    private var _binding: SheetReasonBinding? = null
    private val binding get() = _binding!!

    private var title = "Reason"
    private var message = "Every cancellation is recorded with a reason."
    private var suggestions = listOf("Customer left", "Wrong item", "Kitchen out of stock")
    private var needsOwnerPin = false
    private var onDone: ((String) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = SheetReasonBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.txtSheetTitle.text = title
        binding.txtMessage.text = message
        binding.boxOwnerPin.visible(needsOwnerPin)

        suggestions.forEach { suggestion ->
            val chip = LayoutInflater.from(requireContext())
                .inflate(R.layout.chip_small, binding.rowReasons, false) as TextView
            chip.text = suggestion
            chip.setOnClickListener { binding.edtReason.setText(suggestion) }
            binding.rowReasons.addView(chip)
        }

        binding.btnConfirm.setOnClickListener {
            val reason = binding.edtReason.text?.toString()?.trim().orEmpty()
            if (reason.length < 3) {
                binding.edtReason.error = "Please give a reason"
                return@setOnClickListener
            }
            if (needsOwnerPin) {
                val pin = binding.edtOwnerPin.text?.toString().orEmpty()
                if (!Repo.get(requireContext()).users.verifyOwnerPin(pin)) {
                    binding.edtOwnerPin.error = "Owner PIN does not match"
                    return@setOnClickListener
                }
            }
            onDone?.invoke(reason)
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(
            title: String,
            message: String,
            needsOwnerPin: Boolean,
            suggestions: List<String> = listOf("Customer left", "Wrong item", "Out of stock"),
            onDone: (String) -> Unit
        ) = ReasonSheet().apply {
            this.title = title
            this.message = message
            this.needsOwnerPin = needsOwnerPin
            this.suggestions = suggestions
            this.onDone = onDone
        }
    }
}
