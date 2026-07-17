package com.example.finguard.ui

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import com.example.finguard.R
import com.example.finguard.accessibility.AccessibilityColors
import com.example.finguard.accessibility.AppTheme
import com.example.finguard.accessibility.SemanticSymbols
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.engine.poe.reporting.HttpCentralReportingClient
import kotlinx.coroutines.launch
import org.json.JSONObject

class PoePatternDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PATTERN_ID = "extra_pattern_id"
    }

    private lateinit var tvPatternType: TextView
    private lateinit var tvSeverityBadge: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvConfidence: TextView
    private lateinit var tvEvidenceSummary: TextView
    private lateinit var cloudAnalysisContainer: LinearLayout
    private lateinit var tvCloudResult: TextView
    private lateinit var btnDismiss: Button
    private lateinit var btnReport: Button

    private var currentPattern: PatternEntity? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppTheme.applyColorBlind(this)
        setContentView(R.layout.activity_poe_pattern_detail)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        tvPatternType = findViewById(R.id.tvPatternType)
        tvSeverityBadge = findViewById(R.id.tvSeverityBadge)
        tvStatus = findViewById(R.id.tvStatus)
        tvConfidence = findViewById(R.id.tvConfidence)
        tvEvidenceSummary = findViewById(R.id.tvEvidenceSummary)
        cloudAnalysisContainer = findViewById(R.id.cloudAnalysisContainer)
        tvCloudResult = findViewById(R.id.tvCloudResult)
        btnDismiss = findViewById(R.id.btnDismiss)
        btnReport = findViewById(R.id.btnReport)

        val patternId = intent.getStringExtra(EXTRA_PATTERN_ID)
        if (patternId == null) {
            finish()
            return
        }

        loadPattern(patternId)

        btnDismiss.setOnClickListener {
            updateStatus("DISMISSED")
        }

        btnReport.setOnClickListener {
            if (currentPattern?.status == "CONFIRMED") {
                reportToCentral()
            } else {
                // If it wasn't confirmed by cloud, allow user to manually confirm and report
                updateStatus("CONFIRMED") {
                    reportToCentral()
                }
            }
        }
    }

    private fun loadPattern(id: String) {
        val patternDao = AppDatabase.getDatabase(this).patternDao()
        lifecycleScope.launch {
            val pattern = patternDao.getPatternById(id)
            if (pattern != null) {
                currentPattern = pattern
                populateUi(pattern)
            } else {
                Toast.makeText(this@PoePatternDetailActivity, "Pattern not found", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun populateUi(pattern: PatternEntity) {
        tvPatternType.text = pattern.patternType.replace("_", " ")
        tvSeverityBadge.text = "${SemanticSymbols.forSeverity(pattern.severity)} ${pattern.severity}"
        tvStatus.text = "Status: ${pattern.status}"
        
        val confPercent = (pattern.confidence * 100).toInt()
        tvConfidence.text = "Confidence: $confPercent%"

        tvEvidenceSummary.text = pattern.evidenceSummary

        if (pattern.cloudAnalysisResult != null) {
            cloudAnalysisContainer.visibility = View.VISIBLE
            try {
                val json = JSONObject(pattern.cloudAnalysisResult)
                val verdict = json.optString("verdict", "UNKNOWN")
                val reasoning = json.optString("reasoning", "")
                tvCloudResult.text = "Verdict: $verdict\n\nReasoning: $reasoning"
            } catch (e: Exception) {
                tvCloudResult.text = pattern.cloudAnalysisResult
            }
        } else {
            if (pattern.cloudAnalysisRequested) {
                cloudAnalysisContainer.visibility = View.VISIBLE
                tvCloudResult.text = "Cloud analysis requested. Awaiting response..."
            } else {
                cloudAnalysisContainer.visibility = View.GONE
            }
        }

        val severityColor = when (pattern.severity) {
            "CRITICAL", "HIGH" -> AccessibilityColors.danger(this)
            "MEDIUM" -> AccessibilityColors.warning(this)
            else -> AccessibilityColors.safe(this)
        }
        tvSeverityBadge.setTextColor(getColor(R.color.text_primary))
        tvSeverityBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(severityColor)

        btnDismiss.isEnabled = pattern.status != "DISMISSED"
        btnReport.isEnabled = !pattern.reportedToCentral && pattern.status != "DISMISSED"
        if (pattern.reportedToCentral) {
            btnReport.text = "Reported to Central"
        }
    }

    private fun updateStatus(newStatus: String, onComplete: (() -> Unit)? = null) {
        val pattern = currentPattern ?: return
        val patternDao = AppDatabase.getDatabase(this).patternDao()
        lifecycleScope.launch {
            val updated = pattern.copy(status = newStatus, updatedAt = System.currentTimeMillis())
            patternDao.updatePattern(updated)
            currentPattern = updated
            populateUi(updated)
            Toast.makeText(this@PoePatternDetailActivity, "Status updated to $newStatus", Toast.LENGTH_SHORT).show()
            onComplete?.invoke()
        }
    }

    private fun reportToCentral() {
        val pattern = currentPattern ?: return
        val patternDao = AppDatabase.getDatabase(this).patternDao()
        val originalLabel = btnReport.text
        btnReport.isEnabled = false
        btnReport.text = "Reporting…"
        lifecycleScope.launch {
            val client = HttpCentralReportingClient(applicationContext)
            // A manual "Report" is the user confirming this campaign, so report a
            // CONFIRMED view of it. Only anonymised metadata leaves the device
            // (SHA-256 sender hashes + relative time window — see the client).
            val toReport = if (pattern.status == "CONFIRMED") pattern
                           else pattern.copy(status = "CONFIRMED")
            val ok = client.reportConfirmedPattern(toReport)
            if (ok) {
                val updated = pattern.copy(reportedToCentral = true, updatedAt = System.currentTimeMillis())
                patternDao.updatePattern(updated)
                currentPattern = updated
                populateUi(updated)
                Toast.makeText(this@PoePatternDetailActivity,
                    "Reported to Central Server", Toast.LENGTH_SHORT).show()
            } else {
                // Fail open: leave the pattern unreported so it can be retried.
                populateUi(pattern)
                btnReport.text = originalLabel
                Toast.makeText(this@PoePatternDetailActivity,
                    "Couldn't reach the Central Server. Please try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
