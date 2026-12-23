package com.dizibal.app.web

import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView

/** WebChromeClient for HTML5 fullscreen video and popup blocking. */
class DiziWebChromeClient(private val listener: Listener) : WebChromeClient() {

    interface Listener {
        fun onShowFullscreen(view: View, callback: CustomViewCallback)
        fun onHideFullscreen()
    }

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
        listener.onShowFullscreen(view, callback)
    }

    override fun onHideCustomView() {
        listener.onHideFullscreen()
    }

    /** All window.open / target=_blank popups are blocked at the WebView level. */
    override fun onCreateWindow(
        view: WebView,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: android.os.Message
    ): Boolean = false

    override fun onPermissionRequest(request: PermissionRequest) {
        // The app never needs camera, microphone or other web permissions.
        request.deny()
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
        callback.invoke(origin, false, false)
    }
}
