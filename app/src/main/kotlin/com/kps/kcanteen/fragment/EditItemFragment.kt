package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.databinding.FragmentEditItemBinding
import com.kps.kcanteen.model.Category
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.MenuItem
import com.kps.kcanteen.model.Profile
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.confirm
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screen 10b — add or edit one menu item (FR-2.2). */
class EditItemFragment : Fragment() {

    private var _binding: FragmentEditItemBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as MainActivity

    private var itemId = 0L
    private var item: MenuItem? = null
    private var categories: List<Category> = emptyList()
    private var profile = Profile()
    private var isVeg = true
    private var businessDate = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEditItemBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        itemId = arguments?.getLong(ARG_ID) ?: 0L

        binding.header.txtTitle.text = if (itemId > 0) "Edit item" else "Add item"
        binding.header.btnBack.setOnClickListener { host.back() }
        binding.header.btnActionIcon.visible(itemId > 0)
        binding.header.btnActionIcon.setOnClickListener { confirmDelete() }

        binding.optVeg.setOnClickListener { pickVeg(true) }
        binding.optNonVeg.setOnClickListener { pickVeg(false) }
        binding.swHalf.setOnCheckedChangeListener { _, checked ->
            binding.boxHalfPrice.visible(checked)
        }
        binding.btnSave.setOnClickListener { save() }

        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val repo = host.repo
                Triple(
                    repo.menu.categories(),
                    if (itemId > 0) repo.menu.itemById(itemId) else null,
                    repo.profile.get() to repo.today()
                )
            }
            if (_binding == null) return@launch
            categories = data.first
            item = data.second
            profile = data.third.first
            businessDate = data.third.second

            if (categories.isEmpty()) {
                toast("Add a category first")
            }
            binding.spnCategory.adapter = ArrayAdapter(
                requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                categories.map { it.name }
            )

            binding.txtTaxNote.text = when (profile.gstMode) {
                GstMode.REGULAR ->
                    if (profile.taxInclusive) "Price includes GST at ${profile.gstRateText}%"
                    else "Price excludes GST  .  ${profile.gstRateText}% added at billing"
                GstMode.COMPOSITION -> "No GST is charged on the bill"
                GstMode.NONE -> "No GST is charged on the bill"
            }

            item?.let { existing ->
                binding.edtName.setText(existing.name)
                binding.edtLocal.setText(existing.localName)
                binding.edtCode.setText(existing.shortCode)
                binding.edtPrice.setText(Money.short(existing.price))
                binding.edtHalfPrice.setText(
                    if (existing.halfPrice > 0) Money.short(existing.halfPrice) else ""
                )
                binding.swHalf.isChecked = existing.hasHalf
                binding.swAvailable.isChecked = existing.available
                binding.swOutOfStock.isChecked = existing.outOfStockOn(businessDate)
                isVeg = existing.isVeg
                val index = categories.indexOfFirst { it.id == existing.categoryId }
                if (index >= 0) binding.spnCategory.setSelection(index)
            } ?: run {
                binding.swAvailable.isChecked = true
            }

            binding.boxHalfPrice.visible(binding.swHalf.isChecked)
            pickVeg(isVeg)
        }
    }

    private fun pickVeg(veg: Boolean) {
        isVeg = veg
        binding.optVeg.setBackgroundResource(
            if (veg) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
        binding.optNonVeg.setBackgroundResource(
            if (!veg) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
    }

    private fun save() {
        if (!canEdit()) return
        val name = binding.edtName.text?.toString()?.trim().orEmpty()
        if (name.isBlank()) {
            binding.edtName.error = "Name is needed"
            return
        }
        val price = Money.parse(binding.edtPrice.text?.toString())
        if (price == null || price <= 0) {
            binding.edtPrice.error = "Enter a price"
            return
        }
        if (categories.isEmpty()) {
            toast("Add a category first")
            return
        }
        val categoryIndex = binding.spnCategory.selectedItemPosition
            .coerceIn(0, categories.size - 1)
        val hasHalf = binding.swHalf.isChecked
        val halfPrice = Money.parse(binding.edtHalfPrice.text?.toString()) ?: 0L
        if (hasHalf && halfPrice <= 0) {
            binding.edtHalfPrice.error = "Enter the half price"
            return
        }
        if (hasHalf && halfPrice >= price) {
            binding.edtHalfPrice.error = "Half should cost less than full"
            return
        }

        val categoryId = categories[categoryIndex].id
        val draft = MenuItem(
            id = itemId,
            categoryId = categoryId,
            name = name,
            localName = binding.edtLocal.text?.toString()?.trim().orEmpty(),
            shortCode = binding.edtCode.text?.toString()?.trim().orEmpty(),
            price = price,
            halfPrice = if (hasHalf) halfPrice else 0L,
            hasHalf = hasHalf,
            isVeg = isVeg,
            available = binding.swAvailable.isChecked,
            outOfStockDate = if (binding.swOutOfStock.isChecked) businessDate else null,
            sort = item?.sort ?: 0
        )

        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val repo = host.repo
                if (itemId > 0) {
                    repo.menu.updateItem(draft)
                } else {
                    repo.menu.addItem(draft.copy(sort = repo.menu.nextItemSort(categoryId)))
                }
            }
            toast("Saved")
            host.back()
        }
    }

    /** Hard delete only while the item has never been billed (FR-2.2). */
    private fun confirmDelete() {
        val existing = item ?: return
        if (!canEdit()) return
        if (existing.billedOnce) {
            requireContext().confirm(
                title = "Cannot delete ${existing.name}",
                message = "It already appears on bills. Turn it off instead so old bills stay correct.",
                positive = "Turn off",
                destructive = false
            ) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { host.repo.menu.setAvailable(existing.id, false) }
                    toast("${existing.name} turned off")
                    host.back()
                }
            }
            return
        }
        requireContext().confirm(
            title = "Delete ${existing.name}?",
            message = "This cannot be undone.",
            positive = "Delete",
            destructive = true
        ) {
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) { host.repo.menu.deleteItem(existing.id) }
                toast(if (ok) "Deleted" else "Could not delete")
                host.back()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "item_id"

        fun newInstance(itemId: Long) = EditItemFragment().apply {
            arguments = Bundle().apply { putLong(ARG_ID, itemId) }
        }
    }
}
