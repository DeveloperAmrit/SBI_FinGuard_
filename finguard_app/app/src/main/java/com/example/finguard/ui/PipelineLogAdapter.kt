package com.example.finguard.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.data.local.entities.PipelineLogEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PipelineLogAdapter : ListAdapter<PipelineLogEntity, PipelineLogAdapter.LogViewHolder>(DIFF) {

    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LogViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pipeline_log, parent, false)
        return LogViewHolder(view)
    }

    override fun onBindViewHolder(holder: LogViewHolder, position: Int) {
        holder.bind(getItem(position), timeFormat)
    }

    inner class LogViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvLayer      = view.findViewById<TextView>(R.id.tvLayer)
        private val tvTimestamp  = view.findViewById<TextView>(R.id.tvTimestamp)
        private val levelDot     = view.findViewById<View>(R.id.levelDot)
        private val tvMessage    = view.findViewById<TextView>(R.id.tvMessage)
        private val metaContainer = view.findViewById<LinearLayout>(R.id.metaContainer)
        private val tvMeta       = view.findViewById<TextView>(R.id.tvMeta)

        fun bind(log: PipelineLogEntity, fmt: SimpleDateFormat) {
            // ── Layer badge ──────────────────────────────────────────────
            tvLayer.text = log.layer
            tvLayer.setTextColor(layerColor(log.layer))

            // ── Timestamp ────────────────────────────────────────────────
            tvTimestamp.text = fmt.format(Date(log.timestamp))

            // ── Level indicator dot ──────────────────────────────────────
            val dotColor = levelColor(log.level)
            itemView.findViewById<View>(R.id.levelDot)
                .background.mutate()
                .also { bg ->
                    // Tint the dot to match the log severity
                }
            levelDot.setBackgroundColor(dotColor)
            levelDot.background?.mutate()

            // Use the levelColor as the dot background tint
            levelDot.setBackgroundColor(Color.TRANSPARENT)
            levelDot.background = itemView.context.getDrawable(R.drawable.circle_green)
                ?.mutate()?.also {
                    it.setTint(dotColor)
                }

            // ── Message ──────────────────────────────────────────────────
            tvMessage.text = log.message
            tvMessage.setTextColor(messageColor(log.level))

            // ── Metadata block ───────────────────────────────────────────
            // Format multi-segment metadata onto separate lines if it contains " | "
            if (!log.metadata.isNullOrBlank()) {
                val formattedMeta = log.metadata
                    .split(" | ")
                    .joinToString("\n")
                tvMeta.text = formattedMeta
                metaContainer.visibility = View.VISIBLE
            } else {
                metaContainer.visibility = View.GONE
            }
        }

        /** Per-layer accent color — L5 and L6 now have distinct hues. */
        private fun layerColor(layer: String): Int = when (layer) {
            "CAPTURE"    -> Color.parseColor("#6200EA")  // purple
            "L2_FILTER"  -> Color.parseColor("#00897B")  // teal
            "L3_IDENTITY"-> Color.parseColor("#1976D2")  // blue
            "L4_URL"     -> Color.parseColor("#F57C00")  // orange
            "L5_POLICY"  -> Color.parseColor("#C2185B")  // pink
            "L6_AI"      -> Color.parseColor("#388E3C")  // green
            else         -> Color.parseColor("#546E7A")  // grey (SYSTEM)
        }

        /** Per-level dot tint + message text color. */
        private fun levelColor(level: String): Int = when (level) {
            "INFO"  -> Color.parseColor("#4CAF50")   // green
            "WARN"  -> Color.parseColor("#FF9800")   // amber
            "ERROR" -> Color.parseColor("#F44336")   // red
            else    -> Color.parseColor("#90A4AE")   // DEBUG — muted blue-grey
        }

        private fun messageColor(level: String): Int = when (level) {
            "WARN"  -> Color.parseColor("#E65100")
            "ERROR" -> Color.parseColor("#D32F2F")
            "DEBUG" -> Color.parseColor("#78909C")   // muted for debug noise
            else    -> Color.parseColor("#212121")   // almost black
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<PipelineLogEntity>() {
            override fun areItemsTheSame(a: PipelineLogEntity, b: PipelineLogEntity) = a.id == b.id
            override fun areContentsTheSame(a: PipelineLogEntity, b: PipelineLogEntity) = a == b
        }
    }
}
