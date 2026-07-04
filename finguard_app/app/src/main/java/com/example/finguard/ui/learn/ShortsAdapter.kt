package com.example.finguard.ui.learn

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.data.repository.learn.ShortVideo

class ShortsAdapter : RecyclerView.Adapter<ShortsAdapter.ShortViewHolder>() {

    private val shortsList = mutableListOf<ShortVideo>()

    @SuppressLint("NotifyDataSetChanged")
    fun submitList(list: List<ShortVideo>) {
        shortsList.clear()
        shortsList.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShortViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_short_video, parent, false)
        return ShortViewHolder(view)
    }

    override fun onBindViewHolder(holder: ShortViewHolder, position: Int) {
        holder.bind(shortsList[position])
    }

    override fun getItemCount(): Int = shortsList.size

    inner class ShortViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvTitle: TextView = itemView.findViewById(R.id.tvVideoTitle)
        private val webView: WebView = itemView.findViewById(R.id.webView)

        @SuppressLint("SetJavaScriptEnabled")
        fun bind(video: ShortVideo) {
            tvTitle.text = video.title

            // Configure WebView for YouTube embed
            webView.settings.javaScriptEnabled = true
            webView.webChromeClient = WebChromeClient()
            webView.webViewClient = WebViewClient() // To open within the app

            val embedHtml = """
                <html>
                    <body style="margin:0;padding:0;">
                        <iframe width="100%" height="100%" src="https://www.youtube.com/embed/${video.youtubeVideoId}?rel=0" frameborder="0" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture" allowfullscreen></iframe>
                    </body>
                </html>
            """.trimIndent()
            
            webView.loadData(embedHtml, "text/html", "utf-8")
        }
    }
}
