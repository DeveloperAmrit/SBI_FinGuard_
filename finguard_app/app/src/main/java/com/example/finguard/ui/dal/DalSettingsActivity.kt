package com.example.finguard.ui.dal

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.finguard.R
import com.example.finguard.engine.dal.DalConfig
import com.example.finguard.engine.dal.DalController
import com.example.finguard.engine.dal.DalState
import com.example.finguard.engine.dal.EmergencyGesture
import com.example.finguard.engine.poe.PatternType
import com.example.finguard.service.DalAccessibilityService
import com.example.finguard.ui.BaseActivity
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The **Guard** tab — user-facing DAL control panel.
 *
 * Lets the user: toggle protection, grant the accessibility permission, link a
 * bank account for the server-side freeze, choose their emergency gesture, see
 * the current lock status / turn it off, and test the stealth "network-down" lock.
 */
class DalSettingsActivity : BaseActivity() {

    private lateinit var switchEnabled: SwitchMaterial
    private lateinit var tvLockStatus: TextView
    private lateinit var btnTurnOff: Button
    private lateinit var tvAccessibility: TextView
    private lateinit var etAccount: EditText
    private lateinit var radioGroup: RadioGroup

    /** Guards the switch listener while we programmatically revert its state. */
    private var suppressSwitch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dal_settings)
        setupCommonNavigation()
        setActiveNavTab(R.id.navGuard)

        switchEnabled = findViewById(R.id.switchDalEnabled)
        tvLockStatus = findViewById(R.id.tvLockStatus)
        btnTurnOff = findViewById(R.id.btnTurnOff)
        tvAccessibility = findViewById(R.id.tvAccessibilityStatus)
        etAccount = findViewById(R.id.etAccountNumber)
        radioGroup = findViewById(R.id.radioGroupGesture)

        // Master toggle
        switchEnabled.isChecked = DalConfig.isEnabled(this)
        switchEnabled.setOnCheckedChangeListener { _, checked ->
            if (suppressSwitch) return@setOnCheckedChangeListener
            when {
                checked -> { DalConfig.setEnabled(this, true); refreshStatus() }
                // Turning protection off while a lock is active must go through the
                // "threats cleared" acknowledgement — don't silently unfreeze.
                DalState.isActive(this) -> {
                    setSwitchChecked(true)
                    showReleaseConfirmation(disableAfter = true)
                }
                else -> { DalConfig.setEnabled(this, false); refreshStatus() }
            }
        }

        // Accessibility settings
        findViewById<Button>(R.id.btnEnableAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // Linked account
        etAccount.setText(DalConfig.accountNumber(this) ?: "")
        findViewById<Button>(R.id.btnSaveAccount).setOnClickListener {
            val acc = etAccount.text.toString().trim()
            DalConfig.setAccountNumber(this, acc.ifBlank { null })
            Toast.makeText(this, if (acc.isBlank()) "Account cleared" else "Account saved", Toast.LENGTH_SHORT).show()
        }

        // Gesture selection
        preselectGesture(DalConfig.gesture(this))
        radioGroup.setOnCheckedChangeListener { _, checkedId ->
            DalConfig.setGesture(this, gestureFor(checkedId))
        }

        // Turn off — always via the "threats cleared" acknowledgement.
        btnTurnOff.setOnClickListener { showReleaseConfirmation(disableAfter = false) }
        findViewById<Button>(R.id.btnEmergencyNow).setOnClickListener {
            val res = DalController.triggerStealthNetworkDown(this, "manual_test", "USER")
            Toast.makeText(this, res.userMessage, Toast.LENGTH_LONG).show()
            refreshStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        // Accessibility status
        val accOn = DalAccessibilityService.isEnabled(this)
        tvAccessibility.text = if (accOn) "Enabled ✓" else "Not enabled — tap below to turn on"
        tvAccessibility.setTextColor(if (accOn) 0xFF81C784.toInt() else 0xFFFFAB91.toInt())

        // Lock status
        val lock = DalState.current(this)
        if (lock == null) {
            tvLockStatus.text = "Status: not locked"
            btnTurnOff.visibility = android.view.View.GONE
        } else {
            val until = if (lock.expiresAtMs > 0)
                " until ${SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(lock.expiresAtMs))}"
            else " (until you turn it off)"
            tvLockStatus.text = "Status: LOCKED [${lock.mode.name}]$until\nSource: ${lock.source}"
            btnTurnOff.visibility = android.view.View.VISIBLE
        }
    }

    /**
     * The removal path: the user must explicitly confirm the threats are cleared.
     * We show the active threats, warn against being coerced, and only on a
     * positive acknowledgement do we dismiss those patterns + release the lock
     * (so POE won't immediately re-lock).
     *
     * @param disableAfter also flip the master toggle off (came from the switch).
     */
    private fun showReleaseConfirmation(disableAfter: Boolean) {
        lifecycleScope.launch {
            val threats = withContext(Dispatchers.IO) {
                runCatching { DalController.activeThreats(this@DalSettingsActivity) }.getOrDefault(emptyList())
            }
            val threatList = if (threats.isEmpty()) {
                "No active threats are currently detected."
            } else {
                threats.joinToString("\n") { "•  ${displayName(it.patternType)}" }
            }
            val message = "This will unfreeze your banking & UPI apps" +
                (if (disableAfter) " and turn off protection" else "") + ".\n\n" +
                "Active threats:\n$threatList\n\n" +
                "⚠ Only continue if you are sure the scam is over and NO ONE is telling " +
                "you to do this. If a caller is still pressuring you, keep protection on and call 1930."

            AlertDialog.Builder(this@DalSettingsActivity)
                .setTitle("Confirm the threat is cleared")
                .setMessage(message)
                .setPositiveButton("Yes, threats cleared — unlock") { _, _ ->
                    lifecycleScope.launch {
                        val dismissed = withContext(Dispatchers.IO) {
                            DalController.acknowledgeThreatsAndRelease(this@DalSettingsActivity)
                        }
                        if (disableAfter) {
                            DalConfig.setEnabled(this@DalSettingsActivity, false)
                            setSwitchChecked(false)
                        }
                        Toast.makeText(
                            this@DalSettingsActivity,
                            "Protection removed" + if (dismissed > 0) " — $dismissed threat(s) marked resolved" else "",
                            Toast.LENGTH_LONG
                        ).show()
                        refreshStatus()
                    }
                }
                .setNegativeButton("Keep protected", null)
                .show()
        }
    }

    private fun setSwitchChecked(checked: Boolean) {
        suppressSwitch = true
        switchEnabled.isChecked = checked
        suppressSwitch = false
    }

    private fun displayName(patternType: String): String =
        runCatching { PatternType.valueOf(patternType).displayName }.getOrDefault(patternType)

    private fun preselectGesture(g: EmergencyGesture) {
        val id = when (g) {
            EmergencyGesture.VOL_DOWN_UP_HOLD -> R.id.radioVolDownUp
            EmergencyGesture.VOL_DOWN_TRIPLE -> R.id.radioVolDownTriple
            EmergencyGesture.VOL_UP_TRIPLE -> R.id.radioVolUpTriple
            EmergencyGesture.POWER_TRIPLE -> R.id.radioPowerTriple
        }
        radioGroup.check(id)
    }

    private fun gestureFor(checkedId: Int): EmergencyGesture = when (checkedId) {
        R.id.radioVolDownTriple -> EmergencyGesture.VOL_DOWN_TRIPLE
        R.id.radioVolUpTriple -> EmergencyGesture.VOL_UP_TRIPLE
        R.id.radioPowerTriple -> EmergencyGesture.POWER_TRIPLE
        else -> EmergencyGesture.VOL_DOWN_UP_HOLD
    }
}
