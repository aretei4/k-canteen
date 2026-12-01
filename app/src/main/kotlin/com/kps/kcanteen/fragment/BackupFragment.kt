package com.kps.kcanteen.fragment

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.activity.MainActivity
import com.kps.kcanteen.backup.BackupManager
import com.kps.kcanteen.backup.DriveBackup
import com.kps.kcanteen.databinding.FragmentBackupBinding
import com.kps.kcanteen.databinding.RowBackupBinding
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.confirm
import com.kps.kcanteen.util.toast
import com.kps.kcanteen.util.visible
import kotlinx.coroutines.launch
import java.io.File

/** Backup and restore (FR-8.2, FR-8.3). */
class BackupFragment : Fragment() {

    private var _binding: FragmentBackupBinding? = null
    private val binding get() = _binding!!
    private val host get() = requireActivity() as MainActivity

    private lateinit var manager: BackupManager
    private var pendingExport: File? = null

    private val createDoc = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val source = pendingExport
        pendingExport = null
        if (result.resultCode == Activity.RESULT_OK && source != null) {
            result.data?.data?.let { uri -> exportTo(uri, source) }
        }
    }

    private val openDoc = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { confirmRestore(it) }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBackupBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        manager = BackupManager(requireContext())
        binding.header.txtTitle.text = "Backup and restore"
        binding.header.btnBack.setOnClickListener { host.back() }

        binding.btnBackupNow.setOnClickListener { backupNow() }
        binding.btnExport.setOnClickListener { chooseExport() }
        binding.btnRestore.setOnClickListener {
            openDoc.launch(
                Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
            )
        }

        val drive = DriveBackup.instance
        binding.txtDrive.text = if (drive.connected) {
            "Connected as ${drive.accountLabel}"
        } else {
            "Not connected in this build. Use Save a copy and pick Drive in the file picker."
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val last = manager.lastBackupAt()
        binding.txtLastBackup.text =
            if (last > 0) "Last backup ${DateUtil.backupTime(last)}" else "No backup yet"
        binding.txtBackupHint.text =
            "A backup is written automatically when you close the day."

        val backups = manager.existingBackups()
        binding.txtNoBackups.visible(backups.isEmpty())
        binding.listBackups.removeAllViews()
        backups.forEach { info ->
            val row = RowBackupBinding.inflate(layoutInflater, binding.listBackups, false)
            row.txtWhen.text = DateUtil.backupTime(info.createdAt)
            row.txtSize.text = "${info.sizeBytes / 1024} KB  .  ${info.file.name}"
            row.btnShare.setOnClickListener { share(info.file) }
            binding.listBackups.addView(row.root)
        }
    }

    private fun backupNow() {
        binding.btnBackupNow.isEnabled = false
        lifecycleScope.launch {
            val result = manager.backupToStorage()
            if (_binding == null) return@launch
            binding.btnBackupNow.isEnabled = true
            toast(
                when (result) {
                    is BackupManager.Result.Ok -> "Backup saved"
                    is BackupManager.Result.Failed -> result.message
                }
            )
            render()
        }
    }

    private fun chooseExport() {
        lifecycleScope.launch {
            val latest = manager.existingBackups().firstOrNull()?.file
                ?: when (val made = manager.backupToStorage()) {
                    is BackupManager.Result.Ok -> made.info.file
                    is BackupManager.Result.Failed -> {
                        toast(made.message)
                        return@launch
                    }
                }
            pendingExport = latest
            createDoc.launch(
                Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(BackupManager.MIME)
                    .putExtra(Intent.EXTRA_TITLE, latest.name)
            )
        }
    }

    private fun exportTo(uri: Uri, source: File) {
        lifecycleScope.launch {
            val result = manager.exportTo(uri, source)
            toast(
                when (result) {
                    is BackupManager.Result.Ok -> "Copy saved"
                    is BackupManager.Result.Failed -> result.message
                }
            )
        }
    }

    private fun share(file: File) {
        val copy = manager.shareableCopy(file)
        val uri = FileProvider.getUriForFile(
            requireContext(), "${requireContext().packageName}.fileprovider", copy
        )
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = BackupManager.MIME
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Send backup"
            )
        )
    }

    /** Restoring replaces everything, so it asks plainly before it does. */
    private fun confirmRestore(uri: Uri) {
        requireContext().confirm(
            title = "Restore from this file?",
            message = "Every bill, item and setting on this phone will be replaced by " +
                "what is in the backup. This cannot be undone.",
            positive = "Restore",
            destructive = true
        ) {
            lifecycleScope.launch {
                val result = manager.restoreFrom(uri)
                when (result) {
                    is BackupManager.Result.Ok -> {
                        toast("Restored. Sign in again.")
                        host.signOut()
                    }
                    is BackupManager.Result.Failed -> toast(result.message)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
