package com.kps.kcanteen.util

import android.app.Application
import android.content.Context
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kpsnextech.license.KpsLicense
import com.kpsnextech.license.LicenseConfig
import com.kpsnextech.license.LicenseState
import com.kpsnextech.license.LicenseStatus
import com.kpsnextech.license.Provider

/**
 * FR-8.4 — the only file that talks to the kps-license library.
 *
 * For now the trial runs on the phone alone: 60 days from the first start of
 * a version that has the library, and nothing can extend it. Before those
 * days run out, ship a version with Provider.REMOTE and the server's key.
 */
object LicenceCheck {

    fun start(app: Application) = KpsLicense.init(
        app, LicenseConfig(productCode = "KCANTEEN", provider = Provider.LOCAL_TRIAL)
    )

    fun canWrite(): Boolean = KpsLicense.canWrite()

    fun openScreen(context: Context) = KpsLicense.openStatusScreen(context)

    /** One line for the Settings screen. */
    fun summary(): String = summary(KpsLicense.state.value)

    internal fun summary(state: LicenseState): String {
        val left = if (state.daysLeft == 1) "1 day left" else "${state.daysLeft} days left"
        return when {
            state.isLoading -> "Licence"
            state.status == LicenseStatus.TRIAL -> "Free trial  .  $left"
            state.status == LicenseStatus.ACTIVE -> "Licence active  .  $left"
            state.status == LicenseStatus.GRACE -> "Licence check needed  .  $left"
            state.status == LicenseStatus.BLOCKED -> "Licence blocked  .  view only"
            else -> "Licence ended  .  view only"
        }
    }
}

/**
 * Call first in every action that creates or changes something. Without a
 * valid licence it says so and returns false. Viewing, reports, exports,
 * reprints and backups never ask.
 */
fun Context.canEdit(): Boolean {
    if (LicenceCheck.canWrite()) return true
    MaterialAlertDialogBuilder(this)
        .setTitle("View only")
        .setMessage(
            "The licence has ended, so nothing new can be added or changed. " +
                "Old bills, reports, printing and backups still work."
        )
        .setNegativeButton("Close", null)
        .setPositiveButton("Licence") { _, _ -> LicenceCheck.openScreen(this) }
        .show()
    return false
}

fun Fragment.canEdit(): Boolean = requireContext().canEdit()
