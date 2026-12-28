package com.kps.kcanteen.fragment

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.databinding.FragmentMenuMasterBinding
import com.kps.kcanteen.databinding.RowMenuItemBinding
import com.kps.kcanteen.model.Category
import com.kps.kcanteen.model.MenuItem
import com.kps.kcanteen.util.CsvUtil
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.alert
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen 10a — the menu master (FR-2.1 to 2.5).
 *
 * The switch on each row is availability, which is the thing an owner
 * changes ten times a day; everything else lives behind the item editor.
 */
class MenuMasterFragment : Fragment() {

    private var _binding: FragmentMenuMasterBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as MainActivity

    private var categories: List<Category> = emptyList()
    private var items: List<MenuItem> = emptyList()
    private var selectedCategory = 0L
    /** What the filter is currently showing — what a bulk action applies to. */
    private var shown: List<MenuItem> = emptyList()
    private var businessDate = ""

    private val importCsv = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { runImport(it) }
        }
    }

    private val exportCsv = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { runExport(it) }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMenuMasterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.header.txtTitle.text = "Menu master"
        binding.header.btnBack.setOnClickListener { host.back() }
        binding.header.btnAction.text = "CSV"
        binding.header.btnAction.visible(true)
        binding.header.btnAction.setOnClickListener { csvMenu() }

        binding.btnAdd.setOnClickListener { if (canEdit()) host.show(EditItemFragment.newInstance(0)) }
        // On an empty menu the fastest way out is the starter list, so the
        // empty state is the button rather than just a sentence.
        binding.txtEmpty.setOnClickListener { if (items.isEmpty()) addStarterMenu() }
        binding.edtSearch.addTextChangedListener(SimpleWatcher { render() })
    }

    override fun onResume() {
        super.onResume()
        load()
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
            binding.header.txtSubtitle.text =
                "${categories.size} categories  .  ${items.size} items"
            binding.header.txtSubtitle.visible(true)
            renderCategories()
            render()
        }
    }

    private fun renderCategories() {
        binding.rowCategories.removeAllViews()
        val all = listOf(Category(id = 0, name = "All (${items.size})")) + categories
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
                render()
            }
            binding.rowCategories.addView(chip)
        }
    }

    private fun render() {
        val query = binding.edtSearch.text?.toString()?.trim().orEmpty()
        shown = items.filter { item ->
            (selectedCategory == 0L || item.categoryId == selectedCategory) &&
                (query.isBlank() ||
                    item.name.contains(query, true) ||
                    item.localName.contains(query, true) ||
                    item.shortCode.startsWith(query, true))
        }
        binding.listItems.removeAllViews()
        shown.forEach { binding.listItems.addView(itemRow(it)) }
        binding.txtEmpty.visible(shown.isEmpty())
    }

    private fun itemRow(item: MenuItem): View {
        val row = RowMenuItemBinding.inflate(layoutInflater, binding.listItems, false)
        row.txtName.text = item.name
        row.txtPrice.text = Money.rs(item.price)
        row.dotVeg.setBackgroundResource(
            if (item.isVeg) R.drawable.bg_veg else R.drawable.bg_nonveg
        )
        row.txtMeta.text = listOf(item.shortCode, item.localName, item.categoryName)
            .filter { it.isNotBlank() }
            .joinToString("  .  ")
        val outOfStock = item.outOfStockOn(businessDate)
        row.txtStock.visible(outOfStock)
        row.root.alpha = if (item.available && !outOfStock) 1f else 0.55f

        row.swAvailable.setOnCheckedChangeListener(null)
        row.swAvailable.isChecked = item.available
        row.swAvailable.setOnCheckedChangeListener { _, checked ->
            if (!canEdit()) {
                render()
                return@setOnCheckedChangeListener
            }
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { host.repo.menu.setAvailable(item.id, checked) }
                load()
            }
        }

        row.root.setOnClickListener { host.show(EditItemFragment.newInstance(item.id)) }
        row.root.setOnLongClickListener {
            toggleOutOfStock(item, outOfStock)
            true
        }
        return row.root
    }

    /** FR-2.3 — one long-press marks an item gone for today only. */
    private fun toggleOutOfStock(item: MenuItem, currentlyOut: Boolean) {
        if (!canEdit()) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                host.repo.menu.setOutOfStock(item.id, if (currentlyOut) null else businessDate)
            }
            toast(
                if (currentlyOut) "${item.name} is back on" else "${item.name} out of stock today"
            )
            load()
        }
    }

    // ── CSV ────────────────────────────────────────────────────────────────

    private fun csvMenu() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Menu tools")
            .setItems(
                arrayOf(
                    "Set half prices in bulk",
                    "Import from a CSV file",
                    "Export this menu",
                    "Save a sample template",
                    "Add the starter menu"
                )
            ) { _, which ->
                when (which) {
                    4 -> addStarterMenu()
                    0 -> bulkHalfPrice()
                    1 -> if (canEdit()) importCsv.launch(
                        Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("*/*")
                    )
                    2 -> exportCsv.launch(
                        Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("text/csv")
                            .putExtra(Intent.EXTRA_TITLE, "kcanteen-menu.csv")
                    )
                    3 -> shareSample()
                }
            }
            .show()
    }

    /**
     * Tops the menu up from the built-in starter list. Items already on the
     * menu are left exactly as they are, so this cannot overwrite a price
     * the owner has set.
     */
    private fun addStarterMenu() {
        if (!canEdit()) return
        lifecycleScope.launch {
            val added = withContext(Dispatchers.IO) { host.repo.menu.addStarterMenu() }
            toast(
                when (added) {
                    0 -> "Everything in the starter menu is already here"
                    1 -> "1 item added"
                    else -> "$added items added"
                }
            )
            load()
        }
    }

    /**
     * Half prices for every item the filter is showing, as a percentage of
     * each full price. Beats opening forty items one at a time.
     */
    private fun bulkHalfPrice() {
        if (!canEdit()) return
        val targets = shown.filter { it.price > 0 }
        if (targets.isEmpty()) {
            toast("No items to set")
            return
        }
        val scope = if (selectedCategory == 0L) "all ${targets.size} items"
        else "${targets.size} items in this category"

        val input = EditText(requireContext()).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("60")
            hint = "Percent of the full price"
            setPadding(48, 32, 48, 32)
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Half price for $scope")
            .setMessage(
                "A half plate costs this share of the full price, rounded to " +
                    "the nearest rupee. Anything already priced is overwritten."
            )
            .setView(input)
            .setNeutralButton("Turn half off") { _, _ ->
                lifecycleScope.launch {
                    val n = withContext(Dispatchers.IO) { host.repo.menu.clearHalfPrices(targets) }
                    toast("Half portions turned off for $n items")
                    load()
                }
            }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply") { _, _ ->
                val percent = input.text?.toString()?.trim()?.toIntOrNull()
                if (percent == null || percent !in 10..90) {
                    toast("Enter a percentage between 10 and 90")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    val n = withContext(Dispatchers.IO) {
                        host.repo.menu.applyHalfPrices(targets, percent * 100)
                    }
                    val skipped = targets.size - n
                    toast(
                        if (skipped > 0) "Half price set on $n items, $skipped skipped"
                        else "Half price set on $n items"
                    )
                    load()
                }
            }
            .show()
    }

    private fun runImport(uri: android.net.Uri) {
        if (!canEdit()) return
        lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) {
                CsvUtil.importMenu(requireContext(), host.repo, uri)
            }
            load()
            val detail = if (report.errors.isEmpty()) ""
            else "\n\n" + report.errors.joinToString("\n")
            requireContext().alert("Menu import", report.summary() + detail)
        }
    }

    private fun runExport(uri: android.net.Uri) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                CsvUtil.writeToUri(requireContext(), uri, CsvUtil.menuCsv(host.repo))
            }
            toast(if (ok) "Menu exported" else "Could not write that file")
        }
    }

    private fun shareSample() {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                CsvUtil.writeToCache(requireContext(), "menu-template.csv", CsvUtil.sampleMenuCsv())
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                requireContext(), "${requireContext().packageName}.fileprovider", file
            )
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Menu template"
                )
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
