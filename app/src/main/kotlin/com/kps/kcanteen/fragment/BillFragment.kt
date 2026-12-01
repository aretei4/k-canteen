package com.kps.kcanteen.fragment

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.OrderActivity
import com.kps.kcanteen.databinding.FragmentBillBinding
import com.kps.kcanteen.model.Bill
import com.kps.kcanteen.model.Order
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.Payment
import com.kps.kcanteen.print.PrintService
import com.kps.kcanteen.print.Slip
import com.kps.kcanteen.print.SlipImage
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen 6 — the slip as the paper will read it, with reprint and share.
 * Reprints are marked DUPLICATE (FR-4.3) and counted on the bill.
 */
class BillFragment : Fragment() {

    private var _binding: FragmentBillBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as OrderActivity

    private var billId = 0L
    private var printNow = false

    private var bill: Bill? = null
    private var order: Order? = null
    private var lines: List<OrderLine> = emptyList()
    private var payments: List<Payment> = emptyList()
    private var slip: Slip? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBillBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        billId = arguments?.getLong(ARG_BILL_ID) ?: 0L
        printNow = arguments?.getBoolean(ARG_PRINT) ?: false

        binding.btnClose.setOnClickListener { host.finish() }
        binding.btnNext.setOnClickListener { host.finish() }
        binding.btnReprint.setOnClickListener { print(duplicate = true) }
        binding.btnShare.setOnClickListener { share() }

        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val repo = host.repo
                val b = repo.bills.byId(billId)
                Data(
                    bill = b,
                    order = b?.let { repo.orders.byId(it.orderId) },
                    lines = b?.let { repo.orders.lines(it.orderId, activeOnly = true) }.orEmpty(),
                    payments = b?.let { repo.bills.payments(it.id) }.orEmpty()
                )
            }
            if (_binding == null) return@launch
            bill = data.bill
            order = data.order
            lines = data.lines
            payments = data.payments
            if (bill == null || order == null) {
                toast("Bill not found")
                host.finish()
                return@launch
            }
            render(duplicate = false)
            if (printNow) {
                printNow = false
                print(duplicate = false)
            }
        }
    }

    private fun render(duplicate: Boolean) {
        val current = bill ?: return
        val currentOrder = order ?: return
        val built = PrintService(requireContext())
            .previewBill(current, currentOrder, lines, payments, duplicate)
        slip = built
        binding.txtSlip.text = built.asText()
        binding.txtTitle.text = "Bill ${current.billNo}"
        binding.txtPaidPill.text = payments.joinToString(" + ") { it.mode.label }
            .ifBlank { "Saved" }
            .let { "Paid  .  $it" }
    }

    private fun print(duplicate: Boolean) {
        val current = bill ?: return
        val currentOrder = order ?: return
        binding.btnReprint.isEnabled = false
        lifecycleScope.launch {
            val outcome = PrintService(requireContext())
                .printBill(current, currentOrder, lines, payments, duplicate)
            if (outcome.ok) {
                withContext(Dispatchers.IO) { host.repo.bills.bumpPrintCount(current.id) }
            }
            if (_binding == null) return@launch
            binding.btnReprint.isEnabled = true
            toast(outcome.message)
        }
    }

    /** Shares a PNG of the slip — what a guest expects to get on WhatsApp. */
    private fun share() {
        val built = slip ?: return
        val current = bill ?: return
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                SlipImage.png(requireContext(), built, current.billNo)
            }
            val uri: Uri = FileProvider.getUriForFile(
                requireContext(),
                "${requireContext().packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Bill ${current.billNo}  .  ${Money.rs(current.total)}"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share bill"))
        }
    }

    private data class Data(
        val bill: Bill?,
        val order: Order?,
        val lines: List<OrderLine>,
        val payments: List<Payment>
    )

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_BILL_ID = "bill_id"
        private const val ARG_PRINT = "print"

        fun newInstance(billId: Long, printNow: Boolean) = BillFragment().apply {
            arguments = Bundle().apply {
                putLong(ARG_BILL_ID, billId)
                putBoolean(ARG_PRINT, printNow)
            }
        }
    }
}
