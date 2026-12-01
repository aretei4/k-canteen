package com.kps.kcanteen.util

import android.content.Context

/**
 * FR-8.4 — interface only. Phase 1 always reports Active; a later build can
 * drop in a remote implementation without any caller changing.
 */
interface LicenceCheck {

    data class Status(
        val active: Boolean,
        val message: String = "",
        val expiresAt: Long = 0L
    )

    fun check(context: Context): Status

    companion object {
        @Volatile
        var instance: LicenceCheck = AlwaysActive

        private object AlwaysActive : LicenceCheck {
            override fun check(context: Context) = Status(active = true)
        }
    }
}
