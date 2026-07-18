package com.example.finguard.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.repository.DataCaptureRepository
import com.example.finguard.util.PipelineLogger
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.NumberFormat

/**
 * ASE Pipeline Monitor Screen
 *
 * Provides a live, terminal-style view of the Anti-Scam Engine pipeline.
 *
 * Features:
 *   - Real-time log stream via Room Flow → immediate updates as workers process messages
 *   - Color-coded layer badges (CAPTURE / L2 / L3 / L4 / L5_POLICY / L6_AI) and severity levels
 *   - Filter chips to isolate a single layer's output
 *   - Auto-scroll to newest entry
 *   - "Inject Test SMS" — pushes a benign test message through the full pipeline
 *   - "Inject Fraud SMS" — pushes a high-risk scam message to test fraud detection
 *   - "Clear Logs" — wipes the log table
 */
class AseLogsActivity : BaseActivity() {

    // ── Views ──────────────────────────────────────────────────────────────
    private lateinit var recyclerLogs: RecyclerView
    private lateinit var tvEmpty:      TextView
    private lateinit var tvLogCount:   TextView
    private lateinit var btnClearLogs:   MaterialButton
    private lateinit var btnInjectTest:  MaterialButton
    private lateinit var btnInjectFraud: MaterialButton

    // Filter chips — ALL | CAPTURE | L2 | L3 | L4 | L5 | L6
    private lateinit var chipAll:     TextView
    private lateinit var chipCapture: TextView
    private lateinit var chipL2:      TextView
    private lateinit var chipL3:      TextView
    private lateinit var chipL4:      TextView
    private lateinit var chipL5:      TextView
    private lateinit var chipL6:      TextView

    // ── State ──────────────────────────────────────────────────────────────
    private val adapter = PipelineLogAdapter()
    private var activeFilter: String? = null   // null = show ALL
    private var observeJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ase_logs)
        applyEdgeToEdgeInsets()
        
        setupCommonNavigation()

        // ── Bind views ─────────────────────────────────────────────────────
        recyclerLogs    = findViewById(R.id.recyclerLogs)
        tvEmpty         = findViewById(R.id.tvEmpty)
        tvLogCount      = findViewById(R.id.tvLogCount)
        btnClearLogs    = findViewById(R.id.btnClearLogs)
        btnInjectTest   = findViewById(R.id.btnInjectTest)
        btnInjectFraud  = findViewById(R.id.btnInjectFraud)
        chipAll         = findViewById(R.id.chipAll)
        chipCapture     = findViewById(R.id.chipCapture)
        chipL2          = findViewById(R.id.chipL2)
        chipL3          = findViewById(R.id.chipL3)
        chipL4          = findViewById(R.id.chipL4)
        chipL5          = findViewById(R.id.chipL5)
        chipL6          = findViewById(R.id.chipL6)

        // ── RecyclerView setup ─────────────────────────────────────────────
        val layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        recyclerLogs.layoutManager = layoutManager
        recyclerLogs.adapter = adapter

        // Auto-scroll to bottom when new items arrive
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                val lastVisible = layoutManager.findLastCompletelyVisibleItemPosition()
                val total = adapter.itemCount
                if (lastVisible >= total - itemCount - 1) {
                    recyclerLogs.smoothScrollToPosition(total - 1)
                }
            }
        })

        // ── Filter chip clicks ─────────────────────────────────────────────
        setupChips()

        // ── Button actions ─────────────────────────────────────────────────
        btnClearLogs.setOnClickListener {
            lifecycleScope.launch {
                AppDatabase.getDatabase(applicationContext).pipelineLogDao().clearAll()
            }
        }

        btnInjectTest.setOnClickListener {
            injectTestMessage(isFraud = false)
        }

        btnInjectFraud.setOnClickListener {
            injectTestMessage(isFraud = true)
        }

        // ── Start observing (defaults to ALL) ─────────────────────────────
        observeLogs(filter = null)

        // Log that the screen was opened
        PipelineLogger.info(applicationContext, PipelineLogger.SYSTEM,
            "🖥 ASE Monitor opened — watching pipeline activity")
    }

    // ── Log observation ────────────────────────────────────────────────────

    private fun observeLogs(filter: String?) {
        observeJob?.cancel()
        val dao = AppDatabase.getDatabase(applicationContext).pipelineLogDao()

        observeJob = lifecycleScope.launch {
            val flow = if (filter == null) dao.observeAll() else dao.observeByLayer(filter)
            flow.collectLatest { logs ->
                adapter.submitList(logs)
                tvLogCount.text = "${NumberFormat.getInstance().format(logs.size)} events"
                tvEmpty.visibility = if (logs.isEmpty()) View.VISIBLE else View.GONE
                recyclerLogs.visibility = if (logs.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    // ── Filter chip setup ──────────────────────────────────────────────────

    private fun setupChips() {
        val chips = mapOf(
            chipAll     to null,
            chipCapture to PipelineLogger.CAPTURE,
            chipL2      to PipelineLogger.L2,
            chipL3      to PipelineLogger.L3,
            chipL4      to PipelineLogger.L4,
            chipL5      to PipelineLogger.L5,
            chipL6      to PipelineLogger.L6
        )

        // Default: ALL selected
        setChipSelected(chipAll, true)

        chips.forEach { (chip, layer) ->
            chip.setOnClickListener {
                activeFilter = layer
                chips.forEach { (c, _) -> setChipSelected(c, false) }
                setChipSelected(chip, true)
                observeLogs(filter = layer)
            }
        }
    }

    private fun setChipSelected(chip: TextView, selected: Boolean) {
        if (selected) {
            chip.background = getDrawable(R.drawable.chip_selected)
            chip.setTextColor(Color.BLACK)
        } else {
            chip.background = getDrawable(R.drawable.chip_unselected)
            chip.setTextColor(Color.parseColor("#B3FFFFFF"))
        }
    }

    // ── Test injection ─────────────────────────────────────────────────────

    private fun injectTestMessage(isFraud: Boolean) {
        lifecycleScope.launch {
            val db   = AppDatabase.getDatabase(applicationContext)
            val repo = DataCaptureRepository(db.communicationDao(), applicationContext)

            if (isFraud) {
                // Scam message that should trigger all fraud signals
                repo.captureAndTrigger(
                    type       = "SMS",
                    platform   = "TELECOM",
                    senderId   = "+911234567890",
                    senderName = null,
                    content    = "URGENT: Your SBI account has been BLOCKED due to suspicious activity! " +
                                 "Send your OTP immediately to verify: 9876. " +
                                 "Click http://sbi-secure-verify.xyz/unlock to restore access. " +
                                 "Failure to comply will result in permanent account suspension."
                )
                PipelineLogger.warn(applicationContext, PipelineLogger.SYSTEM,
                    "🧪 Test FRAUD SMS injected — watch pipeline process it",
                    "sender=+911234567890 | contains=OTP,URL,urgency | expected=HIGH_CONFIDENCE_FRAUD")
            } else {
                // Benign message that should pass cleanly
                repo.captureAndTrigger(
                    type       = "SMS",
                    platform   = "TELECOM",
                    senderId   = "+919999999999",
                    senderName = null,
                    content    = "Hi! Your order #ORD-2024-456 has been shipped and will arrive by tomorrow. " +
                                 "Track it at: https://amazon.com/track/ORD-2024-456"
                )
                PipelineLogger.info(applicationContext, PipelineLogger.SYSTEM,
                    "🧪 Test CLEAN SMS injected — watch pipeline process it",
                    "sender=+919999999999 | domain=amazon.com (trusted) | expected=SAFE")
            }
        }
    }
}
