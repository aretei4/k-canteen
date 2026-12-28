package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.OrderActivity
import com.kps.kcanteen.adapter.MenuGridAdapter
import com.kps.kcanteen.databinding.FragmentNewOrderBinding
import com.kps.kcanteen.model.Category
import com.kps.kcanteen.model.CartLine
import com.kps.kcanteen.model.MenuItem
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.OrderType
import com.kps.kcanteen.model.Portion
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen 3 — order type, the item grid and the running cart bar (FR-3.1 to 3.3).
 *
 * The order row is created on the first tap, not on entering the screen, so
 * backing out without ordering leaves nothing behind.
 */
class NewOrderFragment : Fragment() {

    private var _binding: FragmentNewOrderBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as OrderActivity
    private val state get() = host.state

    private lateinit var adapter: MenuGridAdapter
    private var categories: List<Category> = emptyList()
    private var selectedCategory = 0L
    private var items: List<MenuItem> = emptyList()
    private var lines: List<OrderLine> = emptyList()
    private var businessDate = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNewOrderBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { host.leave() }
        binding.tabDineIn.setOnClickListener { pickType(OrderType.DINE_IN) }
        binding.tabTakeaway.setOnClickListener { pickType(OrderType.TAKEAWAY) }
        binding.tabRoom.setOnClickListener { pickType(OrderType.ROOM) }
        binding.btnReview.setOnClickListener { review() }

        binding.edtSeat.setText(state.seat)
        binding.edtSeat.addTextChangedListener(SimpleWatcher { state.seat = it.trim() })
        binding.edtSearch.addTextChangedListener(SimpleWatcher { applyFilter() })

        adapter = MenuGridAdapter(
            businessDate = { businessDate },
            qtyOf = { item -> lines.filter { it.itemId == item.id && it.isActive }.sumOf { it.qty } },
            halfQtyOf = { item ->
                lines.filter { it.itemId == item.id && it.isActive && it.portion == Portion.HALF }
                    .sumOf { it.qty }
            },
            onAdd = { add(it, Portion.FULL, "") },
            onAddHalf = { add(it, Portion.HALF, "") },
            onRemove = { removeOne(it) },
            onLongPress = { showOptions(it) }
        )
        binding.gridItems.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.gridItems.adapter = adapter

