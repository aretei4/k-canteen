package com.kps.kcanteen.activity

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Decides where the app opens: first-run setup, or the PIN screen.
 * Opening the database here warms it so Home does not stall on first paint.
 */
class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            // CR-1: with "Ask PIN when app opens" off, a one-person canteen
            // should not have to type four digits to sell a cup of tea.
            val next = withContext(Dispatchers.IO) {
                val repo = Repo.get(this@SplashActivity)
                when {
                    !repo.profile.isSetupDone() || repo.users.count() == 0 ->
                        SetupActivity::class.java

                    repo.profile.get().askPinOnOpen -> LoginActivity::class.java

                    else -> {
                        val owner = repo.users.owner()
                        if (owner == null) {
                            LoginActivity::class.java
                        } else {
                            Prefs(this@SplashActivity).currentUserId = owner.id
                            MainActivity::class.java
                        }
                    }
                }
            }
            startActivity(Intent(this@SplashActivity, next))
            finish()
            overridePendingTransition(0, 0)
        }
    }
}
