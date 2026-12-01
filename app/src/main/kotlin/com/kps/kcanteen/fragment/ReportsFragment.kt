package com.kps.kcanteen.fragment

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.databinding.FragmentReportsBinding
import com.kps.kcanteen.databinding.RowReportBinding
import com.kps.kcanteen.databinding.ViewBarBinding
import com.kps.kcanteen.model.DayPoint
import com.kps.kcanteen.print.PrintJob
import com.kps.kcanteen.print.SlipImage
import com.kps.kcanteen.print.SlipWriter
import com.kps.kcanteen.util.CsvUtil
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Screen 9 — reports (FR-7.1, 7.2, 7.3, 7.5 and the export in 7.9).
 * Item-wise, category-wise and payment-mode all read the same date range.
 */
class ReportsFragment : Fragment() {

    private enum class Tab(val label: String) {
        SALES("Sales"), ITEMS("Item-wise"), CATEGORY("Category"), PAYMENT("Payment")
    }

    private var _binding: FragmentReportsBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as MainActivity

    private var tab = Tab.SALES
    private var from = ""
    private var to = ""

    private var points: List<DayPoint> = emptyList()
    private var rows: List<Row> = emptyList()
    private var rangeTotal = 0L
    private var billCount = 0

    private data class Row(val name: String, val qty: String, val amount: Long)

