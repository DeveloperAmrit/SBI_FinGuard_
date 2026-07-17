package com.example.finguard.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.TextView
import com.example.finguard.R
import com.example.finguard.engine.dal.DalConfig
import com.example.finguard.engine.dal.DalController
import com.example.finguard.engine.dal.DalMode
import com.example.finguard.engine.dal.DalState
import com.example.finguard.engine.dal.EmergencyGesture
import com.example.finguard.ui.dal.DalSettingsActivity
import com.example.finguard.util.PipelineLogger

/**
 * The device-side half of the DAL. As an [AccessibilityService] it can, in the
 * background:
 *  - **detect the foreground app** (window-state changes) and, while a DAL lock is
 *    active, cover any UPI/banking app with a full-screen overlay; and
 *  - **detect the emergency gesture** via [onKeyEvent] (volume-key combos), which
 *    triggers the stealth "network-down" lock.
 *
 * Power-button gestures are detected via a screen on/off receiver (the OS does not
 * deliver KEYCODE_POWER to apps).
 *
 * Overlays use `TYPE_ACCESSIBILITY_OVERLAY`, which an accessibility service may add
 * without the SYSTEM_ALERT_WINDOW permission.
 */
class DalAccessibilityService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var overlayMode: DalMode? = null
    private var lastForegroundPkg: String? = null

    // Gesture detection state
    private var volDownDown = false
    private var volUpDown = false
    private val volDownTimes = ArrayDeque<Long>()
    private val volUpTimes = ArrayDeque<Long>()
    private val screenToggleTimes = ArrayDeque<Long>()
    private var lastGestureFireMs = 0L

    private var screenReceiver: BroadcastReceiver? = null

    companion object {
        private const val LAYER = "DAL"
        private const val GESTURE_WINDOW_MS = 1500L
        private const val HOLD_WINDOW_MS = 900L
        private const val GESTURE_COOLDOWN_MS = 6000L

        @Volatile
        private var instance: DalAccessibilityService? = null

        /** Re-evaluate the overlay after a lock state change (engage/release). */
        fun refresh(context: Context) {
            instance?.let { svc -> svc.main.post { svc.evaluateOverlay() } }
        }

        /** True if this accessibility service is enabled in system settings. */
        fun isEnabled(context: Context): Boolean {
            val expected = "${context.packageName}/${DalAccessibilityService::class.java.name}"
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) return true
            }
            return false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOWS_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            notificationTimeout = 100
        }

        registerScreenReceiver()
        PipelineLogger.info(applicationContext, LAYER, "🛡 DAL accessibility service connected")
        evaluateOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            // Ignore transient system UI / IME windows that aren't a real app switch.
            if (pkg.isBlank()) return
            lastForegroundPkg = pkg
            evaluateOverlay()
        }
    }

    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        event ?: return false
        val now = System.currentTimeMillis()
        val gesture = DalConfig.gesture(applicationContext)

        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    volDownDown = true
                    pushRecent(volDownTimes, now)
                    if (gesture == EmergencyGesture.VOL_DOWN_TRIPLE && countWithin(volDownTimes, GESTURE_WINDOW_MS) >= 3) {
                        fireGesture(now); }
                } else if (event.action == KeyEvent.ACTION_UP) volDownDown = false
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    volUpDown = true
                    pushRecent(volUpTimes, now)
                    if (gesture == EmergencyGesture.VOL_UP_TRIPLE && countWithin(volUpTimes, GESTURE_WINDOW_MS) >= 3) {
                        fireGesture(now); }
                } else if (event.action == KeyEvent.ACTION_UP) volUpDown = false
            }
        }

        // Vol-Down + Vol-Up held together.
        if (gesture == EmergencyGesture.VOL_DOWN_UP_HOLD && volDownDown && volUpDown) {
            val recentBoth = volDownTimes.isNotEmpty() && volUpTimes.isNotEmpty() &&
                kotlin.math.abs(volDownTimes.last() - volUpTimes.last()) <= HOLD_WINDOW_MS
            if (recentBoth) fireGesture(now)
        }

        // Never consume the key — let normal volume behaviour continue so the
        // gesture stays inconspicuous and doesn't break the volume rocker.
        return false
    }

    // ── Emergency gesture ────────────────────────────────────────────────────

    private fun fireGesture(now: Long) {
        if (now - lastGestureFireMs < GESTURE_COOLDOWN_MS) return
        lastGestureFireMs = now
        PipelineLogger.warn(applicationContext, LAYER, "🚨 Emergency gesture detected — engaging stealth lock")
        DalController.triggerStealthNetworkDown(
            applicationContext, reason = "emergency_gesture", source = "USER"
        )
    }

    private fun pushRecent(deque: ArrayDeque<Long>, now: Long) {
        deque.addLast(now)
        while (deque.isNotEmpty() && now - deque.first() > GESTURE_WINDOW_MS) deque.removeFirst()
    }

    private fun countWithin(deque: ArrayDeque<Long>, windowMs: Long): Int {
        val now = System.currentTimeMillis()
        return deque.count { now - it <= windowMs }
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (DalConfig.gesture(applicationContext) != EmergencyGesture.POWER_TRIPLE) return
                val now = System.currentTimeMillis()
                pushRecent(screenToggleTimes, now)
                // 3 power presses ≈ 3 screen toggles within the window.
                if (countWithin(screenToggleTimes, GESTURE_WINDOW_MS) >= 3) fireGesture(now)
            }
        }
        // SCREEN_ON/OFF are protected system broadcasts; declare NOT_EXPORTED on 13+.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }
    }

    // ── Overlay ──────────────────────────────────────────────────────────────

    private fun evaluateOverlay() {
        val lock = DalState.current(applicationContext)
        val pkg = lastForegroundPkg

        val shouldBlock = lock != null &&
            DalConfig.isEnabled(applicationContext) &&
            pkg != null &&
            pkg != applicationContext.packageName &&
            DalConfig.shouldLock(applicationContext, pkg)

        if (shouldBlock && lock != null) {
            showOverlay(lock.mode, lock.reason)
        } else {
            hideOverlay()
        }
    }

    private fun showOverlay(mode: DalMode, reason: String) {
        if (overlayView != null && overlayMode == mode) return
        hideOverlay()

        val layout = if (mode == DalMode.STEALTH)
            R.layout.overlay_dal_stealth else R.layout.overlay_dal_protection
        val view = LayoutInflater.from(this).inflate(layout, null)

        if (mode == DalMode.PROTECTION) {
            view.findViewById<TextView>(R.id.tvDalReason)?.text =
                "Reason: ${reason.replace('_', ' ')}"
            view.findViewById<Button>(R.id.btnDalManage)?.setOnClickListener {
                val i = Intent(this, DalSettingsActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                startActivity(i)
            }
        } else {
            // Stealth: the "Retry" button just re-shows the fake failure.
            view.findViewById<Button>(R.id.btnDalRetry)?.setOnClickListener {
                android.widget.Toast.makeText(
                    this, "Unable to connect. Please try again later.",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        ).apply { gravity = Gravity.CENTER }

        try {
            windowManager?.addView(view, params)
            overlayView = view
            overlayMode = mode
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, LAYER, "Failed to show DAL overlay", e.message)
        }
    }

    private fun hideOverlay() {
        val v = overlayView ?: return
        try {
            windowManager?.removeView(v)
        } catch (_: Exception) {
        } finally {
            overlayView = null
            overlayMode = null
        }
    }

    override fun onDestroy() {
        hideOverlay()
        screenReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        screenReceiver = null
        if (instance === this) instance = null
        super.onDestroy()
    }
}
