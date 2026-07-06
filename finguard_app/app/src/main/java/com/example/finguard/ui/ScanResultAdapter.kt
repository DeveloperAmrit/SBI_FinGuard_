package com.example.finguard.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.engine.scan.AppRiskAnalyzer

/**
 * RecyclerView adapter for displaying device scan / app scan results.
 *
 * Each row shows:
 *   - Risk icon (emoji: ✅ / ⚠️ / 🚨)
 *   - App name
 *   - Primary reason or "No issues found"
 *   - Risk badge (SAFE / SUSPICIOUS / DANGEROUS)
 */
class ScanResultAdapter(
    private val items: List<AppRiskAnalyzer.AppScanResult>
) : RecyclerView.Adapter<ScanResultAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: android.widget.ImageView = view.findViewById(R.id.tvScanResultIcon)
        val tvName: TextView = view.findViewById(R.id.tvScanResultName)
        val tvDetail: TextView = view.findViewById(R.id.tvScanResultDetail)
        val tvBadge: TextView = view.findViewById(R.id.tvScanResultBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_scan_result, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]

        holder.tvName.text = item.appName

        when (item.riskLevel) {
            AppRiskAnalyzer.RiskLevel.SAFE -> {
                holder.ivIcon.setImageResource(R.drawable.ic_check_circle)
                holder.tvBadge.text = "SAFE"
                holder.tvBadge.setBackgroundResource(R.drawable.bg_chip_green)
                holder.tvDetail.text = "No issues found"
            }
            AppRiskAnalyzer.RiskLevel.SUSPICIOUS -> {
                holder.ivIcon.setImageResource(R.drawable.ic_warning_circle)
                holder.tvBadge.text = "WARN"
                holder.tvBadge.setBackgroundResource(R.drawable.bg_streak_badge)
                holder.tvDetail.text = item.reasons.firstOrNull() ?: "Suspicious indicators"
            }
            AppRiskAnalyzer.RiskLevel.DANGEROUS -> {
                holder.ivIcon.setImageResource(R.drawable.ic_error_circle)
                holder.tvBadge.text = "DANGER"
                holder.tvBadge.setBackgroundResource(R.drawable.bg_hygiene_red)
                holder.tvDetail.text = item.reasons.firstOrNull() ?: "Dangerous app detected"
            }
        }
    }

    override fun getItemCount(): Int = items.size
}
