package com.kps.kcanteen

import android.app.Application
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.util.LicenceCheck

class KCanteenApp : Application() {

    val repo: Repo by lazy { Repo.get(this) }

    /**
     * True once somebody has typed the owner's PIN into the sign-in screen
     * this run. It is deliberately not persisted and not set by the
     * one-off prompts: when the app opens without asking for a PIN, every
     * cancel, over-limit discount and report still has to ask.
     */
    @Volatile
    var ownerPinVerified: Boolean = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        LicenceCheck.start(this)
    }

    companion object {
        lateinit var instance: KCanteenApp
            private set
    }
}
