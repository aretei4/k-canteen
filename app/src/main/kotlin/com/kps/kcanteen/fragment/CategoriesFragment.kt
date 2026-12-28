package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.databinding.FragmentSettingsBinding
import com.kps.kcanteen.databinding.RowSettingBinding
import com.kps.kcanteen.model.Category
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.confirm
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Categories, in display order (FR-2.1). Reuses the settings list layout. */
class CategoriesFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.header.txtTitle.text = "Categories"
        binding.header.btnBack.setOnClickListener { host.back() }
        binding.header.btnAction.text = "Add"
        binding.header.btnAction.visible(true)
        binding.header.btnAction.setOnClickListener { edit(null) }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val categories = withContext(Dispatchers.IO) {
                host.repo.menu.categories(activeOnly = false)
            }
            if (_binding == null) return@launch
            binding.header.txtSubtitle.text = "${categories.size} in the menu"
            binding.header.txtSubtitle.visible(true)
            binding.listSettings.removeAllViews()
            categories.forEach { category ->
                val row = RowSettingBinding.inflate(layoutInflater, binding.listSettings, false)
                row.img.setImageResource(R.drawable.ic_menu_list)
                row.txtTitle.text = category.name
                row.txtSub.text = "${category.itemCount} items  .  order ${category.sort}"
                row.root.setOnClickListener { edit(category) }
                row.root.setOnLongClickListener {
                    remove(category)
                    true
                }
                binding.listSettings.addView(row.root)
            }
        }
    }

    private fun edit(category: Category?) {
        if (!canEdit()) return
        val input = EditText(requireContext()).apply {
            setText(category?.name.orEmpty())
            hint = "Category name"
            setPadding(48, 32, 48, 32)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (category == null) "New category" else "Rename category")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                if (name.isBlank()) {
                    toast("Give it a name")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        if (category == null) host.repo.menu.addCategory(name)
                        else host.repo.menu.updateCategory(category.copy(name = name))
                    }
                    load()
                }
            }
            .show()
    }

    private fun remove(category: Category) {
        if (!canEdit()) return
        if (category.itemCount > 0) {
            toast("Move or delete its ${category.itemCount} items first")
            return
        }
        requireContext().confirm(
            "Delete ${category.name}?", "It has no items.", "Delete", destructive = true
        ) {
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { host.repo.menu.deleteCategory(category.id) }
                load()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
