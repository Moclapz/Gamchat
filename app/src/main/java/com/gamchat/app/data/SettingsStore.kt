package com.gamchat.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val languageCode: String = "en",
    val autoSpeak: Boolean = true,
) {
    val language: Language get() = Languages.byCode(languageCode)
    val isConfigured: Boolean get() = apiKey.isNotBlank()
}

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("gamchat_settings", Context.MODE_PRIVATE)
    private val secure = SecurePrefs(context)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<Settings> = _state.asStateFlow()

    fun value(): Settings = _state.value

    fun update(block: (Settings) -> Settings) {
        val next = block(_state.value)
        _state.value = next
        prefs.edit()
            .putString(KEY_BASE_URL, next.baseUrl)
            .putString(KEY_MODEL, next.model)
            .putString(KEY_LANGUAGE, next.languageCode)
            .putBoolean(KEY_AUTO_SPEAK, next.autoSpeak)
            .apply()
        secure.put(KEY_API_KEY, next.apiKey)
    }

    fun setLanguage(code: String) = update { it.copy(languageCode = code) }

    private fun read(): Settings {
        return Settings(
            baseUrl = prefs.getString(KEY_BASE_URL, null) ?: "https://api.openai.com/v1",
            apiKey = secure.get(KEY_API_KEY),
            model = prefs.getString(KEY_MODEL, null) ?: "gpt-4o-mini",
            languageCode = prefs.getString(KEY_LANGUAGE, null) ?: "en",
            autoSpeak = prefs.getBoolean(KEY_AUTO_SPEAK, true),
        )
    }

    private companion object {
        const val KEY_BASE_URL = "base_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_MODEL = "model"
        const val KEY_LANGUAGE = "language"
        const val KEY_AUTO_SPEAK = "auto_speak"
    }
}
