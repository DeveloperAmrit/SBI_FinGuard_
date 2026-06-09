package com.example.finguard

import android.Manifest
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import com.example.finguard.ui.AseLogsActivity
import com.example.finguard.util.PipelineLogger
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private val roleRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        PipelineLogger.info(applicationContext, PipelineLogger.SYSTEM, "Default Dialer request finished")
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            PipelineLogger.info(applicationContext, PipelineLogger.SYSTEM, "All runtime permissions granted")
        } else {
            PipelineLogger.warn(applicationContext, PipelineLogger.SYSTEM, "Some permissions were denied")
        }
        checkSpecialPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        PipelineLogger.info(applicationContext, PipelineLogger.SYSTEM, "FinGuard started")

        findViewById<MaterialButton>(R.id.btnOpenLogs).setOnClickListener {
            startActivity(Intent(this, AseLogsActivity::class.java))
        }
        
        findViewById<MaterialButton>(R.id.btnPoePatterns).setOnClickListener {
            startActivity(Intent(this, com.example.finguard.ui.PoePatternListActivity::class.java))
        }

        requestRuntimePermissions()
    }

    private fun requestRuntimePermissions() {
        val permissions = mutableListOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.RECORD_AUDIO
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        requestPermissionLauncher.launch(permissions.toTypedArray())
    }

    private fun checkSpecialPermissions() {
        if (!isNotificationServiceEnabled()) {
            showSpecialPermissionDialog(
                "Notification Access Required",
                "FinGuard needs Notification Access to protect you from scams on WhatsApp, Gmail, and Instagram. Please enable it in the next screen.",
                Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !isDefaultDialer()) {
            requestRole()
        }
    }

    private fun isNotificationServiceEnabled(): Boolean {
        return NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun isDefaultDialer(): Boolean {
        val roleManager = getSystemService(ROLE_SERVICE) as? RoleManager
        return roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) ?: false
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun requestRole() {
        val roleManager = getSystemService(ROLE_SERVICE) as RoleManager
        val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
        roleRequestLauncher.launch(intent)
    }

    private fun showSpecialPermissionDialog(title: String, message: String, action: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Go to Settings") { _, _ ->
                startActivity(Intent(action))
            }
            .setNegativeButton("Later", null)
            .show()
    }
}
