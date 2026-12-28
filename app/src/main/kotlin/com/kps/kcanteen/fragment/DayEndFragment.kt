package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.backup.BackupManager
import com.kps.kcanteen.databinding.FragmentDayEndBinding
import com.kps.kcanteen.databinding.RowTotalLineBinding
import com.kps.kcanteen.model.DayClose
import com.kps.kcanteen.model.DaySummary
import com.kps.kcanteen.model.PayMode
import com.kps.kcanteen.print.PrintService
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.confirm
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Screen 8 — day-end close (FR-6).
 *
 * Closing locks the day's bills, carries any running table into tomorrow and
 * writes a backup, because the day's takings should never depend on one phone.
 */
class DayEndFragment : Fragment() {

    private var _binding: FragmentDayEndBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as MainActivity

    private var summary = DaySummary()
    private var businessDate = ""
    private var closing = false

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDayEndBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.header.txtTitle.text = "Day-end close"
        binding.header.btnBack.setOnClickListener { host.back() }
        binding.edtCash.addTextChangedListener(SimpleWatcher { updateDifference() })
        binding.btnClose.setOnClickListener { confirmClose() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val repo = host.repo
                val date = repo.today()
                val open = repo.orders.openOrders()
                repo.reports.daySummary(date, open, repo.dayClose.get(date)) to date
            }
            if (_binding == null) return@launch
            summary = data.first
            businessDate = data.second
            render()
        }
    }

    private fun render() {
        binding.header.txtSubtitle.text = "Business date: ${DateUtil.longDate(businessDate)}"
        binding.header.txtSubtitle.visible(true)

        binding.txtSales.text = Money.rs(summary.totalSales)
        binding.txtBills.text = summary.billCount.toString()

        binding.boxBreakdown.removeAllViews()
        PayMode.phase1.forEach { mode ->
            line(mode.label, Money.rs(summary.byMode[mode] ?: 0L))
        }
        line("Discounts given", Money.rs(summary.discounts))
        line(
            "Cancelled bills",
            "${summary.cancelledCount}  .  ${Money.rs(summary.cancelledValue)}"
        )

        val open = summary.openOrders
        binding.boxWarn.visible(open.isNotEmpty())
        if (open.isNotEmpty()) {
            val names = open.joinToString(", ") { it.order.title }
            binding.txtWarn.text =
                "${open.size} open order(s): $names. Bill them, or close to carry them into tomorrow."
        }

        val closed = summary.closed
        binding.txtClosed.visible(closed != null)
        binding.boxCash.visible(closed == null)
        binding.btnClose.isEnabled = closed == null
        if (closed != null) {
            binding.txtClosed.text = "Closed at ${DateUtil.time(closed.closedAt)}  .  " +
                "counted ${Money.rs(closed.cashActual)}"
            binding.btnClose.text = "Already closed"
            binding.txtCloseHint.text = "Reprint the summary from Reports."
        } else {
            binding.edtCash.setText(Money.short(summary.cash))
            binding.txtExpected.text = "Expected cash ${Money.rs(summary.cash)}"
            updateDifference()
        }
    }

    private fun line(label: String, value: String) {
        val row = RowTotalLineBinding.inflate(layoutInflater, binding.boxBreakdown, false)
        row.txtLabel.text = label
        row.txtValue.text = value
        binding.boxBreakdown.addView(row.root)
    }

    private fun updateDifference() {
        val counted = Money.parseOrZero(binding.edtCash.text?.toString())
        val diff = counted - summary.cash
        binding.txtDiff.text = when {
            diff == 0L -> "Tallies"
            diff < 0 -> "Short ${Money.rs(abs(diff))}"
            else -> "Excess ${Money.rs(diff)}"
        }
        binding.txtDiff.setTextColor(
            requireContext().getColor(
                when {
                    diff == 0L -> R.color.success
                    diff < 0 -> R.color.danger
                    else -> R.color.text_primary
                }
            )
        )
    }

    private fun confirmClose() {
        if (closing || !canEdit()) return
        val open = summary.openOrders
        val message = buildString {
            append("Today's ${summary.billCount} bills will be locked. ")
            if (open.isNotEmpty()) {
                append("${open.size} open order(s) move to the next business day. ")
            }
            append("This cannot be undone.")
        }
        requireContext().confirm("Close ${DateUtil.shortDate(businessDate)}?", message, "Close day") {
            close()
        }
    }

    private fun close() {
        closing = true
        binding.btnClose.isEnabled = false
        val counted = Money.parseOrZero(binding.edtCash.text?.toString())

        lifecycleScope.launch {
            val record = DayClose(
                businessDate = businessDate,
                totalSales = summary.totalSales,
                billCount = summary.billCount,
                cashExpected = summary.cash,
                cashActual = counted,
                difference = counted - summary.cash,
                closedBy = host.signedIn?.id ?: 0L,
                closedAt = System.currentTimeMillis()
            )

            withContext(Dispatchers.IO) {
                val repo = host.repo
                repo.dayClose.save(record)
                repo.bills.lockDay(businessDate)
                repo.orders.carryForward(businessDate, DateUtil.plusDays(businessDate, 1))
            }

            val printed = PrintService(requireContext()).printDayEnd(
                summary.copy(closed = record), host.signedIn?.name.orEmpty()
            )

            val backup = BackupManager(requireContext()).backupToStorage()
            val backupNote = when (backup) {
                is BackupManager.Result.Ok -> "Backup saved."
                is BackupManager.Result.Failed -> "Backup failed: ${backup.message}"
            }

            toast("Day closed. ${printed.message} $backupNote")
            closing = false
            load()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
