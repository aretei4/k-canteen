package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.activity.OrderActivity
import com.kps.kcanteen.databinding.FragmentCartBinding
import com.kps.kcanteen.databinding.RowCartLineBinding
import com.kps.kcanteen.databinding.RowTotalLineBinding
import com.kps.kcanteen.model.BillTotals
import com.kps.kcanteen.model.DiscountType
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.MenuItem
import com.kps.kcanteen.model.Order
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.Portion
import com.kps.kcanteen.model.Profile
import com.kps.kcanteen.print.PrintService
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.GstCalc
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen 4 — the order as it will be billed: quantities, notes, discount and
 * the tax breakdown. Nothing here is a draft; every change writes through.
 */
class CartFragment : Fragment() {

    private var _binding: FragmentCartBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as OrderActivity
    private val state get() = host.state

    private var order: Order? = null
    private var lines: List<OrderLine> = emptyList()
    private var profile = Profile()
    private var totals = BillTotals()
    private var printKot = false

    /** Signing in with the owner's PIN counts; opening without one does not. */
    private val ownerVerified get() = com.kps.kcanteen.KCanteenApp.instance.ownerPinVerified

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCartBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { host.back() }
        binding.btnAddMore.setOnClickListener { addMore() }
        binding.btnDiscount.setOnClickListener { editDiscount() }
        binding.btnCustomer.setOnClickListener { editCustomer() }
        binding.btnCancelOrder.setOnClickListener { cancelOrder() }
        binding.btnSaveOpen.setOnClickListener { saveOpen() }
        binding.btnBill.setOnClickListener { goToPayment() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        val id = state.orderId
        if (id <= 0) {
            host.back()
            return
        }
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val repo = host.repo
                Data(
                    order = repo.orders.byId(id),
                    lines = repo.orders.lines(id, activeOnly = true),
                    profile = repo.profile.get(),
                    printKot = repo.printer.get().printKot
                )
            }
            if (_binding == null) return@launch
            order = data.order
            lines = data.lines
            profile = data.profile
            printKot = data.printKot
            if (order == null || lines.isEmpty()) {
                host.leave()
                return@launch
            }
            render()
        }
    }

    private fun render() {
        val current = order ?: return
        binding.txtTitle.text = "${current.title}  .  ${current.type.label}"
        binding.txtSubtitle.text =
            "Order #${current.orderNo}  .  started ${DateUtil.time(current.createdAt)}"

        binding.listLines.removeAllViews()
        lines.forEach { binding.listLines.addView(lineRow(it)) }

        val subtotal = lines.sumOf { it.amount }
        totals = GstCalc.totals(subtotal, state.discountType, state.discountValue, profile)
        renderTotals()

        binding.btnBill.text = "Bill ${Money.rs(totals.total)}"
        binding.btnSaveOpen.text = if (printKot) "Save + KOT" else "Save order"
        binding.btnCustomer.text =
            if (state.customerName.isBlank()) "Customer" else state.customerName.take(10)
        binding.btnDiscount.text =
            if (state.discountType == DiscountType.NONE) "Discount"
            else "- ${Money.short(totals.discount)}"
    }

    private fun renderTotals() {
        binding.boxTotals.removeAllViews()
        addTotal("Subtotal (${lines.sumOf { it.qty }} items)", Money.rsPlain(totals.subtotal))
        if (totals.discount > 0) addTotal("Discount", "- " + Money.rsPlain(totals.discount))

        when (profile.gstMode) {
            GstMode.REGULAR -> {
                addTotal("CGST ${totals.halfRateText}%", Money.rsPlain(totals.cgst))
                addTotal("SGST ${totals.halfRateText}%", Money.rsPlain(totals.sgst))
            }
            GstMode.COMPOSITION -> addTotal("GST", "Not collected")
            GstMode.NONE -> addTotal("GST", "Not applicable")
        }
        if (totals.roundOff != 0L) addTotal("Round off", Money.rsPlain(totals.roundOff))
        binding.txtTotal.text = Money.rsPlain(totals.total)
    }

    private fun addTotal(label: String, value: String) {
        val row = RowTotalLineBinding.inflate(layoutInflater, binding.boxTotals, false)
        row.txtLabel.text = label
        row.txtValue.text = value
        binding.boxTotals.addView(row.root)
    }

    private fun lineRow(line: OrderLine): View {
        val row = RowCartLineBinding.inflate(layoutInflater, binding.listLines, false)
        row.txtName.text = line.displayName
        row.txtQty.text = line.qty.toString()
        row.txtAmount.text = Money.rs(line.amount)

        val bits = mutableListOf(Money.rs(line.rate))
        if (line.kotNo > 0) bits += "KOT ${line.kotNo} sent"
        else if (printKot) bits += "not sent to kitchen"
        if (line.note.isNotBlank()) bits += "Note: ${line.note}"
        row.txtMeta.text = bits.joinToString("  .  ")

        row.btnPlus.setOnClickListener { changeQty(line, line.qty + 1) }
        row.btnMinus.setOnClickListener { changeQty(line, line.qty - 1) }
        row.root.setOnLongClickListener {
            openLineOptions(line)
            true
        }
        return row.root
    }

    /**
     * Dropping to zero is a removal before the kitchen sees it, and a
     * cancellation with a reason after (FR-3.7).
     */
    private fun changeQty(line: OrderLine, qty: Int) {
        if (!canEdit()) return
        if (qty <= 0) {
            if (line.kotNo > 0) {
                cancelLine(line)
            } else {
                runUpdate { host.repo.orders.setQty(line.id, 0) }
            }
            return
        }
        if (line.kotNo > 0 && qty < line.qty) {
            toast("This went to the kitchen. Cancel it with a reason instead.")
            return
        }
        runUpdate { host.repo.orders.setQty(line.id, qty) }
    }

    private fun cancelLine(line: OrderLine) {
        ReasonSheet.newInstance(
            title = "Cancel ${line.displayName}?",
            message = "It has already gone to the kitchen, so the owner PIN is needed.",
            needsOwnerPin = !ownerVerified
        ) { reason ->
            runUpdate { host.repo.orders.cancelLine(line.id, reason) }
        }.show(parentFragmentManager, "cancel-line")
    }

    private fun openLineOptions(line: OrderLine) {
        if (!canEdit()) return
        lifecycleScope.launch {
            val item = withContext(Dispatchers.IO) { host.repo.menu.itemById(line.itemId) }
                ?: MenuItem(id = line.itemId, name = line.name, price = line.rate)
            ItemOptionsSheet.newInstance(
                item, line.portion, line.note, allowRemove = line.kotNo == 0
            ) { portion, note, remove ->
                when {
                    remove -> runUpdate { host.repo.orders.setQty(line.id, 0) }
                    else -> runUpdate {
                        host.repo.orders.setNote(line.id, note)
                        if (portion != line.portion) {
                            host.repo.orders.setPortion(line.id, portion, item.rateFor(portion))
                        }
                    }
                }
            }.show(parentFragmentManager, "line-options")
        }
    }

    private fun editDiscount() {
        if (!canEdit()) return
        val subtotal = lines.sumOf { it.amount }
        DiscountSheet.newInstance(
            subtotal = subtotal,
            type = state.discountType,
            value = state.discountValue,
            // A small discount is the cashier's call; past the canteen's
            // limit it is the owner's, however the app was opened.
            limitBp = profile.discountLimitBp,
            alreadyVerified = ownerVerified
        ) { type, value ->
            state.discountType = type
            state.discountValue = value
            render()
        }.show(parentFragmentManager, "discount")
    }

    private fun editCustomer() {
        if (!canEdit()) return
        CustomerSheet.newInstance(state.customerName, state.customerPhone) { name, phone ->
            state.customerName = name
            state.customerPhone = phone
            render()
        }.show(parentFragmentManager, "customer")
    }

    private fun cancelOrder() {
        if (!canEdit()) return
        val sentToKitchen = lines.any { it.kotNo > 0 }
        ReasonSheet.newInstance(
            title = "Cancel this order?",
            message = "The order stays on record with the reason and your name.",
            needsOwnerPin = sentToKitchen && !ownerVerified
        ) { reason ->
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { host.repo.orders.cancelOrder(state.orderId, reason) }
                toast("Order cancelled")
                host.finish()
            }
        }.show(parentFragmentManager, "cancel-order")
    }

    private fun addMore() {
        if (!canEdit()) return
        host.show(NewOrderFragment())
    }

    /** Keeps the table running; prints a KOT for new lines when enabled. */
    private fun saveOpen() {
        val current = order ?: return
        lifecycleScope.launch {
            if (!printKot) {
                toast("${current.title} saved as open")
                host.finish()
                return@launch
            }
            if (!canEdit()) return@launch
            val fresh = lines.filter { it.kotNo == 0 }
            if (fresh.isEmpty()) {
                toast("Nothing new for the kitchen")
                host.finish()
                return@launch
            }
            val kotNo = withContext(Dispatchers.IO) { host.repo.orders.stampKot(current.id) }
            val outcome = PrintService(requireContext())
                .printKot(current, fresh, kotNo, host.signedIn?.name.orEmpty())
            toast(outcome.message)
            host.finish()
        }
    }

    private fun goToPayment() {
        if (!canEdit()) return
        if (lines.isEmpty()) {
            toast("Add an item first")
            return
        }
        host.show(PaymentFragment())
    }

    private fun runUpdate(block: () -> Unit) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { block() }
            load()
        }
    }

    private data class Data(
        val order: Order?,
        val lines: List<OrderLine>,
        val profile: Profile,
        val printKot: Boolean
    )

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
