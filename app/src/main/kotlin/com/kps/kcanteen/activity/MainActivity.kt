package com.kps.kcanteen.activity

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.kps.kcanteen.R
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.ActivityMainBinding
import com.kps.kcanteen.fragment.HomeFragment
import com.kps.kcanteen.fragment.ReportsFragment
import com.kps.kcanteen.model.Role
import com.kps.kcanteen.model.User
import com.kps.kcanteen.util.Prefs
import com.kps.kcanteen.util.requireOwnerPin
import com.kps.kcanteen.util.brandSystemBars
import com.kps.kcanteen.util.canEdit
import com.kps.kcanteen.util.padForSystemBars

/**
 * The shell everything outside order-taking runs in: home, open orders,
 * day-end, reports, menu and settings. Order taking gets its own activity so
 * the back stack of a half-built order cannot tangle with the rest.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    lateinit var repo: Repo
        private set
    lateinit var prefs: Prefs
        private set

    var signedIn: User? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        brandSystemBars()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()

        repo = Repo.get(this)
        prefs = Prefs(this)
        signedIn = repo.users.byId(prefs.currentUserId)

        if (signedIn == null) {
            signOut()
            return
        }

        if (savedInstanceState == null) show(HomeFragment(), addToStack = false)
    }

    fun show(fragment: Fragment, addToStack: Boolean = true) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.container, fragment)
            .apply { if (addToStack) addToBackStack(null) }
            .commit()
    }

    fun back() {
        if (supportFragmentManager.backStackEntryCount > 0) supportFragmentManager.popBackStack()
        else finish()
    }

    val isOwner: Boolean get() = signedIn?.role == Role.OWNER

    /** Reports are owner-only (CR-1). */
    fun openReports() {
        requireOwnerPin("Reports are for the owner.") { show(ReportsFragment()) }
    }

    fun signOut() {
        com.kps.kcanteen.KCanteenApp.instance.ownerPinVerified = false
        prefs.signOut()
        startActivity(Intent(this, LoginActivity::class.java))
        finishAffinity()
    }

    fun startNewOrder() {
        if (!canEdit()) return
        startActivity(Intent(this, OrderActivity::class.java))
    }

    fun openOrder(orderId: Long) {
        startActivity(
            Intent(this, OrderActivity::class.java)
                .putExtra(OrderActivity.EXTRA_ORDER_ID, orderId)
        )
    }
}
