package com.sandai.contact

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.util.Log
import android.view.View
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var errorPanel: LinearLayout
    private lateinit var errorMessage: TextView
    private lateinit var contactLauncher: ContactInsertLauncher
    private val trustedOrigins: Set<String> by lazy {
        BuildConfig.TRUSTED_ORIGINS
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    @Volatile
    private var currentPageUrl: String = ""

    @Volatile
    private var lastRequestedUrl: String = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        errorPanel = findViewById(R.id.errorPanel)
        errorMessage = findViewById(R.id.errorMessage)
        contactLauncher = ContactInsertLauncher(this)
        findViewById<Button>(R.id.retryButton).setOnClickListener {
            hideLoadError()
            webView.loadUrl(lastRequestedUrl.ifBlank { BuildConfig.START_URL })
        }

        val support = DeviceCapability.report(this)
        if (!support.contactsInsertAvailable) {
            Log.w(TAG, "Contacts INSERT is not available at launch: ${support.summary()}")
        }

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString SANDAIContactApp/1.0"
        }

        webView.webChromeClient = WebChromeClient()
        webView.setDownloadListener(blockVcardDownloads())
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                currentPageUrl = url.orEmpty()
                if (isVcardLocation(url)) {
                    view.stopLoading()
                    showToast(R.string.vcf_blocked)
                    if (view.canGoBack()) view.goBack()
                    return
                }
                hideLoadError()
                syncJavascriptBridge(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                currentPageUrl = url.orEmpty()
                syncJavascriptBridge(url)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (request.isForMainFrame) {
                    showLoadError(getString(R.string.page_load_failed))
                }
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError,
            ) {
                handler.cancel()
                showLoadError(getString(R.string.page_load_failed))
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val uri = request.url
                if (isVcardLocation(uri.toString()) || isVcardUri(uri)) {
                    showToast(R.string.vcf_blocked)
                    return true
                }

                val scheme = uri.scheme.orEmpty()
                if (scheme == "http" || scheme == "https") {
                    return if (isTrustedOrigin(originOf(uri.toString()))) {
                        false
                    } else {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                        true
                    }
                }
                if (scheme == "tel" || scheme == "mailto") {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    return true
                }
                return true
            }
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (errorPanel.visibility == View.VISIBLE && webView.canGoBack()) {
                        hideLoadError()
                        webView.goBack()
                        return
                    }
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        finish()
                    }
                }
            },
        )

        val startUrl = resolveStartUrl()
        lastRequestedUrl = startUrl
        currentPageUrl = startUrl
        syncJavascriptBridge(startUrl)
        webView.loadUrl(startUrl)
    }

    override fun onDestroy() {
        webView.removeJavascriptInterface(BRIDGE_NAME)
        webView.destroy()
        super.onDestroy()
    }

    private fun resolveStartUrl(): String {
        val extra = intent?.getStringExtra(EXTRA_START_URL)?.trim().orEmpty()
        if (BuildConfig.DEBUG && extra.isNotEmpty() && isTrustedOrigin(originOf(extra))) {
            return extra
        }
        return BuildConfig.START_URL
    }

    private fun syncJavascriptBridge(url: String?) {
        if (isTrustedOrigin(originOf(url))) {
            webView.addJavascriptInterface(ContactBridge(), BRIDGE_NAME)
            Log.i(TAG, "JavaScript bridge enabled for $url")
        } else {
            webView.removeJavascriptInterface(BRIDGE_NAME)
            Log.w(TAG, "JavaScript bridge disabled for untrusted URL $url")
        }
    }

    private inner class ContactBridge {
        @JavascriptInterface
        fun openAddContact(payloadJson: String): String {
            val pageUrl = currentPageUrl
            if (!isTrustedOrigin(originOf(pageUrl))) {
                Log.w(TAG, "Rejected bridge call from untrusted origin: $pageUrl")
                showToast(R.string.untrusted_page)
                return result(false, "untrusted_origin")
            }

            val payload = ContactPayload.parse(payloadJson)
            if (payload == null) {
                showToast(R.string.invalid_contact)
                return result(false, "invalid_payload")
            }

            if (!payload.hasUsableField()) {
                showToast(R.string.contact_missing)
                return result(false, "missing_fields")
            }

            val latch = CountDownLatch(1)
            var launched = false
            runOnUiThread {
                launched = launchContactsEditor(payload)
                latch.countDown()
            }
            val finished = latch.await(4, TimeUnit.SECONDS)
            return if (finished && launched) {
                result(true, null)
            } else {
                result(false, "contacts_unavailable")
            }
        }
    }

    private fun launchContactsEditor(payload: ContactPayload): Boolean {
        val result = contactLauncher.launch(payload)
        if (!result.launched) {
            val message = if (DeviceCapability.isHarmonyOsNextLikely()) {
                R.string.contacts_unavailable_harmony
            } else {
                R.string.contacts_unavailable
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
        return result.launched
    }

    private fun blockVcardDownloads(): DownloadListener {
        return DownloadListener { url, _, _, mimeType, _ ->
            if (isVcardLocation(url) || isVcardMime(mimeType) || isTrustedOrigin(originOf(url))) {
                showToast(R.string.vcf_blocked)
                return@DownloadListener
            }
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun isVcardLocation(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        return lower.contains("/vcard") ||
            lower.endsWith(".vcf") ||
            lower.contains(".vcf?") ||
            lower.startsWith("data:text/vcard") ||
            lower.startsWith("data:text/x-vcard")
    }

    private fun isVcardUri(uri: Uri): Boolean {
        val last = uri.lastPathSegment.orEmpty().lowercase()
        return last.endsWith(".vcf") || uri.path.orEmpty().lowercase().contains("/vcard")
    }

    private fun isVcardMime(mimeType: String?): Boolean {
        val mime = mimeType.orEmpty().lowercase()
        return mime.contains("vcard") || mime.contains("x-vcard")
    }

    private fun isTrustedOrigin(origin: String?): Boolean {
        return origin != null && trustedOrigins.contains(origin)
    }

    private fun originOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val port = uri.port
        val defaultPort = if (scheme == "https") 443 else 80
        return if (port == -1 || port == defaultPort) {
            "$scheme://$host"
        } else {
            "$scheme://$host:$port"
        }
    }

    private fun showLoadError(message: String) {
        runOnUiThread {
            errorMessage.text = message
            errorPanel.visibility = View.VISIBLE
        }
    }

    private fun hideLoadError() {
        runOnUiThread {
            errorPanel.visibility = View.GONE
        }
    }

    private fun showToast(messageRes: Int) {
        runOnUiThread {
            Toast.makeText(this, messageRes, Toast.LENGTH_LONG).show()
        }
    }

    private fun result(ok: Boolean, error: String?): String {
        val json = JSONObject().put("ok", ok)
        if (!error.isNullOrBlank()) json.put("error", error)
        return json.toString()
    }

    companion object {
        private const val TAG = "SandaiContact"
        const val BRIDGE_NAME = "AndroidContactBridge"
        const val EXTRA_START_URL = "start_url"
    }
}