    private val saveCsv = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        CsvUtil.writeToUri(requireContext(), uri, csv())
                    }
                    toast(if (ok) "Saved" else "Could not write that file")
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.header.txtTitle.text = "Reports"
        binding.header.btnBack.setOnClickListener { host.back() }
        binding.header.btnAction.visible(true)
        binding.header.btnAction.setOnClickListener { pickRange() }

        binding.btnCsv.setOnClickListener {
            saveCsv.launch(
                Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/csv")
                    .putExtra(Intent.EXTRA_TITLE, "kcanteen-${tab.name.lowercase()}-$from.csv")
            )
        }
        binding.btnPdf.setOnClickListener { sharePdf() }
        binding.btnPrint.setOnClickListener { print() }

        to = ""
        renderTabs()
        lifecycleScope.launch {
            val today = withContext(Dispatchers.IO) { host.repo.today() }
            to = today
            from = DateUtil.plusDays(today, -6)
            load()
        }
    }

    private fun renderTabs() {
        binding.rowTabs.removeAllViews()
        Tab.values().forEach { value ->
            val chip = LayoutInflater.from(requireContext())
                .inflate(R.layout.chip_filter, binding.rowTabs, false) as TextView
            chip.text = value.label
            val on = value == tab
            chip.setBackgroundResource(
                if (on) R.drawable.bg_chip_on_dark else R.drawable.bg_chip_off
            )
            chip.setTextColor(
                requireContext().getColor(if (on) R.color.white else R.color.text_primary)
            )
            chip.setOnClickListener {
                tab = value
                renderTabs()
                load()
            }
            binding.rowTabs.addView(chip)
        }
    }

    private fun pickRange() {
        val calendar = Calendar.getInstance().apply { time = DateUtil.parseKey(from) }
        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                val start = Calendar.getInstance().apply { set(year, month, day) }
                from = DateUtil.key(start.time)
                pickEnd()
            },
            calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).apply { setTitle("From") }.show()
    }

    private fun pickEnd() {
        val calendar = Calendar.getInstance().apply { time = DateUtil.parseKey(to) }
        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                val end = Calendar.getInstance().apply { set(year, month, day) }
                val key = DateUtil.key(end.time)
                if (key < from) {
                    toast("End date is before the start")
                } else {
                    to = key
                    load()
                }
            },
            calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).apply { setTitle("To") }.show()
    }

    private fun load() {
        if (from.isBlank() || to.isBlank()) return
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val reports = host.repo.reports
                val series = reports.dayPoints(from, to)
                val list = when (tab) {
                    Tab.SALES -> series.filter { it.total > 0 }.reversed().map {
                        Row(DateUtil.longDate(it.businessDate), "", it.total)
                    }
                    Tab.ITEMS -> reports.itemSales(from, to).map {
                        Row(it.name, it.qty.toString(), it.amount)
                    }
                    Tab.CATEGORY -> reports.categorySales(from, to).map {
                        Row(it.name, it.qty.toString(), it.amount)
                    }
                    Tab.PAYMENT -> reports.modeRows(from, to).map {
                        Row(it.mode.label, "${it.count} bills", it.amount)
                    }
                }
                Loaded(
                    series,
                    list,
                    reports.salesBetween(from, to),
                    reports.billCountBetween(from, to)
                )
            }
            if (_binding == null) return@launch
            points = data.series
            rows = data.rows
            rangeTotal = data.total
            billCount = data.bills
            render()
        }
    }

    private fun render() {
        binding.header.btnAction.text =
            "${DateUtil.shortDate(from)} – ${DateUtil.shortDate(to)}"
        binding.txtChartLabel.text = "${points.size}-day sales  .  $billCount bills"
        binding.txtChartTotal.text = Money.rs(rangeTotal)

        renderChart()

        binding.txtListLabel.text = when (tab) {
            Tab.SALES -> "Day by day"
            Tab.ITEMS -> "Top items"
            Tab.CATEGORY -> "By category"
            Tab.PAYMENT -> "By payment mode"
        }
        binding.txtListHint.text = if (tab == Tab.SALES) "Amount" else "Qty  .  Amount"

        binding.listRows.removeAllViews()
        rows.take(60).forEach { row ->
            val view = RowReportBinding.inflate(layoutInflater, binding.listRows, false)
            view.txtName.text = row.name
            view.txtQty.text = row.qty
            view.txtQty.visible(row.qty.isNotBlank())
            view.txtAmount.text = Money.rs(row.amount)
            binding.listRows.addView(view.root)
        }
        binding.txtEmpty.visible(rows.isEmpty())
    }

    /** A plain bar chart: tallest day in brand colour, the rest in grey. */
    private fun renderChart() {
        binding.rowBars.removeAllViews()
        binding.cardChart.visible(points.isNotEmpty())
        if (points.isEmpty()) return

        val shown = points.takeLast(14)
        val max = shown.maxOfOrNull { it.total } ?: 0L
        val maxHeightDp = 120
        shown.forEach { point ->
            val bar = ViewBarBinding.inflate(layoutInflater, binding.rowBars, false)
            val fraction = if (max > 0) point.total.toDouble() / max else 0.0
            val heightDp = (fraction * maxHeightDp).toInt().coerceAtLeast(3)
            val params = bar.bar.layoutParams
            params.height = (heightDp * resources.displayMetrics.density).toInt()
            bar.bar.layoutParams = params
            bar.bar.setBackgroundResource(
                if (point.total == max && max > 0) R.drawable.bg_bar_hi else R.drawable.bg_bar
            )
            bar.txtValue.text = if (point.total > 0) Money.compact(point.total) else ""
            bar.txtLabel.text = if (shown.size > 9) DateUtil.shortDate(point.businessDate).take(2)
            else point.label
            binding.rowBars.addView(bar.root)
        }
    }

    // ── export ─────────────────────────────────────────────────────────────

    private fun csv(): String {
        val header = when (tab) {
            Tab.SALES -> listOf("date", "amount")
            Tab.ITEMS -> listOf("item", "qty", "amount")
            Tab.CATEGORY -> listOf("category", "qty", "amount")
            Tab.PAYMENT -> listOf("mode", "bills", "amount")
        }
        val body = rows.map { row ->
            if (tab == Tab.SALES) listOf(row.name, Money.plain(row.amount))
            else listOf(row.name, row.qty, Money.plain(row.amount))
        }
        return CsvUtil.rowsToCsv(header, body)
    }

    private fun buildSlip(cols: Int) = SlipWriter(cols).apply {
        center("REPORT", bold = true)
        center(binding.txtListLabel.text.toString())
        rule()
        left("${DateUtil.shortDate(from)} to ${DateUtil.shortDate(to)}")
        pair("Bills", billCount.toString())
        pair("Total", Money.plain(rangeTotal), bold = true)
        rule()
        rows.take(40).forEach { row ->
            if (row.qty.isBlank()) pair(row.name, Money.plain(row.amount))
            else item(row.name, row.qty, "", Money.short(row.amount))
        }
        rule()
        center(DateUtil.time(System.currentTimeMillis()))
        blank(2)
    }.build()

    private fun print() {
        lifecycleScope.launch {
            val cols = withContext(Dispatchers.IO) { host.repo.printer.get().cols }
            val slip = buildSlip(cols)
            toast(PrintJob.send(requireContext(), slip))
        }
    }

    private fun sharePdf() {
        lifecycleScope.launch {
            val cols = withContext(Dispatchers.IO) { host.repo.printer.get().cols }
            val slip = buildSlip(cols)
            val file = withContext(Dispatchers.IO) {
                SlipImage.pdf(requireContext(), slip, "report-$from")
            }
            val uri = FileProvider.getUriForFile(
                requireContext(), "${requireContext().packageName}.fileprovider", file
            )
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Share report"
                )
            )
        }
    }

    private data class Loaded(
        val series: List<DayPoint>,
        val rows: List<Row>,
        val total: Long,
        val bills: Int
    )

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
