package com.kps.kcanteen.activity

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.ActivitySetupBinding
import com.kps.kcanteen.util.brandSystemBars
import com.kps.kcanteen.util.padForSystemBars
import com.kps.kcanteen.fragment.SetupOwnerFragment
import com.kps.kcanteen.fragment.SetupPrinterFragment
import com.kps.kcanteen.fragment.SetupProfileFragment
import com.kps.kcanteen.fragment.SetupTaxFragment
import com.kps.kcanteen.viewmodel.SetupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * First run: owner account, then the 3-step wizard (FR-1.2).
 * Also reused from Settings to edit the same three pages.
 */
class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    val model: SetupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        brandSystemBars()
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()

        model.editing = intent.getBooleanExtra(EXTRA_EDIT, false)
        val startStep = intent.getIntExtra(EXTRA_STEP, 0)

        if (savedInstanceState == null) {
            lifecycleScope.launch {
                val repo = Repo.get(this@SetupActivity)
                val loaded = withContext(Dispatchers.IO) {
                    repo.profile.get() to repo.printer.get()
                }
                model.profile = loaded.first
                model.printer = loaded.second
                model.ownerCreated = withContext(Dispatchers.IO) { repo.users.count() > 0 }

                val first = when {
                    model.editing && startStep == 2 -> SetupTaxFragment()
                    model.editing && startStep == 3 -> SetupPrinterFragment()
                    model.editing -> SetupProfileFragment()
                    model.ownerCreated -> SetupProfileFragment()
                    else -> SetupOwnerFragment()
                }
                show(first, addToStack = false)
            }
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

    /** Setup complete — sign in, or go straight back to Settings. */
    fun finishSetup() {
        if (model.editing) {
            finish()
            return
        }
        startActivity(Intent(this, LoginActivity::class.java))
        finishAffinity()
    }

    companion object {
        const val EXTRA_EDIT = "edit"
        const val EXTRA_STEP = "step"

        fun editIntent(context: android.content.Context, step: Int) =
            Intent(context, SetupActivity::class.java)
                .putExtra(EXTRA_EDIT, true)
                .putExtra(EXTRA_STEP, step)
    }
}
