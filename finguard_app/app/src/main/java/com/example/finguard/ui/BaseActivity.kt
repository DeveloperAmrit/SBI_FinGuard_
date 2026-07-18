package com.example.finguard.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.example.finguard.MainActivity
import com.example.finguard.R
import com.example.finguard.accessibility.AppTheme
import com.example.finguard.ui.learn.LearnActivity

/**
 * BaseActivity — Shared navigation setup for all FinGuard screens.
 *
 * Provides common header bar and bottom navigation click handling.
 * All activities that display the persistent header + bottom nav should
 * extend this class and call [setupCommonNavigation] in onCreate.
 */
open class BaseActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Layer the colour-blind palette overlay before the subclass inflates its
        // layout, so every ?attr/color* in this screen resolves to the safe palette.
        AppTheme.applyColorBlind(this)
    }

    /**
     * Draws the screen edge-to-edge and offsets the shared header/bottom-nav so
     * they clear the status bar (incl. display cutout / notch) and the gesture
     * navigation bar. Call in onCreate() AFTER setContentView().
     *
     * MainActivity handles its own insets inline, so it must NOT call this.
     */
    protected fun applyEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)

        findViewById<View>(R.id.headerBar)?.let { header ->
            val basePadding = header.paddingTop
            ViewCompat.setOnApplyWindowInsetsListener(header) { view, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
                view.setPadding(
                    view.paddingLeft,
                    maxOf(bars.top, cutout.top) + basePadding,
                    view.paddingRight,
                    view.paddingBottom
                )
                insets
            }
        }

        findViewById<View>(R.id.bottomNav)?.let { nav ->
            val basePadding = nav.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(nav) { view, insets ->
                val navBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                view.setPadding(
                    view.paddingLeft,
                    view.paddingTop,
                    view.paddingRight,
                    basePadding + navBar
                )
                insets
            }
        }
    }

    /**
     * Call this in onCreate() after setContentView() to wire up the
     * header bar (hamburger menu) and bottom navigation bar click listeners.
     */
    protected fun setupCommonNavigation() {
        setupBottomNav()
        setupHeaderMenu()
    }

    private fun setupBottomNav() {
        // Home
        findViewById<View>(R.id.navHome)?.setOnClickListener {
            if (this !is MainActivity) {
                val intent = Intent(this, MainActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                startActivity(intent)
                finish()
            }
        }

        // Scan
        findViewById<View>(R.id.navScan)?.setOnClickListener {
            if (this !is ScanActivity) {
                val intent = Intent(this, ScanActivity::class.java)
                startActivity(intent)
                if (this !is MainActivity) finish()
            }
        }

        // Guard — DAL App & Service Locker control panel
        findViewById<View>(R.id.navGuard)?.setOnClickListener {
            if (this !is com.example.finguard.ui.dal.DalSettingsActivity) {
                val intent = Intent(this, com.example.finguard.ui.dal.DalSettingsActivity::class.java)
                startActivity(intent)
                if (this !is MainActivity) finish()
            }
        }

        // Learn
        findViewById<View>(R.id.navLearn)?.setOnClickListener {
            if (this !is LearnActivity) {
                val intent = Intent(this, LearnActivity::class.java)
                startActivity(intent)
                if (this !is MainActivity) finish()
            }
        }

        // Chatbot
        findViewById<View>(R.id.navChatbot)?.setOnClickListener {
            if (this !is com.example.finguard.ui.chat.ChatbotActivity) {
                val intent = Intent(this, com.example.finguard.ui.chat.ChatbotActivity::class.java)
                startActivity(intent)
                if (this !is MainActivity) finish()
            }
        }
    }

    private fun setupHeaderMenu() {
        // Hamburger menu — try drawer first, then just go home
        findViewById<View>(R.id.navMore)?.setOnClickListener {
            val drawerLayout = findViewById<DrawerLayout>(R.id.drawerLayout)
            if (drawerLayout != null) {
                drawerLayout.openDrawer(GravityCompat.START)
            } else {
                // No drawer on this page, navigate home
                val intent = Intent(this, MainActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                startActivity(intent)
                finish()
            }
        }
    }

    /**
     * Highlights the active tab in the bottom nav.
     * Call after setupCommonNavigation().
     *
     * @param activeTabId The R.id of the active nav item (e.g., R.id.navScan)
     */
    protected fun setActiveNavTab(activeTabId: Int) {
        val navIds = listOf(R.id.navHome, R.id.navScan, R.id.navGuard, R.id.navLearn, R.id.navChatbot)
        for (navId in navIds) {
            val navItem = findViewById<View>(navId) ?: continue
            // Find the label TextView (second child of the LinearLayout)
            val container = navItem as? android.widget.LinearLayout ?: continue
            if (container.childCount >= 2) {
                val icon = container.getChildAt(0) as? android.widget.ImageView
                val label = container.getChildAt(1) as? android.widget.TextView ?: continue
                if (navId == activeTabId) {
                    icon?.setColorFilter(getColor(R.color.nav_active))
                    label.setTextColor(getColor(R.color.nav_active))
                    label.setTypeface(null, android.graphics.Typeface.BOLD)
                } else {
                    icon?.setColorFilter(getColor(R.color.nav_inactive))
                    label.setTextColor(getColor(R.color.nav_inactive))
                    label.setTypeface(null, android.graphics.Typeface.NORMAL)
                }
            }
        }
    }
}
