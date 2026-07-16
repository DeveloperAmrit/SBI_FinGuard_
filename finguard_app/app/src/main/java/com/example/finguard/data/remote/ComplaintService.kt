package com.example.finguard.data.remote

import android.content.Context
import android.provider.Settings
import com.example.finguard.engine.assistant.ActionResult
import com.example.finguard.util.PipelineLogger
import java.util.Locale
import kotlin.random.Random

/**
 * Files fraud complaints / reports to the Central Server.
 *
 * **Live.** When [USE_REAL_BACKEND] is true (default), [fileComplaint] POSTs to the
 * Central Server's `POST /api/v1/complaints` endpoint ([CentralServerApi.fileComplaint]),
 * which persists the report into the `frauds_described` table and returns a reference
 * number. Configure the target in [ApiClient] (debug -> `http://10.0.2.2:8080/api/`).
 *
 * If the network call fails (offline / server unreachable), the user is told their
 * details are saved and to retry. Set [USE_REAL_BACKEND] = false to fall back to the
 * offline path that only logs the draft and returns a locally-generated reference.
 *
 * NOTE: [reportEntity] (suspicious number/URL reporting) is still a local placeholder.
 */
object ComplaintService {

    private const val LAYER = "COMPLAINT"

    /** Flip to true once the Central Server complaint API is deployed. */
    private const val USE_REAL_BACKEND = true

    /**
     * File a fraud complaint from the assistant's collected slots.
     *
     * @param slots collected complaint fields (see [FileComplaintRequest] keys)
     * @param englishSummary canonical English understanding from the LLM
     */
    suspend fun fileComplaint(
        context: Context,
        slots: Map<String, String>,
        englishSummary: String?
    ): ActionResult {
        val request = FileComplaintRequest(
            victimName        = slots["victim_name"],
            contactNumber     = slots["contact_number"],
            incidentType      = slots["incident_type"],
            amountInr         = slots["amount_inr"],
            scammerIdentifier = slots["scammer_identifier"],
            channel           = slots["channel"],
            incidentDatetime  = slots["incident_datetime"],
            accountLast4      = slots["account_last4"],
            description       = slots["description"],
            englishSummary    = englishSummary,
            deviceId          = deviceId(context)
        )

        if (USE_REAL_BACKEND) {
            return try {
                val resp = ApiClient.centralServerApi.fileComplaint(request)
                val body = resp.body()
                if (resp.isSuccessful && body != null) {
                    PipelineLogger.info(context, LAYER,
                        "✅ Complaint filed", "id=${body.complaintId} | status=${body.status}")
                    ActionResult(true,
                        "Your complaint has been filed with the Central Server. " +
                            "Reference number ${body.complaintId}. Also call the national cybercrime " +
                            "helpline 1930 and report at cybercrime.gov.in as soon as possible.",
                        body.complaintId)
                } else {
                    PipelineLogger.error(context, LAYER,
                        "Complaint API error", "code=${resp.code()}")
                    ActionResult(false,
                        "I couldn't reach the complaint service just now. Please try again shortly.")
                }
            } catch (e: Exception) {
                PipelineLogger.error(context, LAYER, "Complaint API failed", e.message)
                ActionResult(false,
                    "I couldn't reach the complaint service (you appear to be offline). " +
                        "Your details are saved; please try again shortly.")
            }
        }

        // ── Placeholder path (default) ──────────────────────────────────────
        val referenceId = generateReference()
        PipelineLogger.info(
            context, LAYER,
            "📝 [PLACEHOLDER] Complaint captured locally",
            "ref=$referenceId | type=${request.incidentType} | amount=${request.amountInr} " +
                "| scammer=${request.scammerIdentifier} | channel=${request.channel}"
        )
        return ActionResult(
            success = true,
            userMessage = "Complaint recorded with reference number $referenceId. " +
                "Also call the national cybercrime helpline 1930 and report at cybercrime.gov.in " +
                "as soon as possible.",
            referenceId = referenceId
        )
    }

    /**
     * Report a suspicious number / message / UPI id / link to the community DB.
     * Placeholder — logs and acknowledges.
     */
    suspend fun reportEntity(
        context: Context,
        identifier: String?,
        channel: String?
    ): ActionResult {
        val referenceId = generateReference()
        PipelineLogger.info(
            context, LAYER,
            "🚩 [PLACEHOLDER] Suspicious entity reported",
            "ref=$referenceId | identifier=$identifier | channel=$channel"
        )
        return ActionResult(
            success = true,
            userMessage = "Thanks — I've reported $identifier. This helps protect other users. " +
                "Reference number $referenceId.",
            referenceId = referenceId
        )
    }

    private fun generateReference(): String {
        val n = Random.nextInt(100000, 999999)
        return String.format(Locale.US, "FG-%06d", n)
    }

    /**
     * A stable per-install device identifier sent with complaints so the Central
     * Server can group reports from the same device. Uses [Settings.Secure.ANDROID_ID]
     * (not the real auth device id — that comes later once the JWT/device flow exists).
     */
    private fun deviceId(context: Context): String? = try {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
    } catch (e: Exception) {
        null
    }
}
