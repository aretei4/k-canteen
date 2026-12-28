package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.OrderActivity
import com.kps.kcanteen.databinding.FragmentPaymentBinding
import com.kps.kcanteen.model.Bill
import com.kps.kcanteen.model.BillTotals
import com.kps.kcanteen.model.Order
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.PayMode
import com.kps.kcanteen.model.Payment
import com.kps.kcanteen.model.Profile
import com.kps.kcanteen.util.GstCalc
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen 5 — take the money and write the bill (FR-5.1, 5.3).
 *
 * Phase 1 ships Cash, UPI and Card. Room credit, Due and split payments
 * need the dues ledger, which is phase 2.
 */
class PaymentFragment : Fragment() {

    private var _binding: FragmentPaymentBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as OrderActivity
    private val state get() = host.state

    private var mode = PayMode.CASH
    private var order: Order? = null
    private var lines: List<OrderLine> = emptyList()
    private var profile = Profile()
    private var totals = BillTotals()
    private var saving = false

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPaymentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.header.txtTitle.text = "Payment"
        binding.header.btnBack.setOnClickListener { host.back() }

        binding.modeCash.setOnClickListener { pick(PayMode.CASH) }
        binding.modeUpi.setOnClickListener { pick(PayMode.UPI) }
        binding.modeCard.setOnClickListener { pick(PayMode.CARD) }
        binding.edtCash.addTextChangedListener(SimpleWatcher { updateChange() })
        binding.btnEditCustomer.setOnClickListener { editCustomer() }
        binding.btnPrint.setOnClickListener { save(print = true) }
        binding.btnNoPrint.setOnClickListener { save(print = false) }

        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val repo = host.repo
                Triple(
                    repo.orders.byId(state.orderId),
                    repo.orders.lines(state.orderId, activeOnly = true),
                    repo.profile.get()
                )
            }
            if (_binding == null) return@launch
            order = data.first
            lines = data.second
            profile = data.third
            if (order == null || lines.isEmpty()) {
                host.back()
                return@launch
            }
            totals = GstCalc.totals(
                lines.sumOf { it.amount }, state.discountType, state.discountValue, profile
            )
            render()
        }
    }

    private fun render() {
        binding.txtCollectLabel.text = "Amount to collect  .  ${order?.title.orEmpty()}"
        binding.txtAmount.text = Money.rs(totals.total)
        binding.edtCash.setText(Money.short(totals.total))
        renderQuickCash()
        renderCustomer()
        pick(mode)
    }

    private fun pick(next: PayMode) {
        mode = next
        listOf(
            binding.modeCash to PayMode.CASH,
            binding.modeUpi to PayMode.UPI,
            binding.modeCard to PayMode.CARD
        ).forEach { (view, value) ->
            val on = value == mode
            view.setBackgroundResource(
                if (on) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
            )
            view.setTextColor(
                requireContext().getColor(if (on) R.color.brand else R.color.text_primary)
            )
        }
        binding.boxCash.visible(mode == PayMode.CASH)
        updateChange()
    }

    /** Round numbers a cashier actually gets handed. */
    private fun renderQuickCash() {
        binding.rowQuickCash.removeAllViews()
        val exact = totals.total
        val options = linkedSetOf(exact)
        listOf(10_000L, 20_000L, 50_000L).forEach { step ->
            val rounded = ((exact + step - 1) / step) * step
            if (rounded > exact) options.add(rounded)
        }
        options.take(3).forEach { amount ->
            val chip = LayoutInflater.from(requireContext())
                .inflate(R.layout.chip_small, binding.rowQuickCash, false) as TextView
            chip.text = Money.rs(amount)
            val params = chip.layoutParams as android.widget.LinearLayout.LayoutParams
            params.width = 0
            params.weight = 1f
            chip.layoutParams = params
            chip.setOnClickListener { binding.edtCash.setText(Money.short(amount)) }
            binding.rowQuickCash.addView(chip)
        }
    }

    private fun updateChange() {
        val tendered = Money.parseOrZero(binding.edtCash.text?.toString())
        val change = tendered - totals.total
        binding.boxChange.visible(mode == PayMode.CASH && change > 0)
        binding.txtChange.text = Money.rs(change.coerceAtLeast(0))
    }

    private fun renderCustomer() {
        val hasCustomer = state.customerName.isNotBlank() || state.customerPhone.isNotBlank()
        binding.txtCustomer.text = if (hasCustomer) {
            listOf(state.customerName, state.customerPhone)
                .filter { it.isNotBlank() }.joinToString("  .  ")
        } else {
            "No customer details"
        }
        binding.btnEditCustomer.text = if (hasCustomer) "Change" else "Add name and mobile"
    }

    private fun editCustomer() {
        CustomerSheet.newInstance(state.customerName, state.customerPhone) { name, phone ->
            state.customerName = name
            state.customerPhone = phone
            renderCustomer()
        }.show(parentFragmentManager, "customer")
    }

    private fun save(print: Boolean) {
        val current = order ?: return
        if (saving || !canEdit()) return

        val tendered = if (mode == PayMode.CASH) {
            Money.parseOrZero(binding.edtCash.text?.toString())
        } else {
            totals.total
        }
        if (mode == PayMode.CASH && tendered < totals.total) {
            binding.edtCash.error = "Less than the bill"
            toast("Cash received is less than ${Money.rs(totals.total)}")
            return
        }

        saving = true
        binding.btnPrint.isEnabled = false
        binding.btnNoPrint.isEnabled = false

        lifecycleScope.launch {
            val billId = withContext(Dispatchers.IO) {
                val repo = host.repo
                val businessDate = current.businessDate.ifBlank { repo.today() }
                val bill = Bill(
                    billNo = repo.profile.nextBillNo(businessDate),
                    orderId = current.id,
                    businessDate = businessDate,
                    subtotal = totals.subtotal,
                    discountType = state.discountType,
                    discountValue = state.discountValue,
                    discount = totals.discount,
                    taxable = totals.taxable,
                    cgst = totals.cgst,
                    sgst = totals.sgst,
                    roundOff = totals.roundOff,
                    total = totals.total,
                    gstMode = profile.gstMode,
                    gstRateBp = totals.gstRateBp,
                    customerName = state.customerName,
                    customerPhone = state.customerPhone,
                    createdBy = host.signedIn?.id ?: 0L,
                    createdAt = System.currentTimeMillis()
                )
                val payment = Payment(
                    mode = mode,
                    amount = totals.total,
                    tendered = tendered,
                    paidAt = System.currentTimeMillis()
                )
                repo.bills.createBill(bill, listOf(payment))
            }

            if (billId <= 0) {
                saving = false
                binding.btnPrint.isEnabled = true
                binding.btnNoPrint.isEnabled = true
                toast("Could not save the bill. Nothing was charged.")
                return@launch
            }

            state.billId = billId
            host.show(BillFragment.newInstance(billId, printNow = print))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
