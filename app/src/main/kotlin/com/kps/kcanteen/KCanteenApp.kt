package com.kps.kcanteen

import android.app.Application
import com.kps.kcanteen.database.Repo

class KCanteenApp : Application() {

    val repo: Repo by lazy { Repo.get(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: KCanteenApp
            private set
    }
}
