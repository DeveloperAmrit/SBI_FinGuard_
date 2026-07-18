package com.example.finguard.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.engine.uhe.UheEngine
import com.example.finguard.util.UheLogger
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

/**
 * UHE Monitor Screen
 *
 * Live, terminal-style view of the **User Health Engine** pipeline — the
 * privacy-first, on-device engine that estimates the user's current
 * vulnerability from their own text. Mirrors [AseLogsActivity] but reads the
 * isolated `uhe_logs` table.
 *
 * Features:
 *   - Real-time stream via Room Flow (updates as text is analysed)
 *   - Stage badges (CAPTURE / ENTITY / SITUATION / POLICY / SYSTEM) + severity dots
 *   - Filter chips to isolate one stage
 *   - Auto-scroll to newest entry
 *   - "Inject Distress" / "Inject Normal" — push sample text through the full
 *     UHE pipeline to watch it produce a vulnerability context
 *   - "Clear Logs"
 *
 * Privacy: the raw text of injected/analysed messages is never logged — only
 * the structured signals (entity/intent/emotion/score) appear here.
 */
class UheLogsActivity : BaseActivity() {

    private lateinit var recyclerLogs: RecyclerView
    private lateinit var tvEmpty:      TextView
    private lateinit var tvLogCount:   TextView
    private lateinit var btnClearLogs:      MaterialButton
    private lateinit var btnInjectDistress: MaterialButton
    private lateinit var btnInjectNormal:   MaterialButton

    private lateinit var chipAll:       TextView
    private lateinit var chipCapture:   TextView
    private lateinit var chipEntity:    TextView
    private lateinit var chipSituation: TextView
    private lateinit var chipPolicy:    TextView
    private lateinit var chipSystem:    TextView

    private val adapter = UheLogAdapter()
    private var observeJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_uhe_logs)
        applyEdgeToEdgeInsets()
        setupCommonNavigation()

        recyclerLogs      = findViewById(R.id.recyclerLogs)
        tvEmpty           = findViewById(R.id.tvEmpty)
        tvLogCount        = findViewById(R.id.tvLogCount)
        btnClearLogs      = findViewById(R.id.btnClearLogs)
        btnInjectDistress = findViewById(R.id.btnInjectDistress)
        btnInjectNormal   = findViewById(R.id.btnInjectNormal)
        chipAll       = findViewById(R.id.chipAll)
        chipCapture   = findViewById(R.id.chipCapture)
        chipEntity    = findViewById(R.id.chipEntity)
        chipSituation = findViewById(R.id.chipSituation)
        chipPolicy    = findViewById(R.id.chipPolicy)
        chipSystem    = findViewById(R.id.chipSystem)

        val layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        recyclerLogs.layoutManager = layoutManager
        recyclerLogs.adapter = adapter

        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                val lastVisible = layoutManager.findLastCompletelyVisibleItemPosition()
                val total = adapter.itemCount
                if (lastVisible >= total - itemCount - 1) {
                    recyclerLogs.smoothScrollToPosition(total - 1)
                }
            }
        })

        setupChips()

        btnClearLogs.setOnClickListener {
            lifecycleScope.launch {
                AppDatabase.getDatabase(applicationContext).uheLogDao().clearAll()
            }
        }
        btnInjectDistress.setOnClickListener { injectSample(distress = true) }
        btnInjectNormal.setOnClickListener   { injectSample(distress = false) }

        observeLogs(filter = null)

        UheLogger.info(applicationContext, UheLogger.SYSTEM,
            "🖥 UHE Monitor opened — watching on-device vulnerability analysis")
    }

    private fun observeLogs(filter: String?) {
        observeJob?.cancel()
        val dao = AppDatabase.getDatabase(applicationContext).uheLogDao()
        observeJob = lifecycleScope.launch {
            val flow = if (filter == null) dao.observeAll() else dao.observeByStage(filter)
            flow.collectLatest { logs ->
                adapter.submitList(logs)
                tvLogCount.text = "${NumberFormat.getInstance().format(logs.size)} events"
                tvEmpty.visibility = if (logs.isEmpty()) View.VISIBLE else View.GONE
                recyclerLogs.visibility = if (logs.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    private fun setupChips() {
        val chips = mapOf(
            chipAll       to null,
            chipCapture   to UheLogger.CAPTURE,
            chipEntity    to UheLogger.L3_ENTITY,
            chipSituation to UheLogger.L3_SITUATION,
            chipPolicy    to UheLogger.L4_POLICY,
            chipSystem    to UheLogger.SYSTEM
        )
        setChipSelected(chipAll, true)
        chips.forEach { (chip, stage) ->
            chip.setOnClickListener {
                chips.forEach { (c, _) -> setChipSelected(c, false) }
                setChipSelected(chip, true)
                observeLogs(filter = stage)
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

    /**
     * Runs a representative sample through the full UHE pipeline so the stages
     * light up live. Sample text is analysed on-device and never logged.
     */
    private fun injectSample(distress: Boolean) {
        val sample = if (distress) {
            "Bhai meri naukri chali gayi, loan ka pressure hai, bahut tension ho rahi hai"
        } else {
            "Going out with friends today, feeling great and relaxed"
        }
        lifecycleScope.launch {
            withContext(Dispatchers.Default) {
                UheEngine.getVulnerabilityContext(applicationContext, sample)
            }
        }
    }
}
