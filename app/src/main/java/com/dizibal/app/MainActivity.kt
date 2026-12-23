package com.dizibal.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dizibal.app.adblock.AdBlocker
import com.dizibal.app.util.UpdateChecker
import com.dizibal.app.web.DiziWebChromeClient
import com.dizibal.app.web.DiziWebViewClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), DiziWebViewClient.Listener, DiziWebChromeClient.Listener {

    private lateinit var prefs: com.dizibal.app.util.Prefs
    private lateinit var adBlocker: AdBlocker
    private lateinit var filters: com.dizibal.app.adblock.FilterRepository

    private lateinit var root: FrameLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var progress: ProgressBar
    private lateinit var errorView: LinearLayout
    private lateinit var errorMessage: TextView
    private lateinit var webView: WebView

    private lateinit var adsJs: String

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var menuDialog: AlertDialog? = null
    private var externalDialog: AlertDialog? = null
    private var updatingFilters = false

    private var currentUrl: String = ""
    private var failedUrl: String = ""
    private val visitedUrls = ArrayList<String>()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            mainHandler.post {
                if (!isFinishing && isDestroyed) return@post
                if (errorView.visibility == View.VISIBLE) retryLoad()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DiziBalApp
        prefs = app.prefs
        adBlocker = app.adBlocker
        filters = app.filters

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Keep the status bar hidden from launch, including when the keyboard opens.
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        setContentView(R.layout.activity_main)

        root = findViewById(R.id.root)
        webContainer = findViewById(R.id.webContainer)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        progress = findViewById(R.id.progress)
        errorView = findViewById(R.id.errorView)
        errorMessage = findViewById(R.id.errorMessage)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            if (customView == null) {
                v.setPadding(0, 0, 0, ime.bottom)
            } else {
                v.setPadding(0, 0, 0, 0)
            }
            // The IME can make some devices show the status bar again. Hide it right away.
            if (customView == null && insets.isVisible(WindowInsetsCompat.Type.systemBars())) {
                v.post { applyImmersiveMode() }
            }
            insets
        }

        // Script is usually already preloaded by DiziBalApp; fall back to a direct read.
        adsJs = app.adsJs.ifEmpty { readAsset("js/ads.js") }

        // Create and start loading the WebView as early as possible.
        webView = createWebView()
        webContainer.addView(webView)
        val startUrl = if (savedInstanceState != null) {
            prefs.lastUrl?.takeIf { isSiteUrl(it) } ?: BuildConfig.HOME_URL
        } else {
            BuildConfig.HOME_URL
        }
        webView.loadUrl(startUrl)

        findViewById<View>(R.id.btnRetry).setOnClickListener { retryLoad() }
        applyImmersiveMode()

        // Network callback and update check are not on the critical start path.
        mainHandler.post {
            try {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.registerDefaultNetworkCallback(networkCallback)
            } catch (_: Throwable) {
                // Network callbacks are an enhancement only; retry button still works.
            }
            checkForUpdate()
        }
    }

    private fun createWebView(): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.setBackgroundColor(Color.parseColor("#0A0A0F"))
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        configureWebView(wv)
        return wv
    }

    @Suppress("SetJavaScriptEnabled")
    private fun configureWebView(wv: WebView) {
        val settings = wv.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = false
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.textZoom = 100
        // Faster first paint: skip unused form storage and geolocation lookups.
        settings.setSaveFormData(false)
        settings.setGeolocationEnabled(false)
        settings.defaultTextEncodingName = "UTF-8"
        wv.isFocusableInTouchMode = true
        settings.userAgentString = settings.userAgentString.replace("; wv", "")
        if (Build.VERSION.SDK_INT >= 26) {
            settings.safeBrowsingEnabled = true
            // Pre-raster offscreen tiles for smoother scrolling.
            settings.offscreenPreRaster = true
        }

        wv.isFocusable = true
        wv.isFocusableInTouchMode = true

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(wv, false)
        }

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        wv.webViewClient = DiziWebViewClient(adBlocker, this)
        wv.webChromeClient = DiziWebChromeClient(this)
    }

    private fun readAsset(path: String): String = try {
        assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Throwable) {
        ""
    }

    private fun isSiteUrl(url: String): Boolean {
        return try {
            val uri = Uri.parse(url)
            uri.scheme?.lowercase() in setOf("http", "https") &&
                AdBlocker.isSiteHost(uri.host ?: "")
        } catch (_: Throwable) {
            false
        }
    }

    private fun js(script: String) {
        if (!::webView.isInitialized) return
        try {
            webView.evaluateJavascript("(function(){try{$script}catch(e){}})();", null)
        } catch (_: Throwable) {
            // Page may be gone; ignore.
        }
    }

    private fun injectScripts() {
        if (adsJs.isEmpty()) return
        val enabled = if (adBlocker.enabled) "true" else "false"
        val sb = StringBuilder(adsJs.length + 96)
        sb.append(adsJs)
        sb.append("\n;try{window.__dzSetAdBlock(").append(enabled).append(");}catch(e){}")
        try {
            webView.evaluateJavascript(sb.toString(), null)
        } catch (_: Throwable) {
            // Ignore: page may have navigated.
        }
    }

    // ---------- Navigation / page flow ----------

    private fun loadHome() {
        hideError()
        webView.loadUrl(BuildConfig.HOME_URL)
    }

    private fun loadSiteUrl(url: String) {
        hideError()
        webView.loadUrl(url)
    }

    private fun hideError() {
        errorView.visibility = View.GONE
    }

    private fun retryLoad() {
        hideError()
        val target = failedUrl.ifBlank { currentUrl }
        if (target.isNotBlank() && isSiteUrl(target)) {
            webView.loadUrl(target)
        } else if (isSiteUrl(currentUrl)) {
            webView.reload()
        } else {
            webView.loadUrl(BuildConfig.HOME_URL)
        }
    }

    override fun onPageStarted(url: String) {
        currentUrl = url
        hideError()
        if (progress.visibility != View.VISIBLE && customView == null) {
            progress.visibility = View.VISIBLE
            progress.progress = 0
        }
        if (isSiteUrl(url)) {
            prefs.lastUrl = url
        }
    }

    override fun onPageCommit(url: String) {
        recordVisited(url)
        // Inject as soon as the document exists so the top bar and ad banner never flash or shift layout.
        if (url == currentUrl) injectScripts()
    }

    private fun pushVisited(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        if (visitedUrls.lastOrNull() == url) return
        val existing = visitedUrls.lastIndexOf(url)
        if (existing >= 0) {
            while (visitedUrls.size > existing + 1) visitedUrls.removeAt(visitedUrls.size - 1)
        } else {
            visitedUrls.add(url)
            if (visitedUrls.size > 100) visitedUrls.removeAt(0)
        }
    }

    private fun recordVisited(url: String) = pushVisited(url)

    override fun onPageFinished(url: String) {
        currentUrl = url
        progress.visibility = View.GONE
        if (isSiteUrl(url)) prefs.lastUrl = url
        recordVisited(url)
        injectScripts()
    }

    override fun onPageError(url: String, description: String) {
        failedUrl = url.ifBlank { currentUrl }
        progress.visibility = View.GONE
        val offline = isOffline()
        errorMessage.text = getString(if (offline) R.string.error_offline else R.string.error_generic)
        errorView.visibility = View.VISIBLE
    }

    override fun isOffline(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return true
            val caps = cm.getNetworkCapabilities(network) ?: return true
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }

    override fun onExternalLink(url: String) {
        showExternalConfirm(url)
    }

    private fun showExternalConfirm(url: String) {
        if (externalDialog?.isShowing == true) return
        if (!isOpenableScheme(url)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
            return
        }
        val host = try {
            Uri.parse(url).host ?: url
        } catch (_: Throwable) {
            url
        }
        externalDialog = AlertDialog.Builder(this)
            .setTitle(R.string.open_external_title)
            .setMessage(getString(R.string.open_external_message, host))
            .setPositiveButton(R.string.open) { _, _ -> openExternally(url) }
            .setNegativeButton(R.string.cancel, null)
            .create()
            .also { it.show() }
    }

    private fun isOpenableScheme(url: String): Boolean {
        val scheme = try {
            Uri.parse(url).scheme?.lowercase() ?: ""
        } catch (_: Throwable) {
            ""
        }
        return scheme in setOf("http", "https", "mailto", "tel", "market")
    }

    private fun openExternally(url: String) {
        if (!isOpenableScheme(url)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Throwable) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onBridgeOpen(url: String) {
        if (isSiteUrl(url)) {
            loadSiteUrl(url)
        } else {
            showExternalConfirm(url)
        }
    }

    override fun onRendererGone() {
        mainHandler.post {
            val parent = webContainer
            val target = currentUrl.ifBlank { BuildConfig.HOME_URL }
            try {
                parent.removeAllViews()
                webView.destroy()
            } catch (_: Throwable) {
            }
            webView = createWebView()
            parent.addView(webView)
            if (isSiteUrl(target) || target.startsWith("http")) {
                webView.loadUrl(target)
            } else {
                webView.loadUrl(BuildConfig.HOME_URL)
            }
            Toast.makeText(this, R.string.error_title, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Progress / fullscreen ----------

    override fun onProgressChanged(progressValue: Int) {
        if (customView != null) return
        if (progressValue >= 100) {
            progress.progress = 100
            progress.visibility = View.GONE
        } else {
            progress.visibility = View.VISIBLE
            progress.progress = progressValue
        }
    }

    override fun onShowFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            callback.onCustomViewHidden()
            return
        }
        customView = view
        customViewCallback = callback
        fullscreenContainer.removeAllViews()
        fullscreenContainer.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        fullscreenContainer.visibility = View.VISIBLE
        progress.visibility = View.GONE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root.setPadding(0, 0, 0, 0)
        applyImmersiveMode()
    }

    override fun onHideFullscreen() {
        val view = customView ?: return
        try {
            fullscreenContainer.removeView(view)
        } catch (_: Throwable) {
        }
        fullscreenContainer.visibility = View.GONE
        customView = null
        val callback = customViewCallback
        customViewCallback = null
        try {
            callback?.onCustomViewHidden()
        } catch (_: Throwable) {
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()
        ViewCompat.requestApplyInsets(root)
    }

    private fun applyImmersiveMode() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    // ---------- Back / keys ----------

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!handleBack()) super.onBackPressed()
    }

    /** Returns true when the back action was consumed inside the app. */
    private fun handleBack(): Boolean {
        if (customView != null) {
            onHideFullscreen()
            return true
        }
        if (menuDialog?.isShowing == true) {
            menuDialog?.dismiss()
            return true
        }
        if (externalDialog?.isShowing == true) {
            externalDialog?.dismiss()
            return true
        }
        if (this::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
            return true
        }
        // Fallback history: WebView history can be empty for some pages/redirects.
        if (visitedUrls.size >= 2) {
            visitedUrls.removeAt(visitedUrls.size - 1)
            val previous = visitedUrls.last()
            loadSiteUrl(previous)
            return true
        }
        return false
    }

    // ---------- Menu ----------

    private fun showMenu() {
        if (menuDialog?.isShowing == true) return
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        labels.add(getString(R.string.home)); actions.add { loadHome() }
        labels.add(getString(R.string.refresh)); actions.add { webView.reload() }
        if (this::webView.isInitialized && webView.canGoBack()) {
            labels.add(getString(R.string.back)); actions.add { webView.goBack() }
        }
        val adState = getString(if (adBlocker.enabled) R.string.adblock_on else R.string.adblock_off)
        labels.add(getString(R.string.adblock_title) + ": " + adState)
        actions.add { toggleAdBlock() }

        labels.add(getString(R.string.update_filters)); actions.add { updateFilters() }
        labels.add(getString(R.string.clear_cache)); actions.add { clearCache() }

        val saved = prefs.lastUrl
        if (!saved.isNullOrBlank() && saved != currentUrl && isSiteUrl(saved)) {
            labels.add(getString(R.string.last_page)); actions.add { loadSiteUrl(saved) }
        }
        labels.add(getString(R.string.about)); actions.add { showAbout() }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.menu)
            .setItems(labels.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton(R.string.close, null)
            .create()
        menuDialog = dialog
        dialog.show()
    }

    private fun toggleAdBlock() {
        val on = !adBlocker.enabled
        adBlocker.enabled = on
        prefs.adBlockEnabled = on
        val flag = if (on) "true" else "false"
        js("window.__dzSetAdBlock && window.__dzSetAdBlock($flag)")
        Toast.makeText(
            this,
            if (on) R.string.adblock_enabled_toast else R.string.adblock_disabled_toast,
            Toast.LENGTH_SHORT
        ).show()
        // Reload so already-blocked subresources are requested again when blocking is off.
        mainHandler.postDelayed({ if (!isFinishing) webView.reload() }, 250)
    }

    private fun updateFilters() {
        if (updatingFilters) return
        updatingFilters = true
        Toast.makeText(this, R.string.filters_updating, Toast.LENGTH_SHORT).show()
        scope.launch {
            val ok = filters.update(adBlocker)
            updatingFilters = false
            Toast.makeText(
                this@MainActivity,
                if (ok) R.string.filters_updated else R.string.filters_update_failed,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun clearCache() {
        try {
            webView.clearCache(true)
            // Keep cookies (login state) and only clear the HTTP cache.
            Toast.makeText(this, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(this, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAbout() {
        val lastUpdate = filters.lastUpdateMillis()
        val updateText = if (lastUpdate > 0) {
            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(lastUpdate))
        } else {
            "-"
        }
        val text = getString(
            R.string.about_text,
            BuildConfig.VERSION_NAME,
            adBlocker.blockedCount.get()
        ) + "\n\nFiltre kuralı: " + adBlocker.ruleCount() + "\nSon filtre güncellemesi: " + updateText
        AlertDialog.Builder(this)
            .setTitle(R.string.about)
            .setMessage(text)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun checkForUpdate() {
        if (BuildConfig.UPDATE_URL.isBlank()) return
        scope.launch {
            val info = UpdateChecker.check() ?: return@launch
            if (prefs.lastUpdatePromptVersion >= info.versionCode) return@launch
            prefs.lastUpdatePromptVersion = info.versionCode
            if (isFinishing) return@launch
            AlertDialog.Builder(this@MainActivity)
                .setTitle(getString(R.string.update_title))
                .setMessage(getString(R.string.update_message, info.versionName))
                .setPositiveButton(R.string.open) { _, _ -> openExternally(info.url) }
                .setNegativeButton(R.string.close, null)
                .show()
        }
    }

    // ---------- Lifecycle ----------

    override fun onStart() {
        super.onStart()
        if (this::webView.isInitialized) webView.onResume()
    }

    override fun onStop() {
        if (this::webView.isInitialized) webView.onPause()
        super.onStop()
    }

    override fun onDestroy() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(networkCallback)
        } catch (_: Throwable) {
        }
        scope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        try {
            webContainer.removeAllViews()
            webView.stopLoading()
            webView.destroy()
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }
}
