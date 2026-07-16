package com.example.finguard.ui.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.finguard.R
import com.example.finguard.util.PipelineLogger

/**
 * Hardened, sandboxed in-app browser — the "Virtual Background Browser".
 *
 * Used to open links that are unknown or that the user chose to open despite a
 * malicious warning. It renders pages in the strictest WebView configuration we
 * can while still showing content, so a hostile page can do as little as possible.
 *
 * ## Hardening applied (defense in depth)
 *  - **No JavaScript** → no remote script execution (the headline requirement).
 *  - **No downloads** → [android.webkit.DownloadListener] blocks every download.
 *  - **No file/content access** → can't read local files/content providers.
 *  - **No cookies / DOM storage / cache** → nothing persists; no session theft.
 *  - **Scheme allowlist** → only http/https navigate; intent://, tel:, mailto:,
 *    market://, javascript:, data: (top-level) etc. are blocked so a page can't
 *    launch other apps or run script URLs.
 *  - **No popups / new windows**, **no uploads**, **no geolocation**, **camera/mic
 *    permission requests denied**.
 *  - **SSL errors are fatal** (never proceed) and **mixed content blocked**.
 *  - **WebView Safe Browsing** enabled (API 26+) as an extra Google layer.
 *  - **Autofill off** so credentials aren't offered to a suspicious page.
 *  - Everything (cache/history/cookies) is **wiped on exit**.
 *
 * Launch via [start].
 */
class SafeBrowserActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvUrl: TextView

    companion object {
        private const val LAYER = "SAFE_BROWSER"
        const val EXTRA_URL = "extra_url"

        fun start(context: android.content.Context, url: String) {
            context.startActivity(
                android.content.Intent(context, SafeBrowserActivity::class.java)
                    .putExtra(EXTRA_URL, url)
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_safe_browser)

        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        tvUrl = findViewById(R.id.tvUrl)
        findViewById<ImageButton>(R.id.btnClose).setOnClickListener { finish() }

        val url = intent.getStringExtra(EXTRA_URL)
        if (url.isNullOrBlank()) { finish(); return }
        tvUrl.text = url

        hardenWebView()
        PipelineLogger.info(applicationContext, LAYER, "Opening in Safe Browser", "url=$url")
        webView.loadUrl(url)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun hardenWebView() {
        // Disable autofill so credentials are never offered to a suspicious page.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }

        webView.settings.apply {
            javaScriptEnabled = false                 // no remote script execution
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)          // no popups
            domStorageEnabled = false
            databaseEnabled = false
            @Suppress("DEPRECATION") saveFormData = false
            @Suppress("DEPRECATION") savePassword = false
            allowFileAccess = false                   // no local file reads
            allowContentAccess = false
            @Suppress("DEPRECATION") allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION") allowUniversalAccessFromFileURLs = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = true   // no autoplay
            setGeolocationEnabled(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true            // Google WebView Safe Browsing
            }
        }

        // No cookies at all → no session/tracking persistence.
        CookieManager.getInstance().apply {
            setAcceptCookie(false)
            setAcceptThirdPartyCookies(webView, false)
            removeAllCookies(null)
        }

        // Block ALL downloads.
        webView.setDownloadListener { downloadUrl, _, _, _, _ ->
            PipelineLogger.warn(applicationContext, LAYER, "Blocked download", "url=$downloadUrl")
            toast("Downloads are disabled in the Safe Browser.")
        }

        webView.webViewClient = object : WebViewClient() {
            // Only allow http/https to navigate; block every other scheme so a page
            // can't launch apps (intent://, market://, tel:) or run script/data URLs.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                return if (scheme == "http" || scheme == "https") {
                    tvUrl.text = request.url.toString()
                    false   // let the WebView load it (stays in-sandbox)
                } else {
                    PipelineLogger.warn(applicationContext, LAYER,
                        "Blocked non-web scheme", "url=${request.url}")
                    toast("Blocked for your safety: ${request.url.scheme} links can't open here.")
                    true    // block
                }
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
                tvUrl.text = url
            }

            override fun onPageFinished(view: WebView, url: String) {
                progressBar.visibility = View.GONE
            }

            // Never bypass certificate errors on an already-suspicious link.
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                toast("This site has an invalid security certificate. Blocked.")
                PipelineLogger.error(applicationContext, LAYER, "SSL error — blocked", "err=$error")
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progressBar.progress = newProgress
            }

            // Deny any runtime permission a page asks for (camera, mic, etc.).
            override fun onPermissionRequest(request: PermissionRequest) {
                request.deny()
            }

            // Block file uploads entirely.
            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: android.webkit.ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                filePathCallback.onReceiveValue(null)
                toast("File uploads are disabled in the Safe Browser.")
                return true
            }

            // Refuse geolocation prompts.
            override fun onGeolocationPermissionsShowPrompt(
                origin: String, callback: android.webkit.GeolocationPermissions.Callback
            ) {
                callback.invoke(origin, false, false)
            }
        }
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        // Wipe everything this session touched.
        try {
            webView.stopLoading()
            webView.clearHistory()
            webView.clearCache(true)
            webView.clearFormData()
            CookieManager.getInstance().removeAllCookies(null)
            webView.loadUrl("about:blank")
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.destroy()
        } catch (_: Exception) { }
        super.onDestroy()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
