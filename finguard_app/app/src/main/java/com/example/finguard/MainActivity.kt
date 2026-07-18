package com.example.finguard

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.navigation.NavigationView
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.ui.AseLogsActivity
import com.example.finguard.ui.PoePatternListActivity
import com.example.finguard.ui.UheLogsActivity
import com.example.finguard.ui.ScanActivity
import com.example.finguard.util.PipelineLogger
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

import com.example.finguard.ui.BaseActivity

class MainActivity : BaseActivity() {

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
        com.example.finguard.accessibility.AppTheme.applyColorBlind(this)

        // Auth gate: no session → go to the login screen (bank OTP sign-in).
        if (!com.example.finguard.data.auth.AuthManager.isLoggedIn(this)) {
            startActivity(Intent(this, com.example.finguard.ui.auth.LoginActivity::class.java))
            finish()
            return
        }

        // Draw edge-to-edge: header gradient extends behind status bar
        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContentView(R.layout.activity_main)

        setupCommonNavigation()
        setActiveNavTab(R.id.navHome)

        // Dynamically apply status bar inset as padding on the header
        val headerBar = findViewById<RelativeLayout>(R.id.headerBar)
        val headerBasePaddingTop = headerBar.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(headerBar) { view, insets ->
            val statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val cutoutHeight = insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top
            // Clear the status bar AND any display cutout (notch / punch-hole / dynamic island),
            // then add breathing room scaled to screen density.
            val breathingRoom = (12 * resources.displayMetrics.density).toInt()
            view.setPadding(
                view.paddingLeft,
                maxOf(statusBarHeight, cutoutHeight) + headerBasePaddingTop + breathingRoom,
                view.paddingRight,
                view.paddingBottom
            )
            insets
        }

