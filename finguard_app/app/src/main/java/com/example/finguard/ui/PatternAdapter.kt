package com.example.finguard.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.accessibility.AccessibilityColors
import com.example.finguard.accessibility.SemanticSymbols
import com.example.finguard.data.local.entities.PatternEntity
import org.json.JSONArray

class PatternAdapter(
    private val onItemClick: (PatternEntity) -> Unit
) : ListAdapter<PatternEntity, PatternAdapter.PatternViewHolder>(PatternDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PatternViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pattern_card, parent, false)
        return PatternViewHolder(view, onItemClick)
    }

    override fun onBindViewHolder(holder: PatternViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class PatternViewHolder(
        itemView: View,
        private val onItemClick: (PatternEntity) -> Unit
    ) : RecyclerView.ViewHolder(itemView) {

        private val tvPatternType: TextView = itemView.findViewById(R.id.tvPatternType)
        private val tvSeverityBadge: TextView = itemView.findViewById(R.id.tvSeverityBadge)
        private val tvStatus: TextView = itemView.findViewById(R.id.tvStatus)
        private val pbConfidence: ProgressBar = itemView.findViewById(R.id.pbConfidence)
        private val tvConfidenceText: TextView = itemView.findViewById(R.id.tvConfidenceText)
        private val tvTimeSpan: TextView = itemView.findViewById(R.id.tvTimeSpan)
        private val tvSenderCount: TextView = itemView.findViewById(R.id.tvSenderCount)

        fun bind(pattern: PatternEntity) {
            itemView.setOnClickListener { onItemClick(pattern) }

            tvPatternType.text = pattern.patternType.replace("_", " ")
            tvSeverityBadge.text = "${SemanticSymbols.forSeverity(pattern.severity)} ${pattern.severity}"
            tvStatus.text = "Status: ${pattern.status}"
            
            val confPercent = (pattern.confidence * 100).toInt()
            pbConfidence.progress = confPercent
            tvConfidenceText.text = "$confPercent%"

            // Time span
            val durationMs = pattern.timeWindowEndMs - pattern.timeWindowStartMs
            val durationMins = durationMs / (1000 * 60)
            if (durationMins < 60) {
                tvTimeSpan.text = "Time span: $durationMins mins"
            } else {
                tvTimeSpan.text = "Time span: ${durationMins / 60} hrs"
            }

            // Sender count
            try {
                val sendersArray = JSONArray(pattern.involvedSenderIds)
                tvSenderCount.text = "Involved senders: ${sendersArray.length()}"
            } catch (e: Exception) {
                tvSenderCount.text = "Involved senders: Unknown"
            }

            // Severity color (colour-blind aware — see AccessibilityColors)
            val severityColor = when (pattern.severity) {
                "CRITICAL", "HIGH" -> AccessibilityColors.danger(itemView.context)
                "MEDIUM" -> AccessibilityColors.warning(itemView.context)
                else -> AccessibilityColors.safe(itemView.context)
            }
            tvSeverityBadge.setTextColor(itemView.context.getColor(R.color.text_primary))
            tvSeverityBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(severityColor)
        }
    }

    class PatternDiffCallback : DiffUtil.ItemCallback<PatternEntity>() {
        override fun areItemsTheSame(oldItem: PatternEntity, newItem: PatternEntity): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: PatternEntity, newItem: PatternEntity): Boolean {
            return oldItem == newItem
        }
    }
}
