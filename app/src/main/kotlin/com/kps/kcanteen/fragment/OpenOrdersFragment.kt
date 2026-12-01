package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.databinding.FragmentOpenOrdersBinding
import com.kps.kcanteen.databinding.RowOpenOrderBinding
import com.kps.kcanteen.model.OpenOrderRow
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screen 7 — every running table and room, oldest first. */
class OpenOrdersFragment : Fragment() {

    private var _binding: FragmentOpenOrdersBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOpenOrdersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.header.txtTitle.text = "Open orders"
        binding.header.btnBack.setOnClickListener { host.back() }
        binding.btnNewOrder.setOnClickListener { host.startNewOrder() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) { host.repo.orders.openOrders() }
            if (_binding == null) return@launch
            val total = rows.sumOf { it.total }
            binding.header.txtSubtitle.text =
                "${rows.size} running  .  ${Money.rs(total)} on the floor"
            binding.header.txtSubtitle.visible(rows.isNotEmpty())
            binding.txtEmpty.visible(rows.isEmpty())
            binding.listOpen.removeAllViews()
            rows.forEach { binding.listOpen.addView(row(it)) }
        }
    }

    private fun row(row: OpenOrderRow): View {
        val item = RowOpenOrderBinding.inflate(layoutInflater, binding.listOpen, false)
        item.txtBadge.text = row.order.badge
        item.txtTitle.text = "${row.order.title}  .  ${row.order.type.label}"
        item.txtMeta.text = "${row.itemCount} items  .  " + DateUtil.elapsed(row.order.createdAt)
        item.txtTotal.text = Money.rs(row.total)
        item.root.setOnClickListener { host.openOrder(row.order.id) }
        return item.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
