package com.kps.kcanteen.activity

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.ActivityOrderBinding
import com.kps.kcanteen.fragment.CartFragment
import com.kps.kcanteen.fragment.NewOrderFragment
import com.kps.kcanteen.model.OrderType
import com.kps.kcanteen.model.User
import com.kps.kcanteen.util.Prefs
import com.kps.kcanteen.util.brandSystemBars
import com.kps.kcanteen.util.padForSystemBars
import com.kps.kcanteen.viewmodel.OrderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Order taking, billing and the printed slip. Separate from MainActivity so
 * that finishing an order returns the cashier to a clean Home every time.
 */
class OrderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOrderBinding
    private val vm: OrderViewModel by viewModels()

    lateinit var repo: Repo
        private set
    lateinit var prefs: Prefs
        private set
    var signedIn: User? = null
        private set

    /** Shared cart state for the order screens. */
    val state: OrderViewModel get() = vm

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        brandSystemBars()
        binding = ActivityOrderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()

        repo = Repo.get(this)
        prefs = Prefs(this)
        signedIn = repo.users.byId(prefs.currentUserId)

        if (savedInstanceState != null) return

        val existingId = intent.getLongExtra(EXTRA_ORDER_ID, 0L)
        if (existingId > 0) {
            lifecycleScope.launch {
                val order = withContext(Dispatchers.IO) { repo.orders.byId(existingId) }
                if (order == null) {
                    finish()
                    return@launch
                }
                vm.orderId = order.id
                vm.orderType = order.type
                vm.seat = if (order.type == OrderType.ROOM) order.roomNo else order.tableNo
                show(CartFragment(), addToStack = false)
            }
        } else {
            show(NewOrderFragment(), addToStack = false)
        }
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

    /** Leaves an untouched order behind rather than creating a ghost table. */
    fun leave() {
        val id = vm.orderId
        lifecycleScope.launch {
            if (id > 0) withContext(Dispatchers.IO) { repo.orders.discardIfEmpty(id) }
            finish()
        }
    }

    companion object {
        const val EXTRA_ORDER_ID = "order_id"
    }
}
