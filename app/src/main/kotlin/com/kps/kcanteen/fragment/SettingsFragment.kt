package com.kps.kcanteen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.BuildConfig
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.activity.SetupActivity
import com.kps.kcanteen.databinding.FragmentSettingsBinding
import com.kps.kcanteen.databinding.RowSettingBinding
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.LicenceCheck
import com.kps.kcanteen.util.confirm
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screen 10 — everything that is not the menu itself. */
class SettingsFragment : Fragment() {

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
        binding.header.txtTitle.text = "Settings"
        binding.header.btnBack.setOnClickListener { host.back() }
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val repo = host.repo
                val profile = repo.profile.get()
                val printer = repo.printer.get()
                Info(
                    canteen = profile.name,
                    gst = when (profile.gstMode) {
                        GstMode.NONE -> "No GST"
                        GstMode.REGULAR -> "GST ${profile.gstRateText}%  .  ${profile.gstin}"
                        GstMode.COMPOSITION -> "Composition  .  ${profile.gstin}"
                    },
                    billFormat = "${profile.billPrefix}-${DateUtil.yearOf(repo.today())}-0001",
                    printer = if (printer.configured) {
                        "${printer.name.ifBlank { printer.address }}  .  ${printer.paperWidth} mm"
                    } else {
                        "Not set up"
                    },
                    items = repo.menu.itemCount(),
                    categories = repo.menu.categories().size,
                    lastBackup = host.prefs.lastBackupAt
                )
            }
            if (_binding == null) return@launch
            render(data)
        }
    }

    private fun render(info: Info) {
        binding.header.txtSubtitle.text = info.canteen
        binding.header.txtSubtitle.visible(info.canteen.isNotBlank())
        binding.listSettings.removeAllViews()

        section("Canteen")
        row(R.drawable.ic_user, "Profile and bill header", info.canteen) {
            startActivity(SetupActivity.editIntent(requireContext(), 1))
        }
        row(R.drawable.ic_cash, "Tax and bill number", "${info.gst}  .  ${info.billFormat}") {
            startActivity(SetupActivity.editIntent(requireContext(), 2))
        }
        row(R.drawable.ic_printer, "Printer", info.printer) {
            startActivity(SetupActivity.editIntent(requireContext(), 3))
        }

        section("Menu")
        row(R.drawable.ic_menu_list, "Items", "${info.items} items") {
            host.show(MenuMasterFragment())
        }
        row(R.drawable.ic_csv, "Categories", "${info.categories} categories") {
            host.show(CategoriesFragment())
        }

        section("Data")
        row(
            R.drawable.ic_download,
            "Backup and restore",
            if (info.lastBackup > 0) "Last: ${DateUtil.backupTime(info.lastBackup)}"
            else "No backup yet"
        ) {
            host.show(BackupFragment())
        }
        row(R.drawable.ic_reports, "Reports", "Sales, items, payments") {
            host.show(ReportsFragment())
        }

        section("Account")
        row(
            R.drawable.ic_user,
            host.signedIn?.name.orEmpty().ifBlank { "Signed in" },
            if (host.isOwner) "Owner" else "Cashier"
        ) { }
        row(R.drawable.ic_close, "Sign out", "Back to the PIN screen") {
            requireContext().confirm(
                "Sign out?", "You will need your PIN to come back in.", "Sign out"
            ) { host.signOut() }
        }

        val licence = LicenceCheck.instance.check(requireContext())
        section("About")
        row(
            R.drawable.ic_settings,
            "K-Canteen ${BuildConfig.VERSION_NAME}",
            if (licence.active) "Licence active" else licence.message
        ) { }
    }

    private fun section(title: String) {
        val label = LayoutInflater.from(requireContext())
            .inflate(R.layout.view_section_label, binding.listSettings, false) as TextView
        label.text = title
        binding.listSettings.addView(label)
    }

    private fun row(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
        val row = RowSettingBinding.inflate(layoutInflater, binding.listSettings, false)
        row.img.setImageResource(icon)
        row.txtTitle.text = title
        row.txtSub.text = subtitle
        row.txtSub.visible(subtitle.isNotBlank())
        row.root.setOnClickListener { onClick() }
        binding.listSettings.addView(row.root)
    }

    private data class Info(
        val canteen: String,
        val gst: String,
        val billFormat: String,
        val printer: String,
        val items: Int,
        val categories: Int,
        val lastBackup: Long
    )

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