        val bottomNav = findViewById<View>(R.id.bottomNav)
        val initialPaddingBottom = bottomNav.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(bottomNav) { view, insets ->
            val navBarHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                initialPaddingBottom + navBarHeight
            )
            insets
        }

        val mainScrollView = findViewById<View>(R.id.mainScrollView)
        ViewCompat.setOnApplyWindowInsetsListener(mainScrollView) { view, insets ->
            val navBarHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                navBarHeight
            )
            insets
        }

        PipelineLogger.info(applicationContext, PipelineLogger.SYSTEM, "FinGuard started")

        setupGreeting()
        setupAnimations()
        setupClickListeners()
        loadDashboardData()
        requestRuntimePermissions()

        // Start the live APK download / install guard (foreground service).
        com.example.finguard.service.AppGuardService.start(applicationContext)
    }

    override fun onResume() {
        super.onResume()
        loadDashboardData()
        updateHygieneScore()
    }

    /**
     * Surface the NAE Cyber Hygiene Score (earned in the Learn Center quizzes) in
     * the Home header. Read fresh each time so it reflects quizzes just answered.
     */
    private fun updateHygieneScore() {
        val learnPrefs = getSharedPreferences("finguard_learn_prefs", android.content.Context.MODE_PRIVATE)
        val score = learnPrefs.getInt("score", 0)
        val tv = findViewById<TextView>(R.id.tvHygieneScore) ?: return
        tv.text = "Hygiene: $score"
        tv.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_shield, 0, 0, 0)
        tv.compoundDrawablePadding = 12
        tv.setBackgroundResource(if (score >= 0) R.drawable.bg_hygiene_green else R.drawable.bg_hygiene_red)
    }

    // ── Greeting based on time of day ──────────────────────────────

    private fun setupGreeting() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when {
            hour < 12 -> getString(R.string.home_greeting_morning)
            hour < 17 -> getString(R.string.home_greeting_afternoon)
            else -> getString(R.string.home_greeting_evening)
        }
        findViewById<TextView>(R.id.tvGreeting).text = greeting
    }

    // ── Micro-animations for premium feel ──────────────────────────

    private fun setupAnimations() {
        // Shield pulse animation
        val shieldPulse = findViewById<View>(R.id.shieldPulseOuter)
        val pulseAnim = ObjectAnimator.ofPropertyValuesHolder(
            shieldPulse,
            PropertyValuesHolder.ofFloat("scaleX", 1f, 1.15f, 1f),
            PropertyValuesHolder.ofFloat("scaleY", 1f, 1.15f, 1f),
            PropertyValuesHolder.ofFloat("alpha", 0.15f, 0.35f, 0.15f)
        ).apply {
            duration = 2000
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        pulseAnim.start()

        // Active dot blink
        val dotActive = findViewById<View>(R.id.dotActive)
        val dotBlink = ObjectAnimator.ofFloat(dotActive, "alpha", 1f, 0.3f, 1f).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        dotBlink.start()

        // Fade-in the status card
        val statusCard = findViewById<View>(R.id.statusCard)
        statusCard.alpha = 0f
        statusCard.translationY = 30f
        statusCard.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(600)
            .setStartDelay(200)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()
    }

    // ── Click listeners ────────────────────────────────────────────

    private fun setupClickListeners() {
        // Dev tools
        findViewById<MaterialButton>(R.id.btnOpenLogs).setOnClickListener {
            startActivity(Intent(this, AseLogsActivity::class.java))
        }

        findViewById<MaterialButton>(R.id.btnPoePatterns).setOnClickListener {
            startActivity(Intent(this, PoePatternListActivity::class.java))
        }

        findViewById<MaterialButton>(R.id.btnUheMonitor)?.setOnClickListener {
            startActivity(Intent(this, UheLogsActivity::class.java))
        }

        // Quick actions
        findViewById<View>(R.id.actionScan).setOnClickListener {
            startActivity(Intent(this, ScanActivity::class.java))
        }

        findViewById<View>(R.id.actionReport).setOnClickListener {
            Toast.makeText(this, "Report feature coming soon", Toast.LENGTH_SHORT).show()
        }

        findViewById<View>(R.id.actionFamily).setOnClickListener {
            Toast.makeText(this, "Family protection coming soon", Toast.LENGTH_SHORT).show()
        }

        findViewById<View>(R.id.actionEmergency).setOnClickListener {
            Toast.makeText(this, "Emergency hotline coming soon", Toast.LENGTH_SHORT).show()
        }

        // See AI button
        findViewById<View>(R.id.btnSeeAi).setOnClickListener {
            startActivity(Intent(this, AseLogsActivity::class.java))
        }

        val drawerLayout = findViewById<DrawerLayout>(R.id.drawerLayout)
        
        val navView = findViewById<NavigationView>(R.id.navView)
        navView.setNavigationItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_drawer_home -> { /* Already on home, do nothing */ }
                R.id.nav_profile -> showProfile()
                R.id.nav_ase_logs -> startActivity(Intent(this, AseLogsActivity::class.java))
                R.id.nav_poe_logs -> startActivity(Intent(this, PoePatternListActivity::class.java))
                R.id.nav_uhe_logs -> startActivity(Intent(this, UheLogsActivity::class.java))
                R.id.nav_settings -> startActivity(Intent(this, com.example.finguard.ui.accessibility.AccessibilitySettingsActivity::class.java))
                R.id.nav_demo -> startActivity(Intent(this, com.example.finguard.ui.demo.DemoControlActivity::class.java))
                R.id.nav_logout -> confirmLogout()
            }
            drawerLayout.closeDrawer(GravityCompat.START)
            true
        }
    }

    // ── Account / session ──────────────────────────────────────────

    private fun showProfile() {
        val s = com.example.finguard.data.auth.AuthManager.current(this)
        val msg = if (s == null) "Not signed in." else buildString {
            append(s.fullName ?: "Account holder"); append("\n")
            append("Account: ****"); append(s.accountNumber.takeLast(4)); append("\n")
            s.mobileNumber?.let { append("Mobile: "); append(it) }
        }
        AlertDialog.Builder(this).setTitle("Profile").setMessage(msg)
            .setPositiveButton("OK", null).show()
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Sign out?")
            .setMessage("You'll need your account number and an OTP to sign back in. " +
                "Background protection keeps running on this device.")
            .setPositiveButton("Sign out") { _, _ ->
                com.example.finguard.data.auth.AuthManager.clear(this)
                // Detach the account from the DAL and lift any active lock.
                com.example.finguard.engine.dal.DalConfig.setAccountNumber(this, null)
                com.example.finguard.engine.dal.DalController.releaseLock(this, source = "USER")
                startActivity(Intent(this, com.example.finguard.ui.auth.LoginActivity::class.java))
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ── Dashboard data from Room DB ────────────────────────────────

    private fun loadDashboardData() {
        val db = AppDatabase.getDatabase(applicationContext)
        lifecycleScope.launch {
            try {
                val fraudCount = withContext(Dispatchers.IO) {
                    db.communicationDao().getFraudMessages().size
                }
                val suspiciousCount = withContext(Dispatchers.IO) {
                    db.communicationDao().getSuspiciousMessages().size
                }

                val totalBlocked = fraudCount + suspiciousCount

                // Update threats blocked chip
                findViewById<TextView>(R.id.chipThreatsBlocked).apply {
                    text = "$totalBlocked Blocked"
                    setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_error_circle, 0, 0, 0)
                    compoundDrawablePadding = 12
                }

                // Update risk level based on recent fraud
                val chipRisk = findViewById<TextView>(R.id.chipRisk)
                when {
                    fraudCount > 5 -> {
                        chipRisk.text = "Risk: High"
                        chipRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_error_circle, 0, 0, 0)
                        chipRisk.compoundDrawablePadding = 12
                        chipRisk.setBackgroundResource(R.drawable.bg_chip_blue) // will create a red variant if needed
                    }
                    fraudCount > 0 -> {
                        chipRisk.text = "Risk: Medium"
                        chipRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_warning_circle, 0, 0, 0)
                        chipRisk.compoundDrawablePadding = 12
                    }
                    else -> {
                        chipRisk.text = "Risk: Low"
                        chipRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_check_circle, 0, 0, 0)
                        chipRisk.compoundDrawablePadding = 12
                    }
                }

                // Update last scan time
                val lastLog = withContext(Dispatchers.IO) {
                    db.pipelineLogDao().getLatestLog()
                }
                val tvLastScan = findViewById<TextView>(R.id.tvLastScan)
                if (lastLog != null) {
                    val diff = System.currentTimeMillis() - lastLog.timestamp
                    val mins = (diff / 60000).toInt()
                    tvLastScan.text = when {
                        mins < 1 -> getString(R.string.home_last_scan, getString(R.string.home_just_now))
                        mins < 60 -> getString(R.string.home_last_scan, "$mins mins ago")
                        else -> getString(R.string.home_last_scan, "${mins / 60}h ago")
                    }
                } else {
                    tvLastScan.text = getString(R.string.home_last_scan, "No scans yet")
                }

                // Update security score based on data (colour-blind-aware palette)
                val score = calculateSecurityScore(fraudCount, suspiciousCount)
                val tvScore = findViewById<TextView>(R.id.tvSecurityScore)
                tvScore.text = score.toString()
                val pal = com.example.finguard.accessibility.AccessibilityColors.palette(this@MainActivity)
                tvScore.setTextColor(
                    when {
                        score >= 80 -> pal.safe
                        score >= 50 -> pal.warning
                        else -> pal.danger
                    }
                )
                // The Cyber Hygiene badge (tvHygieneScore) reflects the NAE quiz score
                // and is owned by updateHygieneScore() (refreshed on resume).
                updateHygieneScore()

                // Update live alerts with real data
                updateLiveAlerts(fraudCount, suspiciousCount)

            } catch (e: Exception) {
                // Database may not be ready yet, use defaults
                PipelineLogger.warn(applicationContext, PipelineLogger.SYSTEM,
                    "Dashboard data load failed: ${e.message}")
            }
        }
    }

    private fun calculateSecurityScore(fraudCount: Int, suspiciousCount: Int): Int {
        // Start from 100 and deduct
        var score = 100
        score -= fraudCount * 8   // Each fraud significantly drops score
        score -= suspiciousCount * 3 // Each suspicious mildly drops score
        return score.coerceIn(0, 100)
    }

    private fun updateLiveAlerts(fraudCount: Int, suspiciousCount: Int) {
        val tvAlert1 = findViewById<TextView>(R.id.tvAlert1)
        val tvAlert2 = findViewById<TextView>(R.id.tvAlert2)
        val tvAlert3 = findViewById<TextView>(R.id.tvAlert3)

        if (fraudCount > 0) {
            tvAlert1.text = "$fraudCount active threat(s) detected. Urgent action required."
        } else {
            tvAlert1.text = "No active threats. System running normally."
        }

        if (suspiciousCount > 0) {
            tvAlert2.text = "$suspiciousCount suspicious message(s) under review."
        } else {
            tvAlert2.text = "All communications verified clean."
        }

        tvAlert3.text = "AI Engine monitoring all channels in real-time."
    }

    // ── Permissions ────────────────────────────────────────────────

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
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager()) {
            // All-files access lets FinGuard watch the Downloads folder and scan
            // APK files the instant a browser downloads them. Without it, only the
            // install-time scan runs.
            requestAllFilesAccess()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun requestAllFilesAccess() {
        AlertDialog.Builder(this)
            .setTitle("Allow download scanning")
            .setMessage(
                "To scan APK files the moment they are downloaded from a browser, " +
                    "FinGuard needs 'All files access'. Please enable it on the next screen."
            )
            .setPositiveButton("Go to Settings") { _, _ ->
                try {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            android.net.Uri.parse("package:$packageName"))
                    )
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
            .setNegativeButton("Later", null)
            .show()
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
