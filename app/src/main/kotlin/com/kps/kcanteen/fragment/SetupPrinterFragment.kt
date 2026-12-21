package com.kps.kcanteen.fragment

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.FragmentSetupPrinterBinding
import com.kps.kcanteen.databinding.RowPairedPrinterBinding
import com.kps.kcanteen.model.PrinterType
import com.kps.kcanteen.print.PrintService
import com.kps.kcanteen.print.PrinterGateway
import com.kps.kcanteen.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Step 3 — pair or address the thermal printer and prove it works (FR-1.5). */
class SetupPrinterFragment : SetupBaseFragment() {

    private var _binding: FragmentSetupPrinterBinding? = null
    private val binding get() = _binding!!

    private var type = PrinterType.NONE
    private var address = ""
    private var deviceName = ""
    private var width = 58

    /**
     * Android 12 split Bluetooth into CONNECT and SCAN. Printing needs
     * CONNECT; stopping a running scan before connecting needs SCAN. Asking
     * for both at once means one prompt, not two in the middle of service.
     */
    private val askBluetooth = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.BLUETOOTH_CONNECT] == false) {
            binding.txtPrinterStatus.text =
                "Without the Nearby devices permission K-Canteen cannot reach a " +
                    "Bluetooth printer. You can allow it in Android Settings > Apps > " +
                    "K-Canteen > Permissions, or use a Wi-Fi printer instead."
        }
        listPaired()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSetupPrinterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupHeader(binding.header, "Printer", "58 mm or 80 mm thermal printer")
        markStep(
            listOf(binding.bar1, binding.bar2, binding.bar3),
            listOf(binding.lbl1, binding.lbl2, binding.lbl3),
            2
        )

        val cfg = model.printer
        type = cfg.type
        address = cfg.address
        deviceName = cfg.name
        width = cfg.paperWidth
        binding.edtIp.setText(if (cfg.type == PrinterType.WIFI) cfg.address else "")

        binding.optNone.setOnClickListener { pickType(PrinterType.NONE) }
        binding.optBt.setOnClickListener { pickType(PrinterType.BT) }
        binding.optWifi.setOnClickListener { pickType(PrinterType.WIFI) }
        binding.opt58.setOnClickListener { pickWidth(58) }
        binding.opt80.setOnClickListener { pickWidth(80) }
        binding.btnRefresh.setOnClickListener { requestAndList() }
        binding.btnTestPrint.setOnClickListener { testPrint() }

        binding.btnPrev.text = if (model.editing) "Cancel" else "Back"
        binding.btnPrev.setOnClickListener { host.back() }
        binding.btnNext.text = if (model.editing) "Save" else "Finish setup"
        binding.btnNext.setOnClickListener { finish() }

        pickType(type)
        pickWidth(width)
    }

    private fun pickType(next: PrinterType) {
        type = next
        listOf(
            binding.optNone to PrinterType.NONE,
            binding.optBt to PrinterType.BT,
            binding.optWifi to PrinterType.WIFI
        ).forEach { (view, value) ->
            view.setBackgroundResource(
                if (value == type) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
            )
        }
        binding.boxBt.visibility = if (type == PrinterType.BT) View.VISIBLE else View.GONE
        binding.boxWifi.visibility = if (type == PrinterType.WIFI) View.VISIBLE else View.GONE
        if (type == PrinterType.BT) requestAndList()
    }

    private fun pickWidth(next: Int) {
        width = next
        binding.opt58.setBackgroundResource(
            if (width == 58) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
        binding.opt80.setBackgroundResource(
            if (width == 80) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off
        )
    }

    private fun requestAndList() {
        val missing = PrinterGateway.runtimePermissions.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            askBluetooth.launch(missing.toTypedArray())
            return
        }
        listPaired()
    }

    private fun listPaired() {
        val devices = PrinterGateway.pairedPrinters(requireContext())
        binding.listPaired.removeAllViews()
        if (devices.isEmpty()) {
            binding.txtPrinterStatus.text =
                "No paired devices. Pair the printer in Android Settings first."
            return
        }
        devices.forEach { (name, mac) ->
            val row = RowPairedPrinterBinding.inflate(
                layoutInflater, binding.listPaired, false
            )
            row.txtName.text = name.ifBlank { "Printer" }
            row.txtAddress.text = mac
            row.imgTick.visibility = if (mac == address) View.VISIBLE else View.INVISIBLE
            row.root.setOnClickListener {
                address = mac
                deviceName = name
                listPaired()
            }
            binding.listPaired.addView(row.root)
        }
    }

    private fun currentConfig() = model.printer.copy(
        type = type,
        address = when (type) {
            PrinterType.BT -> address
            PrinterType.WIFI -> binding.edtIp.text?.toString()?.trim().orEmpty()
            PrinterType.NONE -> ""
        },
        name = if (type == PrinterType.BT) deviceName else "Network printer",
        paperWidth = width
    )

    private fun testPrint() {
        val cfg = currentConfig()
        if (!cfg.configured) {
            toast("Pick a printer first")
            return
        }
        binding.txtPrinterStatus.text = "Sending test slip..."
        lifecycleScope.launch {
            // Saved first so PrintService reads the printer the owner just chose.
            withContext(Dispatchers.IO) { Repo.get(requireContext()).printer.save(cfg) }
            model.printer = cfg
            val outcome = PrintService(requireContext()).printTest()
            binding.txtPrinterStatus.text = outcome.message
        }
    }

    private fun finish() {
        val cfg = currentConfig()
        if (type != PrinterType.NONE && cfg.address.isBlank()) {
            toast(if (type == PrinterType.BT) "Pick a paired printer" else "Enter the printer IP")
            return
        }
        model.printer = cfg

        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val repo = Repo.get(requireContext())
                repo.printer.save(cfg)
                repo.profile.save(model.profile.copy(setupDone = true))
            }
            host.finishSetup()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
