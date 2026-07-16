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
import com.example.finguard.data.local.entities.UheLogEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Adapter for the UHE (User Health Engine) monitor. Renders each
 * [UheLogEntity] using the shared `item_pipeline_log` row layout, colour-coding
 * the stage badge and the severity dot.
 */
class UheLogAdapter : ListAdapter<UheLogEntity, UheLogAdapter.LogViewHolder>(DIFF) {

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
        private val tvLayer       = view.findViewById<TextView>(R.id.tvLayer)
        private val tvTimestamp   = view.findViewById<TextView>(R.id.tvTimestamp)
        private val levelDot      = view.findViewById<View>(R.id.levelDot)
        private val tvMessage     = view.findViewById<TextView>(R.id.tvMessage)
        private val metaContainer = view.findViewById<LinearLayout>(R.id.metaContainer)
        private val tvMeta        = view.findViewById<TextView>(R.id.tvMeta)

        fun bind(log: UheLogEntity, fmt: SimpleDateFormat) {
            tvLayer.text = log.stage
            tvLayer.setTextColor(stageColor(log.stage))

            tvTimestamp.text = fmt.format(Date(log.timestamp))

            levelDot.background = itemView.context.getDrawable(R.drawable.circle_green)
                ?.mutate()?.also { it.setTint(levelColor(log.level)) }

            tvMessage.text = log.message
            tvMessage.setTextColor(messageColor(log.level))

            if (!log.metadata.isNullOrBlank()) {
                tvMeta.text = log.metadata.split(" | ").joinToString("\n")
                metaContainer.visibility = View.VISIBLE
            } else {
                metaContainer.visibility = View.GONE
            }
        }

        /** Per-stage accent color. */
        private fun stageColor(stage: String): Int = when (stage) {
            "CAPTURE"      -> Color.parseColor("#6200EA")  // purple — input
            "L3_ENTITY"    -> Color.parseColor("#1976D2")  // blue — entity
            "L3_SITUATION" -> Color.parseColor("#00897B")  // teal — intent/emotion/fusion
            "L4_POLICY"    -> Color.parseColor("#C2185B")  // pink — scoring
            else           -> Color.parseColor("#546E7A")  // grey — SYSTEM
        }

        /** Severity dot tint (Layer-4 uses this to signal LOW/MED/HIGH). */
        private fun levelColor(level: String): Int = when (level) {
            "INFO"  -> Color.parseColor("#4CAF50")   // green
            "WARN"  -> Color.parseColor("#FF9800")   // amber — MEDIUM vulnerability
            "ERROR" -> Color.parseColor("#F44336")   // red — HIGH vulnerability
            else    -> Color.parseColor("#90A4AE")   // DEBUG
        }

        private fun messageColor(level: String): Int = when (level) {
            "WARN"  -> Color.parseColor("#E65100")
            "ERROR" -> Color.parseColor("#D32F2F")
            "DEBUG" -> Color.parseColor("#78909C")
            else    -> Color.parseColor("#212121")
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<UheLogEntity>() {
            override fun areItemsTheSame(a: UheLogEntity, b: UheLogEntity) = a.id == b.id
            override fun areContentsTheSame(a: UheLogEntity, b: UheLogEntity) = a == b
        }
    }
}
