package com.dizibal.app.web

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.dizibal.app.adblock.AdBlocker
import java.io.ByteArrayInputStream

/**
 * WebViewClient that applies request filtering, blocks external redirects and routes
 * the internal dzbridge.invalid beacons to the activity without exposing a JS interface.
 */
class DiziWebViewClient(
    private val adBlocker: AdBlocker,
    private val listener: Listener
) : WebViewClient() {

    interface Listener {
        fun onPageStarted(url: String)
        fun onPageCommit(url: String)
        fun onPageFinished(url: String)
        fun onPageError(url: String, description: String)
        fun onExternalLink(url: String)
        fun onBridgeOpen(url: String)
        fun onRendererGone()
        fun isOffline(): Boolean
    }

    private val main = Handler(Looper.getMainLooper())

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url ?: return null
        val url = uri.toString()

        if (uri.host == BRIDGE_HOST) {
            if (uri.path == "/open") {
                val target = uri.getQueryParameter("u")
                if (!target.isNullOrBlank()) {
                    val safe = target
                    main.post { listener.onBridgeOpen(safe) }
                }
            }
            return emptyResponse()
        }

        return try {
            if (adBlocker.shouldBlock(url, request.isForMainFrame)) {
                blockedResponse()
            } else {
                null
            }
        } catch (_: Throwable) {
            // A filter failure must never break page loading.
            null
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url ?: return true
        val scheme = uri.scheme?.lowercase() ?: ""
        return when (scheme) {
            "http", "https" -> {
                val host = uri.host ?: ""
                if (AdBlocker.isSiteHost(host)) {
                    false
                } else {
                    listener.onExternalLink(uri.toString())
                    true
                }
            }
            "about", "data", "blob" -> false
            "javascript", "file", "content", "intent" -> true
            else -> {
                // tel:, mailto:, market:, custom app schemes: confirm before leaving the app.
                listener.onExternalLink(uri.toString())
                true
            }
        }
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        listener.onPageStarted(url)
    }

    override fun onPageCommitVisible(view: WebView, url: String) {
        listener.onPageCommit(url)
    }

    override fun onPageFinished(view: WebView, url: String) {
        listener.onPageFinished(url)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) {
            listener.onPageError(
                request.url?.toString() ?: "",
                error.description?.toString() ?: ""
            )
        }
    }

    @SuppressLint("NewApi")
    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse
    ) {
        if (request.isForMainFrame && errorResponse.statusCode >= 500) {
            listener.onPageError(
                request.url?.toString() ?: "",
                "HTTP ${errorResponse.statusCode}"
            )
        }
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        listener.onRendererGone()
        return true
    }

    private fun emptyResponse(): WebResourceResponse {
        val headers = mapOf(
            "Cache-Control" to "no-store",
            "Access-Control-Allow-Origin" to "*"
        )
        return WebResourceResponse("text/plain", "utf-8", 204, "No Content", headers, ByteArrayInputStream(ByteArray(0)))
    }

    private fun blockedResponse(): WebResourceResponse {
        val headers = mapOf(
            "Cache-Control" to "no-store",
            "Access-Control-Allow-Origin" to "*"
        )
        return WebResourceResponse("text/plain", "utf-8", 204, "Blocked", headers, ByteArrayInputStream(ByteArray(0)))
    }

    companion object {
        const val BRIDGE_HOST = "dzbridge.invalid"
    }
}
