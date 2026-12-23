package com.dizibal.app.util

import com.dizibal.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional in-app update notice.
 *
 * Disabled while BuildConfig.UPDATE_URL is empty. Set a JSON endpoint with
 * {"versionCode": 2, "versionName": "1.0.1", "url": "https://..."} in app/build.gradle.kts
 * to enable it. Failure is silent and never blocks app start.
 */
object UpdateChecker {

    data class Info(val versionCode: Int, val versionName: String, val url: String)

    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        val endpoint = BuildConfig.UPDATE_URL
        if (endpoint.isBlank()) return@withContext null
        try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "DiziBal/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext null
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(text)
                val code = json.optInt("versionCode", 0)
                if (code <= BuildConfig.VERSION_CODE) return@withContext null
                val name = json.optString("versionName", "")
                val url = json.optString("url", "")
                if (url.isBlank()) return@withContext null
                Info(code, name, url)
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            null
        }
    }
}
