package com.kps.kcanteen.activity

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kps.kcanteen.R
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.databinding.ActivityLoginBinding
import com.kps.kcanteen.model.User
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.Prefs
import com.kps.kcanteen.util.brandSystemBars
import com.kps.kcanteen.util.padForSystemBars
import com.kps.kcanteen.util.PinUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PIN sign-in (FR-8.1). The keypad is on screen rather than the system
 * keyboard: wet hands, a phone on a stand, and four digits.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var repo: Repo
    private lateinit var prefs: Prefs

    private var users: List<User> = emptyList()
    private var selected: User? = null
    private val pin = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        brandSystemBars()
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()

        repo = Repo.get(this)
        prefs = Prefs(this)

        wireKeypad()
        loadUsers()
    }

    private fun loadUsers() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                repo.users.activeUsers() to repo.profile.get()
            }
            users = data.first
            binding.txtCanteen.text = data.second.name.ifBlank { getString(R.string.app_name) }
            binding.txtFooter.text = footerText()
            renderUserChips()
            renderDots()
        }
    }

    private fun footerText(): String {
        val last = prefs.lastBackupAt
        return if (last > 0) "Works offline  .  Last backup: ${DateUtil.backupTime(last)}"
        else "Works offline  .  No backup yet"
    }

    private fun renderUserChips() {
        binding.rowUsers.removeAllViews()
        if (selected == null) selected = users.firstOrNull()
        users.forEach { user ->
            val chip = LayoutInflater.from(this)
                .inflate(R.layout.chip_user, binding.rowUsers, false) as TextView
            chip.text = user.name
            applyChipState(chip, user.id == selected?.id)
            chip.setOnClickListener {
                selected = user
                pin.setLength(0)
                renderUserChips()
                renderDots()
                binding.txtError.visibility = View.INVISIBLE
            }
            binding.rowUsers.addView(chip)
        }
        binding.rowUsers.visibility = if (users.size > 1) View.VISIBLE else View.GONE
        binding.txtHint.text =
            if (users.size > 1) "Select user and enter PIN" else "Enter your 4-digit PIN"
    }

    private fun applyChipState(chip: TextView, on: Boolean) {
        chip.setBackgroundResource(if (on) R.drawable.bg_chip_on_brand else R.drawable.bg_chip_off)
        chip.setTextColor(getColor(if (on) R.color.brand else R.color.text_primary))
    }

    private fun renderDots() {
        binding.rowDots.removeAllViews()
        repeat(4) { index ->
            val dot = LayoutInflater.from(this).inflate(R.layout.dot_pin, binding.rowDots, false)
            dot.setBackgroundResource(
                if (index < pin.length) R.drawable.bg_dot_pin else R.drawable.bg_dot_pin_empty
            )
            binding.rowDots.addView(dot)
        }
    }

    private fun wireKeypad() {
        val keys = listOf(
            binding.key0 to "0", binding.key1 to "1", binding.key2 to "2",
            binding.key3 to "3", binding.key4 to "4", binding.key5 to "5",
            binding.key6 to "6", binding.key7 to "7", binding.key8 to "8",
            binding.key9 to "9"
        )
        keys.forEach { (view, digit) ->
            view.setOnClickListener { push(digit) }
        }
        binding.keyBack.setOnClickListener {
            if (pin.isNotEmpty()) pin.deleteCharAt(pin.length - 1)
            renderDots()
        }
        binding.keyOk.setOnClickListener { submit() }
    }

    private fun push(digit: String) {
        if (pin.length >= 4) return
        binding.txtError.visibility = View.INVISIBLE
        pin.append(digit)
        renderDots()
        if (pin.length == 4) binding.root.postDelayed({ submit() }, 120)
    }

    private fun submit() {
        val user = selected
        if (user == null) {
            showError("No user set up yet")
            return
        }
        if (pin.length != 4) {
            showError("Enter all 4 digits")
            return
        }
        val entered = pin.toString()
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { PinUtil.verify(entered, user.pinHash) }
            if (ok) {
                prefs.currentUserId = user.id
                com.kps.kcanteen.KCanteenApp.instance.ownerPinVerified = user.isOwner
                startActivity(Intent(this@LoginActivity, MainActivity::class.java))
                finish()
            } else {
                pin.setLength(0)
                renderDots()
                showError("Wrong PIN. Try again.")
            }
        }
    }

    private fun showError(message: String) {
        binding.txtError.text = message
        binding.txtError.visibility = View.VISIBLE
    }
}
