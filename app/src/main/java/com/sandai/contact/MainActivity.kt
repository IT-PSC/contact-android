package com.sandai.contact

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private val trustedOrigins: Set<String> by lazy {
        BuildConfig.TRUSTED_ORIGINS
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    @Volatile
    private var currentPageUrl: String = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString SANDAIContactApp/1.0"
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                currentPageUrl = url.orEmpty()
                syncJavascriptBridge(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                currentPageUrl = url.orEmpty()
                syncJavascriptBridge(url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val uri = request.url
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
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        finish()
                    }
                }
            },
        )

        val startUrl = resolveStartUrl()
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
            if (!isTrustedOrigin(originOf(currentPageUrl))) {
                Log.w(TAG, "Rejected bridge call from untrusted origin: $currentPageUrl")
                showToast(R.string.untrusted_page)
                return result(false, "untrusted_origin")
            }

            val payload = parsePayload(payloadJson)
                ?: return result(false, "invalid_payload")

            if (!payload.hasUsableField()) {
                showToast(R.string.contact_missing)
                return result(false, "missing_fields")
            }

            val intent = buildInsertIntent(payload)
            if (!canHandleInsert(intent)) {
                Log.w(TAG, "No Contacts activity can handle ACTION_INSERT")
                showToast(R.string.contacts_unavailable)
                return result(false, "contacts_unavailable")
            }

            runOnUiThread {
                try {
                    startActivity(intent)
                    Log.i(TAG, "Launched native Contacts ACTION_INSERT")
                } catch (error: ActivityNotFoundException) {
                    Log.e(TAG, "Contacts ACTION_INSERT failed", error)
                    Toast.makeText(
                        this@MainActivity,
                        R.string.contacts_unavailable,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            return result(true, null)
        }
    }

    private fun parsePayload(payloadJson: String): ContactPayload? {
        return try {
            val json = JSONObject(payloadJson)
            val phones = mutableListOf<String>()
            val phoneArray = json.optJSONArray("phones") ?: JSONArray()
            for (index in 0 until phoneArray.length()) {
                val phone = phoneArray.optString(index).trim()
                if (phone.isNotEmpty()) phones.add(phone)
            }
            ContactPayload(
                name = json.optString("name").trim(),
                phones = phones,
                email = json.optString("email").trim(),
                company = json.optString("company").trim(),
                title = json.optString("title").trim(),
                notes = json.optString("notes").trim(),
            )
        } catch (error: Exception) {
            Log.e(TAG, "Invalid contact payload", error)
            null
        }
    }

    private fun buildInsertIntent(payload: ContactPayload): Intent {
        return Intent(Intent.ACTION_INSERT).apply {
            type = ContactsContract.Contacts.CONTENT_TYPE
            putExtraIfPresent(ContactsContract.Intents.Insert.NAME, payload.name)
            putExtraIfPresent(ContactsContract.Intents.Insert.PHONE, payload.phones.getOrNull(0))
            putExtraIfPresent(
                ContactsContract.Intents.Insert.SECONDARY_PHONE,
                payload.phones.getOrNull(1),
            )
            putExtraIfPresent(
                ContactsContract.Intents.Insert.TERTIARY_PHONE,
                payload.phones.getOrNull(2),
            )
            putExtraIfPresent(ContactsContract.Intents.Insert.EMAIL, payload.email)
            putExtraIfPresent(ContactsContract.Intents.Insert.COMPANY, payload.company)
            putExtraIfPresent(ContactsContract.Intents.Insert.JOB_TITLE, payload.title)
            putExtraIfPresent(ContactsContract.Intents.Insert.NOTES, payload.notes)
        }
    }

    private fun Intent.putExtraIfPresent(key: String, value: String?) {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isNotEmpty()) {
            putExtra(key, trimmed)
        }
    }

    private fun canHandleInsert(intent: Intent): Boolean {
        return intent.resolveActivity(packageManager) != null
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

    private data class ContactPayload(
        val name: String,
        val phones: List<String>,
        val email: String,
        val company: String,
        val title: String,
        val notes: String,
    ) {
        fun hasUsableField(): Boolean {
            return name.isNotEmpty() ||
                phones.isNotEmpty() ||
                email.isNotEmpty() ||
                company.isNotEmpty()
        }
    }

    companion object {
        private const val TAG = "SandaiContact"
        const val BRIDGE_NAME = "AndroidContactBridge"
        const val EXTRA_START_URL = "start_url"
    }
}
