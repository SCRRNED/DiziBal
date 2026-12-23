package com.dizibal.app.util

import android.content.Context

/** Small SharedPreferences wrapper for user settings and the last visited page. */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("dizibal", Context.MODE_PRIVATE)

    var adBlockEnabled: Boolean
        get() = sp.getBoolean(KEY_ADBLOCK, true)
        set(value) = sp.edit().putBoolean(KEY_ADBLOCK, value).apply()

    var lastUrl: String?
        get() = sp.getString(KEY_LAST_URL, null)
        set(value) = sp.edit().putString(KEY_LAST_URL, value).apply()

    var lastUpdatePromptVersion: Int
        get() = sp.getInt(KEY_UPDATE_PROMPT, 0)
        set(value) = sp.edit().putInt(KEY_UPDATE_PROMPT, value).apply()

    companion object {
        private const val KEY_ADBLOCK = "adblock_enabled"
        private const val KEY_LAST_URL = "last_url"
        private const val KEY_UPDATE_PROMPT = "update_prompt_version"
    }
}
