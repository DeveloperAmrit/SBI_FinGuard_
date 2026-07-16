package com.example.finguard.ui.browser

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.finguard.R
import com.example.finguard.engine.browser.UrlPreScanner
import com.example.finguard.util.PipelineLogger
import kotlinx.coroutines.launch

/**
 * Entry point of the **Virtual Background Browser** pipeline — the interstitial
 * shown the instant a link is tapped, BEFORE the page loads.
 *
 * Flow:
 * ```
 * link tapped ─► LinkGuardActivity ─► UrlPreScanner.scan()
 *                                        │
 *      TRUSTED / SAFE / SKIPPED_OFFLINE ─┴─► open in the user's normal browser
 *      MALICIOUS ───────────────────────────► warning dialog:
 *                                                • Cancel
 *                                                • Open in Safe Browser (sandbox)
 *                                                • Open Anyway (normal browser, risky)
 * ```
 *
 * Only MALICIOUS links ever touch the sandboxed [SafeBrowserActivity], and only
 * when the user explicitly chooses it. Everything else opens normally.
 *
 * Launch in-app via [start]; it also handles external `VIEW http(s)` intents so a
 * link tapped anywhere on the device can be routed through FinGuard.
 */
class LinkGuardActivity : AppCompatActivity() {

    companion object {
        private const val LAYER = "LINK_GUARD"
        private const val EXTRA_URL = "extra_url"

        /**
         * Public entry point — call from anywhere in the app when a user taps a
         * link to route it through the Virtual Background Browser pipeline.
         */
        fun start(context: Context, url: String) {
            context.startActivity(
                Intent(context, LinkGuardActivity::class.java)
                    .putExtra(EXTRA_URL, url)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        private fun launchNormalBrowser(context: Context, url: String) {
            val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            // Exclude ourselves so we never loop back into LinkGuard.
            val chooser = Intent.createChooser(view, "Open link with").apply {
                putExtra(
                    Intent.EXTRA_EXCLUDE_COMPONENTS,
                    arrayOf(ComponentName(context, LinkGuardActivity::class.java))
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(chooser)
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, "No browser found to open this link.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_link_guard)

        val url = intent.getStringExtra(EXTRA_URL) ?: intent.dataString
        if (url.isNullOrBlank()) {
            Toast.makeText(this, "No link to open.", Toast.LENGTH_SHORT).show()
            finish(); return
        }

        lifecycleScope.launch {
            val result = UrlPreScanner.scan(applicationContext, url)
            PipelineLogger.info(applicationContext, LAYER,
                "Link pre-scan: ${result.verdict}", "url=${result.url} | domain=${result.domain}")
            when (result.verdict) {
                UrlPreScanner.Verdict.TRUSTED,
                UrlPreScanner.Verdict.SAFE,
                UrlPreScanner.Verdict.SKIPPED_OFFLINE -> {
                    launchNormalBrowser(this@LinkGuardActivity, result.url)
                    finish()
                }
                UrlPreScanner.Verdict.MALICIOUS -> showMaliciousWarning(result)
            }
        }
    }

    private fun showMaliciousWarning(result: UrlPreScanner.Result) {
        if (isFinishing) return
        val details = result.threatInfo ?: "This link was flagged as dangerous."
        AlertDialog.Builder(this)
            .setTitle("⚠️ Dangerous link blocked")
            .setMessage(
                "FinGuard flagged this link as unsafe and recommends NOT opening it.\n\n" +
                    "$details\n\n${result.url}\n\n" +
                    "If you still want to see it, open it in the Safe Browser, which disables " +
                    "scripts and downloads."
            )
            .setCancelable(false)
            // Recommended safe path.
            .setPositiveButton("Open in Safe Browser") { _, _ ->
                SafeBrowserActivity.start(this, result.url)
                finish()
            }
            // Explicit risky path.
            .setNeutralButton("Open Anyway") { _, _ ->
                PipelineLogger.warn(applicationContext, LAYER,
                    "User opened MALICIOUS link in normal browser", "url=${result.url}")
                launchNormalBrowser(this, result.url)
                finish()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}
