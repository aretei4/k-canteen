package com.kps.kcanteen.util

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder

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
