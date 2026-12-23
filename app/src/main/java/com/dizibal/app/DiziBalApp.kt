package com.dizibal.app

import android.app.Application
import com.dizibal.app.adblock.AdBlocker
import com.dizibal.app.adblock.FilterRepository
import com.dizibal.app.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.InetAddress

class DiziBalApp : Application() {

    lateinit var prefs: Prefs
        private set
    lateinit var adBlocker: AdBlocker
        private set
    lateinit var filters: FilterRepository
        private set

    /** Injected page script, preloaded off the main thread so the WebView can use it sooner. */
    @Volatile
    var adsJs: String = ""
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        adBlocker = AdBlocker().apply { enabled = prefs.adBlockEnabled }
        filters = FilterRepository(this)
        // Load the small bundled seed synchronously so blocking works from the first request.
        filters.loadSeed(adBlocker)
        // Preload the script and parse downloaded filter lists off the main thread.
        appScope.launch {
            if (adsJs.isEmpty()) adsJs = readAsset("js/ads.js")
        }
        // Warm the DNS cache before the WebView asks for the first request.
        appScope.launch {
            try {
                InetAddress.getAllByName("dizibal.org")
            } catch (_: Throwable) {
                // Offline or DNS failure: the normal error screen handles it.
            }
        }
        appScope.launch { filters.loadAll(adBlocker) }
    }

    private fun readAsset(path: String): String = try {
        assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Throwable) {
        ""
    }

    /** Re-reads downloaded filter files without doing network work. */
    fun reloadFiltersAsync() {
        appScope.launch { filters.loadAll(adBlocker) }
    }
}
