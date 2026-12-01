package com.kps.kcanteen.activity

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.database.Repo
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
            val needsSetup = withContext(Dispatchers.IO) {
                val repo = Repo.get(this@SplashActivity)
                !repo.profile.isSetupDone() || repo.users.count() == 0
            }
            val next = if (needsSetup) SetupActivity::class.java else LoginActivity::class.java
            startActivity(Intent(this@SplashActivity, next))
            finish()
            overridePendingTransition(0, 0)
        }
    }
}
