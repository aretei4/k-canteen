package com.kps.kcanteen.viewmodel

import androidx.lifecycle.ViewModel
import com.kps.kcanteen.model.PrinterConfig
import com.kps.kcanteen.model.Profile

/**
 * Holds the half-filled setup across the wizard's steps so that rotating the
 * phone, or stepping back to fix the address, loses nothing.
 */
class SetupViewModel : ViewModel() {

    var profile: Profile = Profile()
    var printer: PrinterConfig = PrinterConfig()
    var ownerCreated: Boolean = false
    var ownerId: Long = 0

    /** True when the wizard is being used to edit settings, not on first run. */
    var editing: Boolean = false
}