        pickType(state.orderType)
        load()
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) reloadLines()
    }

    private fun pickType(type: OrderType) {
        state.orderType = type
        listOf(
            binding.tabDineIn to OrderType.DINE_IN,
            binding.tabTakeaway to OrderType.TAKEAWAY,
            binding.tabRoom to OrderType.ROOM
        ).forEach { (tab, value) ->
            val on = value == type
            tab.setBackgroundResource(if (on) R.drawable.bg_card else 0)
            tab.setTextColor(
                requireContext().getColor(if (on) R.color.text_primary else R.color.text_secondary)
            )
            tab.typeface = if (on) android.graphics.Typeface.DEFAULT_BOLD
            else android.graphics.Typeface.DEFAULT
        }
        binding.lblSeat.text = when (type) {
            OrderType.DINE_IN -> "Table"
            OrderType.ROOM -> "Room"
            OrderType.TAKEAWAY -> ""
        }
        val needsSeat = type != OrderType.TAKEAWAY
        binding.lblSeat.visible(needsSeat)
        binding.edtSeat.visible(needsSeat)
        updateCartBar()
    }

    private fun load() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val repo = host.repo
                Triple(repo.today(), repo.menu.categories(), repo.menu.items())
            }
            if (_binding == null) return@launch
            businessDate = data.first
            categories = data.second
            items = data.third
            adapter.notifyDataSetChanged()
            renderCategories()
            applyFilter()
            reloadLines()
        }
    }

    private fun reloadLines() {
        val id = state.orderId
        if (id <= 0) {
            lines = emptyList()
            adapter.notifyDataSetChanged()
            updateCartBar()
            return
        }
        lifecycleScope.launch {
            lines = withContext(Dispatchers.IO) { host.repo.orders.lines(id, activeOnly = true) }
            if (_binding == null) return@launch
            adapter.notifyDataSetChanged()
            updateCartBar()
        }
    }

    private fun renderCategories() {
        binding.rowCategories.removeAllViews()
        val all = listOf(Category(id = 0, name = "All")) + categories
        all.forEach { category ->
            val chip = LayoutInflater.from(requireContext())
                .inflate(R.layout.chip_filter, binding.rowCategories, false) as TextView
            chip.text = category.name
            val on = category.id == selectedCategory
            chip.setBackgroundResource(
                if (on) R.drawable.bg_chip_on_dark else R.drawable.bg_chip_off
            )
            chip.setTextColor(
                requireContext().getColor(if (on) R.color.white else R.color.text_primary)
            )
            chip.setOnClickListener {
                selectedCategory = category.id
                renderCategories()
                applyFilter()
            }
            binding.rowCategories.addView(chip)
        }
    }

    private fun applyFilter() {
        val query = binding.edtSearch.text?.toString()?.trim().orEmpty()
        val filtered = items.filter { item ->
            val byCategory = selectedCategory == 0L || item.categoryId == selectedCategory
            val byQuery = query.isBlank() ||
                item.name.contains(query, true) ||
                item.localName.contains(query, true) ||
                item.shortCode.startsWith(query, true)
            byCategory && byQuery && item.available
        }
        adapter.submitList(filtered)
        binding.txtEmpty.visible(filtered.isEmpty())
        binding.txtEmpty.text = when {
            items.isEmpty() -> "No items yet. Add them under Menu."
            else -> "Nothing matches that search."
        }
    }

    // ── cart ───────────────────────────────────────────────────────────────

    /** Creates the order lazily, then writes the line straight to the table. */
    private fun add(item: MenuItem, portion: Portion, note: String) {
        if (!canEdit()) return
        lifecycleScope.launch {
            val repo = host.repo
            val id = withContext(Dispatchers.IO) {
                if (state.orderId > 0) state.orderId
                else repo.orders.create(
                    state.orderType,
                    if (state.orderType == OrderType.DINE_IN) state.seat else "",
                    if (state.orderType == OrderType.ROOM) state.seat else "",
                    repo.today(),
                    host.signedIn?.id ?: 0L
                ).also { state.orderId = it }
            }

            withContext(Dispatchers.IO) {
                val existing = repo.orders.lines(id, activeOnly = true).firstOrNull {
                    it.itemId == item.id && it.portion == portion &&
                        it.note == note && it.kotNo == 0
                }
                if (existing != null) repo.orders.setQty(existing.id, existing.qty + 1)
                else repo.orders.addLine(id, CartLine(item, portion, 1, note))
            }
            reloadLines()
        }
    }

    private fun removeOne(item: MenuItem) {
        if (!canEdit()) return
        val id = state.orderId
        if (id <= 0) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val repo = host.repo
                val existing = repo.orders.lines(id, activeOnly = true)
                    .lastOrNull { it.itemId == item.id }
                if (existing != null) {
                    if (existing.kotNo > 0) return@withContext
                    repo.orders.setQty(existing.id, existing.qty - 1)
                }
            }
            reloadLines()
        }
    }

    private fun showOptions(item: MenuItem) {
        ItemOptionsSheet.newInstance(item, Portion.FULL, "") { portion, note, remove ->
            if (!remove) add(item, portion, note)
        }.show(parentFragmentManager, "item-options")
    }

    private fun updateCartBar() {
        val count = lines.sumOf { it.qty }
        val total = lines.sumOf { it.amount }
        binding.barCart.visible(count > 0)
        binding.txtCartLine.text = "$count items  .  ${Money.rs(total)}"
        binding.txtCartMeta.text = seatLabel()
    }

    private fun seatLabel(): String = when (state.orderType) {
        OrderType.DINE_IN -> if (state.seat.isBlank()) "Dine-in" else "Table ${state.seat}  .  Dine-in"
        OrderType.ROOM -> if (state.seat.isBlank()) "Room service" else "Room ${state.seat}"
        OrderType.TAKEAWAY -> "Takeaway"
    }

    private fun review() {
        if (!canEdit()) return
        if (state.orderType != OrderType.TAKEAWAY && state.seat.isBlank()) {
            binding.edtSeat.error = "Needed"
            toast(
                if (state.orderType == OrderType.DINE_IN) "Enter the table number"
                else "Enter the room number"
            )
            return
        }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val repo = host.repo
                repo.orders.byId(state.orderId)?.let { order ->
                    repo.orders.updateHeader(
                        order.copy(
                            type = state.orderType,
                            tableNo = if (state.orderType == OrderType.DINE_IN) state.seat else "",
                            roomNo = if (state.orderType == OrderType.ROOM) state.seat else ""
                        )
                    )
                }
            }
            host.show(CartFragment())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
