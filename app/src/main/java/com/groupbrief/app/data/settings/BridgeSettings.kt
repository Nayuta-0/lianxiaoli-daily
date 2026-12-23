package com.groupbrief.app.data.settings

import android.content.Context
import com.groupbrief.app.data.network.BridgeConfig

class BridgeSettings(context: Context) {
    private val prefs = context.getSharedPreferences("groupbrief_bridge", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString(KEY_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_URL, value.trim().trimEnd('/')).apply()

    var token: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TOKEN, value.trim()).apply()

    fun configOrNull(): BridgeConfig? = runCatching {
        BridgeConfig.fromUserInput(baseUrl, token)
    }.getOrNull()

    fun maskedToken(): String {
        val value = token
        return if (value.length <= 4) "••••" else "••••${value.takeLast(4)}"
    }

    companion object {
        private const val KEY_URL = "bridge_url"
        private const val KEY_TOKEN = "bridge_token"
    }
}
