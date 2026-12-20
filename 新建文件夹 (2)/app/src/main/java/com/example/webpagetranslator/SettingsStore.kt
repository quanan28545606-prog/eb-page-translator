package com.example.webpagetranslator

import android.content.Context

enum class EngineType(val id: String) {
    MYMEMORY("mymemory"),
    GOOGLE_PROXY("google_proxy"),
    OPENAI("openai");

    companion object {
        fun fromId(id: String?): EngineType =
            entries.firstOrNull { it.id == id } ?: MYMEMORY
    }
}

enum class DisplayMode(val id: String, val label: String) {
    BILINGUAL("bilingual", "双语"),
    REPLACE("replace", "仅译文");

    companion object {
        fun fromId(id: String?): DisplayMode =
            entries.firstOrNull { it.id == id } ?: BILINGUAL
    }
}

data class LanguageOption(val code: String, val shortLabel: String, val fullName: String)

object SupportedLanguages {
    val all = listOf(
        LanguageOption("zh-CN", "中", "简体中文"),
        LanguageOption("zh-TW", "繁", "繁體中文"),
        LanguageOption("en", "EN", "English"),
        LanguageOption("ja", "日", "日本語"),
        LanguageOption("ko", "韩", "한국어"),
        LanguageOption("fr", "法", "Français"),
        LanguageOption("de", "德", "Deutsch"),
        LanguageOption("es", "西", "Español")
    )

    fun byCode(code: String): LanguageOption =
        all.firstOrNull { it.code == code } ?: all.first()
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("wpt_prefs", Context.MODE_PRIVATE)

    var engine: EngineType
        get() = EngineType.fromId(prefs.getString("engine", EngineType.MYMEMORY.id))
        set(value) = prefs.edit().putString("engine", value.id).apply()

    var displayMode: DisplayMode
        get() = DisplayMode.fromId(prefs.getString("display_mode", DisplayMode.BILINGUAL.id))
        set(value) = prefs.edit().putString("display_mode", value.id).apply()

    var targetLang: String
        get() = prefs.getString("target_lang", "zh-CN") ?: "zh-CN"
        set(value) = prefs.edit().putString("target_lang", value).apply()

    var autoTranslate: Boolean
        get() = prefs.getBoolean("auto_translate", false)
        set(value) = prefs.edit().putBoolean("auto_translate", value).apply()

    var apiBaseUrl: String
        get() = prefs.getString("api_base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
        set(value) = prefs.edit().putString("api_base_url", value.trimEnd('/')).apply()

    var apiKey: String
        get() = prefs.getString("api_key", "") ?: ""
        set(value) = prefs.edit().putString("api_key", value.trim()).apply()

    var apiModel: String
        get() = prefs.getString("api_model", "gpt-4o-mini") ?: "gpt-4o-mini"
        set(value) = prefs.edit().putString("api_model", value.trim()).apply()
}
