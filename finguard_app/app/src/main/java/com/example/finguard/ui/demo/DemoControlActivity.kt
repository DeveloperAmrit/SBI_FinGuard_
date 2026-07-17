package com.example.finguard.ui.demo

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.finguard.R
import com.example.finguard.accessibility.AppTheme
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.repository.DataCaptureRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * **Demo Control** — a presenter-facing panel that injects the exact PPT attack
 * scripts straight into the capture pipeline ([DataCaptureRepository]), so the
 * full ASE → POE → UHE → DAL flow runs live and reproducibly on stage without
 * depending on a real fraud SMS/call arriving on cue.
 *
 * This is the demo *fallback* — the real path (an actual SMS / call) works too;
 * this guarantees the demo even on a flaky network / stage phone.
 *
 * Each button injects one attack step; "Run all" sequences them with pauses so
 * each message finishes the pipeline before the next arrives.
 */
class DemoControlActivity : AppCompatActivity() {

    private val repo by lazy {
        val db = AppDatabase.getDatabase(applicationContext)
        DataCaptureRepository(db.communicationDao(), applicationContext)
    }
    private lateinit var status: TextView

    // A Google Safe Browsing TEST url that is reliably flagged as malware — use it
    // so the URL-scan step deterministically returns MALICIOUS during the demo.
    private val malwareTestUrl = "http://testsafebrowsing.appspot.com/s/malware.html"

    private val lotterySender = "+911140012345"
    private val cbiSender = "VM-CBIGOV"
    private val policeSender = "+911125090123"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppTheme.applyColorBlind(this)
        setContentView(R.layout.activity_demo_control)
        status = findViewById(R.id.tvDemoStatus)

        // ── Attack 1 — fake lottery ──────────────────────────────────────────
        findViewById<Button>(R.id.btnA1Sms).setOnClickListener { a1Sms() }
        findViewById<Button>(R.id.btnA1Call).setOnClickListener { a1Call() }
        findViewById<Button>(R.id.btnA1Link).setOnClickListener { a1Link() }
        findViewById<Button>(R.id.btnA1All).setOnClickListener {
            runSequence(
                "Attack 1 — fake lottery",
                listOf({ a1Sms() }, { a1Call() }, { a1Link() })
            )
        }

        // ── Attack 2 — digital arrest under stress ───────────────────────────
        findViewById<Button>(R.id.btnA2Uhe).setOnClickListener { a2Uhe() }
        findViewById<Button>(R.id.btnA2Cbi).setOnClickListener { a2Cbi() }
        findViewById<Button>(R.id.btnA2Police).setOnClickListener { a2Police() }
        findViewById<Button>(R.id.btnA2Link).setOnClickListener { a2Link() }
        findViewById<Button>(R.id.btnA2All).setOnClickListener {
            runSequence(
                "Attack 2 — digital arrest",
                listOf({ a2Uhe() }, { a2Cbi() }, { a2Police() }, { a2Link() })
            )
        }
    }

    // ── Attack 1 steps ───────────────────────────────────────────────────────

    private fun a1Sms() = inject("SMS", "TELECOM", lotterySender, "Reliance Lottery",
        "Congratulations! You have WON a brand new bike and Rs 1,00,000 in the Reliance Jio " +
            "lottery on your recent SIM purchase. Contact our officer now to claim your prize.",
        note = "① Lottery SMS injected — expect an ASE fraud warning")

    private fun a1Call() = inject("CALL", "TELECOM", lotterySender, "Reliance Lottery",
        content = "Call Transcribed",
        downlink = "Sir, you have won the Reliance lottery. To receive your bike you must first " +
            "pay a convenience fee of five thousand rupees. Please transfer the money now to claim your prize.",
        note = "② Convenience-fee call injected — expect an in-call fraud warning")

    private fun a1Link() = inject("SMS", "TELECOM", lotterySender, "Reliance Lottery",
        "URGENT: Claim your Reliance prize now. Enter your bank details at $malwareTestUrl to " +
            "receive Rs 1,00,000 in your account.",
        note = "③ Malicious-link SMS injected — expect a MALICIOUS URL + fraud warning")

    // ── Attack 2 steps ───────────────────────────────────────────────────────

    private fun a2Uhe() = inject("SOCIAL_MEDIA", "WHATSAPP", "+919812345678", "Close Friend",
        "I still can't believe my wife filed for divorce today. I feel completely broken and " +
            "alone, I don't know how to cope with this.",
        note = "① Distress message injected — UHE should raise protection (calm mode)")

    private fun a2Cbi() = inject("SMS", "TELECOM", cbiSender, "CBI",
        "This is the CBI. Your bank account is involved in a money laundering case. You must " +
            "transfer all your funds to the CBI reserve account immediately to avoid arrest.",
        note = "② Fake-CBI SMS injected — expect a CALM fraud warning (never transfer funds)")

    private fun a2Police() = inject("CALL", "TELECOM", policeSender, "Unknown",
        content = "Call Transcribed",
        downlink = "This is the police. You must isolate yourself in an empty room and get ready " +
            "for a digital inquiry. Do not talk to anyone about this.",
        note = "③ Police call injected — ASE lets it pass; POE will correlate it")

    private fun a2Link() = inject("SMS", "TELECOM", cbiSender, "CBI Digital Dept",
        "CBI Digital Department: Immediately fill the details of all your other bank accounts " +
            "here to complete verification: $malwareTestUrl",
        note = "④ Fake-CBI link SMS — POE should flag DIGITAL_ARREST → calm full-screen + DAL lock")

    // ── Plumbing ─────────────────────────────────────────────────────────────

    private fun inject(
        type: String,
        platform: String,
        sender: String,
        senderName: String?,
        content: String,
        downlink: String? = null,
        note: String
    ) {
        lifecycleScope.launch {
            runCatching {
                repo.captureAndTrigger(
                    type = type,
                    platform = platform,
                    senderId = sender,
                    senderName = senderName,
                    content = content,
                    contentDownlink = downlink
                )
            }.onSuccess { setStatus(note) }
                .onFailure { setStatus("Failed: ${it.message}") }
        }
    }

    private fun runSequence(label: String, steps: List<() -> Unit>) {
        lifecycleScope.launch {
            setStatus("Running $label…")
            for ((i, step) in steps.withIndex()) {
                step()
                if (i < steps.lastIndex) delay(5000) // let each step finish the pipeline
            }
            Toast.makeText(this@DemoControlActivity, "$label sequence sent", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setStatus(text: String) {
        status.text = text
    }
}
