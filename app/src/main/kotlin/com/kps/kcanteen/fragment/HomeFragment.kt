package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.databinding.FragmentHomeBinding
import com.kps.kcanteen.databinding.RowOpenOrderBinding
import com.kps.kcanteen.model.OpenOrderRow
import com.kps.kcanteen.model.PayMode
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen 2 — the day at a glance and the one button that matters.
 * Reloads on every resume so a bill taken on the order screen shows here.
 */
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val host get() = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnNewOrder.setOnClickListener { host.startNewOrder() }
        binding.btnSeeAll.setOnClickListener { host.show(OpenOrdersFragment()) }

        quickAction(binding.actReports.root, R.drawable.ic_reports, "Reports") {
            host.show(ReportsFragment())
        }
        quickAction(binding.actDayEnd.root, R.drawable.ic_moon, "Day end") {
            host.show(DayEndFragment())
        }
        quickAction(binding.actMenu.root, R.drawable.ic_menu_list, "Menu") {
            host.show(MenuMasterFragment())
        }
        quickAction(binding.actSettings.root, R.drawable.ic_settings, "Settings") {
            host.show(SettingsFragment())
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun quickAction(root: View, icon: Int, label: String, onClick: () -> Unit) {
        root.findViewById<android.widget.ImageView>(R.id.img).setImageResource(icon)
        root.findViewById<android.widget.TextView>(R.id.txt).text = label
        root.findViewById<View>(R.id.box).setOnClickListener { onClick() }
        root.setOnClickListener { onClick() }
    }

    private fun load() {
        val repo = host.repo
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val today = repo.today()
                val modes = repo.reports.byModeOn(today)
                HomeData(
                    businessDate = today,
                    canteenName = repo.profile.get().name,
                    sales = repo.reports.salesOn(today),
                    bills = repo.reports.billCountOn(today),
                    cash = modes[PayMode.CASH] ?: 0L,
                    digital = (modes[PayMode.UPI] ?: 0L) + (modes[PayMode.CARD] ?: 0L),
                    open = repo.orders.openOrders(),
                    printerReady = repo.printer.get().configured
                )
            }
            if (_binding == null) return@launch
            render(data)
        }
    }

    private fun render(data: HomeData) {
        val who = host.signedIn?.name.orEmpty()
        binding.txtDate.text = DateUtil.longDate(data.businessDate) +
            if (who.isBlank()) "" else "  .  $who"
        binding.txtCanteen.text = data.canteenName.ifBlank { getString(R.string.app_name) }
        binding.txtSales.text = Money.rs(data.sales)
        binding.txtBills.text = data.bills.toString()
        binding.txtCash.text = Money.rs(data.cash)
        binding.txtDigital.text = Money.rs(data.digital)

        binding.txtPrinter.text = if (data.printerReady) "Printer set" else "No printer"
        binding.txtPrinter.setTextColor(
            requireContext().getColor(
                if (data.printerReady) R.color.success else R.color.text_secondary
            )
        )
        binding.pillPrinter.setBackgroundResource(
            if (data.printerReady) R.drawable.bg_pill_success else R.drawable.bg_card_muted
        )
        binding.pillPrinter.setOnClickListener { startActivity(com.kps.kcanteen.activity.SetupActivity.editIntent(requireContext(), 3)) }

        binding.txtOpenHeading.text = "Open orders (${data.open.size})"
        binding.btnSeeAll.visible(data.open.size > 3)
        binding.txtNoOpen.visible(data.open.isEmpty())
        binding.listOpen.removeAllViews()
        data.open.take(3).forEach { row -> binding.listOpen.addView(openRow(row)) }
    }

    private fun openRow(row: OpenOrderRow): View {
        val item = RowOpenOrderBinding.inflate(layoutInflater, binding.listOpen, false)
        item.txtBadge.text = row.order.badge
        item.txtTitle.text = "${row.order.title}  .  ${row.order.type.label}"
        item.txtMeta.text = "${row.itemCount} items  .  " +
            DateUtil.elapsed(row.order.createdAt)
        item.txtTotal.text = Money.rs(row.total)
        item.root.setOnClickListener { host.openOrder(row.order.id) }
        return item.root
    }

    private data class HomeData(
        val businessDate: String,
        val canteenName: String,
        val sales: Long,
        val bills: Int,
        val cash: Long,
        val digital: Long,
        val open: List<OpenOrderRow>,
        val printerReady: Boolean
    )

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
