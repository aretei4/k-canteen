package com.kps.kcanteen.util

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.max

/**
 * From Android 15 an app targeting SDK 35 or later always draws behind the
 * status and navigation bars, and statusBarColor is ignored. Keeping the
 * bars the canteen's own cream keeps the look it had before.
 *
 * Call before setContentView.
 */
fun ComponentActivity.brandSystemBars() {
    val bg = ContextCompat.getColor(this, com.kps.kcanteen.R.color.bg)
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.light(bg, bg),
        navigationBarStyle = SystemBarStyle.light(bg, bg)
    )
}

/**
 * Pads the screen clear of the clock at the top and the gesture bar at the
 * bottom, and lifts it by the keyboard so "Save and print bill" stays
 * reachable while a cashier is typing.
 *
 * Edge-to-edge means nothing insets the content for us any more, and
 * fitsSystemWindows on a FragmentContainerView does nothing: it forwards
 * insets to its children instead of padding itself.
 *
 * Call after setContentView, on the activity's root view.
 */
fun View.padForSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
        view.setPadding(bars.left, bars.top, bars.right, max(bars.bottom, keyboard.bottom))
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

/**
 * Asks for the owner's PIN unless they proved it at sign-in this run.
 * Used by the three things that stay the owner's call however the app was
 * opened: cancelling after a KOT, a discount over the limit, and reports.
 */
fun Context.requireOwnerPin(
    reason: String,
    /** True for an action that must be confirmed every single time. */
    always: Boolean = false,
    onVerified: () -> Unit
) {
    if (!always && com.kps.kcanteen.KCanteenApp.instance.ownerPinVerified) {
        onVerified()
        return
    }
    val input = android.widget.EditText(this).apply {
        inputType = android.text.InputType.TYPE_CLASS_NUMBER or
            android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        hint = "4-digit owner PIN"
        setPadding(48, 32, 48, 32)
    }
    MaterialAlertDialogBuilder(this)
        .setTitle("Owner PIN")
        .setMessage(reason)
        .setView(input)
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Confirm") { _, _ ->
            val pin = input.text?.toString().orEmpty()
            if (com.kps.kcanteen.database.Repo.get(this).users.verifyOwnerPin(pin)) {
                onVerified()
            } else {
                toast("Owner PIN does not match")
            }
        }
        .show()
}

/** Small view helpers used across screens. */

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Fragment.toast(msg: String) = requireContext().toast(msg)

fun View.visible(show: Boolean) {
    visibility = if (show) View.VISIBLE else View.GONE
}

fun Activity.hideKeyboard() {
    val view = currentFocus ?: View(this)
    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
        .hideSoftInputFromWindow(view.windowToken, 0)
}

fun Context.confirm(
    title: String,
    message: String,
    positive: String = "Yes",
    negative: String = "Cancel",
    destructive: Boolean = false,
    onYes: () -> Unit
) {
    MaterialAlertDialogBuilder(this)
        .setTitle(title)
        .setMessage(message)
        .setNegativeButton(negative, null)
        .setPositiveButton(positive) { _, _ -> onYes() }
        .show()
        .also { dialog ->
            if (destructive) {
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                    ?.setTextColor(getColor(com.kps.kcanteen.R.color.danger))
            }
        }
}

fun Context.alert(title: String, message: String) {
    MaterialAlertDialogBuilder(this)
        .setTitle(title)
        .setMessage(message)
        .setPositiveButton("OK", null)
        .show()
}
